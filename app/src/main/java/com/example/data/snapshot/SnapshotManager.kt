package com.example.data.snapshot

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.util.Log
import com.example.data.local.AppDatabase
import com.example.data.local.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.system.exitProcess

class SnapshotManager(
    private val appContext: Context,
    private val settingsRepository: SettingsRepository
) {
    private val mutex = Mutex()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val snapshotsDir: File
        get() = File(appContext.filesDir, "snapshots").apply { mkdirs() }

    private val tempDir: File
        get() = File(appContext.cacheDir, "snapshot_tmp").apply { mkdirs() }

    private fun appVersionName(): String {
        return try {
            val info = appContext.packageManager.getPackageInfo(appContext.packageName, 0)
            info.versionName ?: "1.0"
        } catch (_: Exception) {
            "1.0"
        }
    }

    /**
     * MUST be called synchronously in Application.onCreate() BEFORE Room opens the database.
     * Checks existing DB user_version read-only; if older than [currentSchemaVersion], creates a
     * PREMIGRASI snapshot into app-private storage (and SAF folder if configured).
     */
    fun runPreMigrationSnapshotIfNeeded(currentSchemaVersion: Int) {
        val dbFile = appContext.getDatabasePath(AppDatabase.DB_NAME)
        if (!dbFile.exists() || dbFile.length() == 0L) return

        val existingVersion = readDatabaseUserVersionReadOnly(dbFile) ?: return
        if (existingVersion <= 0 || existingVersion >= currentSchemaVersion) return

        Log.i(TAG, "Detected pending Room migration v$existingVersion -> v$currentSchemaVersion. Creating PREMIGRASI snapshot.")
        val workDb = File(tempDir, "premig_${System.currentTimeMillis()}.db")
        val workWal = File("${workDb.absolutePath}-wal")
        val workShm = File("${workDb.absolutePath}-shm")
        try {
            copyDbBundleToTemp(dbFile, workDb)
            checkpointTempDatabase(workDb)
            val integrity = runIntegrityCheck(workDb)
            if (integrity != "ok") {
                Log.e(TAG, "PREMIGRASI snapshot integrity_check failed: $integrity")
                return
            }
            val rowCounts = readMainTableRowCounts(workDb)
            val now = System.currentTimeMillis()
            val fileName = SnapshotHelpers.formatSnapshotFileName(SnapshotType.PREMIGRASI, now)
            val outZip = File(snapshotsDir, fileName)
            val settingsJson = try {
                runBlocking { settingsRepository.exportPreferencesToJson() }
            } catch (_: Exception) {
                SnapshotHelpers.settingsBundleToJson(SnapshotSettingsBundle())
            }
            val qrisFile = try {
                runBlocking { resolveCurrentQrisFile() }
            } catch (_: Exception) {
                null
            }
            val manifest = SnapshotManifest(
                appVersion = appVersionName(),
                schemaVersion = existingVersion,
                createdAtMillis = now,
                type = SnapshotType.PREMIGRASI.code,
                rowCounts = rowCounts
            )
            SnapshotHelpers.writeSnapshotZip(
                outputZip = outZip,
                databaseFile = workDb,
                settingsJson = settingsJson,
                manifestJson = SnapshotHelpers.manifestToJson(manifest),
                qrisImageFile = qrisFile,
                voicesDir = File(appContext.filesDir, "voices")
            )
            cleanupAppPrivateRetention()
            val folderUri = try {
                runBlocking { settingsRepository.getSnapshot().snapshotFolderUri }
            } catch (_: Exception) {
                null
            }
            if (!folderUri.isNullOrBlank()) {
                val treeUri = Uri.parse(folderUri)
                if (hasValidTreePermission(treeUri)) {
                    saveZipToSafFolder(treeUri, fileName, outZip)
                    cleanupSafRetention(treeUri)
                }
            }
            try {
                runBlocking {
                    settingsRepository.setLastSnapshot(
                        timestampMillis = now,
                        status = "Salinan pra-migrasi berhasil",
                        isDaily = false
                    )
                }
            } catch (_: Exception) {
            }
        } catch (e: Exception) {
            Log.e(TAG, "PREMIGRASI snapshot failed", e)
        } finally {
            workDb.delete()
            workWal.delete()
            workShm.delete()
        }
    }

    /**
     * Triggers a DAILY snapshot in the background if the last DAILY snapshot is older than 24 hours.
     */
    fun maybeRunDailySnapshotOnResume() {
        ioScope.launch {
            try {
                val settings = settingsRepository.getSnapshot()
                val now = System.currentTimeMillis()
                val lastDaily = settings.lastDailySnapshotAtMillis
                val oneDayMillis = 24L * 60L * 60L * 1000L
                if (lastDaily == null || (now - lastDaily) >= oneDayMillis) {
                    createSnapshot(SnapshotType.DAILY)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Skipped daily snapshot check", e)
            }
        }
    }

    /**
     * Triggers a DAILY snapshot asynchronously (used after Tutup kasir).
     */
    fun triggerDailySnapshotAsync() {
        ioScope.launch {
            createSnapshot(SnapshotType.DAILY)
        }
    }

    suspend fun createSnapshot(type: SnapshotType): Result<SnapshotEntryInfo> =
        withContext(Dispatchers.IO) {
            mutex.withLock {
                val dbFile = appContext.getDatabasePath(AppDatabase.DB_NAME)
                if (!dbFile.exists()) {
                    return@withLock Result.failure(IllegalStateException("Database belum tersedia."))
                }

                val now = System.currentTimeMillis()
                val workDb = File(tempDir, "snap_${type.code}_$now.db")
                val workWal = File("${workDb.absolutePath}-wal")
                val workShm = File("${workDb.absolutePath}-shm")
                try {
                    // Consistent DB snapshot
                    val vacuumOk = tryVacuumIntoLiveDb(workDb)
                    if (!vacuumOk) {
                        // Fallback: checkpoint + copy temp bundle + checkpoint temp
                        tryCheckpointLiveDb()
                        copyDbBundleToTemp(dbFile, workDb)
                        checkpointTempDatabase(workDb)
                    }

                    val integrity = runIntegrityCheck(workDb)
                    if (integrity != "ok") {
                        workDb.delete()
                        val msg = "Pemeriksaan integritas database gagal ($integrity)."
                        settingsRepository.setLastSnapshotStatus(msg)
                        return@withLock Result.failure(IllegalStateException(msg))
                    }

                    val rowCounts = readMainTableRowCounts(workDb)
                    val schemaVersion = readDatabaseUserVersionReadOnly(workDb)
                        ?: AppDatabase.CURRENT_SCHEMA_VERSION
                    val settingsJson = settingsRepository.exportPreferencesToJson()
                    val qrisFile = resolveCurrentQrisFile()
                    val fileName = SnapshotHelpers.formatSnapshotFileName(type, now)
                    val outZip = File(snapshotsDir, fileName)

                    val manifest = SnapshotManifest(
                        appVersion = appVersionName(),
                        schemaVersion = schemaVersion,
                        createdAtMillis = now,
                        type = type.code,
                        rowCounts = rowCounts
                    )
                    SnapshotHelpers.writeSnapshotZip(
                        outputZip = outZip,
                        databaseFile = workDb,
                        settingsJson = settingsJson,
                        manifestJson = SnapshotHelpers.manifestToJson(manifest),
                        qrisImageFile = qrisFile,
                        voicesDir = File(appContext.filesDir, "voices")
                    )

                    cleanupAppPrivateRetention()

                    var safCopied = false
                    var safError: String? = null
                    val folderUriStr = settingsRepository.getSnapshot().snapshotFolderUri
                    if (!folderUriStr.isNullOrBlank()) {
                        val treeUri = Uri.parse(folderUriStr)
                        if (hasValidTreePermission(treeUri)) {
                            val saved = saveZipToSafFolder(treeUri, fileName, outZip)
                            if (saved != null) {
                                safCopied = true
                                cleanupSafRetention(treeUri)
                            } else {
                                safError = "Gagal menulis ke folder pilihan"
                            }
                        } else {
                            safError = "Izin folder pilihan habis, pilih ulang folder"
                        }
                    }

                    val statusText = when {
                        safCopied -> "Berhasil (${type.label}) • tersimpan di folder pilihan"
                        safError != null -> "Tersimpan di aplikasi ($safError)"
                        else -> "Berhasil (${type.label}) • hanya di aplikasi"
                    }
                    settingsRepository.setLastSnapshot(
                        timestampMillis = now,
                        status = statusText,
                        isDaily = type == SnapshotType.DAILY
                    )

                    Result.success(
                        SnapshotEntryInfo(
                            id = outZip.absolutePath,
                            fileName = fileName,
                            sizeBytes = outZip.length(),
                            lastModifiedMillis = outZip.lastModified(),
                            source = SnapshotSource.APP_PRIVATE,
                            type = type,
                            createdAtMillis = now
                        )
                    )
                } catch (e: Exception) {
                    val msg = "Gagal membuat salinan: ${e.message ?: "kesalahan tidak dikenal"}"
                    try {
                        settingsRepository.setLastSnapshotStatus(msg)
                    } catch (_: Exception) {
                    }
                    Result.failure(e)
                } finally {
                    workDb.delete()
                    workWal.delete()
                    workShm.delete()
                }
            }
        }

    suspend fun listSnapshots(): List<SnapshotEntryInfo> = withContext(Dispatchers.IO) {
        val list = mutableListOf<SnapshotEntryInfo>()
        snapshotsDir.listFiles()
            ?.filter { it.isFile && it.name.endsWith(".zip", ignoreCase = true) }
            ?.forEach { file ->
                val type = SnapshotHelpers.parseSnapshotType(file.name)
                val created = SnapshotHelpers.parseCreatedAtFromFileName(file.name)
                    ?: file.lastModified()
                list.add(
                    SnapshotEntryInfo(
                        id = file.absolutePath,
                        fileName = file.name,
                        sizeBytes = file.length(),
                        lastModifiedMillis = file.lastModified(),
                        source = SnapshotSource.APP_PRIVATE,
                        type = type,
                        createdAtMillis = created
                    )
                )
            }

        val folderUriStr = settingsRepository.getSnapshot().snapshotFolderUri
        if (!folderUriStr.isNullOrBlank()) {
            val treeUri = Uri.parse(folderUriStr)
            if (hasValidTreePermission(treeUri)) {
                list.addAll(listSafSnapshots(treeUri))
            }
        }

        list.sortedWith(
            compareByDescending<SnapshotEntryInfo> { it.lastModifiedMillis }
                .thenByDescending { it.fileName }
        )
    }

    suspend fun inspectEntryForRestore(entry: SnapshotEntryInfo): Result<SnapshotRestorePreview> =
        withContext(Dispatchers.IO) {
            val tempZip = File(tempDir, "inspect_${System.currentTimeMillis()}.zip")
            try {
                if (entry.source == SnapshotSource.APP_PRIVATE) {
                    val src = File(entry.id)
                    if (!src.exists()) return@withContext Result.failure(IllegalStateException("File salinan tidak ditemukan."))
                    src.copyTo(tempZip, overwrite = true)
                } else {
                    val uri = Uri.parse(entry.id)
                    copyUriToFile(uri, tempZip)
                }
                val manifest = validateZipAndDb(tempZip).getOrElse { return@withContext Result.failure(it) }
                Result.success(
                    SnapshotRestorePreview(
                        manifest = manifest,
                        sourceLabel = entry.source.label,
                        fileName = entry.fileName,
                        sizeBytes = tempZip.length()
                    )
                )
            } finally {
                tempZip.delete()
            }
        }

    suspend fun inspectUriForRestore(uri: Uri): Result<SnapshotRestorePreview> =
        withContext(Dispatchers.IO) {
            val tempZip = File(tempDir, "inspect_uri_${System.currentTimeMillis()}.zip")
            try {
                copyUriToFile(uri, tempZip)
                val manifest = validateZipAndDb(tempZip).getOrElse { return@withContext Result.failure(it) }
                val name = queryDisplayName(uri) ?: uri.lastPathSegment ?: "salinan.zip"
                Result.success(
                    SnapshotRestorePreview(
                        manifest = manifest,
                        sourceLabel = "File ZIP dipilih",
                        fileName = name,
                        sizeBytes = tempZip.length()
                    )
                )
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                tempZip.delete()
            }
        }

    suspend fun restoreFromEntry(entry: SnapshotEntryInfo): Result<Unit> =
        withContext(Dispatchers.IO) {
            val tempZip = File(tempDir, "restore_${System.currentTimeMillis()}.zip")
            try {
                if (entry.source == SnapshotSource.APP_PRIVATE) {
                    File(entry.id).copyTo(tempZip, overwrite = true)
                } else {
                    copyUriToFile(Uri.parse(entry.id), tempZip)
                }
                restoreFromZipFile(tempZip)
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                tempZip.delete()
            }
        }

    suspend fun restoreFromUri(uri: Uri): Result<Unit> =
        withContext(Dispatchers.IO) {
            val tempZip = File(tempDir, "restore_uri_${System.currentTimeMillis()}.zip")
            try {
                copyUriToFile(uri, tempZip)
                restoreFromZipFile(tempZip)
            } catch (e: Exception) {
                Result.failure(e)
            } finally {
                tempZip.delete()
            }
        }

    private suspend fun restoreFromZipFile(zipFile: File): Result<Unit> {
        val manifest = validateZipAndDb(zipFile).getOrElse { return Result.failure(it) }
        Log.i(TAG, "Restoring snapshot schema v${manifest.schemaVersion} (${manifest.type})")

        // 1. Safety snapshot BEFORE overwriting anything
        createSnapshot(SnapshotType.SEBELUM_PULIH).getOrElse { err ->
            return Result.failure(
                IllegalStateException("Gagal membuat salinan pengaman sebelum pulih: ${err.message}")
            )
        }

        val extractedDb = File(tempDir, "restore_db_${System.currentTimeMillis()}.db")
        val extractedQris = File(tempDir, "restore_qris_${System.currentTimeMillis()}.jpg")
        try {
            if (!SnapshotHelpers.extractZipEntryToFile(zipFile, SnapshotHelpers.ENTRY_DATABASE, extractedDb)) {
                return Result.failure(IllegalStateException("File database.db tidak ditemukan di dalam ZIP."))
            }
            val integrity = runIntegrityCheck(extractedDb)
            if (integrity != "ok") {
                return Result.failure(IllegalStateException("Integritas database di dalam salinan rusak ($integrity)."))
            }

            val settingsJson = SnapshotHelpers.readZipEntryText(zipFile, SnapshotHelpers.ENTRY_SETTINGS)
            val hasQris = SnapshotHelpers.extractZipEntryToFile(zipFile, SnapshotHelpers.ENTRY_QRIS, extractedQris)

            // 2. Close Room DB and replace database file (+ delete -wal / -shm)
            val dbFile = appContext.getDatabasePath(AppDatabase.DB_NAME)
            val walFile = File("${dbFile.absolutePath}-wal")
            val shmFile = File("${dbFile.absolutePath}-shm")
            AppDatabase.closeInstance()
            walFile.delete()
            shmFile.delete()
            dbFile.parentFile?.mkdirs()
            FileInputStream(extractedDb).use { input ->
                FileOutputStream(dbFile, false).use { output ->
                    input.copyTo(output)
                }
            }
            walFile.delete()
            shmFile.delete()

            // 3. Restore settings (keeping local snapshot_folder_uri)
            if (!settingsJson.isNullOrBlank()) {
                settingsRepository.restorePreferencesFromJson(settingsJson)
            }

            // 4. Restore static QRIS image if included
            if (hasQris && extractedQris.exists() && extractedQris.length() > 0L) {
                val targetQris = File(appContext.filesDir, SnapshotHelpers.ENTRY_QRIS)
                FileInputStream(extractedQris).use { input ->
                    FileOutputStream(targetQris, false).use { output ->
                        input.copyTo(output)
                    }
                }
                settingsRepository.setQrisImagePath(targetQris.absolutePath)
            }

            // 4b. Restore local voice packs (if any present in snapshot)
            val hasVoicesInZip = SnapshotHelpers.listZipEntries(zipFile)
                .any { it.startsWith(SnapshotHelpers.ENTRY_VOICES_PREFIX) }
            val targetVoicesDir = File(appContext.filesDir, "voices")
            if (hasVoicesInZip) {
                if (targetVoicesDir.exists()) targetVoicesDir.deleteRecursively()
                SnapshotHelpers.extractVoicesFromZip(zipFile, targetVoicesDir)
            } else {
                if (targetVoicesDir.exists()) targetVoicesDir.deleteRecursively()
            }

            // 5. Restart process cleanly so Room reopens and runs any needed migration
            restartAppProcess()
            return Result.success(Unit)
        } finally {
            extractedDb.delete()
            extractedQris.delete()
        }
    }

    private fun validateZipAndDb(zipFile: File): Result<SnapshotManifest> {
        val manifestJson = SnapshotHelpers.readZipEntryText(zipFile, SnapshotHelpers.ENTRY_MANIFEST)
            ?: return Result.failure(IllegalStateException("File manifest.json tidak ditemukan di dalam ZIP."))
        val manifest = SnapshotHelpers.manifestFromJson(manifestJson)
            ?: return Result.failure(IllegalStateException("Format manifest.json tidak valid."))

        SnapshotHelpers.validateManifestForRestore(manifest, AppDatabase.CURRENT_SCHEMA_VERSION)
            .getOrElse { return Result.failure(it) }

        val entries = SnapshotHelpers.listZipEntries(zipFile)
        if (SnapshotHelpers.ENTRY_DATABASE !in entries) {
            return Result.failure(IllegalStateException("File database.db tidak ditemukan di dalam ZIP."))
        }

        val checkDb = File(tempDir, "check_${System.currentTimeMillis()}.db")
        return try {
            SnapshotHelpers.extractZipEntryToFile(zipFile, SnapshotHelpers.ENTRY_DATABASE, checkDb)
            val integrity = runIntegrityCheck(checkDb)
            if (integrity != "ok") {
                Result.failure(IllegalStateException("Database di dalam salinan rusak ($integrity)."))
            } else {
                Result.success(manifest)
            }
        } finally {
            checkDb.delete()
        }
    }

    private fun restartAppProcess() {
        val launchIntent = appContext.packageManager.getLaunchIntentForPackage(appContext.packageName)
        if (launchIntent != null) {
            val restartIntent = Intent.makeRestartActivityTask(launchIntent.component)
            restartIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            appContext.startActivity(restartIntent)
        }
        exitProcess(0)
    }

    private fun tryVacuumIntoLiveDb(destDb: File): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
        return try {
            if (destDb.exists()) destDb.delete()
            val db = AppDatabase.getInstance(appContext).openHelper.writableDatabase
            val escapedPath = destDb.absolutePath.replace("'", "''")
            db.execSQL("VACUUM INTO '$escapedPath'")
            destDb.exists() && destDb.length() > 0L
        } catch (e: Exception) {
            Log.w(TAG, "VACUUM INTO failed, falling back to WAL checkpoint copy", e)
            destDb.delete()
            false
        }
    }

    private fun tryCheckpointLiveDb() {
        try {
            val db = AppDatabase.getInstance(appContext).openHelper.writableDatabase
            db.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
        } catch (e: Exception) {
            Log.w(TAG, "Live WAL checkpoint failed", e)
        }
    }

    private fun copyDbBundleToTemp(sourceDb: File, destDb: File) {
        destDb.parentFile?.mkdirs()
        sourceDb.copyTo(destDb, overwrite = true)
        val srcWal = File("${sourceDb.absolutePath}-wal")
        val srcShm = File("${sourceDb.absolutePath}-shm")
        if (srcWal.exists()) srcWal.copyTo(File("${destDb.absolutePath}-wal"), overwrite = true)
        if (srcShm.exists()) srcShm.copyTo(File("${destDb.absolutePath}-shm"), overwrite = true)
    }

    private fun checkpointTempDatabase(dbFile: File) {
        var db: SQLiteDatabase? = null
        try {
            db = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READWRITE
            )
            db.rawQuery("PRAGMA wal_checkpoint(FULL)", null).use { it.moveToFirst() }
        } catch (e: Exception) {
            Log.w(TAG, "Temp WAL checkpoint warning", e)
        } finally {
            db?.close()
        }
    }

    private fun readDatabaseUserVersionReadOnly(dbFile: File): Int? {
        var db: SQLiteDatabase? = null
        return try {
            db = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            db.rawQuery("PRAGMA user_version", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getInt(0) else null
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed reading PRAGMA user_version", e)
            null
        } finally {
            db?.close()
        }
    }

    private fun runIntegrityCheck(dbFile: File): String {
        var db: SQLiteDatabase? = null
        return try {
            db = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            db.rawQuery("PRAGMA integrity_check", null).use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) ?: "unknown" else "empty"
            }
        } catch (e: Exception) {
            e.message ?: "error"
        } finally {
            db?.close()
        }
    }

    private fun readMainTableRowCounts(dbFile: File): Map<String, Int> {
        val counts = linkedMapOf<String, Int>()
        var db: SQLiteDatabase? = null
        try {
            db = SQLiteDatabase.openDatabase(
                dbFile.absolutePath,
                null,
                SQLiteDatabase.OPEN_READONLY
            )
            SnapshotHelpers.MAIN_TABLE_NAMES.forEach { table ->
                try {
                    db.rawQuery("SELECT COUNT(*) FROM $table", null).use { cursor ->
                        if (cursor.moveToFirst()) {
                            counts[table] = cursor.getInt(0)
                        }
                    }
                } catch (_: Exception) {
                    // Table may not exist on older schema versions (PREMIGRASI)
                }
            }
        } catch (_: Exception) {
        } finally {
            db?.close()
        }
        return counts
    }

    private suspend fun resolveCurrentQrisFile(): File? {
        val path = settingsRepository.getSnapshot().qrisImagePath
        if (!path.isNullOrBlank()) {
            val f = File(path)
            if (f.exists() && f.isFile) return f
        }
        val fallback = File(appContext.filesDir, SnapshotHelpers.ENTRY_QRIS)
        return fallback.takeIf { it.exists() && it.isFile }
    }

    private fun cleanupAppPrivateRetention() {
        val entries = snapshotsDir.listFiles()
            ?.filter { it.isFile && SnapshotHelpers.isSnapshotFileName(it.name) }
            ?.map {
                SnapshotEntryInfo(
                    id = it.absolutePath,
                    fileName = it.name,
                    sizeBytes = it.length(),
                    lastModifiedMillis = it.lastModified(),
                    source = SnapshotSource.APP_PRIVATE,
                    type = SnapshotHelpers.parseSnapshotType(it.name),
                    createdAtMillis = SnapshotHelpers.parseCreatedAtFromFileName(it.name)
                        ?: it.lastModified()
                )
            } ?: emptyList()

        SnapshotHelpers.selectFilesToDelete(entries).forEach { entry ->
            File(entry.id).delete()
        }
    }

    private fun cleanupSafRetention(treeUri: Uri) {
        val entries = listSafSnapshots(treeUri)
        SnapshotHelpers.selectFilesToDelete(entries).forEach { entry ->
            try {
                DocumentsContract.deleteDocument(appContext.contentResolver, Uri.parse(entry.id))
            } catch (e: Exception) {
                Log.w(TAG, "Failed deleting old SAF snapshot ${entry.fileName}", e)
            }
        }
    }

    fun hasValidTreePermission(treeUri: Uri): Boolean {
        val persisted = appContext.contentResolver.persistedUriPermissions
        return persisted.any {
            it.uri == treeUri && it.isReadPermission && it.isWritePermission
        }
    }

    fun resolveFolderDisplayName(folderUriStr: String?): String? {
        if (folderUriStr.isNullOrBlank()) return null
        return try {
            val treeUri = Uri.parse(folderUriStr)
            val docId = DocumentsContract.getTreeDocumentId(treeUri)
            docId.substringAfter(':').ifBlank { docId }
        } catch (_: Exception) {
            folderUriStr
        }
    }

    private fun saveZipToSafFolder(treeUri: Uri, fileName: String, sourceZip: File): Uri? {
        return try {
            val resolver = appContext.contentResolver
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, parentDocId)
            val newDocUri = DocumentsContract.createDocument(
                resolver,
                parentDocUri,
                "application/zip",
                fileName
            ) ?: return null
            resolver.openOutputStream(newDocUri, "w")?.use { output ->
                FileInputStream(sourceZip).use { input ->
                    input.copyTo(output)
                }
            }
            newDocUri
        } catch (e: Exception) {
            Log.e(TAG, "Failed writing snapshot to SAF folder", e)
            null
        }
    }

    private fun listSafSnapshots(treeUri: Uri): List<SnapshotEntryInfo> {
        val result = mutableListOf<SnapshotEntryInfo>()
        return try {
            val resolver = appContext.contentResolver
            val parentDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_SIZE,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED
            )
            resolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)
                val modCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
                while (cursor.moveToNext()) {
                    val docId = if (idCol >= 0) cursor.getString(idCol) else continue
                    val name = if (nameCol >= 0) cursor.getString(nameCol) else continue
                    if (!name.endsWith(".zip", ignoreCase = true)) continue
                    val size = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) cursor.getLong(sizeCol) else 0L
                    val modified = if (modCol >= 0 && !cursor.isNull(modCol)) cursor.getLong(modCol) else 0L
                    val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                    val type = SnapshotHelpers.parseSnapshotType(name)
                    result.add(
                        SnapshotEntryInfo(
                            id = docUri.toString(),
                            fileName = name,
                            sizeBytes = size,
                            lastModifiedMillis = modified,
                            source = SnapshotSource.SAF_FOLDER,
                            type = type,
                            createdAtMillis = SnapshotHelpers.parseCreatedAtFromFileName(name)
                                ?: modified
                        )
                    )
                }
            }
            result
        } catch (e: Exception) {
            Log.w(TAG, "Failed listing SAF snapshots", e)
            emptyList()
        }
    }

    private fun copyUriToFile(uri: Uri, destFile: File) {
        destFile.parentFile?.mkdirs()
        appContext.contentResolver.openInputStream(uri)?.use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output)
            }
        } ?: throw IllegalStateException("Tidak dapat membuka file yang dipilih.")
    }

    private fun queryDisplayName(uri: Uri): String? {
        return try {
            appContext.contentResolver.query(
                uri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        private const val TAG = "SnapshotManager"
    }
}

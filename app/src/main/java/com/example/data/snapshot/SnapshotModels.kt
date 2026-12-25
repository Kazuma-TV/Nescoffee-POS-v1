package com.example.data.snapshot

import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

enum class SnapshotType(
    val code: String,
    val label: String,
    val maxKeep: Int
) {
    DAILY("DAILY", "Otomatis harian", 7),
    PREMIGRASI("PREMIGRASI", "Pra-migrasi", 3),
    MANUAL("MANUAL", "Manual", 3),
    SEBELUM_PULIH("SEBELUM_PULIH", "Sebelum pulih", 2);

    companion object {
        fun fromCode(code: String): SnapshotType? =
            entries.firstOrNull { it.code.equals(code, ignoreCase = true) }
    }
}

enum class SnapshotSource(val label: String) {
    APP_PRIVATE("Di aplikasi"),
    SAF_FOLDER("Folder pilihan")
}

@JsonClass(generateAdapter = true)
data class SnapshotManifest(
    val appVersion: String,
    val schemaVersion: Int,
    val createdAtMillis: Long,
    val type: String,
    val rowCounts: Map<String, Int> = emptyMap()
)

@JsonClass(generateAdapter = true)
data class SnapshotSettingsEntry(
    val key: String,
    val type: String,
    val value: String
)

@JsonClass(generateAdapter = true)
data class SnapshotSettingsBundle(
    val entries: List<SnapshotSettingsEntry> = emptyList()
)

data class SnapshotEntryInfo(
    val id: String,
    val fileName: String,
    val sizeBytes: Long,
    val lastModifiedMillis: Long,
    val source: SnapshotSource,
    val type: SnapshotType?,
    val createdAtMillis: Long
)

data class SnapshotRestorePreview(
    val manifest: SnapshotManifest,
    val sourceLabel: String,
    val fileName: String,
    val sizeBytes: Long
)

object SnapshotHelpers {
    const val ENTRY_DATABASE = "database.db"
    const val ENTRY_SETTINGS = "settings.json"
    const val ENTRY_MANIFEST = "manifest.json"
    const val ENTRY_QRIS = "qris_static.jpg"

    const val PREF_TYPE_STRING = "string"
    const val PREF_TYPE_INT = "int"
    const val PREF_TYPE_LONG = "long"
    const val PREF_TYPE_FLOAT = "float"
    const val PREF_TYPE_BOOLEAN = "boolean"
    const val ENTRY_VOICES_PREFIX = "voices/"

    /** Never included in cloud/JSON backups and preserved locally on restore. */
    val LOCAL_ONLY_PREF_KEYS: Set<String> = setOf(
        "snapshot_folder_uri",
        "last_snapshot_at",
        "last_snapshot_status",
        "last_daily_snapshot_at",
        "what_new_intro_seen"
    )

    val MAIN_TABLE_NAMES: List<String> = listOf(
        "categories",
        "menu_items",
        "orders",
        "order_lines",
        "expenses",
        "daily_closes",
        "ingredients",
        "kas_entries",
        "employees"
    )

    private val moshi: Moshi = Moshi.Builder().build()
    private val manifestAdapter = moshi.adapter(SnapshotManifest::class.java)
    private val settingsBundleAdapter = moshi.adapter(SnapshotSettingsBundle::class.java)

    private val fileNameRegex = Regex("^kasir-(\\d{8})-(\\d{4})-([A-Z_]+)\\.zip$")

    fun formatSnapshotFileName(
        type: SnapshotType,
        timestampMillis: Long,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val dateFmt = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).apply {
            this.timeZone = timeZone
        }
        return "kasir-${dateFmt.format(Date(timestampMillis))}-${type.code}.zip"
    }

    fun parseSnapshotType(fileName: String): SnapshotType? {
        val match = fileNameRegex.matchEntire(fileName) ?: return null
        return SnapshotType.fromCode(match.groupValues[3])
    }

    fun isSnapshotFileName(fileName: String): Boolean = parseSnapshotType(fileName) != null

    fun parseCreatedAtFromFileName(
        fileName: String,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long? {
        val match = fileNameRegex.matchEntire(fileName) ?: return null
        val stamp = "${match.groupValues[1]}-${match.groupValues[2]}"
        return try {
            val fmt = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).apply {
                this.timeZone = timeZone
                isLenient = false
            }
            fmt.parse(stamp)?.time
        } catch (_: Exception) {
            null
        }
    }

    fun manifestToJson(manifest: SnapshotManifest): String = manifestAdapter.toJson(manifest)

    fun manifestFromJson(json: String): SnapshotManifest? = try {
        manifestAdapter.fromJson(json)
    } catch (_: Exception) {
        null
    }

    fun settingsBundleToJson(bundle: SnapshotSettingsBundle): String =
        settingsBundleAdapter.toJson(bundle)

    fun settingsBundleFromJson(json: String): SnapshotSettingsBundle? = try {
        settingsBundleAdapter.fromJson(json)
    } catch (_: Exception) {
        null
    }

    /**
     * Validates a snapshot manifest before allowing restore.
     * Refuses snapshots created by a newer Room schema version.
     */
    fun validateManifestForRestore(
        manifest: SnapshotManifest,
        currentSchemaVersion: Int
    ): Result<Unit> {
        if (manifest.schemaVersion <= 0) {
            return Result.failure(IllegalArgumentException("Versi skema salinan tidak valid."))
        }
        if (manifest.schemaVersion > currentSchemaVersion) {
            return Result.failure(
                IllegalStateException(
                    "Salinan dibuat dari versi aplikasi lebih baru (skema v${manifest.schemaVersion} > v$currentSchemaVersion). Perbarui aplikasi terlebih dahulu."
                )
            )
        }
        return Result.success(Unit)
    }

    /**
     * Retention rule: keep latest 7 DAILY, 3 PREMIGRASI, 3 MANUAL, 2 SEBELUM_PULIH.
     * Returns entries that should be deleted (per source bucket if mixed).
     */
    fun selectFilesToDelete(entries: List<SnapshotEntryInfo>): List<SnapshotEntryInfo> {
        val toDelete = mutableListOf<SnapshotEntryInfo>()
        entries
            .filter { it.type != null }
            .groupBy { it.source to it.type!! }
            .forEach { (key, list) ->
                val type = key.second
                val sorted = list.sortedWith(
                    compareByDescending<SnapshotEntryInfo> { it.lastModifiedMillis }
                        .thenByDescending { it.fileName }
                )
                if (sorted.size > type.maxKeep) {
                    toDelete.addAll(sorted.drop(type.maxKeep))
                }
            }
        return toDelete
    }

    fun writeSnapshotZip(
        outputZip: File,
        databaseFile: File,
        settingsJson: String,
        manifestJson: String,
        qrisImageFile: File?,
        voicesDir: File? = null
    ) {
        outputZip.parentFile?.mkdirs()
        ZipOutputStream(FileOutputStream(outputZip)).use { zos ->
            writeFileEntry(zos, ENTRY_DATABASE, databaseFile)
            writeTextEntry(zos, ENTRY_SETTINGS, settingsJson)
            writeTextEntry(zos, ENTRY_MANIFEST, manifestJson)
            if (qrisImageFile != null && qrisImageFile.exists() && qrisImageFile.isFile) {
                writeFileEntry(zos, ENTRY_QRIS, qrisImageFile)
            }
            if (voicesDir != null && voicesDir.exists() && voicesDir.isDirectory) {
                voicesDir.walkTopDown()
                    .filter { it.isFile }
                    .forEach { file ->
                        val rel = file.relativeTo(voicesDir).invariantSeparatorsPath
                        if (rel.isNotBlank() && !rel.contains("..")) {
                            writeFileEntry(zos, "$ENTRY_VOICES_PREFIX$rel", file)
                        }
                    }
            }
        }
    }

    private fun writeFileEntry(zos: ZipOutputStream, entryName: String, file: File) {
        zos.putNextEntry(ZipEntry(entryName))
        FileInputStream(file).use { input ->
            input.copyTo(zos)
        }
        zos.closeEntry()
    }

    private fun writeTextEntry(zos: ZipOutputStream, entryName: String, content: String) {
        zos.putNextEntry(ZipEntry(entryName))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
    }

    fun readZipEntryText(zipFile: File, entryName: String): String? {
        ZipInputStream(FileInputStream(zipFile)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == entryName) {
                    return zis.readBytes().toString(Charsets.UTF_8)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return null
    }

    fun listZipEntries(zipFile: File): Set<String> {
        val names = linkedSetOf<String>()
        ZipInputStream(FileInputStream(zipFile)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory) {
                    names.add(entry.name)
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return names
    }

    fun extractZipEntryToFile(zipFile: File, entryName: String, destFile: File): Boolean {
        destFile.parentFile?.mkdirs()
        ZipInputStream(FileInputStream(zipFile)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (entry.name == entryName) {
                    FileOutputStream(destFile).use { out ->
                        zis.copyTo(out)
                    }
                    return true
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return false
    }

    fun extractVoicesFromZip(zipFile: File, destVoicesDir: File): Int {
        var count = 0
        val destCanonical = destVoicesDir.canonicalFile
        destVoicesDir.mkdirs()
        ZipInputStream(FileInputStream(zipFile)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                if (!entry.isDirectory && entry.name.startsWith(ENTRY_VOICES_PREFIX)) {
                    val rel = entry.name.removePrefix(ENTRY_VOICES_PREFIX)
                    if (rel.isNotBlank() && !rel.contains("..")) {
                        val outFile = File(destVoicesDir, rel).canonicalFile
                        if (outFile.path.startsWith(destCanonical.path)) {
                            outFile.parentFile?.mkdirs()
                            FileOutputStream(outFile, false).use { out ->
                                zis.copyTo(out)
                            }
                            count++
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }
        return count
    }

    fun formatFileSize(bytes: Long): String {
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
            else -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
        }
    }
}

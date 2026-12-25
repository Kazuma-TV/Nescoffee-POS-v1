package com.example.data.backup

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.util.Base64
import com.example.BuildConfig
import com.example.R
import com.example.data.local.AppSettings
import com.example.data.local.SettingsRepository
import com.example.data.local.dao.FullDatabaseSnapshot
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.DailyCloseEntity
import com.example.data.local.entity.DefaultCupIngredientEntity
import com.example.data.local.entity.EmployeeEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.HppMode
import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.KasAccount
import com.example.data.local.entity.KasEntryEditEntity
import com.example.data.local.entity.KasEntryEntity
import com.example.data.local.entity.MenuItemEntity
import com.example.data.local.entity.MenuItemVariantGroupCrossRef
import com.example.data.local.entity.OrderEditEntity
import com.example.data.local.entity.OrderEntity
import com.example.data.local.entity.OrderLineEntity
import com.example.data.local.entity.OrderLineVariantEntity
import com.example.data.local.entity.OrderPaymentEntity
import com.example.data.local.entity.PayrollAdjustmentEntity
import com.example.data.local.entity.PayrollPayoutEntity
import com.example.data.local.entity.PayrollPeriodType
import com.example.data.local.entity.PayrollRounding
import com.example.data.local.entity.PayrollStatus
import com.example.data.local.entity.RecipeLineEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.VariantGroupEntity
import com.example.data.local.entity.VariantOptionEntity
import com.example.data.local.entity.VariantOptionIngredientEntity
import com.example.data.repository.PosRepository
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.io.ByteArrayOutputStream
import java.io.File

sealed interface BackupUploadOutcome {
    data class Success(
        val uploadedDays: Int,
        val ackedAtMillis: Long,
        val qrisSkippedTooLarge: Boolean
    ) : BackupUploadOutcome

    data object NeedsLogin : BackupUploadOutcome

    data class AccountMismatchConfirmationNeeded(
        val lastBackupUid: String
    ) : BackupUploadOutcome

    data class OverwriteConfirmationNeeded(
        val conflictingDays: List<String>
    ) : BackupUploadOutcome

    data class Error(val message: String, val retryable: Boolean) : BackupUploadOutcome
}

sealed interface CloudSyncCheckOutcome {
    data object OfferRestoreEmptyLocal : CloudSyncCheckOutcome
    data object OfferConflictBothHaveData : CloudSyncCheckOutcome
    data object ReadyNormal : CloudSyncCheckOutcome
    data class Error(val message: String) : CloudSyncCheckOutcome
}

class FirestoreBackupRepository(
    private val context: Context,
    private val posRepository: PosRepository,
    private val settingsRepository: SettingsRepository,
    private val backupSerializer: BackupSerializer,
    private val firebaseAuthHelper: FirebaseAuthHelper,
    private val diagnosticsStore: BackupDiagnosticsRecorder
) {

    private val db: FirebaseFirestore by lazy {
        FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
    }

    private val firebaseTransport: BackupAuthAndTransport = object : BackupAuthAndTransport {
        override fun currentUid(): String? = firebaseAuthHelper.currentUser?.uid

        override suspend fun forceRefreshIdToken(): Result<String?> =
            firebaseAuthHelper.forceRefreshIdToken()

        override suspend fun writeDocumentAndAwaitAck(path: String, data: Map<String, Any>) {
            withTimeout(WRITE_TIMEOUT_MS) {
                db.document(path).set(data).await()
            }
        }

        override suspend fun readDocumentFromServer(path: String): Map<String, Any?>? {
            return withTimeout(WRITE_TIMEOUT_MS) {
                val snap = db.document(path).get(Source.SERVER).await()
                if (snap.exists()) snap.data else null
            }
        }
    }

    private fun dayDocRef(uid: String, businessDate: String) =
        db.collection("users").document(uid).collection("days").document(businessDate)

    private fun daysCollection(uid: String) =
        db.collection("users").document(uid).collection("days")

    private fun stockDayDocRef(uid: String, docId: String) =
        db.collection("users").document(uid).collection("stock_days").document(docId)

    private fun stockDaysCollection(uid: String) =
        db.collection("users").document(uid).collection("stock_days")

    private fun kasDayDocRef(uid: String, docId: String) =
        db.collection("users").document(uid).collection("kas_days").document(docId)

    private fun kasDaysCollection(uid: String) =
        db.collection("users").document(uid).collection("kas_days")

    private fun payrollDayDocRef(uid: String, docId: String) =
        db.collection("users").document(uid).collection("payroll_days").document(docId)

    private fun payrollDaysCollection(uid: String) =
        db.collection("users").document(uid).collection("payroll_days")

    private fun mainConfigRef(uid: String) =
        db.collection("users").document(uid).collection("config").document("main")

    private fun qrisConfigRef(uid: String) =
        db.collection("users").document(uid).collection("config").document("qris")

    private fun currentUidOrNull(): String? = firebaseAuthHelper.currentUser?.uid

    private fun userDocPath(collection: String, docId: String): String? {
        val uid = currentUidOrNull() ?: return null
        return "users/$uid/$collection/$docId"
    }

    suspend fun runDiagnosticPing(): Result<String> {
        if (currentUidOrNull() == null) {
            diagnosticsStore.record(
                path = "users/-/diagnostics/ping",
                operation = "PING_WRITE",
                success = false,
                code = "NOT_SIGNED_IN",
                message = FirestoreErrorHandler.MSG_PERMISSION_SIGNED_OUT
            )
            return Result.failure(NotSignedInException())
        }
        if (!firebaseAuthHelper.isNetworkAvailable()) {
            val uid = currentUidOrNull() ?: "-"
            diagnosticsStore.record(
                path = "users/$uid/diagnostics/ping",
                operation = "PING_WRITE",
                success = false,
                code = "UNAVAILABLE",
                message = FirestoreErrorHandler.MSG_UNAVAILABLE
            )
            return Result.failure(NoNetworkException())
        }
        return BackupUploadCoordinator.runDiagnosticPing(
            transport = firebaseTransport,
            diagnostics = diagnosticsStore
        )
    }

    suspend fun inspectCloudStateOnSignIn(): CloudSyncCheckOutcome {
        val uid = currentUidOrNull()
            ?: return CloudSyncCheckOutcome.Error(FirestoreErrorHandler.MSG_NEED_LOGIN)
        if (!firebaseAuthHelper.isNetworkAvailable()) {
            return CloudSyncCheckOutcome.Error(FirestoreErrorHandler.MSG_UNAVAILABLE)
        }
        return try {
            val localHasData = posRepository.hasAnyTransactionHistory()
            val (configRes, configOp) = BackupUploadCoordinator.executeWithPermissionRetry(
                operation = "GET",
                path = "users/$uid/config/main",
                transport = firebaseTransport,
                diagnostics = diagnosticsStore
            ) {
                mainConfigRef(currentUidOrNull() ?: throw NotSignedInException()).get(Source.SERVER).await().exists()
            }
            if (configRes.isFailure) return CloudSyncCheckOutcome.Error(configOp.message)

            val configExists = configRes.getOrDefault(false)
            val hasRemoteDays = runCatching {
                !daysCollection(currentUidOrNull() ?: throw NotSignedInException()).limit(1).get(Source.SERVER).await().isEmpty
            }.getOrDefault(false)
            val hasRemoteStockDays = runCatching {
                !stockDaysCollection(currentUidOrNull() ?: throw NotSignedInException()).limit(1).get(Source.SERVER).await().isEmpty
            }.getOrDefault(false)
            val hasRemoteKasDays = runCatching {
                !kasDaysCollection(currentUidOrNull() ?: throw NotSignedInException()).limit(1).get(Source.SERVER).await().isEmpty
            }.getOrDefault(false)
            val hasRemotePayrollDays = runCatching {
                !payrollDaysCollection(currentUidOrNull() ?: throw NotSignedInException()).limit(1).get(Source.SERVER).await().isEmpty
            }.getOrDefault(false)
            val cloudHasData = configExists || hasRemoteDays || hasRemoteStockDays || hasRemoteKasDays || hasRemotePayrollDays

            when {
                !localHasData && cloudHasData -> CloudSyncCheckOutcome.OfferRestoreEmptyLocal
                localHasData && cloudHasData -> CloudSyncCheckOutcome.OfferConflictBothHaveData
                else -> CloudSyncCheckOutcome.ReadyNormal
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val liveUid = currentUidOrNull()
            FirestoreErrorHandler.handleFirestoreError(e, "users/${liveUid ?: "-"}", "inspectCloudStateOnSignIn")
            CloudSyncCheckOutcome.Error(FirestoreErrorHandler.mapToIndonesianMessage(e, isSignedIn = liveUid != null))
        }
    }

    suspend fun uploadDirtyDaysAndConfig(
        forceOverwrite: Boolean = false,
        confirmAccountMismatch: Boolean = false,
        onProgress: (String) -> Unit = {}
    ): BackupUploadOutcome {
        val liveUidAtStart = currentUidOrNull()
        if (liveUidAtStart.isNullOrBlank()) {
            settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_NEED_LOGIN)
            return BackupUploadOutcome.NeedsLogin
        }
        val settings = settingsRepository.getSnapshot()
        if (BackupUploadCoordinator.isAccountMismatch(liveUidAtStart, settings.lastBackupUid) && !confirmAccountMismatch) {
            settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_ACCOUNT_MISMATCH)
            return BackupUploadOutcome.AccountMismatchConfirmationNeeded(settings.lastBackupUid!!)
        }
        if (!firebaseAuthHelper.isNetworkAvailable()) {
            settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_UNAVAILABLE)
            return BackupUploadOutcome.Error(FirestoreErrorHandler.MSG_UNAVAILABLE, retryable = true)
        }

        val dirtyDays = posRepository.getDirtyBusinessDates()
        return try {
            val conflictingDays = mutableListOf<String>()
            val dayBundles = mutableListOf<DayUploadBundle>()

            for (dayKey in dirtyDays) {
                val activeUid = currentUidOrNull()
                if (activeUid.isNullOrBlank()) {
                    settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_NEED_LOGIN)
                    return BackupUploadOutcome.NeedsLogin
                }
                val built = buildDayPayload(dayKey)
                val dayPath = "users/$activeUid/days/$dayKey"
                val (daySnapRes, daySnapOp) = BackupUploadCoordinator.executeWithPermissionRetry(
                    operation = "GET",
                    path = dayPath,
                    transport = firebaseTransport,
                    diagnostics = diagnosticsStore
                ) {
                    dayDocRef(currentUidOrNull() ?: throw NotSignedInException(), dayKey).get(Source.SERVER).await()
                }

                var precheckErr: DocumentOpResult? = null
                val dayDocWrite: BackupDocumentWrite? = if (daySnapRes.isFailure) {
                    precheckErr = daySnapOp
                    null
                } else {
                    val remoteSnap = daySnapRes.getOrNull()
                    val shouldUploadDayDoc = if (remoteSnap != null && remoteSnap.exists()) {
                        val remoteOrderCount = (remoteSnap.get("orderCount") as? Number)?.toInt() ?: 0
                        if (remoteOrderCount > 0 && (built.orderCount == 0 || built.orderCount < remoteOrderCount)) {
                            if (!forceOverwrite) {
                                conflictingDays.add(dayKey)
                                false
                            } else {
                                true
                            }
                        } else {
                            true
                        }
                    } else {
                        !built.isCompletelyEmpty
                    }
                    if (shouldUploadDayDoc) {
                        if (built.estimatedBytes > MAX_DOC_BYTES) {
                            precheckErr = DocumentOpResult(
                                path = dayPath,
                                operation = "SET",
                                success = false,
                                code = "INVALID_ARGUMENT",
                                message = FirestoreErrorHandler.MSG_INVALID_ARG,
                                retryable = false
                            )
                            diagnosticsStore.record(dayPath, "SET", false, "INVALID_ARGUMENT", "Data hari $dayKey melebihi batas ukuran 1 MiB")
                            null
                        } else {
                            BackupDocumentWrite(path = dayPath, data = built.data)
                        }
                    } else {
                        null
                    }
                }

                val stockChunks = buildStockDayChunks(dayKey)
                val stockWrites = if (stockChunks.isNotEmpty()) {
                    stockChunks.map { ch ->
                        BackupDocumentWrite(
                            path = userDocPath("stock_days", ch.docId) ?: throw NotSignedInException(),
                            data = ch.data
                        )
                    }
                } else {
                    val stPath = userDocPath("stock_days", dayKey) ?: throw NotSignedInException()
                    val (stSnapRes, _) = BackupUploadCoordinator.executeWithPermissionRetry(
                        operation = "GET",
                        path = stPath,
                        transport = firebaseTransport,
                        diagnostics = diagnosticsStore
                    ) {
                        stockDayDocRef(currentUidOrNull() ?: throw NotSignedInException(), dayKey).get(Source.SERVER).await()
                    }
                    if (stSnapRes.getOrNull()?.exists() == true) {
                        val empty = buildEmptyStockChunk(dayKey)
                        listOf(BackupDocumentWrite(path = stPath, data = empty.data))
                    } else {
                        emptyList()
                    }
                }

                val kasChunks = buildKasDayChunks(dayKey)
                val kasWrites = if (kasChunks.isNotEmpty()) {
                    kasChunks.map { ch ->
                        BackupDocumentWrite(
                            path = userDocPath("kas_days", ch.docId) ?: throw NotSignedInException(),
                            data = ch.data
                        )
                    }
                } else {
                    val ksPath = userDocPath("kas_days", dayKey) ?: throw NotSignedInException()
                    val (ksSnapRes, _) = BackupUploadCoordinator.executeWithPermissionRetry(
                        operation = "GET",
                        path = ksPath,
                        transport = firebaseTransport,
                        diagnostics = diagnosticsStore
                    ) {
                        kasDayDocRef(currentUidOrNull() ?: throw NotSignedInException(), dayKey).get(Source.SERVER).await()
                    }
                    if (ksSnapRes.getOrNull()?.exists() == true) {
                        val empty = buildEmptyKasChunk(dayKey)
                        listOf(BackupDocumentWrite(path = ksPath, data = empty.data))
                    } else {
                        emptyList()
                    }
                }

                val payrollChunks = buildPayrollDayChunks(dayKey)
                val payrollWrites = if (payrollChunks.isNotEmpty()) {
                    payrollChunks.map { ch ->
                        BackupDocumentWrite(
                            path = userDocPath("payroll_days", ch.docId) ?: throw NotSignedInException(),
                            data = ch.data
                        )
                    }
                } else {
                    val prPath = userDocPath("payroll_days", dayKey) ?: throw NotSignedInException()
                    val (prSnapRes, _) = BackupUploadCoordinator.executeWithPermissionRetry(
                        operation = "GET",
                        path = prPath,
                        transport = firebaseTransport,
                        diagnostics = diagnosticsStore
                    ) {
                        payrollDayDocRef(currentUidOrNull() ?: throw NotSignedInException(), dayKey).get(Source.SERVER).await()
                    }
                    if (prSnapRes.getOrNull()?.exists() == true) {
                        val empty = buildEmptyPayrollChunk(dayKey)
                        listOf(BackupDocumentWrite(path = prPath, data = empty.data))
                    } else {
                        emptyList()
                    }
                }

                dayBundles.add(
                    DayUploadBundle(
                        businessDate = dayKey,
                        dayDoc = dayDocWrite,
                        stockDocs = stockWrites,
                        kasDocs = kasWrites,
                        payrollDocs = payrollWrites,
                        precheckError = precheckErr
                    )
                )
            }

            if (conflictingDays.isNotEmpty() && !forceOverwrite) {
                return BackupUploadOutcome.OverwriteConfirmationNeeded(conflictingDays)
            }

            onProgress("Mengunggah pengaturan, menu & resep...")
            val snapshot = posRepository.exportSnapshot()
            val configMap = buildMainConfigMap(snapshot, settings)
            val mainPath = userDocPath("config", "main")
                ?: return BackupUploadOutcome.NeedsLogin.also {
                    settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_NEED_LOGIN)
                }

            var qrisSkippedTooLarge = false
            val qrisPrepared = withContext(Dispatchers.IO) {
                prepareQrisPayload(settings.qrisImagePath, settings.qrisMode, settings.qrisPayload)
            }
            val qrisMap = if (qrisPrepared == null && !settings.qrisImagePath.isNullOrBlank() && File(settings.qrisImagePath).exists()) {
                qrisSkippedTooLarge = true
                mapOf(
                    "imageBase64" to "",
                    "mimeType" to "",
                    "sizeBytes" to 0L,
                    "qrisMode" to settings.qrisMode,
                    "qrisPayload" to (settings.qrisPayload ?: ""),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            } else if (qrisPrepared != null) {
                qrisPrepared
            } else {
                mapOf(
                    "imageBase64" to "",
                    "mimeType" to "",
                    "sizeBytes" to 0L,
                    "qrisMode" to settings.qrisMode,
                    "qrisPayload" to (settings.qrisPayload ?: ""),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            }
            val qrisPath = userDocPath("config", "qris")
                ?: return BackupUploadOutcome.NeedsLogin.also {
                    settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_NEED_LOGIN)
                }

            val configDocs = listOf(
                BackupDocumentWrite(path = mainPath, data = configMap),
                BackupDocumentWrite(path = qrisPath, data = qrisMap)
            )

            val summary = BackupUploadCoordinator.runUpload(
                transport = firebaseTransport,
                diagnostics = diagnosticsStore,
                lastBackupUid = settings.lastBackupUid,
                confirmAccountMismatch = confirmAccountMismatch,
                configDocs = configDocs,
                dayBundles = dayBundles,
                onDayAcked = { dayKey ->
                    posRepository.markDayServerAcked(dayKey, System.currentTimeMillis())
                },
                onDayKeepDirty = { dayKey ->
                    posRepository.markDayDirty(dayKey)
                },
                onProgress = onProgress
            )

            when {
                summary.needsLogin -> {
                    settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_NEED_LOGIN)
                    BackupUploadOutcome.NeedsLogin
                }
                summary.accountMismatchLastUid != null -> {
                    settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_ACCOUNT_MISMATCH)
                    BackupUploadOutcome.AccountMismatchConfirmationNeeded(summary.accountMismatchLastUid)
                }
                summary.anyFailure -> {
                    val errMsg = summary.firstErrorMessage ?: "Sebagian dokumen gagal diunggah (lihat Diagnosa)"
                    val statusMsg = if (summary.failedDays.isNotEmpty()) {
                        "$errMsg (${summary.failedDays.size} hari menunggu)"
                    } else {
                        errMsg
                    }
                    settingsRepository.setLastBackupStatus(statusMsg)
                    BackupUploadOutcome.Error(statusMsg, retryable = summary.anyRetryable)
                }
                else -> {
                    val finalAckTime = System.currentTimeMillis()
                    val statusMsg = if (qrisSkippedTooLarge) {
                        "Berhasil (QRIS >500 KB dilewati)"
                    } else {
                        "Berhasil"
                    }
                    settingsRepository.setLastBackup(finalAckTime, statusMsg)
                    currentUidOrNull()?.let { settingsRepository.setLastBackupUid(it) }
                    BackupUploadOutcome.Success(
                        uploadedDays = summary.uploadedDayCount,
                        ackedAtMillis = finalAckTime,
                        qrisSkippedTooLarge = qrisSkippedTooLarge
                    )
                }
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val liveUid = currentUidOrNull()
            FirestoreErrorHandler.handleFirestoreError(e, "users/${liveUid ?: "-"}", "uploadDirtyDaysAndConfig")
            val msg = FirestoreErrorHandler.mapToIndonesianMessage(e, isSignedIn = liveUid != null)
            settingsRepository.setLastBackupStatus(msg)
            BackupUploadOutcome.Error(msg, retryable = FirestoreErrorHandler.isRetryableError(e))
        }
    }

    suspend fun restoreFromCloud(
        confirmAccountMismatch: Boolean = false,
        onProgress: (String) -> Unit = {}
    ): Result<Int> {
        val startUid = currentUidOrNull()
        if (startUid.isNullOrBlank()) {
            settingsRepository.setLastBackupStatus(FirestoreErrorHandler.MSG_NEED_LOGIN)
            return Result.failure(NotSignedInException())
        }
        val settings = settingsRepository.getSnapshot()
        if (BackupUploadCoordinator.isAccountMismatch(startUid, settings.lastBackupUid) && !confirmAccountMismatch) {
            return Result.failure(IllegalStateException(FirestoreErrorHandler.MSG_ACCOUNT_MISMATCH))
        }
        if (!firebaseAuthHelper.isNetworkAvailable()) {
            return Result.failure(NoNetworkException())
        }

        return try {
            onProgress("Mengunduh menu, resep & pengaturan...")
            val mainPath = userDocPath("config", "main") ?: throw NotSignedInException()
            val (mainRes, mainOp) = BackupUploadCoordinator.executeWithPermissionRetry(
                operation = "GET",
                path = mainPath,
                transport = firebaseTransport,
                diagnostics = diagnosticsStore
            ) {
                mainConfigRef(currentUidOrNull() ?: throw NotSignedInException()).get(Source.SERVER).await()
            }
            if (mainRes.isFailure) return Result.failure(IllegalStateException(mainOp.message))
            val mainSnap = mainRes.getOrThrow()
            if (!mainSnap.exists()) {
                return Result.failure(CorruptedBackupException("Belum ada data backup di cloud"))
            }

            val parsedConfig = parseMainConfig(mainSnap)

            onProgress("Mengunduh gambar & konfigurasi QRIS...")
            val qrisDocPath = userDocPath("config", "qris") ?: throw NotSignedInException()
            val (qrisRes, qrisOp) = BackupUploadCoordinator.executeWithPermissionRetry(
                operation = "GET",
                path = qrisDocPath,
                transport = firebaseTransport,
                diagnostics = diagnosticsStore
            ) {
                qrisConfigRef(currentUidOrNull() ?: throw NotSignedInException()).get(Source.SERVER).await()
            }
            if (qrisRes.isFailure) return Result.failure(IllegalStateException(qrisOp.message))
            val qrisSnap = qrisRes.getOrThrow()
            val qrisBase64 = if (qrisSnap.exists()) {
                qrisSnap.getString("imageBase64")?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            val restoredQrisMode = if (qrisSnap.exists()) {
                qrisSnap.getString("qrisMode")?.takeIf { it in com.example.data.local.QrisMode.ALL }
                    ?: com.example.data.local.QrisMode.STATIS
            } else {
                com.example.data.local.QrisMode.STATIS
            }
            val restoredQrisPayload = if (qrisSnap.exists()) {
                qrisSnap.getString("qrisPayload")?.takeIf { it.isNotBlank() }
            } else {
                null
            }
            if (qrisBase64 != null) {
                runCatching { Base64.decode(qrisBase64, Base64.DEFAULT) }
                    .getOrElse { throw CorruptedBackupException("Gambar QRIS cloud rusak") }
            }

            val allDayDocs = mutableListOf<DocumentSnapshot>()
            var lastDoc: DocumentSnapshot? = null
            var batchNum = 0
            while (true) {
                batchNum++
                onProgress("Mengunduh riwayat hari (tahap $batchNum)...")
                var query = daysCollection(currentUidOrNull() ?: throw NotSignedInException())
                    .orderBy(FieldPath.documentId())
                    .limit(100)
                if (lastDoc != null) {
                    query = query.startAfter(lastDoc)
                }
                val snap = query.get(Source.SERVER).await()
                if (snap.isEmpty) break
                allDayDocs.addAll(snap.documents)
                if (snap.documents.size < 100) break
                lastDoc = snap.documents.last()
            }

            val allStockDayDocs = mutableListOf<DocumentSnapshot>()
            var lastStockDoc: DocumentSnapshot? = null
            var stockBatchNum = 0
            while (true) {
                stockBatchNum++
                onProgress("Mengunduh riwayat stok (tahap $stockBatchNum)...")
                var query = stockDaysCollection(currentUidOrNull() ?: throw NotSignedInException())
                    .orderBy(FieldPath.documentId())
                    .limit(100)
                if (lastStockDoc != null) {
                    query = query.startAfter(lastStockDoc)
                }
                val snap = query.get(Source.SERVER).await()
                if (snap.isEmpty) break
                allStockDayDocs.addAll(snap.documents)
                if (snap.documents.size < 100) break
                lastStockDoc = snap.documents.last()
            }

            val allKasDayDocs = mutableListOf<DocumentSnapshot>()
            var lastKasDoc: DocumentSnapshot? = null
            var kasBatchNum = 0
            while (true) {
                kasBatchNum++
                onProgress("Mengunduh riwayat kas (tahap $kasBatchNum)...")
                var query = kasDaysCollection(currentUidOrNull() ?: throw NotSignedInException())
                    .orderBy(FieldPath.documentId())
                    .limit(100)
                if (lastKasDoc != null) {
                    query = query.startAfter(lastKasDoc)
                }
                val snap = query.get(Source.SERVER).await()
                if (snap.isEmpty) break
                allKasDayDocs.addAll(snap.documents)
                if (snap.documents.size < 100) break
                lastKasDoc = snap.documents.last()
            }

            val allPayrollDayDocs = mutableListOf<DocumentSnapshot>()
            var lastPayrollDoc: DocumentSnapshot? = null
            var payrollBatchNum = 0
            while (true) {
                payrollBatchNum++
                onProgress("Mengunduh riwayat gaji (tahap $payrollBatchNum)...")
                var query = payrollDaysCollection(currentUidOrNull() ?: throw NotSignedInException())
                    .orderBy(FieldPath.documentId())
                    .limit(100)
                if (lastPayrollDoc != null) {
                    query = query.startAfter(lastPayrollDoc)
                }
                val snap = query.get(Source.SERVER).await()
                if (snap.isEmpty) break
                allPayrollDayDocs.addAll(snap.documents)
                if (snap.documents.size < 100) break
                lastPayrollDoc = snap.documents.last()
            }

            onProgress("Memvalidasi data (${allDayDocs.size} hari)...")
            val orders = mutableListOf<OrderEntity>()
            val orderLines = mutableListOf<OrderLineEntity>()
            val orderLineVariants = mutableListOf<OrderLineVariantEntity>()
            val expenses = mutableListOf<ExpenseEntity>()
            val dailyCloses = mutableListOf<DailyCloseEntity>()
            val stockMovements = mutableListOf<StockMovementEntity>()
            val orderPayments = mutableListOf<OrderPaymentEntity>()
            val orderEdits = mutableListOf<OrderEditEntity>()
            val kasEntries = mutableListOf<KasEntryEntity>()
            val kasEntryEdits = mutableListOf<KasEntryEditEntity>()
            val dayOpens = mutableListOf<com.example.data.local.entity.DayOpenEntity>()
            val payrollPayouts = mutableListOf<PayrollPayoutEntity>()
            val payrollAdjustments = mutableListOf<PayrollAdjustmentEntity>()
            val orderPromos = mutableListOf<com.example.data.local.entity.OrderPromoEntity>()

            for (doc in allDayDocs) {
                parseDayDoc(
                    doc = doc,
                    ordersOut = orders,
                    linesOut = orderLines,
                    variantsOut = orderLineVariants,
                    expensesOut = expenses,
                    dailyClosesOut = dailyCloses,
                    orderPaymentsOut = orderPayments,
                    orderEditsOut = orderEdits,
                    orderPromosOut = orderPromos
                )
            }
            for (doc in allStockDayDocs) {
                parseStockDayDoc(doc, stockMovements)
            }
            for (doc in allKasDayDocs) {
                parseKasDayDoc(doc, kasEntries, kasEntryEdits, dayOpens)
            }
            for (doc in allPayrollDayDocs) {
                parsePayrollDayDoc(doc, payrollPayouts, payrollAdjustments)
            }

            validateSnapshotIntegrity(
                categories = parsedConfig.categories,
                menuItems = parsedConfig.menuItems,
                variantGroups = parsedConfig.variantGroups,
                variantOptions = parsedConfig.variantOptions,
                orders = orders,
                orderLines = orderLines,
                orderLineVariants = orderLineVariants,
                ingredients = parsedConfig.ingredients,
                recipeLines = parsedConfig.recipeLines,
                defaultCupIngredients = parsedConfig.defaultCupIngredients,
                variantOptionIngredients = parsedConfig.variantOptionIngredients,
                stockMovements = stockMovements,
                orderPayments = orderPayments,
                orderEdits = orderEdits,
                kasEntries = kasEntries,
                kasEntryEdits = kasEntryEdits,
                employees = parsedConfig.employees,
                payrollPayouts = payrollPayouts,
                payrollAdjustments = payrollAdjustments
            )

            val fullSnapshot = FullDatabaseSnapshot(
                categories = parsedConfig.categories,
                menuItems = parsedConfig.menuItems,
                variantGroups = parsedConfig.variantGroups,
                variantOptions = parsedConfig.variantOptions,
                menuItemVariantGroups = parsedConfig.crossRefs,
                orders = orders,
                orderLines = orderLines,
                orderLineVariants = orderLineVariants,
                expenses = expenses,
                dailyCloses = dailyCloses,
                ingredients = parsedConfig.ingredients,
                recipeLines = parsedConfig.recipeLines,
                defaultCupIngredients = parsedConfig.defaultCupIngredients,
                variantOptionIngredients = parsedConfig.variantOptionIngredients,
                stockMovements = stockMovements,
                orderPayments = orderPayments,
                orderEdits = orderEdits,
                kasEntries = kasEntries,
                kasEntryEdits = kasEntryEdits,
                employees = parsedConfig.employees,
                payrollPayouts = payrollPayouts,
                payrollAdjustments = payrollAdjustments,
                promoGroups = parsedConfig.promoGroups,
                promoGroupItems = parsedConfig.promoGroupItems,
                promos = parsedConfig.promos,
                orderPromos = orderPromos,
                dayOpens = dayOpens
            )

            onProgress("Menyimpan ke database lokal...")
            val restoredAt = System.currentTimeMillis()
            // Atomic single Room transaction: rolls back completely if any constraint fails,
            // recomputes ingredients.stockQtyMilli from stockMovements, and backfills missing order_payments.
            posRepository.replaceAllData(fullSnapshot, restoredAckedAtMillis = restoredAt)

            val qrisPath = withContext(Dispatchers.IO) {
                backupSerializer.restoreQrisImageFile(qrisBase64)
            }
            settingsRepository.setBoothName(parsedConfig.boothName)
            settingsRepository.setCutoffHour(parsedConfig.cutoffHour)
            settingsRepository.setQrisImagePath(qrisPath)
            settingsRepository.setQrisMode(restoredQrisMode)
            settingsRepository.setQrisPayload(restoredQrisPayload)
            settingsRepository.setStockEnabled(parsedConfig.stockEnabled)
            settingsRepository.setHppEnabled(parsedConfig.hppEnabled)
            settingsRepository.setLowStockCupThreshold(parsedConfig.lowStockCupThreshold)
            settingsRepository.setStockForecastWindowDays(parsedConfig.stockForecastWindowDays)
            settingsRepository.setStockShoppingDays(parsedConfig.stockShoppingDays)
            settingsRepository.setStockShoppingBufferPct(parsedConfig.stockShoppingBufferPct)
            settingsRepository.setPriceUpdateMode(parsedConfig.priceUpdateMode)
            settingsRepository.setPriceUpdateThresholdPct(parsedConfig.priceUpdateThresholdPct)
            settingsRepository.setCostBasis(parsedConfig.costBasis)
            settingsRepository.setAppearance(parsedConfig.appearance)
            settingsRepository.setKasEnabled(parsedConfig.kasEnabled)
            settingsRepository.setKasStartAtMillis(parsedConfig.kasStartAtMillis)
            settingsRepository.setPayrollEnabled(parsedConfig.payrollEnabled)
            settingsRepository.setPayrollRounding(parsedConfig.payrollRounding)
            settingsRepository.setQrisSoundEnabled(parsedConfig.qrisSoundEnabled)
            settingsRepository.setQrisSoundPrefix(parsedConfig.qrisSoundPrefix)
            settingsRepository.setQrisSoundRepeatCount(parsedConfig.qrisSoundRepeatCount)
            settingsRepository.setQrisSoundPackages(parsedConfig.qrisSoundPackages.toSet())
            settingsRepository.setQrisPaymentKeywords(parsedConfig.qrisPaymentKeywords)
            settingsRepository.setQrisIgnoreKeywords(parsedConfig.qrisIgnoreKeywords)
            settingsRepository.setQrisBalanceMarkers(parsedConfig.qrisBalanceMarkers)
            settingsRepository.setQrisAutoConfirmEnabled(parsedConfig.qrisAutoConfirmEnabled)
            settingsRepository.setQrisActiveHours(
                enabled = parsedConfig.qrisActiveHoursEnabled,
                startMinute = parsedConfig.qrisActiveStartMinute,
                endMinute = parsedConfig.qrisActiveEndMinute
            )
            settingsRepository.setQrisReliableModeEnabled(parsedConfig.qrisReliableModeEnabled)
            settingsRepository.setQrisVoiceSource(parsedConfig.qrisVoiceSource)
            settingsRepository.setQrisSystemVoiceName(parsedConfig.qrisSystemVoiceName)
            settingsRepository.setQrisVoicePitch(parsedConfig.qrisVoicePitch)
            settingsRepository.setQrisVoiceSpeed(parsedConfig.qrisVoiceSpeed)
            settingsRepository.setQrisChimeEnabled(parsedConfig.qrisChimeEnabled)
            settingsRepository.setQrisPrefixEnabled(parsedConfig.qrisPrefixEnabled)
            settingsRepository.setQrisGapMs(parsedConfig.qrisGapMs)
            settingsRepository.setQrisVoiceGain(parsedConfig.qrisVoiceGain)
            settingsRepository.setQrisMinVolumeEnabled(parsedConfig.qrisMinVolumeEnabled)
            settingsRepository.setPromoEnabled(parsedConfig.promoEnabled)
            if (parsedConfig.remindersEncoded.isNotBlank()) {
                val restoredReminders = com.example.data.reminder.ReminderSettings.decode(parsedConfig.remindersEncoded)
                settingsRepository.setReminderSettings(restoredReminders)
            }
            settingsRepository.setLastBackup(restoredAt, "Dipulihkan dari cloud")
            currentUidOrNull()?.let { settingsRepository.setLastBackupUid(it) }

            Result.success(allDayDocs.size)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            val liveUid = currentUidOrNull()
            FirestoreErrorHandler.handleFirestoreError(e, "users/${liveUid ?: "-"}", "restoreFromCloud")
            diagnosticsStore.record(
                path = "users/${liveUid ?: "-"}/restore",
                operation = "GET",
                success = false,
                code = FirestoreErrorHandler.extractCode(e),
                message = e.message ?: "Gagal memulihkan dari cloud"
            )
            Result.failure(e)
        }
    }

    private suspend inline fun writeAndAwaitServerAck(
        collectionPath: String,
        docId: String,
        crossinline writeBlock: suspend () -> Unit
    ) {
        try {
            withTimeout(WRITE_TIMEOUT_MS) {
                writeBlock()
                db.waitForPendingWrites().await()
            }
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            FirestoreErrorHandler.handleFirestoreError(e, collectionPath, "setAndWaitServerAck", docId)
            throw e
        }
    }

    private suspend fun buildDayPayload(businessDayKey: String): DayUploadPayload {
        val ordersWithLines = posRepository.getDayOrdersWithLines(businessDayKey)
        val expenses = posRepository.getDayExpenses(businessDayKey)
        val dailyClose = posRepository.getDayDailyClose(businessDayKey)
        val orderPayments = posRepository.getDayOrderPayments(businessDayKey)
        val orderEdits = posRepository.getDayOrderEdits(businessDayKey)
        val orderPromos = posRepository.getDayOrderPromos(businessDayKey)

        val orderMaps = ordersWithLines.map { ow ->
            val o = ow.order
            buildMap<String, Any> {
                put("id", o.id)
                put("orderNumber", o.orderNumber)
                put("businessDayKey", o.businessDayKey)
                put("createdAtMillis", o.createdAtMillis)
                put("paymentMethod", o.paymentMethod)
                put("totalAmount", o.totalAmount)
                put("cashReceived", o.cashReceived)
                put("changeAmount", o.changeAmount)
                put("isCompleted", o.isCompleted)
                o.completedAtMillis?.let { put("completedAtMillis", it) }
                put("isVoided", o.isVoided)
                o.voidedAtMillis?.let { put("voidedAtMillis", it) }
                o.voidReason?.let { put("voidReason", it) }
                o.editedAt?.let { put("editedAt", it) }
                put("editCount", o.editCount)
                put(
                    "lines",
                    ow.lines.map { lw ->
                        val l = lw.line
                        buildMap<String, Any> {
                            put("id", l.id)
                            put("orderId", l.orderId)
                            put("menuItemId", l.menuItemId)
                            put("itemNameSnapshot", l.itemNameSnapshot)
                            put("unitPriceSnapshot", l.unitPriceSnapshot)
                            put("quantity", l.quantity)
                            put("lineTotalSnapshot", l.lineTotalSnapshot)
                            l.unitCogs?.let { put("unitCogs", it) }
                            if (l.discountAmount != 0L) put("discountAmount", l.discountAmount)
                            if (l.freeUnits != 0) put("freeUnits", l.freeUnits)
                            l.promoId?.let { put("promoId", it) }
                            l.promoNameSnapshot?.let { put("promoNameSnapshot", it) }
                            put(
                                "variants",
                                lw.variants.map { v ->
                                    mapOf(
                                        "id" to v.id,
                                        "orderLineId" to v.orderLineId,
                                        "variantGroupId" to v.variantGroupId,
                                        "variantOptionId" to v.variantOptionId,
                                        "groupNameSnapshot" to v.groupNameSnapshot,
                                        "optionNameSnapshot" to v.optionNameSnapshot,
                                        "priceDeltaSnapshot" to v.priceDeltaSnapshot
                                    )
                                }
                            )
                        }
                    }
                )
            }
        }

        val expenseMaps = expenses.map { e ->
            mapOf(
                "id" to e.id,
                "businessDayKey" to e.businessDayKey,
                "createdAtMillis" to e.createdAtMillis,
                "amount" to e.amount,
                "note" to e.note,
                "paidFrom" to e.paidFrom
            )
        }

        val dailyCloseMap = dailyClose?.let { dc ->
            buildMap<String, Any> {
                put("id", dc.id)
                put("businessDayKey", dc.businessDayKey)
                put("closedAtMillis", dc.closedAtMillis)
                put("totalCups", dc.totalCups)
                put("totalOmzet", dc.totalOmzet)
                put("transactionCount", dc.transactionCount)
                put("tunaiTotal", dc.tunaiTotal)
                put("qrisTotal", dc.qrisTotal)
                put("expenseTotal", dc.expenseTotal)
                put("estimatedProfit", dc.estimatedProfit)
                put("editedAfterClose", dc.editedAfterClose)
                dc.editedAfterCloseAt?.let { put("editedAfterCloseAt", it) }
            }
        }

        val paymentMaps = orderPayments.map { p ->
            buildMap<String, Any> {
                put("id", p.id)
                put("orderId", p.orderId)
                put("method", p.method)
                put("amount", p.amount)
                put("type", p.type)
                p.tendered?.let { put("tendered", it) }
                put("createdAtMillis", p.createdAtMillis)
            }
        }

        val editMaps = orderEdits.map { e ->
            buildMap<String, Any> {
                put("id", e.id)
                put("orderId", e.orderId)
                put("editedAtMillis", e.editedAtMillis)
                put("beforeJson", e.beforeJson)
                put("afterJson", e.afterJson)
                put("totalBefore", e.totalBefore)
                put("totalAfter", e.totalAfter)
                e.note?.let { put("note", it) }
            }
        }

        val omzetTotal = ordersWithLines
            .filter { !it.order.isVoided }
            .sumOf { it.order.totalAmount }
            .coerceAtLeast(0L)

        val payload = buildMap<String, Any> {
            put("businessDate", businessDayKey)
            put("orders", orderMaps)
            put("expenses", expenseMaps)
            if (dailyCloseMap != null) {
                put("dailyClose", dailyCloseMap)
            }
            if (paymentMaps.isNotEmpty()) {
                put("orderPayments", paymentMaps)
            }
            if (editMaps.isNotEmpty()) {
                put("orderEdits", editMaps)
            }
            if (orderPromos.isNotEmpty()) {
                put(
                    "orderPromos",
                    orderPromos.map { op ->
                        buildMap<String, Any> {
                            put("id", op.id)
                            put("orderId", op.orderId)
                            op.promoId?.let { put("promoId", it) }
                            put("promoNameSnapshot", op.promoNameSnapshot)
                            put("buyQtySnapshot", op.buyQtySnapshot)
                            put("freeQtySnapshot", op.freeQtySnapshot)
                            put("applications", op.applications)
                            put("freeUnits", op.freeUnits)
                            put("discountAmount", op.discountAmount)
                            put("createdAtMillis", op.createdAtMillis)
                        }
                    }
                )
            }
            put("appVersion", BuildConfig.VERSION_NAME.ifBlank { "1.0" })
            put("orderCount", ordersWithLines.size)
            put("omzetTotal", omzetTotal)
            put("updatedAt", FieldValue.serverTimestamp())
        }

        val estimatedBytes = payload.toString().toByteArray(Charsets.UTF_8).size
        return DayUploadPayload(
            businessDate = businessDayKey,
            orderCount = ordersWithLines.size,
            isCompletelyEmpty = ordersWithLines.isEmpty() && expenses.isEmpty() && dailyClose == null &&
                orderPayments.isEmpty() && orderEdits.isEmpty(),
            estimatedBytes = estimatedBytes,
            data = payload
        )
    }

    private suspend fun buildStockDayChunks(businessDate: String): List<StockDayUploadChunk> {
        val movements = posRepository.getDayStockMovements(businessDate)
        if (movements.isEmpty()) return emptyList()

        val movementMaps = movements.map { m ->
            buildMap<String, Any> {
                put("id", m.id)
                put("ingredientId", m.ingredientId)
                put("qtyMilli", m.qtyMilli)
                put("type", m.type)
                m.orderId?.let { put("orderId", it) }
                m.orderLineId?.let { put("orderLineId", it) }
                m.totalPrice?.let { put("totalPrice", it) }
                put("note", m.note)
                put("businessDate", m.businessDate)
                put("createdAtMillis", m.createdAtMillis)
                m.paidFrom?.let { put("paidFrom", it) }
            }
        }

        val chunks = mutableListOf<List<Map<String, Any>>>()
        var current = mutableListOf<Map<String, Any>>()
        var currentBytes = 512

        for (item in movementMaps) {
            val itemBytes = item.toString().toByteArray(Charsets.UTF_8).size + 32
            if (current.isNotEmpty() && currentBytes + itemBytes > MAX_STOCK_DOC_BYTES) {
                chunks.add(current)
                current = mutableListOf()
                currentBytes = 512
            }
            current.add(item)
            currentBytes += itemBytes
        }
        if (current.isNotEmpty()) {
            chunks.add(current)
        }

        val totalParts = chunks.size
        val appVer = BuildConfig.VERSION_NAME.ifBlank { "1.0" }
        return chunks.mapIndexed { idx, list ->
            val partNum = idx + 1
            val docId = if (partNum == 1) businessDate else "${businessDate}_p$partNum"
            StockDayUploadChunk(
                docId = docId,
                data = mapOf(
                    "businessDate" to businessDate,
                    "movements" to list,
                    "movementCount" to list.size,
                    "partIndex" to partNum,
                    "partCount" to totalParts,
                    "appVersion" to appVer,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
        }
    }

    private fun buildEmptyStockChunk(businessDate: String): StockDayUploadChunk {
        val appVer = BuildConfig.VERSION_NAME.ifBlank { "1.0" }
        return StockDayUploadChunk(
            docId = businessDate,
            data = mapOf(
                "businessDate" to businessDate,
                "movements" to emptyList<Map<String, Any>>(),
                "movementCount" to 0,
                "partIndex" to 1,
                "partCount" to 1,
                "appVersion" to appVer,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
    }

    private suspend fun buildKasDayChunks(businessDate: String): List<KasDayUploadChunk> {
        val entries = posRepository.getDayKasEntries(businessDate)
        val edits = posRepository.getDayKasEntryEdits(businessDate)
        val dayOpen = posRepository.getDayOpenOnce(businessDate)
        if (entries.isEmpty() && edits.isEmpty() && dayOpen == null) return emptyList()
        val dayOpenMap: Map<String, Any>? = dayOpen?.let { d ->
            buildMap {
                put("businessDate", d.businessDate)
                put("openedAtMillis", d.openedAtMillis)
                put("expectedCash", d.expectedCash)
                put("countedCash", d.countedCash)
                d.expectedQris?.let { put("expectedQris", it) }
                d.countedQris?.let { put("countedQris", it) }
                put("diffCash", d.diffCash)
                d.diffQris?.let { put("diffQris", it) }
                d.note?.let { put("note", it) }
                d.correctionKasEntryId?.let { put("correctionKasEntryId", it) }
            }
        }

        val entryMaps = entries.map { e ->
            buildMap<String, Any> {
                put("id", e.id)
                put("account", e.account)
                put("amount", e.amount)
                put("type", e.type)
                put("note", e.note)
                e.orderId?.let { put("orderId", it) }
                e.expenseId?.let { put("expenseId", it) }
                e.stockMovementId?.let { put("stockMovementId", it) }
                e.payrollPayoutId?.let { put("payrollPayoutId", it) }
                e.transferGroupId?.let { put("transferGroupId", it) }
                put("deleted", e.deleted)
                put("createdAtMillis", e.createdAtMillis)
                put("businessDate", e.businessDate)
                e.editedAtMillis?.let { put("editedAtMillis", it) }
            }
        }

        val editMapsByEntryId = edits.groupBy { it.entryId }.mapValues { (_, list) ->
            list.map { ed ->
                mapOf(
                    "id" to ed.id,
                    "entryId" to ed.entryId,
                    "editedAtMillis" to ed.editedAtMillis,
                    "beforeJson" to ed.beforeJson,
                    "afterJson" to ed.afterJson
                )
            }
        }

        val chunks = mutableListOf<Pair<List<Map<String, Any>>, List<Map<String, Any>>>>()
        var currentEntries = mutableListOf<Map<String, Any>>()
        var currentEdits = mutableListOf<Map<String, Any>>()
        var currentBytes = 512

        for (entryMap in entryMaps) {
            val entryId = (entryMap["id"] as? Long) ?: 0L
            val relatedEdits = editMapsByEntryId[entryId].orEmpty()
            val itemBytes = entryMap.toString().toByteArray(Charsets.UTF_8).size +
                relatedEdits.sumOf { it.toString().toByteArray(Charsets.UTF_8).size } + 64
            if (currentEntries.isNotEmpty() && currentBytes + itemBytes > MAX_KAS_DOC_BYTES) {
                chunks.add(currentEntries to currentEdits)
                currentEntries = mutableListOf()
                currentEdits = mutableListOf()
                currentBytes = 512
            }
            currentEntries.add(entryMap)
            currentEdits.addAll(relatedEdits)
            currentBytes += itemBytes
        }
        if (currentEntries.isNotEmpty() || currentEdits.isNotEmpty() || chunks.isEmpty()) {
            chunks.add(currentEntries to currentEdits)
        }

        val totalParts = chunks.size
        val appVer = BuildConfig.VERSION_NAME.ifBlank { "1.0" }
        return chunks.mapIndexed { idx, (entryList, editList) ->
            val partNum = idx + 1
            val docId = if (partNum == 1) businessDate else "${businessDate}_p$partNum"
            KasDayUploadChunk(
                docId = docId,
                data = buildMap {
                    put("businessDate", businessDate)
                    put("entries", entryList)
                    if (editList.isNotEmpty()) put("entryEdits", editList)
                    if (partNum == 1 && dayOpenMap != null) put("dayOpen", dayOpenMap)
                    put("entryCount", entryList.size)
                    put("partIndex", partNum)
                    put("partCount", totalParts)
                    put("appVersion", appVer)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
            )
        }
    }

    private fun buildEmptyKasChunk(businessDate: String): KasDayUploadChunk {
        val appVer = BuildConfig.VERSION_NAME.ifBlank { "1.0" }
        return KasDayUploadChunk(
            docId = businessDate,
            data = mapOf(
                "businessDate" to businessDate,
                "entries" to emptyList<Map<String, Any>>(),
                "entryCount" to 0,
                "partIndex" to 1,
                "partCount" to 1,
                "appVersion" to appVer,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
    }

    private suspend fun buildPayrollDayChunks(businessDate: String): List<PayrollDayUploadChunk> {
        val payouts = posRepository.getDayPayrollPayouts(businessDate)
        val adjustments = posRepository.getDayPayrollAdjustments(businessDate)
        if (payouts.isEmpty() && adjustments.isEmpty()) return emptyList()

        val adjMapsByPayout = adjustments.groupBy { it.payoutId }.mapValues { (_, list) ->
            list.map { a ->
                mapOf(
                    "id" to a.id,
                    "payoutId" to a.payoutId,
                    "label" to a.label,
                    "amount" to a.amount
                )
            }
        }

        val payoutMaps = payouts.map { p ->
            buildMap<String, Any> {
                put("id", p.id)
                put("employeeId", p.employeeId)
                put("periodStart", p.periodStart)
                put("periodEnd", p.periodEnd)
                put("periodType", p.periodType)
                p.workedDatesJson?.let { put("workedDatesJson", it) }
                put("baseProfit", p.baseProfit)
                put("percentBp", p.percentBp)
                put("computedAmount", p.computedAmount)
                put("adjustmentTotal", p.adjustmentTotal)
                put("finalAmount", p.finalAmount)
                p.paidFrom?.let { put("paidFrom", it) }
                put("paidAtMillis", p.paidAtMillis)
                put("businessDate", p.businessDate)
                p.kasEntryId?.let { put("kasEntryId", it) }
                put("status", p.status)
                p.note?.let { put("note", it) }
                p.cupsWithoutHpp?.let { put("cupsWithoutHpp", it) }
                put("createdAtMillis", p.createdAtMillis)
                p.voidedAtMillis?.let { put("voidedAtMillis", it) }
            }
        }

        val chunks = mutableListOf<Pair<List<Map<String, Any>>, List<Map<String, Any>>>>()
        var currentPayouts = mutableListOf<Map<String, Any>>()
        var currentAdjs = mutableListOf<Map<String, Any>>()
        var currentBytes = 512

        for (pm in payoutMaps) {
            val payoutId = (pm["id"] as? Long) ?: 0L
            val relatedAdjs = adjMapsByPayout[payoutId].orEmpty()
            val itemBytes = pm.toString().toByteArray(Charsets.UTF_8).size +
                relatedAdjs.sumOf { it.toString().toByteArray(Charsets.UTF_8).size } + 64
            if (currentPayouts.isNotEmpty() && currentBytes + itemBytes > MAX_PAYROLL_DOC_BYTES) {
                chunks.add(currentPayouts to currentAdjs)
                currentPayouts = mutableListOf()
                currentAdjs = mutableListOf()
                currentBytes = 512
            }
            currentPayouts.add(pm)
            currentAdjs.addAll(relatedAdjs)
            currentBytes += itemBytes
        }
        if (currentPayouts.isNotEmpty() || currentAdjs.isNotEmpty()) {
            chunks.add(currentPayouts to currentAdjs)
        }

        val totalParts = chunks.size
        val appVer = BuildConfig.VERSION_NAME.ifBlank { "1.0" }
        return chunks.mapIndexed { idx, (payoutList, adjList) ->
            val partNum = idx + 1
            val docId = if (partNum == 1) businessDate else "${businessDate}_p$partNum"
            PayrollDayUploadChunk(
                docId = docId,
                data = buildMap {
                    put("businessDate", businessDate)
                    put("payouts", payoutList)
                    if (adjList.isNotEmpty()) put("adjustments", adjList)
                    put("payoutCount", payoutList.size)
                    put("partIndex", partNum)
                    put("partCount", totalParts)
                    put("appVersion", appVer)
                    put("updatedAt", FieldValue.serverTimestamp())
                }
            )
        }
    }

    private fun buildEmptyPayrollChunk(businessDate: String): PayrollDayUploadChunk {
        val appVer = BuildConfig.VERSION_NAME.ifBlank { "1.0" }
        return PayrollDayUploadChunk(
            docId = businessDate,
            data = mapOf(
                "businessDate" to businessDate,
                "payouts" to emptyList<Map<String, Any>>(),
                "payoutCount" to 0,
                "partIndex" to 1,
                "partCount" to 1,
                "appVersion" to appVer,
                "updatedAt" to FieldValue.serverTimestamp()
            )
        )
    }

    private fun buildMainConfigMap(
        snapshot: FullDatabaseSnapshot,
        settings: AppSettings
    ): Map<String, Any> {
        return buildMap {
            put("schemaVersion", CURRENT_SCHEMA_VERSION)
            put("boothName", settings.boothName.take(100))
            put("cutoffHour", settings.cutoffHour.coerceIn(0, 23))
            put("stockEnabled", settings.stockEnabled)
            put("hppEnabled", settings.hppEnabled)
            put("lowStockCupThreshold", settings.lowStockCupThreshold.coerceAtLeast(1))
            put("stockForecastWindowDays", settings.stockForecastWindowDays)
            put("stockShoppingDays", settings.stockShoppingDays)
            put("stockShoppingBufferPct", settings.stockShoppingBufferPct)
            put("priceUpdateMode", settings.priceUpdateMode)
            put("priceUpdateThresholdPct", settings.priceUpdateThresholdPct)
            put("costBasis", settings.costBasis)
            put("appearanceStyle", settings.appearance.style.key)
            put("appearanceColorMode", settings.appearance.colorMode.key)
            put("appearanceScheduleStart", settings.appearance.scheduleStartMinute)
            put("appearanceScheduleEnd", settings.appearance.scheduleEndMinute)
            put("appearancePalette", settings.appearance.palette.key)
            put("appearanceCustomHue", settings.appearance.customHue.toDouble())
            put("appearanceCustomSaturation", settings.appearance.customSaturation.toDouble())
            put("appearanceDynamicColor", settings.appearance.dynamicColor)
            put("appearanceGlassOpacity", settings.appearance.clampedGlassOpacity().toDouble())
            settings.appearance.effects?.let { put("appearanceEffects", it.key) }
            put("appearanceContrast", settings.appearance.contrast.key)
            put("appearanceMotion", settings.appearance.motion.key)
            put("appearanceHapticsEnabled", settings.appearance.hapticsEnabled)
            put("kasEnabled", settings.kasEnabled)
            settings.kasStartAtMillis?.let { put("kasStartAtMillis", it) }
            put("payrollEnabled", settings.payrollEnabled)
            put("payrollRounding", settings.payrollRounding)
            put("qrisSoundEnabled", settings.qrisSoundEnabled)
            put("qrisSoundPrefix", settings.qrisSoundPrefix)
            put("qrisSoundRepeatCount", settings.qrisSoundRepeatCount.coerceIn(1, 3))
            put("qrisSoundPackages", settings.qrisSoundPackages.sorted())
            put("qrisPaymentKeywords", settings.qrisPaymentKeywords)
            put("qrisIgnoreKeywords", settings.qrisIgnoreKeywords)
            put("qrisBalanceMarkers", settings.qrisBalanceMarkers)
            put("qrisAutoConfirmEnabled", settings.qrisAutoConfirmEnabled)
            put("qrisActiveHoursEnabled", settings.qrisActiveHoursEnabled)
            put("qrisActiveStartMinute", settings.qrisActiveStartMinute.coerceIn(0, 1439))
            put("qrisActiveEndMinute", settings.qrisActiveEndMinute.coerceIn(0, 1439))
            put("qrisReliableModeEnabled", settings.qrisReliableModeEnabled)
            put("qrisVoiceSource", settings.qrisVoiceSource)
            settings.qrisSystemVoiceName?.let { put("qrisSystemVoiceName", it) }
            put("qrisVoicePitch", settings.qrisVoicePitch.toDouble())
            put("qrisVoiceSpeed", settings.qrisVoiceSpeed.toDouble())
            put("qrisChimeEnabled", settings.qrisChimeEnabled)
            put("qrisPrefixEnabled", settings.qrisPrefixEnabled)
            put("qrisGapMs", settings.qrisGapMs)
            put("qrisVoiceGain", settings.qrisVoiceGain.toDouble())
            put("qrisMinVolumeEnabled", settings.qrisMinVolumeEnabled)
            put("promoEnabled", settings.promoEnabled)
            put("remindersEncoded", settings.reminders.encode())
            put("categories", snapshot.categories.map { c ->
                mapOf(
                    "id" to c.id,
                    "name" to c.name,
                    "sortOrder" to c.sortOrder,
                    "isVisible" to c.isVisible
                )
            })
            put("menuItems", snapshot.menuItems.map { m ->
                buildMap<String, Any> {
                    put("id", m.id)
                    put("categoryId", m.categoryId)
                    put("name", m.name)
                    put("price", m.price)
                    put("sortOrder", m.sortOrder)
                    put("isHidden", m.isHidden)
                    put("hppMode", m.hppMode)
                    m.hppManual?.let { put("hppManual", it) }
                    put("otherCostPerCup", m.otherCostPerCup)
                    put("useDefaultCupIngredients", m.useDefaultCupIngredients)
                }
            })
            put("variantGroups", snapshot.variantGroups.map { g ->
                mapOf(
                    "id" to g.id,
                    "name" to g.name,
                    "selectionType" to g.selectionType,
                    "isRequired" to g.isRequired,
                    "sortOrder" to g.sortOrder
                )
            })
            put("variantOptions", snapshot.variantOptions.map { o ->
                mapOf(
                    "id" to o.id,
                    "groupId" to o.groupId,
                    "name" to o.name,
                    "priceDelta" to o.priceDelta,
                    "isDefault" to o.isDefault,
                    "sortOrder" to o.sortOrder,
                    "extraCost" to o.extraCost
                )
            })
            put("menuItemVariantGroups", snapshot.menuItemVariantGroups.map { r ->
                mapOf(
                    "menuItemId" to r.menuItemId,
                    "variantGroupId" to r.variantGroupId,
                    "sortOrder" to r.sortOrder
                )
            })
            put("ingredients", snapshot.ingredients.map { ing ->
                buildMap<String, Any> {
                    put("id", ing.id)
                    put("name", ing.name)
                    put("unitLabel", ing.unitLabel)
                    ing.unitCostX100?.let { put("unitCostX100", it) }
                    ing.minStockMilli?.let { put("minStockMilli", it) }
                    put("stockQtyMilli", ing.stockQtyMilli)
                    put("archived", ing.archived)
                    ing.packQtyMilli?.let { put("packQtyMilli", it) }
                    ing.costUpdatedAt?.let { put("costUpdatedAt", it) }
                    ing.costSource?.let { put("costSource", it) }
                    ing.priceUpdateOverride?.let { put("priceUpdateOverride", it) }
                }
            })
            put("recipeLines", snapshot.recipeLines.map { rl ->
                mapOf(
                    "menuItemId" to rl.menuItemId,
                    "ingredientId" to rl.ingredientId,
                    "qtyMilli" to rl.qtyMilli
                )
            })
            put("defaultCupIngredients", snapshot.defaultCupIngredients.map { dc ->
                mapOf(
                    "ingredientId" to dc.ingredientId,
                    "qtyMilli" to dc.qtyMilli
                )
            })
            put("variantOptionIngredients", snapshot.variantOptionIngredients.map { voi ->
                mapOf(
                    "variantOptionId" to voi.variantOptionId,
                    "ingredientId" to voi.ingredientId,
                    "deltaQtyMilli" to voi.deltaQtyMilli
                )
            })
            put("employees", snapshot.employees.map { emp ->
                buildMap<String, Any> {
                    put("id", emp.id)
                    put("name", emp.name)
                    emp.phone?.let { put("phone", it) }
                    put("defaultPercentBp", emp.defaultPercentBp)
                    put("defaultPeriodType", emp.defaultPeriodType)
                    emp.startDate?.let { put("startDate", it) }
                    emp.note?.let { put("note", it) }
                    put("archived", emp.archived)
                    put("createdAtMillis", emp.createdAtMillis)
                }
            })
            put("promoGroups", snapshot.promoGroups.map { g ->
                mapOf(
                    "id" to g.id,
                    "name" to g.name,
                    "createdAtMillis" to g.createdAtMillis
                )
            })
            put("promoGroupItems", snapshot.promoGroupItems.map { gi ->
                mapOf(
                    "promoGroupId" to gi.promoGroupId,
                    "menuItemId" to gi.menuItemId
                )
            })
            put("promos", snapshot.promos.map { p ->
                buildMap<String, Any> {
                    put("id", p.id)
                    put("name", p.name)
                    put("active", p.active)
                    put("buyGroupId", p.buyGroupId)
                    put("buyQty", p.buyQty)
                    put("freeGroupId", p.freeGroupId)
                    put("freeQty", p.freeQty)
                    p.maxFreePerOrder?.let { put("maxFreePerOrder", it) }
                    put("priority", p.priority)
                    p.startDate?.let { put("startDate", it) }
                    p.endDate?.let { put("endDate", it) }
                    p.daysOfWeek?.let { put("daysOfWeek", it) }
                    p.startHour?.let { put("startHour", it) }
                    p.endHour?.let { put("endHour", it) }
                    put("createdAtMillis", p.createdAtMillis)
                }
            })
            put("updatedAt", FieldValue.serverTimestamp())
        }
    }

    private fun prepareQrisPayload(
        qrisImagePath: String?,
        qrisMode: String,
        qrisPayloadStr: String?
    ): Map<String, Any>? {
        val file = qrisImagePath?.let { File(it) }?.takeIf { it.exists() && it.isFile } ?: return null
        val rawBytes = file.readBytes()
        val decoded = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size) ?: return null

        val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            @Suppress("DEPRECATION")
            Bitmap.CompressFormat.WEBP
        }

        try {
            var currentBitmap = decoded
            val qualities = listOf(85, 70, 55, 40)
            val maxDims = listOf(1024, 768, 512)

            for (maxDim in maxDims) {
                val scaled = scaleDownIfNeeded(currentBitmap, maxDim)
                if (scaled !== currentBitmap && currentBitmap !== decoded) {
                    currentBitmap.recycle()
                }
                currentBitmap = scaled

                for (q in qualities) {
                    val out = ByteArrayOutputStream()
                    currentBitmap.compress(format, q, out)
                    val compressed = out.toByteArray()
                    val b64 = Base64.encodeToString(compressed, Base64.NO_WRAP)
                    if (compressed.size <= MAX_QRIS_RAW_BYTES && b64.length <= MAX_QRIS_RAW_BYTES) {
                        return mapOf(
                            "imageBase64" to b64,
                            "mimeType" to "image/webp",
                            "sizeBytes" to compressed.size.toLong(),
                            "qrisMode" to qrisMode,
                            "qrisPayload" to (qrisPayloadStr ?: ""),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    }
                }
            }
            if (currentBitmap !== decoded) {
                currentBitmap.recycle()
            }
        } finally {
            decoded.recycle()
        }
        return null
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        val longest = maxOf(w, h)
        if (longest <= maxDim) return bitmap
        val ratio = maxDim.toFloat() / longest.toFloat()
        return Bitmap.createScaledBitmap(
            bitmap,
            (w * ratio).toInt().coerceAtLeast(1),
            (h * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseMainConfig(snap: DocumentSnapshot): ParsedMainConfig {
        val schemaVersion = (snap.get("schemaVersion") as? Number)?.toInt()
            ?: throw CorruptedBackupException("schemaVersion tidak ditemukan")
        if (schemaVersion < 1 || schemaVersion > CURRENT_SCHEMA_VERSION) {
            throw CorruptedBackupException("Versi schema ($schemaVersion) tidak didukung")
        }

        val boothName = snap.getString("boothName")?.takeIf { it.isNotBlank() } ?: "Nescaffee"
        val cutoffHour = (snap.get("cutoffHour") as? Number)?.toInt()
            ?: throw CorruptedBackupException("Jam pergantian hari tidak valid")
        if (cutoffHour !in 0..23) {
            throw CorruptedBackupException("Jam pergantian hari di luar rentang 0..23")
        }
        val stockEnabled = snap.getBoolean("stockEnabled") ?: false
        val hppEnabled = snap.getBoolean("hppEnabled") ?: false
        val lowStockCupThreshold = (snap.get("lowStockCupThreshold") as? Number)?.toInt()?.coerceAtLeast(1) ?: 5
        val stockForecastWindowDays = (snap.get("stockForecastWindowDays") as? Number)?.toInt()
            ?.let { if (it == 7 || it == 14 || it == 30) it else 14 } ?: 14
        val stockShoppingDays = (snap.get("stockShoppingDays") as? Number)?.toInt()?.coerceIn(1, 30) ?: 3
        val stockShoppingBufferPct = (snap.get("stockShoppingBufferPct") as? Number)?.toInt()?.coerceIn(0, 100) ?: 10
        val priceUpdateMode = snap.getString("priceUpdateMode")?.takeIf {
            it in com.example.data.local.entity.PriceUpdateMode.ALL
        } ?: com.example.data.local.entity.PriceUpdateMode.TANYA
        val priceUpdateThresholdPct = (snap.get("priceUpdateThresholdPct") as? Number)?.toInt()?.coerceIn(0, 100) ?: 5
        val costBasis = snap.getString("costBasis")?.takeIf {
            it in com.example.data.local.entity.CostBasis.ALL
        } ?: com.example.data.local.entity.CostBasis.TERAKHIR
        val appearance = com.example.ui.theme.AppearanceSettings(
            style = com.example.ui.theme.AppStyle.fromKey(snap.getString("appearanceStyle")),
            colorMode = com.example.ui.theme.ColorMode.fromKey(snap.getString("appearanceColorMode")),
            scheduleStartMinute = ((snap.get("appearanceScheduleStart") as? Number)?.toInt()
                ?: com.example.ui.theme.AppearanceSettings.DEFAULT_SCHEDULE_START_MINUTE).coerceIn(0, 1439),
            scheduleEndMinute = ((snap.get("appearanceScheduleEnd") as? Number)?.toInt()
                ?: com.example.ui.theme.AppearanceSettings.DEFAULT_SCHEDULE_END_MINUTE).coerceIn(0, 1439),
            palette = com.example.ui.theme.PalettePreset.fromKey(snap.getString("appearancePalette")),
            customHue = ((snap.get("appearanceCustomHue") as? Number)?.toFloat() ?: 19f).coerceIn(0f, 360f),
            customSaturation = ((snap.get("appearanceCustomSaturation") as? Number)?.toFloat() ?: 0.76f)
                .coerceIn(
                    com.example.ui.theme.AppearanceSettings.MIN_CUSTOM_SATURATION,
                    com.example.ui.theme.AppearanceSettings.MAX_CUSTOM_SATURATION
                ),
            dynamicColor = snap.getBoolean("appearanceDynamicColor") ?: false,
            glassOpacity = ((snap.get("appearanceGlassOpacity") as? Number)?.toFloat()
                ?: com.example.ui.theme.AppearanceSettings.DEFAULT_GLASS_OPACITY)
                .coerceIn(
                    com.example.ui.theme.AppearanceSettings.MIN_GLASS_OPACITY,
                    com.example.ui.theme.AppearanceSettings.MAX_GLASS_OPACITY
                ),
            effects = com.example.ui.theme.EffectLevel.fromKey(snap.getString("appearanceEffects")),
            contrast = com.example.ui.theme.ContrastMode.fromKey(snap.getString("appearanceContrast")),
            motion = com.example.ui.theme.MotionMode.fromKey(snap.getString("appearanceMotion")),
            hapticsEnabled = snap.getBoolean("appearanceHapticsEnabled") ?: true
        )
        val kasEnabled = snap.getBoolean("kasEnabled") ?: false
        val kasStartAtMillis = (snap.get("kasStartAtMillis") as? Number)?.toLong()
        val payrollEnabled = snap.getBoolean("payrollEnabled") ?: false
        val payrollRounding = snap.getString("payrollRounding") ?: PayrollRounding.TIDAK
        val qrisSoundEnabled = snap.getBoolean("qrisSoundEnabled") ?: false
        val qrisSoundPrefix = snap.getString("qrisSoundPrefix")?.takeIf { it.isNotBlank() }
            ?: com.example.data.local.QrisSoundDefaults.DEFAULT_PREFIX
        val qrisSoundRepeatCount = (snap.get("qrisSoundRepeatCount") as? Number)?.toInt()?.coerceIn(1, 3) ?: 1
        val qrisSoundPackages = (snap.get("qrisSoundPackages") as? List<*>)?.mapNotNull { it as? String } ?: emptyList()
        val qrisPaymentKeywords = (snap.get("qrisPaymentKeywords") as? List<*>)?.mapNotNull { it as? String }
            ?.takeIf { it.isNotEmpty() } ?: com.example.data.local.QrisSoundDefaults.PAYMENT_KEYWORDS
        val qrisIgnoreKeywords = (snap.get("qrisIgnoreKeywords") as? List<*>)?.mapNotNull { it as? String }
            ?: com.example.data.local.QrisSoundDefaults.IGNORE_KEYWORDS
        val qrisBalanceMarkers = (snap.get("qrisBalanceMarkers") as? List<*>)?.mapNotNull { it as? String }
            ?: com.example.data.local.QrisSoundDefaults.BALANCE_MARKERS
        val qrisAutoConfirmEnabled = snap.getBoolean("qrisAutoConfirmEnabled") ?: false
        val qrisActiveHoursEnabled = snap.getBoolean("qrisActiveHoursEnabled") ?: false
        val qrisActiveStartMinute = (snap.get("qrisActiveStartMinute") as? Number)?.toInt()?.coerceIn(0, 1439) ?: (6 * 60)
        val qrisActiveEndMinute = (snap.get("qrisActiveEndMinute") as? Number)?.toInt()?.coerceIn(0, 1439) ?: (22 * 60)
        val qrisReliableModeEnabled = snap.getBoolean("qrisReliableModeEnabled") ?: false
        val qrisVoiceSource = snap.getString("qrisVoiceSource")?.takeIf {
            it in com.example.data.local.QrisVoiceSource.ALL
        } ?: com.example.data.local.QrisVoiceSource.SYSTEM
        val qrisSystemVoiceName = snap.getString("qrisSystemVoiceName")?.takeIf { it.isNotBlank() }
        val qrisVoicePitch = (snap.get("qrisVoicePitch") as? Number)?.toFloat()?.coerceIn(0.7f, 1.4f) ?: 1.0f
        val qrisVoiceSpeed = (snap.get("qrisVoiceSpeed") as? Number)?.toFloat()?.coerceIn(0.7f, 1.3f) ?: 1.0f
        val qrisChimeEnabled = snap.getBoolean("qrisChimeEnabled") ?: true
        val qrisPrefixEnabled = snap.getBoolean("qrisPrefixEnabled") ?: true
        val qrisGapMs = (snap.get("qrisGapMs") as? Number)?.toInt()?.coerceIn(0, 200) ?: 60
        val qrisVoiceGain = (snap.get("qrisVoiceGain") as? Number)?.toFloat()?.coerceIn(1.0f, 2.0f) ?: 1.25f
        val qrisMinVolumeEnabled = snap.getBoolean("qrisMinVolumeEnabled") ?: false
        val promoEnabled = snap.getBoolean("promoEnabled") ?: false
        val remindersEncoded = snap.getString("remindersEncoded") ?: ""

        val categories = (snap.get("categories") as? List<Map<String, Any?>>).orEmpty().map { m ->
            CategoryEntity(
                id = m.reqLong("id"),
                name = m.reqString("name"),
                sortOrder = m.optInt("sortOrder", 0),
                isVisible = m.optBool("isVisible", true)
            )
        }
        val menuItems = (snap.get("menuItems") as? List<Map<String, Any?>>).orEmpty().map { m ->
            MenuItemEntity(
                id = m.reqLong("id"),
                categoryId = m.reqLong("categoryId"),
                name = m.reqString("name"),
                price = m.reqLong("price"),
                sortOrder = m.optInt("sortOrder", 0),
                isHidden = m.optBool("isHidden", false),
                hppMode = m.optString("hppMode") ?: HppMode.NONE,
                hppManual = m.optLongOrNull("hppManual"),
                otherCostPerCup = m.optLong("otherCostPerCup", 0L),
                useDefaultCupIngredients = m.optBool("useDefaultCupIngredients", true)
            )
        }
        val variantGroups = (snap.get("variantGroups") as? List<Map<String, Any?>>).orEmpty().map { m ->
            VariantGroupEntity(
                id = m.reqLong("id"),
                name = m.reqString("name"),
                selectionType = m.reqString("selectionType"),
                isRequired = m.optBool("isRequired", true),
                sortOrder = m.optInt("sortOrder", 0)
            )
        }
        val variantOptions = (snap.get("variantOptions") as? List<Map<String, Any?>>).orEmpty().map { m ->
            VariantOptionEntity(
                id = m.reqLong("id"),
                groupId = m.reqLong("groupId"),
                name = m.reqString("name"),
                priceDelta = m.optLong("priceDelta", 0L),
                isDefault = m.optBool("isDefault", false),
                sortOrder = m.optInt("sortOrder", 0),
                extraCost = m.optLong("extraCost", 0L)
            )
        }
        val crossRefs = (snap.get("menuItemVariantGroups") as? List<Map<String, Any?>>).orEmpty().map { m ->
            MenuItemVariantGroupCrossRef(
                menuItemId = m.reqLong("menuItemId"),
                variantGroupId = m.reqLong("variantGroupId"),
                sortOrder = m.optInt("sortOrder", 0)
            )
        }
        val ingredients = (snap.get("ingredients") as? List<Map<String, Any?>>).orEmpty().map { m ->
            IngredientEntity(
                id = m.reqLong("id"),
                name = m.reqString("name"),
                unitLabel = m.optString("unitLabel") ?: "sachet",
                unitCostX100 = m.optLongOrNull("unitCostX100"),
                minStockMilli = m.optLongOrNull("minStockMilli"),
                stockQtyMilli = m.optLong("stockQtyMilli", 0L),
                archived = m.optBool("archived", false),
                packQtyMilli = m.optLongOrNull("packQtyMilli"),
                costUpdatedAt = m.optLongOrNull("costUpdatedAt"),
                costSource = m.optString("costSource")?.takeIf { it in com.example.data.local.entity.IngredientCostSource.ALL },
                priceUpdateOverride = m.optString("priceUpdateOverride")?.takeIf { it in com.example.data.local.entity.PriceUpdateMode.ALL }
            )
        }
        val recipeLines = (snap.get("recipeLines") as? List<Map<String, Any?>>).orEmpty().map { m ->
            RecipeLineEntity(
                menuItemId = m.reqLong("menuItemId"),
                ingredientId = m.reqLong("ingredientId"),
                qtyMilli = m.reqLong("qtyMilli")
            )
        }
        val defaultCupIngredients = (snap.get("defaultCupIngredients") as? List<Map<String, Any?>>).orEmpty().map { m ->
            DefaultCupIngredientEntity(
                ingredientId = m.reqLong("ingredientId"),
                qtyMilli = m.reqLong("qtyMilli")
            )
        }
        val variantOptionIngredients = (snap.get("variantOptionIngredients") as? List<Map<String, Any?>>).orEmpty().map { m ->
            VariantOptionIngredientEntity(
                variantOptionId = m.reqLong("variantOptionId"),
                ingredientId = m.reqLong("ingredientId"),
                deltaQtyMilli = m.reqLong("deltaQtyMilli")
            )
        }
        val employees = (snap.get("employees") as? List<Map<String, Any?>>).orEmpty().map { m ->
            EmployeeEntity(
                id = m.reqLong("id"),
                name = m.reqString("name"),
                phone = m.optString("phone"),
                defaultPercentBp = m.reqLong("defaultPercentBp"),
                defaultPeriodType = m.optString("defaultPeriodType") ?: PayrollPeriodType.MINGGUAN,
                startDate = m.optString("startDate"),
                note = m.optString("note"),
                archived = m.optBool("archived", false),
                createdAtMillis = m.optLong("createdAtMillis", 0L)
            )
        }
        val promoGroups = (snap.get("promoGroups") as? List<Map<String, Any?>>).orEmpty().map { m ->
            com.example.data.local.entity.PromoGroupEntity(
                id = m.reqLong("id"),
                name = m.reqString("name"),
                createdAtMillis = m.optLong("createdAtMillis", 0L)
            )
        }
        val promoGroupItems = (snap.get("promoGroupItems") as? List<Map<String, Any?>>).orEmpty().map { m ->
            com.example.data.local.entity.PromoGroupItemEntity(
                promoGroupId = m.reqLong("promoGroupId"),
                menuItemId = m.reqLong("menuItemId")
            )
        }
        val promos = (snap.get("promos") as? List<Map<String, Any?>>).orEmpty().map { m ->
            com.example.data.local.entity.PromoEntity(
                id = m.reqLong("id"),
                name = m.reqString("name"),
                active = m.optBool("active", true),
                buyGroupId = m.reqLong("buyGroupId"),
                buyQty = m.reqInt("buyQty"),
                freeGroupId = m.reqLong("freeGroupId"),
                freeQty = m.reqInt("freeQty"),
                maxFreePerOrder = m.optLongOrNull("maxFreePerOrder")?.toInt(),
                priority = m.optInt("priority", 0),
                startDate = m.optString("startDate"),
                endDate = m.optString("endDate"),
                daysOfWeek = m.optString("daysOfWeek"),
                startHour = m.optLongOrNull("startHour")?.toInt(),
                endHour = m.optLongOrNull("endHour")?.toInt(),
                createdAtMillis = m.optLong("createdAtMillis", 0L)
            )
        }

        return ParsedMainConfig(
            boothName = boothName,
            cutoffHour = cutoffHour,
            stockEnabled = stockEnabled,
            hppEnabled = hppEnabled,
            lowStockCupThreshold = lowStockCupThreshold,
            stockForecastWindowDays = stockForecastWindowDays,
            stockShoppingDays = stockShoppingDays,
            stockShoppingBufferPct = stockShoppingBufferPct,
            priceUpdateMode = priceUpdateMode,
            priceUpdateThresholdPct = priceUpdateThresholdPct,
            costBasis = costBasis,
            appearance = appearance,
            kasEnabled = kasEnabled,
            kasStartAtMillis = kasStartAtMillis,
            payrollEnabled = payrollEnabled,
            payrollRounding = payrollRounding,
            qrisSoundEnabled = qrisSoundEnabled,
            qrisSoundPrefix = qrisSoundPrefix,
            qrisSoundRepeatCount = qrisSoundRepeatCount,
            qrisSoundPackages = qrisSoundPackages,
            qrisPaymentKeywords = qrisPaymentKeywords,
            qrisIgnoreKeywords = qrisIgnoreKeywords,
            qrisBalanceMarkers = qrisBalanceMarkers,
            qrisAutoConfirmEnabled = qrisAutoConfirmEnabled,
            qrisActiveHoursEnabled = qrisActiveHoursEnabled,
            qrisActiveStartMinute = qrisActiveStartMinute,
            qrisActiveEndMinute = qrisActiveEndMinute,
            qrisReliableModeEnabled = qrisReliableModeEnabled,
            qrisVoiceSource = qrisVoiceSource,
            qrisSystemVoiceName = qrisSystemVoiceName,
            qrisVoicePitch = qrisVoicePitch,
            qrisVoiceSpeed = qrisVoiceSpeed,
            qrisChimeEnabled = qrisChimeEnabled,
            qrisPrefixEnabled = qrisPrefixEnabled,
            qrisGapMs = qrisGapMs,
            qrisVoiceGain = qrisVoiceGain,
            qrisMinVolumeEnabled = qrisMinVolumeEnabled,
            promoEnabled = promoEnabled,
            remindersEncoded = remindersEncoded,
            categories = categories,
            menuItems = menuItems,
            variantGroups = variantGroups,
            variantOptions = variantOptions,
            crossRefs = crossRefs,
            ingredients = ingredients,
            recipeLines = recipeLines,
            defaultCupIngredients = defaultCupIngredients,
            variantOptionIngredients = variantOptionIngredients,
            employees = employees,
            promoGroups = promoGroups,
            promoGroupItems = promoGroupItems,
            promos = promos
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseDayDoc(
        doc: DocumentSnapshot,
        ordersOut: MutableList<OrderEntity>,
        linesOut: MutableList<OrderLineEntity>,
        variantsOut: MutableList<OrderLineVariantEntity>,
        expensesOut: MutableList<ExpenseEntity>,
        dailyClosesOut: MutableList<DailyCloseEntity>,
        orderPaymentsOut: MutableList<OrderPaymentEntity>,
        orderEditsOut: MutableList<OrderEditEntity>,
        orderPromosOut: MutableList<com.example.data.local.entity.OrderPromoEntity> = mutableListOf()
    ) {
        val rawOrders = (doc.get("orders") as? List<Map<String, Any?>>)
            ?: throw CorruptedBackupException("Format orders rusak di ${doc.id}")

        for (om in rawOrders) {
            val orderId = om.reqLong("id")
            ordersOut.add(
                OrderEntity(
                    id = orderId,
                    orderNumber = om.reqInt("orderNumber"),
                    businessDayKey = om.optString("businessDayKey") ?: doc.id,
                    createdAtMillis = om.reqLong("createdAtMillis"),
                    paymentMethod = om.reqString("paymentMethod"),
                    totalAmount = om.reqLong("totalAmount"),
                    cashReceived = om.reqLong("cashReceived"),
                    changeAmount = om.reqLong("changeAmount"),
                    isCompleted = om.optBool("isCompleted", false),
                    completedAtMillis = om.optLongOrNull("completedAtMillis"),
                    isVoided = om.optBool("isVoided", false),
                    voidedAtMillis = om.optLongOrNull("voidedAtMillis"),
                    voidReason = om.optString("voidReason"),
                    editedAt = om.optLongOrNull("editedAt"),
                    editCount = om.optInt("editCount", 0)
                )
            )
            val rawLines = (om["lines"] as? List<Map<String, Any?>>).orEmpty()
            for (lm in rawLines) {
                val lineId = lm.reqLong("id")
                linesOut.add(
                    OrderLineEntity(
                        id = lineId,
                        orderId = lm.optLong("orderId", orderId),
                        menuItemId = lm.reqLong("menuItemId"),
                        itemNameSnapshot = lm.reqString("itemNameSnapshot"),
                        unitPriceSnapshot = lm.reqLong("unitPriceSnapshot"),
                        quantity = lm.reqInt("quantity"),
                        lineTotalSnapshot = lm.reqLong("lineTotalSnapshot"),
                        unitCogs = lm.optLongOrNull("unitCogs"),
                        discountAmount = lm.optLong("discountAmount", 0L),
                        freeUnits = lm.optInt("freeUnits", 0),
                        promoId = lm.optLongOrNull("promoId"),
                        promoNameSnapshot = lm.optString("promoNameSnapshot")
                    )
                )
                val rawVars = (lm["variants"] as? List<Map<String, Any?>>).orEmpty()
                for (vm in rawVars) {
                    variantsOut.add(
                        OrderLineVariantEntity(
                            id = vm.reqLong("id"),
                            orderLineId = vm.optLong("orderLineId", lineId),
                            variantGroupId = vm.reqLong("variantGroupId"),
                            variantOptionId = vm.reqLong("variantOptionId"),
                            groupNameSnapshot = vm.reqString("groupNameSnapshot"),
                            optionNameSnapshot = vm.reqString("optionNameSnapshot"),
                            priceDeltaSnapshot = vm.optLong("priceDeltaSnapshot", 0L)
                        )
                    )
                }
            }
        }

        val rawExpenses = (doc.get("expenses") as? List<Map<String, Any?>>).orEmpty()
        for (em in rawExpenses) {
            expensesOut.add(
                ExpenseEntity(
                    id = em.reqLong("id"),
                    businessDayKey = em.optString("businessDayKey") ?: doc.id,
                    createdAtMillis = em.reqLong("createdAtMillis"),
                    amount = em.reqLong("amount"),
                    note = em.reqString("note"),
                    paidFrom = em.optString("paidFrom") ?: KasAccount.CASH
                )
            )
        }

        val dc = doc.get("dailyClose") as? Map<String, Any?>
        if (dc != null) {
            dailyClosesOut.add(
                DailyCloseEntity(
                    id = dc.optLong("id", 0L),
                    businessDayKey = dc.optString("businessDayKey") ?: doc.id,
                    closedAtMillis = dc.reqLong("closedAtMillis"),
                    totalCups = dc.reqInt("totalCups"),
                    totalOmzet = dc.reqLong("totalOmzet"),
                    transactionCount = dc.reqInt("transactionCount"),
                    tunaiTotal = dc.reqLong("tunaiTotal"),
                    qrisTotal = dc.reqLong("qrisTotal"),
                    expenseTotal = dc.reqLong("expenseTotal"),
                    estimatedProfit = dc.reqLong("estimatedProfit"),
                    editedAfterClose = dc.optBool("editedAfterClose", false),
                    editedAfterCloseAt = dc.optLongOrNull("editedAfterCloseAt")
                )
            )
        }

        val rawPayments = (doc.get("orderPayments") as? List<Map<String, Any?>>).orEmpty()
        for (pm in rawPayments) {
            orderPaymentsOut.add(
                OrderPaymentEntity(
                    id = pm.reqLong("id"),
                    orderId = pm.reqLong("orderId"),
                    method = pm.reqString("method"),
                    amount = pm.reqLong("amount"),
                    type = pm.reqString("type"),
                    tendered = pm.optLongOrNull("tendered"),
                    createdAtMillis = pm.reqLong("createdAtMillis")
                )
            )
        }

        val rawEdits = (doc.get("orderEdits") as? List<Map<String, Any?>>).orEmpty()
        for (em in rawEdits) {
            orderEditsOut.add(
                OrderEditEntity(
                    id = em.reqLong("id"),
                    orderId = em.reqLong("orderId"),
                    editedAtMillis = em.reqLong("editedAtMillis"),
                    beforeJson = em.reqString("beforeJson"),
                    afterJson = em.reqString("afterJson"),
                    totalBefore = em.reqLong("totalBefore"),
                    totalAfter = em.reqLong("totalAfter"),
                    note = em.optString("note")
                )
            )
        }

        val rawOrderPromos = (doc.get("orderPromos") as? List<Map<String, Any?>>).orEmpty()
        for (opm in rawOrderPromos) {
            orderPromosOut.add(
                com.example.data.local.entity.OrderPromoEntity(
                    id = opm.reqLong("id"),
                    orderId = opm.reqLong("orderId"),
                    promoId = opm.optLongOrNull("promoId"),
                    promoNameSnapshot = opm.reqString("promoNameSnapshot"),
                    buyQtySnapshot = opm.optInt("buyQtySnapshot", 1),
                    freeQtySnapshot = opm.optInt("freeQtySnapshot", 1),
                    applications = opm.optInt("applications", 1),
                    freeUnits = opm.optInt("freeUnits", 0),
                    discountAmount = opm.optLong("discountAmount", 0L),
                    createdAtMillis = opm.optLong("createdAtMillis", 0L)
                )
            )
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseStockDayDoc(
        doc: DocumentSnapshot,
        movementsOut: MutableList<StockMovementEntity>
    ) {
        val rawMovements = (doc.get("movements") as? List<Map<String, Any?>>)
            ?: throw CorruptedBackupException("Format stok rusak di ${doc.id}")
        val fallbackDate = doc.getString("businessDate") ?: doc.id.take(10)
        for (mm in rawMovements) {
            movementsOut.add(
                StockMovementEntity(
                    id = mm.reqLong("id"),
                    ingredientId = mm.reqLong("ingredientId"),
                    qtyMilli = mm.reqLong("qtyMilli"),
                    type = mm.reqString("type"),
                    orderId = mm.optLongOrNull("orderId"),
                    orderLineId = mm.optLongOrNull("orderLineId"),
                    totalPrice = mm.optLongOrNull("totalPrice"),
                    note = mm.optString("note") ?: "",
                    businessDate = mm.optString("businessDate") ?: fallbackDate,
                    createdAtMillis = mm.reqLong("createdAtMillis"),
                    paidFrom = mm.optString("paidFrom")
                )
            )
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseKasDayDoc(
        doc: DocumentSnapshot,
        entriesOut: MutableList<KasEntryEntity>,
        entryEditsOut: MutableList<KasEntryEditEntity>,
        dayOpensOut: MutableList<com.example.data.local.entity.DayOpenEntity>
    ) {
        val rawEntries = (doc.get("entries") as? List<Map<String, Any?>>)
            ?: throw CorruptedBackupException("Format kas rusak di ${doc.id}")
        val fallbackDate = doc.getString("businessDate") ?: doc.id.take(10)
        for (em in rawEntries) {
            entriesOut.add(
                KasEntryEntity(
                    id = em.reqLong("id"),
                    account = em.reqString("account"),
                    amount = em.reqLong("amount"),
                    type = em.reqString("type"),
                    note = em.optString("note") ?: "",
                    orderId = em.optLongOrNull("orderId"),
                    expenseId = em.optLongOrNull("expenseId"),
                    stockMovementId = em.optLongOrNull("stockMovementId"),
                    payrollPayoutId = em.optLongOrNull("payrollPayoutId"),
                    transferGroupId = em.optString("transferGroupId"),
                    deleted = em.optBool("deleted", false),
                    createdAtMillis = em.reqLong("createdAtMillis"),
                    businessDate = em.optString("businessDate") ?: fallbackDate,
                    editedAtMillis = em.optLongOrNull("editedAtMillis")
                )
            )
        }
        val rawEdits = (doc.get("entryEdits") as? List<Map<String, Any?>>).orEmpty()
        for (edm in rawEdits) {
            entryEditsOut.add(
                KasEntryEditEntity(
                    id = edm.reqLong("id"),
                    entryId = edm.reqLong("entryId"),
                    editedAtMillis = edm.reqLong("editedAtMillis"),
                    beforeJson = edm.reqString("beforeJson"),
                    afterJson = edm.reqString("afterJson")
                )
            )
        }
        val rawDayOpen = doc.get("dayOpen") as? Map<String, Any?>
        if (rawDayOpen != null) {
            dayOpensOut.add(
                com.example.data.local.entity.DayOpenEntity(
                    businessDate = rawDayOpen.optString("businessDate") ?: fallbackDate,
                    openedAtMillis = rawDayOpen.reqLong("openedAtMillis"),
                    expectedCash = rawDayOpen.reqLong("expectedCash"),
                    countedCash = rawDayOpen.reqLong("countedCash"),
                    expectedQris = rawDayOpen.optLongOrNull("expectedQris"),
                    countedQris = rawDayOpen.optLongOrNull("countedQris"),
                    diffCash = rawDayOpen.optLong("diffCash", 0L),
                    diffQris = rawDayOpen.optLongOrNull("diffQris"),
                    note = rawDayOpen.optString("note"),
                    correctionKasEntryId = rawDayOpen.optLongOrNull("correctionKasEntryId")
                )
            )
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun parsePayrollDayDoc(
        doc: DocumentSnapshot,
        payoutsOut: MutableList<PayrollPayoutEntity>,
        adjustmentsOut: MutableList<PayrollAdjustmentEntity>
    ) {
        val rawPayouts = (doc.get("payouts") as? List<Map<String, Any?>>)
            ?: throw CorruptedBackupException("Format gaji rusak di ${doc.id}")
        val fallbackDate = doc.getString("businessDate") ?: doc.id.take(10)
        for (pm in rawPayouts) {
            payoutsOut.add(
                PayrollPayoutEntity(
                    id = pm.reqLong("id"),
                    employeeId = pm.reqLong("employeeId"),
                    periodStart = pm.reqString("periodStart"),
                    periodEnd = pm.reqString("periodEnd"),
                    periodType = pm.reqString("periodType"),
                    workedDatesJson = pm.optString("workedDatesJson"),
                    baseProfit = pm.reqLong("baseProfit"),
                    percentBp = pm.reqLong("percentBp"),
                    computedAmount = pm.reqLong("computedAmount"),
                    adjustmentTotal = pm.optLong("adjustmentTotal", 0L),
                    finalAmount = pm.reqLong("finalAmount"),
                    paidFrom = pm.optString("paidFrom"),
                    paidAtMillis = pm.reqLong("paidAtMillis"),
                    businessDate = pm.optString("businessDate") ?: fallbackDate,
                    kasEntryId = pm.optLongOrNull("kasEntryId"),
                    status = pm.optString("status") ?: PayrollStatus.PAID,
                    note = pm.optString("note"),
                    cupsWithoutHpp = (pm["cupsWithoutHpp"] as? Number)?.toInt(),
                    createdAtMillis = pm.optLong("createdAtMillis", pm.reqLong("paidAtMillis")),
                    voidedAtMillis = pm.optLongOrNull("voidedAtMillis")
                )
            )
        }
        val rawAdjs = (doc.get("adjustments") as? List<Map<String, Any?>>).orEmpty()
        for (am in rawAdjs) {
            adjustmentsOut.add(
                PayrollAdjustmentEntity(
                    id = am.reqLong("id"),
                    payoutId = am.reqLong("payoutId"),
                    label = am.reqString("label"),
                    amount = am.reqLong("amount")
                )
            )
        }
    }

    private fun validateSnapshotIntegrity(
        categories: List<CategoryEntity>,
        menuItems: List<MenuItemEntity>,
        variantGroups: List<VariantGroupEntity>,
        variantOptions: List<VariantOptionEntity>,
        orders: List<OrderEntity>,
        orderLines: List<OrderLineEntity>,
        orderLineVariants: List<OrderLineVariantEntity>,
        ingredients: List<IngredientEntity>,
        recipeLines: List<RecipeLineEntity>,
        defaultCupIngredients: List<DefaultCupIngredientEntity>,
        variantOptionIngredients: List<VariantOptionIngredientEntity>,
        stockMovements: List<StockMovementEntity>,
        orderPayments: List<OrderPaymentEntity>,
        orderEdits: List<OrderEditEntity>,
        kasEntries: List<KasEntryEntity>,
        kasEntryEdits: List<KasEntryEditEntity>,
        employees: List<EmployeeEntity>,
        payrollPayouts: List<PayrollPayoutEntity>,
        payrollAdjustments: List<PayrollAdjustmentEntity>
    ) {
        val catIds = categories.map { it.id }.toSet()
        if (menuItems.any { it.categoryId !in catIds }) {
            throw CorruptedBackupException("Referensi kategori menu tidak valid")
        }
        val groupIds = variantGroups.map { it.id }.toSet()
        if (variantOptions.any { it.groupId !in groupIds }) {
            throw CorruptedBackupException("Referensi grup varian tidak valid")
        }
        val orderIds = orders.map { it.id }.toSet()
        if (orderLines.any { it.orderId !in orderIds }) {
            throw CorruptedBackupException("Referensi pesanan tidak valid")
        }
        val lineIds = orderLines.map { it.id }.toSet()
        if (orderLineVariants.any { it.orderLineId !in lineIds }) {
            throw CorruptedBackupException("Referensi varian pesanan tidak valid")
        }
        val menuIds = menuItems.map { it.id }.toSet()
        val optionIds = variantOptions.map { it.id }.toSet()
        val ingredientIds = ingredients.map { it.id }.toSet()
        if (recipeLines.any { it.menuItemId !in menuIds || it.ingredientId !in ingredientIds }) {
            throw CorruptedBackupException("Referensi resep bahan tidak valid")
        }
        if (defaultCupIngredients.any { it.ingredientId !in ingredientIds }) {
            throw CorruptedBackupException("Referensi bahan cup default tidak valid")
        }
        if (variantOptionIngredients.any { it.variantOptionId !in optionIds || it.ingredientId !in ingredientIds }) {
            throw CorruptedBackupException("Referensi bahan varian tidak valid")
        }
        if (stockMovements.any { it.ingredientId !in ingredientIds }) {
            throw CorruptedBackupException("Referensi riwayat stok bahan tidak valid")
        }
        if (orderPayments.any { it.orderId !in orderIds }) {
            throw CorruptedBackupException("Referensi pembayaran pesanan tidak valid")
        }
        if (orderEdits.any { it.orderId !in orderIds }) {
            throw CorruptedBackupException("Referensi riwayat edit pesanan tidak valid")
        }
        val kasEntryIds = kasEntries.map { it.id }.toSet()
        if (kasEntryEdits.any { it.entryId !in kasEntryIds }) {
            throw CorruptedBackupException("Referensi riwayat edit kas tidak valid")
        }
        val employeeIds = employees.map { it.id }.toSet()
        if (payrollPayouts.any { it.employeeId !in employeeIds }) {
            throw CorruptedBackupException("Referensi karyawan pada gaji tidak valid")
        }
        val payoutIds = payrollPayouts.map { it.id }.toSet()
        if (payrollAdjustments.any { it.payoutId !in payoutIds }) {
            throw CorruptedBackupException("Referensi penyesuaian gaji tidak valid")
        }
    }

    private fun Map<String, Any?>.reqLong(key: String): Long =
        (this[key] as? Number)?.toLong() ?: throw CorruptedBackupException("Field '$key' rusak")

    private fun Map<String, Any?>.optLong(key: String, default: Long): Long =
        (this[key] as? Number)?.toLong() ?: default

    private fun Map<String, Any?>.optLongOrNull(key: String): Long? =
        (this[key] as? Number)?.toLong()

    private fun Map<String, Any?>.reqInt(key: String): Int =
        (this[key] as? Number)?.toInt() ?: throw CorruptedBackupException("Field '$key' rusak")

    private fun Map<String, Any?>.optInt(key: String, default: Int): Int =
        (this[key] as? Number)?.toInt() ?: default

    private fun Map<String, Any?>.reqString(key: String): String =
        (this[key] as? String) ?: throw CorruptedBackupException("Field '$key' rusak")

    private fun Map<String, Any?>.optString(key: String): String? =
        this[key] as? String

    private fun Map<String, Any?>.optBool(key: String, default: Boolean): Boolean =
        (this[key] as? Boolean) ?: default

    private data class DayUploadPayload(
        val businessDate: String,
        val orderCount: Int,
        val isCompletelyEmpty: Boolean,
        val estimatedBytes: Int,
        val data: Map<String, Any>
    )

    private data class StockDayUploadChunk(
        val docId: String,
        val data: Map<String, Any>
    )

    private data class KasDayUploadChunk(
        val docId: String,
        val data: Map<String, Any>
    )

    private data class PayrollDayUploadChunk(
        val docId: String,
        val data: Map<String, Any>
    )

    private data class ParsedMainConfig(
        val boothName: String,
        val cutoffHour: Int,
        val stockEnabled: Boolean,
        val hppEnabled: Boolean,
        val lowStockCupThreshold: Int,
        val stockForecastWindowDays: Int,
        val stockShoppingDays: Int,
        val stockShoppingBufferPct: Int,
        val priceUpdateMode: String = com.example.data.local.entity.PriceUpdateMode.TANYA,
        val priceUpdateThresholdPct: Int = 5,
        val costBasis: String = com.example.data.local.entity.CostBasis.TERAKHIR,
        val appearance: com.example.ui.theme.AppearanceSettings = com.example.ui.theme.AppearanceSettings(),
        val kasEnabled: Boolean,
        val kasStartAtMillis: Long?,
        val payrollEnabled: Boolean,
        val payrollRounding: String,
        val qrisSoundEnabled: Boolean,
        val qrisSoundPrefix: String,
        val qrisSoundRepeatCount: Int,
        val qrisSoundPackages: List<String>,
        val qrisPaymentKeywords: List<String>,
        val qrisIgnoreKeywords: List<String>,
        val qrisBalanceMarkers: List<String>,
        val qrisAutoConfirmEnabled: Boolean,
        val qrisActiveHoursEnabled: Boolean = false,
        val qrisActiveStartMinute: Int = 6 * 60,
        val qrisActiveEndMinute: Int = 22 * 60,
        val qrisReliableModeEnabled: Boolean = false,
        val qrisVoiceSource: String = com.example.data.local.QrisVoiceSource.SYSTEM,
        val qrisSystemVoiceName: String? = null,
        val qrisVoicePitch: Float = 1.0f,
        val qrisVoiceSpeed: Float = 1.0f,
        val qrisChimeEnabled: Boolean = true,
        val qrisPrefixEnabled: Boolean = true,
        val qrisGapMs: Int = 60,
        val qrisVoiceGain: Float = 1.25f,
        val qrisMinVolumeEnabled: Boolean = false,
        val promoEnabled: Boolean,
        val remindersEncoded: String = "",
        val categories: List<CategoryEntity>,
        val menuItems: List<MenuItemEntity>,
        val variantGroups: List<VariantGroupEntity>,
        val variantOptions: List<VariantOptionEntity>,
        val crossRefs: List<MenuItemVariantGroupCrossRef>,
        val ingredients: List<IngredientEntity>,
        val recipeLines: List<RecipeLineEntity>,
        val defaultCupIngredients: List<DefaultCupIngredientEntity>,
        val variantOptionIngredients: List<VariantOptionIngredientEntity>,
        val employees: List<EmployeeEntity>,
        val promoGroups: List<com.example.data.local.entity.PromoGroupEntity>,
        val promoGroupItems: List<com.example.data.local.entity.PromoGroupItemEntity>,
        val promos: List<com.example.data.local.entity.PromoEntity>
    )

    companion object {
        const val CURRENT_SCHEMA_VERSION = 5
        private const val MAX_DOC_BYTES = 900 * 1024 // < 1 MiB Firestore limit
        private const val MAX_STOCK_DOC_BYTES = 750 * 1024
        private const val MAX_KAS_DOC_BYTES = 750 * 1024
        private const val MAX_PAYROLL_DOC_BYTES = 750 * 1024
        private const val MAX_QRIS_RAW_BYTES = 500 * 1024 // <= 500 KB requirement
        private const val WRITE_TIMEOUT_MS = 30_000L
    }
}

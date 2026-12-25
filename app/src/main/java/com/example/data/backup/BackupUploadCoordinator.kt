package com.example.data.backup

import kotlinx.coroutines.CancellationException

data class BackupDocumentWrite(
    val path: String,
    val data: Map<String, Any>
)

data class DayUploadBundle(
    val businessDate: String,
    val dayDoc: BackupDocumentWrite?,
    val stockDocs: List<BackupDocumentWrite> = emptyList(),
    val kasDocs: List<BackupDocumentWrite> = emptyList(),
    val payrollDocs: List<BackupDocumentWrite> = emptyList(),
    val precheckError: DocumentOpResult? = null
) {
    val hasAnyDocument: Boolean
        get() = dayDoc != null || stockDocs.isNotEmpty() || kasDocs.isNotEmpty() || payrollDocs.isNotEmpty()
}

data class DocumentOpResult(
    val path: String,
    val operation: String,
    val success: Boolean,
    val code: String,
    val message: String,
    val retryable: Boolean = false
)

data class BackupRunSummary(
    val needsLogin: Boolean = false,
    val accountMismatchLastUid: String? = null,
    val configResults: List<DocumentOpResult> = emptyList(),
    val dayResults: Map<String, List<DocumentOpResult>> = emptyMap(),
    val ackedDays: List<String> = emptyList(),
    val failedDays: List<String> = emptyList(),
    val uploadedDayCount: Int = 0,
    val firstErrorMessage: String? = null,
    val anyFailure: Boolean = false,
    val anyRetryable: Boolean = false
)

interface BackupAuthAndTransport {
    fun currentUid(): String?
    suspend fun forceRefreshIdToken(): Result<String?>
    suspend fun writeDocumentAndAwaitAck(path: String, data: Map<String, Any>)
    suspend fun readDocumentFromServer(path: String): Map<String, Any?>?
}

object BackupUploadCoordinator {

    fun isAccountMismatch(currentUid: String?, lastBackupUid: String?): Boolean =
        !currentUid.isNullOrBlank() && !lastBackupUid.isNullOrBlank() && currentUid != lastBackupUid

    suspend fun <T> executeWithPermissionRetry(
        operation: String,
        path: String,
        transport: BackupAuthAndTransport,
        diagnostics: BackupDiagnosticsRecorder,
        block: suspend () -> T
    ): Pair<Result<T>, DocumentOpResult> {
        val uidBefore = transport.currentUid()
        if (uidBefore.isNullOrBlank()) {
            val err = NotSignedInException()
            val msg = FirestoreErrorHandler.MSG_PERMISSION_SIGNED_OUT
            diagnostics.record(path, operation, false, "NOT_SIGNED_IN", msg)
            return Result.failure<T>(err) to DocumentOpResult(path, operation, false, "NOT_SIGNED_IN", msg, retryable = false)
        }

        try {
            val value = block()
            diagnostics.record(path, operation, true, "OK", "Berhasil")
            return Result.success(value) to DocumentOpResult(path, operation, true, "OK", "Berhasil")
        } catch (e: Exception) {
            if (e is CancellationException && e !is kotlinx.coroutines.TimeoutCancellationException) throw e
            val code = FirestoreErrorHandler.extractCode(e)
            val detailMsg = e.message?.takeIf { it.isNotBlank() } ?: code

            if (FirestoreErrorHandler.isPermissionDenied(e) && !transport.currentUid().isNullOrBlank()) {
                diagnostics.record(path, operation, false, code, "$detailMsg (menyegarkan token & coba ulang 1x)")
                val refreshRes = transport.forceRefreshIdToken()
                if (refreshRes.isSuccess) {
                    diagnostics.record(path, "TOKEN_REFRESH", true, "OK", "Token ID diperbarui")
                } else {
                    val rErr = refreshRes.exceptionOrNull()
                    val rCode = rErr?.let { FirestoreErrorHandler.extractCode(it) } ?: "ERROR"
                    diagnostics.record(path, "TOKEN_REFRESH", false, rCode, rErr?.message ?: "Gagal memperbarui token")
                }

                return try {
                    val retryValue = block()
                    diagnostics.record(path, operation, true, "OK", "Berhasil setelah segarkan token")
                    Result.success(retryValue) to DocumentOpResult(path, operation, true, "OK", "Berhasil")
                } catch (retryErr: Exception) {
                    if (retryErr is CancellationException && retryErr !is kotlinx.coroutines.TimeoutCancellationException) throw retryErr
                    val retryCode = FirestoreErrorHandler.extractCode(retryErr)
                    val retryDetail = retryErr.message?.takeIf { it.isNotBlank() } ?: retryCode
                    val signedIn = !transport.currentUid().isNullOrBlank()
                    val mapped = FirestoreErrorHandler.mapToIndonesianMessage(retryErr, isSignedIn = signedIn)
                    diagnostics.record(path, operation, false, retryCode, retryDetail)
                    Result.failure<T>(retryErr) to DocumentOpResult(
                        path = path,
                        operation = operation,
                        success = false,
                        code = retryCode,
                        message = mapped,
                        retryable = FirestoreErrorHandler.isRetryableError(retryErr)
                    )
                }
            }

            val signedIn = !transport.currentUid().isNullOrBlank()
            val mapped = FirestoreErrorHandler.mapToIndonesianMessage(e, isSignedIn = signedIn)
            diagnostics.record(path, operation, false, code, detailMsg)
            return Result.failure<T>(e) to DocumentOpResult(
                path = path,
                operation = operation,
                success = false,
                code = code,
                message = mapped,
                retryable = FirestoreErrorHandler.isRetryableError(e)
            )
        }
    }

    suspend fun runUpload(
        transport: BackupAuthAndTransport,
        diagnostics: BackupDiagnosticsRecorder,
        lastBackupUid: String?,
        confirmAccountMismatch: Boolean,
        configDocs: List<BackupDocumentWrite>,
        dayBundles: List<DayUploadBundle>,
        onDayAcked: suspend (String) -> Unit,
        onDayKeepDirty: suspend (String) -> Unit,
        onProgress: (String) -> Unit = {}
    ): BackupRunSummary {
        val currentUid = transport.currentUid()
        if (currentUid.isNullOrBlank()) {
            return BackupRunSummary(
                needsLogin = true,
                firstErrorMessage = FirestoreErrorHandler.MSG_NEED_LOGIN,
                anyFailure = true,
                anyRetryable = false
            )
        }

        if (isAccountMismatch(currentUid, lastBackupUid) && !confirmAccountMismatch) {
            return BackupRunSummary(
                accountMismatchLastUid = lastBackupUid,
                firstErrorMessage = FirestoreErrorHandler.MSG_ACCOUNT_MISMATCH,
                anyFailure = true,
                anyRetryable = false
            )
        }

        val configResults = mutableListOf<DocumentOpResult>()
        for (doc in configDocs) {
            val uidNow = transport.currentUid()
            if (uidNow.isNullOrBlank()) {
                val res = DocumentOpResult(doc.path, "SET", false, "NOT_SIGNED_IN", FirestoreErrorHandler.MSG_PERMISSION_SIGNED_OUT)
                diagnostics.record(doc.path, "SET", false, "NOT_SIGNED_IN", FirestoreErrorHandler.MSG_PERMISSION_SIGNED_OUT)
                configResults.add(res)
                continue
            }
            val (_, res) = executeWithPermissionRetry(
                operation = "SET",
                path = doc.path,
                transport = transport,
                diagnostics = diagnostics
            ) {
                transport.writeDocumentAndAwaitAck(doc.path, doc.data)
            }
            configResults.add(res)
        }

        val dayResultsMap = linkedMapOf<String, List<DocumentOpResult>>()
        val ackedDays = mutableListOf<String>()
        val failedDays = mutableListOf<String>()
        var uploadedDayCount = 0

        dayBundles.forEachIndexed { idx, bundle ->
            val resultsForDay = mutableListOf<DocumentOpResult>()
            if (bundle.precheckError != null) {
                resultsForDay.add(bundle.precheckError)
            }

            if (bundle.hasAnyDocument) {
                onProgress("Mengunggah hari ${bundle.businessDate} (${idx + 1}/${dayBundles.size})...")
            }

            val docsForDay = buildList {
                bundle.dayDoc?.let { add(it) }
                addAll(bundle.stockDocs)
                addAll(bundle.kasDocs)
                addAll(bundle.payrollDocs)
            }

            for (doc in docsForDay) {
                val (_, res) = executeWithPermissionRetry(
                    operation = "SET",
                    path = doc.path,
                    transport = transport,
                    diagnostics = diagnostics
                ) {
                    transport.writeDocumentAndAwaitAck(doc.path, doc.data)
                }
                resultsForDay.add(res)
            }

            dayResultsMap[bundle.businessDate] = resultsForDay
            val dayHasFailure = resultsForDay.any { !it.success }
            if (dayHasFailure) {
                failedDays.add(bundle.businessDate)
                onDayKeepDirty(bundle.businessDate)
            } else {
                ackedDays.add(bundle.businessDate)
                if (bundle.hasAnyDocument) uploadedDayCount++
                onDayAcked(bundle.businessDate)
            }
        }

        val allResults = configResults + dayResultsMap.values.flatten()
        val failedResults = allResults.filter { !it.success }
        return BackupRunSummary(
            configResults = configResults,
            dayResults = dayResultsMap,
            ackedDays = ackedDays,
            failedDays = failedDays,
            uploadedDayCount = uploadedDayCount,
            firstErrorMessage = failedResults.firstOrNull()?.message,
            anyFailure = failedResults.isNotEmpty(),
            anyRetryable = failedResults.any { it.retryable }
        )
    }

    suspend fun runDiagnosticPing(
        transport: BackupAuthAndTransport,
        diagnostics: BackupDiagnosticsRecorder,
        nowMillis: Long = System.currentTimeMillis()
    ): Result<String> {
        val uid = transport.currentUid()
        if (uid.isNullOrBlank()) {
            val path = "users/-/diagnostics/ping"
            diagnostics.record(path, "PING_WRITE", false, "NOT_SIGNED_IN", FirestoreErrorHandler.MSG_PERMISSION_SIGNED_OUT)
            return Result.failure(NotSignedInException())
        }

        val path = "users/$uid/diagnostics/ping"
        val payload = mapOf<String, Any>(
            "ping" to true,
            "clientAtMillis" to nowMillis
        )
        val (writeRes, writeOp) = executeWithPermissionRetry(
            operation = "PING_WRITE",
            path = path,
            transport = transport,
            diagnostics = diagnostics
        ) {
            transport.writeDocumentAndAwaitAck(path, payload)
        }
        if (writeRes.isFailure) {
            return Result.failure(IllegalStateException(writeOp.message))
        }

        val (readRes, readOp) = executeWithPermissionRetry(
            operation = "PING_READ",
            path = path,
            transport = transport,
            diagnostics = diagnostics
        ) {
            transport.readDocumentFromServer(path)
        }
        if (readRes.isFailure) {
            return Result.failure(IllegalStateException(readOp.message))
        }
        val readBack = readRes.getOrNull()
        return if (readBack != null && readBack["ping"] == true) {
            Result.success("Berhasil tulis & baca ($path)")
        } else {
            diagnostics.record(path, "PING_READ", false, "NOT_FOUND", "Dokumen ping tidak terbaca kembali")
            Result.failure(IllegalStateException("Dokumen ping tidak terbaca kembali"))
        }
    }
}

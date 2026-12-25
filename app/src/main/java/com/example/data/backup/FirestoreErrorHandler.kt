package com.example.data.backup

import android.util.Log
import com.google.firebase.firestore.FirebaseFirestoreException
import org.json.JSONObject

class NotSignedInException : IllegalStateException("Perlu masuk ke akun Google")
class NoNetworkException : java.io.IOException("Tidak ada koneksi")
class CorruptedBackupException(message: String = "Data backup rusak atau tidak cocok") :
    IllegalArgumentException(message)
class BackupTransportException(val codeName: String, message: String = codeName) :
    RuntimeException(message)

object FirestoreErrorHandler {

    const val MSG_NEED_LOGIN = "Perlu login"
    const val MSG_PERMISSION_SIGNED_OUT = "Perlu masuk ke akun Google"
    const val MSG_PERMISSION_SIGNED_IN = "Akses ditolak oleh aturan server (lihat Diagnosa)"
    const val MSG_UNAVAILABLE = "Tidak ada koneksi"
    const val MSG_QUOTA = "Kuota Firebase habis hari ini"
    const val MSG_INVALID_ARG = "Dokumen terlalu besar atau tidak valid"
    const val MSG_ACCOUNT_MISMATCH = "Akun Google berbeda dari backup sebelumnya"

    private val utcIsoFormat: ThreadLocal<java.text.SimpleDateFormat> = ThreadLocal.withInitial {
        java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", java.util.Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
    }

    fun handleFirestoreError(
        error: Throwable,
        collection: String,
        operation: String,
        documentId: String? = null
    ) {
        val timestampStr = utcIsoFormat.get()!!.format(java.util.Date())
        val logPayload = JSONObject().apply {
            put("timestamp", timestampStr)
            put("operation", operation)
            put("collection", collection)
            if (documentId != null) put("documentId", documentId)
            put("errorType", error::class.simpleName ?: "Exception")
            put("message", error.message ?: "")
            if (error is FirebaseFirestoreException) {
                put("firestoreCode", error.code.name)
            }
        }
        Log.e("FirestoreError", logPayload.toString(), error)
    }

    fun extractCode(error: Throwable): String {
        return when (error) {
            is BackupTransportException -> error.codeName
            is FirebaseFirestoreException -> error.code.name
            is NotSignedInException -> "NOT_SIGNED_IN"
            is NoNetworkException -> "UNAVAILABLE"
            is CorruptedBackupException -> "INVALID_ARGUMENT"
            is kotlinx.coroutines.TimeoutCancellationException -> "DEADLINE_EXCEEDED"
            is java.net.UnknownHostException,
            is java.net.SocketTimeoutException,
            is java.net.ConnectException -> "UNAVAILABLE"
            else -> error::class.simpleName ?: "ERROR"
        }
    }

    fun mapToIndonesianMessage(error: Throwable, isSignedIn: Boolean = true): String {
        return when (error) {
            is NotSignedInException -> MSG_PERMISSION_SIGNED_OUT
            is NoNetworkException -> MSG_UNAVAILABLE
            is CorruptedBackupException -> "Data backup rusak atau tidak cocok"
            is BackupTransportException -> mapFirestoreCodeNameToIndonesianMessage(error.codeName, isSignedIn)
            is FirebaseFirestoreException -> mapFirestoreCodeToIndonesianMessage(error.code, isSignedIn)
            is kotlinx.coroutines.TimeoutCancellationException -> MSG_UNAVAILABLE
            is java.net.UnknownHostException,
            is java.net.SocketTimeoutException,
            is java.net.ConnectException -> MSG_UNAVAILABLE
            else -> error.message?.takeIf { it.isNotBlank() } ?: "Gagal sinkronisasi backup cloud"
        }
    }

    fun mapFirestoreCodeToIndonesianMessage(
        code: FirebaseFirestoreException.Code,
        isSignedIn: Boolean = true
    ): String = mapFirestoreCodeNameToIndonesianMessage(code.name, isSignedIn)

    fun mapFirestoreCodeNameToIndonesianMessage(
        codeName: String,
        isSignedIn: Boolean = true
    ): String {
        return when (codeName) {
            "PERMISSION_DENIED" ->
                if (isSignedIn) MSG_PERMISSION_SIGNED_IN else MSG_PERMISSION_SIGNED_OUT
            "UNAUTHENTICATED" -> MSG_PERMISSION_SIGNED_OUT
            "RESOURCE_EXHAUSTED" -> MSG_QUOTA
            "UNAVAILABLE",
            "DEADLINE_EXCEEDED" -> MSG_UNAVAILABLE
            "INVALID_ARGUMENT" -> MSG_INVALID_ARG
            "DATA_LOSS" -> "Data backup rusak atau tidak cocok"
            else -> "Gagal terhubung ke cloud ($codeName)"
        }
    }

    fun isRetryableError(error: Throwable): Boolean {
        return when (error) {
            is NoNetworkException,
            is kotlinx.coroutines.TimeoutCancellationException,
            is java.net.UnknownHostException,
            is java.net.SocketTimeoutException,
            is java.net.ConnectException -> true
            is BackupTransportException -> isRetryableCodeName(error.codeName)
            is FirebaseFirestoreException -> isRetryableCodeName(error.code.name)
            else -> false
        }
    }

    private fun isRetryableCodeName(codeName: String): Boolean = codeName in setOf(
        "UNAVAILABLE",
        "DEADLINE_EXCEEDED",
        "ABORTED",
        "INTERNAL",
        "RESOURCE_EXHAUSTED"
    )

    fun isPermissionDenied(error: Throwable): Boolean =
        (error is BackupTransportException && error.codeName == "PERMISSION_DENIED") ||
            (error is FirebaseFirestoreException &&
                error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED)
}

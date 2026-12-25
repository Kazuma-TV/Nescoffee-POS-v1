package com.example.data.backup

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class BackupDiagnosticEntry(
    val timestampMillis: Long,
    val path: String,
    val operation: String,
    val success: Boolean,
    val code: String,
    val message: String
)

interface BackupDiagnosticsRecorder {
    fun record(
        path: String,
        operation: String,
        success: Boolean,
        code: String,
        message: String,
        timestampMillis: Long = System.currentTimeMillis()
    )

    fun getEntries(): List<BackupDiagnosticEntry>
}

class BackupDiagnosticsStore(context: Context) : BackupDiagnosticsRecorder {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val lock = Any()
    private val _entriesFlow = MutableStateFlow(loadEntries())
    val entriesFlow: StateFlow<List<BackupDiagnosticEntry>> = _entriesFlow.asStateFlow()

    override fun record(
        path: String,
        operation: String,
        success: Boolean,
        code: String,
        message: String,
        timestampMillis: Long
    ) {
        val entry = BackupDiagnosticEntry(
            timestampMillis = timestampMillis,
            path = path,
            operation = operation,
            success = success,
            code = code,
            message = message.take(MAX_MESSAGE_LEN)
        )
        synchronized(lock) {
            val updated = (listOf(entry) + _entriesFlow.value).take(MAX_ENTRIES)
            _entriesFlow.value = updated
            saveEntries(updated)
        }
    }

    override fun getEntries(): List<BackupDiagnosticEntry> = _entriesFlow.value

    fun clear() {
        synchronized(lock) {
            _entriesFlow.value = emptyList()
            prefs.edit().remove(KEY_ENTRIES).apply()
        }
    }

    private fun loadEntries(): List<BackupDiagnosticEntry> {
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until minOf(arr.length(), MAX_ENTRIES)) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        BackupDiagnosticEntry(
                            timestampMillis = obj.optLong("timestampMillis", 0L),
                            path = obj.optString("path", ""),
                            operation = obj.optString("operation", ""),
                            success = obj.optBoolean("success", false),
                            code = obj.optString("code", ""),
                            message = obj.optString("message", "")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveEntries(entries: List<BackupDiagnosticEntry>) {
        val arr = JSONArray()
        for (e in entries) {
            arr.put(
                JSONObject().apply {
                    put("timestampMillis", e.timestampMillis)
                    put("path", e.path)
                    put("operation", e.operation)
                    put("success", e.success)
                    put("code", e.code)
                    put("message", e.message)
                }
            )
        }
        prefs.edit().putString(KEY_ENTRIES, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "backup_diagnostics"
        private const val KEY_ENTRIES = "entries_json"
        const val MAX_ENTRIES = 20
        private const val MAX_MESSAGE_LEN = 300

        fun shortenUid(uid: String?): String {
            if (uid.isNullOrBlank()) return "-"
            return if (uid.length > 10) "${uid.take(6)}...${uid.takeLast(4)}" else uid
        }

        private val shortTimeFormatter: ThreadLocal<SimpleDateFormat> = ThreadLocal.withInitial {
            SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault())
        }

        fun formatTimeShort(timestampMillis: Long): String {
            if (timestampMillis <= 0L) return "-"
            val fmt = shortTimeFormatter.get()!!
            val tz = java.util.TimeZone.getDefault()
            if (fmt.timeZone != tz) fmt.timeZone = tz
            return fmt.format(Date(timestampMillis))
        }

        fun formatForClipboard(
            isSignedIn: Boolean,
            email: String?,
            uid: String?,
            lastBackupUid: String?,
            pingResult: String?,
            entries: List<BackupDiagnosticEntry>
        ): String = buildString {
            appendLine("=== Diagnosa Backup Nescaffee ===")
            appendLine("Status login: ${if (isSignedIn) "Masuk" else "Perlu login"}")
            appendLine("Email Google: ${email ?: "-"}")
            appendLine("UID: ${shortenUid(uid)}")
            appendLine("UID backup terakhir: ${shortenUid(lastBackupUid)}")
            if (!pingResult.isNullOrBlank()) {
                appendLine("Hasil uji tulis: $pingResult")
            }
            appendLine()
            appendLine("Riwayat percobaan (${entries.size}/${MAX_ENTRIES}):")
            if (entries.isEmpty()) {
                appendLine("- Belum ada percobaan")
            } else {
                entries.forEachIndexed { index, e ->
                    val status = if (e.success) "OK" else "GAGAL"
                    appendLine("${index + 1}. [${formatTimeShort(e.timestampMillis)}] $status ${e.operation} ${e.path}")
                    appendLine("   Kode: ${e.code} | ${e.message}")
                }
            }
        }
    }
}

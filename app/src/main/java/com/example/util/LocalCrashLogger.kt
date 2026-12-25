package com.example.util

import android.content.Context
import android.os.Build
import com.example.BuildConfig
import com.example.data.local.AppDatabase
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CrashLogRecord(
    val fileName: String,
    val timestampMillis: Long,
    val summary: String,
    val fullText: String
)

/**
 * Pure file-backed crash log ring buffer (local-only, max 5 files).
 * Never included in cloud or JSON backups.
 */
class CrashLogStorage(
    private val directory: File,
    private val maxFiles: Int = MAX_CRASH_FILES
) {
    private val seenMarkerFile: File get() = File(directory, SEEN_MARKER_NAME)

    fun save(
        throwable: Throwable,
        threadName: String,
        appVersion: String,
        schemaVersion: Int,
        timestampMillis: Long = System.currentTimeMillis()
    ): File {
        if (!directory.exists()) {
            directory.mkdirs()
        }
        val stack = StringWriter().use { sw ->
            PrintWriter(sw).use { pw -> throwable.printStackTrace(pw) }
            sw.toString()
        }
        val summary = "${throwable::class.java.simpleName}: ${throwable.message ?: "Tanpa pesan"}"
        val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale("id", "ID")).format(Date(timestampMillis))
        val content = buildString {
            appendLine("Nescaffee Crash Log")
            appendLine("Waktu: $dateStr")
            appendLine("Versi: $appVersion | Skema: $schemaVersion")
            appendLine("Perangkat: ${Build.MANUFACTURER ?: "unknown"} ${Build.MODEL ?: ""} (API ${Build.VERSION.SDK_INT})")
            appendLine("Thread: $threadName")
            appendLine("Ringkasan: $summary")
            appendLine()
            appendLine(stack)
        }
        val file = File(directory, "crash_${timestampMillis}.txt")
        file.writeText(content)
        pruneOldFiles()
        return file
    }

    fun listLogs(): List<CrashLogRecord> {
        if (!directory.exists()) return emptyList()
        return directory.listFiles()
            ?.filter { it.isFile && it.name.startsWith("crash_") && it.name.endsWith(".txt") }
            ?.sortedByDescending { parseTimestamp(it.name) }
            ?.map { file ->
                val text = runCatching { file.readText() }.getOrDefault("")
                val summaryLine = text.lineSequence()
                    .firstOrNull { it.startsWith("Ringkasan: ") }
                    ?.removePrefix("Ringkasan: ")
                    ?.trim()
                    ?: "Terjadi kesalahan tidak terduga"
                CrashLogRecord(
                    fileName = file.name,
                    timestampMillis = parseTimestamp(file.name),
                    summary = summaryLine,
                    fullText = text
                )
            }
            ?: emptyList()
    }

    fun latestUnseen(): CrashLogRecord? {
        val latest = listLogs().firstOrNull() ?: return null
        val lastSeenName = runCatching {
            if (seenMarkerFile.exists()) seenMarkerFile.readText().trim() else ""
        }.getOrDefault("")
        return if (latest.fileName != lastSeenName) latest else null
    }

    fun markSeen(fileName: String) {
        runCatching {
            if (!directory.exists()) directory.mkdirs()
            seenMarkerFile.writeText(fileName)
        }
    }

    fun clearAll() {
        runCatching {
            directory.listFiles()?.forEach { it.delete() }
        }
    }

    private fun pruneOldFiles() {
        val files = directory.listFiles()
            ?.filter { it.isFile && it.name.startsWith("crash_") && it.name.endsWith(".txt") }
            ?.sortedByDescending { parseTimestamp(it.name) }
            ?: return
        if (files.size > maxFiles) {
            files.drop(maxFiles).forEach { it.delete() }
        }
    }

    private fun parseTimestamp(fileName: String): Long {
        return fileName
            .removePrefix("crash_")
            .removeSuffix(".txt")
            .toLongOrNull()
            ?: 0L
    }

    companion object {
        const val MAX_CRASH_FILES = 5
        private const val SEEN_MARKER_NAME = ".last_seen"
    }
}

object LocalCrashLogger {
    private const val DIR_NAME = "crash_logs"

    @Volatile
    private var installed = false

    fun storage(context: Context): CrashLogStorage {
        return CrashLogStorage(File(context.applicationContext.filesDir, DIR_NAME))
    }

    @Synchronized
    fun install(context: Context) {
        if (installed) return
        val appContext = context.applicationContext
        val previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                storage(appContext).save(
                    throwable = throwable,
                    threadName = thread.name,
                    appVersion = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                    schemaVersion = AppDatabase.CURRENT_SCHEMA_VERSION
                )
            }
            previousHandler?.uncaughtException(thread, throwable)
        }
        installed = true
    }

    fun latestUnseen(context: Context): CrashLogRecord? =
        runCatching { storage(context).latestUnseen() }.getOrNull()

    fun listLogs(context: Context): List<CrashLogRecord> =
        runCatching { storage(context).listLogs() }.getOrDefault(emptyList())

    fun markSeen(context: Context, fileName: String) {
        storage(context).markSeen(fileName)
    }

    fun clearAll(context: Context) {
        storage(context).clearAll()
    }

    /** Debug-only crash trigger to verify local crash log capture & banner. */
    fun triggerTestCrashIfDebug() {
        if (BuildConfig.DEBUG) {
            throw RuntimeException("Simulasi crash debug (uji crash log lokal)")
        }
    }
}

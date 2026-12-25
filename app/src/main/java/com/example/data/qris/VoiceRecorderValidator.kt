package com.example.data.qris

import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Pure JVM validator and atomic writer for recorded voice pack clips.
 */
object VoiceRecorderValidator {

    const val MIN_CLIP_DURATION_MS = 500L
    const val MIN_CLIP_FILE_BYTES = 512L

    fun validateDuration(rawDurationMs: Long): String? {
        if (rawDurationMs < MIN_CLIP_DURATION_MS) {
            return "Rekaman terlalu pendek (${rawDurationMs} ms). Tahan minimal 0,5 detik agar kata tidak terpotong."
        }
        return null
    }

    fun validateFileBytes(byteCount: Long): String? {
        if (byteCount <= MIN_CLIP_FILE_BYTES) {
            return "Ukuran file klip terlalu kecil atau kosong ($byteCount byte)."
        }
        return null
    }

    /**
     * Atomically writes bytes to `<target>.tmp`, flushes + `fd.sync()`, verifies byte count,
     * and replaces [targetFile] cleanly so interrupted writes never leave a corrupt clip.
     */
    fun writeAtomicAndVerify(
        targetFile: File,
        bytes: ByteArray,
        enforceMinBytes: Boolean = false
    ) {
        require(bytes.isNotEmpty()) { "Byte audio kosong." }
        if (enforceMinBytes) {
            validateFileBytes(bytes.size.toLong())?.let { throw IllegalArgumentException(it) }
        }
        val parent = targetFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmpFile = File(parent, "${targetFile.name}.tmp")
        try {
            FileOutputStream(tmpFile).use { fos ->
                fos.write(bytes)
                fos.flush()
                fos.fd.sync()
            }
            val tmpLen = tmpFile.length()
            if (tmpLen != bytes.size.toLong()) {
                throw IllegalStateException(
                    "Ukuran file sementara tidak sesuai (${tmpLen} != ${bytes.size} byte)."
                )
            }
            val readBackLen = FileInputStream(tmpFile).use { it.readBytes().size }
            if (readBackLen != bytes.size) {
                throw IllegalStateException(
                    "Verifikasi baca ulang gagal (${readBackLen} != ${bytes.size} byte)."
                )
            }
            if (targetFile.exists() && !targetFile.delete()) {
                // On some filesystems renameTo overwrites cleanly; try anyway
            }
            if (!tmpFile.renameTo(targetFile)) {
                tmpFile.copyTo(targetFile, overwrite = true)
                tmpFile.delete()
            }
            if (!targetFile.exists() || targetFile.length() != bytes.size.toLong()) {
                throw IllegalStateException("File klip tidak ditemukan atau rusak setelah disimpan: ${targetFile.name}")
            }
        } catch (e: Exception) {
            runCatching { tmpFile.delete() }
            throw e
        }
    }
}

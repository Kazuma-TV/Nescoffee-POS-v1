package com.example

import com.example.data.qris.VoiceRecorderValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VoiceRecorderValidationTest {

    @Test
    fun rejectsShortDurationAndAcceptsValidDuration() {
        assertNotNull(VoiceRecorderValidator.validateDuration(0L))
        assertNotNull(VoiceRecorderValidator.validateDuration(499L))
        assertNull(VoiceRecorderValidator.validateDuration(500L))
        assertNull(VoiceRecorderValidator.validateDuration(1_800L))
    }

    @Test
    fun rejectsTooSmallFilesAndAcceptsValidSize() {
        assertNotNull(VoiceRecorderValidator.validateFileBytes(0L))
        assertNotNull(VoiceRecorderValidator.validateFileBytes(512L))
        assertNull(VoiceRecorderValidator.validateFileBytes(513L))
    }

    @Test
    fun atomicWriteCreatesParentAndReplacesSafely() {
        val tempDir = File(System.getProperty("java.io.tmpdir"), "vr_test_${System.nanoTime()}")
        val target = File(tempDir, "nested/clip_01.pcm")
        try {
            val payload = ByteArray(1024) { (it % 127).toByte() }
            VoiceRecorderValidator.writeAtomicAndVerify(target, payload, enforceMinBytes = true)
            assertTrue(target.exists())
            assertEquals(1024L, target.length())
            assertTrue(!File(target.parentFile, "${target.name}.tmp").exists())
        } finally {
            tempDir.deleteRecursively()
        }
    }
}

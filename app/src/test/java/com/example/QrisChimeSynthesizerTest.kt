package com.example

import com.example.data.qris.QrisChimeSynthesizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QrisChimeSynthesizerTest {

    @Test
    fun containsEightDistinctVariants() {
        assertEquals(8, QrisChimeSynthesizer.ALL_VARIANTS.size)
        assertEquals(8, QrisChimeSynthesizer.ALL_IDS.size)
        assertTrue(QrisChimeSynthesizer.VARIANT_NONE in QrisChimeSynthesizer.ALL_IDS)
        assertTrue(QrisChimeSynthesizer.VARIANT_KASIR_DING in QrisChimeSynthesizer.ALL_IDS)
    }

    @Test
    fun noneProducesEmptyPcmAndOtherVariantsProduceNonSilentUniqueBuffers() {
        assertEquals(0, QrisChimeSynthesizer.generatePcm16(QrisChimeSynthesizer.VARIANT_NONE).size)

        val fingerprints = mutableSetOf<String>()
        QrisChimeSynthesizer.ALL_VARIANTS
            .filter { it.id != QrisChimeSynthesizer.VARIANT_NONE }
            .forEach { variant ->
                val pcm = QrisChimeSynthesizer.generatePcm16(variant.id, volume = 0.85f)
                assertTrue("Expected non-empty PCM for ${variant.id}", pcm.size > 4000)
                val maxAmp = pcm.maxOf { kotlin.math.abs(it.toInt()) }
                assertTrue("Expected audible amplitude for ${variant.id}", maxAmp > 1000)
                val wav = QrisChimeSynthesizer.encodeWav(pcm)
                assertEquals('R'.code.toByte(), wav[0])
                assertEquals('I'.code.toByte(), wav[1])
                assertEquals('F'.code.toByte(), wav[2])
                assertEquals('F'.code.toByte(), wav[3])
                assertEquals(44 + pcm.size * 2, wav.size)
                fingerprints.add("${pcm.size}:${pcm[500]}:${pcm[pcm.size / 2]}")
            }
        assertEquals(7, fingerprints.size)
    }

    @Test
    fun normalizeAndVolumeClampWorkSafely() {
        assertEquals(QrisChimeSynthesizer.DEFAULT_VARIANT_ID, QrisChimeSynthesizer.normalizeVariantId("unknown"))
        assertEquals(QrisChimeSynthesizer.DEFAULT_VARIANT_ID, QrisChimeSynthesizer.normalizeVariantId(null))
        assertEquals(0.2f, QrisChimeSynthesizer.clampVolume(0.01f), 0.001f)
        assertEquals(1.0f, QrisChimeSynthesizer.clampVolume(2.5f), 0.001f)
        assertFalse(QrisChimeSynthesizer.generatePcm24k(QrisChimeSynthesizer.VARIANT_DING_DONG).isEmpty())
    }
}

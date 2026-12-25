package com.example

import com.example.data.qris.TtsLocaleFallbackPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale

class TtsLocaleFallbackPolicyTest {

    @Test
    fun localeFallbackChainStartsWithIndonesianAndDeduplicates() {
        val idLocale = Locale.forLanguageTag("id-ID")
        val chain = TtsLocaleFallbackPolicy.buildLocaleFallbackChain(idLocale)
        assertTrue(TtsLocaleFallbackPolicy.isIndonesianLocale(chain[0]))
        assertEquals("ID", chain[0].country)
        assertTrue(chain.any { it.country.isEmpty() && TtsLocaleFallbackPolicy.isIndonesianLocale(it) })
        // JVM normalizes "id" and "in" identically, so duplicates are removed cleanly
        val uniqueKeys = chain.map { "${it.language}-${it.country}" }.toSet()
        assertEquals(chain.size, uniqueKeys.size)
        assertEquals(2, chain.size)
    }

    @Test
    fun localeFallbackChainAppendsDistinctSystemLocale() {
        val chain = TtsLocaleFallbackPolicy.buildLocaleFallbackChain(Locale.US)
        assertEquals(Locale.US, chain.last())
        assertTrue(chain.size >= 3)
        assertTrue(TtsLocaleFallbackPolicy.isIndonesianLocale(chain.first()))
    }

    @Test
    fun engineFallbackOrderPutsDefaultThenGoogleThenOthers() {
        val order = TtsLocaleFallbackPolicy.buildEngineFallbackOrder(
            listOf("com.samsung.SMT", "com.google.android.tts", "com.example.tts", "com.samsung.SMT")
        )
        assertNull(order[0])
        assertEquals(TtsLocaleFallbackPolicy.GOOGLE_TTS_PACKAGE, order[1])
        assertEquals("com.samsung.SMT", order[2])
        assertEquals("com.example.tts", order[3])
        assertEquals(4, order.size)
    }

    @Test
    fun isIndonesianLocaleAndLangSupportChecks() {
        assertTrue(TtsLocaleFallbackPolicy.isIndonesianLocale(Locale.forLanguageTag("id-ID")))
        assertTrue(TtsLocaleFallbackPolicy.isIndonesianLocale(Locale.forLanguageTag("in-ID")))
        assertFalse(TtsLocaleFallbackPolicy.isIndonesianLocale(Locale.ENGLISH))
        assertFalse(TtsLocaleFallbackPolicy.isIndonesianLocale(null))

        assertTrue(TtsLocaleFallbackPolicy.isLanguageSupported(0))
        assertTrue(TtsLocaleFallbackPolicy.isLanguageSupported(1))
        assertFalse(TtsLocaleFallbackPolicy.isLanguageSupported(TtsLocaleFallbackPolicy.LANG_MISSING_DATA_CODE))
        assertFalse(TtsLocaleFallbackPolicy.isLanguageSupported(TtsLocaleFallbackPolicy.LANG_NOT_SUPPORTED_CODE))
    }
}

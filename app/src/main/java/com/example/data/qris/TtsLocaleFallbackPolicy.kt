package com.example.data.qris

import java.util.Locale

/**
 * Pure JVM fallback policy for Android TextToSpeech engines and locales.
 * Order:
 * - Engines: system default (null) -> Google TTS ("com.google.android.tts") -> any other discovered engine.
 * - Locales: id-ID -> in-ID -> id -> device default locale (deduplicated).
 */
object TtsLocaleFallbackPolicy {

    const val GOOGLE_TTS_PACKAGE = "com.google.android.tts"

    // Mirror TextToSpeech constants without importing android.* so JVM tests run cleanly.
    const val LANG_MISSING_DATA_CODE = -1
    const val LANG_NOT_SUPPORTED_CODE = -2

    fun buildLocaleFallbackChain(systemDefault: Locale = Locale.getDefault()): List<Locale> {
        val candidates = listOf(
            Locale("id", "ID"),
            Locale("in", "ID"),
            Locale("id"),
            systemDefault
        )
        val seen = LinkedHashSet<String>()
        val result = ArrayList<Locale>(candidates.size)
        for (locale in candidates) {
            val key = "${locale.language.lowercase(Locale.ROOT)}-${locale.country.uppercase(Locale.ROOT)}"
            if (seen.add(key)) {
                result.add(locale)
            }
        }
        return result
    }

    fun buildEngineFallbackOrder(discoveredPackages: List<String>): List<String?> {
        val result = ArrayList<String?>()
        result.add(null) // system default engine first
        val seen = LinkedHashSet<String>()
        if (seen.add(GOOGLE_TTS_PACKAGE)) {
            result.add(GOOGLE_TTS_PACKAGE)
        }
        for (pkg in discoveredPackages) {
            val clean = pkg.trim()
            if (clean.isNotEmpty() && seen.add(clean)) {
                result.add(clean)
            }
        }
        return result
    }

    fun isIndonesianLocale(locale: Locale?): Boolean {
        val lang = locale?.language?.lowercase(Locale.ROOT) ?: return false
        return lang == "id" || lang == "in"
    }

    fun isLanguageSupported(resultCode: Int): Boolean =
        resultCode != LANG_MISSING_DATA_CODE && resultCode != LANG_NOT_SUPPORTED_CODE
}

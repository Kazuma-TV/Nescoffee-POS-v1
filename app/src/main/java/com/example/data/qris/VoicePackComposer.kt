package com.example.data.qris

import com.example.data.local.QrisSoundDefaults
import com.example.data.local.Terbilang

data class VoiceClipPromptSpec(
    val clipKey: String,
    val label: String,
    val spokenText: String,
    val isRequired: Boolean
)

/**
 * Pure Kotlin composer for Indonesian QRIS amount announcements from modular 24kHz PCM clips.
 * Exact 21 required core keys (including MILIAR, RUPIAH, PREFIX) + optional whole-amount shortcuts (`AMOUNT_<n>`).
 * Also accepts legacy packs that contain `NOL` for amount 0.
 */
object VoicePackComposer {

    val REQUIRED_SPECS: List<VoiceClipPromptSpec> = listOf(
        VoiceClipPromptSpec("SATU", "Angka 1", "satu", true),
        VoiceClipPromptSpec("DUA", "Angka 2", "dua", true),
        VoiceClipPromptSpec("TIGA", "Angka 3", "tiga", true),
        VoiceClipPromptSpec("EMPAT", "Angka 4", "empat", true),
        VoiceClipPromptSpec("LIMA", "Angka 5", "lima", true),
        VoiceClipPromptSpec("ENAM", "Angka 6", "enam", true),
        VoiceClipPromptSpec("TUJUH", "Angka 7", "tujuh", true),
        VoiceClipPromptSpec("DELAPAN", "Angka 8", "delapan", true),
        VoiceClipPromptSpec("SEMBILAN", "Angka 9", "sembilan", true),
        VoiceClipPromptSpec("SEPULUH", "Angka 10", "sepuluh", true),
        VoiceClipPromptSpec("SEBELAS", "Angka 11", "sebelas", true),
        VoiceClipPromptSpec("BELAS", "Kata belas", "belas", true),
        VoiceClipPromptSpec("PULUH", "Kata puluh", "puluh", true),
        VoiceClipPromptSpec("SERATUS", "Kata seratus", "seratus", true),
        VoiceClipPromptSpec("RATUS", "Kata ratus", "ratus", true),
        VoiceClipPromptSpec("SERIBU", "Kata seribu", "seribu", true),
        VoiceClipPromptSpec("RIBU", "Kata ribu", "ribu", true),
        VoiceClipPromptSpec("JUTA", "Kata juta", "juta", true),
        VoiceClipPromptSpec("MILIAR", "Kata miliar", "miliar", true),
        VoiceClipPromptSpec("RUPIAH", "Kata rupiah", "rupiah", true),
        VoiceClipPromptSpec("PREFIX", "Kalimat pembuka", QrisSoundDefaults.DEFAULT_PREFIX, true)
    )

    val REQUIRED_KEYS_ORDERED: List<String> = REQUIRED_SPECS.map { it.clipKey }
    val REQUIRED_KEYS: Set<String> = REQUIRED_KEYS_ORDERED.toSet()

    const val MAX_SUPPORTED_AMOUNT: Long = 999_999_999_999L

    /** Top 30 common cafe transaction amounts in Rupiah for optional single-clip shortcuts. */
    val COMMON_AMOUNTS: List<Long> = listOf(
        1_000L, 2_000L, 3_000L, 4_000L, 5_000L,
        6_000L, 7_000L, 8_000L, 9_000L, 10_000L,
        11_000L, 12_000L, 13_000L, 14_000L, 15_000L,
        16_000L, 17_000L, 18_000L, 19_000L, 20_000L,
        22_000L, 24_000L, 25_000L, 28_000L, 30_000L,
        35_000L, 40_000L, 45_000L, 50_000L, 100_000L
    )

    val OPTIONAL_AMOUNT_SPECS: List<VoiceClipPromptSpec> = COMMON_AMOUNTS.map { amt ->
        VoiceClipPromptSpec(
            clipKey = amountClipKey(amt),
            label = "Nominal Rp ${amt.toString().reversed().chunked(3).joinToString(".").reversed()}",
            spokenText = "${Terbilang.toWords(amt)} rupiah",
            isRequired = false
        )
    }

    fun amountClipKey(amount: Long): String = "AMOUNT_$amount"

    fun requiredDoneCount(availableKeys: Set<String>): Int =
        REQUIRED_KEYS.count { it in availableKeys }

    fun allRequiredPresent(availableKeys: Set<String>): Boolean =
        availableKeys.containsAll(REQUIRED_KEYS)

    fun missingRequiredKeys(availableKeys: Set<String>): List<String> =
        REQUIRED_KEYS_ORDERED.filter { it !in availableKeys }

    fun specsForPack(includeCommonAmounts: Boolean): List<VoiceClipPromptSpec> =
        if (includeCommonAmounts) REQUIRED_SPECS + OPTIONAL_AMOUNT_SPECS else REQUIRED_SPECS

    fun buildPlainTextRecordingScript(prefixText: String = QrisSoundDefaults.DEFAULT_PREFIX): String = buildString {
        appendLine("NASKAH REKAMAN PAKET SUARA QRIS (21 Klip)")
        appendLine("Petunjuk: Ucapkan setiap baris secara terpisah dengan jeda hening sekitar 1 detik di antara baris.")
        appendLine("Simpan dalam format WAV, MP3, M4A, OGG, atau FLAC.")
        appendLine()
        REQUIRED_SPECS.forEachIndexed { idx, spec ->
            val spoken = if (spec.clipKey == "PREFIX") {
                prefixText.trim().ifEmpty { QrisSoundDefaults.DEFAULT_PREFIX }
            } else {
                spec.spokenText
            }
            appendLine("${idx + 1}. [${spec.clipKey}] $spoken")
        }
    }.trim()

    /**
     * Composes an ordered list of clip keys to speak [amount] in Indonesian.
     * Supports legacy packs missing `MILIAR` when [amount] < 1_000_000_000L if all needed tokens exist.
     * Returns null if any needed clip key is missing or amount is out of range, so callers fall back to System TTS.
     */
    fun composeClipSequence(
        amount: Long,
        availableKeys: Set<String>,
        includePrefix: Boolean = true
    ): List<String>? {
        if (amount < 0L || amount > MAX_SUPPORTED_AMOUNT) return null

        val result = mutableListOf<String>()
        if (includePrefix) {
            if ("PREFIX" !in availableKeys) return null
            result.add("PREFIX")
        }

        val shortcutKey = amountClipKey(amount)
        if (shortcutKey in availableKeys) {
            result.add(shortcutKey)
            return result
        }

        val numberTokens = decomposeNumberTokens(amount)
        if (numberTokens.isEmpty()) return null
        // For new 21-key packs, require all 21; for legacy packs (<1B with NOL), allow if every needed token exists
        val hasAllRequired = allRequiredPresent(availableKeys)
        val neededKeys = (numberTokens + "RUPIAH").toSet()
        if (!hasAllRequired && !(amount < 1_000_000_000L && availableKeys.containsAll(neededKeys))) {
            return null
        }
        if (!availableKeys.containsAll(neededKeys)) return null

        result.addAll(numberTokens)
        result.add("RUPIAH")
        return result
    }

    fun decomposeNumberTokens(amount: Long): List<String> {
        if (amount < 0L || amount > MAX_SUPPORTED_AMOUNT) return emptyList()
        if (amount == 0L) return listOf("NOL")
        val out = mutableListOf<String>()
        appendCompound(amount, out)
        return out
    }

    private fun appendCompound(n: Long, out: MutableList<String>) {
        when {
            n == 0L -> Unit
            n < 12L -> out.add(smallDigitKey(n.toInt()))
            n < 20L -> {
                out.add(smallDigitKey((n - 10L).toInt()))
                out.add("BELAS")
            }
            n < 100L -> {
                out.add(smallDigitKey((n / 10L).toInt()))
                out.add("PULUH")
                if (n % 10L != 0L) appendCompound(n % 10L, out)
            }
            n < 200L -> {
                out.add("SERATUS")
                if (n % 100L != 0L) appendCompound(n % 100L, out)
            }
            n < 1_000L -> {
                out.add(smallDigitKey((n / 100L).toInt()))
                out.add("RATUS")
                if (n % 100L != 0L) appendCompound(n % 100L, out)
            }
            n < 2_000L -> {
                out.add("SERIBU")
                if (n % 1_000L != 0L) appendCompound(n % 1_000L, out)
            }
            n < 1_000_000L -> {
                appendCompound(n / 1_000L, out)
                out.add("RIBU")
                if (n % 1_000L != 0L) appendCompound(n % 1_000L, out)
            }
            n < 1_000_000_000L -> {
                appendCompound(n / 1_000_000L, out)
                out.add("JUTA")
                if (n % 1_000_000L != 0L) appendCompound(n % 1_000_000L, out)
            }
            else -> {
                appendCompound(n / 1_000_000_000L, out)
                out.add("MILIAR")
                if (n % 1_000_000_000L != 0L) appendCompound(n % 1_000_000_000L, out)
            }
        }
    }

    private fun smallDigitKey(value: Int): String = when (value) {
        1 -> "SATU"
        2 -> "DUA"
        3 -> "TIGA"
        4 -> "EMPAT"
        5 -> "LIMA"
        6 -> "ENAM"
        7 -> "TUJUH"
        8 -> "DELAPAN"
        9 -> "SEMBILAN"
        10 -> "SEPULUH"
        11 -> "SEBELAS"
        else -> error("Unsupported small digit: $value")
    }
}

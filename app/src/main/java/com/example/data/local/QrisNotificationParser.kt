package com.example.data.local

import com.example.data.local.entity.QrisNotificationStatus

object QrisSoundDefaults {
    const val DEFAULT_PREFIX = "Pembayaran QRIS diterima"
    const val MIN_AMOUNT = 1L
    const val MAX_AMOUNT = 100_000_000L
    const val DEDUP_WINDOW_MILLIS = 120_000L
    const val RETENTION_MILLIS = 30L * 24L * 60L * 60L * 1000L
    const val MAX_RAW_TEXT_LEN = 500
    const val BALANCE_MARKER_LOOKBACK_CHARS = 12

    val PAYMENT_KEYWORDS = listOf(
        "diterima",
        "menerima",
        "masuk",
        "pembayaran",
        "received",
        "payment",
        "qris",
        "kredit",
        "credit"
    )

    val IGNORE_KEYWORDS = listOf(
        "cashback",
        "promo",
        "otp",
        "kode verifikasi",
        "tagihan",
        "voucher",
        "diskon"
    )

    val BALANCE_MARKERS = listOf(
        "saldo",
        "balance",
        "sisa"
    )
}

object QrisReasonCode {
    const val DIUMUMKAN = "DIUMUMKAN"
    const val TANPA_KATA_KUNCI = "TANPA_KATA_KUNCI"
    const val KATA_ABAIKAN = "KATA_ABAIKAN"
    const val HANYA_SALDO = "HANYA_SALDO"
    const val TANPA_NOMINAL = "TANPA_NOMINAL"
    const val NOMINAL_DILUAR_BATAS = "NOMINAL_DILUAR_BATAS"
    const val DUPLIKAT = "DUPLIKAT"
    const val DILUAR_JAM_AKTIF = "DILUAR_JAM_AKTIF"
    const val SUARA_GAGAL = "SUARA_GAGAL"
}

data class QrisParseRules(
    val paymentKeywords: List<String> = QrisSoundDefaults.PAYMENT_KEYWORDS,
    val ignoreKeywords: List<String> = QrisSoundDefaults.IGNORE_KEYWORDS,
    val balanceMarkers: List<String> = QrisSoundDefaults.BALANCE_MARKERS,
    val prefix: String = QrisSoundDefaults.DEFAULT_PREFIX
)

data class QrisParseResult(
    val status: String,
    val parsedAmount: Long?,
    val reason: String?,
    val speechText: String?,
    val reasonCode: String? = null
)

/**
 * Pure Kotlin parser for Indonesian bank/merchant QRIS payment notifications.
 */
object QrisNotificationParser {

    // Matches "Rp" (optional dot) or "IDR", optional space, followed by digits and ./, separators.
    private val CURRENCY_AMOUNT_REGEX = Regex(
        pattern = """(?i)\b(?:rp\.?|idr)\s*([0-9][0-9.,]*)"""
    )

    fun joinNotificationText(
        title: String?,
        text: String?,
        bigText: String?,
        subText: String?,
        textLines: List<String>?
    ): String {
        val parts = buildList {
            title?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            text?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            bigText?.trim()?.takeIf { it.isNotEmpty() }?.let { bt ->
                if (bt != text?.trim()) add(bt)
            }
            subText?.trim()?.takeIf { it.isNotEmpty() }?.let(::add)
            textLines?.forEach { line ->
                line.trim().takeIf { it.isNotEmpty() }?.let(::add)
            }
        }
        return parts.joinToString(" • ")
    }

    fun truncateRawText(raw: String): String =
        if (raw.length <= QrisSoundDefaults.MAX_RAW_TEXT_LEN) raw
        else raw.substring(0, QrisSoundDefaults.MAX_RAW_TEXT_LEN)

    fun normalizeForDedup(text: String): String =
        text.lowercase().trim().replace(Regex("\\s+"), " ")

    fun buildSpeechText(prefix: String, amount: Long): String {
        val cleanPrefix = prefix.trim().ifEmpty { QrisSoundDefaults.DEFAULT_PREFIX }
        return "$cleanPrefix, ${Terbilang.toWords(amount)} rupiah"
    }

    fun parseCsvKeywords(raw: String): List<String> =
        raw.split(',', '\n')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()

    fun formatKeywordsCsv(keywords: List<String>): String = keywords.joinToString(", ")

    fun minuteOfDayForTimestamp(
        timestampMillis: Long,
        timeZone: java.util.TimeZone = java.util.TimeZone.getDefault()
    ): Int {
        val cal = java.util.Calendar.getInstance(timeZone).apply {
            timeInMillis = timestampMillis
        }
        return cal.get(java.util.Calendar.HOUR_OF_DAY) * 60 + cal.get(java.util.Calendar.MINUTE)
    }

    fun isWithinActiveHours(
        minuteOfDay: Int,
        startMinute: Int,
        endMinute: Int
    ): Boolean {
        val cur = minuteOfDay.coerceIn(0, 1439)
        val start = startMinute.coerceIn(0, 1439)
        val end = endMinute.coerceIn(0, 1439)
        return when {
            start == end -> true // 24 hours active
            start < end -> cur in start until end
            else -> cur >= start || cur < end // Wraps past midnight (e.g. 22:00 - 06:00)
        }
    }

    fun formatMinuteOfDay(minuteOfDay: Int): String {
        val safe = minuteOfDay.coerceIn(0, 1439)
        val h = safe / 60
        val m = safe % 60
        return "${h.toString().padStart(2, '0')}:${m.toString().padStart(2, '0')}"
    }

    /**
     * Parses Indonesian currency string digits (without "Rp"/"IDR"):
     * - "." or "," followed by exactly 3 digits (before next separator/end) are thousand separators.
     * - a final separator followed by exactly 2 digits is a decimal part and is dropped.
     */
    fun parseIndonesianAmount(numberToken: String): Long? {
        var cleaned = numberToken.trim().trimEnd('.', ',')
        if (cleaned.isEmpty()) return null

        // Check if it ends with a decimal separator + exactly 2 digits (e.g. "15.000,00" or "15000.50")
        val decimalSuffixMatch = Regex("""[.,](\d{2})$""").find(cleaned)
        if (decimalSuffixMatch != null) {
            cleaned = cleaned.substring(0, decimalSuffixMatch.range.first)
        }

        // Strip thousand separators ("." or ",") — validate pattern so malformed strings are rejected
        val digitsOnly = cleaned.replace(".", "").replace(",", "")
        if (digitsOnly.isEmpty() || !digitsOnly.all { it.isDigit() }) return null
        return digitsOnly.toLongOrNull()
    }

    fun parse(
        combinedText: String,
        rules: QrisParseRules = QrisParseRules()
    ): QrisParseResult {
        val text = combinedText.trim()
        if (text.isEmpty()) {
            return ignored("Teks notifikasi kosong", QrisReasonCode.TANPA_KATA_KUNCI)
        }
        val lower = text.lowercase()

        // 1. Check ignore keywords
        val ignoreMatch = rules.ignoreKeywords
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .firstOrNull { lower.contains(it) }
        if (ignoreMatch != null) {
            return ignored("Kata diabaikan: $ignoreMatch", QrisReasonCode.KATA_ABAIKAN)
        }

        // 2. Require at least one payment keyword
        val paymentKwMatches = rules.paymentKeywords
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .mapNotNull { kw ->
                val idx = lower.indexOf(kw)
                if (idx >= 0) kw to idx else null
            }
        if (paymentKwMatches.isEmpty()) {
            return ignored("Tidak ada kata kunci pembayaran", QrisReasonCode.TANPA_KATA_KUNCI)
        }
        val firstPaymentKwIndex = paymentKwMatches.minOf { it.second }

        // 3. Extract all currency candidates, skipping amounts preceded by balance markers within ~12 chars
        val markers = rules.balanceMarkers
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }

        val candidates = mutableListOf<Pair<Int, Long>>()
        var sawAnyMatch = false
        var sawBalanceOnly = false
        var sawOutOfBounds = false
        for (match in CURRENCY_AMOUNT_REGEX.findAll(text)) {
            sawAnyMatch = true
            val startIdx = match.range.first
            val lookbackStart = (startIdx - QrisSoundDefaults.BALANCE_MARKER_LOOKBACK_CHARS).coerceAtLeast(0)
            val prefixWindow = lower.substring(lookbackStart, startIdx)
            val isBalance = markers.any { marker -> prefixWindow.contains(marker) }
            if (isBalance) {
                sawBalanceOnly = true
                continue
            }

            val amount = parseIndonesianAmount(match.groupValues[1]) ?: continue
            if (amount in QrisSoundDefaults.MIN_AMOUNT..QrisSoundDefaults.MAX_AMOUNT) {
                candidates.add(startIdx to amount)
            } else {
                sawOutOfBounds = true
            }
        }

        if (candidates.isEmpty()) {
            return when {
                !sawAnyMatch -> ignored("Nominal Rupiah tidak ditemukan", QrisReasonCode.TANPA_NOMINAL)
                sawOutOfBounds -> ignored("Nominal di luar batas (Rp 1 - 100 jt)", QrisReasonCode.NOMINAL_DILUAR_BATAS)
                sawBalanceOnly -> ignored("Hanya menyebut nominal saldo", QrisReasonCode.HANYA_SALDO)
                else -> ignored("Nominal valid (Rp 1 - 100 jt) tidak ditemukan", QrisReasonCode.TANPA_NOMINAL)
            }
        }

        // Pick the first remaining amount after the first payment keyword; otherwise first remaining
        val chosen = candidates.firstOrNull { it.first >= firstPaymentKwIndex }?.second
            ?: candidates.first().second

        return QrisParseResult(
            status = QrisNotificationStatus.DIUMUMKAN,
            parsedAmount = chosen,
            reason = null,
            speechText = buildSpeechText(rules.prefix, chosen),
            reasonCode = QrisReasonCode.DIUMUMKAN
        )
    }

    fun isDuplicate(
        incomingPackage: String,
        incomingAmount: Long,
        incomingRawText: String,
        incomingTimeMillis: Long,
        recentPackage: String,
        recentAmount: Long?,
        recentRawText: String,
        recentTimeMillis: Long,
        windowMillis: Long = QrisSoundDefaults.DEDUP_WINDOW_MILLIS
    ): Boolean {
        if (incomingPackage != recentPackage) return false
        if (recentAmount != incomingAmount) return false
        if (kotlin.math.abs(incomingTimeMillis - recentTimeMillis) > windowMillis) return false
        return normalizeForDedup(incomingRawText) == normalizeForDedup(recentRawText)
    }

    private fun ignored(reason: String, reasonCode: String) = QrisParseResult(
        status = QrisNotificationStatus.DIABAIKAN,
        parsedAmount = null,
        reason = reason,
        speechText = null,
        reasonCode = reasonCode
    )
}

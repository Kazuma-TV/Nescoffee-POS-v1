package com.example.util

/**
 * Pure Kotlin helper for Indonesian thousand-separator amount input with stable caret tracking.
 * Handles typing, middle edits, deletion across separators, and paste sanitization.
 */
data class AmountInputState(
    val digits: String,
    val formattedText: String,
    val caretOffset: Int
)

object AmountInputFormatter {
    const val DEFAULT_MAX_DIGITS = 12 // Up to Rp 999.999.999.999

    /** Strips everything except ASCII digits and enforces [maxDigits]. */
    fun sanitizeDigits(input: String, maxDigits: Int = DEFAULT_MAX_DIGITS): String {
        val raw = buildString(input.length) {
            for (ch in input) {
                if (ch in '0'..'9') append(ch)
            }
        }
        val normalized = normalizeLeadingZeros(raw)
        return if (normalized.length > maxDigits) normalized.substring(0, maxDigits) else normalized
    }

    /** Formats a raw digit string with Indonesian dot thousand separators (e.g. "1250000" -> "1.250.000"). */
    fun formatDigitsWithSeparators(rawDigits: String): String {
        val digits = normalizeLeadingZeros(rawDigits.filter { it in '0'..'9' })
        if (digits.isEmpty()) return ""
        val sb = StringBuilder(digits.length + digits.length / 3)
        val len = digits.length
        for (i in 0 until len) {
            sb.append(digits[i])
            val remaining = len - i - 1
            if (remaining > 0 && remaining % 3 == 0) {
                sb.append('.')
            }
        }
        return sb.toString()
    }

    /** Parses formatted or raw Indonesian currency text into a non-negative Long (0 if empty/invalid). */
    fun parseToLong(text: String): Long {
        val digits = sanitizeDigits(text)
        return digits.toLongOrNull() ?: 0L
    }

    /**
     * Recomputes digits, formatted text, and caret offset cleanly across:
     * - appending/inserting digits
     * - backspacing a thousand separator dot (deletes the digit immediately before the dot)
     * - pasting formatted text such as "Rp 1.250.000" or "1,250,000"
     */
    fun formatWithCaret(
        previousText: String,
        previousCaret: Int,
        newText: String,
        newCaret: Int,
        maxDigits: Int = DEFAULT_MAX_DIGITS
    ): AmountInputState {
        val safePrevCaret = previousCaret.coerceIn(0, previousText.length)
        val safeNewCaret = newCaret.coerceIn(0, newText.length)

        // Detect single backspace directly on a '.' separator and delete the preceding digit instead.
        val deletedSeparator = newText.length == previousText.length - 1 &&
            safeNewCaret < previousText.length &&
            previousText[safeNewCaret] == '.' &&
            newText == previousText.removeRange(safeNewCaret, safeNewCaret + 1)

        if (deletedSeparator) {
            val digitIndexToRemove = countDigitsBefore(previousText, safeNewCaret) - 1
            val prevDigits = previousText.filter { it in '0'..'9' }
            if (digitIndexToRemove in prevDigits.indices) {
                val updatedRaw = prevDigits.removeRange(digitIndexToRemove, digitIndexToRemove + 1)
                val finalDigits = normalizeLeadingZeros(updatedRaw).take(maxDigits)
                val formatted = formatDigitsWithSeparators(finalDigits)
                val trimmedLeading = (updatedRaw.length - normalizeLeadingZeros(updatedRaw).length).coerceAtLeast(0)
                val targetDigitsBefore = (digitIndexToRemove - trimmedLeading).coerceIn(0, finalDigits.length)
                val caret = caretOffsetForDigitCount(formatted, targetDigitsBefore)
                return AmountInputState(finalDigits, formatted, caret)
            }
        }

        val rawDigits = newText.filter { it in '0'..'9' }
        val digitsBeforeInRaw = countDigitsBefore(newText, safeNewCaret)
        val normalized = normalizeLeadingZeros(rawDigits)
        val leadingZerosRemoved = (rawDigits.length - normalized.length).coerceAtLeast(0)
        val finalDigits = if (normalized.length > maxDigits) normalized.substring(0, maxDigits) else normalized
        val formatted = formatDigitsWithSeparators(finalDigits)

        val adjustedDigitsBefore = (digitsBeforeInRaw - leadingZerosRemoved)
            .coerceIn(0, finalDigits.length)
        val caret = if (finalDigits.isEmpty()) {
            0
        } else if (rawDigits.length > maxDigits && safeNewCaret == newText.length) {
            formatted.length
        } else {
            caretOffsetForDigitCount(formatted, adjustedDigitsBefore)
        }
        return AmountInputState(finalDigits, formatted, caret)
    }

    private fun normalizeLeadingZeros(raw: String): String {
        if (raw.isEmpty()) return ""
        val trimmed = raw.trimStart('0')
        return if (trimmed.isEmpty()) "0" else trimmed
    }

    private fun countDigitsBefore(text: String, endIndex: Int): Int {
        var count = 0
        val limit = endIndex.coerceIn(0, text.length)
        for (i in 0 until limit) {
            if (text[i] in '0'..'9') count++
        }
        return count
    }

    private fun caretOffsetForDigitCount(formatted: String, digitCount: Int): Int {
        if (digitCount <= 0) return 0
        var seen = 0
        for (i in formatted.indices) {
            if (formatted[i] in '0'..'9') {
                seen++
                if (seen == digitCount) return i + 1
            }
        }
        return formatted.length
    }
}

/**
 * Pure Kotlin debounce guard (default 400 ms) used for payment confirmations and destructive actions.
 */
class ActionDebouncer(private val intervalMs: Long = DEFAULT_INTERVAL_MS) {
    private var lastTriggerMs: Long = -intervalMs - 1L

    fun tryAcquire(nowMs: Long = System.currentTimeMillis()): Boolean {
        if (nowMs - lastTriggerMs < intervalMs) return false
        lastTriggerMs = nowMs
        return true
    }

    fun reset() {
        lastTriggerMs = -intervalMs - 1L
    }

    companion object {
        const val DEFAULT_INTERVAL_MS = 400L
    }
}

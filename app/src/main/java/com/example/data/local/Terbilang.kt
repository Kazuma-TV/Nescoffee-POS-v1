package com.example.data.local

/**
 * Pure Kotlin Indonesian number-to-words converter ("terbilang").
 * Supports whole numbers from 0 up to trillions.
 */
object Terbilang {

    private val ONES = arrayOf(
        "",
        "satu",
        "dua",
        "tiga",
        "empat",
        "lima",
        "enam",
        "tujuh",
        "delapan",
        "sembilan",
        "sepuluh",
        "sebelas"
    )

    private val MULTI_SPACE_REGEX = Regex("\\s+")

    fun toWords(value: Long): String {
        if (value == 0L) return "nol"
        if (value < 0L) return "minus ${toWords(-value)}"
        return convert(value).trim().replace(MULTI_SPACE_REGEX, " ")
    }

    private fun convert(n: Long): String = when {
        n < 12L -> ONES[n.toInt()]
        n < 20L -> "${ONES[(n - 10L).toInt()]} belas"
        n < 100L -> "${ONES[(n / 10L).toInt()]} puluh ${convert(n % 10L)}"
        n < 200L -> "seratus ${convert(n - 100L)}"
        n < 1_000L -> "${ONES[(n / 100L).toInt()]} ratus ${convert(n % 100L)}"
        n < 2_000L -> "seribu ${convert(n - 1_000L)}"
        n < 1_000_000L -> "${convert(n / 1_000L)} ribu ${convert(n % 1_000L)}"
        n < 1_000_000_000L -> "${convert(n / 1_000_000L)} juta ${convert(n % 1_000_000L)}"
        n < 1_000_000_000_000L -> "${convert(n / 1_000_000_000L)} miliar ${convert(n % 1_000_000_000L)}"
        else -> "${convert(n / 1_000_000_000_000L)} triliun ${convert(n % 1_000_000_000_000L)}"
    }
}

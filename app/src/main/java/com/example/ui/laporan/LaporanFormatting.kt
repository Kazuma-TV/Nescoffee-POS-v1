package com.example.ui.laporan

import java.util.Locale
import kotlin.math.abs

/**
 * Pure formatting and summary helpers for the redesigned Laporan tab.
 */
fun formatCompactChartValue(value: Long, metric: ChartMetric): String {
    if (metric == ChartMetric.CUPS) return value.toString()
    val absVal = abs(value)
    val sign = if (value < 0L) "-" else ""
    return when {
        absVal >= 1_000_000L -> {
            val jt = absVal / 1_000_000.0
            val formatted = if (absVal % 1_000_000L == 0L) {
                String.format(Locale.US, "%.0f", jt)
            } else {
                String.format(Locale.US, "%.1f", jt).replace('.', ',')
            }
            "${sign}${formatted}jt"
        }
        absVal >= 1_000L -> {
            val rb = absVal / 1_000.0
            val formatted = if (absVal % 1_000L == 0L) {
                String.format(Locale.US, "%.0f", rb)
            } else {
                String.format(Locale.US, "%.1f", rb).replace('.', ',')
            }
            "${sign}${formatted}rb"
        }
        else -> "$sign$absVal"
    }
}

/**
 * Returns the peak hour label (e.g., "12:00") from hourly bars, or null when all values <= 0.
 */
fun computePeakHourLabel(bars: List<ChartBarPoint>): String? {
    val peak = bars.maxByOrNull { it.value } ?: return null
    if (peak.value <= 0L) return null
    val hour = peak.label.trim().padStart(2, '0')
    return "$hour:00"
}

/**
 * Returns normalized (tunaiShare, qrisShare) proportions in [0f, 1f].
 */
fun computePaymentShare(tunai: Long, qris: Long): Pair<Float, Float> {
    val safeTunai = tunai.coerceAtLeast(0L)
    val safeQris = qris.coerceAtLeast(0L)
    val total = safeTunai + safeQris
    if (total <= 0L) return 0f to 0f
    return (safeTunai.toFloat() / total.toFloat()) to (safeQris.toFloat() / total.toFloat())
}

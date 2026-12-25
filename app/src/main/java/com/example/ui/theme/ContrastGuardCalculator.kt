package com.example.ui.theme

import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/**
 * Pure JVM WCAG 2.1 contrast calculator & hex color guard for custom UI accent colors.
 */
object ContrastGuardCalculator {

    const val WCAG_AA_NORMAL_TEXT = 4.5
    const val WCAG_AA_LARGE_TEXT = 3.0

    fun parseHexColor(raw: String): Long? {
        val cleaned = raw.trim().removePrefix("#")
        return when (cleaned.length) {
            6 -> cleaned.toLongOrNull(16)?.let { 0xFF000000L or it }
            8 -> cleaned.toLongOrNull(16)
            else -> null
        }
    }

    fun formatHexColor(argb: Long): String {
        val rgb = argb and 0x00FFFFFFL
        return String.format("#%06X", rgb)
    }

    fun relativeLuminance(argb: Long): Double {
        val r = ((argb shr 16) and 0xFF) / 255.0
        val g = ((argb shr 8) and 0xFF) / 255.0
        val b = (argb and 0xFF) / 255.0
        fun linearize(c: Double): Double =
            if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        return 0.2126 * linearize(r) + 0.7152 * linearize(g) + 0.0722 * linearize(b)
    }

    fun contrastRatio(fgArgb: Long, bgArgb: Long): Double {
        val l1 = relativeLuminance(fgArgb)
        val l2 = relativeLuminance(bgArgb)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun meetsWcagAa(fgArgb: Long, bgArgb: Long): Boolean =
        contrastRatio(fgArgb, bgArgb) >= WCAG_AA_NORMAL_TEXT

    fun pickReadableOnColor(bgArgb: Long): Long {
        val white = 0xFFFFFFFFL
        val darkInk = 0xFF1A1A1AL
        return if (contrastRatio(white, bgArgb) >= contrastRatio(darkInk, bgArgb)) white else darkInk
    }

    /**
     * Adjusts brightness of [accentArgb] until it reaches WCAG AA (>= 4.5:1) against [surfaceArgb].
     * Darkens on light surfaces and lightens on dark surfaces.
     */
    fun ensureWcagAaAccentOnSurface(accentArgb: Long, surfaceArgb: Long): Long {
        if (meetsWcagAa(accentArgb, surfaceArgb)) return accentArgb
        val darken = relativeLuminance(surfaceArgb) > 0.45
        var r = ((accentArgb shr 16) and 0xFF).toInt()
        var g = ((accentArgb shr 8) and 0xFF).toInt()
        var b = (accentArgb and 0xFF).toInt()
        for (step in 1..24) {
            if (darken) {
                r = (r * 0.90).toInt().coerceAtLeast(0)
                g = (g * 0.90).toInt().coerceAtLeast(0)
                b = (b * 0.90).toInt().coerceAtLeast(0)
            } else {
                r = (r + (255 - r) * 0.12).toInt().coerceAtMost(255)
                g = (g + (255 - g) * 0.12).toInt().coerceAtMost(255)
                b = (b + (255 - b) * 0.12).toInt().coerceAtMost(255)
            }
            val candidate = (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
            if (meetsWcagAa(candidate, surfaceArgb)) return candidate
        }
        return if (darken) 0xFF1A1A1AL else 0xFFF5F5F5L
    }
}

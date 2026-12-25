package com.example.ui.theme

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure Kotlin palette generator and WCAG contrast checker (unit-testable without Android runtime).
 * All colors are represented as 0xAARRGGBB Long values.
 */
data class GeneratedPalette(
    val primary: Long,
    val onPrimary: Long,
    val primaryContainer: Long,
    val onPrimaryContainer: Long,
    val secondary: Long,
    val onSecondary: Long,
    val secondaryContainer: Long,
    val onSecondaryContainer: Long,
    val tertiary: Long,
    val onTertiary: Long,
    val tertiaryContainer: Long,
    val onTertiaryContainer: Long,
    val background: Long,
    val onBackground: Long,
    val surface: Long,
    val onSurface: Long,
    val surfaceAlt: Long,
    val onSurfaceVariant: Long,
    val outline: Long,
    val outlineVariant: Long,
    val success: Long,
    val onSuccess: Long,
    val successContainer: Long,
    val danger: Long,
    val onDanger: Long,
    val dangerContainer: Long,
    val warning: Long,
    val warningContainer: Long
)

data class HslColor(
    val hue: Float,        // 0..360
    val saturation: Float, // 0..1
    val lightness: Float   // 0..1
)

object PaletteGenerator {

    fun seedArgbFromHueSat(hue: Float, saturation: Float): Long {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0.30f, 1.0f)
        // Pick a rich mid-tone lightness for the seed swatch
        return hslToArgb(h, s, 0.44f)
    }

    fun generateScheme(
        seedArgb: Long,
        isDark: Boolean,
        highContrast: Boolean = false
    ): GeneratedPalette {
        val seedHsl = argbToHsl(seedArgb)
        val pHue = seedHsl.hue
        val pSat = seedHsl.saturation.coerceIn(0.08f, 1.0f)
        val sHue = pHue
        val sSat = (pSat * 0.30f).coerceIn(0.04f, 0.45f)
        val tHue = (pHue + 60f) % 360f
        val tSat = (pSat * 0.60f).coerceIn(0.08f, 0.75f)
        val nHue = pHue
        val nSat = 0.04f
        val nvSat = 0.08f

        fun tone(h: Float, s: Float, t: Int): Long = hslToArgb(h, s, (t / 100f).coerceIn(0f, 1f))

        val minBodyContrast = if (highContrast) 7.0 else 4.5
        val minIconContrast = if (highContrast) 4.5 else 3.0

        return if (!isDark) {
            val bg = tone(nHue, nSat, 98)
            val surface = 0xFFFFFFFFL
            val surfaceAlt = tone(nHue, nSat, 94)
            val onBg = ensureContrast(tone(nHue, nSat, 10), bg, minBodyContrast)
            val onSurface = ensureContrast(tone(nHue, nSat, 10), surface, minBodyContrast)
            val onSurfaceVariant = ensureContrast(tone(nHue, nvSat, 32), surface, minBodyContrast)
            val outline = ensureContrast(tone(nHue, nvSat, if (highContrast) 25 else 50), surface, minIconContrast)
            val outlineVariant = tone(nHue, nvSat, if (highContrast) 45 else 82)

            val rawPrimary = tone(pHue, pSat, 40)
            val primary = adjustPairForContrast(rawPrimary, surface, minIconContrast, minBodyContrast, preferLightBg = true)
            val onPrimary = ensureContrast(0xFFFFFFFFL, primary, minBodyContrast)
            val primaryContainer = ensureContainerSupportsText(tone(pHue, pSat, 90), minBodyContrast, isDark = false)
            val onPrimaryContainer = ensureContrast(tone(pHue, pSat, 10), primaryContainer, minBodyContrast)

            val secondary = adjustPairForContrast(tone(sHue, sSat, 40), surface, minIconContrast, minBodyContrast, preferLightBg = true)
            val onSecondary = ensureContrast(0xFFFFFFFFL, secondary, minBodyContrast)
            val secondaryContainer = ensureContainerSupportsText(tone(sHue, sSat, 90), minBodyContrast, isDark = false)
            val onSecondaryContainer = ensureContrast(tone(sHue, sSat, 10), secondaryContainer, minBodyContrast)

            val tertiary = adjustPairForContrast(tone(tHue, tSat, 40), surface, minIconContrast, minBodyContrast, preferLightBg = true)
            val onTertiary = ensureContrast(0xFFFFFFFFL, tertiary, minBodyContrast)
            val tertiaryContainer = ensureContainerSupportsText(tone(tHue, tSat, 90), minBodyContrast, isDark = false)
            val onTertiaryContainer = ensureContrast(tone(tHue, tSat, 10), tertiaryContainer, minBodyContrast)

            val successContainer = 0xFFE5EFE6L
            val success = adjustPairForContrast(0xFF2E6B39L, successContainer, minBodyContrast, minBodyContrast, preferLightBg = true)
            val onSuccess = ensureContrast(0xFFFFFFFFL, success, minBodyContrast)
            val dangerContainer = 0xFFFBEAE8L
            val danger = adjustPairForContrast(0xFFB3261EL, dangerContainer, minBodyContrast, minBodyContrast, preferLightBg = true)
            val onDanger = ensureContrast(0xFFFFFFFFL, danger, minBodyContrast)
            val warningContainer = 0xFFFDF0D5L
            val warning = ensureContrast(0xFF6B4200L, warningContainer, minBodyContrast)

            GeneratedPalette(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = primaryContainer,
                onPrimaryContainer = onPrimaryContainer,
                secondary = secondary,
                onSecondary = onSecondary,
                secondaryContainer = secondaryContainer,
                onSecondaryContainer = onSecondaryContainer,
                tertiary = tertiary,
                onTertiary = onTertiary,
                tertiaryContainer = tertiaryContainer,
                onTertiaryContainer = onTertiaryContainer,
                background = bg,
                onBackground = onBg,
                surface = surface,
                onSurface = onSurface,
                surfaceAlt = surfaceAlt,
                onSurfaceVariant = onSurfaceVariant,
                outline = outline,
                outlineVariant = outlineVariant,
                success = success,
                onSuccess = onSuccess,
                successContainer = successContainer,
                danger = danger,
                onDanger = onDanger,
                dangerContainer = dangerContainer,
                warning = warning,
                warningContainer = warningContainer
            )
        } else {
            val bg = tone(nHue, nSat, 7)
            val surface = tone(nHue, nSat, 12)
            val surfaceAlt = tone(nHue, nSat, 17)
            val onBg = ensureContrast(tone(nHue, nSat, 92), bg, minBodyContrast)
            val onSurface = ensureContrast(tone(nHue, nSat, 92), surface, minBodyContrast)
            val onSurfaceVariant = ensureContrast(tone(nHue, nvSat, 74), surface, minBodyContrast)
            val outline = ensureContrast(tone(nHue, nvSat, if (highContrast) 78 else 55), surface, minIconContrast)
            val outlineVariant = tone(nHue, nvSat, if (highContrast) 55 else 28)

            val rawPrimary = tone(pHue, pSat, 80)
            val primary = adjustPairForContrast(rawPrimary, surface, minIconContrast, minBodyContrast, preferLightBg = false)
            val onPrimary = ensureContrast(tone(pHue, pSat, 16), primary, minBodyContrast)
            val primaryContainer = ensureContainerSupportsText(tone(pHue, pSat, 30), minBodyContrast, isDark = true)
            val onPrimaryContainer = ensureContrast(tone(pHue, pSat, 92), primaryContainer, minBodyContrast)

            val secondary = adjustPairForContrast(tone(sHue, sSat, 80), surface, minIconContrast, minBodyContrast, preferLightBg = false)
            val onSecondary = ensureContrast(tone(sHue, sSat, 18), secondary, minBodyContrast)
            val secondaryContainer = ensureContainerSupportsText(tone(sHue, sSat, 30), minBodyContrast, isDark = true)
            val onSecondaryContainer = ensureContrast(tone(sHue, sSat, 90), secondaryContainer, minBodyContrast)

            val tertiary = adjustPairForContrast(tone(tHue, tSat, 80), surface, minIconContrast, minBodyContrast, preferLightBg = false)
            val onTertiary = ensureContrast(tone(tHue, tSat, 18), tertiary, minBodyContrast)
            val tertiaryContainer = ensureContainerSupportsText(tone(tHue, tSat, 30), minBodyContrast, isDark = true)
            val onTertiaryContainer = ensureContrast(tone(tHue, tSat, 90), tertiaryContainer, minBodyContrast)

            val successContainer = 0xFF1E3222L
            val success = adjustPairForContrast(0xFF6FB57AL, successContainer, minBodyContrast, minBodyContrast, preferLightBg = false)
            val onSuccess = ensureContrast(0xFF0E2112L, success, minBodyContrast)
            val dangerContainer = 0xFF3E1C1AL
            val danger = adjustPairForContrast(0xFFE57C73L, dangerContainer, minBodyContrast, minBodyContrast, preferLightBg = false)
            val onDanger = ensureContrast(0xFF2B0B09L, danger, minBodyContrast)
            val warningContainer = 0xFF3B2B0DL
            val warning = ensureContrast(0xFFF2C26BL, warningContainer, minBodyContrast)

            GeneratedPalette(
                primary = primary,
                onPrimary = onPrimary,
                primaryContainer = primaryContainer,
                onPrimaryContainer = onPrimaryContainer,
                secondary = secondary,
                onSecondary = onSecondary,
                secondaryContainer = secondaryContainer,
                onSecondaryContainer = onSecondaryContainer,
                tertiary = tertiary,
                onTertiary = onTertiary,
                tertiaryContainer = tertiaryContainer,
                onTertiaryContainer = onTertiaryContainer,
                background = bg,
                onBackground = onBg,
                surface = surface,
                onSurface = onSurface,
                surfaceAlt = surfaceAlt,
                onSurfaceVariant = onSurfaceVariant,
                outline = outline,
                outlineVariant = outlineVariant,
                success = success,
                onSuccess = onSuccess,
                successContainer = successContainer,
                danger = danger,
                onDanger = onDanger,
                dangerContainer = dangerContainer,
                warning = warning,
                warningContainer = warningContainer
            )
        }
    }

    /**
     * Generates accent color specifically adjusted for KLASIK light or KLASIK dark ("Klasik malam").
     */
    fun klasikAccent(seedArgb: Long, isDark: Boolean, bgArgb: Long, highContrast: Boolean): Long {
        if (!isDark && (seedArgb and 0xFFFFFFL) == (PalettePreset.TERAKOTA.seedArgb and 0xFFFFFFL)) {
            return if (highContrast) ensureContrast(seedArgb, bgArgb, 4.5) else seedArgb
        }
        val hsl = argbToHsl(seedArgb)
        val targetLightness = if (isDark) max(hsl.lightness, 0.60f) else min(hsl.lightness, 0.44f)
        val candidate = hslToArgb(hsl.hue, hsl.saturation, targetLightness)
        return ensureContrast(candidate, bgArgb, if (highContrast) 4.5 else 3.2)
    }

    /**
     * Ensures [colorArgb] achieves at least [minSurfaceContrast] against [againstSurfaceArgb]
     * AND that either pure white or pure black achieves at least [minOnColorContrast] against it.
     */
    private fun adjustPairForContrast(
        colorArgb: Long,
        againstSurfaceArgb: Long,
        minSurfaceContrast: Double,
        minOnColorContrast: Double,
        preferLightBg: Boolean
    ): Long {
        val pureWhite = 0xFFFFFFFFL
        val pureBlack = 0xFF000000L

        fun meetsBoth(candidate: Long): Boolean {
            val surfaceOk = contrastRatio(candidate, againstSurfaceArgb) >= minSurfaceContrast
            val onOk = max(contrastRatio(pureWhite, candidate), contrastRatio(pureBlack, candidate)) >= minOnColorContrast
            return surfaceOk && onOk
        }

        val initial = ensureContrast(colorArgb, againstSurfaceArgb, minSurfaceContrast)
        if (meetsBoth(initial)) return initial

        val hsl = argbToHsl(initial)
        val primaryDir = if (preferLightBg) -1f else 1f
        for (dir in listOf(primaryDir, -primaryDir)) {
            var l = hsl.lightness
            for (step in 1..100) {
                l = (l + dir * 0.01f).coerceIn(0f, 1f)
                val candidate = hslToArgb(hsl.hue, hsl.saturation, l)
                if (meetsBoth(candidate)) return candidate
                if (l <= 0f || l >= 1f) break
            }
        }

        return if (contrastRatio(pureBlack, againstSurfaceArgb) >= contrastRatio(pureWhite, againstSurfaceArgb)) {
            pureBlack
        } else {
            pureWhite
        }
    }

    private fun ensureContainerSupportsText(
        containerArgb: Long,
        minTextContrast: Double,
        isDark: Boolean
    ): Long {
        val pureWhite = 0xFFFFFFFFL
        val pureBlack = 0xFF000000L
        if (max(contrastRatio(pureWhite, containerArgb), contrastRatio(pureBlack, containerArgb)) >= minTextContrast) {
            return containerArgb
        }
        val hsl = argbToHsl(containerArgb)
        val dir = if (isDark) -1f else 1f
        var l = hsl.lightness
        for (step in 1..100) {
            l = (l + dir * 0.01f).coerceIn(0f, 1f)
            val candidate = hslToArgb(hsl.hue, hsl.saturation, l)
            if (max(contrastRatio(pureWhite, candidate), contrastRatio(pureBlack, candidate)) >= minTextContrast) {
                return candidate
            }
            if (l <= 0f || l >= 1f) break
        }
        return if (isDark) pureBlack else pureWhite
    }

    /**
     * Shifts the lightness tone of [fgArgb] toward white or black until contrast ratio against [bgArgb] >= [minRatio].
     */
    fun ensureContrast(fgArgb: Long, bgArgb: Long, minRatio: Double): Long {
        if (contrastRatio(fgArgb, bgArgb) >= minRatio) return fgArgb
        val hsl = argbToHsl(fgArgb)
        val bgLum = relativeLuminance(bgArgb)
        // Prefer going lighter on dark backgrounds, darker on light backgrounds
        val preferredDir = if (bgLum < 0.5) 1f else -1f

        val attempt1 = searchLightness(hsl, bgArgb, minRatio, preferredDir)
        if (contrastRatio(attempt1, bgArgb) >= minRatio) return attempt1

        val attempt2 = searchLightness(hsl, bgArgb, minRatio, -preferredDir)
        if (contrastRatio(attempt2, bgArgb) >= minRatio) return attempt2

        val pureWhite = 0xFFFFFFFFL
        val pureBlack = 0xFF000000L
        return if (contrastRatio(pureWhite, bgArgb) >= contrastRatio(pureBlack, bgArgb)) pureWhite else pureBlack
    }

    private fun searchLightness(hsl: HslColor, bgArgb: Long, minRatio: Double, dir: Float): Long {
        var l = hsl.lightness
        var best = hslToArgb(hsl.hue, hsl.saturation, l)
        for (step in 1..100) {
            l = (l + dir * 0.01f).coerceIn(0f, 1f)
            val candidate = hslToArgb(hsl.hue, hsl.saturation, l)
            best = candidate
            if (contrastRatio(candidate, bgArgb) >= minRatio) return candidate
            if (l <= 0f || l >= 1f) break
        }
        return best
    }

    fun contrastRatio(fgArgb: Long, bgArgb: Long): Double {
        val l1 = relativeLuminance(fgArgb)
        val l2 = relativeLuminance(bgArgb)
        val lighter = max(l1, l2)
        val darker = min(l1, l2)
        return (lighter + 0.05) / (darker + 0.05)
    }

    fun relativeLuminance(argb: Long): Double {
        val r = channelToLinear(((argb shr 16) and 0xFFL).toInt())
        val g = channelToLinear(((argb shr 8) and 0xFFL).toInt())
        val b = channelToLinear((argb and 0xFFL).toInt())
        return 0.2126 * r + 0.7152 * g + 0.0722 * b
    }

    private fun channelToLinear(value: Int): Double {
        val c = value / 255.0
        return if (c <= 0.03928) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    fun blendArgb(fgArgb: Long, bgArgb: Long, alpha: Float): Long {
        val a = alpha.coerceIn(0f, 1f)
        val r = (((fgArgb shr 16) and 0xFFL) * a + ((bgArgb shr 16) and 0xFFL) * (1f - a)).roundToInt().coerceIn(0, 255)
        val g = (((fgArgb shr 8) and 0xFFL) * a + ((bgArgb shr 8) and 0xFFL) * (1f - a)).roundToInt().coerceIn(0, 255)
        val b = ((fgArgb and 0xFFL) * a + (bgArgb and 0xFFL) * (1f - a)).roundToInt().coerceIn(0, 255)
        return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }

    fun argbToHsl(argb: Long): HslColor {
        val r = ((argb shr 16) and 0xFFL) / 255f
        val g = ((argb shr 8) and 0xFFL) / 255f
        val b = (argb and 0xFFL) / 255f
        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val delta = maxC - minC
        val l = (maxC + minC) / 2f
        val s = if (delta == 0f) {
            0f
        } else {
            delta / (1f - abs(2f * l - 1f))
        }
        val h = when {
            delta == 0f -> 0f
            maxC == r -> 60f * (((g - b) / delta) % 6f)
            maxC == g -> 60f * (((b - r) / delta) + 2f)
            else -> 60f * (((r - g) / delta) + 4f)
        }
        return HslColor(
            hue = ((h % 360f) + 360f) % 360f,
            saturation = s.coerceIn(0f, 1f),
            lightness = l.coerceIn(0f, 1f)
        )
    }

    fun hslToArgb(hue: Float, saturation: Float, lightness: Float): Long {
        val h = ((hue % 360f) + 360f) % 360f
        val s = saturation.coerceIn(0f, 1f)
        val l = lightness.coerceIn(0f, 1f)
        val c = (1f - abs(2f * l - 1f)) * s
        val x = c * (1f - abs((h / 60f) % 2f - 1f))
        val m = l - c / 2f
        val (r1, g1, b1) = when {
            h < 60f -> Triple(c, x, 0f)
            h < 120f -> Triple(x, c, 0f)
            h < 180f -> Triple(0f, c, x)
            h < 240f -> Triple(0f, x, c)
            h < 300f -> Triple(x, 0f, c)
            else -> Triple(c, 0f, x)
        }
        val r = ((r1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val g = ((g1 + m) * 255f).roundToInt().coerceIn(0, 255)
        val b = ((b1 + m) * 255f).roundToInt().coerceIn(0, 255)
        return (0xFFL shl 24) or (r.toLong() shl 16) or (g.toLong() shl 8) or b.toLong()
    }
}

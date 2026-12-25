package com.example.ui.theme

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import java.util.Calendar
import java.util.TimeZone

enum class AppStyle(val key: String, val label: String, val subtitle: String) {
    KLASIK("KLASIK", "Klasik", "Kertas struk, garis tinta tegas"),
    MINIMALIS("MINIMALIS", "Minimalis", "Bersih, lapang, garis halus"),
    MATERIAL3("MATERIAL3", "Material 3", "Standar Android modern"),
    KACA("KACA", "Kaca", "Permukaan buram tembus cahaya");

    companion object {
        fun fromKey(key: String?): AppStyle = entries.firstOrNull { it.key == key } ?: MINIMALIS
    }
}

enum class ColorMode(val key: String, val label: String) {
    TERANG("TERANG", "Terang"),
    GELAP("GELAP", "Gelap"),
    SISTEM("SISTEM", "Ikuti sistem"),
    JADWAL("JADWAL", "Jadwal");

    companion object {
        fun fromKey(key: String?): ColorMode = entries.firstOrNull { it.key == key } ?: SISTEM
    }
}

enum class PalettePreset(val key: String, val label: String, val seedArgb: Long) {
    TERAKOTA("TERAKOTA", "Terakota", 0xFFC4501BL),
    SAMUDRA("SAMUDRA", "Samudra", 0xFF2F6F9FL),
    HUTAN("HUTAN", "Hutan", 0xFF2F7D4FL),
    KUNYIT("KUNYIT", "Kunyit", 0xFFC98A12L),
    ANGGUR("ANGGUR", "Anggur", 0xFF9E2A3BL),
    GRAFIT("GRAFIT", "Grafit", 0xFF3B3F45L),
    CUSTOM("CUSTOM", "Kustom", 0xFFC4501BL);

    companion object {
        val PRESETS_ONLY: List<PalettePreset> = listOf(TERAKOTA, SAMUDRA, HUTAN, KUNYIT, ANGGUR, GRAFIT)
        fun fromKey(key: String?): PalettePreset = entries.firstOrNull { it.key == key } ?: TERAKOTA
    }
}

enum class EffectLevel(val key: String, val label: String) {
    PENUH("PENUH", "Penuh"),
    HEMAT("HEMAT", "Hemat");

    companion object {
        fun fromKey(key: String?): EffectLevel? = entries.firstOrNull { it.key == key }
    }
}

enum class ContrastMode(val key: String, val label: String) {
    MATI("MATI", "Mati"),
    HIDUP("HIDUP", "Hidup"),
    OTOMATIS("OTOMATIS", "Otomatis");

    companion object {
        fun fromKey(key: String?): ContrastMode = entries.firstOrNull { it.key == key } ?: MATI
    }
}

enum class MotionMode(val key: String, val label: String) {
    IKUTI_SISTEM("IKUTI_SISTEM", "Ikuti sistem"),
    PENUH("PENUH", "Penuh"),
    HEMAT("HEMAT", "Hemat"),
    MATI("MATI", "Mati");

    companion object {
        fun fromKey(key: String?): MotionMode = entries.firstOrNull { it.key == key } ?: IKUTI_SISTEM
    }
}

enum class ResolvedMotionLevel {
    PENUH,
    HEMAT,
    MATI
}

enum class DensityPreset(val key: String, val label: String, val scaleFactor: Float) {
    LEGA("LEGA", "Lega", 1.15f),
    NORMAL("NORMAL", "Normal", 1.0f),
    PADAT("PADAT", "Padat", 0.85f);

    companion object {
        fun fromKey(key: String?): DensityPreset = entries.firstOrNull { it.key == key } ?: NORMAL
    }
}

@androidx.compose.runtime.Immutable
data class AppearanceSettings(
    val style: AppStyle = AppStyle.MINIMALIS,
    val colorMode: ColorMode = ColorMode.SISTEM,
    val scheduleStartMinute: Int = DEFAULT_SCHEDULE_START_MINUTE,
    val scheduleEndMinute: Int = DEFAULT_SCHEDULE_END_MINUTE,
    val palette: PalettePreset = PalettePreset.TERAKOTA,
    val customHue: Float = 19f,
    val customSaturation: Float = 0.76f,
    val customAccentHex: String? = null,
    val dynamicColor: Boolean = false,
    val glassOpacity: Float = DEFAULT_GLASS_OPACITY,
    val effects: EffectLevel? = null, // null = auto based on API / low RAM
    val contrast: ContrastMode = ContrastMode.MATI,
    val motion: MotionMode = MotionMode.IKUTI_SISTEM,
    val hapticsEnabled: Boolean = true,
    val jankHintDismissed: Boolean = false,
    val showSettingsTail: Boolean = true,
    val swipeBetweenTabs: Boolean = false,
    val cornerRadiusOverrideDp: Int? = null,
    val borderWidthOverrideDp: Float? = null,
    val cardShadowEnabled: Boolean? = null,
    val kasirGridColumns: Int = 2,
    val showMenuSubtitle: Boolean = true,
    val showStockBadge: Boolean = true,
    val fontScale: Float = 1.0f,
    val densityPreset: DensityPreset = DensityPreset.NORMAL,
    val customPresetsJson: String = ""
) {
    fun clampedGlassOpacity(): Float = glassOpacity.coerceIn(MIN_GLASS_OPACITY, MAX_GLASS_OPACITY)
    fun clampedFontScale(): Float = fontScale.coerceIn(MIN_FONT_SCALE, MAX_FONT_SCALE)
    fun clampedKasirColumns(): Int = kasirGridColumns.coerceIn(1, 3)

    fun seedArgb(): Long = if (palette == PalettePreset.CUSTOM) {
        val parsedHex = customAccentHex?.let { ContrastGuardCalculator.parseHexColor(it) }
        parsedHex ?: PaletteGenerator.seedArgbFromHueSat(customHue, customSaturation)
    } else {
        palette.seedArgb
    }

    fun resolvedEffects(isLowRamDevice: Boolean, sdkInt: Int): EffectLevel {
        effects?.let { return it }
        return if (isLowRamDevice || sdkInt < Build.VERSION_CODES.S) {
            EffectLevel.HEMAT
        } else {
            EffectLevel.PENUH
        }
    }

    companion object {
        const val DEFAULT_SCHEDULE_START_MINUTE = 18 * 60 // 18:00
        const val DEFAULT_SCHEDULE_END_MINUTE = 5 * 60 + 30 // 05:30
        const val MIN_GLASS_OPACITY = 0.55f
        const val MAX_GLASS_OPACITY = 0.95f
        const val DEFAULT_GLASS_OPACITY = 0.75f
        const val MIN_CUSTOM_SATURATION = 0.30f
        const val MAX_CUSTOM_SATURATION = 1.00f
        const val MIN_FONT_SCALE = 0.90f
        const val MAX_FONT_SCALE = 1.20f
    }
}

object ColorModeLogic {
    fun isDarkNow(
        colorMode: ColorMode,
        systemDark: Boolean,
        scheduleStartMinute: Int,
        scheduleEndMinute: Int,
        nowMinuteOfDay: Int
    ): Boolean {
        return when (colorMode) {
            ColorMode.TERANG -> false
            ColorMode.GELAP -> true
            ColorMode.SISTEM -> systemDark
            ColorMode.JADWAL -> isWithinSchedule(nowMinuteOfDay, scheduleStartMinute, scheduleEndMinute)
        }
    }

    fun isWithinSchedule(nowMinute: Int, startMinute: Int, endMinute: Int): Boolean {
        val now = nowMinute.coerceIn(0, 1439)
        val start = startMinute.coerceIn(0, 1439)
        val end = endMinute.coerceIn(0, 1439)
        if (start == end) return false
        return if (start < end) {
            now in start until end
        } else {
            // Crosses midnight (e.g. 18:00 -> 05:30)
            now >= start || now < end
        }
    }

    fun currentMinuteOfDay(nowMillis: Long = System.currentTimeMillis(), timeZone: TimeZone = TimeZone.getDefault()): Int {
        val cal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }

    fun formatMinuteOfDay(minute: Int): String {
        val safe = minute.coerceIn(0, 1439)
        val h = safe / 60
        val m = safe % 60
        return "${h.toString().padStart(2, '0')}:${m.toString().padStart(2, '0')}"
    }

    fun millisUntilNextBoundary(
        scheduleStartMinute: Int,
        scheduleEndMinute: Int,
        nowMillis: Long = System.currentTimeMillis(),
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val nowMin = currentMinuteOfDay(nowMillis, timeZone)
        val candidates = listOf(scheduleStartMinute.coerceIn(0, 1439), scheduleEndMinute.coerceIn(0, 1439))
        val minDiffMinutes = candidates.minOf { target ->
            val diff = (target - nowMin + 1440) % 1440
            if (diff == 0) 1440 else diff
        }
        return (minDiffMinutes * 60_000L).coerceAtLeast(15_000L)
    }
}

/**
 * Hysteresis filter for automatic sunlight contrast ("Kontras terik"):
 * - Enables when lux >= 8000 sustained for >= 5 s.
 * - Disables when lux <= 3000 sustained for >= 10 s.
 */
class SunContrastHysteresis(
    private val enableLuxThreshold: Float = 8_000f,
    private val disableLuxThreshold: Float = 3_000f,
    private val enableSustainMs: Long = 5_000L,
    private val disableSustainMs: Long = 10_000L,
    initialActive: Boolean = false
) {
    var isActive: Boolean = initialActive
        private set

    private var candidateSinceMs: Long? = null
    private var candidateTarget: Boolean? = null

    fun onLuxSample(lux: Float, timestampMs: Long): Boolean {
        val desired = when {
            !isActive && lux >= enableLuxThreshold -> true
            isActive && lux <= disableLuxThreshold -> false
            else -> {
                candidateSinceMs = null
                candidateTarget = null
                return isActive
            }
        }
        if (candidateTarget != desired) {
            candidateTarget = desired
            candidateSinceMs = timestampMs
            return isActive
        }
        val started = candidateSinceMs ?: timestampMs
        val required = if (desired) enableSustainMs else disableSustainMs
        if (timestampMs - started >= required) {
            isActive = desired
            candidateSinceMs = null
            candidateTarget = null
        }
        return isActive
    }

    fun reset(active: Boolean = false) {
        isActive = active
        candidateSinceMs = null
        candidateTarget = null
    }
}

object MotionResolver {
    fun resolve(mode: MotionMode, systemAnimatorScale: Float): ResolvedMotionLevel {
        return when (mode) {
            MotionMode.PENUH -> ResolvedMotionLevel.PENUH
            MotionMode.HEMAT -> ResolvedMotionLevel.HEMAT
            MotionMode.MATI -> ResolvedMotionLevel.MATI
            MotionMode.IKUTI_SISTEM -> {
                when {
                    systemAnimatorScale <= 0f -> ResolvedMotionLevel.MATI
                    systemAnimatorScale < 0.7f -> ResolvedMotionLevel.HEMAT
                    else -> ResolvedMotionLevel.PENUH
                }
            }
        }
    }

    fun readSystemAnimatorScale(context: Context): Float {
        return runCatching {
            Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        }.getOrDefault(1f)
    }

    fun isLowRamDevice(context: Context): Boolean {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        return am?.isLowRamDevice ?: false
    }
}

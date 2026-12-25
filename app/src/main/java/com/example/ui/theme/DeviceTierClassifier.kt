package com.example.ui.theme

import android.app.ActivityManager
import android.content.Context

enum class DeviceTier(val label: String) {
    LOW("Ringan"),
    MID("Menengah"),
    HIGH("Tinggi")
}

/**
 * Pure JVM classifier mapping RAM / CPU / low-ram flag to a performance tier
 * so low-to-mid devices stay smooth without sacrificing visual clarity.
 */
object DeviceTierClassifier {

    fun classify(
        totalRamMb: Long,
        cpuCores: Int,
        isLowRamDevice: Boolean
    ): DeviceTier {
        if (isLowRamDevice || totalRamMb <= 3072L || cpuCores <= 4) {
            return DeviceTier.LOW
        }
        if (totalRamMb <= 6144L || cpuCores <= 6) {
            return DeviceTier.MID
        }
        return DeviceTier.HIGH
    }

    @Volatile
    private var cachedTier: DeviceTier? = null

    fun detect(context: Context): DeviceTier {
        cachedTier?.let { return it }
        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val isLowRam = am?.isLowRamDevice ?: false
        val totalRamMb = if (am != null) {
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)
            (info.totalMem / (1024L * 1024L)).coerceAtLeast(512L)
        } else {
            4096L
        }
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(1)
        return classify(totalRamMb = totalRamMb, cpuCores = cores, isLowRamDevice = isLowRam).also {
            cachedTier = it
        }
    }

    fun recommendedBeyondViewportCount(
        tier: DeviceTier,
        motionLevel: ResolvedMotionLevel
    ): Int = if (tier == DeviceTier.HIGH && motionLevel == ResolvedMotionLevel.PENUH) 1 else 0

    fun shouldAllowGlassBlur(
        tier: DeviceTier,
        sdkInt: Int,
        explicitEffects: EffectLevel?
    ): Boolean {
        if (sdkInt < 31) return false // Android 12 (API 31) RenderEffect minimum
        if (explicitEffects == EffectLevel.HEMAT) return false
        if (explicitEffects == EffectLevel.PENUH) return true
        return tier != DeviceTier.LOW
    }
}

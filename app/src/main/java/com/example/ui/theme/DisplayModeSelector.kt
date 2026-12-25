package com.example.ui.theme

import kotlin.math.abs

data class DisplayModeInfo(
    val modeId: Int,
    val physicalWidth: Int,
    val physicalHeight: Int,
    val refreshRate: Float
)

/**
 * Pure JVM-testable refresh-rate selector that preserves physical resolution.
 * Picks the highest refresh rate when high-refresh motion/effects are allowed,
 * or closest to 60 Hz when power-saving / HEMAT / MATI.
 */
object DisplayModeSelector {

    fun selectPreferredModeId(
        modes: List<DisplayModeInfo>,
        currentModeId: Int,
        highRefreshAllowed: Boolean
    ): Int? {
        if (modes.isEmpty()) return null
        val current = modes.firstOrNull { it.modeId == currentModeId } ?: return null
        val sameRes = modes.filter {
            it.physicalWidth == current.physicalWidth && it.physicalHeight == current.physicalHeight
        }
        if (sameRes.isEmpty()) return null

        val chosen = if (highRefreshAllowed) {
            sameRes.maxByOrNull { it.refreshRate }
        } else {
            sameRes.minByOrNull { abs(it.refreshRate - 60f) }
        }
        return chosen?.modeId
    }
}

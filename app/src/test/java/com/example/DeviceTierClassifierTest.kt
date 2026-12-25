package com.example

import com.example.ui.theme.DeviceTier
import com.example.ui.theme.DeviceTierClassifier
import com.example.ui.theme.EffectLevel
import com.example.ui.theme.ResolvedMotionLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceTierClassifierTest {

    @Test
    fun classifiesLowMidHighCorrectly() {
        assertEquals(DeviceTier.LOW, DeviceTierClassifier.classify(2048L, 4, isLowRamDevice = false))
        assertEquals(DeviceTier.LOW, DeviceTierClassifier.classify(8192L, 8, isLowRamDevice = true))
        assertEquals(DeviceTier.LOW, DeviceTierClassifier.classify(4096L, 4, isLowRamDevice = false))
        assertEquals(DeviceTier.MID, DeviceTierClassifier.classify(4096L, 8, isLowRamDevice = false))
        assertEquals(DeviceTier.MID, DeviceTierClassifier.classify(6144L, 6, isLowRamDevice = false))
        assertEquals(DeviceTier.HIGH, DeviceTierClassifier.classify(8192L, 8, isLowRamDevice = false))
    }

    @Test
    fun pagerBeyondCountAndGlassBlurRulesFollowTier() {
        assertEquals(0, DeviceTierClassifier.recommendedBeyondViewportCount(DeviceTier.LOW, ResolvedMotionLevel.PENUH))
        assertEquals(0, DeviceTierClassifier.recommendedBeyondViewportCount(DeviceTier.MID, ResolvedMotionLevel.PENUH))
        assertEquals(0, DeviceTierClassifier.recommendedBeyondViewportCount(DeviceTier.HIGH, ResolvedMotionLevel.HEMAT))
        assertEquals(1, DeviceTierClassifier.recommendedBeyondViewportCount(DeviceTier.HIGH, ResolvedMotionLevel.PENUH))

        assertFalse(DeviceTierClassifier.shouldAllowGlassBlur(DeviceTier.HIGH, sdkInt = 30, explicitEffects = null))
        assertFalse(DeviceTierClassifier.shouldAllowGlassBlur(DeviceTier.LOW, sdkInt = 34, explicitEffects = null))
        assertTrue(DeviceTierClassifier.shouldAllowGlassBlur(DeviceTier.MID, sdkInt = 34, explicitEffects = null))
        assertFalse(DeviceTierClassifier.shouldAllowGlassBlur(DeviceTier.HIGH, sdkInt = 34, explicitEffects = EffectLevel.HEMAT))
        assertTrue(DeviceTierClassifier.shouldAllowGlassBlur(DeviceTier.LOW, sdkInt = 34, explicitEffects = EffectLevel.PENUH))
    }
}

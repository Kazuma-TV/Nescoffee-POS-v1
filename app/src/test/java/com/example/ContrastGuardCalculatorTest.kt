package com.example

import com.example.ui.theme.ContrastGuardCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ContrastGuardCalculatorTest {

    @Test
    fun parseAndFormatHexColors() {
        assertEquals(0xFFC4501BL, ContrastGuardCalculator.parseHexColor("#C4501B"))
        assertEquals(0xFF2F6F9FL, ContrastGuardCalculator.parseHexColor("2f6f9f"))
        assertNull(ContrastGuardCalculator.parseHexColor("not-a-hex"))
        assertNull(ContrastGuardCalculator.parseHexColor("#123"))
        assertEquals("#C4501B", ContrastGuardCalculator.formatHexColor(0xFFC4501BL))
    }

    @Test
    fun contrastRatioAndWcagAaGuardAdjustsLowContrastColors() {
        assertEquals(21.0, ContrastGuardCalculator.contrastRatio(0xFFFFFFFFL, 0xFF000000L), 0.1)
        assertTrue(ContrastGuardCalculator.meetsWcagAa(0xFF1A1A1AL, 0xFFFFFFFFL))
        // Light yellow on white fails WCAG AA
        val badYellow = 0xFFFFFF88L
        assertFalse(ContrastGuardCalculator.meetsWcagAa(badYellow, 0xFFFFFFFFL))
        val fixedLight = ContrastGuardCalculator.ensureWcagAaAccentOnSurface(badYellow, 0xFFFFFFFFL)
        assertTrue(ContrastGuardCalculator.meetsWcagAa(fixedLight, 0xFFFFFFFFL))
        // Very dark navy on dark surface fails WCAG AA
        val badDark = 0xFF101828L
        assertFalse(ContrastGuardCalculator.meetsWcagAa(badDark, 0xFF1C1C1EL))
        val fixedDark = ContrastGuardCalculator.ensureWcagAaAccentOnSurface(badDark, 0xFF1C1C1EL)
        assertTrue(ContrastGuardCalculator.meetsWcagAa(fixedDark, 0xFF1C1C1EL))
    }

    @Test
    fun pickReadableOnColorChoosesHigherContrast() {
        assertEquals(0xFFFFFFFFL, ContrastGuardCalculator.pickReadableOnColor(0xFF1A1A1AL))
        assertEquals(0xFF1A1A1AL, ContrastGuardCalculator.pickReadableOnColor(0xFFFAFAFAL))
        assertNotNull(ContrastGuardCalculator.formatHexColor(ContrastGuardCalculator.pickReadableOnColor(0xFFC4501BL)))
    }
}

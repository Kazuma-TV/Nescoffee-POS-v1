package com.example

import com.example.ui.motion.SheetDetent
import com.example.ui.motion.SheetDetentPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SheetDetentPolicyTest {

    @Test
    fun fullHeightKindsDisableMediumDetentAndAutoExpandOnIme() {
        val fullKinds = listOf(
            SheetDetentPolicy.SheetKind.PAYROLL_CALCULATION,
            SheetDetentPolicy.SheetKind.PAYMENT,
            SheetDetentPolicy.SheetKind.CART,
            SheetDetentPolicy.SheetKind.FORM_EDITOR,
            SheetDetentPolicy.SheetKind.LONG_LIST_OR_HISTORY,
            SheetDetentPolicy.SheetKind.RECEIPT_PREVIEW,
            SheetDetentPolicy.SheetKind.ORDER_DETAIL
        )
        fullKinds.forEach { kind ->
            val spec = SheetDetentPolicy.specFor(kind)
            assertEquals(SheetDetent.LARGE, spec.initialDetent)
            assertFalse("Expected allowMediumDetent=false for $kind", spec.allowMediumDetent)
            assertTrue(spec.autoExpandOnIme)
        }
    }

    @Test
    fun compactKindsAllowMediumAndAutoExpandOnIme() {
        val compactKinds = listOf(
            SheetDetentPolicy.SheetKind.QUICK_VARIANT_PICKER,
            SheetDetentPolicy.SheetKind.COMPACT_CONFIRM
        )
        compactKinds.forEach { kind ->
            val spec = SheetDetentPolicy.specFor(kind)
            assertEquals(SheetDetent.MEDIUM, spec.initialDetent)
            assertTrue(spec.allowMediumDetent)
            assertTrue(spec.autoExpandOnIme)
        }
    }
}

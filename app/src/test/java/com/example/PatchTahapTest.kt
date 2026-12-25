package com.example

import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.MenuItemEntity
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.OrderEntity
import com.example.data.local.entity.OrderLineEntity
import com.example.data.local.entity.OrderLineVariantEntity
import com.example.data.local.entity.OrderLineWithVariants
import com.example.data.local.entity.OrderWithLines
import com.example.data.local.entity.PaymentMethod
import com.example.data.local.entity.VariantGroupEntity
import com.example.data.local.entity.VariantGroupWithOptions
import com.example.data.local.entity.VariantOptionEntity
import com.example.data.report.ReceiptImageRenderer
import com.example.data.stock.IngredientForecast
import com.example.data.stock.ShoppingListItem
import com.example.data.stock.ShoppingListSummary
import com.example.data.stock.ShoppingListWhatsAppFormatter
import com.example.ui.kasir.DuplicateOrderMapper
import com.example.ui.kasir.PaymentCashInputLogic
import com.example.ui.navigation.AppTab
import com.example.ui.navigation.BackAction
import com.example.ui.navigation.PanelLayerRules
import com.example.ui.navigation.resolveBackAction
import com.example.ui.theme.DisplayModeInfo
import com.example.ui.theme.DisplayModeSelector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests for Tahap 1, 2 & 3 patch features.
 */
class PatchTahapTest {

    // 1. PaymentCashInputLogic (clear-all C, delete-one, append, underpay/change)
    @Test
    fun cashInput_clearAllAndRecalculate() {
        var input = "0"
        input = PaymentCashInputLogic.appendKey(input, "5")
        input = PaymentCashInputLogic.appendKey(input, "0")
        input = PaymentCashInputLogic.appendKey(input, "000")
        assertEquals("50000", input)
        assertEquals(30_000L, PaymentCashInputLogic.computeChange(input, 20_000L))

        val cleared = PaymentCashInputLogic.clearAll()
        assertEquals("0", cleared)
        assertEquals(0L, PaymentCashInputLogic.parseAmount(cleared))
        assertEquals(-20_000L, PaymentCashInputLogic.computeChange(cleared, 20_000L))
    }

    @Test
    fun cashInput_deleteOneAndMaxDigits() {
        assertEquals("50", PaymentCashInputLogic.deleteOne("500"))
        assertEquals("0", PaymentCashInputLogic.deleteOne("5"))
        assertEquals("0", PaymentCashInputLogic.deleteOne("0"))
        val overflow = PaymentCashInputLogic.appendKey("123456789012", "9")
        assertEquals(PaymentCashInputLogic.MAX_DIGITS, overflow.length)
    }

    // 2. DuplicateOrderMapper (skip hidden/missing menu & variants, ignore raw promo discounts)
    @Test
    fun duplicateOrderMapper_skipsInactiveAndIgnoresRawPromos() {
        val iceOption = VariantOptionEntity(id = 10L, groupId = 1L, name = "Es", priceDelta = 0L)
        val removedOption = VariantOptionEntity(id = 99L, groupId = 1L, name = "Dihapus", priceDelta = 2_000L)
        val tempGroup = VariantGroupWithOptions(
            group = VariantGroupEntity(id = 1L, name = "Suhu"),
            options = listOf(iceOption)
        )
        val activeMenu = MenuItemWithVariantGroups(
            item = MenuItemEntity(id = 100L, categoryId = 1L, name = "Kopi Susu", price = 15_000L, isHidden = false),
            variantGroups = listOf(tempGroup)
        )
        val hiddenMenu = MenuItemWithVariantGroups(
            item = MenuItemEntity(id = 200L, categoryId = 1L, name = "Menu Lama", price = 12_000L, isHidden = true),
            variantGroups = emptyList()
        )
        val pastOrder = OrderWithLines(
            order = OrderEntity(
                id = 5L,
                orderNumber = 7,
                businessDayKey = "2026-12-20",
                createdAtMillis = 1_700_000_000_000L,
                paymentMethod = PaymentMethod.TUNAI,
                totalAmount = 10_000L,
                cashReceived = 10_000L,
                changeAmount = 0L
            ),
            lines = listOf(
                OrderLineWithVariants(
                    line = OrderLineEntity(
                        id = 1L,
                        orderId = 5L,
                        menuItemId = 100L,
                        itemNameSnapshot = "Kopi Susu",
                        unitPriceSnapshot = 15_000L,
                        quantity = 2,
                        lineTotalSnapshot = 30_000L,
                        discountAmount = 15_000L,
                        freeUnits = 1,
                        promoNameSnapshot = "Promo Lama"
                    ),
                    variants = listOf(
                        OrderLineVariantEntity(1L, 1L, 1L, iceOption.id, "Suhu", "Es", 0L),
                        OrderLineVariantEntity(2L, 1L, 1L, removedOption.id, "Suhu", "Dihapus", 2_000L)
                    )
                ),
                OrderLineWithVariants(
                    line = OrderLineEntity(
                        id = 2L,
                        orderId = 5L,
                        menuItemId = 200L,
                        itemNameSnapshot = "Menu Lama",
                        unitPriceSnapshot = 12_000L,
                        quantity = 1,
                        lineTotalSnapshot = 12_000L
                    ),
                    variants = emptyList()
                )
            )
        )

        val result = DuplicateOrderMapper.map(pastOrder, listOf(activeMenu, hiddenMenu))
        assertEquals(7, result.orderNumber)
        assertEquals(1, result.itemsToAdd.size)
        assertEquals(1, result.skippedItemCount)
        assertEquals(1, result.skippedVariantCount)
        assertEquals(2, result.itemsToAdd.first().quantity)
        assertEquals(listOf(iceOption), result.itemsToAdd.first().selectedOptionsByGroupId[1L])
    }

    // 3. ShoppingListWhatsAppFormatter
    @Test
    fun shoppingListWaFormatter_handlesEmptyAndFormatsMarkdown() {
        val emptySummary = ShoppingListSummary(
            targetDays = 3,
            bufferPct = 10,
            openDaysCount = 5,
            insufficientData = false,
            items = emptyList(),
            totalEstimatedCostRupiah = 0L,
            missingCostCount = 0
        )
        assertNull(ShoppingListWhatsAppFormatter.format("Nescaffee", emptySummary, "24 Des"))

        val insufficientSummary = emptySummary.copy(insufficientData = true)
        assertNull(ShoppingListWhatsAppFormatter.format("Nescaffee", insufficientSummary, "24 Des"))

        val milk = IngredientEntity(
            id = 1L,
            name = "Susu UHT",
            unitLabel = "ml",
            stockQtyMilli = 1_500_000L,
            packQtyMilli = 1_000_000L
        )
        val bean = IngredientEntity(
            id = 2L,
            name = "Biji Kopi",
            unitLabel = "gr",
            stockQtyMilli = 0L
        )
        val summary = ShoppingListSummary(
            targetDays = 3,
            bufferPct = 10,
            openDaysCount = 10,
            insufficientData = false,
            items = listOf(
                ShoppingListItem(
                    ingredient = milk,
                    avgDailyUsageMilli = 1_000_000L,
                    targetMilli = 3_300_000L,
                    neededMilli = 1_800_000L,
                    orderQtyMilli = 2_000_000L,
                    packsNeeded = 2L,
                    estimatedCostRupiah = 40_000L
                ),
                ShoppingListItem(
                    ingredient = bean,
                    avgDailyUsageMilli = 200_000L,
                    targetMilli = 660_000L,
                    neededMilli = 660_000L,
                    orderQtyMilli = 1_000_000L,
                    packsNeeded = null,
                    estimatedCostRupiah = null
                )
            ),
            totalEstimatedCostRupiah = 40_000L,
            missingCostCount = 1
        )
        val forecasts = mapOf(
            1L to IngredientForecast(1L, 10_000_000L, 1_000_000L, 2, false, 10),
            2L to IngredientForecast(2L, 2_000_000L, 200_000L, 0, false, 10)
        )

        val text = ShoppingListWhatsAppFormatter.format("Kedai Kopi", summary, "24 Des", forecasts)
        assertNotNull(text)
        assertTrue(text!!.contains("*Daftar Belanja Stok — Kedai Kopi (24 Des)*"))
        assertTrue(text.contains("• *Susu UHT*"))
        assertTrue(text.contains("2 kemasan"))
        assertTrue(text.contains("cukup ~2 hari"))
        assertTrue(text.contains("• *Biji Kopi*"))
        assertTrue(text.contains("habis"))
        assertTrue(text.contains("1 bahan belum ada harga"))
    }

    // 4. ReceiptImageRenderer.buildReceiptData
    @Test
    fun receiptDataBuilder_preservesPromoVoidAndCashChange() {
        val order = OrderWithLines(
            order = OrderEntity(
                id = 9L,
                orderNumber = 12,
                businessDayKey = "2026-12-24",
                createdAtMillis = 1_700_000_000_000L,
                paymentMethod = PaymentMethod.TUNAI,
                totalAmount = 25_000L,
                cashReceived = 50_000L,
                changeAmount = 25_000L,
                isVoided = true,
                voidReason = "Salah input",
                editCount = 1
            ),
            lines = listOf(
                OrderLineWithVariants(
                    line = OrderLineEntity(
                        id = 1L,
                        orderId = 9L,
                        menuItemId = 10L,
                        itemNameSnapshot = "Americano",
                        unitPriceSnapshot = 15_000L,
                        quantity = 2,
                        lineTotalSnapshot = 30_000L,
                        discountAmount = 5_000L,
                        freeUnits = 1,
                        promoNameSnapshot = "Beli 1 Gratis 1"
                    ),
                    variants = listOf(
                        OrderLineVariantEntity(1L, 1L, 1L, 2L, "Suhu", "Panas", 0L),
                        OrderLineVariantEntity(2L, 1L, 2L, 5L, "Gula", "Less", 0L)
                    )
                )
            )
        )

        val receipt = ReceiptImageRenderer.buildReceiptData("   ", order)
        assertEquals("Nescaffee", receipt.boothName)
        assertEquals(12, receipt.orderNumber)
        assertEquals(30_000L, receipt.subtotalGross)
        assertEquals(5_000L, receipt.totalDiscount)
        assertEquals(25_000L, receipt.totalAmount)
        assertEquals(50_000L, receipt.cashReceived)
        assertEquals(25_000L, receipt.changeAmount)
        assertTrue(receipt.isVoided)
        assertEquals("Salah input", receipt.voidReason)
        assertEquals(1, receipt.editCount)
        assertEquals("Panas • Less", receipt.items.first().variantSummary)
        assertEquals(25_000L, receipt.items.first().netLineTotal)
        assertEquals(1, receipt.items.first().freeUnits)
    }

    // 5. DisplayModeSelector
    @Test
    fun displayModeSelector_prefersHighestAtSameResolutionOr60HzWhenSaving() {
        val modes = listOf(
            DisplayModeInfo(modeId = 1, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 60f),
            DisplayModeInfo(modeId = 2, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 90f),
            DisplayModeInfo(modeId = 3, physicalWidth = 1080, physicalHeight = 2400, refreshRate = 120f),
            DisplayModeInfo(modeId = 4, physicalWidth = 1440, physicalHeight = 3200, refreshRate = 144f)
        )

        assertEquals(3, DisplayModeSelector.selectPreferredModeId(modes, currentModeId = 1, highRefreshAllowed = true))
        assertEquals(1, DisplayModeSelector.selectPreferredModeId(modes, currentModeId = 3, highRefreshAllowed = false))
        assertNull(DisplayModeSelector.selectPreferredModeId(emptyList(), currentModeId = 1, highRefreshAllowed = true))
        assertNull(DisplayModeSelector.selectPreferredModeId(modes, currentModeId = 99, highRefreshAllowed = true))
    }

    // 6. PanelLayerRules & BackAction priority
    @Test
    fun backActionAndPanelLayerRules_followContract() {
        assertEquals(
            BackAction.DISMISS_OVERLAY,
            resolveBackAction(hasOverlay = true, panelSubStackSize = 2, isPanelOpen = true, rootBackStackSize = 1, activeTab = AppTab.LAPORAN)
        )
        assertEquals(
            BackAction.POP_PANEL_SUBSCREEN,
            resolveBackAction(hasOverlay = false, panelSubStackSize = 1, isPanelOpen = true, rootBackStackSize = 1, activeTab = AppTab.LAPORAN)
        )
        assertEquals(
            BackAction.CLOSE_PANEL,
            resolveBackAction(hasOverlay = false, panelSubStackSize = 0, isPanelOpen = true, rootBackStackSize = 1, activeTab = AppTab.LAPORAN)
        )
        assertEquals(
            BackAction.POP_ROOT_ROUTE,
            resolveBackAction(hasOverlay = false, panelSubStackSize = 0, isPanelOpen = false, rootBackStackSize = 1, activeTab = AppTab.LAPORAN)
        )
        assertEquals(
            BackAction.GO_TO_KASIR_TAB,
            resolveBackAction(hasOverlay = false, panelSubStackSize = 0, isPanelOpen = false, rootBackStackSize = 0, activeTab = AppTab.PESANAN)
        )
        assertEquals(
            BackAction.EXIT,
            resolveBackAction(hasOverlay = false, panelSubStackSize = 0, isPanelOpen = false, rootBackStackSize = 0, activeTab = AppTab.KASIR)
        )

        assertTrue(PanelLayerRules.isMainLayerDrawn(0f))
        assertFalse(PanelLayerRules.isMainLayerDrawn(1f))
        assertTrue(PanelLayerRules.isMainLayerInteractive(0f, isDragging = false))
        assertFalse(PanelLayerRules.isMainLayerInteractive(0f, isDragging = true))
        assertFalse(PanelLayerRules.shouldComposePanel(0f, isDragging = false))
        assertTrue(PanelLayerRules.shouldComposePanel(0f, isDragging = true))
        assertTrue(PanelLayerRules.shouldComposePanel(0.25f, isDragging = false))
    }
}

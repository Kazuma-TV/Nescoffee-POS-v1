package com.example.data.stock

import com.example.data.local.AppSettings
import com.example.data.local.StockAndHppCalculator
import com.example.data.local.entity.CostBasis
import com.example.data.local.entity.DefaultCupIngredientEntity
import com.example.data.local.entity.HppMode
import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.MovementType
import com.example.data.local.entity.PriceUpdateMode
import com.example.data.local.entity.RecipeLineEntity
import com.example.data.local.entity.SelectionType
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.VariantOptionEntity
import com.example.data.local.entity.VariantOptionIngredientEntity
import com.example.util.computePackUnitCostX100
import java.math.BigDecimal
import java.math.RoundingMode
import kotlin.math.abs

data class PriceHistoryRow(
    val movementId: Long,
    val createdAtMillis: Long,
    val qtyMilli: Long,
    val totalPrice: Long,
    val unitCostX100: Long,
    val changePctVsPrevious: Double?
)

data class AffectedMenuHppRow(
    val menuItemId: Long,
    val menuName: String,
    val isManualHpp: Boolean,
    val oldHpp: Long?,
    val newHpp: Long?,
    val oldMarginPct: Double?,
    val newMarginPct: Double?
)

sealed interface PriceUpdateDecision {
    data object None : PriceUpdateDecision

    data class OfferInitialPrice(
        val ingredient: IngredientEntity,
        val candidateUnitCostX100: Long,
        val affectedMenus: List<AffectedMenuHppRow>
    ) : PriceUpdateDecision

    data class AutoUpdate(
        val ingredient: IngredientEntity,
        val previousUnitCostX100: Long,
        val previousCostUpdatedAt: Long?,
        val previousCostSource: String?,
        val candidateUnitCostX100: Long,
        val changePct: Double
    ) : PriceUpdateDecision

    data class AskConfirmation(
        val ingredient: IngredientEntity,
        val previousUnitCostX100: Long,
        val candidateUnitCostX100: Long,
        val changePct: Double,
        val isSharpChange: Boolean,
        val affectedMenus: List<AffectedMenuHppRow>
    ) : PriceUpdateDecision
}

/**
 * Pure Kotlin calculator for Phase 1 automatic ingredient price updates,
 * quantity-weighted RATA_RATA_3 costing, price history, stale checks, and HPP impact preview.
 */
object IngredientPriceUpdater {
    const val SHARP_CHANGE_PCT = 15.0
    const val STALE_COST_DAYS = 60L
    const val MILLIS_PER_DAY = 86_400_000L

    fun computeCandidateUnitCostX100(
        costBasis: String,
        pricedBeliPurchasesDesc: List<StockMovementEntity>
    ): Long? {
        val valid = pricedBeliPurchasesDesc.filter {
            it.type == MovementType.BELI && it.qtyMilli > 0L && (it.totalPrice ?: 0L) > 0L
        }
        if (valid.isEmpty()) return null
        return when (costBasis) {
            CostBasis.RATA_RATA_3 -> {
                val recent = valid.take(3)
                var sumTotalPrice = BigDecimal.ZERO
                var sumQtyMilli = BigDecimal.ZERO
                for (m in recent) {
                    sumTotalPrice = sumTotalPrice.add(BigDecimal(m.totalPrice ?: 0L))
                    sumQtyMilli = sumQtyMilli.add(BigDecimal(m.qtyMilli))
                }
                if (sumQtyMilli.compareTo(BigDecimal.ZERO) <= 0) return null
                sumTotalPrice
                    .multiply(BigDecimal(100_000L))
                    .divide(sumQtyMilli, 0, RoundingMode.HALF_UP)
                    .longValueExact()
            }
            else -> {
                val latest = valid.first()
                computePackUnitCostX100(latest.totalPrice ?: return null, latest.qtyMilli)
            }
        }
    }

    fun computeChangePct(oldUnitCostX100: Long, newUnitCostX100: Long): Double? {
        if (oldUnitCostX100 <= 0L) return null
        return ((newUnitCostX100 - oldUnitCostX100).toDouble() * 100.0) / oldUnitCostX100.toDouble()
    }

    fun effectiveMode(ingredient: IngredientEntity, settings: AppSettings): String {
        val override = ingredient.priceUpdateOverride
        return if (override != null && override in PriceUpdateMode.ALL) override else settings.priceUpdateMode
    }

    fun evaluateDecision(
        ingredient: IngredientEntity,
        candidateUnitCostX100: Long,
        settings: AppSettings,
        affectedMenus: List<AffectedMenuHppRow> = emptyList()
    ): PriceUpdateDecision {
        if (candidateUnitCostX100 <= 0L) return PriceUpdateDecision.None
        val mode = effectiveMode(ingredient, settings)
        val current = ingredient.unitCostX100
        if (current == null || current <= 0L) {
            return if (mode == PriceUpdateMode.MATI) {
                PriceUpdateDecision.None
            } else {
                PriceUpdateDecision.OfferInitialPrice(
                    ingredient = ingredient,
                    candidateUnitCostX100 = candidateUnitCostX100,
                    affectedMenus = affectedMenus
                )
            }
        }
        val changePct = computeChangePct(current, candidateUnitCostX100) ?: return PriceUpdateDecision.None
        val threshold = settings.priceUpdateThresholdPct.coerceAtLeast(0).toDouble()
        if (abs(changePct) + 1e-9 < threshold) return PriceUpdateDecision.None

        return when (mode) {
            PriceUpdateMode.MATI -> PriceUpdateDecision.None
            PriceUpdateMode.OTOMATIS -> PriceUpdateDecision.AutoUpdate(
                ingredient = ingredient,
                previousUnitCostX100 = current,
                previousCostUpdatedAt = ingredient.costUpdatedAt,
                previousCostSource = ingredient.costSource,
                candidateUnitCostX100 = candidateUnitCostX100,
                changePct = changePct
            )
            else -> PriceUpdateDecision.AskConfirmation(
                ingredient = ingredient,
                previousUnitCostX100 = current,
                candidateUnitCostX100 = candidateUnitCostX100,
                changePct = changePct,
                isSharpChange = abs(changePct) + 1e-9 >= SHARP_CHANGE_PCT,
                affectedMenus = affectedMenus
            )
        }
    }

    /**
     * Builds price history rows (newest first) from BELI movements with price > 0 and qty > 0.
     */
    fun buildPriceHistory(movements: List<StockMovementEntity>): List<PriceHistoryRow> {
        val pricedAsc = movements
            .filter { it.type == MovementType.BELI && it.qtyMilli > 0L && (it.totalPrice ?: 0L) > 0L }
            .sortedWith(compareBy<StockMovementEntity> { it.createdAtMillis }.thenBy { it.id })

        val rowsAsc = mutableListOf<PriceHistoryRow>()
        var prevUnitCost: Long? = null
        for (m in pricedAsc) {
            val total = m.totalPrice ?: continue
            val unitCost = computePackUnitCostX100(total, m.qtyMilli) ?: continue
            val pct = prevUnitCost?.let { computeChangePct(it, unitCost) }
            rowsAsc.add(
                PriceHistoryRow(
                    movementId = m.id,
                    createdAtMillis = m.createdAtMillis,
                    qtyMilli = m.qtyMilli,
                    totalPrice = total,
                    unitCostX100 = unitCost,
                    changePctVsPrevious = pct
                )
            )
            prevUnitCost = unitCost
        }
        return rowsAsc.asReversed()
    }

    fun daysSinceUpdate(costUpdatedAt: Long?, nowMillis: Long = System.currentTimeMillis()): Long? {
        if (costUpdatedAt == null) return null
        return ((nowMillis - costUpdatedAt).coerceAtLeast(0L)) / MILLIS_PER_DAY
    }

    fun isPriceStale(
        ingredient: IngredientEntity,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        if (ingredient.unitCostX100 == null) return false
        val days = daysSinceUpdate(ingredient.costUpdatedAt, nowMillis) ?: return false
        return days > STALE_COST_DAYS
    }

    /**
     * Finds all non-hidden menu items impacted by [ingredientId] via recipe lines,
     * default cup ingredients (when flagged), or variant option ingredient deltas.
     * Computes old/new HPP and margin using [StockAndHppCalculator.computeUnitCogs].
     */
    fun computeAffectedMenus(
        ingredientId: Long,
        newUnitCostX100: Long,
        menus: List<MenuItemWithVariantGroups>,
        ingredientsById: Map<Long, IngredientEntity>,
        recipeLines: List<RecipeLineEntity>,
        defaultCupIngredients: List<DefaultCupIngredientEntity>,
        variantOptionIngredients: List<VariantOptionIngredientEntity>
    ): List<AffectedMenuHppRow> {
        val currentIng = ingredientsById[ingredientId] ?: return emptyList()
        val updatedMap = ingredientsById + (ingredientId to currentIng.copy(unitCostX100 = newUnitCostX100))
        val usesDefaultCup = defaultCupIngredients.any { it.ingredientId == ingredientId && it.qtyMilli > 0L }

        val rows = mutableListOf<AffectedMenuHppRow>()
        for (mw in menus) {
            val item = mw.item
            if (item.isHidden) continue
            val optionIds = mw.variantGroups.flatMap { gwo -> gwo.sortedOptions.map { it.id } }.toSet()
            val inRecipe = recipeLines.any { it.menuItemId == item.id && it.ingredientId == ingredientId && it.qtyMilli > 0L }
            val inDefaultCup = item.useDefaultCupIngredients && usesDefaultCup
            val inVariant = variantOptionIngredients.any {
                it.variantOptionId in optionIds && it.ingredientId == ingredientId && it.deltaQtyMilli != 0L
            }
            if (!inRecipe && !inDefaultCup && !inVariant) continue

            if (item.hppMode == HppMode.MANUAL) {
                rows.add(
                    AffectedMenuHppRow(
                        menuItemId = item.id,
                        menuName = item.name,
                        isManualHpp = true,
                        oldHpp = item.hppManual,
                        newHpp = item.hppManual,
                        oldMarginPct = null,
                        newMarginPct = null
                    )
                )
                continue
            }

            if (item.hppMode != HppMode.FROM_INGREDIENTS) continue

            val defaultOptions: List<VariantOptionEntity> = mw.variantGroups.mapNotNull { gwo ->
                val sorted = gwo.sortedOptions
                if (gwo.group.selectionType == SelectionType.SINGLE) {
                    sorted.firstOrNull { it.isDefault } ?: sorted.firstOrNull()
                } else {
                    sorted.firstOrNull { it.isDefault }
                }
            }
            val sellPrice = (item.price + defaultOptions.sumOf { it.priceDelta }).coerceAtLeast(0L)
            val oldHpp = StockAndHppCalculator.computeUnitCogs(
                menuItem = item,
                chosenOptions = defaultOptions,
                ingredientsById = ingredientsById,
                recipeLines = recipeLines,
                defaultCupIngredients = defaultCupIngredients,
                variantOptionIngredients = variantOptionIngredients
            )
            val newHpp = StockAndHppCalculator.computeUnitCogs(
                menuItem = item,
                chosenOptions = defaultOptions,
                ingredientsById = updatedMap,
                recipeLines = recipeLines,
                defaultCupIngredients = defaultCupIngredients,
                variantOptionIngredients = variantOptionIngredients
            )
            val oldMargin = if (oldHpp != null && sellPrice > 0L) ((sellPrice - oldHpp) * 100.0) / sellPrice else null
            val newMargin = if (newHpp != null && sellPrice > 0L) ((sellPrice - newHpp) * 100.0) / sellPrice else null

            rows.add(
                AffectedMenuHppRow(
                    menuItemId = item.id,
                    menuName = item.name,
                    isManualHpp = false,
                    oldHpp = oldHpp,
                    newHpp = newHpp,
                    oldMarginPct = oldMargin,
                    newMarginPct = newMargin
                )
            )
        }
        return rows.sortedBy { it.menuName.lowercase() }
    }
}

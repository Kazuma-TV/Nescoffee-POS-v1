package com.example.data.local

import com.example.data.local.entity.DefaultCupIngredientEntity
import com.example.data.local.entity.HppMode
import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.MenuItemEntity
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.RecipeLineEntity
import com.example.data.local.entity.SelectionType
import com.example.data.local.entity.VariantOptionEntity
import com.example.data.local.entity.VariantOptionIngredientEntity
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Pure domain calculator for per-cup ingredient usage, estimated cups remaining,
 * item HPP, and order-line unit COGS. Kept Android-free so unit tests can exercise it directly.
 */
object StockAndHppCalculator {

    /**
     * Computes net ingredient usage (milli-units) for 1 cup of [menuItem] with [chosenOptionIds].
     * Sum = recipe + (defaultCup if useDefaultCupIngredients) + variant deltas, clamped >= 0 per ingredient.
     */
    fun computePerCupIngredientUsageMilli(
        menuItem: MenuItemEntity,
        chosenOptionIds: List<Long>,
        recipeLines: List<RecipeLineEntity>,
        defaultCupIngredients: List<DefaultCupIngredientEntity>,
        variantOptionIngredients: List<VariantOptionIngredientEntity>
    ): Map<Long, Long> {
        val raw = linkedMapOf<Long, Long>()

        for (line in recipeLines) {
            if (line.menuItemId == menuItem.id) {
                raw[line.ingredientId] = (raw[line.ingredientId] ?: 0L) + line.qtyMilli
            }
        }

        if (menuItem.useDefaultCupIngredients) {
            for (dc in defaultCupIngredients) {
                raw[dc.ingredientId] = (raw[dc.ingredientId] ?: 0L) + dc.qtyMilli
            }
        }

        if (chosenOptionIds.isNotEmpty()) {
            val chosenSet = chosenOptionIds.toSet()
            for (voi in variantOptionIngredients) {
                if (voi.variantOptionId in chosenSet) {
                    raw[voi.ingredientId] = (raw[voi.ingredientId] ?: 0L) + voi.deltaQtyMilli
                }
            }
        }

        val result = linkedMapOf<Long, Long>()
        for ((ingredientId, qty) in raw) {
            val clamped = qty.coerceAtLeast(0L)
            if (clamped > 0L) {
                result[ingredientId] = clamped
            }
        }
        return result
    }

    /**
     * Estimates how many cups of [itemWithGroups] can be made right now using default variant options.
     * Returns null if the item uses no ingredients at all.
     * If any required ingredient has stock <= 0, returns 0.
     */
    fun estimateRemainingCups(
        itemWithGroups: MenuItemWithVariantGroups,
        ingredientsById: Map<Long, IngredientEntity>,
        recipeLines: List<RecipeLineEntity>,
        defaultCupIngredients: List<DefaultCupIngredientEntity>,
        variantOptionIngredients: List<VariantOptionIngredientEntity>
    ): Int? {
        val defaultOptionIds = itemWithGroups.variantGroups.mapNotNull { gwo ->
            val sorted = gwo.sortedOptions
            if (gwo.group.selectionType == SelectionType.SINGLE) {
                (sorted.firstOrNull { it.isDefault } ?: sorted.firstOrNull())?.id
            } else {
                sorted.firstOrNull { it.isDefault }?.id
            }
        }
        val usage = computePerCupIngredientUsageMilli(
            menuItem = itemWithGroups.item,
            chosenOptionIds = defaultOptionIds,
            recipeLines = recipeLines,
            defaultCupIngredients = defaultCupIngredients,
            variantOptionIngredients = variantOptionIngredients
        )
        if (usage.isEmpty()) return null

        var minCups: Long? = null
        for ((ingredientId, perCupMilli) in usage) {
            if (perCupMilli <= 0L) continue
            val stockMilli = (ingredientsById[ingredientId]?.stockQtyMilli ?: 0L).coerceAtLeast(0L)
            val cups = stockMilli / perCupMilli
            minCups = if (minCups == null) cups else minOf(minCups, cups)
        }
        return minCups?.coerceAtMost(Int.MAX_VALUE.toLong())?.toInt()
    }

    /**
     * Computes unit COGS (Rupiah, rounded HALF_UP) for a single cup at checkout or menu preview.
     *
     * Rules:
     * - If hppMode == NONE -> null.
     * - If hppMode == MANUAL -> hppManual + otherCostPerCup + sum(chosenOption.extraCost).
     *   If hppManual == null -> null.
     * - If hppMode == FROM_INGREDIENTS -> sum(netUsageMilli * ingredient.unitCostX100) / 100_000
     *   plus otherCostPerCup + sum(chosenOption.extraCost).
     *   If any used ingredient (or any recipe/default-cup/chosen-variant ingredient with qty/delta != 0)
     *   has unitCostX100 == null, returns null (missing cost is NEVER treated as 0).
     */
    fun computeUnitCogs(
        menuItem: MenuItemEntity,
        chosenOptions: List<VariantOptionEntity>,
        ingredientsById: Map<Long, IngredientEntity>,
        recipeLines: List<RecipeLineEntity>,
        defaultCupIngredients: List<DefaultCupIngredientEntity>,
        variantOptionIngredients: List<VariantOptionIngredientEntity>
    ): Long? {
        val variantExtraCost = chosenOptions.sumOf { it.extraCost }
        return when (menuItem.hppMode) {
            HppMode.NONE -> null
            HppMode.MANUAL -> {
                val base = menuItem.hppManual ?: return null
                (base + menuItem.otherCostPerCup + variantExtraCost).coerceAtLeast(0L)
            }
            HppMode.FROM_INGREDIENTS -> {
                val chosenIds = chosenOptions.map { it.id }
                val usage = computePerCupIngredientUsageMilli(
                    menuItem = menuItem,
                    chosenOptionIds = chosenIds,
                    recipeLines = recipeLines,
                    defaultCupIngredients = defaultCupIngredients,
                    variantOptionIngredients = variantOptionIngredients
                )

                // Check all contributing ingredient IDs for missing unit cost
                val contributingIds = mutableSetOf<Long>()
                recipeLines.filter { it.menuItemId == menuItem.id && it.qtyMilli > 0L }
                    .forEach { contributingIds.add(it.ingredientId) }
                if (menuItem.useDefaultCupIngredients) {
                    defaultCupIngredients.filter { it.qtyMilli > 0L }
                        .forEach { contributingIds.add(it.ingredientId) }
                }
                val chosenSet = chosenIds.toSet()
                variantOptionIngredients.filter { it.variantOptionId in chosenSet && it.deltaQtyMilli != 0L }
                    .forEach { contributingIds.add(it.ingredientId) }

                for (ingId in contributingIds) {
                    // Only skip check if net usage is 0 AND it wasn't an ingredient with net positive usage,
                    // wait: even if delta removed it completely, if it's net > 0 we definitely need cost;
                    // if net == 0 because variant removed it (e.g. No Cup), its cost contribution is 0 so we don't fail!
                    if ((usage[ingId] ?: 0L) > 0L && ingredientsById[ingId]?.unitCostX100 == null) {
                        return null
                    }
                }

                var totalX100000 = BigDecimal.ZERO
                for ((ingId, qtyMilli) in usage) {
                    val costX100 = ingredientsById[ingId]?.unitCostX100 ?: return null
                    totalX100000 = totalX100000.add(
                        BigDecimal(qtyMilli).multiply(BigDecimal(costX100))
                    )
                }
                val fixedRupiah = BigDecimal(menuItem.otherCostPerCup + variantExtraCost)
                    .multiply(BigDecimal(100_000L))
                totalX100000 = totalX100000.add(fixedRupiah)

                totalX100000
                    .divide(BigDecimal(100_000L), 0, RoundingMode.HALF_UP)
                    .longValueExact()
                    .coerceAtLeast(0L)
            }
            else -> null
        }
    }
}

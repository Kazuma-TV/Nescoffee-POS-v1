package com.example.data.stock

import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.MovementType
import com.example.data.local.entity.StockMovementEntity
import com.example.util.formatMilliUnits
import com.example.util.formatRupiah
import java.math.BigDecimal
import java.math.RoundingMode
import java.util.Calendar
import java.util.TimeZone

data class IngredientForecast(
    val ingredientId: Long,
    val netUsedMilli: Long,
    val avgDailyUsageMilli: Long,
    val daysRemaining: Int?,
    val insufficientData: Boolean,
    val openDaysCount: Int
)

data class ShoppingListItem(
    val ingredient: IngredientEntity,
    val avgDailyUsageMilli: Long,
    val targetMilli: Long,
    val neededMilli: Long,
    val orderQtyMilli: Long,
    val packsNeeded: Long?,
    val estimatedCostRupiah: Long?
)

data class ShoppingListSummary(
    val targetDays: Int,
    val bufferPct: Int,
    val openDaysCount: Int,
    val insufficientData: Boolean,
    val items: List<ShoppingListItem>,
    val totalEstimatedCostRupiah: Long,
    val missingCostCount: Int
)

object StockForecastCalculator {

    const val MIN_OPEN_DAYS = 3
    val ALLOWED_WINDOWS = listOf(7, 14, 30)

    private val USAGE_TYPES = setOf(MovementType.JUAL, MovementType.EDIT, MovementType.VOID)

    fun windowRange(
        todayDayKey: String,
        windowDays: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Pair<String, String> {
        val safeDays = windowDays.coerceAtLeast(1)
        val parts = todayDayKey.split("-")
        if (parts.size != 3) return todayDayKey to todayDayKey
        val cal = Calendar.getInstance(timeZone).apply {
            clear()
            set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt(), 12, 0, 0)
            add(Calendar.DAY_OF_MONTH, -(safeDays - 1))
        }
        val y = cal.get(Calendar.YEAR)
        val m = (cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        val d = cal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        return "$y-$m-$d" to todayDayKey
    }

    fun computeForecasts(
        ingredients: List<IngredientEntity>,
        movements: List<StockMovementEntity>,
        openDaysCount: Int
    ): Map<Long, IngredientForecast> {
        val insufficient = openDaysCount < MIN_OPEN_DAYS
        val netUsedByIngredient = mutableMapOf<Long, Long>()
        for (m in movements) {
            if (m.type !in USAGE_TYPES) continue
            netUsedByIngredient[m.ingredientId] =
                (netUsedByIngredient[m.ingredientId] ?: 0L) + (-m.qtyMilli)
        }

        return ingredients.associate { ing ->
            if (insufficient) {
                ing.id to IngredientForecast(
                    ingredientId = ing.id,
                    netUsedMilli = 0L,
                    avgDailyUsageMilli = 0L,
                    daysRemaining = null,
                    insufficientData = true,
                    openDaysCount = openDaysCount
                )
            } else {
                val netUsed = (netUsedByIngredient[ing.id] ?: 0L).coerceAtLeast(0L)
                val avgDaily = if (netUsed <= 0L) {
                    0L
                } else {
                    BigDecimal(netUsed)
                        .divide(BigDecimal(openDaysCount), 0, RoundingMode.HALF_UP)
                        .longValueExact()
                }
                val daysRemaining = when {
                    netUsed <= 0L -> null
                    ing.stockQtyMilli <= 0L -> 0
                    else -> {
                        val numerator = BigDecimal(ing.stockQtyMilli).multiply(BigDecimal(openDaysCount))
                        numerator.divideToIntegralValue(BigDecimal(netUsed)).toInt().coerceAtLeast(0)
                    }
                }
                ing.id to IngredientForecast(
                    ingredientId = ing.id,
                    netUsedMilli = netUsed,
                    avgDailyUsageMilli = avgDaily,
                    daysRemaining = daysRemaining,
                    insufficientData = false,
                    openDaysCount = openDaysCount
                )
            }
        }
    }

    fun computeShoppingList(
        ingredients: List<IngredientEntity>,
        movements: List<StockMovementEntity>,
        openDaysCount: Int,
        targetDays: Int,
        bufferPct: Int
    ): ShoppingListSummary {
        val safeTargetDays = targetDays.coerceIn(1, 90)
        val safeBufferPct = bufferPct.coerceIn(0, 200)
        if (openDaysCount < MIN_OPEN_DAYS) {
            return ShoppingListSummary(
                targetDays = safeTargetDays,
                bufferPct = safeBufferPct,
                openDaysCount = openDaysCount,
                insufficientData = true,
                items = emptyList(),
                totalEstimatedCostRupiah = 0L,
                missingCostCount = 0
            )
        }

        val forecasts = computeForecasts(ingredients, movements, openDaysCount)
        val items = mutableListOf<ShoppingListItem>()
        var totalCost = 0L
        var missingCostCount = 0

        for (ing in ingredients) {
            if (ing.archived) continue
            val fc = forecasts[ing.id] ?: continue
            if (fc.netUsedMilli <= 0L) continue

            // Exact target = ceil(netUsed * targetDays * (100 + bufferPct) / (100 * openDays))
            val num = BigDecimal(fc.netUsedMilli)
                .multiply(BigDecimal(safeTargetDays))
                .multiply(BigDecimal(100 + safeBufferPct))
            val den = BigDecimal(100L * openDaysCount)
            val targetMilli = num.divide(den, 0, RoundingMode.CEILING).longValueExact()
            val neededMilli = targetMilli - ing.stockQtyMilli
            if (neededMilli <= 0L) continue

            val packSize = ing.packQtyMilli?.takeIf { it > 0L }
            val packsNeeded: Long?
            val orderQtyMilli: Long
            if (packSize != null) {
                val packs = ceilDiv(neededMilli, packSize)
                packsNeeded = packs
                orderQtyMilli = packs * packSize
            } else {
                packsNeeded = null
                orderQtyMilli = ceilDiv(neededMilli, 1000L) * 1000L
            }

            val estimatedCost = ing.unitCostX100?.takeIf { it >= 0L }?.let { costX100 ->
                BigDecimal(orderQtyMilli)
                    .multiply(BigDecimal(costX100))
                    .divide(BigDecimal(100_000L), 0, RoundingMode.HALF_UP)
                    .longValueExact()
            }
            if (estimatedCost != null) {
                totalCost += estimatedCost
            } else {
                missingCostCount++
            }

            items += ShoppingListItem(
                ingredient = ing,
                avgDailyUsageMilli = fc.avgDailyUsageMilli,
                targetMilli = targetMilli,
                neededMilli = neededMilli,
                orderQtyMilli = orderQtyMilli,
                packsNeeded = packsNeeded,
                estimatedCostRupiah = estimatedCost
            )
        }

        val sorted = items.sortedWith(
            compareBy<ShoppingListItem> { it.ingredient.stockQtyMilli > 0L }
                .thenBy { it.ingredient.name.lowercase() }
        )

        return ShoppingListSummary(
            targetDays = safeTargetDays,
            bufferPct = safeBufferPct,
            openDaysCount = openDaysCount,
            insufficientData = false,
            items = sorted,
            totalEstimatedCostRupiah = totalCost,
            missingCostCount = missingCostCount
        )
    }

    fun formatShoppingListShareText(
        boothName: String,
        summary: ShoppingListSummary,
        dateLabel: String
    ): String {
        val sb = StringBuilder()
        sb.appendLine("Daftar Belanja - $boothName")
        sb.appendLine("Tanggal: $dateLabel")
        sb.appendLine("Kebutuhan: ${summary.targetDays} hari buka (cadangan ${summary.bufferPct}%)")
        sb.appendLine()
        if (summary.items.isEmpty()) {
            sb.appendLine("Semua stok cukup untuk ${summary.targetDays} hari ke depan.")
        } else {
            for (item in summary.items) {
                val qtyPart = if (item.packsNeeded != null) {
                    "${item.packsNeeded} kemasan (${formatMilliUnits(item.orderQtyMilli)} ${item.ingredient.unitLabel})"
                } else {
                    "${formatMilliUnits(item.orderQtyMilli)} ${item.ingredient.unitLabel}"
                }
                val costPart = item.estimatedCostRupiah?.let { " - est. ${formatRupiah(it)}" } ?: ""
                sb.appendLine("- ${item.ingredient.name}: $qtyPart$costPart")
            }
            sb.appendLine()
            sb.append("Total perkiraan: ${formatRupiah(summary.totalEstimatedCostRupiah)}")
            if (summary.missingCostCount > 0) {
                sb.append(" (${summary.missingCostCount} bahan belum ada harga)")
            }
            sb.appendLine()
        }
        return sb.toString().trim()
    }

    private fun ceilDiv(a: Long, b: Long): Long {
        if (a <= 0L) return 0L
        return (a + b - 1L) / b
    }
}

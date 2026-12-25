package com.example.data.stock

import com.example.util.formatMilliUnits
import com.example.util.formatRupiah

/**
 * Formats StockForecastCalculator shopping list output directly into clean WhatsApp markdown text.
 * Never performs or alters forecast/shopping arithmetic.
 */
object ShoppingListWhatsAppFormatter {

    fun format(
        boothName: String,
        summary: ShoppingListSummary,
        dateLabel: String,
        forecastsByIngredientId: Map<Long, IngredientForecast> = emptyMap()
    ): String? {
        if (summary.insufficientData || summary.items.isEmpty()) return null

        val safeBooth = boothName.trim().ifEmpty { "Nescaffee" }
        val sb = StringBuilder()
        sb.appendLine("*Daftar Belanja Stok — $safeBooth ($dateLabel)*")
        sb.appendLine("Kebutuhan: ${summary.targetDays} hari buka • Cadangan ${summary.bufferPct}%")
        sb.appendLine()

        for (item in summary.items) {
            val ing = item.ingredient
            val unit = ing.unitLabel
            val remainingText = "${formatMilliUnits(ing.stockQtyMilli)} $unit"
            val daysRemaining = forecastsByIngredientId[ing.id]?.daysRemaining
            val daysPart = when {
                daysRemaining == null -> ""
                daysRemaining <= 0 -> " • habis"
                else -> " • cukup ~$daysRemaining hari"
            }
            val buyText = if (item.packsNeeded != null) {
                "${item.packsNeeded} kemasan (${formatMilliUnits(item.orderQtyMilli)} $unit)"
            } else {
                "${formatMilliUnits(item.orderQtyMilli)} $unit"
            }
            val costPart = item.estimatedCostRupiah?.let { formatRupiah(it) } ?: "tanpa harga"

            sb.appendLine("• *${ing.name}*")
            sb.appendLine("  Sisa: $remainingText$daysPart")
            sb.appendLine("  Beli: $buyText • Est. $costPart")
        }

        sb.appendLine()
        sb.append("*Total perkiraan:* ${formatRupiah(summary.totalEstimatedCostRupiah)}")
        if (summary.missingCostCount > 0) {
            sb.append(" (${summary.missingCostCount} bahan belum ada harga)")
        }
        return sb.toString().trim()
    }
}

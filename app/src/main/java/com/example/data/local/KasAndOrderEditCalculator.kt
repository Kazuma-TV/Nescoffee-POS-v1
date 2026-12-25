package com.example.data.local

import com.example.data.local.entity.DefaultCupIngredientEntity
import com.example.data.local.entity.KasAccount
import com.example.data.local.entity.KasEntryEntity
import com.example.data.local.entity.KasEntryType
import com.example.data.local.entity.MenuItemEntity
import com.example.data.local.entity.OrderLineEntity
import com.example.data.local.entity.OrderLineVariantEntity
import com.example.data.local.entity.OrderLineWithVariants
import com.example.data.local.entity.RecipeLineEntity
import com.example.data.local.entity.VariantOptionEntity
import com.example.data.local.entity.VariantOptionIngredientEntity
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi

@JsonClass(generateAdapter = true)
data class OrderLineSnapshotDto(
    val menuItemId: Long,
    val itemName: String,
    val unitPrice: Long,
    val quantity: Int,
    val lineTotal: Long,
    val unitCogs: Long? = null,
    val variants: List<OrderVariantSnapshotDto> = emptyList()
)

@JsonClass(generateAdapter = true)
data class OrderVariantSnapshotDto(
    val variantGroupId: Long,
    val variantOptionId: Long,
    val groupName: String,
    val optionName: String,
    val priceDelta: Long
)

@JsonClass(generateAdapter = true)
data class OrderEditSnapshotDto(
    val totalAmount: Long,
    val lines: List<OrderLineSnapshotDto>
)

@JsonClass(generateAdapter = true)
data class KasEntrySnapshotDto(
    val account: String,
    val amount: Long,
    val type: String,
    val note: String,
    val deleted: Boolean = false,
    val transferGroupId: String? = null
)

object EditSnapshotCodec {
    private val moshi = Moshi.Builder().build()
    private val orderAdapter = moshi.adapter(OrderEditSnapshotDto::class.java)
    private val kasAdapter = moshi.adapter(KasEntrySnapshotDto::class.java)

    fun encodeOrderSnapshot(totalAmount: Long, lines: List<OrderLineSnapshotDto>): String =
        orderAdapter.toJson(OrderEditSnapshotDto(totalAmount = totalAmount, lines = lines))

    fun decodeOrderSnapshot(json: String): OrderEditSnapshotDto? =
        runCatching { orderAdapter.fromJson(json) }.getOrNull()

    fun encodeKasSnapshot(entry: KasEntryEntity): String =
        kasAdapter.toJson(
            KasEntrySnapshotDto(
                account = entry.account,
                amount = entry.amount,
                type = entry.type,
                note = entry.note,
                deleted = entry.deleted,
                transferGroupId = entry.transferGroupId
            )
        )

    fun decodeKasSnapshot(json: String): KasEntrySnapshotDto? =
        runCatching { kasAdapter.fromJson(json) }.getOrNull()

    fun fromOrderLinesWithVariants(lines: List<OrderLineWithVariants>): List<OrderLineSnapshotDto> =
        lines.map { lwv ->
            OrderLineSnapshotDto(
                menuItemId = lwv.line.menuItemId,
                itemName = lwv.line.itemNameSnapshot,
                unitPrice = lwv.line.unitPriceSnapshot,
                quantity = lwv.line.quantity,
                lineTotal = lwv.line.lineTotalSnapshot,
                unitCogs = lwv.line.unitCogs,
                variants = lwv.variants
                    .sortedWith(compareBy({ it.variantGroupId }, { it.variantOptionId }))
                    .map { v ->
                        OrderVariantSnapshotDto(
                            variantGroupId = v.variantGroupId,
                            variantOptionId = v.variantOptionId,
                            groupName = v.groupNameSnapshot,
                            optionName = v.optionNameSnapshot,
                            priceDelta = v.priceDeltaSnapshot
                        )
                    }
            )
        }
}

/**
 * Editable draft line used in the Edit Pesanan flow.
 * If [originalLineId] is non-null and the user did NOT change the item or its variant set,
 * the line retains its original snapshot unit price, variants, and unitCogs.
 */
data class EditableOrderLine(
    val tempId: Long,
    val originalLineId: Long? = null,
    val originalMenuItemId: Long? = null,
    val originalVariantSignature: String? = null,
    val originalItemName: String? = null,
    val originalUnitPrice: Long? = null,
    val originalUnitCogs: Long? = null,
    val originalVariants: List<OrderLineVariantEntity> = emptyList(),
    val menuItemId: Long,
    val itemName: String,
    val currentBasePrice: Long,
    val quantity: Int,
    val variants: List<OrderLineVariantEntity>,
    val stockPreservedFromOriginal: Boolean = originalLineId != null
) {
    val variantSignature: String
        get() = buildSignature(variants)

    val isUnchangedFromOriginal: Boolean
        get() = originalLineId != null &&
            originalMenuItemId == menuItemId &&
            originalVariantSignature == variantSignature

    val effectiveUnitBasePrice: Long
        get() = if (isUnchangedFromOriginal && originalUnitPrice != null) originalUnitPrice else currentBasePrice

    val effectiveUnitPriceWithVariants: Long
        get() = effectiveUnitBasePrice + variants.sumOf { it.priceDeltaSnapshot }

    val effectiveLineTotal: Long
        get() = effectiveUnitPriceWithVariants * quantity.toLong()

    val effectiveItemName: String
        get() = if (isUnchangedFromOriginal && originalItemName != null) originalItemName else itemName

    companion object {
        fun buildSignature(variants: List<OrderLineVariantEntity>): String =
            variants
                .sortedWith(compareBy({ it.variantGroupId }, { it.variantOptionId }))
                .joinToString("|") { "${it.variantGroupId}:${it.variantOptionId}" }

        fun fromOrderLine(lwv: OrderLineWithVariants, tempId: Long): EditableOrderLine {
            val sig = buildSignature(lwv.variants)
            return EditableOrderLine(
                tempId = tempId,
                originalLineId = lwv.line.id,
                originalMenuItemId = lwv.line.menuItemId,
                originalVariantSignature = sig,
                originalItemName = lwv.line.itemNameSnapshot,
                originalUnitPrice = lwv.line.unitPriceSnapshot,
                originalUnitCogs = lwv.line.unitCogs,
                originalVariants = lwv.variants,
                menuItemId = lwv.line.menuItemId,
                itemName = lwv.line.itemNameSnapshot,
                currentBasePrice = lwv.line.unitPriceSnapshot,
                quantity = lwv.line.quantity,
                variants = lwv.variants,
                stockPreservedFromOriginal = true
            )
        }
    }
}

data class OrderEditStockDelta(
    val ingredientId: Long,
    /** Positive means stock returned to inventory; negative means additional stock deducted. */
    val stockDeltaMilli: Long
)

data class ComputedOrderEditPlan(
    val totalBefore: Long,
    val totalAfter: Long,
    val diffAmount: Long,
    val newLines: List<Pair<OrderLineEntity, List<OrderLineVariantEntity>>>,
    val stockDeltas: List<OrderEditStockDelta>,
    val beforeJson: String,
    val afterJson: String,
    val promoDiscount: Long = 0L,
    val orderPromos: List<com.example.data.local.entity.OrderPromoEntity> = emptyList()
)

object OrderEditCalculator {

    fun buildEditPlan(
        orderId: Long,
        originalLines: List<OrderLineWithVariants>,
        editedLines: List<EditableOrderLine>,
        stockEnabled: Boolean,
        hppEnabled: Boolean,
        menuItemsById: Map<Long, MenuItemEntity>,
        variantOptionsById: Map<Long, VariantOptionEntity>,
        ingredientsById: Map<Long, com.example.data.local.entity.IngredientEntity>,
        recipeLines: List<RecipeLineEntity>,
        defaultCupIngredients: List<DefaultCupIngredientEntity>,
        variantOptionIngredients: List<VariantOptionIngredientEntity>
    ): ComputedOrderEditPlan {
        val totalBefore = originalLines.sumOf { it.line.lineTotalSnapshot }
        val beforeDtos = EditSnapshotCodec.fromOrderLinesWithVariants(originalLines)

        val newLinePairs = mutableListOf<Pair<OrderLineEntity, List<OrderLineVariantEntity>>>()
        val afterDtos = mutableListOf<OrderLineSnapshotDto>()

        for (draft in editedLines) {
            if (draft.quantity <= 0) continue
            val isUnchanged = draft.isUnchangedFromOriginal
            val menuItem = menuItemsById[draft.menuItemId]
            val chosenOptions = draft.variants.mapNotNull { variantOptionsById[it.variantOptionId] }

            val unitPriceSnapshot = if (isUnchanged && draft.originalUnitPrice != null) {
                draft.originalUnitPrice
            } else {
                menuItem?.price ?: draft.currentBasePrice
            }
            val itemNameSnapshot = if (isUnchanged && draft.originalItemName != null) {
                draft.originalItemName
            } else {
                menuItem?.name ?: draft.itemName
            }
            val effectiveVariants = if (isUnchanged) {
                draft.originalVariants
            } else {
                draft.variants.map { v ->
                    val currentOpt = variantOptionsById[v.variantOptionId]
                    v.copy(priceDeltaSnapshot = currentOpt?.priceDelta ?: v.priceDeltaSnapshot)
                }
            }
            val unitCogs = if (isUnchanged) {
                draft.originalUnitCogs
            } else if (hppEnabled && menuItem != null) {
                StockAndHppCalculator.computeUnitCogs(
                    menuItem = menuItem,
                    chosenOptions = chosenOptions,
                    ingredientsById = ingredientsById,
                    recipeLines = recipeLines,
                    defaultCupIngredients = defaultCupIngredients,
                    variantOptionIngredients = variantOptionIngredients
                )
            } else {
                null
            }
            val unitWithVariants = unitPriceSnapshot + effectiveVariants.sumOf { it.priceDeltaSnapshot }
            val lineTotal = unitWithVariants * draft.quantity.toLong()

            val orderLine = OrderLineEntity(
                id = 0L,
                orderId = orderId,
                menuItemId = draft.menuItemId,
                itemNameSnapshot = itemNameSnapshot,
                unitPriceSnapshot = unitPriceSnapshot,
                quantity = draft.quantity,
                lineTotalSnapshot = lineTotal,
                unitCogs = unitCogs
            )
            val orderVariants = effectiveVariants.map { v ->
                OrderLineVariantEntity(
                    id = 0L,
                    orderLineId = 0L,
                    variantGroupId = v.variantGroupId,
                    variantOptionId = v.variantOptionId,
                    groupNameSnapshot = v.groupNameSnapshot,
                    optionNameSnapshot = v.optionNameSnapshot,
                    priceDeltaSnapshot = v.priceDeltaSnapshot
                )
            }
            newLinePairs += orderLine to orderVariants
            afterDtos += OrderLineSnapshotDto(
                menuItemId = orderLine.menuItemId,
                itemName = orderLine.itemNameSnapshot,
                unitPrice = orderLine.unitPriceSnapshot,
                quantity = orderLine.quantity,
                lineTotal = orderLine.lineTotalSnapshot,
                unitCogs = orderLine.unitCogs,
                variants = orderVariants
                    .sortedWith(compareBy({ it.variantGroupId }, { it.variantOptionId }))
                    .map {
                        OrderVariantSnapshotDto(
                            variantGroupId = it.variantGroupId,
                            variantOptionId = it.variantOptionId,
                            groupName = it.groupNameSnapshot,
                            optionName = it.optionNameSnapshot,
                            priceDelta = it.priceDeltaSnapshot
                        )
                    }
            )
        }

        val totalAfter = newLinePairs.sumOf { it.first.lineTotalSnapshot }
        val stockDeltas = if (stockEnabled) {
            val beforeUsage = mutableMapOf<Long, Long>()
            for (lwv in originalLines) {
                val item = menuItemsById[lwv.line.menuItemId] ?: continue
                val perCup = StockAndHppCalculator.computePerCupIngredientUsageMilli(
                    menuItem = item,
                    chosenOptionIds = lwv.variants.map { it.variantOptionId },
                    recipeLines = recipeLines,
                    defaultCupIngredients = defaultCupIngredients,
                    variantOptionIngredients = variantOptionIngredients
                )
                for ((ingId, milli) in perCup) {
                    beforeUsage[ingId] = (beforeUsage[ingId] ?: 0L) + milli * lwv.line.quantity.toLong()
                }
            }
            val afterUsage = mutableMapOf<Long, Long>()
            for ((line, vars) in newLinePairs) {
                val item = menuItemsById[line.menuItemId] ?: continue
                val perCup = StockAndHppCalculator.computePerCupIngredientUsageMilli(
                    menuItem = item,
                    chosenOptionIds = vars.map { it.variantOptionId },
                    recipeLines = recipeLines,
                    defaultCupIngredients = defaultCupIngredients,
                    variantOptionIngredients = variantOptionIngredients
                )
                for ((ingId, milli) in perCup) {
                    afterUsage[ingId] = (afterUsage[ingId] ?: 0L) + milli * line.quantity.toLong()
                }
            }
            val allIngIds = (beforeUsage.keys + afterUsage.keys).toSortedSet()
            allIngIds.mapNotNull { ingId ->
                val usedBefore = beforeUsage[ingId] ?: 0L
                val usedAfter = afterUsage[ingId] ?: 0L
                val stockDelta = usedBefore - usedAfter // >0 return, <0 deduct more
                if (stockDelta != 0L) OrderEditStockDelta(ingId, stockDelta) else null
            }
        } else {
            emptyList()
        }

        return ComputedOrderEditPlan(
            totalBefore = totalBefore,
            totalAfter = totalAfter,
            diffAmount = totalAfter - totalBefore,
            newLines = newLinePairs,
            stockDeltas = stockDeltas,
            beforeJson = EditSnapshotCodec.encodeOrderSnapshot(totalBefore, beforeDtos),
            afterJson = EditSnapshotCodec.encodeOrderSnapshot(totalAfter, afterDtos)
        )
    }
}

data class KasPeriodAccountSummary(
    val account: String,
    val openingBalance: Long,
    val salesIn: Long,
    val outflowExpenseAndStock: Long,
    val payrollOut: Long = 0L,
    val manualNet: Long,
    val transferNet: Long,
    val closingBalance: Long
)

object KasBalanceCalculator {

    fun computePeriodSummary(
        account: String,
        allEntries: List<KasEntryEntity>,
        periodStartMillis: Long,
        periodEndMillis: Long
    ): KasPeriodAccountSummary {
        val active = allEntries.filter { !it.deleted && it.account == account }
        val opening = active.filter { it.createdAtMillis < periodStartMillis }.sumOf { it.amount }
        val inPeriod = active.filter { it.createdAtMillis in periodStartMillis until periodEndMillis }

        var salesIn = 0L
        var outflow = 0L
        var payrollOut = 0L
        var manualNet = 0L
        var transferNet = 0L

        for (e in inPeriod) {
            when (e.type) {
                KasEntryType.PENJUALAN,
                KasEntryType.REFUND,
                KasEntryType.VOID -> salesIn += e.amount

                KasEntryType.PENGELUARAN,
                KasEntryType.BELANJA_BAHAN -> outflow += e.amount

                KasEntryType.GAJI -> payrollOut += e.amount

                KasEntryType.TRANSFER_MASUK,
                KasEntryType.TRANSFER_KELUAR,
                KasEntryType.BIAYA -> transferNet += e.amount

                KasEntryType.SALDO_AWAL,
                KasEntryType.TAMBAH,
                KasEntryType.AMBIL,
                KasEntryType.KOREKSI -> manualNet += e.amount
            }
        }

        val closing = opening + salesIn + outflow + payrollOut + manualNet + transferNet
        return KasPeriodAccountSummary(
            account = account,
            openingBalance = opening,
            salesIn = salesIn,
            outflowExpenseAndStock = outflow,
            payrollOut = payrollOut,
            manualNet = manualNet,
            transferNet = transferNet,
            closingBalance = closing
        )
    }

    fun computeAccountBalance(account: String, allEntries: List<KasEntryEntity>): Long =
        allEntries.asSequence()
            .filter { !it.deleted && it.account == account }
            .sumOf { it.amount }

    fun splitTransferAmounts(
        fromAccount: String,
        toAccount: String,
        amount: Long,
        adminFee: Long
    ): Triple<Long, Long, Long> {
        require(fromAccount != toAccount) { "Akun asal dan tujuan harus berbeda" }
        require(amount > 0L) { "Nominal transfer harus > 0" }
        require(adminFee >= 0L) { "Biaya admin tidak boleh negatif" }
        return Triple(-amount, amount, -adminFee)
    }
}

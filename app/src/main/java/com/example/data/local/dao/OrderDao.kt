package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.example.data.local.OrderEditStockDelta
import com.example.data.local.entity.KasAccount
import com.example.data.local.entity.KasEntryEntity
import com.example.data.local.entity.KasEntryType
import com.example.data.local.entity.MovementType
import com.example.data.local.entity.OrderEditEntity
import com.example.data.local.entity.OrderEntity
import com.example.data.local.entity.OrderLineEntity
import com.example.data.local.entity.OrderLineVariantEntity
import com.example.data.local.entity.OrderPaymentEntity
import com.example.data.local.entity.OrderPaymentType
import com.example.data.local.entity.OrderPromoEntity
import com.example.data.local.entity.OrderWithLines
import com.example.data.local.entity.StockMovementEntity
import kotlinx.coroutines.flow.Flow
import java.util.UUID

data class PendingOrderLine(
    val line: OrderLineEntity,
    val variants: List<OrderLineVariantEntity>,
    val stockUsageMilli: Map<Long, Long> = emptyMap()
)

data class NetMovementRow(
    val ingredientId: Long,
    val netQtyMilli: Long
)

data class NetKasByAccountRow(
    val account: String,
    val netAmount: Long
)

@Dao
interface OrderDao {

    @Transaction
    @Query("SELECT * FROM orders WHERE isVoided = 0 AND isCompleted = 0 ORDER BY createdAtMillis ASC, id ASC")
    fun observeActiveOrders(): Flow<List<OrderWithLines>>

    @Transaction
    @Query("SELECT * FROM orders WHERE isVoided = 0 AND createdAtMillis >= :startMillis AND createdAtMillis < :endMillis ORDER BY createdAtMillis DESC, id DESC")
    fun observeOrdersInPeriod(startMillis: Long, endMillis: Long): Flow<List<OrderWithLines>>

    @Transaction
    @Query("SELECT * FROM orders WHERE createdAtMillis >= :startMillis AND createdAtMillis < :endMillis ORDER BY createdAtMillis ASC, id ASC")
    suspend fun getAllOrdersWithLinesInPeriodOnce(startMillis: Long, endMillis: Long): List<OrderWithLines>

    @Transaction
    @Query("SELECT * FROM orders WHERE id = :orderId LIMIT 1")
    suspend fun getOrderWithLinesById(orderId: Long): OrderWithLines?

    @Transaction
    @Query("SELECT * FROM orders WHERE id = :orderId LIMIT 1")
    fun observeOrderWithLinesById(orderId: Long): Flow<OrderWithLines?>

    @Transaction
    @Query("SELECT * FROM orders WHERE businessDayKey = :businessDayKey ORDER BY createdAtMillis ASC, id ASC")
    suspend fun getAllOrdersForBusinessDay(businessDayKey: String): List<OrderWithLines>

    @Query("SELECT MIN(createdAtMillis) FROM orders WHERE isVoided = 0")
    fun observeOldestOrderMillis(): Flow<Long?>

    @Query("SELECT COALESCE(MAX(orderNumber), 0) + 1 FROM orders WHERE businessDayKey = :businessDayKey")
    suspend fun getNextOrderNumber(businessDayKey: String): Int

    @Query("SELECT * FROM orders WHERE id = :orderId LIMIT 1")
    suspend fun getOrderById(orderId: Long): OrderEntity?

    @Query("SELECT businessDayKey FROM orders WHERE id = :orderId LIMIT 1")
    suspend fun getOrderBusinessDayKey(orderId: Long): String?

    @Query("SELECT isVoided FROM orders WHERE id = :orderId LIMIT 1")
    suspend fun isOrderVoided(orderId: Long): Int?

    @Insert
    suspend fun insertOrder(order: OrderEntity): Long

    @Insert
    suspend fun insertOrderLine(line: OrderLineEntity): Long

    @Insert
    suspend fun insertOrderLineVariants(variants: List<OrderLineVariantEntity>)

    @Insert
    suspend fun insertOrderPayment(payment: OrderPaymentEntity): Long

    @Insert
    suspend fun insertOrderEdit(edit: OrderEditEntity): Long

    @Insert
    suspend fun insertKasEntry(entry: KasEntryEntity): Long

    @Insert
    suspend fun insertStockMovement(movement: StockMovementEntity): Long

    @Query("UPDATE ingredients SET stockQtyMilli = stockQtyMilli + :deltaMilli WHERE id = :ingredientId")
    suspend fun adjustIngredientStock(ingredientId: Long, deltaMilli: Long)

    @Query("DELETE FROM order_lines WHERE orderId = :orderId")
    suspend fun deleteOrderLinesForOrder(orderId: Long)

    @Query("DELETE FROM order_promos WHERE orderId = :orderId")
    suspend fun deleteOrderPromosForOrder(orderId: Long)

    @Insert
    suspend fun insertOrderPromos(promos: List<OrderPromoEntity>)

    @Query("UPDATE orders SET totalAmount = :newTotal, editedAt = :editedAtMillis, editCount = editCount + 1 WHERE id = :orderId")
    suspend fun updateOrderAfterEdit(orderId: Long, newTotal: Long, editedAtMillis: Long)

    @Query("UPDATE orders SET paymentMethod = :newMethod WHERE id = :orderId")
    suspend fun updateOrderPaymentMethod(orderId: Long, newMethod: String)

    @Query("UPDATE daily_closes SET editedAfterClose = 1, editedAfterCloseAt = :editedAtMillis WHERE businessDayKey = :businessDayKey")
    suspend fun markDailyCloseEditedAfterClose(businessDayKey: String, editedAtMillis: Long)

    @Query(
        """
        SELECT ingredientId, COALESCE(SUM(qtyMilli), 0) AS netQtyMilli
        FROM stock_movements
        WHERE orderId = :orderId AND type IN ('JUAL', 'EDIT')
        GROUP BY ingredientId
        HAVING netQtyMilli != 0
        """
    )
    suspend fun getNetStockMovementsForOrder(orderId: Long): List<NetMovementRow>

    @Query("SELECT COUNT(*) FROM stock_movements WHERE orderId = :orderId AND type = 'VOID'")
    suspend fun countVoidMovementsForOrder(orderId: Long): Int

    @Query(
        """
        SELECT account, COALESCE(SUM(amount), 0) AS netAmount
        FROM kas_entries
        WHERE orderId = :orderId AND deleted = 0
        GROUP BY account
        HAVING netAmount != 0
        """
    )
    suspend fun getNetKasByAccountForOrder(orderId: Long): List<NetKasByAccountRow>

    @Query("SELECT COUNT(*) FROM kas_entries WHERE orderId = :orderId AND deleted = 0")
    suspend fun countKasEntriesForOrder(orderId: Long): Int

    @Query("UPDATE orders SET isCompleted = :completed, completedAtMillis = :completedAtMillis WHERE id = :orderId")
    suspend fun setOrderCompleted(orderId: Long, completed: Boolean, completedAtMillis: Long?)

    @Query("UPDATE orders SET isVoided = 1, voidedAtMillis = :voidedAtMillis, voidReason = :reason WHERE id = :orderId")
    suspend fun voidOrderInternal(orderId: Long, voidedAtMillis: Long, reason: String?)

    @Query("INSERT OR IGNORE INTO sync_state (businessDate, dirty, lastAckedAt) VALUES (:businessDate, 1, NULL)")
    suspend fun insertSyncStateIfAbsent(businessDate: String)

    @Query("UPDATE sync_state SET dirty = 1 WHERE businessDate = :businessDate")
    suspend fun markSyncStateDirtyInternal(businessDate: String)

    @Transaction
    suspend fun voidOrder(
        orderId: Long,
        voidedAtMillis: Long,
        actionBusinessDate: String,
        reason: String?
    ) {
        val order = getOrderById(orderId) ?: return
        val dayKey = order.businessDayKey
        val alreadyVoided = order.isVoided
        voidOrderInternal(orderId, voidedAtMillis, reason)

        val dirtyDates = linkedSetOf<String>()
        dirtyDates += dayKey

        if (!alreadyVoided) {
            val reversalNote = reason?.takeIf { it.isNotBlank() }
                ?: "Void #${order.orderNumber.toString().padStart(3, '0')}"

            // Reverse NET sum of ALL JUAL + EDIT stock movements linked to this order, dated at void action time
            if (countVoidMovementsForOrder(orderId) == 0) {
                val netMovements = getNetStockMovementsForOrder(orderId)
                for (m in netMovements) {
                    val revQty = -m.netQtyMilli
                    if (revQty != 0L) {
                        insertStockMovement(
                            StockMovementEntity(
                                ingredientId = m.ingredientId,
                                qtyMilli = revQty,
                                type = MovementType.VOID,
                                orderId = orderId,
                                orderLineId = null,
                                totalPrice = null,
                                note = reversalNote,
                                businessDate = actionBusinessDate,
                                createdAtMillis = voidedAtMillis
                            )
                        )
                        adjustIngredientStock(m.ingredientId, revQty)
                        dirtyDates += actionBusinessDate
                    }
                }
            }

            // Reverse NET sum of ALL kas entries linked to this order (if any exist; orders before kasStartAt create none)
            val netKasRows = getNetKasByAccountForOrder(orderId)
            for (row in netKasRows) {
                val revAmount = -row.netAmount
                if (revAmount != 0L) {
                    insertKasEntry(
                        KasEntryEntity(
                            account = row.account,
                            amount = revAmount,
                            type = KasEntryType.VOID,
                            note = reversalNote,
                            orderId = orderId,
                            createdAtMillis = voidedAtMillis,
                            businessDate = actionBusinessDate
                        )
                    )
                    dirtyDates += actionBusinessDate
                }
            }
        }

        for (d in dirtyDates) {
            insertSyncStateIfAbsent(d)
            markSyncStateDirtyInternal(d)
        }
    }

    @Transaction
    suspend fun applyOrderEdit(
        orderId: Long,
        newLines: List<Pair<OrderLineEntity, List<OrderLineVariantEntity>>>,
        totalBefore: Long,
        totalAfter: Long,
        beforeJson: String,
        afterJson: String,
        note: String?,
        settlementAccount: String?,
        settlementTendered: Long?,
        recordKasEntry: Boolean,
        stockDeltas: List<OrderEditStockDelta>,
        actionBusinessDate: String,
        editedAtMillis: Long,
        markDailyCloseEdited: Boolean,
        orderPromos: List<OrderPromoEntity> = emptyList()
    ): Boolean {
        val order = getOrderById(orderId) ?: return false
        if (order.isVoided) return false

        val diff = totalAfter - totalBefore
        val orderLabel = "#${order.orderNumber.toString().padStart(3, '0')}"

        deleteOrderLinesForOrder(orderId)
        deleteOrderPromosForOrder(orderId)
        for ((line, variants) in newLines) {
            val newLineId = insertOrderLine(line.copy(id = 0L, orderId = orderId))
            if (variants.isNotEmpty()) {
                insertOrderLineVariants(variants.map { it.copy(id = 0L, orderLineId = newLineId) })
            }
        }
        if (orderPromos.isNotEmpty()) {
            insertOrderPromos(orderPromos.map { it.copy(id = 0L, orderId = orderId) })
        }

        updateOrderAfterEdit(orderId = orderId, newTotal = totalAfter, editedAtMillis = editedAtMillis)

        insertOrderEdit(
            OrderEditEntity(
                orderId = orderId,
                editedAtMillis = editedAtMillis,
                beforeJson = beforeJson,
                afterJson = afterJson,
                totalBefore = totalBefore,
                totalAfter = totalAfter,
                note = note?.trim()?.ifEmpty { null }
            )
        )

        val dirtyDates = linkedSetOf<String>()
        dirtyDates += order.businessDayKey

        if (diff != 0L) {
            val account = settlementAccount ?: KasAccount.fromPaymentMethod(order.paymentMethod)
            val payType = if (diff > 0L) OrderPaymentType.TAMBAHAN else OrderPaymentType.REFUND
            insertOrderPayment(
                OrderPaymentEntity(
                    orderId = orderId,
                    method = account,
                    amount = diff,
                    type = payType,
                    tendered = if (diff > 0L && account == KasAccount.CASH) settlementTendered else null,
                    createdAtMillis = editedAtMillis
                )
            )
            if (recordKasEntry) {
                insertKasEntry(
                    KasEntryEntity(
                        account = account,
                        amount = diff,
                        type = if (diff > 0L) KasEntryType.PENJUALAN else KasEntryType.REFUND,
                        note = if (diff > 0L) "Kurang bayar edit $orderLabel" else "Refund edit $orderLabel",
                        orderId = orderId,
                        createdAtMillis = editedAtMillis,
                        businessDate = actionBusinessDate
                    )
                )
                dirtyDates += actionBusinessDate
            }
        }

        for (delta in stockDeltas) {
            if (delta.stockDeltaMilli != 0L) {
                insertStockMovement(
                    StockMovementEntity(
                        ingredientId = delta.ingredientId,
                        qtyMilli = delta.stockDeltaMilli,
                        type = MovementType.EDIT,
                        orderId = orderId,
                        orderLineId = null,
                        totalPrice = null,
                        note = "Edit $orderLabel",
                        businessDate = actionBusinessDate,
                        createdAtMillis = editedAtMillis
                    )
                )
                adjustIngredientStock(delta.ingredientId, delta.stockDeltaMilli)
                dirtyDates += actionBusinessDate
            }
        }

        if (markDailyCloseEdited) {
            markDailyCloseEditedAfterClose(order.businessDayKey, editedAtMillis)
        }

        for (d in dirtyDates) {
            insertSyncStateIfAbsent(d)
            markSyncStateDirtyInternal(d)
        }
        return true
    }

    @Transaction
    suspend fun changeOrderPaymentMethod(
        orderId: Long,
        newMethod: String,
        actionBusinessDate: String,
        nowMillis: Long
    ): Boolean {
        val order = getOrderById(orderId) ?: return false
        if (order.isVoided) return false
        val oldAccount = KasAccount.fromPaymentMethod(order.paymentMethod)
        val newAccount = KasAccount.fromPaymentMethod(newMethod)
        if (oldAccount == newAccount) return false

        val normalizedPaymentMethod = KasAccount.toPaymentMethod(newAccount)
        val amount = order.totalAmount
        val orderLabel = "#${order.orderNumber.toString().padStart(3, '0')}"

        updateOrderPaymentMethod(orderId, normalizedPaymentMethod)

        insertOrderPayment(
            OrderPaymentEntity(
                orderId = orderId,
                method = oldAccount,
                amount = -amount,
                type = OrderPaymentType.UBAH_METODE,
                tendered = null,
                createdAtMillis = nowMillis
            )
        )
        insertOrderPayment(
            OrderPaymentEntity(
                orderId = orderId,
                method = newAccount,
                amount = amount,
                type = OrderPaymentType.UBAH_METODE,
                tendered = null,
                createdAtMillis = nowMillis
            )
        )

        val dirtyDates = linkedSetOf<String>()
        dirtyDates += order.businessDayKey

        // Move kas balance between accounts ONLY if the order already has kas entries
        val hasKas = countKasEntriesForOrder(orderId) > 0
        if (hasKas && amount != 0L) {
            val groupId = "pm_${UUID.randomUUID().toString().take(10)}"
            val noteText = "Ubah metode bayar $orderLabel ke ${KasAccount.displayLabel(newAccount)}"
            insertKasEntry(
                KasEntryEntity(
                    account = oldAccount,
                    amount = -amount,
                    type = KasEntryType.PENJUALAN,
                    note = noteText,
                    orderId = orderId,
                    transferGroupId = groupId,
                    createdAtMillis = nowMillis,
                    businessDate = actionBusinessDate
                )
            )
            insertKasEntry(
                KasEntryEntity(
                    account = newAccount,
                    amount = amount,
                    type = KasEntryType.PENJUALAN,
                    note = noteText,
                    orderId = orderId,
                    transferGroupId = groupId,
                    createdAtMillis = nowMillis,
                    businessDate = actionBusinessDate
                )
            )
            dirtyDates += actionBusinessDate
        }

        for (d in dirtyDates) {
            insertSyncStateIfAbsent(d)
            markSyncStateDirtyInternal(d)
        }
        return true
    }

    @Query("DELETE FROM cart_lines")
    suspend fun clearCartInternal()

    @Transaction
    suspend fun placeOrderFromCart(
        businessDayKey: String,
        createdAtMillis: Long,
        paymentMethod: String,
        totalAmount: Long,
        cashReceived: Long,
        changeAmount: Long,
        linesWithVariants: List<PendingOrderLine>,
        recordKasEntry: Boolean = false,
        orderPromos: List<OrderPromoEntity> = emptyList()
    ): Pair<Long, Int> {
        val nextNum = getNextOrderNumber(businessDayKey)
        val orderId = insertOrder(
            OrderEntity(
                orderNumber = nextNum,
                businessDayKey = businessDayKey,
                createdAtMillis = createdAtMillis,
                paymentMethod = paymentMethod,
                totalAmount = totalAmount,
                cashReceived = cashReceived,
                changeAmount = changeAmount,
                isCompleted = false,
                completedAtMillis = null,
                isVoided = false
            )
        )
        val orderLabel = "Penjualan #${nextNum.toString().padStart(3, '0')}"
        val kasAccount = KasAccount.fromPaymentMethod(paymentMethod)

        insertOrderPayment(
            OrderPaymentEntity(
                orderId = orderId,
                method = kasAccount,
                amount = totalAmount,
                type = OrderPaymentType.BAYAR,
                tendered = if (kasAccount == KasAccount.CASH) cashReceived else null,
                createdAtMillis = createdAtMillis
            )
        )

        if (recordKasEntry && totalAmount > 0L) {
            insertKasEntry(
                KasEntryEntity(
                    account = kasAccount,
                    amount = totalAmount,
                    type = KasEntryType.PENJUALAN,
                    note = orderLabel,
                    orderId = orderId,
                    createdAtMillis = createdAtMillis,
                    businessDate = businessDayKey
                )
            )
        }

        for (pending in linesWithVariants) {
            val lineId = insertOrderLine(pending.line.copy(id = 0, orderId = orderId))
            if (pending.variants.isNotEmpty()) {
                insertOrderLineVariants(pending.variants.map { it.copy(id = 0, orderLineId = lineId) })
            }
            for ((ingredientId, qtyUsedMilli) in pending.stockUsageMilli) {
                if (qtyUsedMilli > 0L) {
                    insertStockMovement(
                        StockMovementEntity(
                            ingredientId = ingredientId,
                            qtyMilli = -qtyUsedMilli,
                            type = MovementType.JUAL,
                            orderId = orderId,
                            orderLineId = lineId,
                            totalPrice = null,
                            note = orderLabel,
                            businessDate = businessDayKey,
                            createdAtMillis = createdAtMillis
                        )
                    )
                    adjustIngredientStock(ingredientId, -qtyUsedMilli)
                }
            }
        }
        if (orderPromos.isNotEmpty()) {
            insertOrderPromos(orderPromos.map { it.copy(id = 0L, orderId = orderId) })
        }
        clearCartInternal()
        insertSyncStateIfAbsent(businessDayKey)
        markSyncStateDirtyInternal(businessDayKey)
        return orderId to nextNum
    }
}

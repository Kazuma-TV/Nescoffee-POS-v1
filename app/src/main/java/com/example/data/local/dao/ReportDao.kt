package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class OrderTotalsRow(
    val transactionCount: Int,
    val totalOmzet: Long,
    val tunaiTotal: Long,
    val qrisTotal: Long,
    val grossSales: Long = totalOmzet,
    val promoDiscount: Long = 0L
)

data class CupsTotalRow(
    val totalCups: Int
)

data class MenuSalesRow(
    val menuItemId: Long,
    val itemName: String,
    val cupsSold: Int,
    val omzet: Long,
    val coveredOmzet: Long,
    val totalHpp: Long,
    val missingHppCups: Int,
    val freeUnits: Int = 0,
    val discountAmount: Long = 0L
)

data class PromoSalesRow(
    val promoId: Long?,
    val promoName: String,
    val applications: Int,
    val freeUnits: Int,
    val discountAmount: Long
)

data class HppSummaryRow(
    val coveredOmzet: Long,
    val totalHpp: Long,
    val coveredCups: Int,
    val missingHppCups: Int
)

data class StockPurchaseTotalRow(
    val totalPurchaseRupiah: Long
)

data class IngredientUsageRow(
    val ingredientId: Long,
    val ingredientName: String,
    val unitLabel: String,
    val netUsedMilli: Long,
    val boughtQtyMilli: Long,
    val boughtTotalPrice: Long
)

data class VariantSalesRow(
    val menuItemId: Long,
    val groupName: String,
    val optionName: String,
    val cupsSold: Int
)

data class TimeBucketCupsRow(
    val bucketKey: String,
    val cupsSold: Int
)

data class TimeBucketValueRow(
    val bucketKey: String,
    val value: Long
)

@Dao
interface ReportDao {

    @Query(
        """
        SELECT 
            COUNT(*) AS transactionCount,
            COALESCE(SUM(o.totalAmount), 0) AS totalOmzet,
            COALESCE((
                SELECT SUM(op.amount)
                FROM order_payments op
                INNER JOIN orders o2 ON o2.id = op.orderId
                WHERE o2.isVoided = 0
                  AND o2.createdAtMillis >= :startMillis
                  AND o2.createdAtMillis < :endMillis
                  AND op.method = 'CASH'
            ), 0) AS tunaiTotal,
            COALESCE((
                SELECT SUM(op.amount)
                FROM order_payments op
                INNER JOIN orders o2 ON o2.id = op.orderId
                WHERE o2.isVoided = 0
                  AND o2.createdAtMillis >= :startMillis
                  AND o2.createdAtMillis < :endMillis
                  AND op.method = 'QRIS'
            ), 0) AS qrisTotal,
            COALESCE((
                SELECT SUM(ol.lineTotalSnapshot + ol.discountAmount)
                FROM order_lines ol
                INNER JOIN orders o3 ON o3.id = ol.orderId
                WHERE o3.isVoided = 0
                  AND o3.createdAtMillis >= :startMillis
                  AND o3.createdAtMillis < :endMillis
            ), 0) AS grossSales,
            COALESCE((
                SELECT SUM(ol.discountAmount)
                FROM order_lines ol
                INNER JOIN orders o4 ON o4.id = ol.orderId
                WHERE o4.isVoided = 0
                  AND o4.createdAtMillis >= :startMillis
                  AND o4.createdAtMillis < :endMillis
            ), 0) AS promoDiscount
        FROM orders o
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        """
    )
    fun observeOrderTotals(startMillis: Long, endMillis: Long): Flow<OrderTotalsRow>

    @Query(
        """
        SELECT 
            COUNT(*) AS transactionCount,
            COALESCE(SUM(o.totalAmount), 0) AS totalOmzet,
            COALESCE((
                SELECT SUM(op.amount)
                FROM order_payments op
                INNER JOIN orders o2 ON o2.id = op.orderId
                WHERE o2.isVoided = 0
                  AND o2.createdAtMillis >= :startMillis
                  AND o2.createdAtMillis < :endMillis
                  AND op.method = 'CASH'
            ), 0) AS tunaiTotal,
            COALESCE((
                SELECT SUM(op.amount)
                FROM order_payments op
                INNER JOIN orders o2 ON o2.id = op.orderId
                WHERE o2.isVoided = 0
                  AND o2.createdAtMillis >= :startMillis
                  AND o2.createdAtMillis < :endMillis
                  AND op.method = 'QRIS'
            ), 0) AS qrisTotal,
            COALESCE((
                SELECT SUM(ol.lineTotalSnapshot + ol.discountAmount)
                FROM order_lines ol
                INNER JOIN orders o3 ON o3.id = ol.orderId
                WHERE o3.isVoided = 0
                  AND o3.createdAtMillis >= :startMillis
                  AND o3.createdAtMillis < :endMillis
            ), 0) AS grossSales,
            COALESCE((
                SELECT SUM(ol.discountAmount)
                FROM order_lines ol
                INNER JOIN orders o4 ON o4.id = ol.orderId
                WHERE o4.isVoided = 0
                  AND o4.createdAtMillis >= :startMillis
                  AND o4.createdAtMillis < :endMillis
            ), 0) AS promoDiscount
        FROM orders o
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        """
    )
    suspend fun getOrderTotalsOnce(startMillis: Long, endMillis: Long): OrderTotalsRow

    @Query(
        """
        SELECT COALESCE(SUM(ol.quantity), 0) AS totalCups
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        """
    )
    fun observeTotalCups(startMillis: Long, endMillis: Long): Flow<CupsTotalRow>

    @Query(
        """
        SELECT
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NOT NULL THEN ol.lineTotalSnapshot ELSE 0 END), 0) AS coveredOmzet,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NOT NULL THEN (ol.quantity * ol.unitCogs) ELSE 0 END), 0) AS totalHpp,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NOT NULL THEN ol.quantity ELSE 0 END), 0) AS coveredCups,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NULL THEN ol.quantity ELSE 0 END), 0) AS missingHppCups
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        """
    )
    fun observeHppSummary(startMillis: Long, endMillis: Long): Flow<HppSummaryRow>

    @Query(
        """
        SELECT
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NOT NULL THEN ol.lineTotalSnapshot ELSE 0 END), 0) AS coveredOmzet,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NOT NULL THEN (ol.quantity * ol.unitCogs) ELSE 0 END), 0) AS totalHpp,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NOT NULL THEN ol.quantity ELSE 0 END), 0) AS coveredCups,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NULL THEN ol.quantity ELSE 0 END), 0) AS missingHppCups
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        """
    )
    suspend fun getHppSummaryOnce(startMillis: Long, endMillis: Long): HppSummaryRow

    @Query("SELECT COALESCE(SUM(amount), 0) FROM expenses WHERE createdAtMillis >= :startMillis AND createdAtMillis < :endMillis")
    suspend fun getTotalExpenseInPeriodOnce(startMillis: Long, endMillis: Long): Long

    @Query(
        """
        SELECT COALESCE(SUM(totalPrice), 0) AS totalPurchaseRupiah
        FROM stock_movements
        WHERE type = 'BELI' AND createdAtMillis >= :startMillis AND createdAtMillis < :endMillis
        """
    )
    fun observeStockPurchaseTotal(startMillis: Long, endMillis: Long): Flow<StockPurchaseTotalRow>

    @Query(
        """
        SELECT
            sm.ingredientId AS ingredientId,
            i.name AS ingredientName,
            i.unitLabel AS unitLabel,
            COALESCE(SUM(CASE WHEN sm.type IN ('JUAL', 'EDIT', 'VOID') THEN -sm.qtyMilli ELSE 0 END), 0) AS netUsedMilli,
            COALESCE(SUM(CASE WHEN sm.type = 'BELI' THEN sm.qtyMilli ELSE 0 END), 0) AS boughtQtyMilli,
            COALESCE(SUM(CASE WHEN sm.type = 'BELI' THEN COALESCE(sm.totalPrice, 0) ELSE 0 END), 0) AS boughtTotalPrice
        FROM stock_movements sm
        INNER JOIN ingredients i ON i.id = sm.ingredientId
        WHERE sm.createdAtMillis >= :startMillis AND sm.createdAtMillis < :endMillis
        GROUP BY sm.ingredientId, i.name, i.unitLabel
        HAVING netUsedMilli != 0 OR boughtQtyMilli != 0
        ORDER BY netUsedMilli DESC, boughtQtyMilli DESC, i.name ASC
        """
    )
    fun observeIngredientUsage(startMillis: Long, endMillis: Long): Flow<List<IngredientUsageRow>>

    @Query(
        """
        SELECT 
            ol.menuItemId AS menuItemId,
            COALESCE(
                (
                    SELECT ol2.itemNameSnapshot
                    FROM order_lines ol2
                    INNER JOIN orders o2 ON o2.id = ol2.orderId
                    WHERE o2.isVoided = 0
                      AND o2.createdAtMillis >= :startMillis
                      AND o2.createdAtMillis < :endMillis
                      AND ol2.menuItemId = ol.menuItemId
                    ORDER BY o2.createdAtMillis DESC, ol2.id DESC
                    LIMIT 1
                ),
                MAX(ol.itemNameSnapshot)
            ) AS itemName,
            COALESCE(SUM(ol.quantity), 0) AS cupsSold,
            COALESCE(SUM(ol.lineTotalSnapshot), 0) AS omzet,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NOT NULL THEN ol.lineTotalSnapshot ELSE 0 END), 0) AS coveredOmzet,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NOT NULL THEN (ol.quantity * ol.unitCogs) ELSE 0 END), 0) AS totalHpp,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NULL THEN ol.quantity ELSE 0 END), 0) AS missingHppCups,
            COALESCE(SUM(ol.freeUnits), 0) AS freeUnits,
            COALESCE(SUM(ol.discountAmount), 0) AS discountAmount
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY ol.menuItemId
        """
    )
    fun observeMenuSales(startMillis: Long, endMillis: Long): Flow<List<MenuSalesRow>>

    @Query(
        """
        SELECT
            op.promoId AS promoId,
            op.promoNameSnapshot AS promoName,
            COALESCE(SUM(op.applications), 0) AS applications,
            COALESCE(SUM(op.freeUnits), 0) AS freeUnits,
            COALESCE(SUM(op.discountAmount), 0) AS discountAmount
        FROM order_promos op
        INNER JOIN orders o ON o.id = op.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY op.promoId, op.promoNameSnapshot
        ORDER BY discountAmount DESC, promoName ASC
        """
    )
    fun observePromoSales(startMillis: Long, endMillis: Long): Flow<List<PromoSalesRow>>

    @Query(
        """
        SELECT 
            ol.menuItemId AS menuItemId,
            olv.groupNameSnapshot AS groupName,
            olv.optionNameSnapshot AS optionName,
            COALESCE(SUM(ol.quantity), 0) AS cupsSold
        FROM order_line_variants olv
        INNER JOIN order_lines ol ON ol.id = olv.orderLineId
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY ol.menuItemId, olv.groupNameSnapshot, olv.optionNameSnapshot
        ORDER BY cupsSold DESC, olv.optionNameSnapshot ASC
        """
    )
    fun observeVariantSales(startMillis: Long, endMillis: Long): Flow<List<VariantSalesRow>>

    @Query(
        """
        SELECT 
            strftime('%Y-%m-%d', (o.createdAtMillis + :tzOffsetMillis - :cutoffMillis) / 1000, 'unixepoch') AS bucketKey,
            COALESCE(SUM(ol.quantity), 0) AS cupsSold
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY bucketKey
        ORDER BY bucketKey ASC
        """
    )
    fun observeCupsPerBusinessDay(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long,
        cutoffMillis: Long
    ): Flow<List<TimeBucketCupsRow>>

    @Query(
        """
        SELECT 
            strftime('%Y-%m', (o.createdAtMillis + :tzOffsetMillis - :cutoffMillis) / 1000, 'unixepoch') AS bucketKey,
            COALESCE(SUM(ol.quantity), 0) AS cupsSold
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY bucketKey
        ORDER BY bucketKey ASC
        """
    )
    fun observeCupsPerBusinessMonth(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long,
        cutoffMillis: Long
    ): Flow<List<TimeBucketCupsRow>>

    @Query(
        """
        SELECT 
            strftime('%H', (o.createdAtMillis + :tzOffsetMillis) / 1000, 'unixepoch') AS bucketKey,
            COALESCE(SUM(ol.quantity), 0) AS cupsSold
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY bucketKey
        ORDER BY bucketKey ASC
        """
    )
    fun observeCupsPerHour(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long
    ): Flow<List<TimeBucketCupsRow>>

    @Query(
        """
        SELECT 
            strftime('%Y-%m-%d', (o.createdAtMillis + :tzOffsetMillis - :cutoffMillis) / 1000, 'unixepoch') AS bucketKey,
            COALESCE(SUM(ol.lineTotalSnapshot), 0) AS value
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY bucketKey
        ORDER BY bucketKey ASC
        """
    )
    fun observeOmzetPerBusinessDay(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long,
        cutoffMillis: Long
    ): Flow<List<TimeBucketValueRow>>

    @Query(
        """
        SELECT 
            strftime('%Y-%m', (o.createdAtMillis + :tzOffsetMillis - :cutoffMillis) / 1000, 'unixepoch') AS bucketKey,
            COALESCE(SUM(ol.lineTotalSnapshot), 0) AS value
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY bucketKey
        ORDER BY bucketKey ASC
        """
    )
    fun observeOmzetPerBusinessMonth(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long,
        cutoffMillis: Long
    ): Flow<List<TimeBucketValueRow>>

    @Query(
        """
        SELECT 
            strftime('%H', (o.createdAtMillis + :tzOffsetMillis) / 1000, 'unixepoch') AS bucketKey,
            COALESCE(SUM(ol.lineTotalSnapshot), 0) AS value
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY bucketKey
        ORDER BY bucketKey ASC
        """
    )
    fun observeOmzetPerHour(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long
    ): Flow<List<TimeBucketValueRow>>

    @Query(
        """
        SELECT 
            strftime('%Y-%m-%d', (o.createdAtMillis + :tzOffsetMillis - :cutoffMillis) / 1000, 'unixepoch') AS bucketKey,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NOT NULL THEN (ol.lineTotalSnapshot - (ol.quantity * ol.unitCogs)) ELSE 0 END), 0) AS value
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY bucketKey
        ORDER BY bucketKey ASC
        """
    )
    fun observeProfitPerBusinessDay(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long,
        cutoffMillis: Long
    ): Flow<List<TimeBucketValueRow>>

    @Query(
        """
        SELECT 
            strftime('%Y-%m', (o.createdAtMillis + :tzOffsetMillis - :cutoffMillis) / 1000, 'unixepoch') AS bucketKey,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NOT NULL THEN (ol.lineTotalSnapshot - (ol.quantity * ol.unitCogs)) ELSE 0 END), 0) AS value
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY bucketKey
        ORDER BY bucketKey ASC
        """
    )
    fun observeProfitPerBusinessMonth(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long,
        cutoffMillis: Long
    ): Flow<List<TimeBucketValueRow>>

    @Query(
        """
        SELECT 
            strftime('%H', (o.createdAtMillis + :tzOffsetMillis) / 1000, 'unixepoch') AS bucketKey,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NOT NULL THEN (ol.lineTotalSnapshot - (ol.quantity * ol.unitCogs)) ELSE 0 END), 0) AS value
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY bucketKey
        ORDER BY bucketKey ASC
        """
    )
    fun observeProfitPerHour(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long
    ): Flow<List<TimeBucketValueRow>>

    @Query(
        """
        SELECT COALESCE(SUM(ol.quantity), 0) AS totalCups
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        """
    )
    suspend fun getTotalCupsOnce(startMillis: Long, endMillis: Long): CupsTotalRow

    @Query(
        """
        SELECT 
            ol.menuItemId AS menuItemId,
            COALESCE(
                (
                    SELECT ol2.itemNameSnapshot
                    FROM order_lines ol2
                    INNER JOIN orders o2 ON o2.id = ol2.orderId
                    WHERE o2.isVoided = 0
                      AND o2.createdAtMillis >= :startMillis
                      AND o2.createdAtMillis < :endMillis
                      AND ol2.menuItemId = ol.menuItemId
                    ORDER BY o2.createdAtMillis DESC, ol2.id DESC
                    LIMIT 1
                ),
                MAX(ol.itemNameSnapshot)
            ) AS itemName,
            COALESCE(SUM(ol.quantity), 0) AS cupsSold,
            COALESCE(SUM(ol.lineTotalSnapshot), 0) AS omzet,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NOT NULL THEN ol.lineTotalSnapshot ELSE 0 END), 0) AS coveredOmzet,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NOT NULL THEN (ol.quantity * ol.unitCogs) ELSE 0 END), 0) AS totalHpp,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NULL THEN ol.quantity ELSE 0 END), 0) AS missingHppCups,
            COALESCE(SUM(ol.freeUnits), 0) AS freeUnits,
            COALESCE(SUM(ol.discountAmount), 0) AS discountAmount
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY ol.menuItemId
        """
    )
    suspend fun getMenuSalesOnce(startMillis: Long, endMillis: Long): List<MenuSalesRow>

    @Query(
        """
        SELECT
            op.promoId AS promoId,
            op.promoNameSnapshot AS promoName,
            COALESCE(SUM(op.applications), 0) AS applications,
            COALESCE(SUM(op.freeUnits), 0) AS freeUnits,
            COALESCE(SUM(op.discountAmount), 0) AS discountAmount
        FROM order_promos op
        INNER JOIN orders o ON o.id = op.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY op.promoId, op.promoNameSnapshot
        ORDER BY discountAmount DESC, promoName ASC
        """
    )
    suspend fun getPromoSalesOnce(startMillis: Long, endMillis: Long): List<PromoSalesRow>

    @Query(
        """
        SELECT COALESCE(SUM(CASE WHEN ol.unitCogs IS NOT NULL AND ol.freeUnits > 0 THEN (ol.freeUnits * ol.unitCogs) ELSE 0 END), 0)
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        """
    )
    suspend fun getFreeCupsHppOnce(startMillis: Long, endMillis: Long): Long

    @Query(
        """
        SELECT 
            strftime('%Y-%m-%d', (o.createdAtMillis + :tzOffsetMillis - :cutoffMillis) / 1000, 'unixepoch') AS bucketKey,
            COALESCE(SUM(ol.lineTotalSnapshot), 0) AS value
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY bucketKey
        ORDER BY bucketKey ASC
        """
    )
    suspend fun getOmzetPerBusinessDayOnce(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long,
        cutoffMillis: Long
    ): List<TimeBucketValueRow>

    @Query(
        """
        SELECT 
            strftime('%Y-%m-%d', (o.createdAtMillis + :tzOffsetMillis - :cutoffMillis) / 1000, 'unixepoch') AS bucketKey,
            COALESCE(SUM(ol.quantity), 0) AS cupsSold
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY bucketKey
        ORDER BY bucketKey ASC
        """
    )
    suspend fun getCupsPerBusinessDayOnce(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long,
        cutoffMillis: Long
    ): List<TimeBucketCupsRow>

    @Query(
        """
        SELECT 
            strftime('%Y-%m-%d', (o.createdAtMillis + :tzOffsetMillis - :cutoffMillis) / 1000, 'unixepoch') AS bucketKey,
            COALESCE(SUM(CASE WHEN ol.unitCogs IS NOT NULL THEN (ol.lineTotalSnapshot - (ol.quantity * ol.unitCogs)) ELSE 0 END), 0) AS value
        FROM order_lines ol
        INNER JOIN orders o ON o.id = ol.orderId
        WHERE o.isVoided = 0 AND o.createdAtMillis >= :startMillis AND o.createdAtMillis < :endMillis
        GROUP BY bucketKey
        ORDER BY bucketKey ASC
        """
    )
    suspend fun getProfitPerBusinessDayOnce(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long,
        cutoffMillis: Long
    ): List<TimeBucketValueRow>

    @Query(
        """
        SELECT
            sm.ingredientId AS ingredientId,
            i.name AS ingredientName,
            i.unitLabel AS unitLabel,
            COALESCE(SUM(CASE WHEN sm.type IN ('JUAL', 'EDIT', 'VOID') THEN -sm.qtyMilli ELSE 0 END), 0) AS netUsedMilli,
            COALESCE(SUM(CASE WHEN sm.type = 'BELI' THEN sm.qtyMilli ELSE 0 END), 0) AS boughtQtyMilli,
            COALESCE(SUM(CASE WHEN sm.type = 'BELI' THEN COALESCE(sm.totalPrice, 0) ELSE 0 END), 0) AS boughtTotalPrice,
            COALESCE(SUM(CASE WHEN sm.type IN ('TERBUANG', 'KOREKSI') THEN sm.qtyMilli ELSE 0 END), 0) AS wasteOrCorrectionMilli
        FROM stock_movements sm
        INNER JOIN ingredients i ON i.id = sm.ingredientId
        WHERE sm.createdAtMillis >= :startMillis AND sm.createdAtMillis < :endMillis
        GROUP BY sm.ingredientId, i.name, i.unitLabel
        HAVING netUsedMilli != 0 OR boughtQtyMilli != 0 OR wasteOrCorrectionMilli != 0
        ORDER BY i.name ASC
        """
    )
    suspend fun getMonthlyStockSummaryOnce(startMillis: Long, endMillis: Long): List<MonthlyStockSummaryRow>

    @Query("SELECT COUNT(DISTINCT businessDayKey) FROM orders WHERE isVoided = 0 AND createdAtMillis >= :startMillis AND createdAtMillis < :endMillis")
    suspend fun countOpenDaysInMillisRangeOnce(startMillis: Long, endMillis: Long): Int

    @Query("SELECT COUNT(*) FROM orders WHERE isVoided = 1 AND createdAtMillis >= :startMillis AND createdAtMillis < :endMillis")
    suspend fun countVoidedOrdersInPeriodOnce(startMillis: Long, endMillis: Long): Int

    @Query("SELECT COUNT(*) FROM orders WHERE isVoided = 0 AND editCount > 0 AND createdAtMillis >= :startMillis AND createdAtMillis < :endMillis")
    suspend fun countEditedOrdersInPeriodOnce(startMillis: Long, endMillis: Long): Int
}

data class MonthlyStockSummaryRow(
    val ingredientId: Long,
    val ingredientName: String,
    val unitLabel: String,
    val netUsedMilli: Long,
    val boughtQtyMilli: Long,
    val boughtTotalPrice: Long,
    val wasteOrCorrectionMilli: Long
)

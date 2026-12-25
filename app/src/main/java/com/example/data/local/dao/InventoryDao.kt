package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.example.data.local.entity.DefaultCupIngredientEntity
import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.RecipeLineEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.VariantOptionIngredientEntity
import kotlinx.coroutines.flow.Flow

data class StockRecomputeDiff(
    val ingredientId: Long,
    val name: String,
    val unitLabel: String,
    val cachedBeforeMilli: Long,
    val recomputedMilli: Long
)

@Dao
interface InventoryDao {

    // --- Ingredients ---
    @Query("SELECT * FROM ingredients WHERE archived = 0 ORDER BY name COLLATE NOCASE ASC, id ASC")
    fun observeActiveIngredients(): Flow<List<IngredientEntity>>

    @Query("SELECT * FROM ingredients ORDER BY archived ASC, name COLLATE NOCASE ASC, id ASC")
    fun observeAllIngredients(): Flow<List<IngredientEntity>>

    @Query("SELECT * FROM ingredients ORDER BY id ASC")
    suspend fun getAllIngredientsOnce(): List<IngredientEntity>

    @Query("SELECT * FROM ingredients WHERE id = :id LIMIT 1")
    suspend fun getIngredientById(id: Long): IngredientEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertIngredient(ingredient: IngredientEntity): Long

    @Update
    suspend fun updateIngredient(ingredient: IngredientEntity)

    @Query("UPDATE ingredients SET archived = :archived WHERE id = :id")
    suspend fun setIngredientArchived(id: Long, archived: Boolean)

    @Query("UPDATE ingredients SET stockQtyMilli = stockQtyMilli + :deltaMilli WHERE id = :ingredientId")
    suspend fun adjustIngredientStock(ingredientId: Long, deltaMilli: Long)

    @Query("UPDATE ingredients SET stockQtyMilli = :newStockMilli WHERE id = :ingredientId")
    suspend fun setIngredientStock(ingredientId: Long, newStockMilli: Long)

    @Query("UPDATE ingredients SET unitCostX100 = :unitCostX100, costUpdatedAt = :costUpdatedAt, costSource = :costSource WHERE id = :ingredientId")
    suspend fun updateIngredientCost(
        ingredientId: Long,
        unitCostX100: Long?,
        costUpdatedAt: Long?,
        costSource: String?
    )

    @Query("UPDATE ingredients SET priceUpdateOverride = :override WHERE id = :ingredientId")
    suspend fun updateIngredientPriceOverride(ingredientId: Long, override: String?)

    @Query("SELECT COUNT(*) FROM recipe_lines WHERE ingredientId = :ingredientId")
    suspend fun countRecipeRefs(ingredientId: Long): Int

    @Query("SELECT COUNT(*) FROM variant_option_ingredients WHERE ingredientId = :ingredientId")
    suspend fun countVariantRefs(ingredientId: Long): Int

    @Query("SELECT COUNT(*) FROM stock_movements WHERE ingredientId = :ingredientId")
    suspend fun countMovementRefs(ingredientId: Long): Int

    @Query("DELETE FROM default_cup_ingredients WHERE ingredientId = :ingredientId")
    suspend fun deleteDefaultCupRef(ingredientId: Long)

    @Query("DELETE FROM ingredients WHERE id = :ingredientId")
    suspend fun deleteIngredientById(ingredientId: Long)

    @Transaction
    suspend fun deleteOrArchiveIngredient(ingredientId: Long): Boolean {
        val hasRefs = countRecipeRefs(ingredientId) > 0 ||
            countVariantRefs(ingredientId) > 0 ||
            countMovementRefs(ingredientId) > 0
        return if (hasRefs) {
            setIngredientArchived(ingredientId, true)
            false
        } else {
            deleteDefaultCupRef(ingredientId)
            deleteIngredientById(ingredientId)
            true
        }
    }

    // --- Recipe Lines ---
    @Query("SELECT * FROM recipe_lines ORDER BY menuItemId ASC, ingredientId ASC")
    fun observeAllRecipeLines(): Flow<List<RecipeLineEntity>>

    @Query("SELECT * FROM recipe_lines ORDER BY menuItemId ASC, ingredientId ASC")
    suspend fun getAllRecipeLinesOnce(): List<RecipeLineEntity>

    @Query("SELECT * FROM recipe_lines WHERE menuItemId = :menuItemId")
    suspend fun getRecipeLinesForMenu(menuItemId: Long): List<RecipeLineEntity>

    @Query("DELETE FROM recipe_lines WHERE menuItemId = :menuItemId")
    suspend fun clearRecipeLinesForMenu(menuItemId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecipeLines(lines: List<RecipeLineEntity>)

    @Transaction
    suspend fun replaceRecipeLinesForMenu(menuItemId: Long, lines: List<RecipeLineEntity>) {
        clearRecipeLinesForMenu(menuItemId)
        val filtered = lines.filter { it.qtyMilli > 0L }.map { it.copy(menuItemId = menuItemId) }
        if (filtered.isNotEmpty()) {
            insertRecipeLines(filtered)
        }
    }

    // --- Default Cup Ingredients ---
    @Query("SELECT * FROM default_cup_ingredients ORDER BY ingredientId ASC")
    fun observeDefaultCupIngredients(): Flow<List<DefaultCupIngredientEntity>>

    @Query("SELECT * FROM default_cup_ingredients ORDER BY ingredientId ASC")
    suspend fun getDefaultCupIngredientsOnce(): List<DefaultCupIngredientEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDefaultCupIngredient(item: DefaultCupIngredientEntity)

    @Query("DELETE FROM default_cup_ingredients WHERE ingredientId = :ingredientId")
    suspend fun removeDefaultCupIngredient(ingredientId: Long)

    // --- Variant Option Ingredients ---
    @Query("SELECT * FROM variant_option_ingredients ORDER BY variantOptionId ASC, ingredientId ASC")
    fun observeAllVariantOptionIngredients(): Flow<List<VariantOptionIngredientEntity>>

    @Query("SELECT * FROM variant_option_ingredients ORDER BY variantOptionId ASC, ingredientId ASC")
    suspend fun getAllVariantOptionIngredientsOnce(): List<VariantOptionIngredientEntity>

    @Query("DELETE FROM variant_option_ingredients WHERE variantOptionId = :variantOptionId")
    suspend fun clearVariantOptionIngredients(variantOptionId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertVariantOptionIngredients(items: List<VariantOptionIngredientEntity>)

    @Transaction
    suspend fun replaceVariantOptionIngredients(
        variantOptionId: Long,
        items: List<VariantOptionIngredientEntity>
    ) {
        clearVariantOptionIngredients(variantOptionId)
        val filtered = items.filter { it.deltaQtyMilli != 0L }
            .map { it.copy(variantOptionId = variantOptionId) }
        if (filtered.isNotEmpty()) {
            insertVariantOptionIngredients(filtered)
        }
    }

    // --- Stock Movements & Sync ---
    @Query("SELECT * FROM stock_movements WHERE ingredientId = :ingredientId ORDER BY createdAtMillis DESC, id DESC")
    fun observeMovementsForIngredient(ingredientId: Long): Flow<List<StockMovementEntity>>

    @Query("SELECT * FROM stock_movements WHERE ingredientId = :ingredientId AND type = :type ORDER BY createdAtMillis DESC, id DESC")
    fun observeMovementsForIngredientByType(ingredientId: Long, type: String): Flow<List<StockMovementEntity>>

    @Query(
        """
        SELECT * FROM stock_movements
        WHERE ingredientId = :ingredientId AND type = 'BELI' AND qtyMilli > 0 AND totalPrice IS NOT NULL AND totalPrice > 0
        ORDER BY createdAtMillis DESC, id DESC
        LIMIT :limit
        """
    )
    suspend fun getRecentPricedPurchases(ingredientId: Long, limit: Int = 3): List<StockMovementEntity>

    @Query("SELECT * FROM stock_movements WHERE businessDate = :businessDate ORDER BY createdAtMillis ASC, id ASC")
    suspend fun getMovementsForBusinessDay(businessDate: String): List<StockMovementEntity>

    @Query("SELECT COALESCE(SUM(qtyMilli), 0) FROM stock_movements WHERE ingredientId = :ingredientId")
    suspend fun sumMovementsForIngredient(ingredientId: Long): Long

    @Query("SELECT COUNT(DISTINCT businessDayKey) FROM orders WHERE isVoided = 0 AND businessDayKey >= :startDay AND businessDayKey <= :endDay")
    fun observeDistinctOpenDays(startDay: String, endDay: String): Flow<Int>

    @Query("SELECT COUNT(DISTINCT businessDayKey) FROM orders WHERE isVoided = 0 AND businessDayKey >= :startDay AND businessDayKey <= :endDay")
    suspend fun countDistinctOpenDays(startDay: String, endDay: String): Int

    @Query("SELECT * FROM stock_movements WHERE type IN ('JUAL', 'EDIT', 'VOID') AND businessDate >= :startDay AND businessDate <= :endDay")
    fun observeSaleVoidMovementsInRange(startDay: String, endDay: String): Flow<List<StockMovementEntity>>

    @Query("SELECT * FROM stock_movements WHERE type IN ('JUAL', 'EDIT', 'VOID') AND businessDate >= :startDay AND businessDate <= :endDay")
    suspend fun getSaleVoidMovementsInRange(startDay: String, endDay: String): List<StockMovementEntity>

    @Insert
    suspend fun insertMovement(movement: StockMovementEntity): Long

    @Query("INSERT OR IGNORE INTO sync_state (businessDate, dirty, lastAckedAt) VALUES (:businessDate, 1, NULL)")
    suspend fun insertSyncStateIfAbsent(businessDate: String)

    @Query("UPDATE sync_state SET dirty = 1 WHERE businessDate = :businessDate")
    suspend fun markSyncStateDirtyInternal(businessDate: String)

    @Insert
    suspend fun insertKasEntry(entry: com.example.data.local.entity.KasEntryEntity): Long

    @Transaction
    suspend fun recordMovementAndAdjustStock(
        movement: StockMovementEntity,
        recordKasEntry: Boolean = false,
        kasNote: String? = null
    ): Long {
        val id = insertMovement(movement)
        adjustIngredientStock(movement.ingredientId, movement.qtyMilli)
        if (recordKasEntry &&
            movement.type == com.example.data.local.entity.MovementType.BELI &&
            movement.totalPrice != null &&
            movement.totalPrice > 0L &&
            movement.paidFrom != null
        ) {
            insertKasEntry(
                com.example.data.local.entity.KasEntryEntity(
                    account = movement.paidFrom,
                    amount = -movement.totalPrice,
                    type = com.example.data.local.entity.KasEntryType.BELANJA_BAHAN,
                    note = kasNote?.takeIf { it.isNotBlank() } ?: movement.note.ifBlank { "Belanja bahan" },
                    stockMovementId = id,
                    createdAtMillis = movement.createdAtMillis,
                    businessDate = movement.businessDate
                )
            )
        }
        insertSyncStateIfAbsent(movement.businessDate)
        markSyncStateDirtyInternal(movement.businessDate)
        return id
    }

    @Transaction
    suspend fun recomputeAllStocksFromMovements(): List<StockRecomputeDiff> {
        val ingredients = getAllIngredientsOnce()
        val diffs = mutableListOf<StockRecomputeDiff>()
        for (ing in ingredients) {
            val expected = sumMovementsForIngredient(ing.id)
            if (ing.stockQtyMilli != expected) {
                diffs += StockRecomputeDiff(
                    ingredientId = ing.id,
                    name = ing.name,
                    unitLabel = ing.unitLabel,
                    cachedBeforeMilli = ing.stockQtyMilli,
                    recomputedMilli = expected
                )
                setIngredientStock(ing.id, expected)
            }
        }
        return diffs
    }
}

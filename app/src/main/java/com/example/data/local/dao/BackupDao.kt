package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.DailyCloseEntity
import com.example.data.local.entity.DayOpenEntity
import com.example.data.local.entity.DefaultCupIngredientEntity
import com.example.data.local.entity.EmployeeEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.KasEntryEditEntity
import com.example.data.local.entity.KasEntryEntity
import com.example.data.local.entity.MenuItemEntity
import com.example.data.local.entity.MenuItemVariantGroupCrossRef
import com.example.data.local.entity.OrderEditEntity
import com.example.data.local.entity.OrderEntity
import com.example.data.local.entity.OrderLineEntity
import com.example.data.local.entity.OrderLineVariantEntity
import com.example.data.local.entity.OrderPaymentEntity
import com.example.data.local.entity.OrderPromoEntity
import com.example.data.local.entity.PayrollAdjustmentEntity
import com.example.data.local.entity.PayrollPayoutEntity
import com.example.data.local.entity.PromoEntity
import com.example.data.local.entity.PromoGroupEntity
import com.example.data.local.entity.PromoGroupItemEntity
import com.example.data.local.entity.RecipeLineEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.SyncStateEntity
import com.example.data.local.entity.VariantGroupEntity
import com.example.data.local.entity.VariantOptionEntity
import com.example.data.local.entity.VariantOptionIngredientEntity

data class FullDatabaseSnapshot(
    val categories: List<CategoryEntity>,
    val menuItems: List<MenuItemEntity>,
    val variantGroups: List<VariantGroupEntity>,
    val variantOptions: List<VariantOptionEntity>,
    val menuItemVariantGroups: List<MenuItemVariantGroupCrossRef>,
    val orders: List<OrderEntity>,
    val orderLines: List<OrderLineEntity>,
    val orderLineVariants: List<OrderLineVariantEntity>,
    val expenses: List<ExpenseEntity>,
    val dailyCloses: List<DailyCloseEntity>,
    val ingredients: List<IngredientEntity> = emptyList(),
    val recipeLines: List<RecipeLineEntity> = emptyList(),
    val defaultCupIngredients: List<DefaultCupIngredientEntity> = emptyList(),
    val variantOptionIngredients: List<VariantOptionIngredientEntity> = emptyList(),
    val stockMovements: List<StockMovementEntity> = emptyList(),
    val orderPayments: List<OrderPaymentEntity> = emptyList(),
    val orderEdits: List<OrderEditEntity> = emptyList(),
    val kasEntries: List<KasEntryEntity> = emptyList(),
    val kasEntryEdits: List<KasEntryEditEntity> = emptyList(),
    val employees: List<EmployeeEntity> = emptyList(),
    val payrollPayouts: List<PayrollPayoutEntity> = emptyList(),
    val payrollAdjustments: List<PayrollAdjustmentEntity> = emptyList(),
    val promoGroups: List<PromoGroupEntity> = emptyList(),
    val promoGroupItems: List<PromoGroupItemEntity> = emptyList(),
    val promos: List<PromoEntity> = emptyList(),
    val orderPromos: List<OrderPromoEntity> = emptyList(),
    val dayOpens: List<DayOpenEntity> = emptyList()
)

@Dao
interface BackupDao {

    @Query("SELECT COUNT(*) FROM orders")
    suspend fun countOrders(): Int

    @Query("SELECT COUNT(*) FROM expenses")
    suspend fun countExpenses(): Int

    @Query("SELECT COUNT(*) FROM daily_closes")
    suspend fun countDailyCloses(): Int

    @Query("SELECT COUNT(*) FROM stock_movements")
    suspend fun countStockMovements(): Int

    @Query("SELECT COUNT(*) FROM kas_entries")
    suspend fun countKasEntries(): Int

    @Query("SELECT COUNT(*) FROM payroll_payouts")
    suspend fun countPayrollPayouts(): Int

    @Transaction
    suspend fun hasAnyTransactionHistory(): Boolean {
        return countOrders() > 0 ||
            countExpenses() > 0 ||
            countDailyCloses() > 0 ||
            countStockMovements() > 0 ||
            countKasEntries() > 0 ||
            countPayrollPayouts() > 0
    }

    @Query("SELECT * FROM categories ORDER BY id ASC")
    suspend fun allCategories(): List<CategoryEntity>

    @Query("SELECT * FROM menu_items ORDER BY id ASC")
    suspend fun allMenuItems(): List<MenuItemEntity>

    @Query("SELECT * FROM variant_groups ORDER BY id ASC")
    suspend fun allVariantGroups(): List<VariantGroupEntity>

    @Query("SELECT * FROM variant_options ORDER BY id ASC")
    suspend fun allVariantOptions(): List<VariantOptionEntity>

    @Query("SELECT * FROM menu_item_variant_groups ORDER BY menuItemId ASC, sortOrder ASC")
    suspend fun allCrossRefs(): List<MenuItemVariantGroupCrossRef>

    @Query("SELECT * FROM orders ORDER BY id ASC")
    suspend fun allOrders(): List<OrderEntity>

    @Query("SELECT * FROM order_lines ORDER BY id ASC")
    suspend fun allOrderLines(): List<OrderLineEntity>

    @Query("SELECT * FROM order_line_variants ORDER BY id ASC")
    suspend fun allOrderLineVariants(): List<OrderLineVariantEntity>

    @Query("SELECT * FROM expenses ORDER BY id ASC")
    suspend fun allExpenses(): List<ExpenseEntity>

    @Query("SELECT * FROM daily_closes ORDER BY id ASC")
    suspend fun allDailyCloses(): List<DailyCloseEntity>

    @Query("SELECT * FROM ingredients ORDER BY id ASC")
    suspend fun allIngredients(): List<IngredientEntity>

    @Query("SELECT * FROM recipe_lines ORDER BY menuItemId ASC, ingredientId ASC")
    suspend fun allRecipeLines(): List<RecipeLineEntity>

    @Query("SELECT * FROM default_cup_ingredients ORDER BY ingredientId ASC")
    suspend fun allDefaultCupIngredients(): List<DefaultCupIngredientEntity>

    @Query("SELECT * FROM variant_option_ingredients ORDER BY variantOptionId ASC, ingredientId ASC")
    suspend fun allVariantOptionIngredients(): List<VariantOptionIngredientEntity>

    @Query("SELECT * FROM stock_movements ORDER BY id ASC")
    suspend fun allStockMovements(): List<StockMovementEntity>

    @Query("SELECT * FROM order_payments ORDER BY id ASC")
    suspend fun allOrderPayments(): List<OrderPaymentEntity>

    @Query("SELECT * FROM order_edits ORDER BY id ASC")
    suspend fun allOrderEdits(): List<OrderEditEntity>

    @Query("SELECT * FROM kas_entries ORDER BY id ASC")
    suspend fun allKasEntries(): List<KasEntryEntity>

    @Query("SELECT * FROM kas_entry_edits ORDER BY id ASC")
    suspend fun allKasEntryEdits(): List<KasEntryEditEntity>

    @Query("SELECT * FROM employees ORDER BY id ASC")
    suspend fun allEmployees(): List<EmployeeEntity>

    @Query("SELECT * FROM payroll_payouts ORDER BY id ASC")
    suspend fun allPayrollPayouts(): List<PayrollPayoutEntity>

    @Query("SELECT * FROM payroll_adjustments ORDER BY id ASC")
    suspend fun allPayrollAdjustments(): List<PayrollAdjustmentEntity>

    @Query("SELECT * FROM promo_groups ORDER BY id ASC")
    suspend fun allPromoGroups(): List<PromoGroupEntity>

    @Query("SELECT * FROM promo_group_items ORDER BY promoGroupId ASC, menuItemId ASC")
    suspend fun allPromoGroupItems(): List<PromoGroupItemEntity>

    @Query("SELECT * FROM promos ORDER BY id ASC")
    suspend fun allPromos(): List<PromoEntity>

    @Query("SELECT * FROM order_promos ORDER BY id ASC")
    suspend fun allOrderPromos(): List<OrderPromoEntity>

    @Query("SELECT * FROM day_open ORDER BY businessDate ASC")
    suspend fun allDayOpens(): List<DayOpenEntity>

    @Transaction
    suspend fun exportSnapshot(): FullDatabaseSnapshot {
        return FullDatabaseSnapshot(
            categories = allCategories(),
            menuItems = allMenuItems(),
            variantGroups = allVariantGroups(),
            variantOptions = allVariantOptions(),
            menuItemVariantGroups = allCrossRefs(),
            orders = allOrders(),
            orderLines = allOrderLines(),
            orderLineVariants = allOrderLineVariants(),
            expenses = allExpenses(),
            dailyCloses = allDailyCloses(),
            ingredients = allIngredients(),
            recipeLines = allRecipeLines(),
            defaultCupIngredients = allDefaultCupIngredients(),
            variantOptionIngredients = allVariantOptionIngredients(),
            stockMovements = allStockMovements(),
            orderPayments = allOrderPayments(),
            orderEdits = allOrderEdits(),
            kasEntries = allKasEntries(),
            kasEntryEdits = allKasEntryEdits(),
            employees = allEmployees(),
            payrollPayouts = allPayrollPayouts(),
            payrollAdjustments = allPayrollAdjustments(),
            promoGroups = allPromoGroups(),
            promoGroupItems = allPromoGroupItems(),
            promos = allPromos(),
            orderPromos = allOrderPromos(),
            dayOpens = allDayOpens()
        )
    }

    @Query("DELETE FROM cart_lines")
    suspend fun clearCartLines()

    @Query("DELETE FROM sync_state")
    suspend fun clearSyncStates()

    @Query("DELETE FROM payroll_adjustments")
    suspend fun clearPayrollAdjustments()

    @Query("DELETE FROM payroll_payouts")
    suspend fun clearPayrollPayouts()

    @Query("DELETE FROM employees")
    suspend fun clearEmployees()

    @Query("DELETE FROM kas_entry_edits")
    suspend fun clearKasEntryEdits()

    @Query("DELETE FROM kas_entries")
    suspend fun clearKasEntries()

    @Query("DELETE FROM order_edits")
    suspend fun clearOrderEdits()

    @Query("DELETE FROM order_payments")
    suspend fun clearOrderPayments()

    @Query("DELETE FROM stock_movements")
    suspend fun clearStockMovements()

    @Query("DELETE FROM order_line_variants")
    suspend fun clearOrderLineVariants()

    @Query("DELETE FROM order_lines")
    suspend fun clearOrderLines()

    @Query("DELETE FROM orders")
    suspend fun clearOrders()

    @Query("DELETE FROM expenses")
    suspend fun clearExpenses()

    @Query("DELETE FROM daily_closes")
    suspend fun clearDailyCloses()

    @Query("DELETE FROM variant_option_ingredients")
    suspend fun clearVariantOptionIngredients()

    @Query("DELETE FROM recipe_lines")
    suspend fun clearRecipeLines()

    @Query("DELETE FROM default_cup_ingredients")
    suspend fun clearDefaultCupIngredients()

    @Query("DELETE FROM ingredients")
    suspend fun clearIngredients()

    @Query("DELETE FROM menu_item_variant_groups")
    suspend fun clearCrossRefs()

    @Query("DELETE FROM variant_options")
    suspend fun clearVariantOptions()

    @Query("DELETE FROM variant_groups")
    suspend fun clearVariantGroups()

    @Query("DELETE FROM menu_items")
    suspend fun clearMenuItems()

    @Query("DELETE FROM categories")
    suspend fun clearCategories()

    @Query("DELETE FROM order_promos")
    suspend fun clearOrderPromos()

    @Query("DELETE FROM promos")
    suspend fun clearPromos()

    @Query("DELETE FROM promo_group_items")
    suspend fun clearPromoGroupItems()

    @Query("DELETE FROM promo_groups")
    suspend fun clearPromoGroups()

    @Query("DELETE FROM day_open")
    suspend fun clearDayOpens()

    @Insert
    suspend fun insertCategories(items: List<CategoryEntity>)

    @Insert
    suspend fun insertMenuItems(items: List<MenuItemEntity>)

    @Insert
    suspend fun insertVariantGroups(items: List<VariantGroupEntity>)

    @Insert
    suspend fun insertVariantOptions(items: List<VariantOptionEntity>)

    @Insert
    suspend fun insertCrossRefs(items: List<MenuItemVariantGroupCrossRef>)

    @Insert
    suspend fun insertOrders(items: List<OrderEntity>)

    @Insert
    suspend fun insertOrderLines(items: List<OrderLineEntity>)

    @Insert
    suspend fun insertOrderLineVariants(items: List<OrderLineVariantEntity>)

    @Insert
    suspend fun insertOrderPayments(items: List<OrderPaymentEntity>)

    @Insert
    suspend fun insertOrderEdits(items: List<OrderEditEntity>)

    @Insert
    suspend fun insertExpenses(items: List<ExpenseEntity>)

    @Insert
    suspend fun insertDailyCloses(items: List<DailyCloseEntity>)

    @Insert
    suspend fun insertIngredients(items: List<IngredientEntity>)

    @Insert
    suspend fun insertRecipeLines(items: List<RecipeLineEntity>)

    @Insert
    suspend fun insertDefaultCupIngredients(items: List<DefaultCupIngredientEntity>)

    @Insert
    suspend fun insertVariantOptionIngredients(items: List<VariantOptionIngredientEntity>)

    @Insert
    suspend fun insertStockMovements(items: List<StockMovementEntity>)

    @Insert
    suspend fun insertKasEntries(items: List<KasEntryEntity>)

    @Insert
    suspend fun insertKasEntryEdits(items: List<KasEntryEditEntity>)

    @Insert
    suspend fun insertEmployees(items: List<EmployeeEntity>)

    @Insert
    suspend fun insertPayrollPayouts(items: List<PayrollPayoutEntity>)

    @Insert
    suspend fun insertPayrollAdjustments(items: List<PayrollAdjustmentEntity>)

    @Insert
    suspend fun insertPromoGroups(items: List<PromoGroupEntity>)

    @Insert
    suspend fun insertPromoGroupItems(items: List<PromoGroupItemEntity>)

    @Insert
    suspend fun insertPromos(items: List<PromoEntity>)

    @Insert
    suspend fun insertOrderPromos(items: List<OrderPromoEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDayOpens(items: List<DayOpenEntity>)

    @Query(
        """
        UPDATE ingredients
        SET stockQtyMilli = COALESCE(
            (SELECT SUM(qtyMilli) FROM stock_movements WHERE ingredientId = ingredients.id),
            0
        )
        """
    )
    suspend fun recomputeIngredientStockFromMovements()

    @Query(
        """
        INSERT INTO order_payments (orderId, method, amount, type, tendered, createdAtMillis)
        SELECT id,
               CASE WHEN paymentMethod = 'QRIS' THEN 'QRIS' ELSE 'CASH' END,
               totalAmount,
               'BAYAR',
               CASE WHEN paymentMethod = 'QRIS' THEN NULL ELSE cashReceived END,
               createdAtMillis
        FROM orders
        WHERE id NOT IN (SELECT DISTINCT orderId FROM order_payments)
        """
    )
    suspend fun backfillMissingOrderPayments()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSyncStates(items: List<SyncStateEntity>)

    /**
     * Replaces all local data atomically inside a single Room transaction.
     * Any failure throws and rolls back the entire transaction so local data is never corrupted.
     */
    @Transaction
    suspend fun replaceAllData(
        snapshot: FullDatabaseSnapshot,
        restoredAckedAtMillis: Long? = null
    ) {
        clearCartLines()
        clearSyncStates()
        clearPayrollAdjustments()
        clearPayrollPayouts()
        clearEmployees()
        clearDayOpens()
        clearKasEntryEdits()
        clearKasEntries()
        clearOrderEdits()
        clearOrderPayments()
        clearOrderPromos()
        clearStockMovements()
        clearOrderLineVariants()
        clearOrderLines()
        clearOrders()
        clearExpenses()
        clearDailyCloses()
        clearVariantOptionIngredients()
        clearRecipeLines()
        clearDefaultCupIngredients()
        clearIngredients()
        clearPromos()
        clearPromoGroupItems()
        clearPromoGroups()
        clearCrossRefs()
        clearVariantOptions()
        clearVariantGroups()
        clearMenuItems()
        clearCategories()

        if (snapshot.categories.isNotEmpty()) insertCategories(snapshot.categories)
        if (snapshot.menuItems.isNotEmpty()) insertMenuItems(snapshot.menuItems)
        if (snapshot.variantGroups.isNotEmpty()) insertVariantGroups(snapshot.variantGroups)
        if (snapshot.variantOptions.isNotEmpty()) insertVariantOptions(snapshot.variantOptions)
        if (snapshot.menuItemVariantGroups.isNotEmpty()) insertCrossRefs(snapshot.menuItemVariantGroups)
        if (snapshot.promoGroups.isNotEmpty()) insertPromoGroups(snapshot.promoGroups)
        if (snapshot.promoGroupItems.isNotEmpty()) insertPromoGroupItems(snapshot.promoGroupItems)
        if (snapshot.promos.isNotEmpty()) insertPromos(snapshot.promos)
        if (snapshot.ingredients.isNotEmpty()) insertIngredients(snapshot.ingredients)
        if (snapshot.recipeLines.isNotEmpty()) insertRecipeLines(snapshot.recipeLines)
        if (snapshot.defaultCupIngredients.isNotEmpty()) insertDefaultCupIngredients(snapshot.defaultCupIngredients)
        if (snapshot.variantOptionIngredients.isNotEmpty()) insertVariantOptionIngredients(snapshot.variantOptionIngredients)
        if (snapshot.orders.isNotEmpty()) insertOrders(snapshot.orders)
        if (snapshot.orderLines.isNotEmpty()) insertOrderLines(snapshot.orderLines)
        if (snapshot.orderLineVariants.isNotEmpty()) insertOrderLineVariants(snapshot.orderLineVariants)
        if (snapshot.orderPromos.isNotEmpty()) insertOrderPromos(snapshot.orderPromos)
        if (snapshot.orderPayments.isNotEmpty()) insertOrderPayments(snapshot.orderPayments)
        if (snapshot.orders.isNotEmpty()) backfillMissingOrderPayments()
        if (snapshot.orderEdits.isNotEmpty()) insertOrderEdits(snapshot.orderEdits)
        if (snapshot.expenses.isNotEmpty()) insertExpenses(snapshot.expenses)
        if (snapshot.dailyCloses.isNotEmpty()) insertDailyCloses(snapshot.dailyCloses)
        if (snapshot.stockMovements.isNotEmpty()) insertStockMovements(snapshot.stockMovements)
        if (snapshot.ingredients.isNotEmpty()) recomputeIngredientStockFromMovements()
        if (snapshot.kasEntries.isNotEmpty()) insertKasEntries(snapshot.kasEntries)
        if (snapshot.kasEntryEdits.isNotEmpty()) insertKasEntryEdits(snapshot.kasEntryEdits)
        if (snapshot.dayOpens.isNotEmpty()) insertDayOpens(snapshot.dayOpens)
        if (snapshot.employees.isNotEmpty()) insertEmployees(snapshot.employees)
        if (snapshot.payrollPayouts.isNotEmpty()) insertPayrollPayouts(snapshot.payrollPayouts)
        if (snapshot.payrollAdjustments.isNotEmpty()) insertPayrollAdjustments(snapshot.payrollAdjustments)

        val dayKeys = (snapshot.orders.map { it.businessDayKey } +
            snapshot.expenses.map { it.businessDayKey } +
            snapshot.dailyCloses.map { it.businessDayKey } +
            snapshot.stockMovements.map { it.businessDate } +
            snapshot.kasEntries.map { it.businessDate } +
            snapshot.dayOpens.map { it.businessDate } +
            snapshot.payrollPayouts.map { it.businessDate }).toSortedSet()

        if (dayKeys.isNotEmpty()) {
            val states = dayKeys.map { dayKey ->
                SyncStateEntity(
                    businessDate = dayKey,
                    dirty = restoredAckedAtMillis == null,
                    lastAckedAt = restoredAckedAtMillis
                )
            }
            insertSyncStates(states)
        }
    }
}

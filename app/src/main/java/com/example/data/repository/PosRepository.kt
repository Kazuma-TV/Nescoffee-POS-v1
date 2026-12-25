package com.example.data.repository

import com.example.data.local.AppDatabase
import com.example.data.local.ComputedOrderEditPlan
import com.example.data.local.DailyProfitSnapshot
import com.example.data.local.EditableOrderLine
import com.example.data.local.OrderEditCalculator
import com.example.data.local.PayrollAdjustmentDraft
import com.example.data.local.PayrollCalculator
import com.example.data.local.ProfitCalculator
import com.example.data.local.SettingsRepository
import com.example.data.local.StockAndHppCalculator
import com.example.data.local.dao.AccountBalanceRow
import com.example.data.local.dao.CupsTotalRow
import com.example.data.local.dao.EmployeePaidTotalRow
import com.example.data.local.dao.FullDatabaseSnapshot
import com.example.data.local.dao.HppSummaryRow
import com.example.data.local.dao.IngredientUsageRow
import com.example.data.local.dao.KasConsistencyIssue
import com.example.data.local.dao.MenuSalesRow
import com.example.data.local.dao.OrderTotalsRow
import com.example.data.local.dao.PendingOrderLine
import com.example.data.local.dao.PromoSalesRow
import com.example.data.local.dao.StockPurchaseTotalRow
import com.example.data.local.dao.StockRecomputeDiff
import com.example.data.local.dao.TimeBucketCupsRow
import com.example.data.local.dao.TimeBucketValueRow
import com.example.data.local.dao.VariantSalesRow
import com.example.data.local.entity.CartLineEntity
import com.example.data.local.entity.CartLineVariantEntity
import com.example.data.local.entity.CartLineWithVariants
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.DailyCloseEntity
import com.example.data.local.entity.DefaultCupIngredientEntity
import com.example.data.local.entity.EmployeeEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.KasAccount
import com.example.data.local.entity.KasEntryEditEntity
import com.example.data.local.entity.KasEntryEntity
import com.example.data.local.entity.KasEntryType
import com.example.data.local.entity.MenuItemEntity
import com.example.data.local.entity.MenuItemVariantGroupCrossRef
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.MovementType
import com.example.data.local.entity.OrderEditEntity
import com.example.data.local.entity.OrderLineEntity
import com.example.data.local.entity.OrderLineVariantEntity
import com.example.data.local.entity.OrderPaymentEntity
import com.example.data.local.entity.OrderWithLines
import com.example.data.local.entity.PaymentMethod
import com.example.data.local.entity.PayrollAdjustmentEntity
import com.example.data.local.entity.PayrollPayoutEntity
import com.example.data.local.entity.PayrollPayoutWithAdjustments
import com.example.data.local.entity.PayrollStatus
import com.example.data.local.entity.RecipeLineEntity
import com.example.data.local.entity.SelectionType
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.VariantGroupEntity
import com.example.data.local.entity.VariantGroupWithOptions
import com.example.data.local.entity.VariantOptionEntity
import com.example.data.local.entity.VariantOptionIngredientEntity
import com.example.util.BusinessCalendar
import kotlinx.coroutines.flow.Flow

data class CheckoutResult(
    val orderId: Long,
    val orderNumber: Int,
    val lowStockWarnings: List<IngredientEntity> = emptyList()
)

class PosRepository(
    private val db: AppDatabase,
    private val settingsRepository: SettingsRepository
) {
    private val menuDao = db.menuDao()
    private val cartDao = db.cartDao()
    private val orderDao = db.orderDao()
    private val reportDao = db.reportDao()
    private val expenseDao = db.expenseDao()
    private val dailyCloseDao = db.dailyCloseDao()
    private val backupDao = db.backupDao()
    private val syncStateDao = db.syncStateDao()
    private val inventoryDao = db.inventoryDao()
    private val kasDao = db.kasDao()
    private val payrollDao = db.payrollDao()

    // --- Menu & Variants ---
    fun observeVisibleCategories(): Flow<List<CategoryEntity>> = menuDao.observeVisibleCategories()
    fun observeAllCategories(): Flow<List<CategoryEntity>> = menuDao.observeAllCategories()
    fun observeVisibleMenuItems(): Flow<List<MenuItemWithVariantGroups>> = menuDao.observeVisibleMenuItemsWithVariants()
    fun observeAllMenuItems(): Flow<List<MenuItemWithVariantGroups>> = menuDao.observeAllMenuItemsWithVariants()
    fun observeVariantGroups(): Flow<List<VariantGroupWithOptions>> = menuDao.observeVariantGroupsWithOptions()
    fun observeCrossRefs(): Flow<List<MenuItemVariantGroupCrossRef>> = menuDao.observeAllCrossRefs()

    suspend fun saveCategory(category: CategoryEntity): Long = menuDao.insertCategory(category)
    suspend fun updateCategory(category: CategoryEntity) = menuDao.updateCategory(category)
    suspend fun updateCategoriesOrder(categories: List<CategoryEntity>) {
        menuDao.updateCategories(categories.mapIndexed { idx, c -> c.copy(sortOrder = idx) })
    }
    suspend fun deleteCategoryIfEmpty(categoryId: Long): Boolean {
        if (menuDao.countItemsInCategory(categoryId) > 0) return false
        menuDao.deleteCategoryById(categoryId)
        return true
    }

    suspend fun saveMenuItem(
        item: MenuItemEntity,
        variantGroupIds: List<Long>,
        recipeLines: List<RecipeLineEntity>? = null
    ): Long {
        val id = if (item.id == 0L) {
            menuDao.insertMenuItem(item)
        } else {
            menuDao.updateMenuItem(item)
            item.id
        }
        menuDao.replaceMenuItemVariantGroups(id, variantGroupIds)
        if (recipeLines != null) {
            inventoryDao.replaceRecipeLinesForMenu(id, recipeLines)
        }
        return id
    }

    suspend fun updateMenuItemHidden(item: MenuItemEntity, hidden: Boolean) {
        menuDao.updateMenuItem(item.copy(isHidden = hidden))
    }

    suspend fun updateMenuItemsOrder(items: List<MenuItemEntity>) {
        menuDao.updateMenuItems(items.mapIndexed { idx, item -> item.copy(sortOrder = idx) })
    }

    suspend fun deleteMenuItem(itemId: Long) {
        menuDao.deleteMenuItemById(itemId)
    }

    suspend fun saveVariantGroup(group: VariantGroupEntity): Long {
        return if (group.id == 0L) {
            menuDao.insertVariantGroup(group)
        } else {
            menuDao.updateVariantGroup(group)
            group.id
        }
    }

    suspend fun deleteVariantGroup(groupId: Long) = menuDao.deleteVariantGroupById(groupId)

    suspend fun saveVariantOption(
        option: VariantOptionEntity,
        isSingleSelect: Boolean,
        ingredientDeltas: List<VariantOptionIngredientEntity>? = null
    ): Long {
        val id = if (option.id == 0L) {
            menuDao.insertVariantOption(option)
        } else {
            menuDao.updateVariantOption(option)
            option.id
        }
        if (isSingleSelect && option.isDefault) {
            menuDao.setSingleDefaultOption(option.groupId, id)
        }
        if (ingredientDeltas != null) {
            inventoryDao.replaceVariantOptionIngredients(id, ingredientDeltas)
        }
        return id
    }

    suspend fun setSingleDefaultOption(groupId: Long, optionId: Long) {
        menuDao.setSingleDefaultOption(groupId, optionId)
    }

    suspend fun deleteVariantOption(optionId: Long) = menuDao.deleteVariantOptionById(optionId)

    // --- Inventory, Recipes, Default Cup & Stock Movements ---
    fun observeActiveIngredients(): Flow<List<IngredientEntity>> = inventoryDao.observeActiveIngredients()
    fun observeAllIngredients(): Flow<List<IngredientEntity>> = inventoryDao.observeAllIngredients()
    fun observeAllRecipeLines(): Flow<List<RecipeLineEntity>> = inventoryDao.observeAllRecipeLines()
    fun observeDefaultCupIngredients(): Flow<List<DefaultCupIngredientEntity>> =
        inventoryDao.observeDefaultCupIngredients()
    fun observeAllVariantOptionIngredients(): Flow<List<VariantOptionIngredientEntity>> =
        inventoryDao.observeAllVariantOptionIngredients()

    fun observeMovementsForIngredient(ingredientId: Long, typeFilter: String? = null): Flow<List<StockMovementEntity>> {
        return if (typeFilter == null) {
            inventoryDao.observeMovementsForIngredient(ingredientId)
        } else {
            inventoryDao.observeMovementsForIngredientByType(ingredientId, typeFilter)
        }
    }

    fun observeDistinctOpenDays(startDay: String, endDay: String): Flow<Int> =
        inventoryDao.observeDistinctOpenDays(startDay, endDay)

    suspend fun countDistinctOpenDays(startDay: String, endDay: String): Int =
        inventoryDao.countDistinctOpenDays(startDay, endDay)

    fun observeSaleVoidMovementsInRange(startDay: String, endDay: String): Flow<List<StockMovementEntity>> =
        inventoryDao.observeSaleVoidMovementsInRange(startDay, endDay)

    suspend fun getSaleVoidMovementsInRange(startDay: String, endDay: String): List<StockMovementEntity> =
        inventoryDao.getSaleVoidMovementsInRange(startDay, endDay)

    suspend fun saveIngredient(ingredient: IngredientEntity): Long {
        return if (ingredient.id == 0L) {
            inventoryDao.insertIngredient(ingredient)
        } else {
            inventoryDao.updateIngredient(ingredient)
            ingredient.id
        }
    }

    suspend fun deleteOrArchiveIngredient(ingredientId: Long): Boolean =
        inventoryDao.deleteOrArchiveIngredient(ingredientId)

    suspend fun unarchiveIngredient(ingredientId: Long) =
        inventoryDao.setIngredientArchived(ingredientId, false)

    suspend fun upsertDefaultCupIngredient(ingredientId: Long, qtyMilli: Long) {
        if (qtyMilli <= 0L) {
            inventoryDao.removeDefaultCupIngredient(ingredientId)
        } else {
            inventoryDao.upsertDefaultCupIngredient(DefaultCupIngredientEntity(ingredientId, qtyMilli))
        }
    }

    suspend fun removeDefaultCupIngredient(ingredientId: Long) =
        inventoryDao.removeDefaultCupIngredient(ingredientId)

    suspend fun recordStockPurchase(
        ingredientId: Long,
        addedQtyMilli: Long,
        totalPriceRupiah: Long?,
        note: String = "",
        paidFrom: String = KasAccount.CASH,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (addedQtyMilli <= 0L) return
        val settings = settingsRepository.getSnapshot()
        val dayKey = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)
        val shouldRecordKas = settings.kasEnabled &&
            (settings.kasStartAtMillis != null) &&
            totalPriceRupiah != null &&
            totalPriceRupiah > 0L
        val ingName = inventoryDao.getIngredientById(ingredientId)?.name ?: "Bahan"
        val cleanNote = note.trim()
        inventoryDao.recordMovementAndAdjustStock(
            movement = StockMovementEntity(
                ingredientId = ingredientId,
                qtyMilli = addedQtyMilli,
                type = MovementType.BELI,
                totalPrice = totalPriceRupiah,
                note = cleanNote,
                businessDate = dayKey,
                createdAtMillis = nowMillis,
                paidFrom = if (totalPriceRupiah != null && totalPriceRupiah > 0L) paidFrom else null
            ),
            recordKasEntry = shouldRecordKas,
            kasNote = if (cleanNote.isNotEmpty()) "Beli $ingName · $cleanNote" else "Beli $ingName"
        )
    }

    suspend fun evaluatePriceUpdateAfterPurchase(
        ingredientId: Long
    ): com.example.data.stock.PriceUpdateDecision {
        val settings = settingsRepository.getSnapshot()
        if (!settings.stockEnabled) return com.example.data.stock.PriceUpdateDecision.None
        val ingredient = inventoryDao.getIngredientById(ingredientId)
            ?: return com.example.data.stock.PriceUpdateDecision.None
        val recentPurchases = inventoryDao.getRecentPricedPurchases(ingredientId, limit = 3)
        val candidate = com.example.data.stock.IngredientPriceUpdater.computeCandidateUnitCostX100(
            costBasis = settings.costBasis,
            pricedBeliPurchasesDesc = recentPurchases
        ) ?: return com.example.data.stock.PriceUpdateDecision.None

        val affectedMenus = if (settings.hppEnabled) {
            val allIngredients = inventoryDao.getAllIngredientsOnce().associateBy { it.id }
            val menus = menuDao.getAllMenuItemsWithVariantsOnce()
            val recipes = inventoryDao.getAllRecipeLinesOnce()
            val defaultCups = inventoryDao.getDefaultCupIngredientsOnce()
            val varIngs = inventoryDao.getAllVariantOptionIngredientsOnce()
            com.example.data.stock.IngredientPriceUpdater.computeAffectedMenus(
                ingredientId = ingredientId,
                newUnitCostX100 = candidate,
                menus = menus,
                ingredientsById = allIngredients,
                recipeLines = recipes,
                defaultCupIngredients = defaultCups,
                variantOptionIngredients = varIngs
            )
        } else {
            emptyList()
        }

        return com.example.data.stock.IngredientPriceUpdater.evaluateDecision(
            ingredient = ingredient,
            candidateUnitCostX100 = candidate,
            settings = settings,
            affectedMenus = affectedMenus
        )
    }

    suspend fun updateIngredientCostFromPurchase(
        ingredientId: Long,
        newUnitCostX100: Long,
        alwaysAutoOverride: Boolean? = null,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        inventoryDao.updateIngredientCost(
            ingredientId = ingredientId,
            unitCostX100 = newUnitCostX100,
            costUpdatedAt = nowMillis,
            costSource = com.example.data.local.entity.IngredientCostSource.PEMBELIAN
        )
        if (alwaysAutoOverride == true) {
            inventoryDao.updateIngredientPriceOverride(
                ingredientId = ingredientId,
                override = com.example.data.local.entity.PriceUpdateMode.OTOMATIS
            )
        }
    }

    suspend fun restoreIngredientCost(
        ingredientId: Long,
        previousUnitCostX100: Long?,
        previousCostUpdatedAt: Long?,
        previousCostSource: String?
    ) {
        inventoryDao.updateIngredientCost(
            ingredientId = ingredientId,
            unitCostX100 = previousUnitCostX100,
            costUpdatedAt = previousCostUpdatedAt,
            costSource = previousCostSource
        )
    }

    suspend fun setIngredientPriceOverride(ingredientId: Long, override: String?) {
        val safe = override?.takeIf { it in com.example.data.local.entity.PriceUpdateMode.ALL }
        inventoryDao.updateIngredientPriceOverride(ingredientId, safe)
    }

    suspend fun recordInitialStock(
        ingredientId: Long,
        qtyMilli: Long,
        note: String = "Stok awal",
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val settings = settingsRepository.getSnapshot()
        val dayKey = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)
        inventoryDao.recordMovementAndAdjustStock(
            StockMovementEntity(
                ingredientId = ingredientId,
                qtyMilli = qtyMilli,
                type = MovementType.STOK_AWAL,
                note = note.trim(),
                businessDate = dayKey,
                createdAtMillis = nowMillis
            )
        )
    }

    suspend fun recordStockCorrection(
        ingredientId: Long,
        countedActualMilli: Long,
        note: String = "",
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val current = inventoryDao.getIngredientById(ingredientId) ?: return false
        val diff = countedActualMilli - current.stockQtyMilli
        if (diff == 0L) return false
        val settings = settingsRepository.getSnapshot()
        val dayKey = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)
        inventoryDao.recordMovementAndAdjustStock(
            StockMovementEntity(
                ingredientId = ingredientId,
                qtyMilli = diff,
                type = MovementType.KOREKSI,
                note = note.trim().ifEmpty { "Koreksi stok fisik" },
                businessDate = dayKey,
                createdAtMillis = nowMillis
            )
        )
        return true
    }

    suspend fun recordStockWaste(
        ingredientId: Long,
        wastedQtyMilli: Long,
        note: String = "",
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (wastedQtyMilli <= 0L) return
        val settings = settingsRepository.getSnapshot()
        val dayKey = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)
        inventoryDao.recordMovementAndAdjustStock(
            StockMovementEntity(
                ingredientId = ingredientId,
                qtyMilli = -wastedQtyMilli,
                type = MovementType.TERBUANG,
                note = note.trim().ifEmpty { "Terbuang / rusak" },
                businessDate = dayKey,
                createdAtMillis = nowMillis
            )
        )
    }

    suspend fun recomputeStockFromMovements(): List<StockRecomputeDiff> =
        inventoryDao.recomputeAllStocksFromMovements()

    // --- Cart ---
    fun observeCartLines(): Flow<List<CartLineWithVariants>> = cartDao.observeCartLines()

    suspend fun addMenuItemWithDefaults(itemWithGroups: MenuItemWithVariantGroups) {
        val defaultVariants = buildDefaultVariants(itemWithGroups.variantGroups)
        val signature = buildVariantSignature(defaultVariants)
        cartDao.addOrIncrementLine(
            menuItemId = itemWithGroups.item.id,
            itemName = itemWithGroups.item.name,
            basePrice = itemWithGroups.item.price,
            quantity = 1,
            variantSignature = signature,
            variants = defaultVariants
        )
    }

    /**
     * Additive helper for quick variant selection (long-press on menu tile in new Kasir UI).
     * Does not change existing signatures or behavior.
     */
    suspend fun addMenuItemWithSelectedVariants(
        itemWithGroups: MenuItemWithVariantGroups,
        selectedOptionsByGroupId: Map<Long, List<VariantOptionEntity>>
    ) {
        val chosen = mutableListOf<CartLineVariantEntity>()
        itemWithGroups.variantGroups.sortedBy { it.group.sortOrder }.forEach { groupWithOptions ->
            val picked = selectedOptionsByGroupId[groupWithOptions.group.id].orEmpty()
            picked.forEach { option ->
                chosen.add(
                    CartLineVariantEntity(
                        cartLineId = 0,
                        variantGroupId = groupWithOptions.group.id,
                        variantOptionId = option.id,
                        groupName = groupWithOptions.group.name,
                        optionName = option.name,
                        priceDelta = option.priceDelta
                    )
                )
            }
        }
        val signature = buildVariantSignature(chosen)
        cartDao.addOrIncrementLine(
            menuItemId = itemWithGroups.item.id,
            itemName = itemWithGroups.item.name,
            basePrice = itemWithGroups.item.price,
            quantity = 1,
            variantSignature = signature,
            variants = chosen
        )
    }

    suspend fun updateCartQuantity(cartLine: CartLineWithVariants, newQty: Int) {
        if (newQty <= 0) {
            cartDao.deleteCartLine(cartLine.line.id)
        } else {
            cartDao.updateQuantity(cartLine.line.id, newQty)
        }
    }

    suspend fun removeCartLine(cartLineId: Long) {
        cartDao.deleteCartLine(cartLineId)
    }

    suspend fun restoreCartLine(cartLine: CartLineWithVariants) {
        cartDao.restoreCartLine(cartLine.line, cartLine.variants)
    }

    suspend fun selectVariantOptionForCartLine(
        cartLine: CartLineWithVariants,
        groupWithOptions: VariantGroupWithOptions,
        option: VariantOptionEntity
    ) {
        val currentVariants = cartLine.variants.toMutableList()
        if (groupWithOptions.group.selectionType == SelectionType.SINGLE) {
            currentVariants.removeAll { it.variantGroupId == groupWithOptions.group.id }
            currentVariants.add(
                CartLineVariantEntity(
                    cartLineId = cartLine.line.id,
                    variantGroupId = groupWithOptions.group.id,
                    variantOptionId = option.id,
                    groupName = groupWithOptions.group.name,
                    optionName = option.name,
                    priceDelta = option.priceDelta
                )
            )
        } else {
            val existingIdx = currentVariants.indexOfFirst {
                it.variantGroupId == groupWithOptions.group.id && it.variantOptionId == option.id
            }
            if (existingIdx >= 0) {
                val countInGroup = currentVariants.count { it.variantGroupId == groupWithOptions.group.id }
                if (!groupWithOptions.group.isRequired || countInGroup > 1) {
                    currentVariants.removeAt(existingIdx)
                }
            } else {
                currentVariants.add(
                    CartLineVariantEntity(
                        cartLineId = cartLine.line.id,
                        variantGroupId = groupWithOptions.group.id,
                        variantOptionId = option.id,
                        groupName = groupWithOptions.group.name,
                        optionName = option.name,
                        priceDelta = option.priceDelta
                    )
                )
            }
        }
        val newSig = buildVariantSignature(currentVariants)
        cartDao.replaceVariantsOrMerge(
            cartLineId = cartLine.line.id,
            menuItemId = cartLine.line.menuItemId,
            newSignature = newSig,
            newVariants = currentVariants
        )
    }

    // --- Orders & Checkout ---
    fun observeActiveOrders(): Flow<List<OrderWithLines>> = orderDao.observeActiveOrders()
    fun observeOldestOrderMillis(): Flow<Long?> = orderDao.observeOldestOrderMillis()
    fun observeOrdersInPeriod(startMillis: Long, endMillis: Long): Flow<List<OrderWithLines>> =
        orderDao.observeOrdersInPeriod(startMillis, endMillis)

    suspend fun checkoutCart(
        paymentMethod: String,
        cashReceived: Long,
        nowMillis: Long = System.currentTimeMillis(),
        disabledPromoIds: Set<Long> = emptySet()
    ): Result<CheckoutResult> {
        val cartLines = cartDao.getCartLinesOnce()
        if (cartLines.isEmpty()) {
            return Result.failure(IllegalStateException("Keranjang kosong"))
        }
        val settings = settingsRepository.getSnapshot()
        val promoEval = if (settings.promoEnabled) {
            val promos = db.promoDao().getAllPromosOnce()
            val groups = db.promoDao().getPromoGroupsWithItemsOnce()
            val groupItems = groups.associate { g -> g.group.id to g.items.map { it.menuItemId }.toSet() }
            val inputs = cartLines.map { cl ->
                com.example.data.promo.PromoCartLineInput(
                    lineKey = cl.line.id.toString(),
                    menuItemId = cl.line.menuItemId,
                    itemName = cl.line.itemName,
                    unitPriceWithVariants = cl.unitPriceWithVariants,
                    quantity = cl.line.quantity
                )
            }
            com.example.data.promo.PromoEngine.evaluate(
                lines = inputs,
                promos = promos,
                groupItems = groupItems,
                nowMillis = nowMillis,
                cutoffHour = settings.cutoffHour,
                disabledPromoIds = disabledPromoIds
            )
        } else null

        val total = promoEval?.netTotal ?: cartLines.sumOf { it.lineTotal }
        val actualReceived = if (paymentMethod == PaymentMethod.QRIS) {
            total
        } else {
            cashReceived
        }
        if (actualReceived < total) {
            return Result.failure(IllegalArgumentException("Uang diterima kurang"))
        }
        val change = actualReceived - total
        val businessDayKey = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)

        val needStockOrHpp = settings.stockEnabled || settings.hppEnabled
        val menuItemsById = if (needStockOrHpp) {
            menuDao.getAllMenuItemsOnce().associateBy { it.id }
        } else emptyMap()
        val variantOptionsById = if (needStockOrHpp) {
            menuDao.getVariantGroupsWithOptionsOnce()
                .flatMap { it.options }
                .associateBy { it.id }
        } else emptyMap()
        val ingredientsById = if (needStockOrHpp) {
            inventoryDao.getAllIngredientsOnce().associateBy { it.id }
        } else emptyMap()
        val recipeLines = if (needStockOrHpp) inventoryDao.getAllRecipeLinesOnce() else emptyList()
        val defaultCupIngredients = if (needStockOrHpp) inventoryDao.getDefaultCupIngredientsOnce() else emptyList()
        val variantOptionIngredients = if (needStockOrHpp) inventoryDao.getAllVariantOptionIngredientsOnce() else emptyList()

        val affectedIngredientIds = linkedSetOf<Long>()
        val pendingLines = cartLines.map { cartLine ->
            val unitWithVariants = cartLine.unitPriceWithVariants
            val menuItem = menuItemsById[cartLine.line.menuItemId]
            val chosenOptionIds = cartLine.variants.map { it.variantOptionId }
            val chosenOptions = chosenOptionIds.mapNotNull { variantOptionsById[it] }

            val unitCogs = if (settings.hppEnabled && menuItem != null) {
                StockAndHppCalculator.computeUnitCogs(
                    menuItem = menuItem,
                    chosenOptions = chosenOptions,
                    ingredientsById = ingredientsById,
                    recipeLines = recipeLines,
                    defaultCupIngredients = defaultCupIngredients,
                    variantOptionIngredients = variantOptionIngredients
                )
            } else null

            val totalUsageMilli = if (settings.stockEnabled && menuItem != null) {
                val perCup = StockAndHppCalculator.computePerCupIngredientUsageMilli(
                    menuItem = menuItem,
                    chosenOptionIds = chosenOptionIds,
                    recipeLines = recipeLines,
                    defaultCupIngredients = defaultCupIngredients,
                    variantOptionIngredients = variantOptionIngredients
                )
                perCup.mapValues { (ingId, perCupMilli) ->
                    affectedIngredientIds.add(ingId)
                    perCupMilli * cartLine.line.quantity.toLong()
                }
            } else emptyMap()

            val promoLine = promoEval?.lineResults?.get(cartLine.line.id.toString())
            val grossLineTotal = unitWithVariants * cartLine.line.quantity
            val orderLine = OrderLineEntity(
                orderId = 0,
                menuItemId = cartLine.line.menuItemId,
                itemNameSnapshot = cartLine.line.itemName,
                unitPriceSnapshot = cartLine.line.basePrice,
                quantity = cartLine.line.quantity,
                lineTotalSnapshot = promoLine?.netAmount ?: grossLineTotal,
                unitCogs = unitCogs,
                discountAmount = promoLine?.discountAmount ?: 0L,
                freeUnits = promoLine?.freeUnits ?: 0,
                promoId = promoLine?.promoId,
                promoNameSnapshot = promoLine?.promoNameSnapshot
            )
            val orderVariants = cartLine.variants.map { cv ->
                OrderLineVariantEntity(
                    orderLineId = 0,
                    variantGroupId = cv.variantGroupId,
                    variantOptionId = cv.variantOptionId,
                    groupNameSnapshot = cv.groupName,
                    optionNameSnapshot = cv.optionName,
                    priceDeltaSnapshot = cv.priceDelta
                )
            }
            PendingOrderLine(
                line = orderLine,
                variants = orderVariants,
                stockUsageMilli = totalUsageMilli
            )
        }

        val orderPromos = promoEval?.appliedPromos?.map { ap ->
            com.example.data.local.entity.OrderPromoEntity(
                orderId = 0L,
                promoId = ap.promo.id,
                promoNameSnapshot = ap.promo.name,
                buyQtySnapshot = ap.promo.buyQty,
                freeQtySnapshot = ap.promo.freeQty,
                applications = ap.applications,
                freeUnits = ap.freeUnits,
                discountAmount = ap.discountAmount,
                createdAtMillis = nowMillis
            )
        } ?: emptyList()
        val recordKas = settings.kasEnabled && settings.kasStartAtMillis != null && nowMillis >= settings.kasStartAtMillis
        val (orderId, orderNumber) = orderDao.placeOrderFromCart(
            businessDayKey = businessDayKey,
            createdAtMillis = nowMillis,
            paymentMethod = paymentMethod,
            totalAmount = total,
            cashReceived = actualReceived,
            changeAmount = change,
            linesWithVariants = pendingLines,
            recordKasEntry = recordKas,
            orderPromos = orderPromos
        )

        val lowStockWarnings = if (settings.stockEnabled && affectedIngredientIds.isNotEmpty()) {
            val refreshed = inventoryDao.getAllIngredientsOnce().associateBy { it.id }
            affectedIngredientIds.mapNotNull { id ->
                val ing = refreshed[id] ?: return@mapNotNull null
                val min = ing.minStockMilli ?: return@mapNotNull null
                if (!ing.archived && ing.stockQtyMilli <= min) ing else null
            }
        } else {
            emptyList()
        }

        return Result.success(
            CheckoutResult(
                orderId = orderId,
                orderNumber = orderNumber,
                lowStockWarnings = lowStockWarnings
            )
        )
    }

    suspend fun setOrderCompleted(orderId: Long, completed: Boolean) {
        orderDao.setOrderCompleted(
            orderId = orderId,
            completed = completed,
            completedAtMillis = if (completed) System.currentTimeMillis() else null
        )
    }

    suspend fun voidOrder(orderId: Long, reason: String?, nowMillis: Long = System.currentTimeMillis()) {
        val settings = settingsRepository.getSnapshot()
        val actionBusinessDate = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)
        orderDao.voidOrder(
            orderId = orderId,
            voidedAtMillis = nowMillis,
            actionBusinessDate = actionBusinessDate,
            reason = reason?.trim()?.ifEmpty { null }
        )
    }

    // --- Order Editing & Payment Method Change ---
    fun observeOrderWithLinesById(orderId: Long): Flow<OrderWithLines?> =
        orderDao.observeOrderWithLinesById(orderId)

    suspend fun getOrderWithLinesById(orderId: Long): OrderWithLines? =
        orderDao.getOrderWithLinesById(orderId)

    suspend fun getLatestNonVoidedOrderWithLines(): OrderWithLines? =
        orderDao.getAllOrdersWithLinesInPeriodOnce(0L, Long.MAX_VALUE)
            .lastOrNull { !it.order.isVoided }

    fun observePaymentsForOrder(orderId: Long): Flow<List<OrderPaymentEntity>> =
        kasDao.observePaymentsForOrder(orderId)

    fun observeEditsForOrder(orderId: Long): Flow<List<OrderEditEntity>> =
        kasDao.observeEditsForOrder(orderId)

    suspend fun buildOrderEditPlan(
        order: OrderWithLines,
        editedLines: List<EditableOrderLine>
    ): ComputedOrderEditPlan {
        val settings = settingsRepository.getSnapshot()
        val menuItemsById = menuDao.getAllMenuItemsOnce().associateBy { it.id }
        val variantOptionsById = menuDao.getVariantGroupsWithOptionsOnce()
            .flatMap { it.options }
            .associateBy { it.id }
        val ingredientsById = if (settings.stockEnabled || settings.hppEnabled) {
            inventoryDao.getAllIngredientsOnce().associateBy { it.id }
        } else emptyMap()
        val recipeLines = if (settings.stockEnabled || settings.hppEnabled) {
            inventoryDao.getAllRecipeLinesOnce()
        } else emptyList()
        val defaultCup = if (settings.stockEnabled || settings.hppEnabled) {
            inventoryDao.getDefaultCupIngredientsOnce()
        } else emptyList()
        val variantIngs = if (settings.stockEnabled || settings.hppEnabled) {
            inventoryDao.getAllVariantOptionIngredientsOnce()
        } else emptyList()

        val basePlan = OrderEditCalculator.buildEditPlan(
            orderId = order.order.id,
            originalLines = order.lines,
            editedLines = editedLines,
            stockEnabled = settings.stockEnabled,
            hppEnabled = settings.hppEnabled,
            menuItemsById = menuItemsById,
            variantOptionsById = variantOptionsById,
            ingredientsById = ingredientsById,
            recipeLines = recipeLines,
            defaultCupIngredients = defaultCup,
            variantOptionIngredients = variantIngs
        )

        if (!settings.promoEnabled) return basePlan

        val promos = db.promoDao().getAllPromosOnce()
        val groups = db.promoDao().getPromoGroupsWithItemsOnce()
        val groupItems = groups.associate { g -> g.group.id to g.items.map { it.menuItemId }.toSet() }
        val promoInputs = basePlan.newLines.mapIndexed { idx, (line, vars) ->
            com.example.data.promo.PromoCartLineInput(
                lineKey = idx.toString(),
                menuItemId = line.menuItemId,
                itemName = line.itemNameSnapshot,
                unitPriceWithVariants = line.unitPriceSnapshot + vars.sumOf { it.priceDeltaSnapshot },
                quantity = line.quantity
            )
        }
        val eval = com.example.data.promo.PromoEngine.evaluate(
            lines = promoInputs,
            promos = promos,
            groupItems = groupItems,
            nowMillis = order.order.createdAtMillis,
            cutoffHour = settings.cutoffHour
        )
        val promoLines = basePlan.newLines.mapIndexed { idx, (line, vars) ->
            val pl = eval.lineResults[idx.toString()]
            if (pl != null) {
                line.copy(
                    lineTotalSnapshot = pl.netAmount,
                    discountAmount = pl.discountAmount,
                    freeUnits = pl.freeUnits,
                    promoId = pl.promoId,
                    promoNameSnapshot = pl.promoNameSnapshot
                ) to vars
            } else {
                line to vars
            }
        }
        val orderPromos = eval.appliedPromos.map { ap ->
            com.example.data.local.entity.OrderPromoEntity(
                orderId = order.order.id,
                promoId = ap.promo.id,
                promoNameSnapshot = ap.promo.name,
                buyQtySnapshot = ap.promo.buyQty,
                freeQtySnapshot = ap.promo.freeQty,
                applications = ap.applications,
                freeUnits = ap.freeUnits,
                discountAmount = ap.discountAmount,
                createdAtMillis = System.currentTimeMillis()
            )
        }
        return basePlan.copy(
            totalAfter = eval.netTotal,
            diffAmount = eval.netTotal - basePlan.totalBefore,
            newLines = promoLines,
            promoDiscount = eval.totalDiscount,
            orderPromos = orderPromos
        )
    }

    suspend fun applyOrderEdit(
        order: OrderWithLines,
        plan: ComputedOrderEditPlan,
        note: String?,
        settlementAccount: String?,
        settlementTendered: Long?,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val settings = settingsRepository.getSnapshot()
        val actionBusinessDate = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)
        val hasDailyClose = dailyCloseDao.getDailyCloseForBusinessDay(order.order.businessDayKey) != null
        val recordKas = settings.kasEnabled && settings.kasStartAtMillis != null && nowMillis >= settings.kasStartAtMillis
        return orderDao.applyOrderEdit(
            orderId = order.order.id,
            newLines = plan.newLines,
            totalBefore = plan.totalBefore,
            totalAfter = plan.totalAfter,
            beforeJson = plan.beforeJson,
            afterJson = plan.afterJson,
            note = note,
            settlementAccount = settlementAccount,
            settlementTendered = settlementTendered,
            recordKasEntry = recordKas,
            stockDeltas = plan.stockDeltas,
            actionBusinessDate = actionBusinessDate,
            editedAtMillis = nowMillis,
            markDailyCloseEdited = hasDailyClose,
            orderPromos = plan.orderPromos
        )
    }

    suspend fun changeOrderPaymentMethod(
        orderId: Long,
        newMethod: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val settings = settingsRepository.getSnapshot()
        val actionBusinessDate = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)
        return orderDao.changeOrderPaymentMethod(
            orderId = orderId,
            newMethod = newMethod,
            actionBusinessDate = actionBusinessDate,
            nowMillis = nowMillis
        )
    }

    // --- Kas & Saldo Ledger ---
    fun observeKasAccountBalances(): Flow<List<AccountBalanceRow>> =
        kasDao.observeAccountBalances()

    fun observeActiveKasEntries(): Flow<List<KasEntryEntity>> =
        kasDao.observeActiveEntries()

    fun observeKasEntryEdits(entryId: Long): Flow<List<KasEntryEditEntity>> =
        kasDao.observeEditsForEntry(entryId)

    suspend fun getExpenseById(expenseId: Long): ExpenseEntity? =
        expenseDao.getExpenseById(expenseId)

    suspend fun enableKasWithOpeningBalances(
        cashBalance: Long,
        qrisBalance: Long,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val settings = settingsRepository.getSnapshot()
        val dayKey = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)
        kasDao.recordOpeningBalances(
            cashBalance = cashBalance,
            qrisBalance = qrisBalance,
            businessDate = dayKey,
            nowMillis = nowMillis
        )
        settingsRepository.setKasStartAtMillis(nowMillis)
        settingsRepository.setKasEnabled(true)
    }

    suspend fun addManualKasEntry(
        account: String,
        amountAbs: Long,
        isDeposit: Boolean,
        note: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (amountAbs <= 0L) return
        val settings = settingsRepository.getSnapshot()
        val dayKey = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)
        kasDao.recordManualEntry(
            account = account,
            amount = if (isDeposit) amountAbs else -amountAbs,
            type = if (isDeposit) KasEntryType.TAMBAH else KasEntryType.AMBIL,
            note = note,
            businessDate = dayKey,
            nowMillis = nowMillis
        )
    }

    suspend fun transferBetweenKasAccounts(
        fromAccount: String,
        toAccount: String,
        amount: Long,
        adminFee: Long,
        note: String,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        if (amount <= 0L || fromAccount == toAccount) return
        val settings = settingsRepository.getSnapshot()
        val dayKey = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)
        kasDao.recordTransfer(
            fromAccount = fromAccount,
            toAccount = toAccount,
            amount = amount,
            adminFee = adminFee.coerceAtLeast(0L),
            note = note,
            businessDate = dayKey,
            nowMillis = nowMillis
        )
    }

    suspend fun correctKasBalance(
        account: String,
        countedActual: Long,
        note: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Long? {
        val settings = settingsRepository.getSnapshot()
        val dayKey = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)
        return kasDao.recordBalanceCorrection(
            account = account,
            countedActual = countedActual,
            note = note,
            businessDate = dayKey,
            nowMillis = nowMillis
        )
    }

    suspend fun getAccountBalanceOnce(account: String): Long =
        kasDao.getAccountBalanceOnce(account)

    suspend fun editManualKasEntry(
        entryId: Long,
        newAccount: String,
        newAmountAbs: Long,
        newNote: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean = kasDao.editManualEntry(entryId, newAccount, newAmountAbs, newNote, nowMillis)

    suspend fun softDeleteManualKasEntry(
        entryId: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean = kasDao.softDeleteManualEntry(entryId, nowMillis)

    suspend fun verifyKasConsistency(): List<KasConsistencyIssue> {
        val settings = settingsRepository.getSnapshot()
        val startAt = settings.kasStartAtMillis ?: return emptyList()
        val issues = mutableListOf<KasConsistencyIssue>()

        for (row in kasDao.checkOrdersKasConsistency(startAt)) {
            val expected = if (row.isVoided) 0L else row.totalAmount
            if (row.kasNet != expected) {
                issues += KasConsistencyIssue(
                    sourceType = "ORDER",
                    sourceId = row.sourceId,
                    label = "Pesanan #${row.orderNumber.toString().padStart(3, '0')}" +
                        if (row.isVoided) " (void)" else "",
                    expectedAmount = expected,
                    recordedAmount = row.kasNet
                )
            }
        }
        for (row in kasDao.checkExpensesKasConsistency(startAt)) {
            val expected = -row.amount
            if (row.kasNet != expected) {
                issues += KasConsistencyIssue(
                    sourceType = "EXPENSE",
                    sourceId = row.sourceId,
                    label = "Pengeluaran: ${row.note}",
                    expectedAmount = expected,
                    recordedAmount = row.kasNet
                )
            }
        }
        for (row in kasDao.checkStockPurchasesKasConsistency(startAt)) {
            val expected = -row.totalPrice
            if (row.kasNet != expected) {
                issues += KasConsistencyIssue(
                    sourceType = "STOCK",
                    sourceId = row.sourceId,
                    label = "Belanja stok: ${row.note.ifBlank { "#${row.sourceId}" }}",
                    expectedAmount = expected,
                    recordedAmount = row.kasNet
                )
            }
        }
        for (row in kasDao.checkPayrollKasConsistency(startAt)) {
            val expected = if (row.status == PayrollStatus.VOID) 0L else -row.finalAmount
            if (row.kasNet != expected) {
                issues += KasConsistencyIssue(
                    sourceType = "PAYROLL",
                    sourceId = row.sourceId,
                    label = "Gaji #${row.sourceId}" + if (row.status == PayrollStatus.VOID) " (batal)" else "",
                    expectedAmount = expected,
                    recordedAmount = row.kasNet
                )
            }
        }
        return issues
    }

    // --- Karyawan & Gaji (Payroll) ---
    fun observeAllEmployees(): Flow<List<EmployeeEntity>> = payrollDao.observeAllEmployees()
    fun observeActiveEmployees(): Flow<List<EmployeeEntity>> = payrollDao.observeActiveEmployees()
    fun observeAllPayoutsWithAdjustments(): Flow<List<PayrollPayoutWithAdjustments>> =
        payrollDao.observeAllPayoutsWithAdjustments()
    fun observePayoutsForEmployee(employeeId: Long): Flow<List<PayrollPayoutWithAdjustments>> =
        payrollDao.observePayoutsForEmployee(employeeId)
    fun observeTotalPaidByEmployee(): Flow<List<EmployeePaidTotalRow>> =
        payrollDao.observeTotalPaidByEmployee()
    fun observeTotalPaidPayrollInPeriod(startMillis: Long, endMillis: Long): Flow<Long> =
        payrollDao.observeTotalPaidPayrollInPeriod(startMillis, endMillis)

    suspend fun getEmployeeById(id: Long): EmployeeEntity? = payrollDao.getEmployeeById(id)
    suspend fun getPaidPayoutsForEmployeeOnce(employeeId: Long): List<PayrollPayoutEntity> =
        payrollDao.getPaidPayoutsForEmployeeOnce(employeeId)
    suspend fun getPayoutWithAdjustmentsById(payoutId: Long): PayrollPayoutWithAdjustments? =
        payrollDao.getPayoutWithAdjustmentsById(payoutId)

    suspend fun saveEmployee(employee: EmployeeEntity): Long =
        if (employee.id == 0L) payrollDao.insertEmployee(employee)
        else {
            payrollDao.updateEmployee(employee)
            employee.id
        }

    suspend fun deleteOrArchiveEmployee(employeeId: Long): Boolean =
        payrollDao.deleteOrArchiveEmployee(employeeId)

    suspend fun unarchiveEmployee(employeeId: Long) {
        val existing = payrollDao.getEmployeeById(employeeId) ?: return
        payrollDao.updateEmployee(existing.copy(archived = false))
    }

    /**
     * Computes net profit before salary for each requested business day using the EXACT SAME
     * ReportDao SQL queries and ProfitCalculator formula as Laporan.
     */
    suspend fun getDailyProfitSnapshots(
        businessDates: List<String>,
        cutoffHour: Int,
        hppEnabled: Boolean
    ): List<DailyProfitSnapshot> {
        return businessDates.map { dateKey ->
            val (start, end) = BusinessCalendar.businessDayRangeMillis(dateKey, cutoffHour)
            val totals = reportDao.getOrderTotalsOnce(start, end)
            val expense = reportDao.getTotalExpenseInPeriodOnce(start, end)
            val hpp = if (hppEnabled) reportDao.getHppSummaryOnce(start, end) else null
            val baseProfit = ProfitCalculator.computeNetProfitBeforeSalary(
                hppEnabled = hppEnabled,
                totalOmzet = totals.totalOmzet,
                coveredOmzet = hpp?.coveredOmzet ?: 0L,
                totalHpp = hpp?.totalHpp ?: 0L,
                totalExpense = expense
            )
            val isClosed = dailyCloseDao.getDailyCloseForBusinessDay(dateKey) != null
            DailyProfitSnapshot(
                businessDate = dateKey,
                baseProfit = baseProfit,
                cupsWithoutHpp = hpp?.missingHppCups ?: 0,
                isClosed = isClosed
            )
        }
    }

    suspend fun payEmployee(
        employee: EmployeeEntity,
        periodStart: String,
        periodEnd: String,
        periodType: String,
        selectedDates: Set<String>,
        allDatesInRange: List<String>,
        baseProfit: Long,
        percentBp: Long,
        rounding: String,
        adjustments: List<PayrollAdjustmentDraft>,
        paidFromAccount: String?,
        cupsWithoutHpp: Int?,
        note: String?,
        nowMillis: Long = System.currentTimeMillis()
    ): Long {
        val settings = settingsRepository.getSnapshot()
        val computed = PayrollCalculator.computePayout(baseProfit, percentBp, rounding, adjustments)
        require(computed.finalAmount > 0L) { "Gaji Rp0, tidak ada yang dibayar" }
        val businessDate = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)
        val recordKas = settings.kasEnabled && settings.kasStartAtMillis != null && !paidFromAccount.isNullOrBlank()
        val workedJson = PayrollCalculator.encodeWorkedDates(allDatesInRange, selectedDates)
        val payout = PayrollPayoutEntity(
            employeeId = employee.id,
            periodStart = periodStart,
            periodEnd = periodEnd,
            periodType = periodType,
            workedDatesJson = workedJson,
            baseProfit = computed.baseProfit,
            percentBp = computed.percentBp,
            computedAmount = computed.computedAmount,
            adjustmentTotal = computed.adjustmentTotal,
            finalAmount = computed.finalAmount,
            paidFrom = if (recordKas) paidFromAccount else null,
            paidAtMillis = nowMillis,
            businessDate = businessDate,
            kasEntryId = null,
            status = PayrollStatus.PAID,
            note = note?.trim()?.takeIf { it.isNotEmpty() },
            cupsWithoutHpp = cupsWithoutHpp,
            createdAtMillis = nowMillis,
            voidedAtMillis = null
        )
        return payrollDao.payEmployeeAtomic(
            payout = payout,
            adjustments = adjustments,
            employeeName = employee.name,
            recordKasEntry = recordKas
        )
    }

    suspend fun voidPayrollPayout(
        payoutId: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        val settings = settingsRepository.getSnapshot()
        val existing = payrollDao.getPayoutWithAdjustmentsById(payoutId)?.payout ?: return false
        val empName = payrollDao.getEmployeeById(existing.employeeId)?.name ?: "Karyawan"
        val voidDate = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)
        return payrollDao.voidPayoutAtomic(payoutId, empName, nowMillis, voidDate)
    }

    suspend fun updatePayrollPayoutNote(payoutId: Long, note: String?): Boolean =
        payrollDao.updatePayoutNote(payoutId, note)

    // --- Reports ---
    fun observeOrderTotals(startMillis: Long, endMillis: Long): Flow<OrderTotalsRow> =
        reportDao.observeOrderTotals(startMillis, endMillis)

    fun observeTotalCups(startMillis: Long, endMillis: Long): Flow<CupsTotalRow> =
        reportDao.observeTotalCups(startMillis, endMillis)

    fun observeMenuSales(startMillis: Long, endMillis: Long): Flow<List<MenuSalesRow>> =
        reportDao.observeMenuSales(startMillis, endMillis)

    fun observeVariantSales(startMillis: Long, endMillis: Long): Flow<List<VariantSalesRow>> =
        reportDao.observeVariantSales(startMillis, endMillis)

    fun observeCupsPerBusinessDay(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long,
        cutoffHour: Int
    ): Flow<List<TimeBucketCupsRow>> = reportDao.observeCupsPerBusinessDay(
        startMillis = startMillis,
        endMillis = endMillis,
        tzOffsetMillis = tzOffsetMillis,
        cutoffMillis = cutoffHour * 3_600_000L
    )

    fun observeCupsPerBusinessMonth(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long,
        cutoffHour: Int
    ): Flow<List<TimeBucketCupsRow>> = reportDao.observeCupsPerBusinessMonth(
        startMillis = startMillis,
        endMillis = endMillis,
        tzOffsetMillis = tzOffsetMillis,
        cutoffMillis = cutoffHour * 3_600_000L
    )

    fun observeHppSummary(startMillis: Long, endMillis: Long): Flow<HppSummaryRow> =
        reportDao.observeHppSummary(startMillis, endMillis)

    fun observeStockPurchaseTotal(startMillis: Long, endMillis: Long): Flow<StockPurchaseTotalRow> =
        reportDao.observeStockPurchaseTotal(startMillis, endMillis)

    fun observeIngredientUsage(startMillis: Long, endMillis: Long): Flow<List<IngredientUsageRow>> =
        reportDao.observeIngredientUsage(startMillis, endMillis)

    fun observeCupsPerHour(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long
    ): Flow<List<TimeBucketCupsRow>> = reportDao.observeCupsPerHour(
        startMillis = startMillis,
        endMillis = endMillis,
        tzOffsetMillis = tzOffsetMillis
    )

    fun observeOmzetPerBusinessDay(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long,
        cutoffHour: Int
    ): Flow<List<TimeBucketValueRow>> = reportDao.observeOmzetPerBusinessDay(
        startMillis = startMillis,
        endMillis = endMillis,
        tzOffsetMillis = tzOffsetMillis,
        cutoffMillis = cutoffHour * 3_600_000L
    )

    fun observeOmzetPerBusinessMonth(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long,
        cutoffHour: Int
    ): Flow<List<TimeBucketValueRow>> = reportDao.observeOmzetPerBusinessMonth(
        startMillis = startMillis,
        endMillis = endMillis,
        tzOffsetMillis = tzOffsetMillis,
        cutoffMillis = cutoffHour * 3_600_000L
    )

    fun observeOmzetPerHour(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long
    ): Flow<List<TimeBucketValueRow>> = reportDao.observeOmzetPerHour(
        startMillis = startMillis,
        endMillis = endMillis,
        tzOffsetMillis = tzOffsetMillis
    )

    fun observeProfitPerBusinessDay(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long,
        cutoffHour: Int
    ): Flow<List<TimeBucketValueRow>> = reportDao.observeProfitPerBusinessDay(
        startMillis = startMillis,
        endMillis = endMillis,
        tzOffsetMillis = tzOffsetMillis,
        cutoffMillis = cutoffHour * 3_600_000L
    )

    fun observeProfitPerBusinessMonth(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long,
        cutoffHour: Int
    ): Flow<List<TimeBucketValueRow>> = reportDao.observeProfitPerBusinessMonth(
        startMillis = startMillis,
        endMillis = endMillis,
        tzOffsetMillis = tzOffsetMillis,
        cutoffMillis = cutoffHour * 3_600_000L
    )

    fun observeProfitPerHour(
        startMillis: Long,
        endMillis: Long,
        tzOffsetMillis: Long
    ): Flow<List<TimeBucketValueRow>> = reportDao.observeProfitPerHour(
        startMillis = startMillis,
        endMillis = endMillis,
        tzOffsetMillis = tzOffsetMillis
    )

    // --- Expenses & Daily Close ---
    fun observeExpensesInPeriod(startMillis: Long, endMillis: Long): Flow<List<ExpenseEntity>> =
        expenseDao.observeExpensesInPeriod(startMillis, endMillis)

    fun observeTotalExpenseInPeriod(startMillis: Long, endMillis: Long): Flow<Long> =
        expenseDao.observeTotalExpenseInPeriod(startMillis, endMillis)

    suspend fun addExpense(
        amount: Long,
        note: String,
        paidFrom: String = KasAccount.CASH,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val settings = settingsRepository.getSnapshot()
        val dayKey = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)
        val recordKas = settings.kasEnabled && settings.kasStartAtMillis != null && nowMillis >= settings.kasStartAtMillis
        expenseDao.insertExpense(
            expense = ExpenseEntity(
                businessDayKey = dayKey,
                createdAtMillis = nowMillis,
                amount = amount,
                note = note.trim(),
                paidFrom = paidFrom
            ),
            recordKasEntry = recordKas
        )
    }

    suspend fun updateExpense(
        expense: ExpenseEntity,
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val settings = settingsRepository.getSnapshot()
        val recordIfMissing = settings.kasEnabled && settings.kasStartAtMillis != null &&
            expense.createdAtMillis >= settings.kasStartAtMillis
        expenseDao.updateExpense(
            expense = expense.copy(note = expense.note.trim()),
            nowMillis = nowMillis,
            recordKasIfMissing = recordIfMissing
        )
    }

    suspend fun deleteExpense(expenseId: Long) =
        expenseDao.deleteExpenseById(expenseId, System.currentTimeMillis())

    fun observeDailyClose(businessDayKey: String): Flow<DailyCloseEntity?> =
        dailyCloseDao.observeDailyClose(businessDayKey)

    suspend fun getDailyCloseOnce(businessDayKey: String): DailyCloseEntity? =
        dailyCloseDao.getDailyCloseForBusinessDay(businessDayKey)

    suspend fun saveDailyClose(dailyClose: DailyCloseEntity) =
        dailyCloseDao.upsertDailyClose(dailyClose)

    // --- Backup Snapshot & Sync State ---
    fun observeDirtyDayCount(): Flow<Int> = syncStateDao.observeDirtyCount()
    fun observeLatestAckedAt(): Flow<Long?> = syncStateDao.observeLatestAckedAt()
    suspend fun getDirtyBusinessDates(): List<String> = syncStateDao.getDirtyBusinessDates()
    suspend fun markDayServerAcked(businessDate: String, ackedAtMillis: Long) =
        syncStateDao.markServerAcked(businessDate, ackedAtMillis)
    suspend fun markDayDirty(businessDate: String) =
        syncStateDao.markDirty(businessDate)

    suspend fun getDayOrdersWithLines(businessDayKey: String): List<OrderWithLines> =
        orderDao.getAllOrdersForBusinessDay(businessDayKey)

    suspend fun getDayOrderPayments(businessDayKey: String): List<OrderPaymentEntity> =
        kasDao.getOrderPaymentsForBusinessDay(businessDayKey)

    suspend fun getDayOrderEdits(businessDayKey: String): List<OrderEditEntity> =
        kasDao.getOrderEditsForBusinessDay(businessDayKey)

    suspend fun getDayExpenses(businessDayKey: String): List<ExpenseEntity> =
        expenseDao.getExpensesForBusinessDay(businessDayKey)

    suspend fun getDayDailyClose(businessDayKey: String): DailyCloseEntity? =
        dailyCloseDao.getDailyCloseForBusinessDay(businessDayKey)

    suspend fun getDayStockMovements(businessDayKey: String): List<StockMovementEntity> =
        inventoryDao.getMovementsForBusinessDay(businessDayKey)

    suspend fun getDayKasEntries(businessDayKey: String): List<KasEntryEntity> =
        kasDao.getEntriesForBusinessDay(businessDayKey)

    suspend fun getDayKasEntryEdits(businessDayKey: String): List<KasEntryEditEntity> =
        kasDao.getEntryEditsForBusinessDay(businessDayKey)

    suspend fun getDayPayrollPayouts(businessDayKey: String): List<PayrollPayoutEntity> =
        payrollDao.getPayoutsForBusinessDay(businessDayKey)

    suspend fun getDayPayrollAdjustments(businessDayKey: String): List<PayrollAdjustmentEntity> =
        payrollDao.getAdjustmentsForBusinessDay(businessDayKey)

    suspend fun getDayOrderPromos(businessDayKey: String): List<com.example.data.local.entity.OrderPromoEntity> =
        db.promoDao().getOrderPromosForDayOnce(businessDayKey)

    // --- Buka Kasir (DayOpen) ---
    fun observeDayOpen(businessDate: String): Flow<com.example.data.local.entity.DayOpenEntity?> =
        kasDao.observeDayOpen(businessDate)

    suspend fun getDayOpenOnce(businessDate: String): com.example.data.local.entity.DayOpenEntity? =
        kasDao.getDayOpenOnce(businessDate)

    suspend fun recordDayOpen(
        businessDate: String,
        countedCash: Long,
        countedQris: Long? = null,
        note: String? = null,
        createCorrection: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): com.example.data.local.entity.DayOpenEntity {
        val expectedCash = kasDao.getAccountBalanceOnce(KasAccount.CASH)
        val expectedQris = kasDao.getAccountBalanceOnce(KasAccount.QRIS)
        val diffCash = countedCash - expectedCash
        val diffQris = countedQris?.let { it - expectedQris }
        var correctionEntryId: Long? = null
        if (createCorrection && diffCash != 0L) {
            correctionEntryId = kasDao.insertEntry(
                KasEntryEntity(
                    account = KasAccount.CASH,
                    amount = diffCash,
                    type = KasEntryType.KOREKSI,
                    note = note?.trim()?.takeIf { it.isNotEmpty() } ?: "Selisih buka kasir",
                    createdAtMillis = nowMillis,
                    businessDate = businessDate
                )
            )
        }
        if (createCorrection && diffQris != null && diffQris != 0L) {
            val qrisEntryId = kasDao.insertEntry(
                KasEntryEntity(
                    account = KasAccount.QRIS,
                    amount = diffQris,
                    type = KasEntryType.KOREKSI,
                    note = note?.trim()?.takeIf { it.isNotEmpty() } ?: "Selisih buka kasir (QRIS)",
                    createdAtMillis = nowMillis,
                    businessDate = businessDate
                )
            )
            if (correctionEntryId == null) correctionEntryId = qrisEntryId
        }
        val entity = com.example.data.local.entity.DayOpenEntity(
            businessDate = businessDate,
            openedAtMillis = nowMillis,
            expectedCash = expectedCash,
            countedCash = countedCash,
            expectedQris = if (countedQris != null) expectedQris else null,
            countedQris = countedQris,
            diffCash = diffCash,
            diffQris = diffQris,
            note = note?.trim()?.takeIf { it.isNotEmpty() },
            correctionKasEntryId = correctionEntryId
        )
        kasDao.upsertDayOpen(entity)
        syncStateDao.markDirty(businessDate)
        return entity
    }

    // --- Promo "Beli X Gratis Y" ---
    fun observePromoGroupsWithItems(): Flow<List<com.example.data.local.entity.PromoGroupWithItems>> =
        db.promoDao().observePromoGroupsWithItems()

    fun observeAllPromos(): Flow<List<com.example.data.local.entity.PromoEntity>> =
        db.promoDao().observeAllPromos()

    fun observePromoSales(startMillis: Long, endMillis: Long): Flow<List<PromoSalesRow>> =
        reportDao.observePromoSales(startMillis, endMillis)

    suspend fun savePromoGroup(
        group: com.example.data.local.entity.PromoGroupEntity,
        menuItemIds: Set<Long>
    ): Long = db.promoDao().savePromoGroupWithItems(group, menuItemIds)

    suspend fun deletePromoGroup(groupId: Long): Result<Unit> {
        val usedCount = db.promoDao().countPromosUsingGroup(groupId)
        if (usedCount > 0) {
            return Result.failure(
                IllegalStateException("Kelompok masih dipakai oleh $usedCount promo.")
            )
        }
        db.promoDao().deletePromoGroupById(groupId)
        return Result.success(Unit)
    }

    suspend fun savePromo(promo: com.example.data.local.entity.PromoEntity): Long {
        return if (promo.id == 0L) {
            db.promoDao().insertPromo(promo)
        } else {
            db.promoDao().updatePromo(promo)
            promo.id
        }
    }

    suspend fun deletePromo(promoId: Long) = db.promoDao().deletePromoById(promoId)

    suspend fun setPromoActive(promoId: Long, active: Boolean) =
        db.promoDao().setPromoActive(promoId, active)

    // --- Local-only QRIS Notification History (never backed up) ---
    fun observeQrisNotifications(): Flow<List<com.example.data.local.entity.QrisNotificationEntity>> =
        db.qrisNotificationDao().observeRecent()

    fun observeQrisNotificationsInRange(
        startMillis: Long,
        endMillis: Long
    ): Flow<List<com.example.data.local.entity.QrisNotificationEntity>> =
        db.qrisNotificationDao().observeNotificationsInRange(startMillis, endMillis)

    suspend fun clearQrisNotifications() {
        db.qrisNotificationDao().deleteAll()
    }

    suspend fun cleanupOldQrisNotifications(nowMillis: Long = System.currentTimeMillis()) {
        val cutoff = nowMillis - com.example.data.local.QrisSoundDefaults.RETENTION_MILLIS
        db.qrisNotificationDao().deleteOlderThan(cutoff)
    }

    suspend fun markQrisNotificationMatchedOrder(notificationId: Long, orderId: Long) {
        db.qrisNotificationDao().markMatchedOrder(notificationId, orderId)
    }

    suspend fun tryLateLinkQrisPayment(
        orderId: Long,
        amount: Long,
        orderPaidAtMillis: Long = System.currentTimeMillis()
    ): Long? {
        if (amount <= 0L) return null
        val dao = db.qrisNotificationDao()
        val candidates = dao.findRecentUnmatchedAnnouncedForLateLink(
            amount = amount,
            minTimeMillis = orderPaidAtMillis - com.example.data.qris.QrisReconciliationCalculator.LATE_LINK_WINDOW_MILLIS,
            maxTimeMillis = orderPaidAtMillis + com.example.data.qris.QrisReconciliationCalculator.LATE_LINK_FUTURE_GRACE_MILLIS
        )
        val chosen = com.example.data.qris.QrisReconciliationCalculator.pickLateLinkCandidate(
            candidates = candidates,
            amount = amount,
            orderPaidAtMillis = orderPaidAtMillis
        ) ?: return null
        val updated = dao.markLateLinkedOrder(chosen.id, orderId)
        return if (updated > 0) chosen.id else null
    }

    suspend fun setQrisNotificationNonSale(
        notificationId: Long,
        nonSale: Boolean,
        note: String?
    ) {
        val cleanNote = if (nonSale) note?.trim()?.takeIf { it.isNotEmpty() } else null
        db.qrisNotificationDao().setNonSale(notificationId, nonSale, cleanNote)
    }

    suspend fun getQrisDayReconciliationSummary(
        businessDayKey: String,
        cutoffHour: Int
    ): com.example.data.qris.QrisDayReconciliationSummary {
        val (startMillis, endMillis) = BusinessCalendar.businessDayRangeMillis(businessDayKey, cutoffHour)
        val dayNotifs = db.qrisNotificationDao().getNotificationsInRange(startMillis, endMillis)
        val dayOrders = orderDao.getAllOrdersForBusinessDay(businessDayKey).map { it.order }
        val dayPayments = kasDao.getOrderPaymentsForBusinessDay(businessDayKey)
        return com.example.data.qris.QrisReconciliationCalculator.computeDaySummary(
            businessDayKey = businessDayKey,
            dayNotifications = dayNotifs,
            dayOrders = dayOrders,
            dayOrderPayments = dayPayments
        )
    }

    suspend fun getOrderNumberById(orderId: Long): Int? =
        orderDao.getOrderWithLinesById(orderId)?.order?.orderNumber

    suspend fun loadMonthlyReportData(
        period: com.example.data.report.YearMonthKey,
        includeEmployeeDetails: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): com.example.data.report.MonthlyReportData {
        val settings = settingsRepository.getSnapshot()
        val (startMillis, endMillis) = period.rangeMillis(settings.cutoffHour)
        val (firstDayKey, lastDayKey) = period.firstAndLastDayKeys()
        val tzOffset = BusinessCalendar.currentTimezoneOffsetMillis(startMillis)
        val cutoffMillis = settings.cutoffHour * 3_600_000L

        val totals = reportDao.getOrderTotalsOnce(startMillis, endMillis)
        val cups = reportDao.getTotalCupsOnce(startMillis, endMillis).totalCups
        val hpp = reportDao.getHppSummaryOnce(startMillis, endMillis)
        val expenses = expenseDao.getExpensesInPeriodOnce(startMillis, endMillis)
        val menuRows = reportDao.getMenuSalesOnce(startMillis, endMillis)
        val dailyOmzet = reportDao.getOmzetPerBusinessDayOnce(startMillis, endMillis, tzOffset, cutoffMillis)
            .associate { it.bucketKey to it.value }
        val dailyCups = reportDao.getCupsPerBusinessDayOnce(startMillis, endMillis, tzOffset, cutoffMillis)
            .associate { it.bucketKey to it.cupsSold }
        val dailyProfit = reportDao.getProfitPerBusinessDayOnce(startMillis, endMillis, tzOffset, cutoffMillis)
            .associate { it.bucketKey to it.value }
        val promoRows = if (settings.promoEnabled) reportDao.getPromoSalesOnce(startMillis, endMillis) else emptyList()
        val promoFreeHpp = if (settings.promoEnabled) reportDao.getFreeCupsHppOnce(startMillis, endMillis) else 0L
        val payrollTotal = if (settings.payrollEnabled) payrollDao.getTotalPaidPayrollInPeriodOnce(startMillis, endMillis) else 0L
        val payrollByEmp = if (settings.payrollEnabled && includeEmployeeDetails) {
            payrollDao.getPaidPayrollByEmployeeInPeriodOnce(startMillis, endMillis)
        } else emptyList()
        val kasOpening = if (settings.kasEnabled) kasDao.getTotalBalanceBeforeOnce(startMillis) else 0L
        val kasEntries = if (settings.kasEnabled) kasDao.getActiveEntriesInPeriodOnce(startMillis, endMillis) else emptyList()
        val stockRows = if (settings.stockEnabled) reportDao.getMonthlyStockSummaryOnce(startMillis, endMillis) else emptyList()
        val voidedCount = reportDao.countVoidedOrdersInPeriodOnce(startMillis, endMillis)
        val editedCount = reportDao.countEditedOrdersInPeriodOnce(startMillis, endMillis)
        val closedDays = dailyCloseDao.getClosedDayKeysInRangeOnce(firstDayKey, lastDayKey).toSet()

        return com.example.data.report.MonthlyReportDataBuilder.buildReport(
            boothName = settings.boothName,
            period = period,
            nowMillis = nowMillis,
            cutoffHour = settings.cutoffHour,
            hppEnabled = settings.hppEnabled,
            promoEnabled = settings.promoEnabled,
            payrollEnabled = settings.payrollEnabled,
            includeEmployeeDetails = includeEmployeeDetails,
            kasEnabled = settings.kasEnabled,
            stockEnabled = settings.stockEnabled,
            transactionCount = totals.transactionCount,
            totalCups = cups,
            grossSales = totals.grossSales,
            promoDiscount = totals.promoDiscount,
            totalOmzet = totals.totalOmzet,
            tunaiTotal = totals.tunaiTotal,
            qrisTotal = totals.qrisTotal,
            coveredOmzet = hpp.coveredOmzet,
            totalHpp = hpp.totalHpp,
            missingHppCups = hpp.missingHppCups,
            expenses = expenses,
            menuRowsRaw = menuRows,
            dailyOmzet = dailyOmzet,
            dailyCups = dailyCups,
            dailyProfit = dailyProfit,
            promoRows = promoRows,
            promoFreeCupsHpp = promoFreeHpp,
            totalPayrollPaid = payrollTotal,
            payrollByEmployee = payrollByEmp,
            kasOpeningBalance = kasOpening,
            kasEntries = kasEntries,
            stockRows = stockRows,
            voidedCount = voidedCount,
            editedCount = editedCount,
            openDayKeys = dailyOmzet.keys + dailyCups.keys,
            closedDayKeys = closedDays
        )
    }

    suspend fun loadOrdersForTransactionCsv(
        period: com.example.data.report.YearMonthKey
    ): List<OrderWithLines> {
        val settings = settingsRepository.getSnapshot()
        val (startMillis, endMillis) = period.rangeMillis(settings.cutoffHour)
        return orderDao.getAllOrdersWithLinesInPeriodOnce(startMillis, endMillis)
    }

    suspend fun loadWeeklySummary(weekStartDayKey: String): com.example.data.report.WeeklySummaryData {
        val settings = settingsRepository.getSnapshot()
        val builder = com.example.data.report.WeeklySummaryBuilder
        val endKey = builder.weekEndDayKey(weekStartDayKey)
        val (startMillis, endMillis) = builder.weekRangeMillis(weekStartDayKey, settings.cutoffHour)
        val prevStartKey = BusinessCalendar.shiftBusinessDayKey(weekStartDayKey, -7)
        val (prevStartMillis, prevEndMillis) = builder.weekRangeMillis(prevStartKey, settings.cutoffHour)

        val totals = reportDao.getOrderTotalsOnce(startMillis, endMillis)
        val cups = reportDao.getTotalCupsOnce(startMillis, endMillis).totalCups
        val openDays = reportDao.countOpenDaysInMillisRangeOnce(startMillis, endMillis)
        val hpp = reportDao.getHppSummaryOnce(startMillis, endMillis)
        val exp = reportDao.getTotalExpenseInPeriodOnce(startMillis, endMillis)
        val profit = com.example.data.local.ProfitCalculator.computeNetProfitBeforeSalary(
            hppEnabled = settings.hppEnabled,
            totalOmzet = totals.totalOmzet,
            coveredOmzet = hpp.coveredOmzet,
            totalHpp = hpp.totalHpp,
            totalExpense = exp
        )

        val prevTotals = reportDao.getOrderTotalsOnce(prevStartMillis, prevEndMillis)
        val prevHpp = reportDao.getHppSummaryOnce(prevStartMillis, prevEndMillis)
        val prevExp = reportDao.getTotalExpenseInPeriodOnce(prevStartMillis, prevEndMillis)
        val prevProfit = com.example.data.local.ProfitCalculator.computeNetProfitBeforeSalary(
            hppEnabled = settings.hppEnabled,
            totalOmzet = prevTotals.totalOmzet,
            coveredOmzet = prevHpp.coveredOmzet,
            totalHpp = prevHpp.totalHpp,
            totalExpense = prevExp
        )
        val prevHasSales = prevTotals.transactionCount > 0 && prevTotals.totalOmzet != 0L

        val topMenus = reportDao.getMenuSalesOnce(startMillis, endMillis)
            .sortedWith(compareByDescending<com.example.data.local.dao.MenuSalesRow> { it.cupsSold }.thenByDescending { it.omzet })
            .take(3)
            .map { com.example.data.report.WeeklyTopMenu(it.itemName, it.cupsSold, it.omzet) }

        val topPromo = if (settings.promoEnabled) {
            reportDao.getPromoSalesOnce(startMillis, endMillis)
                .maxByOrNull { it.applications }
                ?.let { com.example.data.report.WeeklyPromoHighlight(it.promoName, it.applications, it.freeUnits, it.discountAmount) }
        } else null

        val lowIngredients = if (settings.stockEnabled) {
            inventoryDao.getAllIngredientsOnce()
                .filter { !it.archived && (it.stockQtyMilli <= 0L || (it.minStockMilli != null && it.stockQtyMilli <= it.minStockMilli)) }
                .sortedBy { it.stockQtyMilli }
        } else emptyList()

        val cashBal = if (settings.kasEnabled) kasDao.getAccountBalanceOnce(com.example.data.local.entity.KasAccount.CASH) else 0L
        val qrisBal = if (settings.kasEnabled) kasDao.getAccountBalanceOnce(com.example.data.local.entity.KasAccount.QRIS) else 0L

        return com.example.data.report.WeeklySummaryData(
            boothName = settings.boothName,
            weekStartDayKey = weekStartDayKey,
            weekEndDayKey = endKey,
            rangeShortLabel = builder.formatRangeShort(weekStartDayKey, endKey),
            transactionCount = totals.transactionCount,
            totalCups = cups,
            openDaysCount = openDays,
            totalOmzet = totals.totalOmzet,
            previousOmzet = prevTotals.totalOmzet,
            omzetDeltaPct = builder.computeDeltaPct(totals.totalOmzet, prevTotals.totalOmzet, prevHasSales),
            netProfit = profit,
            previousProfit = prevProfit,
            profitDeltaPct = builder.computeDeltaPct(profit, prevProfit, prevHasSales),
            prevWeekHadSales = prevHasSales,
            topMenus = topMenus,
            promoEnabled = settings.promoEnabled,
            topPromo = topPromo,
            stockEnabled = settings.stockEnabled,
            lowOrEmptyStockCount = lowIngredients.size,
            topLowStockNames = lowIngredients.take(3).map { it.name },
            kasEnabled = settings.kasEnabled,
            kasCashBalance = cashBal,
            kasQrisBalance = qrisBal,
            lastBackupAtMillis = settings.lastBackupAtMillis
        )
    }

    suspend fun hasAnyTransactionHistory(): Boolean = backupDao.hasAnyTransactionHistory()
    suspend fun exportSnapshot(): FullDatabaseSnapshot = backupDao.exportSnapshot()
    suspend fun replaceAllData(
        snapshot: FullDatabaseSnapshot,
        restoredAckedAtMillis: Long? = null
    ) = backupDao.replaceAllData(snapshot, restoredAckedAtMillis)

    companion object {
        fun buildDefaultVariants(groups: List<VariantGroupWithOptions>): List<CartLineVariantEntity> {
            return groups.sortedBy { it.group.sortOrder }.mapNotNull { gwo ->
                val sorted = gwo.sortedOptions
                val chosen = if (gwo.group.selectionType == SelectionType.SINGLE) {
                    sorted.firstOrNull { it.isDefault } ?: sorted.firstOrNull()
                } else {
                    sorted.firstOrNull { it.isDefault }
                }
                chosen?.let { opt ->
                    CartLineVariantEntity(
                        cartLineId = 0,
                        variantGroupId = gwo.group.id,
                        variantOptionId = opt.id,
                        groupName = gwo.group.name,
                        optionName = opt.name,
                        priceDelta = opt.priceDelta
                    )
                }
            }
        }

        fun buildVariantSignature(variants: List<CartLineVariantEntity>): String {
            return variants
                .sortedWith(compareBy({ it.variantGroupId }, { it.variantOptionId }))
                .joinToString("|") { "${it.variantGroupId}:${it.variantOptionId}" }
        }
    }
}

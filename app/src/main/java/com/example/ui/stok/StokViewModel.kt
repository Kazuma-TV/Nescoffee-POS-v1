package com.example.ui.stok

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppSettings
import com.example.data.local.SettingsRepository
import com.example.data.local.StockAndHppCalculator
import com.example.data.local.entity.DefaultCupIngredientEntity
import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.RecipeLineEntity
import com.example.data.local.entity.StockMovementEntity
import com.example.data.local.entity.VariantOptionIngredientEntity
import com.example.data.repository.PosRepository
import com.example.data.stock.IngredientForecast
import com.example.data.stock.IngredientPriceUpdater
import com.example.data.stock.PriceHistoryRow
import com.example.data.stock.PriceUpdateDecision
import com.example.data.stock.ShoppingListSummary
import com.example.data.stock.StockForecastCalculator
import com.example.util.BusinessCalendar
import com.example.util.formatUnitCostX100
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@androidx.compose.runtime.Immutable
data class MenuEstimatedCups(
    val menuItemId: Long,
    val menuName: String,
    val estimatedCups: Int
)

@androidx.compose.runtime.Immutable
data class StokUiState(
    val settings: AppSettings = AppSettings(),
    val activeIngredients: List<IngredientEntity> = emptyList(),
    val menuEstimates: List<MenuEstimatedCups> = emptyList(),
    val forecastsByIngredientId: Map<Long, IngredientForecast> = emptyMap(),
    val forecastOpenDays: Int = 0,
    val forecastWindowDays: Int = 14,
    val shoppingList: ShoppingListSummary = ShoppingListSummary(
        targetDays = 3,
        bufferPct = 10,
        openDaysCount = 0,
        insufficientData = true,
        items = emptyList(),
        totalEstimatedCostRupiah = 0L,
        missingCostCount = 0
    ),
    val selectedHistoryIngredient: IngredientEntity? = null,
    val historyTypeFilter: String? = null,
    val selectedIngredientMovements: List<StockMovementEntity> = emptyList(),
    val selectedIngredientPriceHistory: List<PriceHistoryRow> = emptyList(),
    val pendingPriceDecision: PriceUpdateDecision? = null
)

sealed interface StokEvent {
    data class Message(val text: String) : StokEvent
    data class AutoUpdatedWithUndo(
        val text: String,
        val ingredientId: Long,
        val previousUnitCostX100: Long?,
        val previousCostUpdatedAt: Long?,
        val previousCostSource: String?
    ) : StokEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class StokViewModel(
    private val posRepository: PosRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val selectedHistoryIngredientId = MutableStateFlow<Long?>(null)
    private val historyTypeFilter = MutableStateFlow<String?>(null)
    private val pendingPriceDecision = MutableStateFlow<PriceUpdateDecision?>(null)
    private val _events = MutableStateFlow<StokEvent?>(null)
    val events: StateFlow<StokEvent?> = _events

    private val movementsFlow = combine(
        selectedHistoryIngredientId,
        historyTypeFilter
    ) { ingId, type -> ingId to type }.flatMapLatest { (ingId, type) ->
        if (ingId == null) flowOf(emptyList())
        else posRepository.observeMovementsForIngredient(ingId, type)
    }

    private val allHistoryMovementsFlow = selectedHistoryIngredientId.flatMapLatest { ingId ->
        if (ingId == null) flowOf(emptyList())
        else posRepository.observeMovementsForIngredient(ingId, com.example.data.local.entity.MovementType.BELI)
    }

    private val recipeDataFlow = combine(
        posRepository.observeVisibleMenuItems(),
        posRepository.observeAllRecipeLines(),
        posRepository.observeDefaultCupIngredients(),
        posRepository.observeAllVariantOptionIngredients()
    ) { menus, recipes, defaultCup, varIngs ->
        RecipeSnapshot(menus, recipes, defaultCup, varIngs)
    }

    private val forecastRangeFlow = settingsRepository.settingsFlow
        .map { s ->
            val today = BusinessCalendar.businessDayKey(System.currentTimeMillis(), s.cutoffHour)
            StockForecastCalculator.windowRange(today, s.stockForecastWindowDays)
        }
        .distinctUntilChanged()

    private val forecastRawFlow = forecastRangeFlow.flatMapLatest { (startDay, endDay) ->
        combine(
            posRepository.observeDistinctOpenDays(startDay, endDay),
            posRepository.observeSaleVoidMovementsInRange(startDay, endDay)
        ) { openDays, rangeMovements ->
            ForecastRawData(openDays, rangeMovements)
        }
    }

    private val historyBundleFlow = combine(
        selectedHistoryIngredientId,
        historyTypeFilter,
        movementsFlow,
        allHistoryMovementsFlow,
        pendingPriceDecision
    ) { histId, filter, movs, beliMovs, pending ->
        HistoryBundle(histId, filter, movs, beliMovs, pending)
    }

    val uiState: StateFlow<StokUiState> = combine(
        settingsRepository.settingsFlow,
        posRepository.observeActiveIngredients(),
        recipeDataFlow,
        forecastRawFlow,
        historyBundleFlow
    ) { settings, ingredients, recipeData, forecastRaw, hist ->
        val ingredientsById = ingredients.associateBy { it.id }
        val estimates = recipeData.menus.mapNotNull { m ->
            val est = StockAndHppCalculator.estimateRemainingCups(
                itemWithGroups = m,
                ingredientsById = ingredientsById,
                recipeLines = recipeData.recipes,
                defaultCupIngredients = recipeData.defaultCup,
                variantOptionIngredients = recipeData.varIngs
            )
            est?.let { MenuEstimatedCups(m.item.id, m.item.name, it) }
        }

        val forecasts = StockForecastCalculator.computeForecasts(
            ingredients = ingredients,
            movements = forecastRaw.movements,
            openDaysCount = forecastRaw.openDays
        )
        val shoppingList = StockForecastCalculator.computeShoppingList(
            ingredients = ingredients,
            movements = forecastRaw.movements,
            openDaysCount = forecastRaw.openDays,
            targetDays = settings.stockShoppingDays,
            bufferPct = settings.stockShoppingBufferPct
        )
        val priceHistory = IngredientPriceUpdater.buildPriceHistory(hist.beliMovements)

        StokUiState(
            settings = settings,
            activeIngredients = ingredients,
            menuEstimates = estimates,
            forecastsByIngredientId = forecasts,
            forecastOpenDays = forecastRaw.openDays,
            forecastWindowDays = settings.stockForecastWindowDays,
            shoppingList = shoppingList,
            selectedHistoryIngredient = hist.historyIngId?.let { ingredientsById[it] },
            historyTypeFilter = hist.typeFilter,
            selectedIngredientMovements = hist.movements,
            selectedIngredientPriceHistory = priceHistory,
            pendingPriceDecision = hist.pendingDecision
        )
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = StokUiState()
        )

    fun setForecastWindowDays(days: Int) {
        viewModelScope.launch {
            settingsRepository.setStockForecastWindowDays(days)
        }
    }

    fun setShoppingDays(days: Int) {
        viewModelScope.launch {
            settingsRepository.setStockShoppingDays(days)
        }
    }

    fun setShoppingBufferPct(pct: Int) {
        viewModelScope.launch {
            settingsRepository.setStockShoppingBufferPct(pct)
        }
    }

    fun openHistory(ingredientId: Long) {
        historyTypeFilter.value = null
        selectedHistoryIngredientId.value = ingredientId
    }

    fun closeHistory() {
        selectedHistoryIngredientId.value = null
    }

    fun setHistoryTypeFilter(type: String?) {
        historyTypeFilter.value = type
    }

    fun addStockPurchase(
        ingredientId: Long,
        addedQtyMilli: Long,
        totalPrice: Long?,
        note: String,
        paidFrom: String = com.example.data.local.entity.KasAccount.CASH
    ) {
        if (addedQtyMilli <= 0L) return
        viewModelScope.launch {
            posRepository.recordStockPurchase(
                ingredientId = ingredientId,
                addedQtyMilli = addedQtyMilli,
                totalPriceRupiah = totalPrice,
                note = note,
                paidFrom = paidFrom
            )
            if (totalPrice != null && totalPrice > 0L) {
                when (val decision = posRepository.evaluatePriceUpdateAfterPurchase(ingredientId)) {
                    is PriceUpdateDecision.AutoUpdate -> {
                        posRepository.updateIngredientCostFromPurchase(
                            ingredientId = decision.ingredient.id,
                            newUnitCostX100 = decision.candidateUnitCostX100
                        )
                        val oldText = formatUnitCostX100(decision.previousUnitCostX100)
                        val newText = formatUnitCostX100(decision.candidateUnitCostX100)
                        _events.value = StokEvent.AutoUpdatedWithUndo(
                            text = "Harga ${decision.ingredient.name} diperbarui $oldText → $newText",
                            ingredientId = decision.ingredient.id,
                            previousUnitCostX100 = decision.previousUnitCostX100,
                            previousCostUpdatedAt = decision.previousCostUpdatedAt,
                            previousCostSource = decision.previousCostSource
                        )
                    }
                    is PriceUpdateDecision.AskConfirmation,
                    is PriceUpdateDecision.OfferInitialPrice -> {
                        pendingPriceDecision.value = decision
                        _events.value = StokEvent.Message("Penambahan stok dicatat")
                    }
                    PriceUpdateDecision.None -> {
                        _events.value = StokEvent.Message("Penambahan stok dicatat")
                    }
                }
            } else {
                _events.value = StokEvent.Message("Penambahan stok dicatat")
            }
        }
    }

    fun confirmPriceUpdate(alwaysAuto: Boolean = false) {
        val decision = pendingPriceDecision.value ?: return
        pendingPriceDecision.value = null
        viewModelScope.launch {
            when (decision) {
                is PriceUpdateDecision.OfferInitialPrice -> {
                    posRepository.updateIngredientCostFromPurchase(
                        ingredientId = decision.ingredient.id,
                        newUnitCostX100 = decision.candidateUnitCostX100
                    )
                    _events.value = StokEvent.Message(
                        "Harga ${decision.ingredient.name} diisi ${formatUnitCostX100(decision.candidateUnitCostX100)}"
                    )
                }
                is PriceUpdateDecision.AskConfirmation -> {
                    posRepository.updateIngredientCostFromPurchase(
                        ingredientId = decision.ingredient.id,
                        newUnitCostX100 = decision.candidateUnitCostX100,
                        alwaysAutoOverride = if (alwaysAuto) true else null
                    )
                    val oldText = formatUnitCostX100(decision.previousUnitCostX100)
                    val newText = formatUnitCostX100(decision.candidateUnitCostX100)
                    _events.value = StokEvent.Message(
                        "Harga ${decision.ingredient.name} diperbarui $oldText → $newText"
                    )
                }
                else -> Unit
            }
        }
    }

    fun dismissPriceDecision() {
        pendingPriceDecision.value = null
    }

    fun undoAutoPriceUpdate(
        ingredientId: Long,
        previousUnitCostX100: Long?,
        previousCostUpdatedAt: Long?,
        previousCostSource: String?
    ) {
        viewModelScope.launch {
            posRepository.restoreIngredientCost(
                ingredientId = ingredientId,
                previousUnitCostX100 = previousUnitCostX100,
                previousCostUpdatedAt = previousCostUpdatedAt,
                previousCostSource = previousCostSource
            )
            _events.value = StokEvent.Message("Perubahan harga bahan dibatalkan")
        }
    }

    fun correctStock(ingredientId: Long, countedActualMilli: Long, note: String) {
        viewModelScope.launch {
            val changed = posRepository.recordStockCorrection(
                ingredientId = ingredientId,
                countedActualMilli = countedActualMilli,
                note = note
            )
            _events.value = if (changed) {
                StokEvent.Message("Koreksi stok disimpan")
            } else {
                StokEvent.Message("Stok fisik sudah sama dengan catatan")
            }
        }
    }

    fun recordWaste(ingredientId: Long, wastedQtyMilli: Long, note: String) {
        if (wastedQtyMilli <= 0L) return
        viewModelScope.launch {
            posRepository.recordStockWaste(
                ingredientId = ingredientId,
                wastedQtyMilli = wastedQtyMilli,
                note = note
            )
            _events.value = StokEvent.Message("Pemakaian terbuang dicatat")
        }
    }

    fun consumeEvent() {
        _events.value = null
    }

    private data class RecipeSnapshot(
        val menus: List<MenuItemWithVariantGroups>,
        val recipes: List<RecipeLineEntity>,
        val defaultCup: List<DefaultCupIngredientEntity>,
        val varIngs: List<VariantOptionIngredientEntity>
    )

    private data class ForecastRawData(
        val openDays: Int,
        val movements: List<StockMovementEntity>
    )

    private data class HistoryBundle(
        val historyIngId: Long?,
        val typeFilter: String?,
        val movements: List<StockMovementEntity>,
        val beliMovements: List<StockMovementEntity>,
        val pendingDecision: PriceUpdateDecision?
    )

    class Factory(
        private val posRepository: PosRepository,
        private val settingsRepository: SettingsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return StokViewModel(posRepository, settingsRepository) as T
        }
    }
}

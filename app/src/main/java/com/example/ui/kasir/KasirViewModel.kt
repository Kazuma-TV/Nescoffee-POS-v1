package com.example.ui.kasir

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppSettings
import com.example.data.local.SettingsRepository
import com.example.data.local.StockAndHppCalculator
import com.example.data.local.entity.CartLineWithVariants
import com.example.data.local.entity.CategoryEntity
import com.example.data.local.entity.DefaultCupIngredientEntity
import com.example.data.local.entity.IngredientEntity
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.OrderWithLines
import com.example.data.local.entity.PaymentMethod
import com.example.data.local.entity.RecipeLineEntity
import com.example.data.local.entity.VariantGroupWithOptions
import com.example.data.local.entity.VariantOptionEntity
import com.example.data.local.entity.VariantOptionIngredientEntity
import com.example.data.repository.PosRepository
import com.example.util.formatMilliUnits
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class BackupWarningState {
    NONE,
    NOT_CONFIGURED,
    OVERDUE_3_DAYS
}

enum class SnapshotWarningState {
    NONE,
    NO_FOLDER,
    OVERDUE_3_DAYS,
    NO_FOLDER_AND_OVERDUE
}

enum class KasirWarningTarget {
    BACKUP,
    SALINAN_LOKAL,
    SUARA_QRIS
}

data class KasirWarningItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val actionLabel: String,
    val target: KasirWarningTarget
)

fun buildKasirWarnings(
    backupWarning: BackupWarningState,
    snapshotWarning: SnapshotWarningState,
    qrisSoundEnabled: Boolean,
    listenerConnected: Boolean
): List<KasirWarningItem> = buildList {
    when (backupWarning) {
        BackupWarningState.NOT_CONFIGURED -> add(
            KasirWarningItem(
                id = "backup_not_configured",
                title = "Backup cloud belum aktif",
                subtitle = "Masuk akun Google agar riwayat penjualan tersimpan aman.",
                actionLabel = "Atur",
                target = KasirWarningTarget.BACKUP
            )
        )
        BackupWarningState.OVERDUE_3_DAYS -> add(
            KasirWarningItem(
                id = "backup_overdue",
                title = "Backup cloud > 3 hari",
                subtitle = "Sudah lebih dari 3 hari sejak backup cloud terakhir berhasil.",
                actionLabel = "Backup",
                target = KasirWarningTarget.BACKUP
            )
        )
        BackupWarningState.NONE -> Unit
    }

    if (snapshotWarning == SnapshotWarningState.NO_FOLDER ||
        snapshotWarning == SnapshotWarningState.NO_FOLDER_AND_OVERDUE
    ) {
        add(
            KasirWarningItem(
                id = "snapshot_no_folder",
                title = "Folder salinan lokal belum dipilih",
                subtitle = "Salinan hilang jika aplikasi dihapus; pilih folder luar.",
                actionLabel = "Pilih folder",
                target = KasirWarningTarget.SALINAN_LOKAL
            )
        )
    }
    if (snapshotWarning == SnapshotWarningState.OVERDUE_3_DAYS ||
        snapshotWarning == SnapshotWarningState.NO_FOLDER_AND_OVERDUE
    ) {
        add(
            KasirWarningItem(
                id = "snapshot_overdue",
                title = "Salinan lokal > 3 hari",
                subtitle = "Belum ada salinan lokal baru dalam 3 hari terakhir.",
                actionLabel = "Salinan",
                target = KasirWarningTarget.SALINAN_LOKAL
            )
        )
    }

    if (qrisSoundEnabled && !listenerConnected) {
        add(
            KasirWarningItem(
                id = "qris_sound_inactive",
                title = "Suara QRIS tidak aktif",
                subtitle = "Akses notifikasi belum terhubung. Aktifkan kembali agar suara jalan.",
                actionLabel = "Periksa",
                target = KasirWarningTarget.SUARA_QRIS
            )
        )
    }
}

@androidx.compose.runtime.Immutable
data class KasirUiState(
    val settings: AppSettings = AppSettings(),
    val categories: List<CategoryEntity> = emptyList(),
    val selectedCategoryId: Long? = null,
    val menuItems: List<MenuItemWithVariantGroups> = emptyList(),
    val filteredMenuItems: List<MenuItemWithVariantGroups> = emptyList(),
    val cartLines: List<CartLineWithVariants> = emptyList(),
    val activeOrders: List<OrderWithLines> = emptyList(),
    val variantGroupsById: Map<Long, VariantGroupWithOptions> = emptyMap(),
    val estimatedCupsByMenuId: Map<Long, Int?> = emptyMap(),
    val backupWarning: BackupWarningState = BackupWarningState.NONE,
    val snapshotWarning: SnapshotWarningState = SnapshotWarningState.NONE,
    val promoEvaluation: com.example.data.promo.PromoEvaluationResult? = null,
    val disabledPromoIds: Set<Long> = emptySet(),
    val todayDayOpen: com.example.data.local.entity.DayOpenEntity? = null,
    val expectedKasCash: Long = 0L,
    val expectedKasQris: Long = 0L,
    val todayBusinessDate: String = "",
    val isCheckingOut: Boolean = false,
    val promoMenuItemIds: Set<Long> = emptySet()
) {
    val totalCartCups: Int get() = cartLines.sumOf { it.line.quantity }
    val cartQtyByMenuId: Map<Long, Int>
        get() = cartLines.groupBy { it.line.menuItemId }.mapValues { (_, lines) -> lines.sumOf { it.line.quantity } }
    val grossCartAmount: Long get() = cartLines.sumOf { it.lineTotal }
    val totalPromoDiscount: Long
        get() = if (settings.promoEnabled) (promoEvaluation?.totalDiscount ?: 0L) else 0L
    val totalCartAmount: Long
        get() = if (settings.promoEnabled && promoEvaluation != null) {
            promoEvaluation.netTotal
        } else {
            grossCartAmount
        }
}

sealed interface KasirEvent {
    data class OrderCompletedSnackbar(val orderId: Long, val orderNumber: Int) : KasirEvent
    data class CartLineRemovedSnackbar(val removedLine: CartLineWithVariants) : KasirEvent
    data class PaymentSuccess(
        val orderId: Long = 0L,
        val orderNumber: Int,
        val changeAmount: Long,
        val paymentMethod: String,
        val lowStockWarnings: List<String> = emptyList(),
        val matchedNotificationId: Long? = null
    ) : KasirEvent
    data class InfoMessage(val message: String) : KasirEvent
    data class ErrorMessage(val message: String) : KasirEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class KasirViewModel(
    private val posRepository: PosRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val selectedCategoryId = MutableStateFlow<Long?>(null)
    private val isCheckingOut = MutableStateFlow(false)
    private val disabledPromoIds = MutableStateFlow<Set<Long>>(emptySet())
    private val _events = MutableStateFlow<KasirEvent?>(null)
    val events: StateFlow<KasirEvent?> = _events

    private val promoDataFlow = combine(
        posRepository.observeAllPromos(),
        posRepository.observePromoGroupsWithItems(),
        disabledPromoIds
    ) { promos, groups, disabled ->
        PromoData(promos, groups, disabled)
    }

    private val baseDataFlow = combine(
        settingsRepository.settingsFlow,
        posRepository.observeVisibleCategories(),
        posRepository.observeVisibleMenuItems(),
        posRepository.observeCartLines(),
        posRepository.observeActiveOrders()
    ) { settings, categories, menuItems, cartLines, activeOrders ->
        BaseData(settings, categories, menuItems, cartLines, activeOrders)
    }

    private val stockDataFlow = combine(
        posRepository.observeActiveIngredients(),
        posRepository.observeAllRecipeLines(),
        posRepository.observeDefaultCupIngredients(),
        posRepository.observeAllVariantOptionIngredients()
    ) { ingredients, recipes, defaultCup, varIngs ->
        StockData(ingredients, recipes, defaultCup, varIngs)
    }

    private val kasDayOpenDataFlow = settingsRepository.settingsFlow
        .map { com.example.util.BusinessCalendar.businessDayKey(System.currentTimeMillis(), it.cutoffHour) }
        .distinctUntilChanged()
        .flatMapLatest { dayKey ->
            combine(
                posRepository.observeDayOpen(dayKey),
                posRepository.observeKasAccountBalances()
            ) { dayOpen, balances ->
                val cash = balances.firstOrNull { it.account == com.example.data.local.entity.KasAccount.CASH }?.balance ?: 0L
                val qris = balances.firstOrNull { it.account == com.example.data.local.entity.KasAccount.QRIS }?.balance ?: 0L
                KasDayOpenData(dayKey, dayOpen, cash, qris)
            }
        }

    val uiState: StateFlow<KasirUiState> = combine(
        baseDataFlow,
        posRepository.observeVariantGroups(),
        posRepository.observeLatestAckedAt(),
        stockDataFlow,
        promoDataFlow,
        kasDayOpenDataFlow,
        selectedCategoryId,
        isCheckingOut
    ) { values ->
        val base = values[0] as BaseData
        @Suppress("UNCHECKED_CAST")
        val variantGroups = values[1] as List<VariantGroupWithOptions>
        val latestAckedAt = values[2] as Long?
        val stockData = values[3] as StockData
        val promoData = values[4] as PromoData
        val kasOpenData = values[5] as KasDayOpenData
        val catId = values[6] as Long?
        val checkingOut = values[7] as Boolean

        val validCatId = if (catId != null && base.categories.any { it.id == catId }) catId else null
        val filtered = if (validCatId == null) {
            base.menuItems
        } else {
            base.menuItems.filter { it.item.categoryId == validCatId }
        }
        val threeDaysMillis = 3L * 24L * 60L * 60L * 1000L
        val now = System.currentTimeMillis()
        val lastServerAcked = listOfNotNull(base.settings.lastBackupAtMillis, latestAckedAt).maxOrNull()
        val backupWarningState = when {
            base.settings.googleAccountEmail.isNullOrBlank() || lastServerAcked == null ->
                BackupWarningState.NOT_CONFIGURED
            (now - lastServerAcked) > threeDaysMillis ->
                BackupWarningState.OVERDUE_3_DAYS
            else -> BackupWarningState.NONE
        }

        val noFolder = base.settings.snapshotFolderUri.isNullOrBlank()
        val lastSnap = base.settings.lastSnapshotAtMillis
        val snapOverdue = lastSnap == null || (now - lastSnap) > threeDaysMillis
        val snapshotWarningState = when {
            noFolder && snapOverdue -> SnapshotWarningState.NO_FOLDER_AND_OVERDUE
            noFolder -> SnapshotWarningState.NO_FOLDER
            snapOverdue -> SnapshotWarningState.OVERDUE_3_DAYS
            else -> SnapshotWarningState.NONE
        }

        val estimatedCupsByMenuId = if (base.settings.stockEnabled) {
            val ingredientsById = stockData.ingredients.associateBy { it.id }
            base.menuItems.associate { itemWithGroups ->
                itemWithGroups.item.id to StockAndHppCalculator.estimateRemainingCups(
                    itemWithGroups = itemWithGroups,
                    ingredientsById = ingredientsById,
                    recipeLines = stockData.recipes,
                    defaultCupIngredients = stockData.defaultCup,
                    variantOptionIngredients = stockData.varIngs
                )
            }
        } else {
            emptyMap()
        }

        val promoEval = if (base.settings.promoEnabled && base.cartLines.isNotEmpty()) {
            val groupItems = promoData.groups.associate { g ->
                g.group.id to g.items.map { it.menuItemId }.toSet()
            }
            val inputs = base.cartLines.map { cl ->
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
                promos = promoData.promos,
                groupItems = groupItems,
                nowMillis = now,
                cutoffHour = base.settings.cutoffHour,
                disabledPromoIds = promoData.disabledIds
            )
        } else {
            null
        }

        val promoItemIds = if (base.settings.promoEnabled) {
            val activeGroupIds = promoData.promos
                .filter { it.active }
                .flatMap { p -> listOf(p.buyGroupId, p.freeGroupId) }
                .toSet()
            promoData.groups
                .filter { it.group.id in activeGroupIds }
                .flatMap { g -> g.items.map { it.menuItemId } }
                .toSet()
        } else {
            emptySet()
        }

        KasirUiState(
            settings = base.settings,
            categories = base.categories,
            selectedCategoryId = validCatId,
            menuItems = base.menuItems,
            filteredMenuItems = filtered,
            cartLines = base.cartLines,
            activeOrders = base.activeOrders,
            variantGroupsById = variantGroups.associateBy { it.group.id },
            estimatedCupsByMenuId = estimatedCupsByMenuId,
            backupWarning = backupWarningState,
            snapshotWarning = snapshotWarningState,
            promoEvaluation = promoEval,
            disabledPromoIds = promoData.disabledIds,
            todayDayOpen = kasOpenData.dayOpen,
            expectedKasCash = kasOpenData.cashBalance,
            expectedKasQris = kasOpenData.qrisBalance,
            todayBusinessDate = kasOpenData.businessDate,
            isCheckingOut = checkingOut,
            promoMenuItemIds = promoItemIds
        )
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = KasirUiState()
        )

    fun selectCategory(categoryId: Long?) {
        selectedCategoryId.value = categoryId
    }

    fun addMenuItem(item: MenuItemWithVariantGroups) {
        viewModelScope.launch {
            posRepository.addMenuItemWithDefaults(item)
        }
    }

    fun addMenuItemWithVariants(
        item: MenuItemWithVariantGroups,
        selectedOptionsByGroupId: Map<Long, List<VariantOptionEntity>>
    ) {
        viewModelScope.launch {
            posRepository.addMenuItemWithSelectedVariants(item, selectedOptionsByGroupId)
        }
    }

    fun quickAddMenuItemById(menuItemId: Long) {
        val target = uiState.value.menuItems.firstOrNull { it.item.id == menuItemId } ?: return
        addMenuItem(target)
    }

    fun duplicateLastOrder() {
        viewModelScope.launch {
            val latest = posRepository.getLatestNonVoidedOrderWithLines()
            if (latest == null) {
                _events.value = KasirEvent.ErrorMessage("Belum ada pesanan sebelumnya")
                return@launch
            }
            val result = DuplicateOrderMapper.map(latest, uiState.value.menuItems)
            if (result.itemsToAdd.isEmpty()) {
                _events.value = KasirEvent.ErrorMessage(
                    "Menu pada pesanan ${com.example.util.formatOrderNumber(result.orderNumber)} sudah tidak tersedia"
                )
                return@launch
            }
            for (line in result.itemsToAdd) {
                repeat(line.quantity) {
                    posRepository.addMenuItemWithSelectedVariants(line.menuItem, line.selectedOptionsByGroupId)
                }
            }
            val skippedNotes = buildList {
                if (result.skippedItemCount > 0) add("${result.skippedItemCount} menu dilewati")
                if (result.skippedVariantCount > 0) add("${result.skippedVariantCount} varian dilewati")
            }
            val suffix = if (skippedNotes.isNotEmpty()) " (${skippedNotes.joinToString(", ")})" else ""
            _events.value = KasirEvent.InfoMessage(
                "Disalin dari pesanan ${com.example.util.formatOrderNumber(result.orderNumber)}$suffix"
            )
        }
    }

    suspend fun getOrderWithLinesById(orderId: Long): OrderWithLines? =
        posRepository.getOrderWithLinesById(orderId)

    fun disablePromo(promoId: Long) {
        disabledPromoIds.value = disabledPromoIds.value + promoId
    }

    fun restorePromo(promoId: Long) {
        disabledPromoIds.value = disabledPromoIds.value - promoId
    }

    fun recordDayOpen(
        countedCash: Long,
        countedQris: Long?,
        note: String?,
        createCorrection: Boolean
    ) {
        val state = uiState.value
        val dayKey = state.todayBusinessDate.ifBlank {
            com.example.util.BusinessCalendar.businessDayKey(System.currentTimeMillis(), state.settings.cutoffHour)
        }
        viewModelScope.launch {
            posRepository.recordDayOpen(
                businessDate = dayKey,
                countedCash = countedCash,
                countedQris = countedQris,
                note = note,
                createCorrection = createCorrection
            )
            _events.value = KasirEvent.ErrorMessage(
                if (createCorrection) "Kasir dibuka & koreksi selisih dicatat" else "Kasir hari ini dibuka"
            )
        }
    }

    fun incrementCartLine(line: CartLineWithVariants) {
        viewModelScope.launch {
            posRepository.updateCartQuantity(line, line.line.quantity + 1)
        }
    }

    fun decrementCartLine(line: CartLineWithVariants) {
        viewModelScope.launch {
            val nextQty = line.line.quantity - 1
            posRepository.updateCartQuantity(line, nextQty)
            if (nextQty <= 0) {
                _events.value = KasirEvent.CartLineRemovedSnackbar(line)
            }
        }
    }

    fun deleteCartLine(line: CartLineWithVariants) {
        viewModelScope.launch {
            posRepository.removeCartLine(line.line.id)
            _events.value = KasirEvent.CartLineRemovedSnackbar(line)
        }
    }

    fun undoRemoveCartLine(line: CartLineWithVariants) {
        viewModelScope.launch {
            posRepository.restoreCartLine(line)
        }
    }

    fun selectVariantOption(
        cartLine: CartLineWithVariants,
        groupWithOptions: VariantGroupWithOptions,
        option: VariantOptionEntity
    ) {
        viewModelScope.launch {
            posRepository.selectVariantOptionForCartLine(cartLine, groupWithOptions, option)
        }
    }

    fun markOrderCompleted(order: OrderWithLines) {
        viewModelScope.launch {
            posRepository.setOrderCompleted(order.order.id, true)
            _events.value = KasirEvent.OrderCompletedSnackbar(order.order.id, order.order.orderNumber)
        }
    }

    fun undoOrderCompleted(orderId: Long) {
        viewModelScope.launch {
            posRepository.setOrderCompleted(orderId, false)
        }
    }

    fun submitCashPayment(cashReceived: Long) {
        val state = uiState.value
        val total = state.totalCartAmount
        if (isCheckingOut.value || state.cartLines.isEmpty()) return
        if (cashReceived < total) {
            _events.value = KasirEvent.ErrorMessage("Uang diterima masih kurang")
            return
        }
        viewModelScope.launch {
            isCheckingOut.value = true
            try {
                val res = posRepository.checkoutCart(
                    paymentMethod = PaymentMethod.TUNAI,
                    cashReceived = cashReceived,
                    disabledPromoIds = disabledPromoIds.value
                )
                res.onSuccess { checkout ->
                    disabledPromoIds.value = emptySet()
                    _events.value = KasirEvent.PaymentSuccess(
                        orderId = checkout.orderId,
                        orderNumber = checkout.orderNumber,
                        changeAmount = cashReceived - total,
                        paymentMethod = PaymentMethod.TUNAI,
                        lowStockWarnings = checkout.lowStockWarnings.map {
                            "${it.name} menipis: sisa ${formatMilliUnits(it.stockQtyMilli)} ${it.unitLabel}"
                        }
                    )
                }.onFailure { err ->
                    _events.value = KasirEvent.ErrorMessage(err.message ?: "Gagal menyimpan pesanan")
                }
            } finally {
                isCheckingOut.value = false
            }
        }
    }

    fun submitQrisPayment(matchedNotificationId: Long? = null) {
        val state = uiState.value
        val total = state.totalCartAmount
        if (isCheckingOut.value || state.cartLines.isEmpty()) return
        viewModelScope.launch {
            isCheckingOut.value = true
            try {
                val res = posRepository.checkoutCart(
                    paymentMethod = PaymentMethod.QRIS,
                    cashReceived = total,
                    disabledPromoIds = disabledPromoIds.value
                )
                res.onSuccess { checkout ->
                    disabledPromoIds.value = emptySet()
                    val linkedNotifId = if (matchedNotificationId != null) {
                        posRepository.markQrisNotificationMatchedOrder(matchedNotificationId, checkout.orderId)
                        matchedNotificationId
                    } else {
                        posRepository.tryLateLinkQrisPayment(checkout.orderId, total)
                    }
                    _events.value = KasirEvent.PaymentSuccess(
                        orderId = checkout.orderId,
                        orderNumber = checkout.orderNumber,
                        changeAmount = 0L,
                        paymentMethod = PaymentMethod.QRIS,
                        lowStockWarnings = checkout.lowStockWarnings.map {
                            "${it.name} menipis: sisa ${formatMilliUnits(it.stockQtyMilli)} ${it.unitLabel}"
                        },
                        matchedNotificationId = linkedNotifId
                    )
                }.onFailure { err ->
                    _events.value = KasirEvent.ErrorMessage(err.message ?: "Gagal menyimpan pesanan")
                }
            } finally {
                isCheckingOut.value = false
            }
        }
    }

    fun consumeEvent() {
        _events.value = null
    }

    private data class BaseData(
        val settings: AppSettings,
        val categories: List<CategoryEntity>,
        val menuItems: List<MenuItemWithVariantGroups>,
        val cartLines: List<CartLineWithVariants>,
        val activeOrders: List<OrderWithLines>
    )

    private data class StockData(
        val ingredients: List<IngredientEntity>,
        val recipes: List<RecipeLineEntity>,
        val defaultCup: List<DefaultCupIngredientEntity>,
        val varIngs: List<VariantOptionIngredientEntity>
    )

    private data class PromoData(
        val promos: List<com.example.data.local.entity.PromoEntity>,
        val groups: List<com.example.data.local.entity.PromoGroupWithItems>,
        val disabledIds: Set<Long>
    )

    private data class KasDayOpenData(
        val businessDate: String,
        val dayOpen: com.example.data.local.entity.DayOpenEntity?,
        val cashBalance: Long,
        val qrisBalance: Long
    )

    class Factory(
        private val posRepository: PosRepository,
        private val settingsRepository: SettingsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return KasirViewModel(posRepository, settingsRepository) as T
        }
    }
}

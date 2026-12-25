package com.example.ui.kasir

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppSettings
import com.example.data.local.EditableOrderLine
import com.example.data.local.SettingsRepository
import com.example.data.local.entity.MenuItemWithVariantGroups
import com.example.data.local.entity.OrderLineVariantEntity
import com.example.data.local.entity.OrderWithLines
import com.example.data.local.entity.SelectionType
import com.example.data.local.entity.VariantGroupWithOptions
import com.example.data.local.entity.VariantOptionEntity
import com.example.data.repository.PosRepository
import com.example.util.BusinessCalendar
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class EditOrderUiState(
    val isLoading: Boolean = true,
    val originalOrder: OrderWithLines? = null,
    val draftLines: List<EditableOrderLine> = emptyList(),
    val menuItems: List<MenuItemWithVariantGroups> = emptyList(),
    val variantGroupsById: Map<Long, VariantGroupWithOptions> = emptyMap(),
    val settings: AppSettings = AppSettings(),
    val isEarlierBusinessDay: Boolean = false,
    val isDayAlreadyClosed: Boolean = false,
    val note: String = "",
    val isSaving: Boolean = false,
    val errorMessage: String? = null
) {
    val totalBefore: Long
        get() = originalOrder?.order?.totalAmount ?: 0L

    val totalAfter: Long
        get() = draftLines.sumOf { it.effectiveLineTotal }

    val difference: Long
        get() = totalAfter - totalBefore

    val hasAnyChanges: Boolean
        get() {
            val orig = originalOrder ?: return false
            if (orig.lines.size != draftLines.size) return true
            if (totalAfter != totalBefore) return true
            return orig.lines.zip(draftLines).any { (oldL, newL) ->
                oldL.line.menuItemId != newL.menuItemId ||
                    oldL.line.quantity != newL.quantity ||
                    EditableOrderLine.buildSignature(oldL.variants) != newL.variantSignature
            }
        }
}

sealed interface EditOrderEvent {
    data object SavedAndClose : EditOrderEvent
    data object VoidedAndClose : EditOrderEvent
    data class Error(val message: String) : EditOrderEvent
}

class EditOrderViewModel(
    private val orderId: Long,
    private val posRepository: PosRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private var nextTempId = 1L
    private val _isLoading = MutableStateFlow(true)
    private val _originalOrder = MutableStateFlow<OrderWithLines?>(null)
    private val _draftLines = MutableStateFlow<List<EditableOrderLine>>(emptyList())
    private val _isEarlierDay = MutableStateFlow(false)
    private val _isClosed = MutableStateFlow(false)
    private val _note = MutableStateFlow("")
    private val _isSaving = MutableStateFlow(false)
    private val _error = MutableStateFlow<String?>(null)

    private val _events = MutableStateFlow<EditOrderEvent?>(null)
    val events: StateFlow<EditOrderEvent?> = _events

    private val menuBundle = combine(
        posRepository.observeVisibleMenuItems(),
        posRepository.observeVariantGroups(),
        settingsRepository.settingsFlow
    ) { menu, groups, settings ->
        Triple(menu, groups.associateBy { it.group.id }, settings)
    }

    private val metaFlagsPart1 = combine(
        _isLoading,
        _isEarlierDay,
        _isClosed
    ) { isLoading, isEarlierDay, isClosed ->
        Triple(isLoading, isEarlierDay, isClosed)
    }

    private val metaFlagsPart2 = combine(
        _note,
        _isSaving,
        _error
    ) { note, isSaving, error ->
        Triple(note, isSaving, error)
    }

    private val metaBundle = combine(metaFlagsPart1, metaFlagsPart2) { (isLoading, isEarlierDay, isClosed), (note, isSaving, error) ->
        MetaFlags(
            isLoading = isLoading,
            isEarlierDay = isEarlierDay,
            isClosed = isClosed,
            note = note,
            isSaving = isSaving,
            error = error
        )
    }

    val uiState: StateFlow<EditOrderUiState> = combine(
        _originalOrder,
        _draftLines,
        menuBundle,
        metaBundle
    ) { order, drafts, (menu, groupsById, settings), meta ->
        EditOrderUiState(
            isLoading = meta.isLoading,
            originalOrder = order,
            draftLines = drafts,
            menuItems = menu,
            variantGroupsById = groupsById,
            settings = settings,
            isEarlierBusinessDay = meta.isEarlierDay,
            isDayAlreadyClosed = meta.isClosed,
            note = meta.note,
            isSaving = meta.isSaving,
            errorMessage = meta.error
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = EditOrderUiState()
    )

    init {
        viewModelScope.launch {
            val loaded = posRepository.getOrderWithLinesById(orderId)
            val settings = settingsRepository.getSnapshot()
            val todayKey = BusinessCalendar.businessDayKey(System.currentTimeMillis(), settings.cutoffHour)
            if (loaded == null) {
                _error.value = "Pesanan tidak ditemukan"
                _isLoading.value = false
                return@launch
            }
            val closed = posRepository.getDailyCloseOnce(loaded.order.businessDayKey) != null
            _originalOrder.value = loaded
            _draftLines.value = loaded.lines.map { lwv ->
                EditableOrderLine.fromOrderLine(lwv, nextTempId++)
            }
            _isEarlierDay.value = loaded.order.businessDayKey < todayKey
            _isClosed.value = closed
            _isLoading.value = false
        }
    }

    fun setNote(value: String) {
        _note.value = value
    }

    fun incrementLine(tempId: Long) {
        _draftLines.value = _draftLines.value.map { line ->
            if (line.tempId == tempId) line.copy(quantity = line.quantity + 1) else line
        }
    }

    fun decrementLine(tempId: Long) {
        _draftLines.value = _draftLines.value.mapNotNull { line ->
            if (line.tempId == tempId) {
                if (line.quantity <= 1) null else line.copy(quantity = line.quantity - 1)
            } else line
        }
    }

    fun removeLine(tempId: Long) {
        _draftLines.value = _draftLines.value.filterNot { it.tempId == tempId }
    }

    fun addMenuItem(itemWithGroups: MenuItemWithVariantGroups) {
        val defaultVars = PosRepository.buildDefaultVariants(itemWithGroups.variantGroups).map { v ->
            OrderLineVariantEntity(
                orderLineId = 0L,
                variantGroupId = v.variantGroupId,
                variantOptionId = v.variantOptionId,
                groupNameSnapshot = v.groupName,
                optionNameSnapshot = v.optionName,
                priceDeltaSnapshot = v.priceDelta
            )
        }
        val sig = EditableOrderLine.buildSignature(defaultVars)
        val current = _draftLines.value
        val matchIdx = current.indexOfFirst {
            it.menuItemId == itemWithGroups.item.id &&
                it.variantSignature == sig &&
                it.originalLineId == null
        }
        if (matchIdx >= 0) {
            _draftLines.value = current.mapIndexed { idx, line ->
                if (idx == matchIdx) line.copy(quantity = line.quantity + 1) else line
            }
        } else {
            _draftLines.value = current + EditableOrderLine(
                tempId = nextTempId++,
                originalLineId = null,
                menuItemId = itemWithGroups.item.id,
                itemName = itemWithGroups.item.name,
                currentBasePrice = itemWithGroups.item.price,
                quantity = 1,
                variants = defaultVars,
                stockPreservedFromOriginal = false
            )
        }
    }

    fun selectVariantOption(
        tempId: Long,
        groupWithOptions: VariantGroupWithOptions,
        option: VariantOptionEntity
    ) {
        _draftLines.value = _draftLines.value.map { line ->
            if (line.tempId != tempId) return@map line
            val vars = line.variants.toMutableList()
            if (groupWithOptions.group.selectionType == SelectionType.SINGLE) {
                vars.removeAll { it.variantGroupId == groupWithOptions.group.id }
                vars.add(
                    OrderLineVariantEntity(
                        orderLineId = 0L,
                        variantGroupId = groupWithOptions.group.id,
                        variantOptionId = option.id,
                        groupNameSnapshot = groupWithOptions.group.name,
                        optionNameSnapshot = option.name,
                        priceDeltaSnapshot = option.priceDelta
                    )
                )
            } else {
                val idx = vars.indexOfFirst {
                    it.variantGroupId == groupWithOptions.group.id && it.variantOptionId == option.id
                }
                if (idx >= 0) {
                    vars.removeAt(idx)
                } else {
                    vars.add(
                        OrderLineVariantEntity(
                            orderLineId = 0L,
                            variantGroupId = groupWithOptions.group.id,
                            variantOptionId = option.id,
                            groupNameSnapshot = groupWithOptions.group.name,
                            optionNameSnapshot = option.name,
                            priceDeltaSnapshot = option.priceDelta
                        )
                    )
                }
            }
            val newSig = EditableOrderLine.buildSignature(vars)
            val preserved = line.originalLineId != null &&
                line.originalMenuItemId == line.menuItemId &&
                line.originalVariantSignature == newSig
            line.copy(
                variants = vars,
                stockPreservedFromOriginal = preserved
            )
        }
    }

    fun voidBecauseEmpty(reason: String?) {
        val order = _originalOrder.value ?: return
        viewModelScope.launch {
            _isSaving.value = true
            try {
                posRepository.voidOrder(
                    orderId = order.order.id,
                    reason = reason?.trim()?.ifEmpty { null } ?: "Semua item dihapus saat edit"
                )
                _events.value = EditOrderEvent.VoidedAndClose
            } catch (e: Exception) {
                _events.value = EditOrderEvent.Error("Gagal membatalkan pesanan: ${e.message ?: ""}")
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun commitEdit(
        settlementAccount: String?,
        settlementTendered: Long?,
        matchedNotificationId: Long? = null
    ) {
        val order = _originalOrder.value ?: return
        val drafts = _draftLines.value
        if (drafts.isEmpty()) return
        viewModelScope.launch {
            _isSaving.value = true
            try {
                val plan = posRepository.buildOrderEditPlan(order, drafts)
                val saved = posRepository.applyOrderEdit(
                    order = order,
                    plan = plan,
                    note = _note.value.trim().ifEmpty { null },
                    settlementAccount = settlementAccount,
                    settlementTendered = settlementTendered
                )
                if (saved) {
                    if (plan.diffAmount > 0L && settlementAccount == com.example.data.local.entity.KasAccount.QRIS && matchedNotificationId == null) {
                        posRepository.tryLateLinkQrisPayment(order.order.id, plan.diffAmount)
                    }
                    _events.value = EditOrderEvent.SavedAndClose
                } else {
                    _events.value = EditOrderEvent.Error("Pesanan sudah dibatalkan atau tidak berubah")
                }
            } catch (e: Exception) {
                _events.value = EditOrderEvent.Error("Gagal menyimpan perubahan: ${e.message ?: ""}")
            } finally {
                _isSaving.value = false
            }
        }
    }

    fun consumeEvent() {
        _events.value = null
    }

    private data class MetaFlags(
        val isLoading: Boolean,
        val isEarlierDay: Boolean,
        val isClosed: Boolean,
        val note: String,
        val isSaving: Boolean,
        val error: String?
    )

    class Factory(
        private val orderId: Long,
        private val posRepository: PosRepository,
        private val settingsRepository: SettingsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return EditOrderViewModel(orderId, posRepository, settingsRepository) as T
        }
    }
}

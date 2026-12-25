package com.example.ui.pesanan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppSettings
import com.example.data.local.SettingsRepository
import com.example.data.local.entity.OrderEditEntity
import com.example.data.local.entity.OrderWithLines
import com.example.data.local.entity.PaymentMethod
import com.example.data.repository.PosRepository
import com.example.util.BusinessCalendar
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

enum class PesananSegment(val label: String) {
    BERJALAN("Berjalan"),
    HARI_INI("Hari ini"),
    RIWAYAT("Riwayat")
}

enum class PesananFilter(val label: String) {
    TUNAI("Tunai"),
    QRIS("QRIS"),
    DIEDIT("Diedit"),
    VOID("Void")
}

@androidx.compose.runtime.Immutable
data class PesananUiState(
    val settings: AppSettings = AppSettings(),
    val segment: PesananSegment = PesananSegment.BERJALAN,
    val selectedDateKey: String = "",
    val todayDateKey: String = "",
    val activeFilters: Set<PesananFilter> = emptySet(),
    val activeOrders: List<OrderWithLines> = emptyList(),
    val todayOrders: List<OrderWithLines> = emptyList(),
    val historyOrders: List<OrderWithLines> = emptyList(),
    val selectedOrder: OrderWithLines? = null,
    val selectedOrderEdits: List<OrderEditEntity> = emptyList()
) {
    val displayedOrders: List<OrderWithLines>
        get() {
            val base = when (segment) {
                PesananSegment.BERJALAN -> activeOrders
                PesananSegment.HARI_INI -> todayOrders
                PesananSegment.RIWAYAT -> historyOrders
            }
            return filterOrders(base, activeFilters)
        }
}

fun filterOrders(
    orders: List<OrderWithLines>,
    activeFilters: Set<PesananFilter>
): List<OrderWithLines> {
    if (activeFilters.isEmpty()) return orders
    return orders.filter { o ->
        activeFilters.all { f ->
            when (f) {
                PesananFilter.TUNAI -> o.order.paymentMethod == PaymentMethod.TUNAI
                PesananFilter.QRIS -> o.order.paymentMethod == PaymentMethod.QRIS
                PesananFilter.DIEDIT -> o.order.editCount > 0
                PesananFilter.VOID -> o.order.isVoided
            }
        }
    }
}

sealed interface PesananEvent {
    data class Message(val text: String) : PesananEvent
    data class CompletedUndo(val orderId: Long, val orderNumber: Int) : PesananEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class PesananViewModel(
    private val posRepository: PosRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val segmentFlow = MutableStateFlow(PesananSegment.BERJALAN)
    private val selectedDateKeyFlow = MutableStateFlow<String?>(null)
    private val activeFiltersFlow = MutableStateFlow<Set<PesananFilter>>(emptySet())
    private val selectedOrderIdFlow = MutableStateFlow<Long?>(null)
    private val _events = MutableStateFlow<PesananEvent?>(null)
    val events: StateFlow<PesananEvent?> = _events

    private val cutoffFlow = settingsRepository.settingsFlow
        .map { it.cutoffHour }
        .distinctUntilChanged()

    private val todayOrdersFlow = cutoffFlow.flatMapLatest { cutoff ->
        val todayKey = BusinessCalendar.businessDayKey(System.currentTimeMillis(), cutoff)
        val (start, end) = BusinessCalendar.businessDayRangeMillis(todayKey, cutoff)
        posRepository.observeOrdersInPeriod(start, end).map { orders -> todayKey to orders }
    }

    private val historyOrdersFlow = combine(cutoffFlow, selectedDateKeyFlow) { cutoff, chosen ->
        val todayKey = BusinessCalendar.businessDayKey(System.currentTimeMillis(), cutoff)
        val target = chosen ?: BusinessCalendar.shiftBusinessDayKey(todayKey, -1)
        cutoff to target
    }.distinctUntilChanged().flatMapLatest { (cutoff, targetKey) ->
        val (start, end) = BusinessCalendar.businessDayRangeMillis(targetKey, cutoff)
        posRepository.observeOrdersInPeriod(start, end).map { orders -> targetKey to orders }
    }

    private val selectedOrderEditsFlow = selectedOrderIdFlow.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else posRepository.observeEditsForOrder(id)
    }

    val uiState: StateFlow<PesananUiState> = combine(
        settingsRepository.settingsFlow,
        segmentFlow,
        activeFiltersFlow,
        posRepository.observeActiveOrders(),
        todayOrdersFlow,
        historyOrdersFlow,
        selectedOrderIdFlow,
        selectedOrderEditsFlow
    ) { values ->
        val settings = values[0] as AppSettings
        val segment = values[1] as PesananSegment
        @Suppress("UNCHECKED_CAST")
        val filters = values[2] as Set<PesananFilter>
        @Suppress("UNCHECKED_CAST")
        val active = values[3] as List<OrderWithLines>
        @Suppress("UNCHECKED_CAST")
        val todayPair = values[4] as Pair<String, List<OrderWithLines>>
        @Suppress("UNCHECKED_CAST")
        val historyPair = values[5] as Pair<String, List<OrderWithLines>>
        val selId = values[6] as Long?
        @Suppress("UNCHECKED_CAST")
        val edits = values[7] as List<OrderEditEntity>

        val allKnown = active + todayPair.second + historyPair.second
        val selOrder = if (selId != null) allKnown.firstOrNull { it.order.id == selId } else null

        PesananUiState(
            settings = settings,
            segment = segment,
            todayDateKey = todayPair.first,
            selectedDateKey = historyPair.first,
            activeFilters = filters,
            activeOrders = active,
            todayOrders = todayPair.second.sortedByDescending { it.order.createdAtMillis },
            historyOrders = historyPair.second.sortedByDescending { it.order.createdAtMillis },
            selectedOrder = selOrder,
            selectedOrderEdits = edits.sortedByDescending { it.editedAtMillis }
        )
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = PesananUiState()
        )

    fun selectSegment(segment: PesananSegment) {
        segmentFlow.value = segment
    }

    fun toggleFilter(filter: PesananFilter) {
        val current = activeFiltersFlow.value
        activeFiltersFlow.value = if (filter in current) current - filter else current + filter
    }

    fun clearFilters() {
        activeFiltersFlow.value = emptySet()
    }

    fun shiftHistoryDate(deltaDays: Int) {
        val cutoff = uiState.value.settings.cutoffHour
        val base = uiState.value.selectedDateKey.ifBlank {
            BusinessCalendar.businessDayKey(System.currentTimeMillis(), cutoff)
        }
        selectedDateKeyFlow.value = BusinessCalendar.shiftBusinessDayKey(base, deltaDays)
    }

    fun selectHistoryDateKey(dayKey: String) {
        selectedDateKeyFlow.value = dayKey
    }

    fun openOrderDetail(orderId: Long) {
        selectedOrderIdFlow.value = orderId
    }

    fun openOrderByIdDeepLink(orderId: Long) {
        viewModelScope.launch {
            val found = posRepository.getOrderWithLinesById(orderId)
            if (found != null) {
                selectedDateKeyFlow.value = found.order.businessDayKey
                segmentFlow.value = if (found.order.businessDayKey == uiState.value.todayDateKey) {
                    PesananSegment.HARI_INI
                } else {
                    PesananSegment.RIWAYAT
                }
                selectedOrderIdFlow.value = orderId
            }
        }
    }

    fun dismissOrderDetail() {
        selectedOrderIdFlow.value = null
    }

    fun markCompleted(order: OrderWithLines, completed: Boolean) {
        viewModelScope.launch {
            posRepository.setOrderCompleted(order.order.id, completed)
            if (completed) {
                _events.value = PesananEvent.CompletedUndo(order.order.id, order.order.orderNumber)
            } else {
                _events.value = PesananEvent.Message("Pesanan dikembalikan ke Berjalan")
            }
        }
    }

    fun undoCompleted(orderId: Long) {
        viewModelScope.launch {
            posRepository.setOrderCompleted(orderId, false)
        }
    }

    fun changePaymentMethod(orderId: Long, newMethod: String) {
        viewModelScope.launch {
            posRepository.changeOrderPaymentMethod(orderId, newMethod)
            _events.value = PesananEvent.Message("Metode pembayaran diubah ke $newMethod")
        }
    }

    fun voidOrder(orderId: Long, reason: String?) {
        viewModelScope.launch {
            posRepository.voidOrder(orderId, reason?.trim()?.ifEmpty { null })
            selectedOrderIdFlow.value = null
            _events.value = PesananEvent.Message("Pesanan dibatalkan (void)")
        }
    }

    fun consumeEvent() {
        _events.value = null
    }

    class Factory(
        private val posRepository: PosRepository,
        private val settingsRepository: SettingsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return PesananViewModel(posRepository, settingsRepository) as T
        }
    }
}

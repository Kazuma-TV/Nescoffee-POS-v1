package com.example.ui.kas

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppSettings
import com.example.data.local.KasBalanceCalculator
import com.example.data.local.KasPeriodAccountSummary
import com.example.data.local.SettingsRepository
import com.example.data.local.entity.KasAccount
import com.example.data.local.entity.KasEntryEditEntity
import com.example.data.local.entity.KasEntryEntity
import com.example.data.local.entity.KasEntryType
import com.example.data.repository.PosRepository
import com.example.util.BusinessCalendar
import com.example.util.formatDateShort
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class KasPeriod(val label: String) {
    HARI_INI("Hari ini"),
    TUJUH_HARI("7 hari"),
    BULAN_INI("Bulan ini"),
    KUSTOM("Kustom")
}

@androidx.compose.runtime.Immutable
data class KasUiState(
    val settings: AppSettings = AppSettings(),
    val cashBalance: Long = 0L,
    val qrisBalance: Long = 0L,
    val period: KasPeriod = KasPeriod.HARI_INI,
    val periodTitle: String = "",
    val cashSummary: KasPeriodAccountSummary = KasPeriodAccountSummary(
        account = KasAccount.CASH,
        openingBalance = 0L,
        salesIn = 0L,
        outflowExpenseAndStock = 0L,
        payrollOut = 0L,
        manualNet = 0L,
        transferNet = 0L,
        closingBalance = 0L
    ),
    val qrisSummary: KasPeriodAccountSummary = KasPeriodAccountSummary(
        account = KasAccount.QRIS,
        openingBalance = 0L,
        salesIn = 0L,
        outflowExpenseAndStock = 0L,
        payrollOut = 0L,
        manualNet = 0L,
        transferNet = 0L,
        closingBalance = 0L
    ),
    val accountFilter: String? = null,
    val typeFilter: String? = null,
    val filteredEntries: List<KasEntryEntity> = emptyList(),
    val selectedEntry: KasEntryEntity? = null,
    val selectedEntryEdits: List<KasEntryEditEntity> = emptyList()
) {
    val totalBalance: Long get() = cashBalance + qrisBalance
}

sealed interface KasEvent {
    data class Message(val text: String) : KasEvent
    data class OpenOrderSource(val orderId: Long) : KasEvent
    data class OpenExpenseSource(val expenseId: Long) : KasEvent
    data class OpenPayrollPayoutSource(val payoutId: Long) : KasEvent
}

@OptIn(ExperimentalCoroutinesApi::class)
class KasViewModel(
    private val posRepository: PosRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val selectedPeriod = MutableStateFlow(KasPeriod.HARI_INI)
    private val customRange = MutableStateFlow<Pair<Long, Long>?>(null)
    private val accountFilter = MutableStateFlow<String?>(null)
    private val typeFilter = MutableStateFlow<String?>(null)
    private val selectedEntryId = MutableStateFlow<Long?>(null)
    private val _events = MutableStateFlow<KasEvent?>(null)
    val events: StateFlow<KasEvent?> = _events

    private val entryEditsFlow = selectedEntryId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else posRepository.observeKasEntryEdits(id)
    }

    private val filterFlow = combine(
        selectedPeriod,
        customRange,
        accountFilter,
        typeFilter
    ) { period, custom, acc, type ->
        KasFilters(period, custom, acc, type)
    }

    private val selectionFlow = combine(
        selectedEntryId,
        entryEditsFlow
    ) { id, edits ->
        id to edits
    }

    val uiState: StateFlow<KasUiState> = combine(
        settingsRepository.settingsFlow,
        posRepository.observeKasAccountBalances(),
        posRepository.observeActiveKasEntries(),
        filterFlow,
        selectionFlow
    ) { values ->
        val settings = values[0] as AppSettings
        @Suppress("UNCHECKED_CAST")
        val balances = values[1] as List<com.example.data.local.dao.AccountBalanceRow>
        @Suppress("UNCHECKED_CAST")
        val entries = values[2] as List<KasEntryEntity>
        val filters = values[3] as KasFilters
        @Suppress("UNCHECKED_CAST")
        val selection = values[4] as Pair<Long?, List<KasEntryEditEntity>>

        val balanceMap = balances.associate { it.account to it.balance }
        val cashBal = balanceMap[KasAccount.CASH] ?: 0L
        val qrisBal = balanceMap[KasAccount.QRIS] ?: 0L

        val (startMillis, endMillis, title) = computePeriodRange(filters.period, filters.customRange, settings.cutoffHour)
        val cashSummary = KasBalanceCalculator.computePeriodSummary(KasAccount.CASH, entries, startMillis, endMillis)
        val qrisSummary = KasBalanceCalculator.computePeriodSummary(KasAccount.QRIS, entries, startMillis, endMillis)

        val filtered = entries.filter { e ->
            e.createdAtMillis in startMillis until endMillis &&
                (filters.accountFilter == null || e.account == filters.accountFilter) &&
                (filters.typeFilter == null || matchesTypeFilter(e.type, filters.typeFilter))
        }

        val selectedEntry = selection.first?.let { id -> entries.firstOrNull { it.id == id } }

        KasUiState(
            settings = settings,
            cashBalance = cashBal,
            qrisBalance = qrisBal,
            period = filters.period,
            periodTitle = title,
            cashSummary = cashSummary,
            qrisSummary = qrisSummary,
            accountFilter = filters.accountFilter,
            typeFilter = filters.typeFilter,
            filteredEntries = filtered,
            selectedEntry = selectedEntry,
            selectedEntryEdits = selection.second
        )
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = KasUiState()
        )

    private fun matchesTypeFilter(entryType: String, filter: String): Boolean = when (filter) {
        "TRANSFER" -> entryType == KasEntryType.TRANSFER_MASUK ||
            entryType == KasEntryType.TRANSFER_KELUAR ||
            entryType == KasEntryType.BIAYA
        else -> entryType == filter
    }

    fun selectPeriod(period: KasPeriod) {
        selectedPeriod.value = period
    }

    fun setCustomRange(startUtcMillis: Long, endUtcMillis: Long) {
        customRange.value = minOf(startUtcMillis, endUtcMillis) to maxOf(startUtcMillis, endUtcMillis)
        selectedPeriod.value = KasPeriod.KUSTOM
    }

    fun setAccountFilter(account: String?) {
        accountFilter.value = account
    }

    fun setTypeFilter(type: String?) {
        typeFilter.value = type
    }

    fun openEntry(entry: KasEntryEntity) {
        if (KasEntryType.isSystem(entry.type)) {
            when {
                entry.orderId != null -> _events.value = KasEvent.OpenOrderSource(entry.orderId)
                entry.expenseId != null -> _events.value = KasEvent.OpenExpenseSource(entry.expenseId)
                entry.type == KasEntryType.GAJI && entry.payrollPayoutId != null ->
                    _events.value = KasEvent.OpenPayrollPayoutSource(entry.payrollPayoutId)
                else -> _events.value = KasEvent.Message("Buka tab Stok untuk melihat mutasi belanja bahan.")
            }
        } else {
            selectedEntryId.value = entry.id
        }
    }

    fun closeEntryDialog() {
        selectedEntryId.value = null
    }

    fun addManualEntry(account: String, amountAbs: Long, isDeposit: Boolean, note: String) {
        if (amountAbs <= 0L) return
        viewModelScope.launch {
            posRepository.addManualKasEntry(
                account = account,
                amountAbs = amountAbs,
                isDeposit = isDeposit,
                note = note.ifBlank { if (isDeposit) "Tambah saldo" else "Ambil saldo" }
            )
            _events.value = KasEvent.Message(
                if (isDeposit) "Penambahan saldo dicatat" else "Pengambilan saldo dicatat"
            )
        }
    }

    fun transfer(fromAccount: String, toAccount: String, amount: Long, adminFee: Long, note: String) {
        if (amount <= 0L || fromAccount == toAccount) return
        viewModelScope.launch {
            posRepository.transferBetweenKasAccounts(fromAccount, toAccount, amount, adminFee, note)
            _events.value = KasEvent.Message("Transfer saldo berhasil dicatat")
        }
    }

    fun correctBalance(account: String, actualAmount: Long, note: String) {
        viewModelScope.launch {
            val id = posRepository.correctKasBalance(account, actualAmount, note)
            _events.value = if (id != null) {
                KasEvent.Message("Koreksi saldo disimpan")
            } else {
                KasEvent.Message("Saldo sudah cocok, tidak perlu koreksi")
            }
        }
    }

    fun editManualEntry(entryId: Long, newAccount: String, newAmountAbs: Long, newNote: String) {
        viewModelScope.launch {
            val ok = posRepository.editManualKasEntry(entryId, newAccount, newAmountAbs, newNote)
            selectedEntryId.value = null
            _events.value = if (ok) {
                KasEvent.Message("Catatan kas diperbarui")
            } else {
                KasEvent.Message("Catatan sistem tidak bisa diedit langsung")
            }
        }
    }

    fun deleteManualEntry(entryId: Long) {
        viewModelScope.launch {
            val ok = posRepository.softDeleteManualKasEntry(entryId)
            selectedEntryId.value = null
            _events.value = if (ok) {
                KasEvent.Message("Catatan kas dihapus")
            } else {
                KasEvent.Message("Catatan sistem tidak bisa dihapus langsung")
            }
        }
    }

    fun consumeEvent() {
        _events.value = null
    }

    private fun computePeriodRange(
        period: KasPeriod,
        custom: Pair<Long, Long>?,
        cutoffHour: Int
    ): Triple<Long, Long, String> {
        val tz = TimeZone.getDefault()
        val now = System.currentTimeMillis()
        val todayKey = BusinessCalendar.businessDayKey(now, cutoffHour, tz)
        val todayStart = BusinessCalendar.calendarForBusinessDayStart(todayKey, cutoffHour, tz)

        return when (period) {
            KasPeriod.HARI_INI -> {
                val end = (todayStart.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
                Triple(todayStart.timeInMillis, end.timeInMillis, "Hari ini (${formatDateShort(todayStart.timeInMillis)})")
            }
            KasPeriod.TUJUH_HARI -> {
                val start = (todayStart.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -6) }
                val end = (todayStart.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
                Triple(start.timeInMillis, end.timeInMillis, "${formatDateShort(start.timeInMillis)} – ${formatDateShort(todayStart.timeInMillis)}")
            }
            KasPeriod.BULAN_INI -> {
                val start = (todayStart.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
                val end = (start.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
                val title = com.example.util.formatMonthYear(start.timeInMillis, tz)
                Triple(start.timeInMillis, end.timeInMillis, title)
            }
            KasPeriod.KUSTOM -> {
                val s = custom?.first?.let { BusinessCalendar.utcMillisToLocalBusinessStart(it, cutoffHour, tz) }
                    ?: todayStart.timeInMillis
                val e = custom?.second?.let {
                    Calendar.getInstance(tz).apply {
                        timeInMillis = BusinessCalendar.utcMillisToLocalBusinessStart(it, cutoffHour, tz)
                        add(Calendar.DAY_OF_MONTH, 1)
                    }.timeInMillis
                } ?: (todayStart.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis
                Triple(s, e, "${formatDateShort(s)} – ${formatDateShort(e - 86_400_000L)}")
            }
        }
    }

    private data class KasFilters(
        val period: KasPeriod,
        val customRange: Pair<Long, Long>?,
        val accountFilter: String?,
        val typeFilter: String?
    )

    class Factory(
        private val posRepository: PosRepository,
        private val settingsRepository: SettingsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return KasViewModel(posRepository, settingsRepository) as T
        }
    }
}

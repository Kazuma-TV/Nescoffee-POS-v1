package com.example.ui.karyawan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppSettings
import com.example.data.local.DailyProfitSnapshot
import com.example.data.local.PayrollAdjustmentDraft
import com.example.data.local.PayrollCalculator
import com.example.data.local.PayrollComputationResult
import com.example.data.local.PayrollPeriodPreset
import com.example.data.local.SettingsRepository
import com.example.data.local.entity.EmployeeEntity
import com.example.data.local.entity.KasAccount
import com.example.data.local.entity.PayrollPayoutWithAdjustments
import com.example.data.local.entity.PayrollPeriodType
import com.example.data.local.entity.PayrollStatus
import com.example.data.repository.PosRepository
import com.example.util.BusinessCalendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PayoutDetailState(
    val payoutWithAdjustments: PayrollPayoutWithAdjustments,
    val employeeName: String,
    val workedDates: List<String>,
    val recomputedBaseProfit: Long,
    val profitDiff: Long,
    val readOnlyMode: Boolean = false
)

data class PeriodPreviewState(
    val preset: PayrollPeriodPreset = PayrollPeriodPreset.MINGGU_INI,
    val periodStart: String = "",
    val periodEnd: String = "",
    val dailySnapshots: List<DailyProfitSnapshot> = emptyList(),
    val isLoading: Boolean = false
) {
    val totalBaseProfit: Long get() = dailySnapshots.sumOf { it.baseProfit }
    val cupsWithoutHpp: Int get() = dailySnapshots.sumOf { it.cupsWithoutHpp }
    val hasUnclosedOrToday: Boolean get() = dailySnapshots.any { !it.isClosed }
}

data class CalculationDraftState(
    val employee: EmployeeEntity,
    val preset: PayrollPeriodPreset,
    val periodStart: String,
    val periodEnd: String,
    val dailySnapshots: List<DailyProfitSnapshot> = emptyList(),
    val checkedDates: Set<String> = emptySet(),
    val adjustments: List<PayrollAdjustmentDraft> = emptyList(),
    val paidFrom: String = KasAccount.CASH,
    val note: String = "",
    val overlappingPaidDates: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val isSaving: Boolean = false
) {
    val allDatesInRange: List<String> get() = dailySnapshots.map { it.businessDate }
    val selectedSnapshots: List<DailyProfitSnapshot>
        get() = dailySnapshots.filter { it.businessDate in checkedDates }
    val baseProfit: Long get() = selectedSnapshots.sumOf { it.baseProfit }
    val cupsWithoutHpp: Int get() = selectedSnapshots.sumOf { it.cupsWithoutHpp }
    val hasUnclosedDay: Boolean get() = selectedSnapshots.any { !it.isClosed }

    fun compute(rounding: String): PayrollComputationResult =
        PayrollCalculator.computePayout(
            baseProfit = baseProfit,
            percentBp = employee.defaultPercentBp,
            rounding = rounding,
            adjustments = adjustments
        )
}

data class KaryawanUiState(
    val settings: AppSettings = AppSettings(),
    val employees: List<EmployeeEntity> = emptyList(),
    val allPayouts: List<PayrollPayoutWithAdjustments> = emptyList(),
    val totalPaidByEmployee: Map<Long, Long> = emptyMap(),
    val cashBalance: Long = 0L,
    val qrisBalance: Long = 0L,
    val periodPreview: PeriodPreviewState = PeriodPreviewState(),
    val calculationDraft: CalculationDraftState? = null,
    val payoutDetail: PayoutDetailState? = null
) {
    val activeEmployees: List<EmployeeEntity> get() = employees.filter { !it.archived }
    val archivedEmployees: List<EmployeeEntity> get() = employees.filter { it.archived }
    val totalActivePercentBp: Long get() = activeEmployees.sumOf { it.defaultPercentBp }
    val kasActive: Boolean get() = settings.kasEnabled && settings.kasStartAtMillis != null

    fun employeeTotals(employeeId: Long, todayKey: String): Triple<Long, Long, Long> {
        val monthPrefix = todayKey.take(7)
        val yearPrefix = todayKey.take(4)
        val paid = allPayouts.filter { it.payout.employeeId == employeeId && it.payout.status == PayrollStatus.PAID }
        val allTime = paid.sumOf { it.payout.finalAmount }
        val thisMonth = paid.filter { it.payout.businessDate.startsWith(monthPrefix) }.sumOf { it.payout.finalAmount }
        val thisYear = paid.filter { it.payout.businessDate.startsWith(yearPrefix) }.sumOf { it.payout.finalAmount }
        return Triple(allTime, thisMonth, thisYear)
    }

    fun payoutsForEmployee(employeeId: Long): List<PayrollPayoutWithAdjustments> =
        allPayouts.filter { it.payout.employeeId == employeeId }
}

sealed interface KaryawanEvent {
    data class Message(val text: String) : KaryawanEvent
    data class PayoutSaved(val payoutId: Long) : KaryawanEvent
}

class KaryawanViewModel(
    private val posRepository: PosRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val _periodPreview = MutableStateFlow(PeriodPreviewState())
    private val _calculationDraft = MutableStateFlow<CalculationDraftState?>(null)
    private val _payoutDetail = MutableStateFlow<PayoutDetailState?>(null)
    private val _events = MutableStateFlow<KaryawanEvent?>(null)
    val events: StateFlow<KaryawanEvent?> = _events

    private val kasBalancesFlow = posRepository.observeKasAccountBalances()
        .map { rows ->
            val cash = rows.firstOrNull { it.account == KasAccount.CASH }?.balance ?: 0L
            val qris = rows.firstOrNull { it.account == KasAccount.QRIS }?.balance ?: 0L
            cash to qris
        }

    private val baseDataFlow = combine(
        settingsRepository.settingsFlow,
        posRepository.observeAllEmployees(),
        posRepository.observeAllPayoutsWithAdjustments(),
        posRepository.observeTotalPaidByEmployee(),
        kasBalancesFlow
    ) { settings, employees, payouts, totals, (cash, qris) ->
        BaseDataBundle(
            settings = settings,
            employees = employees,
            payouts = payouts,
            totalPaidMap = totals.associate { it.employeeId to it.totalPaid },
            cashBalance = cash,
            qrisBalance = qris
        )
    }

    val uiState: StateFlow<KaryawanUiState> = combine(
        baseDataFlow,
        _periodPreview,
        _calculationDraft,
        _payoutDetail
    ) { base, preview, calcDraft, detail ->
        KaryawanUiState(
            settings = base.settings,
            employees = base.employees,
            allPayouts = base.payouts,
            totalPaidByEmployee = base.totalPaidMap,
            cashBalance = base.cashBalance,
            qrisBalance = base.qrisBalance,
            periodPreview = preview,
            calculationDraft = calcDraft,
            payoutDetail = detail
        )
    }.distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = KaryawanUiState()
        )

    fun setPayrollRounding(rounding: String) {
        viewModelScope.launch {
            settingsRepository.setPayrollRounding(rounding)
            _events.value = KaryawanEvent.Message("Pembulatan gaji diperbarui")
        }
    }

    fun saveEmployee(
        existing: EmployeeEntity?,
        name: String,
        phone: String?,
        percentBp: Long,
        defaultPeriodType: String,
        startDate: String?,
        note: String?
    ) {
        val cleanName = name.trim()
        if (cleanName.isEmpty() || percentBp < 0L || percentBp > 10_000L) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val entity = EmployeeEntity(
                id = existing?.id ?: 0L,
                name = cleanName,
                phone = phone?.trim()?.takeIf { it.isNotEmpty() },
                defaultPercentBp = percentBp,
                defaultPeriodType = defaultPeriodType,
                startDate = startDate?.trim()?.takeIf { it.isNotEmpty() },
                note = note?.trim()?.takeIf { it.isNotEmpty() },
                archived = existing?.archived ?: false,
                createdAtMillis = existing?.createdAtMillis ?: now
            )
            posRepository.saveEmployee(entity)
            val activeSumAfter = uiState.value.activeEmployees
                .filter { it.id != entity.id }
                .sumOf { it.defaultPercentBp } + if (!entity.archived) entity.defaultPercentBp else 0L
            if (activeSumAfter > 10_000L) {
                _events.value = KaryawanEvent.Message(
                    "Disimpan. Perhatian: total persentase karyawan aktif melebihi 100% (${PayrollCalculator.formatBpPercent(activeSumAfter)})."
                )
            } else {
                _events.value = KaryawanEvent.Message(if (existing == null) "Karyawan ditambahkan" else "Data karyawan diperbarui")
            }
        }
    }

    fun deleteOrArchiveEmployee(employee: EmployeeEntity) {
        viewModelScope.launch {
            val deleted = posRepository.deleteOrArchiveEmployee(employee.id)
            _events.value = if (deleted) {
                KaryawanEvent.Message("${employee.name} dihapus")
            } else {
                KaryawanEvent.Message("${employee.name} diarsipkan karena sudah punya riwayat gaji")
            }
        }
    }

    fun unarchiveEmployee(employeeId: Long) {
        viewModelScope.launch {
            posRepository.unarchiveEmployee(employeeId)
            _events.value = KaryawanEvent.Message("Karyawan diaktifkan kembali")
        }
    }

    // --- Gaji Periode Screen ---
    fun loadPeriodPreview(preset: PayrollPeriodPreset, customStart: String? = null, customEnd: String? = null) {
        viewModelScope.launch {
            val settings = settingsRepository.getSnapshot()
            val todayKey = BusinessCalendar.businessDayKey(System.currentTimeMillis(), settings.cutoffHour)
            val (start, end) = if (preset == PayrollPeriodPreset.KUSTOM && customStart != null && customEnd != null) {
                minOf(customStart, customEnd) to maxOf(customStart, customEnd)
            } else {
                PayrollCalculator.computePresetRange(preset, todayKey)
            }
            _periodPreview.value = PeriodPreviewState(
                preset = preset,
                periodStart = start,
                periodEnd = end,
                isLoading = true
            )
            val dates = PayrollCalculator.datesInRange(start, end)
            val snapshots = posRepository.getDailyProfitSnapshots(dates, settings.cutoffHour, settings.hppEnabled)
            _periodPreview.value = PeriodPreviewState(
                preset = preset,
                periodStart = start,
                periodEnd = end,
                dailySnapshots = snapshots,
                isLoading = false
            )
        }
    }

    // --- Calculation Sheet ---
    fun openCalculationForEmployee(
        employee: EmployeeEntity,
        fixedPreset: PayrollPeriodPreset? = null,
        fixedStart: String? = null,
        fixedEnd: String? = null
    ) {
        viewModelScope.launch {
            val settings = settingsRepository.getSnapshot()
            val todayKey = BusinessCalendar.businessDayKey(System.currentTimeMillis(), settings.cutoffHour)
            val paidHistory = posRepository.getPaidPayoutsForEmployeeOnce(employee.id)
            val (start, end, preset) = if (fixedStart != null && fixedEnd != null) {
                Triple(fixedStart, fixedEnd, fixedPreset ?: PayrollPeriodPreset.KUSTOM)
            } else {
                val lastEnd = paidHistory.firstOrNull { it.periodType == employee.defaultPeriodType }?.periodEnd
                    ?: paidHistory.firstOrNull()?.periodEnd
                val (s, e) = PayrollCalculator.suggestNextPeriod(lastEnd, employee.defaultPeriodType, todayKey)
                val p = when (employee.defaultPeriodType) {
                    PayrollPeriodType.HARIAN -> PayrollPeriodPreset.HARI_INI
                    PayrollPeriodType.MINGGUAN -> PayrollPeriodPreset.MINGGU_INI
                    PayrollPeriodType.BULANAN -> PayrollPeriodPreset.BULAN_INI
                    else -> PayrollPeriodPreset.KUSTOM
                }
                Triple(s, e, p)
            }

            _calculationDraft.value = CalculationDraftState(
                employee = employee,
                preset = preset,
                periodStart = start,
                periodEnd = end,
                isLoading = true
            )
            refreshCalculationSnapshots(employee.id, start, end, preset, settings, paidHistory)
        }
    }

    fun updateCalculationPeriod(preset: PayrollPeriodPreset, customStart: String? = null, customEnd: String? = null) {
        val current = _calculationDraft.value ?: return
        viewModelScope.launch {
            val settings = settingsRepository.getSnapshot()
            val todayKey = BusinessCalendar.businessDayKey(System.currentTimeMillis(), settings.cutoffHour)
            val (start, end) = if (preset == PayrollPeriodPreset.KUSTOM && customStart != null && customEnd != null) {
                minOf(customStart, customEnd) to maxOf(customStart, customEnd)
            } else {
                PayrollCalculator.computePresetRange(preset, todayKey)
            }
            _calculationDraft.value = current.copy(preset = preset, periodStart = start, periodEnd = end, isLoading = true)
            val paidHistory = posRepository.getPaidPayoutsForEmployeeOnce(current.employee.id)
            refreshCalculationSnapshots(current.employee.id, start, end, preset, settings, paidHistory)
        }
    }

    private suspend fun refreshCalculationSnapshots(
        employeeId: Long,
        start: String,
        end: String,
        preset: PayrollPeriodPreset,
        settings: AppSettings,
        paidHistory: List<com.example.data.local.entity.PayrollPayoutEntity>
    ) {
        val dates = PayrollCalculator.datesInRange(start, end)
        val snapshots = posRepository.getDailyProfitSnapshots(dates, settings.cutoffHour, settings.hppEnabled)
        val checked = dates.toSet()
        val overlaps = PayrollCalculator.findOverlappingPaidDates(checked, paidHistory)
        val cur = _calculationDraft.value ?: return
        _calculationDraft.value = cur.copy(
            preset = preset,
            periodStart = start,
            periodEnd = end,
            dailySnapshots = snapshots,
            checkedDates = checked,
            overlappingPaidDates = overlaps,
            isLoading = false
        )
    }

    fun toggleWorkedDate(dateKey: String) {
        val current = _calculationDraft.value ?: return
        val next = current.checkedDates.toMutableSet()
        if (!next.add(dateKey)) next.remove(dateKey)
        val paidHistory = uiState.value.allPayouts
            .map { it.payout }
            .filter { it.employeeId == current.employee.id && it.status == PayrollStatus.PAID }
        val overlaps = PayrollCalculator.findOverlappingPaidDates(next, paidHistory)
        _calculationDraft.value = current.copy(checkedDates = next, overlappingPaidDates = overlaps)
    }

    fun setAllWorkedDates(checked: Boolean) {
        val current = _calculationDraft.value ?: return
        val next = if (checked) current.allDatesInRange.toSet() else emptySet()
        val paidHistory = uiState.value.allPayouts
            .map { it.payout }
            .filter { it.employeeId == current.employee.id && it.status == PayrollStatus.PAID }
        val overlaps = PayrollCalculator.findOverlappingPaidDates(next, paidHistory)
        _calculationDraft.value = current.copy(checkedDates = next, overlappingPaidDates = overlaps)
    }

    fun addAdjustment(label: String, signedAmount: Long) {
        val current = _calculationDraft.value ?: return
        val clean = label.trim()
        if (clean.isEmpty() || signedAmount == 0L) return
        val nextId = (current.adjustments.maxOfOrNull { it.id } ?: 0L) + 1L
        _calculationDraft.value = current.copy(
            adjustments = current.adjustments + PayrollAdjustmentDraft(nextId, clean, signedAmount)
        )
    }

    fun removeAdjustment(id: Long) {
        val current = _calculationDraft.value ?: return
        _calculationDraft.value = current.copy(
            adjustments = current.adjustments.filterNot { it.id == id }
        )
    }

    fun setDraftPaidFrom(account: String) {
        val current = _calculationDraft.value ?: return
        _calculationDraft.value = current.copy(paidFrom = account)
    }

    fun setDraftNote(note: String) {
        val current = _calculationDraft.value ?: return
        _calculationDraft.value = current.copy(note = note)
    }

    fun dismissCalculationSheet() {
        _calculationDraft.value = null
    }

    fun savePayoutFromDraft() {
        val draft = _calculationDraft.value ?: return
        if (draft.isSaving) return
        val settings = uiState.value.settings
        val computed = draft.compute(settings.payrollRounding)
        if (computed.finalAmount <= 0L) {
            _events.value = KaryawanEvent.Message("Gaji Rp0, tidak ada yang dibayar")
            return
        }
        viewModelScope.launch {
            _calculationDraft.value = draft.copy(isSaving = true)
            try {
                val kasActive = settings.kasEnabled && settings.kasStartAtMillis != null
                val payoutId = posRepository.payEmployee(
                    employee = draft.employee,
                    periodStart = draft.periodStart,
                    periodEnd = draft.periodEnd,
                    periodType = draft.preset.periodType,
                    selectedDates = draft.checkedDates,
                    allDatesInRange = draft.allDatesInRange,
                    baseProfit = computed.baseProfit,
                    percentBp = computed.percentBp,
                    rounding = settings.payrollRounding,
                    adjustments = draft.adjustments,
                    paidFromAccount = if (kasActive) draft.paidFrom else null,
                    cupsWithoutHpp = if (settings.hppEnabled) draft.cupsWithoutHpp else null,
                    note = draft.note
                )
                _calculationDraft.value = null
                _events.value = KaryawanEvent.PayoutSaved(payoutId)
                _events.value = KaryawanEvent.Message("Gaji ${draft.employee.name} dibayar")
            } catch (e: Exception) {
                _calculationDraft.value = draft.copy(isSaving = false)
                _events.value = KaryawanEvent.Message(e.message ?: "Gagal menyimpan pembayaran gaji")
            }
        }
    }

    // --- Payout Detail & Void ---
    fun openPayoutDetail(payoutId: Long, readOnly: Boolean = false) {
        viewModelScope.launch {
            val pwa = posRepository.getPayoutWithAdjustmentsById(payoutId) ?: return@launch
            val empName = posRepository.getEmployeeById(pwa.payout.employeeId)?.name ?: "Karyawan"
            val settings = settingsRepository.getSnapshot()
            val workedDates = PayrollCalculator.decodeWorkedDates(
                pwa.payout.periodStart,
                pwa.payout.periodEnd,
                pwa.payout.workedDatesJson
            )
            val recomputedSnapshots = posRepository.getDailyProfitSnapshots(
                workedDates,
                settings.cutoffHour,
                settings.hppEnabled
            )
            val recomputedBase = recomputedSnapshots.sumOf { it.baseProfit }
            _payoutDetail.value = PayoutDetailState(
                payoutWithAdjustments = pwa,
                employeeName = empName,
                workedDates = workedDates,
                recomputedBaseProfit = recomputedBase,
                profitDiff = recomputedBase - pwa.payout.baseProfit,
                readOnlyMode = readOnly
            )
        }
    }

    fun dismissPayoutDetail() {
        _payoutDetail.value = null
    }

    fun updatePayoutNote(payoutId: Long, note: String) {
        viewModelScope.launch {
            posRepository.updatePayrollPayoutNote(payoutId, note)
            val current = _payoutDetail.value
            if (current != null && current.payoutWithAdjustments.payout.id == payoutId) {
                openPayoutDetail(payoutId, current.readOnlyMode)
            }
            _events.value = KaryawanEvent.Message("Catatan gaji disimpan")
        }
    }

    fun voidPayout(payoutId: Long) {
        viewModelScope.launch {
            val ok = posRepository.voidPayrollPayout(payoutId)
            if (ok) {
                val current = _payoutDetail.value
                if (current != null && current.payoutWithAdjustments.payout.id == payoutId) {
                    openPayoutDetail(payoutId, current.readOnlyMode)
                }
                _events.value = KaryawanEvent.Message("Pembayaran gaji dibatalkan")
            } else {
                _events.value = KaryawanEvent.Message("Pembayaran gaji sudah dibatalkan")
            }
        }
    }

    fun consumeEvent() {
        _events.value = null
    }

    private data class BaseDataBundle(
        val settings: AppSettings,
        val employees: List<EmployeeEntity>,
        val payouts: List<PayrollPayoutWithAdjustments>,
        val totalPaidMap: Map<Long, Long>,
        val cashBalance: Long,
        val qrisBalance: Long
    )

    class Factory(
        private val posRepository: PosRepository,
        private val settingsRepository: SettingsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return KaryawanViewModel(posRepository, settingsRepository) as T
        }
    }
}

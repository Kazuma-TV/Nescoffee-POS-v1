package com.example.ui.laporan

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.backup.BackupScheduler
import com.example.data.local.AppSettings
import com.example.data.local.ProfitCalculator
import com.example.data.local.SettingsRepository
import com.example.data.local.dao.HppSummaryRow
import com.example.data.local.dao.IngredientUsageRow
import com.example.data.local.dao.MenuSalesRow
import com.example.data.local.dao.PromoSalesRow
import com.example.data.local.dao.TimeBucketValueRow
import com.example.data.local.dao.VariantSalesRow
import com.example.data.local.entity.DailyCloseEntity
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.KasAccount
import com.example.data.local.entity.OrderEditEntity
import com.example.data.local.entity.OrderPaymentEntity
import com.example.data.local.entity.OrderWithLines
import com.example.data.repository.PosRepository
import com.example.util.BusinessCalendar
import com.example.util.formatDateShort
import com.example.util.formatDayMonth
import com.example.util.formatMilliUnits
import com.example.util.formatMonthLabel
import com.example.util.formatRupiah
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
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

enum class ReportPeriod(val label: String) {
    HARI_INI("Hari ini"),
    TUJUH_HARI("7 hari"),
    BULAN_INI("Bulan ini"),
    TAHUN_INI("Tahun ini"),
    KUSTOM("Kustom")
}

enum class MenuSortBy(val label: String) {
    CUPS("Cup"),
    OMZET("Omzet"),
    LABA("Laba")
}

enum class ChartMetric(val label: String) {
    CUPS("Cup"),
    OMZET("Omzet"),
    LABA("Laba")
}

@androidx.compose.runtime.Immutable
data class MenuRowUi(
    val menuItemId: Long,
    val itemName: String,
    val cupsSold: Int,
    val omzet: Long,
    val percentageOfTotal: Float,
    val variantBreakdown: List<VariantSalesRow>,
    val coveredOmzet: Long = 0L,
    val totalHpp: Long = 0L,
    val missingHppCups: Int = 0,
    val freeUnits: Int = 0,
    val discountAmount: Long = 0L
) {
    val hasAnyHpp: Boolean
        get() = cupsSold > missingHppCups

    val grossProfit: Long?
        get() = if (hasAnyHpp) coveredOmzet - totalHpp else null

    val marginPct: Float?
        get() = if (hasAnyHpp && coveredOmzet > 0L) ((coveredOmzet - totalHpp) * 100f / coveredOmzet) else null
}

data class PeriodRange(
    val startMillis: Long,
    val endMillis: Long,
    val title: String,
    val dayCount: Int,
    val businessDayKeyForToday: String
)

@androidx.compose.runtime.Immutable
data class LaporanUiState(
    val period: ReportPeriod = ReportPeriod.HARI_INI,
    val periodOffset: Int = 0,
    val periodTitle: String = "",
    val isCurrentTodayView: Boolean = true,
    val totalCups: Int = 0,
    val grossSales: Long = 0L,
    val promoDiscount: Long = 0L,
    val totalOmzet: Long = 0L,
    val promoRows: List<PromoSalesRow> = emptyList(),
    val transactionCount: Int = 0,
    val tunaiTotal: Long = 0L,
    val qrisTotal: Long = 0L,
    val totalExpense: Long = 0L,
    val estimatedProfit: Long = 0L,
    val hppEnabled: Boolean = false,
    val stockEnabled: Boolean = false,
    val coveredOmzet: Long = 0L,
    val totalHpp: Long = 0L,
    val grossProfit: Long = 0L,
    val marginPct: Float = 0f,
    val netProfit: Long = 0L,
    val coveredCups: Int = 0,
    val missingHppCups: Int = 0,
    val omzetCoveragePct: Float = 100f,
    val stockPurchaseTotal: Long = 0L,
    val ingredientUsageRows: List<IngredientUsageRow> = emptyList(),
    val chartMetric: ChartMetric = ChartMetric.CUPS,
    val sortBy: MenuSortBy = MenuSortBy.CUPS,
    val menuRows: List<MenuRowUi> = emptyList(),
    val showPeriodChart: Boolean = false,
    val periodChartSubtitle: String = "",
    val periodChartBars: List<ChartBarPoint> = emptyList(),
    val jamRamaiSubtitle: String = "Cup per jam",
    val jamRamaiBars: List<ChartBarPoint> = emptyList(),
    val orders: List<OrderWithLines> = emptyList(),
    val expenses: List<ExpenseEntity> = emptyList(),
    val dailyCloseRecord: DailyCloseEntity? = null,
    val dayOpenRecord: com.example.data.local.entity.DayOpenEntity? = null,
    val kasEnabled: Boolean = false,
    val kasCashBalance: Long = 0L,
    val kasQrisBalance: Long = 0L,
    val payrollEnabled: Boolean = false,
    val payrollPaidTotal: Long = 0L,
    val profitAfterPayroll: Long = 0L,
    val settings: AppSettings = AppSettings()
)

sealed interface LaporanEvent {
    data class Message(val text: String) : LaporanEvent
    data class ShareText(val text: String) : LaporanEvent
    data class ShareCsvUri(val uri: Uri, val fileName: String) : LaporanEvent
}

private data class QueryParams(
    val period: ReportPeriod,
    val offset: Int,
    val customStartMillis: Long?,
    val customEndMillis: Long?,
    val settings: AppSettings,
    val chartMetric: ChartMetric
)

@OptIn(ExperimentalCoroutinesApi::class)
class LaporanViewModel(
    private val appContext: Context,
    private val posRepository: PosRepository,
    private val settingsRepository: SettingsRepository
) : ViewModel() {

    private val selectedPeriod = MutableStateFlow(ReportPeriod.HARI_INI)
    private val periodOffset = MutableStateFlow(0)
    private val customRange = MutableStateFlow<Pair<Long, Long>?>(null)
    private val menuSortBy = MutableStateFlow(MenuSortBy.CUPS)
    private val selectedChartMetric = MutableStateFlow(ChartMetric.CUPS)
    private val _events = MutableStateFlow<LaporanEvent?>(null)
    val events: StateFlow<LaporanEvent?> = _events

    private val kasBalancesFlow = posRepository.observeKasAccountBalances()
        .map { rows ->
            val cash = rows.firstOrNull { it.account == KasAccount.CASH }?.balance ?: 0L
            val qris = rows.firstOrNull { it.account == KasAccount.QRIS }?.balance ?: 0L
            cash to qris
        }

    fun observeOrderPayments(orderId: Long) = posRepository.observePaymentsForOrder(orderId)
    fun observeOrderEdits(orderId: Long) = posRepository.observeEditsForOrder(orderId)
    suspend fun getOrderById(orderId: Long): OrderWithLines? = posRepository.getOrderWithLinesById(orderId)
    suspend fun getExpenseById(expenseId: Long): ExpenseEntity? = posRepository.getExpenseById(expenseId)

    private val queryParamsFlow = combine(
        selectedPeriod,
        periodOffset,
        customRange,
        settingsRepository.settingsFlow,
        selectedChartMetric
    ) { period, offset, custom, settings, chartMetric ->
        val effectiveChartMetric = if (settings.hppEnabled) chartMetric else ChartMetric.CUPS
        QueryParams(period, offset, custom?.first, custom?.second, settings, effectiveChartMetric)
    }

    val uiState: StateFlow<LaporanUiState> = queryParamsFlow.flatMapLatest { params ->
        val range = computeRange(params)
        val cutoff = params.settings.cutoffHour
        val tzOffset = BusinessCalendar.currentTimezoneOffsetMillis()
        val useMonthlyBuckets = params.period == ReportPeriod.TAHUN_INI
        val useWeeklyBuckets = params.period == ReportPeriod.KUSTOM && range.dayCount > 60

        val periodChartFlow = when (params.chartMetric) {
            ChartMetric.CUPS -> if (useMonthlyBuckets) {
                posRepository.observeCupsPerBusinessMonth(range.startMillis, range.endMillis, tzOffset, cutoff)
            } else {
                posRepository.observeCupsPerBusinessDay(range.startMillis, range.endMillis, tzOffset, cutoff)
            }.map { list -> list.map { TimeBucketValueRow(it.bucketKey, it.cupsSold.toLong()) } }

            ChartMetric.OMZET -> if (useMonthlyBuckets) {
                posRepository.observeOmzetPerBusinessMonth(range.startMillis, range.endMillis, tzOffset, cutoff)
            } else {
                posRepository.observeOmzetPerBusinessDay(range.startMillis, range.endMillis, tzOffset, cutoff)
            }

            ChartMetric.LABA -> if (useMonthlyBuckets) {
                posRepository.observeProfitPerBusinessMonth(range.startMillis, range.endMillis, tzOffset, cutoff)
            } else {
                posRepository.observeProfitPerBusinessDay(range.startMillis, range.endMillis, tzOffset, cutoff)
            }
        }

        val hourChartFlow = when (params.chartMetric) {
            ChartMetric.CUPS -> posRepository.observeCupsPerHour(range.startMillis, range.endMillis, tzOffset)
                .map { list -> list.map { TimeBucketValueRow(it.bucketKey, it.cupsSold.toLong()) } }
            ChartMetric.OMZET -> posRepository.observeOmzetPerHour(range.startMillis, range.endMillis, tzOffset)
            ChartMetric.LABA -> posRepository.observeProfitPerHour(range.startMillis, range.endMillis, tzOffset)
        }

        val hppSummaryFlow = if (params.settings.hppEnabled) {
            posRepository.observeHppSummary(range.startMillis, range.endMillis)
        } else {
            flowOf(HppSummaryRow(0L, 0L, 0, 0))
        }

        val stockPurchaseFlow = if (params.settings.stockEnabled || params.settings.hppEnabled) {
            posRepository.observeStockPurchaseTotal(range.startMillis, range.endMillis)
                .map { it.totalPurchaseRupiah }
        } else {
            flowOf(0L)
        }

        val ingredientUsageFlow = if (params.settings.stockEnabled) {
            posRepository.observeIngredientUsage(range.startMillis, range.endMillis)
        } else {
            flowOf(emptyList())
        }

        val summaryFlow = combine(
            posRepository.observeOrderTotals(range.startMillis, range.endMillis),
            posRepository.observeTotalCups(range.startMillis, range.endMillis),
            posRepository.observeTotalExpenseInPeriod(range.startMillis, range.endMillis),
            posRepository.observeMenuSales(range.startMillis, range.endMillis),
            posRepository.observeVariantSales(range.startMillis, range.endMillis)
        ) { totals, cups, expTotal, menuSales, variantSales ->
            SummaryBundle(totals, cups.totalCups, expTotal, menuSales, variantSales)
        }

        val stockHppFlow = combine(
            hppSummaryFlow,
            stockPurchaseFlow,
            ingredientUsageFlow
        ) { hppSum, purchaseTotal, usageRows ->
            StockHppBundle(hppSum, purchaseTotal, usageRows)
        }

        val chartsAndListsFlow = combine(
            periodChartFlow,
            hourChartFlow,
            posRepository.observeOrdersInPeriod(range.startMillis, range.endMillis),
            posRepository.observeExpensesInPeriod(range.startMillis, range.endMillis),
            posRepository.observeDailyClose(range.businessDayKeyForToday)
        ) { periodBuckets, hourBuckets, orders, expenses, dailyClose ->
            ChartsListsBundle(periodBuckets, hourBuckets, orders, expenses, dailyClose)
        }

        val payrollPaidFlow = if (params.settings.payrollEnabled) {
            posRepository.observeTotalPaidPayrollInPeriod(range.startMillis, range.endMillis)
        } else {
            flowOf(0L)
        }

        val promoSalesFlow = posRepository.observePromoSales(range.startMillis, range.endMillis)
        val dayOpenFlow = posRepository.observeDayOpen(range.businessDayKeyForToday)

        val kasAndPayrollFlow = combine(
            kasBalancesFlow,
            payrollPaidFlow,
            promoSalesFlow,
            dayOpenFlow
        ) { (cash, qris), payrollPaid, promoRows, dayOpen ->
            KasPayrollPromoBundle(cash, qris, payrollPaid, promoRows, dayOpen)
        }

        combine(
            summaryFlow,
            stockHppFlow,
            chartsAndListsFlow,
            menuSortBy,
            kasAndPayrollFlow
        ) { sum, stockHpp, lists, rawSort, extra ->
            val kasCash = extra.kasCash
            val kasQris = extra.kasQris
            val payrollPaid = extra.payrollPaid
            val promoRows = extra.promoRows
            val hppEnabled = params.settings.hppEnabled
            val stockEnabled = params.settings.stockEnabled
            val payrollEnabled = params.settings.payrollEnabled
            val effectiveSort = if (!hppEnabled && rawSort == MenuSortBy.LABA) MenuSortBy.CUPS else rawSort

            val totalCups = sum.totalCups
            val variantsByMenu = sum.variantSales.groupBy { it.menuItemId }
            val rows = sum.menuSales.map { ms ->
                MenuRowUi(
                    menuItemId = ms.menuItemId,
                    itemName = ms.itemName,
                    cupsSold = ms.cupsSold,
                    omzet = ms.omzet,
                    percentageOfTotal = if (totalCups > 0) (ms.cupsSold * 100f / totalCups) else 0f,
                    variantBreakdown = variantsByMenu[ms.menuItemId].orEmpty(),
                    coveredOmzet = ms.coveredOmzet,
                    totalHpp = ms.totalHpp,
                    missingHppCups = ms.missingHppCups,
                    freeUnits = ms.freeUnits,
                    discountAmount = ms.discountAmount
                )
            }.let { list ->
                when (effectiveSort) {
                    MenuSortBy.CUPS -> list.sortedByDescending { it.cupsSold }
                    MenuSortBy.OMZET -> list.sortedByDescending { it.omzet }
                    MenuSortBy.LABA -> list.sortedWith(
                        compareByDescending<MenuRowUi> { it.hasAnyHpp }
                            .thenByDescending { it.grossProfit ?: Long.MIN_VALUE }
                            .thenByDescending { it.omzet }
                    )
                }
            }

            val metricUnitNoun = when (params.chartMetric) {
                ChartMetric.CUPS -> "Cup"
                ChartMetric.OMZET -> "Omzet"
                ChartMetric.LABA -> "Laba kotor"
            }
            val showPeriodChart = params.period != ReportPeriod.HARI_INI
            val (chartSub, chartBars) = when {
                !showPeriodChart -> "" to emptyList()
                useMonthlyBuckets -> "$metricUnitNoun per bulan" to buildMonthlyBars(lists.periodBuckets, range)
                useWeeklyBuckets -> "$metricUnitNoun per minggu (Senin)" to buildWeeklyBars(lists.periodBuckets, range, cutoff)
                else -> "$metricUnitNoun per hari" to buildDailyBars(lists.periodBuckets, range, cutoff)
            }

            val jamRamaiBars = buildHourlyBars(lists.hourBuckets)
            val jamRamaiSubtitle = "$metricUnitNoun per jam"
            val todayKey = BusinessCalendar.businessDayKey(System.currentTimeMillis(), cutoff)

            val totalOmzet = sum.totals.totalOmzet
            val coveredOmzet = stockHpp.hppSummary.coveredOmzet
            val totalHpp = stockHpp.hppSummary.totalHpp
            val grossProfit = coveredOmzet - totalHpp
            val marginPct = if (coveredOmzet > 0L) (grossProfit * 100f / coveredOmzet) else 0f
            val sharedBaseProfit = ProfitCalculator.computeNetProfitBeforeSalary(
                hppEnabled = hppEnabled,
                totalOmzet = totalOmzet,
                coveredOmzet = coveredOmzet,
                totalHpp = totalHpp,
                totalExpense = sum.totalExpense
            )
            val netProfit = if (hppEnabled) sharedBaseProfit else grossProfit - sum.totalExpense
            val estimatedProfit = if (!hppEnabled) sharedBaseProfit else totalOmzet - sum.totalExpense
            val profitAfterPayroll = sharedBaseProfit - payrollPaid
            val omzetCoveragePct = if (totalOmzet > 0L) (coveredOmzet * 100f / totalOmzet) else 100f

            LaporanUiState(
                period = params.period,
                periodOffset = params.offset,
                periodTitle = range.title,
                isCurrentTodayView = params.period == ReportPeriod.HARI_INI && range.businessDayKeyForToday == todayKey,
                totalCups = totalCups,
                grossSales = sum.totals.grossSales,
                promoDiscount = sum.totals.promoDiscount,
                totalOmzet = totalOmzet,
                promoRows = promoRows,
                transactionCount = sum.totals.transactionCount,
                tunaiTotal = sum.totals.tunaiTotal,
                qrisTotal = sum.totals.qrisTotal,
                totalExpense = sum.totalExpense,
                estimatedProfit = estimatedProfit,
                hppEnabled = hppEnabled,
                stockEnabled = stockEnabled,
                coveredOmzet = coveredOmzet,
                totalHpp = totalHpp,
                grossProfit = grossProfit,
                marginPct = marginPct,
                netProfit = netProfit,
                coveredCups = stockHpp.hppSummary.coveredCups,
                missingHppCups = stockHpp.hppSummary.missingHppCups,
                omzetCoveragePct = omzetCoveragePct,
                stockPurchaseTotal = stockHpp.purchaseTotal,
                ingredientUsageRows = stockHpp.usageRows,
                chartMetric = params.chartMetric,
                sortBy = effectiveSort,
                menuRows = rows,
                showPeriodChart = showPeriodChart,
                periodChartSubtitle = chartSub,
                periodChartBars = chartBars,
                jamRamaiSubtitle = jamRamaiSubtitle,
                jamRamaiBars = jamRamaiBars,
                orders = lists.orders,
                expenses = lists.expenses,
                dailyCloseRecord = lists.dailyClose,
                dayOpenRecord = extra.dayOpen,
                kasEnabled = params.settings.kasEnabled && params.settings.kasStartAtMillis != null,
                kasCashBalance = kasCash,
                kasQrisBalance = kasQris,
                payrollEnabled = payrollEnabled,
                payrollPaidTotal = payrollPaid,
                profitAfterPayroll = profitAfterPayroll,
                settings = params.settings
            )
        }
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000),
            initialValue = LaporanUiState()
        )

    fun selectPeriod(period: ReportPeriod) {
        selectedPeriod.value = period
        periodOffset.value = 0
    }

    fun shiftPeriod(delta: Int) {
        periodOffset.value += delta
    }

    fun setCustomRange(startUtcMillis: Long, endUtcMillis: Long) {
        customRange.value = minOf(startUtcMillis, endUtcMillis) to maxOf(startUtcMillis, endUtcMillis)
        selectedPeriod.value = ReportPeriod.KUSTOM
        periodOffset.value = 0
    }

    fun setSortBy(sortBy: MenuSortBy) {
        menuSortBy.value = sortBy
    }

    fun setChartMetric(metric: ChartMetric) {
        selectedChartMetric.value = metric
    }

    fun voidOrder(orderId: Long, reason: String?) {
        viewModelScope.launch {
            posRepository.voidOrder(orderId, reason)
            _events.value = LaporanEvent.Message("Transaksi dibatalkan (void)")
        }
    }

    fun changeOrderPaymentMethod(orderId: Long, newMethod: String) {
        viewModelScope.launch {
            val changed = posRepository.changeOrderPaymentMethod(orderId, newMethod)
            if (changed) {
                _events.value = LaporanEvent.Message("Metode pembayaran diubah ke $newMethod")
            } else {
                _events.value = LaporanEvent.Message("Metode pembayaran tidak berubah")
            }
        }
    }

    fun addExpense(amount: Long, note: String, paidFrom: String = KasAccount.CASH) {
        if (amount <= 0L || note.isBlank()) return
        viewModelScope.launch {
            posRepository.addExpense(amount, note, paidFrom = paidFrom)
            _events.value = LaporanEvent.Message("Pengeluaran dicatat")
        }
    }

    fun updateExpense(expense: ExpenseEntity) {
        if (expense.amount <= 0L || expense.note.isBlank()) return
        viewModelScope.launch {
            posRepository.updateExpense(expense)
            _events.value = LaporanEvent.Message("Pengeluaran diperbarui")
        }
    }

    fun deleteExpense(expenseId: Long) {
        viewModelScope.launch {
            posRepository.deleteExpense(expenseId)
            _events.value = LaporanEvent.Message("Pengeluaran dihapus")
        }
    }

    fun performDailyClose(countedPhysicalCash: Long? = null) {
        val state = uiState.value
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val cutoff = state.settings.cutoffHour
            val todayKey = BusinessCalendar.businessDayKey(now, cutoff)
            val savedProfit = if (state.hppEnabled) state.netProfit else state.estimatedProfit
            if (state.kasEnabled && countedPhysicalCash != null) {
                posRepository.correctKasBalance(
                    account = KasAccount.CASH,
                    countedActual = countedPhysicalCash,
                    note = "Hitung kas fisik saat tutup kasir",
                    nowMillis = now
                )
            }
            posRepository.saveDailyClose(
                DailyCloseEntity(
                    businessDayKey = todayKey,
                    closedAtMillis = now,
                    totalCups = state.totalCups,
                    totalOmzet = state.totalOmzet,
                    transactionCount = state.transactionCount,
                    tunaiTotal = state.tunaiTotal,
                    qrisTotal = state.qrisTotal,
                    expenseTotal = state.totalExpense,
                    estimatedProfit = savedProfit,
                    editedAfterClose = false,
                    editedAfterCloseAt = null
                )
            )
            BackupScheduler.enqueueImmediateBackup(appContext)
            (appContext as? com.example.NescaffeeApp)?.snapshotManager?.triggerDailySnapshotAsync()
            _events.value = LaporanEvent.Message("Kasir hari ini ditutup & backup dijadwalkan")
        }
    }

    fun shareWhatsAppReport() {
        val state = uiState.value
        val sb = StringBuilder()
        sb.appendLine("*Laporan ${state.settings.boothName}*")
        sb.appendLine("Periode: ${state.periodTitle}")
        sb.appendLine("------------------------")
        sb.appendLine("Total Cup: ${state.totalCups}")
        sb.appendLine("Transaksi: ${state.transactionCount}")
        if (state.promoDiscount > 0L) {
            sb.appendLine("Penjualan kotor: ${formatRupiah(state.grossSales)}")
            sb.appendLine("Diskon promo: -${formatRupiah(state.promoDiscount)}")
        }
        sb.appendLine("Omzet: ${formatRupiah(state.totalOmzet)}")
        sb.appendLine("  • Tunai (bersih): ${formatRupiah(state.tunaiTotal)}")
        sb.appendLine("  • QRIS (bersih): ${formatRupiah(state.qrisTotal)}")
        val editedCount = state.orders.count { it.order.editCount > 0 }
        if (editedCount > 0) {
            sb.appendLine("  • Transaksi diedit: $editedCount")
        }
        if (state.dailyCloseRecord?.editedAfterClose == true) {
            sb.appendLine("_Catatan: Ada pesanan diedit setelah tutup kasir_")
        }
        if (state.kasEnabled) {
            state.dayOpenRecord?.let { d ->
                sb.appendLine("Modal awal buka kasir: ${formatRupiah(d.countedCash)}")
                if (d.diffCash != 0L) {
                    val sign = if (d.diffCash > 0L) "+" else "-"
                    sb.appendLine("Selisih buka kasir: $sign${formatRupiah(kotlin.math.abs(d.diffCash))}")
                }
            }
            sb.appendLine("Saldo Kas Tunai: ${formatRupiah(state.kasCashBalance)}")
            sb.appendLine("Saldo QRIS: ${formatRupiah(state.kasQrisBalance)}")
        }
        if (state.hppEnabled) {
            sb.appendLine("HPP: ${formatRupiah(state.totalHpp)}")
            val marginStr = String.format(Locale.US, "%.1f", state.marginPct)
            sb.appendLine("Laba kotor: ${formatRupiah(state.grossProfit)} ($marginStr%)")
            sb.appendLine("Pengeluaran: ${formatRupiah(state.totalExpense)}")
            sb.appendLine("*Laba bersih: ${formatRupiah(state.netProfit)}*")
            if (state.missingHppCups > 0) {
                val covStr = String.format(Locale.US, "%.0f", state.omzetCoveragePct)
                sb.appendLine("_Catatan: ${state.missingHppCups} cup belum punya HPP ($covStr% omzet tercakup)_")
            }
        } else {
            sb.appendLine("Pengeluaran: ${formatRupiah(state.totalExpense)}")
            sb.appendLine("*Estimasi Untung: ${formatRupiah(state.estimatedProfit)}*")
        }
        if (state.payrollEnabled) {
            sb.appendLine("Gaji dibayar: ${formatRupiah(state.payrollPaidTotal)}")
            sb.appendLine("*Laba setelah gaji: ${formatRupiah(state.profitAfterPayroll)}*")
        }
        if ((state.stockEnabled || state.hppEnabled) && state.stockPurchaseTotal > 0L) {
            sb.appendLine("Belanja bahan (info): ${formatRupiah(state.stockPurchaseTotal)}")
        }
        if (state.menuRows.isNotEmpty()) {
            sb.appendLine("------------------------")
            sb.appendLine("*Per Menu:*")
            state.menuRows.forEach { row ->
                if (state.hppEnabled && row.hasAnyHpp) {
                    val gp = row.grossProfit ?: 0L
                    val mStr = row.marginPct?.let { String.format(Locale.US, "%.0f%%", it) } ?: "-"
                    sb.appendLine("- ${row.itemName}: ${row.cupsSold} cup (${formatRupiah(row.omzet)}, Laba ${formatRupiah(gp)} / $mStr)")
                } else {
                    sb.appendLine("- ${row.itemName}: ${row.cupsSold} cup (${formatRupiah(row.omzet)})")
                }
            }
        }
        if (state.stockEnabled && state.ingredientUsageRows.isNotEmpty()) {
            sb.appendLine("------------------------")
            sb.appendLine("*Pemakaian Bahan:*")
            state.ingredientUsageRows.forEach { u ->
                val usedPart = if (u.netUsedMilli != 0L) "pakai ${formatMilliUnits(u.netUsedMilli)} ${u.unitLabel}" else null
                val boughtPart = if (u.boughtQtyMilli > 0L) "beli +${formatMilliUnits(u.boughtQtyMilli)} ${u.unitLabel}" else null
                val detail = listOfNotNull(usedPart, boughtPart).joinToString(", ")
                sb.appendLine("- ${u.ingredientName}: $detail")
            }
        }
        if (state.promoRows.isNotEmpty()) {
            sb.appendLine("------------------------")
            sb.appendLine("*Promo Terpakai:*")
            state.promoRows.forEach { p ->
                sb.appendLine("- ${p.promoName}: ${p.applications}x pakai, ${p.freeUnits} gratis (-${formatRupiah(p.discountAmount)})")
            }
        }
        _events.value = LaporanEvent.ShareText(sb.toString())
    }

    fun exportCsvReport() {
        val state = uiState.value
        viewModelScope.launch {
            try {
                val (uri, fileName) = withContext(Dispatchers.IO) {
                    val exportDir = File(appContext.cacheDir, "exports").apply { mkdirs() }
                    val name = "laporan_menu_${System.currentTimeMillis()}.csv"
                    val file = File(exportDir, name)
                    val csv = buildString {
                        if (state.hppEnabled) {
                            appendLine("Menu,Cup Terjual,Cup Gratis,Diskon Promo (Rp),Omzet (Rp),Persentase (%),HPP (Rp),Laba Kotor (Rp),Margin (%),Cup Tanpa HPP")
                            state.menuRows.forEach { row ->
                                val safeName = "\"${row.itemName.replace("\"", "\"\"")}\""
                                val pct = String.format(Locale.US, "%.1f", row.percentageOfTotal)
                                val hppStr = if (row.hasAnyHpp) row.totalHpp.toString() else ""
                                val gpStr = row.grossProfit?.toString() ?: ""
                                val marginStr = row.marginPct?.let { String.format(Locale.US, "%.1f", it) } ?: ""
                                appendLine("$safeName,${row.cupsSold},${row.freeUnits},${row.discountAmount},${row.omzet},$pct,$hppStr,$gpStr,$marginStr,${row.missingHppCups}")
                            }
                        } else {
                            appendLine("Menu,Cup Terjual,Cup Gratis,Diskon Promo (Rp),Omzet (Rp),Persentase (%)")
                            state.menuRows.forEach { row ->
                                val safeName = "\"${row.itemName.replace("\"", "\"\"")}\""
                                val pct = String.format(Locale.US, "%.1f", row.percentageOfTotal)
                                appendLine("$safeName,${row.cupsSold},${row.freeUnits},${row.discountAmount},${row.omzet},$pct")
                            }
                        }
                        appendLine()
                        appendLine("Ringkasan,Nilai (Rp)")
                        appendLine("Penjualan Kotor,${state.grossSales}")
                        appendLine("Diskon Promo,${state.promoDiscount}")
                        appendLine("Tunai Bersih,${state.tunaiTotal}")
                        appendLine("QRIS Bersih,${state.qrisTotal}")
                        appendLine("Total Omzet,${state.totalOmzet}")
                        appendLine("Pengeluaran,${state.totalExpense}")
                        if (state.payrollEnabled) {
                            appendLine("Gaji Dibayar,${state.payrollPaidTotal}")
                            appendLine("Laba Setelah Gaji,${state.profitAfterPayroll}")
                        }
                        if (state.kasEnabled) {
                            appendLine("Saldo Kas Tunai,${state.kasCashBalance}")
                            appendLine("Saldo QRIS,${state.kasQrisBalance}")
                        }
                        val editedCount = state.orders.count { it.order.editCount > 0 }
                        appendLine("Transaksi Diedit,$editedCount")
                        if (state.promoRows.isNotEmpty()) {
                            appendLine()
                            appendLine("Promo,Dipakai (x),Cup Gratis,Diskon (Rp)")
                            state.promoRows.forEach { p ->
                                val safe = "\"${p.promoName.replace("\"", "\"\"")}\""
                                appendLine("$safe,${p.applications},${p.freeUnits},${p.discountAmount}")
                            }
                        }
                    }
                    file.writeText(csv, Charsets.UTF_8)
                    val contentUri = FileProvider.getUriForFile(
                        appContext,
                        "${appContext.packageName}.fileprovider",
                        file
                    )
                    contentUri to name
                }
                _events.value = LaporanEvent.ShareCsvUri(uri, fileName)
            } catch (e: Exception) {
                _events.value = LaporanEvent.Message("Gagal ekspor CSV: ${e.message ?: "kesalahan"}")
            }
        }
    }

    fun consumeEvent() {
        _events.value = null
    }

    private fun computeRange(params: QueryParams): PeriodRange {
        val cutoff = params.settings.cutoffHour
        val tz = TimeZone.getDefault()
        val now = System.currentTimeMillis()
        val todayKey = BusinessCalendar.businessDayKey(now, cutoff, tz)
        val todayStartCal = BusinessCalendar.calendarForBusinessDayStart(todayKey, cutoff, tz)

        return when (params.period) {
            ReportPeriod.HARI_INI -> {
                val start = (todayStartCal.clone() as Calendar).apply {
                    add(Calendar.DAY_OF_MONTH, params.offset)
                }
                val end = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
                val key = BusinessCalendar.businessDayKey(start.timeInMillis + 60_000L, cutoff, tz)
                val title = if (params.offset == 0) "Hari ini (${formatDateShort(start.timeInMillis)})"
                else formatDateShort(start.timeInMillis)
                PeriodRange(start.timeInMillis, end.timeInMillis, title, 1, key)
            }

            ReportPeriod.TUJUH_HARI -> {
                val weekStart = (todayStartCal.clone() as Calendar).apply {
                    firstDayOfWeek = Calendar.MONDAY
                    val dow = get(Calendar.DAY_OF_WEEK)
                    val diffToMonday = if (dow == Calendar.SUNDAY) -6 else Calendar.MONDAY - dow
                    add(Calendar.DAY_OF_MONTH, diffToMonday + params.offset * 7)
                }
                val weekEnd = (weekStart.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 7) }
                val lastDayDisplay = (weekEnd.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, -1) }
                val title = "${formatDateShort(weekStart.timeInMillis)} – ${formatDateShort(lastDayDisplay.timeInMillis)}"
                PeriodRange(weekStart.timeInMillis, weekEnd.timeInMillis, title, 7, todayKey)
            }

            ReportPeriod.BULAN_INI -> {
                val monthStart = (todayStartCal.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, 1)
                    add(Calendar.MONTH, params.offset)
                }
                val monthEnd = (monthStart.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
                val days = ((monthEnd.timeInMillis - monthStart.timeInMillis) / 86_400_000L).toInt().coerceAtLeast(28)
                val monthTitle = com.example.util.formatMonthYear(monthStart.timeInMillis, tz)
                PeriodRange(monthStart.timeInMillis, monthEnd.timeInMillis, monthTitle, days, todayKey)
            }

            ReportPeriod.TAHUN_INI -> {
                val yearStart = (todayStartCal.clone() as Calendar).apply {
                    set(Calendar.MONTH, Calendar.JANUARY)
                    set(Calendar.DAY_OF_MONTH, 1)
                    add(Calendar.YEAR, params.offset)
                }
                val yearEnd = (yearStart.clone() as Calendar).apply { add(Calendar.YEAR, 1) }
                val days = ((yearEnd.timeInMillis - yearStart.timeInMillis) / 86_400_000L).toInt().coerceAtLeast(365)
                PeriodRange(
                    yearStart.timeInMillis,
                    yearEnd.timeInMillis,
                    "Tahun ${yearStart.get(Calendar.YEAR)}",
                    days,
                    todayKey
                )
            }

            ReportPeriod.KUSTOM -> {
                val rawStart = params.customStartMillis
                val rawEnd = params.customEndMillis
                val baseStart = if (rawStart != null) {
                    BusinessCalendar.utcMillisToLocalBusinessStart(rawStart, cutoff, tz)
                } else {
                    todayStartCal.timeInMillis
                }
                val baseEndExclusive = if (rawEnd != null) {
                    val endCal = Calendar.getInstance(tz).apply {
                        timeInMillis = BusinessCalendar.utcMillisToLocalBusinessStart(rawEnd, cutoff, tz)
                        add(Calendar.DAY_OF_MONTH, 1)
                    }
                    endCal.timeInMillis
                } else {
                    (todayStartCal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis
                }
                val spanDays = ((baseEndExclusive - baseStart) / 86_400_000L).toInt().coerceAtLeast(1)
                val shiftedStart = Calendar.getInstance(tz).apply {
                    timeInMillis = baseStart
                    add(Calendar.DAY_OF_MONTH, params.offset * spanDays)
                }.timeInMillis
                val shiftedEnd = Calendar.getInstance(tz).apply {
                    timeInMillis = baseEndExclusive
                    add(Calendar.DAY_OF_MONTH, params.offset * spanDays)
                }.timeInMillis
                val lastShown = shiftedEnd - 86_400_000L
                val title = "${formatDateShort(shiftedStart)} – ${formatDateShort(lastShown)}"
                PeriodRange(shiftedStart, shiftedEnd, title, spanDays, todayKey)
            }
        }
    }

    private fun buildDailyBars(
        rows: List<TimeBucketValueRow>,
        range: PeriodRange,
        cutoffHour: Int
    ): List<ChartBarPoint> {
        val byKey = rows.associate { it.bucketKey to it.value }
        val tz = TimeZone.getDefault()
        val cal = Calendar.getInstance(tz).apply { timeInMillis = range.startMillis }
        val points = mutableListOf<ChartBarPoint>()
        var guard = 0
        while (cal.timeInMillis < range.endMillis && guard < 90) {
            val key = BusinessCalendar.businessDayKey(cal.timeInMillis + 60_000L, cutoffHour, tz)
            points.add(ChartBarPoint(label = formatDayMonth(key), value = byKey[key] ?: 0L))
            cal.add(Calendar.DAY_OF_MONTH, 1)
            guard++
        }
        return points
    }

    private fun buildWeeklyBars(
        rows: List<TimeBucketValueRow>,
        range: PeriodRange,
        cutoffHour: Int
    ): List<ChartBarPoint> {
        val tz = TimeZone.getDefault()
        val weekSums = linkedMapOf<String, Long>()
        val cal = Calendar.getInstance(tz).apply {
            timeInMillis = range.startMillis
            firstDayOfWeek = Calendar.MONDAY
        }
        while (cal.timeInMillis < range.endMillis) {
            val mondayCal = (cal.clone() as Calendar).apply {
                val dow = get(Calendar.DAY_OF_WEEK)
                val diff = if (dow == Calendar.SUNDAY) -6 else Calendar.MONDAY - dow
                add(Calendar.DAY_OF_MONTH, diff)
            }
            val weekKey = BusinessCalendar.businessDayKey(mondayCal.timeInMillis + 60_000L, cutoffHour, tz)
            weekSums.putIfAbsent(weekKey, 0L)
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }
        rows.forEach { row ->
            val dayStart = BusinessCalendar.calendarForBusinessDayStart(row.bucketKey, cutoffHour, tz)
            val dow = dayStart.get(Calendar.DAY_OF_WEEK)
            val diff = if (dow == Calendar.SUNDAY) -6 else Calendar.MONDAY - dow
            dayStart.add(Calendar.DAY_OF_MONTH, diff)
            val weekKey = BusinessCalendar.businessDayKey(dayStart.timeInMillis + 60_000L, cutoffHour, tz)
            weekSums[weekKey] = (weekSums[weekKey] ?: 0L) + row.value
        }
        return weekSums.entries.map { (k, v) -> ChartBarPoint(label = formatDayMonth(k), value = v) }
    }

    private fun buildMonthlyBars(rows: List<TimeBucketValueRow>, range: PeriodRange): List<ChartBarPoint> {
        val byKey = rows.associate { it.bucketKey to it.value }
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply { timeInMillis = range.startMillis }
        val points = mutableListOf<ChartBarPoint>()
        repeat(12) {
            val year = cal.get(Calendar.YEAR)
            val month = (cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
            val key = "$year-$month"
            points.add(ChartBarPoint(label = formatMonthLabel(key), value = byKey[key] ?: 0L))
            cal.add(Calendar.MONTH, 1)
        }
        return points
    }

    private fun buildHourlyBars(rows: List<TimeBucketValueRow>): List<ChartBarPoint> {
        val byHour = rows.associate { it.bucketKey.toIntOrNull() to it.value }
        val nonZeroHours = rows.mapNotNull { it.bucketKey.toIntOrNull() }
        val minHour = (nonZeroHours.minOrNull() ?: 7).coerceAtMost(7)
        val maxHour = (nonZeroHours.maxOrNull() ?: 21).coerceAtLeast(21)
        return (minHour..maxHour).map { h ->
            ChartBarPoint(
                label = h.toString().padStart(2, '0'),
                value = byHour[h] ?: 0L
            )
        }
    }

    private data class SummaryBundle(
        val totals: com.example.data.local.dao.OrderTotalsRow,
        val totalCups: Int,
        val totalExpense: Long,
        val menuSales: List<MenuSalesRow>,
        val variantSales: List<VariantSalesRow>
    )

    private data class StockHppBundle(
        val hppSummary: HppSummaryRow,
        val purchaseTotal: Long,
        val usageRows: List<IngredientUsageRow>
    )

    private data class ChartsListsBundle(
        val periodBuckets: List<TimeBucketValueRow>,
        val hourBuckets: List<TimeBucketValueRow>,
        val orders: List<OrderWithLines>,
        val expenses: List<ExpenseEntity>,
        val dailyClose: DailyCloseEntity?
    )

    private data class KasPayrollPromoBundle(
        val kasCash: Long,
        val kasQris: Long,
        val payrollPaid: Long,
        val promoRows: List<PromoSalesRow>,
        val dayOpen: com.example.data.local.entity.DayOpenEntity?
    )

    class Factory(
        private val appContext: Context,
        private val posRepository: PosRepository,
        private val settingsRepository: SettingsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return LaporanViewModel(appContext, posRepository, settingsRepository) as T
        }
    }
}

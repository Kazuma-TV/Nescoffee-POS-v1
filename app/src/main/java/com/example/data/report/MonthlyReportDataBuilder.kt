package com.example.data.report

import com.example.data.local.ProfitCalculator
import com.example.data.local.dao.MenuSalesRow
import com.example.data.local.dao.MonthlyStockSummaryRow
import com.example.data.local.dao.PayrollEmployeeSummaryRow
import com.example.data.local.dao.PromoSalesRow
import com.example.data.local.entity.ExpenseEntity
import com.example.data.local.entity.KasEntryEntity
import com.example.data.local.entity.KasEntryType
import com.example.data.local.entity.OrderWithLines
import com.example.data.local.entity.PaymentMethod
import com.example.util.BusinessCalendar
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

data class YearMonthKey(val year: Int, val month: Int) { // month: 1..12
    fun formatIso(): String = String.format(Locale.US, "%04d-%02d", year, month)

    fun shiftMonths(delta: Int): YearMonthKey {
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
            clear()
            set(year, month - 1, 15, 12, 0, 0)
            add(Calendar.MONTH, delta)
        }
        return YearMonthKey(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
    }

    fun formatIndonesianTitle(): String {
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
            clear()
            set(year, month - 1, 15, 12, 0, 0)
        }
        val idLocale = Locale.Builder().setLanguage("id").setRegion("ID").build()
        return SimpleDateFormat("MMMM yyyy", idLocale).format(cal.time)
            .replaceFirstChar { if (it.isLowerCase()) it.titlecase(idLocale) else it.toString() }
    }

    fun rangeMillis(cutoffHour: Int, timeZone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
        val start = Calendar.getInstance(timeZone).apply {
            clear()
            set(year, month - 1, 1, cutoffHour, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val end = (start.clone() as Calendar).apply { add(Calendar.MONTH, 1) }
        return start.timeInMillis to end.timeInMillis
    }

    fun firstAndLastDayKeys(): Pair<String, String> {
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply {
            clear()
            set(year, month - 1, 1, 12, 0, 0)
        }
        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val first = String.format(Locale.US, "%04d-%02d-01", year, month)
        val last = String.format(Locale.US, "%04d-%02d-%02d", year, month, maxDay)
        return first to last
    }

    companion object {
        fun fromMillis(epochMillis: Long, cutoffHour: Int, timeZone: TimeZone = TimeZone.getDefault()): YearMonthKey {
            val dayKey = BusinessCalendar.businessDayKey(epochMillis, cutoffHour, timeZone)
            return YearMonthKey(dayKey.substring(0, 4).toInt(), dayKey.substring(5, 7).toInt())
        }

        fun defaultLastMonth(nowMillis: Long = System.currentTimeMillis(), cutoffHour: Int = 4, timeZone: TimeZone = TimeZone.getDefault()): YearMonthKey {
            return fromMillis(nowMillis, cutoffHour, timeZone).shiftMonths(-1)
        }
    }
}

data class MonthlyMenuRow(
    val name: String,
    val cupsSold: Int,
    val omzet: Long,
    val hpp: Long?,
    val marginPct: Double?
)

data class MonthlyDailyRow(
    val dayKey: String,
    val dayLabel: String,
    val omzet: Long,
    val cups: Int,
    val profit: Long
)

data class MonthlyKasFlowSummary(
    val openingBalance: Long,
    val salesIn: Long,
    val expensesOut: Long,
    val stockPurchaseOut: Long,
    val payrollOut: Long,
    val manualAddIn: Long,
    val manualTakeOut: Long,
    val netTransfer: Long,
    val correctionsNet: Long,
    val closingBalance: Long
)

data class MonthlyQualityNotes(
    val voidedCount: Int,
    val editedCount: Int,
    val cupsWithoutHpp: Int,
    val omzetCoveragePct: Double?,
    val openDaysCount: Int,
    val daysWithoutDailyClose: Int,
    val isCurrentMonth: Boolean
)

data class MonthlyReportData(
    val boothName: String,
    val period: YearMonthKey,
    val periodLabel: String,
    val generatedAtMillis: Long,
    val hppEnabled: Boolean,
    val promoEnabled: Boolean,
    val payrollEnabled: Boolean,
    val includeEmployeeDetails: Boolean,
    val kasEnabled: Boolean,
    val stockEnabled: Boolean,
    // 1. Ringkasan
    val transactionCount: Int,
    val totalCups: Int,
    val grossSales: Long,
    val promoDiscount: Long,
    val totalOmzet: Long,
    val coveredOmzet: Long,
    val totalHpp: Long,
    val totalExpense: Long,
    val netProfitBeforeSalary: Long,
    val totalPayrollPaid: Long,
    val openDaysCount: Int,
    // 2. Metode
    val tunaiTotal: Long,
    val qrisTotal: Long,
    // 3. Menu (top 10 + Menu lainnya)
    val menuRows: List<MonthlyMenuRow>,
    // 4. Harian
    val dailyRows: List<MonthlyDailyRow>,
    // 5. Pengeluaran
    val expenses: List<ExpenseEntity>,
    // 6. Promo
    val promoRows: List<PromoSalesRow>,
    val promoFreeCupsHpp: Long,
    // 7. Gaji (NEVER contains phone numbers)
    val payrollByEmployee: List<PayrollEmployeeSummaryRow>,
    // 8. Kas
    val kasFlow: MonthlyKasFlowSummary?,
    // 9. Stok
    val stockRows: List<MonthlyStockSummaryRow>,
    // 10. Catatan kualitas
    val quality: MonthlyQualityNotes
) {
    val isEmptyPeriod: Boolean
        get() = transactionCount == 0 && totalOmzet == 0L
}

object MonthlyReportDataBuilder {

    fun buildPdfFileName(boothName: String, period: YearMonthKey): String {
        val safeBooth = boothName.trim()
            .replace(Regex("[^A-Za-z0-9]+"), "-")
            .trim('-')
            .ifEmpty { "Toko" }
        return "Laporan-$safeBooth-${period.formatIso()}.pdf"
    }

    fun buildCsvFileName(boothName: String, period: YearMonthKey): String {
        val safeBooth = boothName.trim()
            .replace(Regex("[^A-Za-z0-9]+"), "-")
            .trim('-')
            .ifEmpty { "Toko" }
        return "Transaksi-$safeBooth-${period.formatIso()}.csv"
    }

    fun buildMenuTop10(rows: List<MenuSalesRow>, hppEnabled: Boolean): List<MonthlyMenuRow> {
        val sorted = rows.sortedWith(compareByDescending<MenuSalesRow> { it.omzet }.thenBy { it.itemName.lowercase() })
        val top10 = sorted.take(10).map { r ->
            val hasHpp = hppEnabled && r.coveredOmzet > 0L
            val hppVal = if (hasHpp) r.totalHpp else null
            val margin = if (hasHpp) ((r.coveredOmzet - r.totalHpp) * 100.0) / r.coveredOmzet else null
            MonthlyMenuRow(r.itemName, r.cupsSold, r.omzet, hppVal, margin)
        }
        val rest = sorted.drop(10)
        if (rest.isEmpty()) return top10
        val restCups = rest.sumOf { it.cupsSold }
        val restOmzet = rest.sumOf { it.omzet }
        val restCovered = rest.sumOf { it.coveredOmzet }
        val restHpp = rest.sumOf { it.totalHpp }
        val restHasHpp = hppEnabled && restCovered > 0L
        return top10 + MonthlyMenuRow(
            name = "Menu lainnya",
            cupsSold = restCups,
            omzet = restOmzet,
            hpp = if (restHasHpp) restHpp else null,
            marginPct = if (restHasHpp) ((restCovered - restHpp) * 100.0) / restCovered else null
        )
    }

    fun computeKasFlow(openingBalance: Long, entries: List<KasEntryEntity>): MonthlyKasFlowSummary {
        var salesIn = 0L
        var expensesOut = 0L
        var stockPurchaseOut = 0L
        var payrollOut = 0L
        var manualAddIn = 0L
        var manualTakeOut = 0L
        var netTransfer = 0L
        var correctionsNet = 0L

        for (e in entries) {
            if (e.deleted) continue
            when (e.type) {
                KasEntryType.PENJUALAN, KasEntryType.REFUND, KasEntryType.VOID -> salesIn += e.amount
                KasEntryType.PENGELUARAN, KasEntryType.BIAYA -> expensesOut += e.amount
                KasEntryType.BELANJA_BAHAN -> stockPurchaseOut += e.amount
                KasEntryType.GAJI -> payrollOut += e.amount
                KasEntryType.TAMBAH -> manualAddIn += e.amount
                KasEntryType.AMBIL -> manualTakeOut += e.amount
                KasEntryType.TRANSFER_MASUK, KasEntryType.TRANSFER_KELUAR -> netTransfer += e.amount
                KasEntryType.KOREKSI, KasEntryType.SALDO_AWAL -> correctionsNet += e.amount
                else -> correctionsNet += e.amount
            }
        }
        val netDelta = salesIn + expensesOut + stockPurchaseOut + payrollOut + manualAddIn + manualTakeOut + netTransfer + correctionsNet
        return MonthlyKasFlowSummary(
            openingBalance = openingBalance,
            salesIn = salesIn,
            expensesOut = expensesOut,
            stockPurchaseOut = stockPurchaseOut,
            payrollOut = payrollOut,
            manualAddIn = manualAddIn,
            manualTakeOut = manualTakeOut,
            netTransfer = netTransfer,
            correctionsNet = correctionsNet,
            closingBalance = openingBalance + netDelta
        )
    }

    fun buildReport(
        boothName: String,
        period: YearMonthKey,
        nowMillis: Long,
        cutoffHour: Int,
        hppEnabled: Boolean,
        promoEnabled: Boolean,
        payrollEnabled: Boolean,
        includeEmployeeDetails: Boolean,
        kasEnabled: Boolean,
        stockEnabled: Boolean,
        transactionCount: Int,
        totalCups: Int,
        grossSales: Long,
        promoDiscount: Long,
        totalOmzet: Long,
        tunaiTotal: Long,
        qrisTotal: Long,
        coveredOmzet: Long,
        totalHpp: Long,
        missingHppCups: Int,
        expenses: List<ExpenseEntity>,
        menuRowsRaw: List<MenuSalesRow>,
        dailyOmzet: Map<String, Long>,
        dailyCups: Map<String, Int>,
        dailyProfit: Map<String, Long>,
        promoRows: List<PromoSalesRow>,
        promoFreeCupsHpp: Long,
        totalPayrollPaid: Long,
        payrollByEmployee: List<PayrollEmployeeSummaryRow>,
        kasOpeningBalance: Long,
        kasEntries: List<KasEntryEntity>,
        stockRows: List<MonthlyStockSummaryRow>,
        voidedCount: Int,
        editedCount: Int,
        openDayKeys: Set<String>,
        closedDayKeys: Set<String>
    ): MonthlyReportData {
        val totalExpense = expenses.sumOf { it.amount }
        val netProfit = ProfitCalculator.computeNetProfitBeforeSalary(
            hppEnabled = hppEnabled,
            totalOmzet = totalOmzet,
            coveredOmzet = coveredOmzet,
            totalHpp = totalHpp,
            totalExpense = totalExpense
        )
        val allDayKeys = (dailyOmzet.keys + dailyCups.keys + dailyProfit.keys).sorted()
        val dailyRows = allDayKeys.map { key ->
            val label = key.takeLast(2)
            MonthlyDailyRow(
                dayKey = key,
                dayLabel = label,
                omzet = dailyOmzet[key] ?: 0L,
                cups = dailyCups[key] ?: 0,
                profit = dailyProfit[key] ?: 0L
            )
        }
        val omzetCoveragePct = if (hppEnabled && totalOmzet > 0L) {
            (coveredOmzet * 100.0) / totalOmzet
        } else null
        val daysWithoutClose = openDayKeys.count { it !in closedDayKeys }
        val currentMonth = YearMonthKey.fromMillis(nowMillis, cutoffHour)

        return MonthlyReportData(
            boothName = boothName,
            period = period,
            periodLabel = period.formatIndonesianTitle(),
            generatedAtMillis = nowMillis,
            hppEnabled = hppEnabled,
            promoEnabled = promoEnabled,
            payrollEnabled = payrollEnabled,
            includeEmployeeDetails = includeEmployeeDetails,
            kasEnabled = kasEnabled,
            stockEnabled = stockEnabled,
            transactionCount = transactionCount,
            totalCups = totalCups,
            grossSales = grossSales,
            promoDiscount = promoDiscount,
            totalOmzet = totalOmzet,
            coveredOmzet = coveredOmzet,
            totalHpp = totalHpp,
            totalExpense = totalExpense,
            netProfitBeforeSalary = netProfit,
            totalPayrollPaid = totalPayrollPaid,
            openDaysCount = openDayKeys.size,
            tunaiTotal = tunaiTotal,
            qrisTotal = qrisTotal,
            menuRows = buildMenuTop10(menuRowsRaw, hppEnabled),
            dailyRows = dailyRows,
            expenses = expenses,
            promoRows = if (promoEnabled) promoRows else emptyList(),
            promoFreeCupsHpp = if (promoEnabled) promoFreeCupsHpp else 0L,
            payrollByEmployee = if (payrollEnabled && includeEmployeeDetails) payrollByEmployee else emptyList(),
            kasFlow = if (kasEnabled) computeKasFlow(kasOpeningBalance, kasEntries) else null,
            stockRows = if (stockEnabled) stockRows else emptyList(),
            quality = MonthlyQualityNotes(
                voidedCount = voidedCount,
                editedCount = editedCount,
                cupsWithoutHpp = if (hppEnabled) missingHppCups else 0,
                omzetCoveragePct = omzetCoveragePct,
                openDaysCount = openDayKeys.size,
                daysWithoutDailyClose = daysWithoutClose,
                isCurrentMonth = period == currentMonth
            )
        )
    }

    /**
     * One CSV row per order line for the month:
     * tanggal_bisnis,jam,nomor_pesanan,menu,varian,jumlah,harga_satuan,diskon,total_baris,metode_bayar,status
     */
    fun buildTransactionCsv(
        orders: List<OrderWithLines>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val timeFmt = SimpleDateFormat("HH:mm", Locale.US).apply { this.timeZone = timeZone }
        val sb = StringBuilder()
        sb.appendLine("tanggal_bisnis,jam,nomor_pesanan,menu,varian,jumlah,harga_satuan,diskon,total_baris,metode_bayar,status")
        for (owl in orders) {
            val o = owl.order
            val timeStr = timeFmt.format(Date(o.createdAtMillis))
            val orderNum = "#${o.orderNumber.toString().padStart(3, '0')}"
            val method = if (o.paymentMethod == PaymentMethod.QRIS) "QRIS" else "Tunai"
            val status = when {
                o.isVoided -> "VOID"
                o.editCount > 0 -> "DIEDIT"
                else -> "OK"
            }
            for (lwl in owl.lines) {
                val l = lwl.line
                val variants = lwl.variants.joinToString("; ") { "${it.groupNameSnapshot}: ${it.optionNameSnapshot}" }
                sb.append(csvEscape(o.businessDayKey)).append(',')
                sb.append(csvEscape(timeStr)).append(',')
                sb.append(csvEscape(orderNum)).append(',')
                sb.append(csvEscape(l.itemNameSnapshot)).append(',')
                sb.append(csvEscape(variants)).append(',')
                sb.append(l.quantity).append(',')
                sb.append(l.unitPriceSnapshot).append(',')
                sb.append(l.discountAmount).append(',')
                sb.append(l.lineTotalSnapshot).append(',')
                sb.append(csvEscape(method)).append(',')
                sb.appendLine(csvEscape(status))
            }
        }
        return sb.toString()
    }

    private fun csvEscape(value: String): String {
        val needsQuote = value.contains(',') || value.contains('"') || value.contains('\n') || value.contains('\r')
        return if (needsQuote) "\"${value.replace("\"", "\"\"")}\"" else value
    }
}

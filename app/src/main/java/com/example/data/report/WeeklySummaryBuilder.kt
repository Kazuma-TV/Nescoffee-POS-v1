package com.example.data.report

import com.example.util.BusinessCalendar
import com.example.util.formatDateTimeShort
import com.example.util.formatRupiah
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

data class WeeklyTopMenu(
    val name: String,
    val cupsSold: Int,
    val omzet: Long
)

data class WeeklyPromoHighlight(
    val name: String,
    val applications: Int,
    val freeUnits: Int,
    val discountAmount: Long
)

data class WeeklySummaryData(
    val boothName: String,
    val weekStartDayKey: String,
    val weekEndDayKey: String,
    val rangeShortLabel: String, // e.g. "08-14 Des"
    val transactionCount: Int,
    val totalCups: Int,
    val openDaysCount: Int,
    val totalOmzet: Long,
    val previousOmzet: Long,
    val omzetDeltaPct: Double?,
    val netProfit: Long,
    val previousProfit: Long,
    val profitDeltaPct: Double?,
    val prevWeekHadSales: Boolean,
    val topMenus: List<WeeklyTopMenu>,
    val promoEnabled: Boolean,
    val topPromo: WeeklyPromoHighlight?,
    val stockEnabled: Boolean,
    val lowOrEmptyStockCount: Int,
    val topLowStockNames: List<String>,
    val kasEnabled: Boolean,
    val kasCashBalance: Long,
    val kasQrisBalance: Long,
    val lastBackupAtMillis: Long?
)

object WeeklySummaryBuilder {

    /**
     * Returns the Monday business day key (yyyy-MM-dd) of the LAST completed week (Monday–Sunday),
     * relative to [nowMillis] and [cutoffHour].
     */
    fun lastCompletedWeekStartKey(
        nowMillis: Long,
        cutoffHour: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val todayKey = BusinessCalendar.businessDayKey(nowMillis, cutoffHour, timeZone)
        val cal = BusinessCalendar.calendarForBusinessDayStart(todayKey, cutoffHour = 12, timeZone = timeZone)
        val dow = cal.get(Calendar.DAY_OF_WEEK)
        // Days since Monday (Mon=0, Tue=1, ..., Sun=6)
        val offsetFromMonday = when (dow) {
            Calendar.MONDAY -> 0
            Calendar.TUESDAY -> 1
            Calendar.WEDNESDAY -> 2
            Calendar.THURSDAY -> 3
            Calendar.FRIDAY -> 4
            Calendar.SATURDAY -> 5
            Calendar.SUNDAY -> 6
            else -> 0
        }
        // Go back to this week's Monday, then subtract 7 days for LAST completed week
        cal.add(Calendar.DAY_OF_MONTH, -(offsetFromMonday + 7))
        val y = cal.get(Calendar.YEAR)
        val m = (cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        val d = cal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        return "$y-$m-$d"
    }

    fun weekEndDayKey(weekStartDayKey: String, timeZone: TimeZone = TimeZone.getDefault()): String =
        BusinessCalendar.shiftBusinessDayKey(weekStartDayKey, 6, timeZone)

    fun weekRangeMillis(
        weekStartDayKey: String,
        cutoffHour: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Pair<Long, Long> {
        val start = BusinessCalendar.calendarForBusinessDayStart(weekStartDayKey, cutoffHour, timeZone)
        val end = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 7) }
        return start.timeInMillis to end.timeInMillis
    }

    fun formatRangeShort(
        startDayKey: String,
        endDayKey: String,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val idLocale = Locale.Builder().setLanguage("id").setRegion("ID").build()
        val sCal = BusinessCalendar.calendarForBusinessDayStart(startDayKey, 12, timeZone)
        val eCal = BusinessCalendar.calendarForBusinessDayStart(endDayKey, 12, timeZone)
        val sDay = sCal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        val eDay = eCal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        val sMonth = SimpleDateFormat("MMM", idLocale).format(sCal.time)
        val eMonth = SimpleDateFormat("MMM", idLocale).format(eCal.time)
        return if (sMonth == eMonth) {
            "$sDay-$eDay $eMonth"
        } else {
            "$sDay $sMonth-$eDay $eMonth"
        }
    }

    fun computeDeltaPct(current: Long, previous: Long, previousHasSales: Boolean): Double? {
        if (!previousHasSales || previous == 0L) return null
        return ((current - previous).toDouble() * 100.0) / abs(previous.toDouble())
    }

    fun formatDeltaPct(deltaPct: Double?): String {
        if (deltaPct == null) return "-"
        val sign = if (deltaPct >= 0.0) "+" else "-"
        return String.format(Locale.US, "%s%.0f%%", sign, abs(deltaPct))
    }

    fun notificationTitle(data: WeeklySummaryData): String =
        "Ringkasan minggu lalu (${data.rangeShortLabel})"

    fun notificationCollapsedBody(data: WeeklySummaryData): String =
        "Omzet ${formatRupiah(data.totalOmzet)} (${formatDeltaPct(data.omzetDeltaPct)}) · " +
            "Laba ${formatRupiah(data.netProfit)} · ${data.totalCups} cup"

    fun notificationExpandedBody(data: WeeklySummaryData): String = buildString {
        appendLine("Omzet: ${formatRupiah(data.totalOmzet)} (${formatDeltaPct(data.omzetDeltaPct)})")
        appendLine("Laba: ${formatRupiah(data.netProfit)} (${formatDeltaPct(data.profitDeltaPct)})")
        appendLine("Terjual: ${data.totalCups} cup · ${data.openDaysCount} hari buka")
        if (data.topMenus.isNotEmpty()) {
            appendLine("Top menu: ${data.topMenus.joinToString(", ") { "${it.name} (${it.cupsSold})" }}")
        }
        if (data.promoEnabled && data.topPromo != null) {
            appendLine("Promo terlaris: ${data.topPromo.name} (${data.topPromo.applications}x)")
        }
        if (data.stockEnabled) {
            if (data.lowOrEmptyStockCount > 0) {
                appendLine("Stok menipis/habis: ${data.lowOrEmptyStockCount} (${data.topLowStockNames.joinToString(", ")})")
            } else {
                appendLine("Stok aman")
            }
        }
        if (data.kasEnabled) {
            appendLine("Kas tunai: ${formatRupiah(data.kasCashBalance)} · Saldo QRIS: ${formatRupiah(data.kasQrisBalance)}")
        }
        val backupText = data.lastBackupAtMillis?.let(::formatDateTimeShort) ?: "Belum pernah"
        append("Backup terakhir: $backupText")
    }

    fun formatWhatsAppShareText(data: WeeklySummaryData): String = buildString {
        appendLine("*Ringkasan Mingguan - ${data.boothName}*")
        appendLine("Periode: ${data.rangeShortLabel} (${data.weekStartDayKey} s/d ${data.weekEndDayKey})")
        appendLine()
        appendLine("Omzet: ${formatRupiah(data.totalOmzet)} (${formatDeltaPct(data.omzetDeltaPct)})")
        appendLine("Laba: ${formatRupiah(data.netProfit)} (${formatDeltaPct(data.profitDeltaPct)})")
        appendLine("Cup terjual: ${data.totalCups} cup (${data.transactionCount} transaksi)")
        appendLine("Hari buka: ${data.openDaysCount} hari")
        if (data.topMenus.isNotEmpty()) {
            appendLine()
            appendLine("Menu terlaris:")
            data.topMenus.forEachIndexed { i, m ->
                appendLine("${i + 1}. ${m.name} - ${m.cupsSold} cup (${formatRupiah(m.omzet)})")
            }
        }
        if (data.promoEnabled && data.topPromo != null) {
            appendLine()
            appendLine("Promo terlaris: ${data.topPromo.name} (${data.topPromo.applications}x, gratis ${data.topPromo.freeUnits} cup)")
        }
        if (data.stockEnabled && data.lowOrEmptyStockCount > 0) {
            appendLine()
            appendLine("Stok menipis/habis (${data.lowOrEmptyStockCount}): ${data.topLowStockNames.joinToString(", ")}")
        }
        if (data.kasEnabled) {
            appendLine()
            appendLine("Kas tunai: ${formatRupiah(data.kasCashBalance)}")
            appendLine("Saldo QRIS: ${formatRupiah(data.kasQrisBalance)}")
        }
        val backupText = data.lastBackupAtMillis?.let(::formatDateTimeShort) ?: "Belum pernah"
        appendLine()
        append("Backup terakhir: $backupText")
    }
}

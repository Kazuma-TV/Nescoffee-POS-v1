package com.example.data.local

import com.example.data.local.entity.PayrollAdjustmentEntity
import com.example.data.local.entity.PayrollPayoutEntity
import com.example.data.local.entity.PayrollPeriodType
import com.example.data.local.entity.PayrollRounding
import com.example.data.local.entity.PayrollStatus
import com.example.util.BusinessCalendar
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

data class PayrollAdjustmentDraft(
    val id: Long = 0L,
    val label: String,
    val amount: Long
)

data class PayrollComputationResult(
    val baseProfit: Long,
    val percentBp: Long,
    val rawComputedAmount: Long,
    val computedAmount: Long,
    val adjustmentTotal: Long,
    val finalAmount: Long
) {
    val canSave: Boolean get() = finalAmount > 0L
    val isBaseNonPositive: Boolean get() = baseProfit <= 0L
}

data class DailyProfitSnapshot(
    val businessDate: String,
    val baseProfit: Long,
    val cupsWithoutHpp: Int,
    val isClosed: Boolean
)

enum class PayrollPeriodPreset(val label: String, val periodType: String) {
    HARI_INI("Hari ini", PayrollPeriodType.HARIAN),
    KEMARIN("Kemarin", PayrollPeriodType.HARIAN),
    MINGGU_INI("Minggu ini", PayrollPeriodType.MINGGUAN),
    MINGGU_LALU("Minggu lalu", PayrollPeriodType.MINGGUAN),
    BULAN_INI("Bulan ini", PayrollPeriodType.BULANAN),
    BULAN_LALU("Bulan lalu", PayrollPeriodType.BULANAN),
    KUSTOM("Kustom", PayrollPeriodType.KUSTOM)
}

/**
 * Single shared profit formula used by BOTH Laporan and Payroll calculations so they can never diverge.
 * Salary payouts are NEVER included in this calculation.
 */
object ProfitCalculator {
    fun computeNetProfitBeforeSalary(
        hppEnabled: Boolean,
        totalOmzet: Long,
        coveredOmzet: Long,
        totalHpp: Long,
        totalExpense: Long
    ): Long {
        return if (hppEnabled) {
            (coveredOmzet - totalHpp) - totalExpense
        } else {
            totalOmzet - totalExpense
        }
    }
}

object PayrollCalculator {
    private val idLocale = Locale.Builder().setLanguage("id").setRegion("ID").build()
    private val idSymbols = DecimalFormatSymbols(idLocale)
    private val moshi = Moshi.Builder().build()
    private val stringListType = Types.newParameterizedType(List::class.java, String::class.java)
    private val stringListAdapter = moshi.adapter<List<String>>(stringListType)

    /** Parse decimal percentage (up to 2 decimals, comma or dot) into basis points (1000 = 10%). */
    fun parsePercentToBp(input: String): Long? {
        val cleaned = input.trim().replace("%", "").replace(" ", "").replace(',', '.')
        if (cleaned.isEmpty()) return null
        return try {
            val bd = BigDecimal(cleaned)
            if (bd < BigDecimal.ZERO || bd > BigDecimal(100)) return null
            bd.multiply(BigDecimal(100))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact()
        } catch (_: Exception) {
            null
        }
    }

    fun formatBpPercent(bp: Long): String {
        val bd = BigDecimal(bp).divide(BigDecimal(100))
        val df = DecimalFormat("0.##", idSymbols)
        return "${df.format(bd)}%"
    }

    fun formatBpInput(bp: Long): String {
        val bd = BigDecimal(bp).divide(BigDecimal(100)).stripTrailingZeros()
        val plain = if (bd.compareTo(BigDecimal.ZERO) == 0) "0" else bd.toPlainString()
        return plain.replace('.', ',')
    }

    fun roundAmount(rawAmount: Long, rounding: String): Long {
        val step = PayrollRounding.stepRupiah(rounding)
        if (step <= 0L || rawAmount <= 0L) return rawAmount
        val half = step / 2L
        return ((rawAmount + half) / step) * step
    }

    fun computePayout(
        baseProfit: Long,
        percentBp: Long,
        rounding: String,
        adjustments: List<PayrollAdjustmentDraft>
    ): PayrollComputationResult {
        val positiveBase = maxOf(0L, baseProfit)
        val rawComputed = if (positiveBase == 0L || percentBp <= 0L) {
            0L
        } else {
            BigDecimal(positiveBase)
                .multiply(BigDecimal(percentBp))
                .divide(BigDecimal(10_000L), 0, RoundingMode.DOWN)
                .longValueExact()
        }
        val roundedComputed = roundAmount(rawComputed, rounding)
        val adjTotal = adjustments.sumOf { it.amount }
        val finalAmount = roundedComputed + adjTotal
        return PayrollComputationResult(
            baseProfit = baseProfit,
            percentBp = percentBp,
            rawComputedAmount = rawComputed,
            computedAmount = roundedComputed,
            adjustmentTotal = adjTotal,
            finalAmount = finalAmount
        )
    }

    fun computePayoutFromEntities(
        baseProfit: Long,
        percentBp: Long,
        rounding: String,
        adjustments: List<PayrollAdjustmentEntity>
    ): PayrollComputationResult = computePayout(
        baseProfit = baseProfit,
        percentBp = percentBp,
        rounding = rounding,
        adjustments = adjustments.map { PayrollAdjustmentDraft(it.id, it.label, it.amount) }
    )

    fun encodeWorkedDates(allDatesInRange: List<String>, selectedDates: Set<String>): String? {
        if (allDatesInRange.isNotEmpty() && selectedDates.containsAll(allDatesInRange)) {
            return null // null means every day in range
        }
        return stringListAdapter.toJson(selectedDates.toSortedSet().toList())
    }

    fun decodeWorkedDates(periodStart: String, periodEnd: String, workedDatesJson: String?): List<String> {
        if (workedDatesJson.isNullOrBlank()) {
            return datesInRange(periodStart, periodEnd)
        }
        return runCatching {
            stringListAdapter.fromJson(workedDatesJson)?.sorted() ?: datesInRange(periodStart, periodEnd)
        }.getOrElse { datesInRange(periodStart, periodEnd) }
    }

    fun datesInRange(startDayKey: String, endDayKey: String): List<String> {
        if (startDayKey > endDayKey) return emptyList()
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            val p = startDayKey.split("-")
            set(p[0].toInt(), p[1].toInt() - 1, p[2].toInt(), 12, 0, 0)
        }
        val endParts = endDayKey.split("-")
        val endCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(endParts[0].toInt(), endParts[1].toInt() - 1, endParts[2].toInt(), 12, 0, 0)
        }
        val result = mutableListOf<String>()
        var guard = 0
        while (cal.timeInMillis <= endCal.timeInMillis && guard < 400) {
            result += formatUtcDayKey(cal)
            cal.add(Calendar.DAY_OF_MONTH, 1)
            guard++
        }
        return result
    }

    fun addDays(dayKey: String, days: Int): String {
        val cal = utcCalForDayKey(dayKey)
        cal.add(Calendar.DAY_OF_MONTH, days)
        return formatUtcDayKey(cal)
    }

    fun computePresetRange(preset: PayrollPeriodPreset, todayKey: String): Pair<String, String> {
        val todayCal = utcCalForDayKey(todayKey)
        return when (preset) {
            PayrollPeriodPreset.HARI_INI -> todayKey to todayKey
            PayrollPeriodPreset.KEMARIN -> {
                val y = addDays(todayKey, -1)
                y to y
            }
            PayrollPeriodPreset.MINGGU_INI -> {
                val start = (todayCal.clone() as Calendar).apply {
                    firstDayOfWeek = Calendar.MONDAY
                    val dow = get(Calendar.DAY_OF_WEEK)
                    val diffToMon = if (dow == Calendar.SUNDAY) -6 else Calendar.MONDAY - dow
                    add(Calendar.DAY_OF_MONTH, diffToMon)
                }
                val end = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 6) }
                formatUtcDayKey(start) to formatUtcDayKey(end)
            }
            PayrollPeriodPreset.MINGGU_LALU -> {
                val start = (todayCal.clone() as Calendar).apply {
                    firstDayOfWeek = Calendar.MONDAY
                    val dow = get(Calendar.DAY_OF_WEEK)
                    val diffToMon = if (dow == Calendar.SUNDAY) -6 else Calendar.MONDAY - dow
                    add(Calendar.DAY_OF_MONTH, diffToMon - 7)
                }
                val end = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 6) }
                formatUtcDayKey(start) to formatUtcDayKey(end)
            }
            PayrollPeriodPreset.BULAN_INI -> {
                val start = (todayCal.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
                val end = (start.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                }
                formatUtcDayKey(start) to formatUtcDayKey(end)
            }
            PayrollPeriodPreset.BULAN_LALU -> {
                val start = (todayCal.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, 1)
                    add(Calendar.MONTH, -1)
                }
                val end = (start.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                }
                formatUtcDayKey(start) to formatUtcDayKey(end)
            }
            PayrollPeriodPreset.KUSTOM -> todayKey to todayKey
        }
    }

    /**
     * Suggests the period immediately following the employee's last PAID period,
     * or falls back to the current default period when there is no paid history.
     */
    fun suggestNextPeriod(
        lastPaidEndDate: String?,
        defaultPeriodType: String,
        todayKey: String
    ): Pair<String, String> {
        if (lastPaidEndDate.isNullOrBlank()) {
            return when (defaultPeriodType) {
                PayrollPeriodType.HARIAN -> computePresetRange(PayrollPeriodPreset.HARI_INI, todayKey)
                PayrollPeriodType.MINGGUAN -> computePresetRange(PayrollPeriodPreset.MINGGU_INI, todayKey)
                PayrollPeriodType.BULANAN -> computePresetRange(PayrollPeriodPreset.BULAN_INI, todayKey)
                else -> computePresetRange(PayrollPeriodPreset.HARI_INI, todayKey)
            }
        }
        val nextStart = addDays(lastPaidEndDate, 1)
        return when (defaultPeriodType) {
            PayrollPeriodType.HARIAN -> nextStart to nextStart
            PayrollPeriodType.MINGGUAN -> nextStart to addDays(nextStart, 6)
            PayrollPeriodType.BULANAN -> {
                val cal = utcCalForDayKey(nextStart)
                val end = (cal.clone() as Calendar).apply {
                    set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
                }
                nextStart to formatUtcDayKey(end)
            }
            else -> nextStart to maxOf(nextStart, todayKey)
        }
    }

    fun findOverlappingPaidDates(
        selectedDates: Set<String>,
        existingPaidPayouts: List<PayrollPayoutEntity>
    ): Set<String> {
        if (selectedDates.isEmpty()) return emptySet()
        val paidDates = mutableSetOf<String>()
        for (p in existingPaidPayouts) {
            if (p.status != PayrollStatus.PAID) continue
            paidDates += decodeWorkedDates(p.periodStart, p.periodEnd, p.workedDatesJson)
        }
        return selectedDates.intersect(paidDates)
    }

    fun dayRangeMillis(
        startDayKey: String,
        endDayKey: String,
        cutoffHour: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Pair<Long, Long> {
        val start = BusinessCalendar.calendarForBusinessDayStart(startDayKey, cutoffHour, timeZone).timeInMillis
        val end = BusinessCalendar.calendarForBusinessDayStart(endDayKey, cutoffHour, timeZone).apply {
            add(Calendar.DAY_OF_MONTH, 1)
        }.timeInMillis
        return start to end
    }

    fun utcMillisToDayKey(utcDayMillis: Long): String {
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = utcDayMillis
        }
        return formatUtcDayKey(cal)
    }

    private fun utcCalForDayKey(dayKey: String): Calendar {
        val parts = dayKey.split("-")
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(parts[0].toInt(), parts[1].toInt() - 1, parts[2].toInt(), 12, 0, 0)
        }
    }

    private fun formatUtcDayKey(cal: Calendar): String {
        val y = cal.get(Calendar.YEAR)
        val m = (cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        val d = cal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        return "$y-$m-$d"
    }
}

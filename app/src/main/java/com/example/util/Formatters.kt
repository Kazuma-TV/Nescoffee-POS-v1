package com.example.util

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

private val indonesianLocale: Locale = Locale.Builder().setLanguage("id").setRegion("ID").build()
private val indonesianSymbols: DecimalFormatSymbols = DecimalFormatSymbols(indonesianLocale)
private val MONTH_NAMES_SHORT = listOf("Jan", "Feb", "Mar", "Apr", "Mei", "Jun", "Jul", "Agu", "Sep", "Okt", "Nov", "Des")
private val BIG_DECIMAL_100 = BigDecimal(100)
private val BIG_DECIMAL_1000 = BigDecimal(1000)
private val BIG_DECIMAL_100_000 = BigDecimal(100_000L)

private val rupiahNumberFormat: ThreadLocal<NumberFormat> = ThreadLocal.withInitial {
    NumberFormat.getIntegerInstance(indonesianLocale).apply {
        isGroupingUsed = true
    }
}
private val milliUnitsFormat: ThreadLocal<DecimalFormat> = ThreadLocal.withInitial {
    DecimalFormat("#,##0.###", indonesianSymbols).apply {
        roundingMode = RoundingMode.HALF_UP
    }
}
private val unitCostFormat: ThreadLocal<DecimalFormat> = ThreadLocal.withInitial {
    DecimalFormat("#,##0.##", indonesianSymbols)
}
private val timeShortFormat: ThreadLocal<SimpleDateFormat> = ThreadLocal.withInitial {
    SimpleDateFormat("HH:mm", indonesianLocale)
}
private val dateTimeShortFormat: ThreadLocal<SimpleDateFormat> = ThreadLocal.withInitial {
    SimpleDateFormat("dd MMM yyyy, HH:mm", indonesianLocale)
}
private val dateShortFormat: ThreadLocal<SimpleDateFormat> = ThreadLocal.withInitial {
    SimpleDateFormat("dd MMM yyyy", indonesianLocale)
}
private val monthYearFormat: ThreadLocal<SimpleDateFormat> = ThreadLocal.withInitial {
    SimpleDateFormat("MMMM yyyy", indonesianLocale)
}

fun formatRupiah(amount: Long): String {
    val nf = rupiahNumberFormat.get()!!
    return if (amount < 0) {
        "-Rp ${nf.format(abs(amount))}"
    } else {
        "Rp ${nf.format(amount)}"
    }
}

fun formatNumber(value: Long): String {
    return rupiahNumberFormat.get()!!.format(value)
}

fun formatCompactRupiah(amount: Long): String {
    val absVal = abs(amount)
    val prefix = if (amount < 0) "-" else ""
    return when {
        absVal >= 1_000_000 -> "${prefix}${(absVal / 1_000_000)}jt"
        absVal >= 1_000 -> "${prefix}${(absVal / 1_000)}rb"
        else -> "$prefix$absVal"
    }
}

fun formatMilliUnits(milliUnits: Long): String {
    val bd = BigDecimal(milliUnits).divide(BIG_DECIMAL_1000)
    return milliUnitsFormat.get()!!.format(bd)
}

fun formatMilliUnitsInput(milliUnits: Long): String {
    val bd = BigDecimal(milliUnits).divide(BIG_DECIMAL_1000).stripTrailingZeros()
    val plain = if (bd.compareTo(BigDecimal.ZERO) == 0) "0" else bd.toPlainString()
    return plain.replace('.', ',')
}

fun parseMilliUnits(input: String, allowNegative: Boolean = false): Long? {
    val trimmed = input.trim().replace(" ", "")
    if (trimmed.isEmpty()) return null
    val normalized = trimmed.replace(',', '.')
    return try {
        val bd = BigDecimal(normalized)
        if (!allowNegative && bd < BigDecimal.ZERO) return null
        bd.multiply(BIG_DECIMAL_1000)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    } catch (_: Exception) {
        null
    }
}

fun formatUnitCostX100(costX100: Long): String {
    val absVal = abs(costX100)
    val bd = BigDecimal(absVal).divide(BIG_DECIMAL_100)
    val formatted = unitCostFormat.get()!!.format(bd)
    return if (costX100 < 0) "-Rp $formatted" else "Rp $formatted"
}

fun formatUnitCostX100Input(costX100: Long): String {
    val bd = BigDecimal(costX100).divide(BIG_DECIMAL_100).stripTrailingZeros()
    val plain = if (bd.compareTo(BigDecimal.ZERO) == 0) "0" else bd.toPlainString()
    return plain.replace('.', ',')
}

fun parseUnitCostX100(input: String): Long? {
    val trimmed = input.trim().replace(" ", "")
    if (trimmed.isEmpty()) return null
    val normalized = trimmed.replace(',', '.')
    return try {
        val bd = BigDecimal(normalized)
        if (bd < BigDecimal.ZERO) return null
        bd.multiply(BIG_DECIMAL_100)
            .setScale(0, RoundingMode.HALF_UP)
            .longValueExact()
    } catch (_: Exception) {
        null
    }
}

fun computePackUnitCostX100(packPriceRupiah: Long, packQtyMilli: Long): Long? {
    if (packPriceRupiah < 0L || packQtyMilli <= 0L) return null
    return try {
        BigDecimal(packPriceRupiah)
            .multiply(BIG_DECIMAL_100_000)
            .divide(BigDecimal(packQtyMilli), 0, RoundingMode.HALF_UP)
            .longValueExact()
    } catch (_: Exception) {
        null
    }
}

fun formatOrderNumber(orderNumber: Int): String {
    return "#${orderNumber.toString().padStart(3, '0')}"
}

fun formatTimeShort(epochMillis: Long): String {
    val sdf = timeShortFormat.get()!!
    val tz = TimeZone.getDefault()
    if (sdf.timeZone != tz) sdf.timeZone = tz
    return sdf.format(Date(epochMillis))
}

fun formatDateTimeShort(epochMillis: Long): String {
    val sdf = dateTimeShortFormat.get()!!
    val tz = TimeZone.getDefault()
    if (sdf.timeZone != tz) sdf.timeZone = tz
    return sdf.format(Date(epochMillis))
}

fun formatDateShort(epochMillis: Long): String {
    val sdf = dateShortFormat.get()!!
    val tz = TimeZone.getDefault()
    if (sdf.timeZone != tz) sdf.timeZone = tz
    return sdf.format(Date(epochMillis))
}

fun formatMonthYear(epochMillis: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
    val sdf = monthYearFormat.get()!!
    if (sdf.timeZone != timeZone) sdf.timeZone = timeZone
    return sdf.format(Date(epochMillis))
}

fun formatDayMonth(dayKey: String): String {
    // dayKey is yyyy-MM-dd
    val parts = dayKey.split("-")
    if (parts.size != 3) return dayKey
    return "${parts[2]}/${parts[1]}"
}

fun formatMonthLabel(monthKey: String): String {
    // monthKey is yyyy-MM
    val parts = monthKey.split("-")
    if (parts.size != 2) return monthKey
    val monthIdx = parts[1].toIntOrNull() ?: return monthKey
    return MONTH_NAMES_SHORT.getOrElse(monthIdx - 1) { monthKey }
}

/**
 * Business day logic using the device timezone and configurable cutoff hour (e.g. 04:00).
 * An order at 00:30 when cutoffHour = 4 belongs to the previous calendar date's business day.
 */
object BusinessCalendar {

    fun businessDayKey(epochMillis: Long, cutoffHour: Int, timeZone: TimeZone = TimeZone.getDefault()): String {
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = epochMillis
            add(Calendar.HOUR_OF_DAY, -cutoffHour)
        }
        val year = cal.get(Calendar.YEAR)
        val month = (cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        val day = cal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        return "$year-$month-$day"
    }

    fun calendarForBusinessDayStart(
        dayKey: String,
        cutoffHour: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Calendar {
        val parts = dayKey.split("-")
        val year = parts[0].toInt()
        val month = parts[1].toInt() - 1
        val day = parts[2].toInt()
        return Calendar.getInstance(timeZone).apply {
            clear()
            set(year, month, day, cutoffHour, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    fun currentBusinessDayStartMillis(nowMillis: Long, cutoffHour: Int, timeZone: TimeZone = TimeZone.getDefault()): Long {
        val key = businessDayKey(nowMillis, cutoffHour, timeZone)
        return calendarForBusinessDayStart(key, cutoffHour, timeZone).timeInMillis
    }

    fun businessDayRangeMillis(dayKey: String, cutoffHour: Int, timeZone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
        val start = calendarForBusinessDayStart(dayKey, cutoffHour, timeZone)
        val end = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 1) }
        return start.timeInMillis to end.timeInMillis
    }

    fun currentTimezoneOffsetMillis(nowMillis: Long = System.currentTimeMillis(), timeZone: TimeZone = TimeZone.getDefault()): Long {
        return timeZone.getOffset(nowMillis).toLong()
    }

    fun formatCutoffHour(cutoffHour: Int): String {
        return "${cutoffHour.coerceIn(0, 23).toString().padStart(2, '0')}:00"
    }

    fun utcMillisToLocalBusinessStart(utcDayMillis: Long, cutoffHour: Int, timeZone: TimeZone = TimeZone.getDefault()): Long {
        val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            timeInMillis = utcDayMillis
        }
        val localCal = Calendar.getInstance(timeZone).apply {
            clear()
            set(
                utcCal.get(Calendar.YEAR),
                utcCal.get(Calendar.MONTH),
                utcCal.get(Calendar.DAY_OF_MONTH),
                cutoffHour,
                0,
                0
            )
            set(Calendar.MILLISECOND, 0)
        }
        return localCal.timeInMillis
    }

    fun shiftBusinessDayKey(
        dayKey: String,
        deltaDays: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): String {
        val cal = calendarForBusinessDayStart(dayKey, cutoffHour = 12, timeZone = timeZone).apply {
            add(Calendar.DAY_OF_MONTH, deltaDays)
        }
        val year = cal.get(Calendar.YEAR)
        val month = (cal.get(Calendar.MONTH) + 1).toString().padStart(2, '0')
        val day = cal.get(Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
        return "$year-$month-$day"
    }
}

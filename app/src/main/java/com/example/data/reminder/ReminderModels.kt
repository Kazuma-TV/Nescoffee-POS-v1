package com.example.data.reminder

import java.util.Calendar
import java.util.TimeZone

enum class ReminderType(
    val key: String,
    val label: String,
    val description: String,
    val defaultHour: Int,
    val defaultMinute: Int,
    val navigateTarget: String,
    val notificationId: Int,
    val requiresKas: Boolean = false,
    val requiresStock: Boolean = false,
    val isWeekly: Boolean = false
) {
    BUKA_KASIR(
        key = "buka_kasir",
        label = "Buka kasir",
        description = "Ingatkan hitung modal awal jika kasir hari ini belum dibuka.",
        defaultHour = 6,
        defaultMinute = 30,
        navigateTarget = "kasir",
        notificationId = 5001,
        requiresKas = true
    ),
    TUTUP_KASIR(
        key = "tutup_kasir",
        label = "Tutup kasir",
        description = "Ingatkan tutup kasir jika ada transaksi namun belum ditutup.",
        defaultHour = 22,
        defaultMinute = 0,
        navigateTarget = "laporan",
        notificationId = 5002
    ),
    BACKUP(
        key = "backup",
        label = "Backup online",
        description = "Ingatkan jika backup cloud belum berjalan lebih dari 24 jam.",
        defaultHour = 9,
        defaultMinute = 0,
        navigateTarget = "backup",
        notificationId = 5003
    ),
    SALINAN_LOKAL(
        key = "salinan_lokal",
        label = "Salinan lokal",
        description = "Ingatkan jika salinan lokal belum diperbarui lebih dari 24 jam.",
        defaultHour = 9,
        defaultMinute = 0,
        navigateTarget = "salinan_lokal",
        notificationId = 5004
    ),
    STOK_MENIPIS(
        key = "stok_menipis",
        label = "Stok menipis",
        description = "Ingatkan jika ada bahan habis atau di bawah batas minimum.",
        defaultHour = 6,
        defaultMinute = 0,
        navigateTarget = "stok",
        notificationId = 5005,
        requiresStock = true
    ),
    RINGKASAN_MINGGUAN(
        key = "ringkasan_mingguan",
        label = "Ringkasan mingguan",
        description = "Kirim ringkasan performa minggu lalu (Senin–Minggu).",
        defaultHour = 7,
        defaultMinute = 0,
        navigateTarget = "ringkasan_mingguan",
        notificationId = 5006,
        isWeekly = true
    );

    companion object {
        fun fromKey(key: String?): ReminderType? = entries.firstOrNull { it.key == key }
    }
}

data class ReminderConfig(
    val enabled: Boolean = false,
    val hour: Int,
    val minute: Int,
    val dayOfWeek: Int = Calendar.MONDAY
) {
    fun normalized(): ReminderConfig = copy(
        hour = hour.coerceIn(0, 23),
        minute = minute.coerceIn(0, 59),
        dayOfWeek = if (dayOfWeek in Calendar.SUNDAY..Calendar.SATURDAY) dayOfWeek else Calendar.MONDAY
    )

    fun formattedTime(): String =
        "${hour.coerceIn(0, 23).toString().padStart(2, '0')}:${minute.coerceIn(0, 59).toString().padStart(2, '0')}"

    fun formattedDayOfWeek(): String = ReminderLogic.weekdayLabel(dayOfWeek)
}

data class ReminderSettings(
    val configs: Map<ReminderType, ReminderConfig> = defaultMap()
) {
    fun configFor(type: ReminderType): ReminderConfig =
        configs[type]?.normalized()
            ?: ReminderConfig(enabled = false, hour = type.defaultHour, minute = type.defaultMinute)

    fun withConfig(type: ReminderType, config: ReminderConfig): ReminderSettings =
        ReminderSettings(configs + (type to config.normalized()))

    fun recommendedDefaults(kasEnabled: Boolean, stockEnabled: Boolean): ReminderSettings {
        val next = ReminderType.entries.associateWith { type ->
            val applicable = (!type.requiresKas || kasEnabled) && (!type.requiresStock || stockEnabled)
            ReminderConfig(
                enabled = applicable && !type.isWeekly,
                hour = type.defaultHour,
                minute = type.defaultMinute,
                dayOfWeek = Calendar.MONDAY
            )
        }
        return ReminderSettings(next)
    }

    fun encode(): String = ReminderType.entries.joinToString(";") { type ->
        val c = configFor(type)
        "${type.key}:${if (c.enabled) 1 else 0}:${c.hour}:${c.minute}:${c.dayOfWeek}"
    }

    companion object {
        fun defaultMap(): Map<ReminderType, ReminderConfig> =
            ReminderType.entries.associateWith {
                ReminderConfig(enabled = false, hour = it.defaultHour, minute = it.defaultMinute, dayOfWeek = Calendar.MONDAY)
            }

        fun decode(encoded: String?): ReminderSettings {
            if (encoded.isNullOrBlank()) return ReminderSettings()
            val map = defaultMap().toMutableMap()
            encoded.split(";").forEach { part ->
                val tokens = part.split(":")
                if (tokens.size >= 4) {
                    val type = ReminderType.fromKey(tokens[0]) ?: return@forEach
                    val enabled = tokens[1] == "1" || tokens[1].equals("true", ignoreCase = true)
                    val hour = tokens[2].toIntOrNull()?.coerceIn(0, 23) ?: type.defaultHour
                    val minute = tokens[3].toIntOrNull()?.coerceIn(0, 59) ?: type.defaultMinute
                    val dayOfWeek = if (tokens.size >= 5) {
                        tokens[4].toIntOrNull()?.takeIf { it in Calendar.SUNDAY..Calendar.SATURDAY } ?: Calendar.MONDAY
                    } else {
                        Calendar.MONDAY
                    }
                    map[type] = ReminderConfig(enabled, hour, minute, dayOfWeek)
                }
            }
            return ReminderSettings(map)
        }
    }
}

object ReminderLogic {
    const val STALE_THRESHOLD_MILLIS = 24L * 60L * 60L * 1000L

    fun computeNextDelayMillis(
        nowMillis: Long,
        hour: Int,
        minute: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val target = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMillis) {
                add(Calendar.DAY_OF_MONTH, 1)
            }
        }
        return (target.timeInMillis - nowMillis).coerceAtLeast(1_000L)
    }

    fun computeNextWeeklyDelayMillis(
        nowMillis: Long,
        dayOfWeek: Int,
        hour: Int,
        minute: Int,
        timeZone: TimeZone = TimeZone.getDefault()
    ): Long {
        val targetDow = if (dayOfWeek in Calendar.SUNDAY..Calendar.SATURDAY) dayOfWeek else Calendar.MONDAY
        val target = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.DAY_OF_WEEK, targetDow)
            set(Calendar.HOUR_OF_DAY, hour.coerceIn(0, 23))
            set(Calendar.MINUTE, minute.coerceIn(0, 59))
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= nowMillis) {
                add(Calendar.DAY_OF_MONTH, 7)
            }
        }
        return (target.timeInMillis - nowMillis).coerceAtLeast(1_000L)
    }

    val WEEKDAYS_ORDERED: List<Int> = listOf(
        Calendar.MONDAY,
        Calendar.TUESDAY,
        Calendar.WEDNESDAY,
        Calendar.THURSDAY,
        Calendar.FRIDAY,
        Calendar.SATURDAY,
        Calendar.SUNDAY
    )

    fun weekdayLabel(dayOfWeek: Int): String = when (dayOfWeek) {
        Calendar.MONDAY -> "Senin"
        Calendar.TUESDAY -> "Selasa"
        Calendar.WEDNESDAY -> "Rabu"
        Calendar.THURSDAY -> "Kamis"
        Calendar.FRIDAY -> "Jumat"
        Calendar.SATURDAY -> "Sabtu"
        Calendar.SUNDAY -> "Minggu"
        else -> "Senin"
    }

    fun isApplicable(type: ReminderType, kasEnabled: Boolean, stockEnabled: Boolean): Boolean =
        (!type.requiresKas || kasEnabled) && (!type.requiresStock || stockEnabled)

    fun shouldFireBukaKasir(kasEnabled: Boolean, kasStarted: Boolean, hasDayOpenToday: Boolean): Boolean =
        kasEnabled && kasStarted && !hasDayOpenToday

    fun shouldFireTutupKasir(hasOrdersToday: Boolean, hasDailyCloseToday: Boolean): Boolean =
        hasOrdersToday && !hasDailyCloseToday

    fun shouldFireBackup(lastBackupAtMillis: Long?, nowMillis: Long, staleMillis: Long = STALE_THRESHOLD_MILLIS): Boolean =
        lastBackupAtMillis == null || (nowMillis - lastBackupAtMillis) >= staleMillis

    fun shouldFireSalinanLokal(
        lastSnapshotAtMillis: Long?,
        nowMillis: Long,
        staleMillis: Long = STALE_THRESHOLD_MILLIS
    ): Boolean = lastSnapshotAtMillis == null || (nowMillis - lastSnapshotAtMillis) >= staleMillis

    fun shouldFireStokMenipis(stockEnabled: Boolean, lowOrEmptyCount: Int): Boolean =
        stockEnabled && lowOrEmptyCount > 0
}

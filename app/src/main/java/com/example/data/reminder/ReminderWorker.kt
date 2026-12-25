package com.example.data.reminder

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.NescaffeeApp
import com.example.util.BusinessCalendar
import kotlinx.coroutines.flow.first

class ReminderWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        val type = ReminderType.fromKey(inputData.getString(ReminderScheduler.KEY_REMINDER_TYPE))
            ?: return Result.success()
        val app = applicationContext as NescaffeeApp
        val settings = app.settingsRepository.getSnapshot()
        val cfg = settings.reminders.configFor(type)
        val applicable = ReminderLogic.isApplicable(type, settings.kasEnabled, settings.stockEnabled)

        if (!cfg.enabled || !applicable) {
            return Result.success()
        }

        val nowMillis = System.currentTimeMillis()
        val todayKey = BusinessCalendar.businessDayKey(nowMillis, settings.cutoffHour)

        val message: Triple<String, String, String?>? = when (type) {
            ReminderType.BUKA_KASIR -> {
                val hasOpen = app.posRepository.getDayOpenOnce(todayKey) != null
                if (ReminderLogic.shouldFireBukaKasir(settings.kasEnabled, settings.kasStartAtMillis != null, hasOpen)) {
                    Triple("Kasir hari ini belum dibuka", "Hitung modal awal agar saldo kas tetap akurat.", null)
                } else null
            }
            ReminderType.TUTUP_KASIR -> {
                val orders = app.database.orderDao().getAllOrdersForBusinessDay(todayKey)
                val hasValidOrders = orders.any { !it.order.isVoided }
                val hasClose = app.database.dailyCloseDao().getDailyCloseForBusinessDay(todayKey) != null
                if (ReminderLogic.shouldFireTutupKasir(hasValidOrders, hasClose)) {
                    Triple("Belum tutup kasir", "Ada transaksi hari ini yang belum ditutup di Laporan.", null)
                } else null
            }
            ReminderType.BACKUP -> {
                if (ReminderLogic.shouldFireBackup(settings.lastBackupAtMillis, nowMillis)) {
                    Triple("Waktunya backup online", "Data belum dibackup ke cloud lebih dari 24 jam.", null)
                } else null
            }
            ReminderType.SALINAN_LOKAL -> {
                if (ReminderLogic.shouldFireSalinanLokal(settings.lastSnapshotAtMillis, nowMillis)) {
                    Triple("Waktunya salinan lokal", "Simpan salinan cadangan lokal agar data tetap aman.", null)
                } else null
            }
            ReminderType.STOK_MENIPIS -> {
                val ingredients = app.posRepository.observeActiveIngredients().first()
                val lowCount = ingredients.count { ing ->
                    ing.stockQtyMilli <= 0L || (ing.minStockMilli != null && ing.stockQtyMilli <= ing.minStockMilli)
                }
                if (ReminderLogic.shouldFireStokMenipis(settings.stockEnabled, lowCount)) {
                    Triple(
                        "Stok bahan menipis",
                        "$lowCount bahan habis atau di bawah batas minimum.",
                        null
                    )
                } else null
            }
            ReminderType.RINGKASAN_MINGGUAN -> {
                val weekStart = com.example.data.report.WeeklySummaryBuilder.lastCompletedWeekStartKey(
                    nowMillis = nowMillis,
                    cutoffHour = settings.cutoffHour
                )
                val summary = app.posRepository.loadWeeklySummary(weekStart)
                if (summary.transactionCount > 0) {
                    Triple(
                        com.example.data.report.WeeklySummaryBuilder.notificationTitle(summary),
                        com.example.data.report.WeeklySummaryBuilder.notificationCollapsedBody(summary),
                        com.example.data.report.WeeklySummaryBuilder.notificationExpandedBody(summary)
                    )
                } else null
            }
        }

        if (message != null) {
            ReminderScheduler.postNotification(
                context = applicationContext,
                notificationId = type.notificationId,
                title = message.first,
                body = message.second,
                navigateTarget = type.navigateTarget,
                bigText = message.third
            )
        }

        // Self-reschedule next occurrence (daily or weekly)
        ReminderScheduler.schedule(applicationContext, type, cfg, nowMillis = nowMillis + 1_000L)
        return Result.success()
    }
}

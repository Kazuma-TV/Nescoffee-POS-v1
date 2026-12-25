package com.example.data.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.example.MainActivity
import com.example.R
import com.example.data.local.AppSettings
import java.util.concurrent.TimeUnit

object ReminderScheduler {
    const val CHANNEL_ID = "pengingat"
    const val CHANNEL_NAME = "Pengingat"
    const val KEY_REMINDER_TYPE = "reminder_type"
    const val EXTRA_NAVIGATE_TARGET = "navigate_target"
    private const val TEST_NOTIFICATION_ID = 5099

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val existing = manager.getNotificationChannel(CHANNEL_ID)
            if (existing == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "Pengingat buka/tutup kasir, backup, salinan lokal, dan stok menipis"
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    private fun workName(type: ReminderType): String = "reminder_${type.key}"

    fun schedule(context: Context, type: ReminderType, config: ReminderConfig, nowMillis: Long = System.currentTimeMillis()) {
        val normalized = config.normalized()
        val delayMillis = if (type.isWeekly) {
            ReminderLogic.computeNextWeeklyDelayMillis(
                nowMillis = nowMillis,
                dayOfWeek = normalized.dayOfWeek,
                hour = normalized.hour,
                minute = normalized.minute
            )
        } else {
            ReminderLogic.computeNextDelayMillis(
                nowMillis = nowMillis,
                hour = normalized.hour,
                minute = normalized.minute
            )
        }
        val request = OneTimeWorkRequestBuilder<ReminderWorker>()
            .setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(KEY_REMINDER_TYPE to type.key))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            workName(type),
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    fun cancel(context: Context, type: ReminderType) {
        WorkManager.getInstance(context).cancelUniqueWork(workName(type))
    }

    fun rescheduleAll(context: Context, settings: AppSettings) {
        ensureNotificationChannel(context)
        for (type in ReminderType.entries) {
            val cfg = settings.reminders.configFor(type)
            val applicable = ReminderLogic.isApplicable(type, settings.kasEnabled, settings.stockEnabled)
            if (cfg.enabled && applicable) {
                schedule(context, type, cfg)
            } else {
                cancel(context, type)
            }
        }
    }

    fun postNotification(
        context: Context,
        notificationId: Int,
        title: String,
        body: String,
        navigateTarget: String,
        bigText: String? = null
    ): Boolean {
        ensureNotificationChannel(context)
        if (!hasNotificationPermission(context)) return false
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_NAVIGATE_TARGET, navigateTarget)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
        if (!bigText.isNullOrBlank()) {
            builder.setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
        }
        return try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
            true
        } catch (_: SecurityException) {
            false
        }
    }

    fun postTestNotification(context: Context): Boolean = postNotification(
        context = context,
        notificationId = TEST_NOTIFICATION_ID,
        title = "Pengingat Nescaffee aktif",
        body = "Notifikasi uji berhasil diterima.",
        navigateTarget = "pengingat"
    )
}

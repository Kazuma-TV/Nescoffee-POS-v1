package com.example.data.qris

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R

/**
 * Optional "Mode andal" foreground service keeping the QRIS notification listener process alive
 * on aggressive battery-saving devices. Uses Android 14+ foregroundServiceType="specialUse".
 */
class QrisKeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        ensureChannel(this)
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            this,
            901,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Suara QRIS aktif (Mode andal)")
            .setContentText("Menjaga pendengar notifikasi pembayaran QRIS tetap siaga.")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(pi)
            .build()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
            } else {
                startForeground(NOTIF_ID, notif)
            }
        } catch (_: Exception) {
            stopSelf()
        }
        return START_STICKY
    }

    companion object {
        const val CHANNEL_ID = "qris_keep_alive"
        const val NOTIF_ID = 7102
        const val ACTION_STOP = "com.example.qris.KEEP_ALIVE_STOP"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return
                if (nm.getNotificationChannel(CHANNEL_ID) == null) {
                    val ch = NotificationChannel(
                        CHANNEL_ID,
                        "Suara QRIS (Mode andal)",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "Menjaga pendengar notifikasi QRIS tetap aktif saat layar mati."
                        setShowBadge(false)
                        enableVibration(false)
                        setSound(null, null)
                    }
                    nm.createNotificationChannel(ch)
                }
            }
        }

        fun syncState(
            context: Context,
            qrisSoundEnabled: Boolean,
            reliableModeEnabled: Boolean
        ) {
            if (qrisSoundEnabled && reliableModeEnabled) {
                start(context)
            } else {
                stop(context)
            }
        }

        fun start(context: Context) {
            try {
                ensureChannel(context)
                val intent = Intent(context, QrisKeepAliveService::class.java)
                ContextCompat.startForegroundService(context, intent)
            } catch (_: Exception) {
                // Gracefully ignore ForegroundServiceStartNotAllowedException on API 31+ when backgrounded
            }
        }

        fun stop(context: Context) {
            try {
                context.stopService(Intent(context, QrisKeepAliveService::class.java))
            } catch (_: Exception) {
                // Ignore
            }
        }
    }
}

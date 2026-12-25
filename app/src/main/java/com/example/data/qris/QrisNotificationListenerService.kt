package com.example.data.qris

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.NescaffeeApp
import com.example.data.local.QrisNotificationParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Listens strictly to user-selected payment/merchant apps for incoming QRIS notifications.
 * Skips group-summary and ongoing notifications.
 */
class QrisNotificationListenerService : NotificationListenerService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val pipeline: QrisNotificationPipeline?
        get() = (application as? NescaffeeApp)?.qrisNotificationPipeline

    override fun onListenerConnected() {
        super.onListenerConnected()
        pipeline?.onListenerConnected()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        pipeline?.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val currentPipeline = pipeline ?: return
        val statusBarNotif = sbn ?: return
        val pkgName = statusBarNotif.packageName ?: return
        if (pkgName == packageName) return

        val notification = statusBarNotif.notification ?: return
        val flags = notification.flags
        val isOngoing = (flags and Notification.FLAG_ONGOING_EVENT) != 0
        val isGroupSummary = (flags and Notification.FLAG_GROUP_SUMMARY) != 0
        if (isOngoing || isGroupSummary) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString()
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString() }

        val combined = QrisNotificationParser.joinNotificationText(
            title = title,
            text = text,
            bigText = bigText,
            subText = subText,
            textLines = textLines
        )
        val postedTime = statusBarNotif.postTime.takeIf { it > 0L } ?: System.currentTimeMillis()

        scope.launch {
            currentPipeline.processPostedNotification(
                packageName = pkgName,
                combinedText = combined,
                receivedAtMillis = postedTime
            )
        }
    }
}

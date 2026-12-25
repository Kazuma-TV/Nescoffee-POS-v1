package com.example.data.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.NescaffeeApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val app = context.applicationContext as? NescaffeeApp ?: return
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = app.settingsRepository.getSnapshot()
                ReminderScheduler.rescheduleAll(context.applicationContext, settings)
                com.example.data.qris.QrisKeepAliveService.syncState(
                    context.applicationContext,
                    qrisSoundEnabled = settings.qrisSoundEnabled,
                    reliableModeEnabled = settings.qrisReliableModeEnabled
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}

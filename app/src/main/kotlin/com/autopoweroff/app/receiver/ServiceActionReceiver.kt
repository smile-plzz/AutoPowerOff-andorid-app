package com.autopoweroff.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.autopoweroff.app.data.DefaultSettingsRepository
import com.autopoweroff.app.data.EventLog
import com.autopoweroff.app.data.EventType
import com.autopoweroff.app.service.IdleTrackingService

/**
 * Handles notification buttons: cancel, snooze and turn monitoring off.
 */
class ServiceActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        when (val action = intent.action) {
            IdleTrackingService.ACTION_CANCEL_COUNTDOWN,
            IdleTrackingService.ACTION_SNOOZE -> IdleTrackingService.send(context, action)

            IdleTrackingService.ACTION_DISABLE -> {
                DefaultSettingsRepository.getInstance(context).setEnabled(false)
                EventLog.getInstance(context).add(EventType.INFO, "Monitoring turned off from notification")
                IdleTrackingService.stop(context)
            }
        }
    }
}

package com.autopoweroff.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import com.autopoweroff.app.service.IdleTrackingService

/**
 * Receives the exact, Doze-proof alarms and forwards them to the monitoring service.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in HANDLED) return
        Log.i(TAG, "Alarm fired: $action")
        // Keep the CPU up long enough for the service to start and take its own wake lock.
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
            ?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AutoPowerOff:AlarmReceiver")
            ?.acquire(10_000L)
        IdleTrackingService.send(context, action)
    }

    companion object {
        private const val TAG = "AlarmReceiver"
        const val ACTION_ALARM_WARNING = "com.autopoweroff.app.action.ALARM_WARNING"
        const val ACTION_ALARM_TRIGGER = "com.autopoweroff.app.action.ALARM_TRIGGER"
        const val ACTION_ALARM_SCHEDULED = "com.autopoweroff.app.action.ALARM_SCHEDULED"
        private val HANDLED = setOf(ACTION_ALARM_WARNING, ACTION_ALARM_TRIGGER, ACTION_ALARM_SCHEDULED)
    }
}

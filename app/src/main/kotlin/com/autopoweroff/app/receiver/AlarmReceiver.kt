package com.autopoweroff.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import android.util.Log
import com.autopoweroff.app.service.IdleTrackingService

/**
 * Wakes up the device from deep sleep (Doze) when the hardware RTC Alarm fires.
 */
class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        Log.i(TAG, "AlarmReceiver woke up on action: $action")

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val wakeLock = powerManager?.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "AutoPowerOff:AlarmReceiverWakeLock"
        )
        wakeLock?.acquire(45_000L) // 45 seconds max wake lock

        try {
            when (action) {
                ACTION_ALARM_WARNING -> {
                    val serviceIntent = Intent(context, IdleTrackingService::class.java).apply {
                        this.action = IdleTrackingService.ACTION_ALARM_WARNING
                    }
                    context.startService(serviceIntent)
                }
                ACTION_ALARM_TRIGGER -> {
                    val serviceIntent = Intent(context, IdleTrackingService::class.java).apply {
                        this.action = IdleTrackingService.ACTION_ALARM_TRIGGER
                    }
                    context.startService(serviceIntent)
                }
                ACTION_ALARM_SCHEDULED -> {
                    val serviceIntent = Intent(context, IdleTrackingService::class.java).apply {
                        this.action = IdleTrackingService.ACTION_ALARM_SCHEDULED
                    }
                    context.startService(serviceIntent)
                }
            }
        } finally {
            // WakeLock will auto-release or be held by the service warning window
        }
    }

    companion object {
        private const val TAG = "AlarmReceiver"
        const val ACTION_ALARM_WARNING = "com.autopoweroff.app.action.ALARM_WARNING"
        const val ACTION_ALARM_TRIGGER = "com.autopoweroff.app.action.ALARM_TRIGGER"
        const val ACTION_ALARM_SCHEDULED = "com.autopoweroff.app.action.ALARM_SCHEDULED"
    }
}


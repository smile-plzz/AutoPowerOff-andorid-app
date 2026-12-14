package com.autopoweroff.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.autopoweroff.app.data.DefaultSettingsRepository
import com.autopoweroff.app.service.IdleTrackingService

/**
 * Restarts monitoring after a reboot (when "Start on boot" is on) and after an app update.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val settings = DefaultSettingsRepository.getInstance(context).getSettings()
        val shouldStart = when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> settings.isEnabled && settings.startOnBoot
            Intent.ACTION_MY_PACKAGE_REPLACED -> settings.isEnabled
            else -> false
        }
        Log.i(TAG, "${intent.action}: start monitoring = $shouldStart")
        if (shouldStart) IdleTrackingService.start(context)
    }

    companion object {
        private const val TAG = "BootReceiver"
    }
}

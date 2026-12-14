package com.autopoweroff.app.service

import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.autopoweroff.app.R
import com.autopoweroff.app.data.DefaultSettingsRepository
import com.autopoweroff.app.data.EventLog
import com.autopoweroff.app.data.EventType
import com.autopoweroff.app.domain.Scheduling

class AutoPowerOffTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        val repository = DefaultSettingsRepository.getInstance(applicationContext)
        val newEnabled = !repository.getSettings().isEnabled
        repository.setEnabled(newEnabled)
        EventLog.getInstance(applicationContext).add(
            EventType.INFO,
            if (newEnabled) "Monitoring turned on from Quick Settings" else "Monitoring turned off from Quick Settings"
        )
        if (newEnabled) IdleTrackingService.start(applicationContext) else IdleTrackingService.stop(applicationContext)
        updateTileState()
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val settings = DefaultSettingsRepository.getInstance(applicationContext).getSettings()
        tile.state = if (settings.isEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.quick_settings_tile_label)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_stat_power)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (settings.isEnabled) Scheduling.formatMinutesLabel(settings.idleTimeoutMinutes) else "Off"
        }
        tile.updateTile()
    }

    companion object {
        fun requestRefresh(context: Context) {
            runCatching {
                requestListeningState(context, ComponentName(context, AutoPowerOffTileService::class.java))
            }
        }
    }
}

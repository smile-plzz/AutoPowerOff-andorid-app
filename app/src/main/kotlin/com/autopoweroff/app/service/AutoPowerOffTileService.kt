package com.autopoweroff.app.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.autopoweroff.app.data.DefaultSettingsRepository

@RequiresApi(Build.VERSION_CODES.N)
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

        if (newEnabled) {
            IdleTrackingService.start(applicationContext)
        } else {
            IdleTrackingService.stop(applicationContext)
        }

        updateTileState()
    }

    private fun updateTileState() {
        val tile = qsTile ?: return
        val isEnabled = DefaultSettingsRepository.getInstance(applicationContext).getSettings().isEnabled

        tile.state = if (isEnabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "Auto-Off"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (isEnabled) "Active" else "Off"
        }
        tile.updateTile()
    }
}


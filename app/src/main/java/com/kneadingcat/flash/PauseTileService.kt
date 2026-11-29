package com.kneadingcat.flash

import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/** Quick-settings tile to pause/resume all alerts without opening the app. */
class PauseTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        AlertState.setPaused(this, !AlertState.isPaused(this))
        updateTile()
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val paused = AlertState.isPaused(this)
        tile.state = if (paused) Tile.STATE_INACTIVE else Tile.STATE_ACTIVE
        tile.label = getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = getString(if (paused) R.string.tile_paused else R.string.tile_on)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_bolt)
        tile.updateTile()
    }
}

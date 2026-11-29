package com.kabildja.unplugged

import android.os.Handler
import android.os.Looper
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

class BypassTileService : TileService() {
    private val main = Handler(Looper.getMainLooper())

    override fun onStartListening() {
        super.onStartListening()
        Thread {
            val on = try { Bypass.isOn() } catch (e: Throwable) { false }
            main.post { render(on) }
        }.start()
    }

    override fun onClick() {
        super.onClick()
        Thread {
            val result = try { Bypass.toggle() } catch (e: Throwable) { null }
            main.post {
                if (result == null) renderUnavailable() else render(result)
            }
        }.start()
    }

    private fun render(on: Boolean) {
        val t = qsTile ?: return
        t.state = if (on) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = getString(R.string.tile_label)
        if (android.os.Build.VERSION.SDK_INT >= 29) t.subtitle = if (on) "On" else "Off"
        t.updateTile()
    }

    private fun renderUnavailable() {
        val t = qsTile ?: return
        t.state = Tile.STATE_UNAVAILABLE
        if (android.os.Build.VERSION.SDK_INT >= 29) t.subtitle = "No root"
        t.updateTile()
    }
}

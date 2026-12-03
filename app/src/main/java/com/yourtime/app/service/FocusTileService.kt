package com.yourtime.app.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.yourtime.app.R
import com.yourtime.app.data.Repo
import com.yourtime.app.util.LocaleUtil
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Quick-settings tile: start focus mode instantly; stopping it goes through the 30-second rule. */
class FocusTileService : TileService() {
    private var job: Job? = null

    override fun onStartListening() {
        job = CoroutineScope(Dispatchers.Main).launch {
            while (isActive) {
                refresh()
                delay(if (Repo.data.value.pending.any { it.kind == "FOCUS_OFF" }) 1000 else 4000)
            }
        }
    }

    override fun onStopListening() { job?.cancel() }

    override fun onClick() {
        val d = Repo.data.value
        if (!d.settings.focusActive) Repo.setFocus(true)
        else {
            val p = d.pending.firstOrNull { it.kind == "FOCUS_OFF" }
            if (p != null) Repo.cancelPending(p.id) else Repo.setFocus(false)
        }
        refresh()
    }

    private fun refresh() {
        val t = qsTile ?: return
        val c = LocaleUtil.wrap(this)
        val d = Repo.data.value
        val p = d.pending.firstOrNull { it.kind == "FOCUS_OFF" }
        t.state = if (d.settings.focusActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        t.label = c.getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= 29) {
            t.subtitle = when {
                p != null -> c.getString(R.string.tile_stopping, ((p.applyAt - System.currentTimeMillis()) / 1000).coerceAtLeast(0))
                d.settings.focusActive -> c.getString(R.string.tile_on)
                else -> c.getString(R.string.tile_off)
            }
        }
        t.updateTile()
    }
}

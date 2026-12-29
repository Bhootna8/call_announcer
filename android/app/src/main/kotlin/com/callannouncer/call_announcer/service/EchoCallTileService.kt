package com.callannouncer.call_announcer.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.callannouncer.call_announcer.CallAnnouncerApplication
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 1-tap Quick Settings Tile to toggle EchoCall's master announcement switch
 * directly from the Android notification shade (zero extra permissions).
 */
class EchoCallTileService : TileService() {

    private var scope: CoroutineScope? = null

    private fun ensureScope(): CoroutineScope {
        val current = scope
        if (current != null) return current
        return CoroutineScope(SupervisorJob() + Dispatchers.IO).also { scope = it }
    }

    override fun onStartListening() {
        super.onStartListening()
        syncTileState()
    }

    override fun onClick() {
        super.onClick()
        val app = application as? CallAnnouncerApplication ?: return
        ensureScope().launch {
            val current = app.container.settingsRepository.get().isMasterEnabled
            val updated = app.container.settingsRepository.setMasterEnabled(!current)
            app.container.logger.info(
                "Tile",
                "Quick Settings tile toggled master=${updated.isMasterEnabled}",
            )
            withContext(Dispatchers.Main) {
                applyTile(updated.isMasterEnabled)
            }
        }
    }

    override fun onDestroy() {
        scope?.cancel()
        scope = null
        super.onDestroy()
    }

    private fun syncTileState() {
        val app = application as? CallAnnouncerApplication ?: return
        ensureScope().launch {
            val enabled = app.container.settingsRepository.get().isMasterEnabled
            withContext(Dispatchers.Main) {
                applyTile(enabled)
            }
        }
    }

    private fun applyTile(enabled: Boolean) {
        val tile = qsTile ?: return
        tile.state = if (enabled) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "EchoCall"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (enabled) "On" else "Off"
        }
        tile.updateTile()
    }
}

package com.wdtt.client

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.VpnService
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.util.Log
import android.widget.Toast

class QuickToggleTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTileState()
    }

    override fun onClick() {
        super.onClick()
        runCatching {
            if (TunnelManager.sessionActive()) {
                TunnelControl.stop(applicationContext)
                updateTile(false)
                return
            }

            val needsVpnPermission = runCatching {
                VpnService.prepare(this@QuickToggleTileService) != null
            }.getOrDefault(true)
            if (!needsVpnPermission) {
                TunnelControl.startFromSavedSettings(applicationContext)
                updateTileConnecting()
                return
            }

            Toast.makeText(this, "Для подключения требуется разрешение на VPN.", Toast.LENGTH_LONG).show()
            openVpnPermissionActivity()
        }.onFailure { e ->
            Log.e(TAG, "QS tile onClick failed", e)
        }
    }

    private fun updateTileState() {
        if (TunnelManager.trustedPause.value != null) {
            updateTilePaused()
        } else if (TunnelManager.isConnecting.value || TunnelManager.isReconnecting.value) {
            updateTileConnecting()
        } else {
            updateTile(TunnelManager.running.value)
        }
    }

    /** Active, not unavailable: an unavailable tile takes no taps, and a tap cancels the attempt. */
    private fun updateTileConnecting() = show(Tile.STATE_ACTIVE, "Подключение…")

    private fun updateTilePaused() = show(Tile.STATE_ACTIVE, "Пауза")

    private fun updateTile(running: Boolean) =
        if (running) show(Tile.STATE_ACTIVE, "Подключено") else show(Tile.STATE_INACTIVE, "Не подключено")

    /**
     * The tile in every state: the full name and the icon. The icon is set each time: left
     * to the manifest, the system may keep the icon of an earlier version of the app until
     * the tile is removed and added again.
     */
    private fun show(state: Int, subtitle: String) {
        val tile = qsTile ?: return
        tile.state = state
        tile.label = LABEL
        tile.icon = Icon.createWithResource(this, R.drawable.ic_tile_lite)
        if (Build.VERSION.SDK_INT >= 29) {
            tile.subtitle = subtitle
        }
        tile.updateTile()
    }

    private fun openVpnPermissionActivity() {
        openActivity(Intent(this, VpnPermissionActivity::class.java), 101)
    }

    private fun openActivity(intent: Intent, requestCode: Int) {
        runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34) {
                val pendingIntent = PendingIntent.getActivity(
                    this,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                startActivityAndCollapse(pendingIntent)
            } else {
                openLegacyTile(intent)
            }
        }.onFailure { e ->
            Log.e(TAG, "Failed to open activity", e)
        }
    }

    // The PendingIntent overload only exists on Android 14 and later.
    @android.annotation.SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun openLegacyTile(intent: Intent) = startActivityAndCollapse(intent)

    companion object {
        private const val TAG = "QuickToggleTile"
        const val LABEL = "qWDTT Client"

        fun requestTileUpdate(context: Context) {
            try {
                requestListeningState(context, ComponentName(context, QuickToggleTileService::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "requestListeningState failed", e)
            }
        }
    }
}

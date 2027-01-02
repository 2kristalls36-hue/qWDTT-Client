package com.wdtt.client

import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import com.wdtt.client.lite.TunnelActions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object TunnelControl {
    /** Start extra: the settings were prepared without asking VK (see [startPrepared]). */
    const val EXTRA_PREPARED_OFFLINE = "prepared_offline"

    fun stop(context: Context) {
        com.wdtt.client.lite.AutoConnect.forget(context)
        val stopIntent = Intent(context, TunnelService::class.java).apply { action = "STOP" }
        context.startService(stopIntent)
    }

    /**
     * Every entry point (button, widget, quick settings tile, shortcut) starts here:
     * the active profile, RAW mode and the chosen power are applied first. Without
     * a profile or the VK account the app opens instead of failing silently.
     */
    fun startFromSavedSettings(context: Context) {
        val appContext = context.applicationContext
        TunnelManager.scope.launch {
            // On a trusted Wi‑Fi network the service pauses at once: VK is asked nothing yet.
            val trusted = com.wdtt.client.lite.TrustedWifi.current(appContext) != null
            val problem = TunnelActions.prepareActive(appContext, offline = trusted)
            withContext(Dispatchers.Main) {
                if (problem != null) {
                    Toast.makeText(appContext, TunnelActions.problemText(problem), Toast.LENGTH_LONG).show()
                    appContext.startActivity(
                        Intent(appContext, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                    TunnelManager.cancelConnectingIfNeeded()
                    return@withContext
                }
                startPrepared(appContext, preparedOffline = trusted)
            }
        }
    }

    /**
     * Starts the tunnel on settings already prepared (TunnelActions.prepareActive): the
     * home button prepares first, inside its «Подключение», and must not prepare twice
     * (with the VK account each preparation asks VK about the calls). [preparedOffline]: only
     * the offline part was done (a trusted Wi‑Fi network); the service does the rest itself
     * if it connects after all, and when the pause ends.
     */
    fun startPrepared(context: Context, preparedOffline: Boolean = false) {
        val appContext = context.applicationContext
        val startIntent = Intent(appContext, TunnelService::class.java).apply {
            action = "START_SAVED"
            if (preparedOffline) putExtra(EXTRA_PREPARED_OFFLINE, true)
        }
        if (Build.VERSION.SDK_INT >= 26) appContext.startForegroundService(startIntent)
        else appContext.startService(startIntent)
    }
}

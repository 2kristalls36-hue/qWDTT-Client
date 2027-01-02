package com.wdtt.client.lite

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.wdtt.client.TunnelManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Only system broadcasts and the application's own explicit pending intents. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in setOf(Intent.ACTION_BOOT_COMPLETED, AutoConnect.QUICK_BOOT, AutoConnect.NETWORK, AutoConnect.CHECK)) return
        val app = context.applicationContext
        val pending = goAsync()
        TunnelManager.scope.launch(Dispatchers.Main) {
            try {
                // Start the foreground service inside the broadcast window. VK and
                // late network availability are handled by the service itself.
                AutoConnect.request(app, action)
            } finally {
                pending.finish()
            }
        }
    }
}

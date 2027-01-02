package com.wdtt.client.lite

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import com.wdtt.client.TunnelManager
import com.wdtt.client.TunnelService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * An ACC wake is often a resume of the same Android boot. Keep the user's intent
 * outside the tunnel process. Only a real boot may start an idle profile from scratch.
 * All state changes and decisions to start the service run on the main thread.
 */
internal object AutoConnect {
    const val QUICK_BOOT = "android.intent.action.QUICKBOOT_POWERON"
    const val NETWORK = "com.wdtt.client.NETWORK_RETURNED"
    const val CHECK = "com.wdtt.client.CHECK_AFTER_SLEEP"
    const val RESTORE = "com.wdtt.client.RESTORE_SESSION"
    const val EXTRA_SESSION = "session"
    private const val SESSION = "requested"
    private const val BOOT = "boot"

    private fun store(context: Context) = context.getSharedPreferences("auto_connect", Context.MODE_PRIVATE)
    private fun boot(context: Context) = runCatching {
        Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1)
    }.getOrDefault(-1)
    fun session(context: Context): Long = store(context).getLong(SESSION, 0L)

    fun install(app: Context) {
        // SCREEN_ON is delivered only to dynamically registered receivers. The
        // application can outlive a service stopped by the head unit during sleep.
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    Intent.ACTION_SCREEN_OFF -> if (session(app) != 0L) scheduleCheck(app)
                    Intent.ACTION_SCREEN_ON -> {
                        cancelCheck(app)
                        onWake(app)
                    }
                }
            }
        }, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })

        TunnelManager.scope.launch(Dispatchers.Main) {
            combine(LiteSettings(app).connectOnBoot, TunnelManager.connectedSinceMs, TunnelManager.trustedPause) {
                enabled, since, pause -> enabled to (since != 0L || pause != null)
            }.distinctUntilChanged().collect { (enabled, connected) ->
                if (!enabled && session(app) != 0L) forget(app)
                if (enabled && connected && TunnelManager.sessionActive()) remember(app)
            }
        }
    }

    // A PendingIntent callback can reach the app even after its process is gone.
    // Observe existing networks only. Do not request mobile data or keep the CPU awake.
    private fun signal(context: Context, action: String, flag: Int): PendingIntent? =
        PendingIntent.getBroadcast(context, 0, Intent(context, BootReceiver::class.java).setAction(action),
            flag or PendingIntent.FLAG_IMMUTABLE)

    internal fun remember(context: Context): Long {
        session(context).takeIf { it != 0L }?.let { return it }
        val id = SystemClock.elapsedRealtimeNanos().coerceAtLeast(1L)
        store(context).edit().putLong(SESSION, id).putInt(BOOT, boot(context)).apply()
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching {
            context.getSystemService(ConnectivityManager::class.java).registerNetworkCallback(
                request, requireNotNull(signal(context, NETWORK, PendingIntent.FLAG_UPDATE_CURRENT)))
        }.onFailure { RawLog.add("[СОН] Система не приняла фоновую проверку сети.") }
        return id
    }

    fun forget(context: Context) {
        store(context).edit().remove(SESSION).putInt(BOOT, boot(context)).apply()
        cancelCheck(context)
        signal(context, NETWORK, PendingIntent.FLAG_NO_CREATE)?.let { intent ->
            runCatching { context.getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(intent) }
            intent.cancel()
        }
    }

    // One inexact, non-wakeup check for a process killed with no change of network.
    // ELAPSED_REALTIME includes deep sleep and does not wake the device.
    internal fun scheduleCheck(context: Context) {
        val check = signal(context, CHECK, PendingIntent.FLAG_UPDATE_CURRENT) ?: return
        context.getSystemService(AlarmManager::class.java).set(
            AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 30_000L, check)
    }

    private fun cancelCheck(context: Context) {
        signal(context, CHECK, PendingIntent.FLAG_NO_CREATE)?.let {
            context.getSystemService(AlarmManager::class.java).cancel(it)
            it.cancel()
        }
    }

    fun onWake(context: Context) {
        val app = context.applicationContext
        if (session(app) == 0L || TunnelManager.sessionActive()) return
        TunnelManager.scope.launch(Dispatchers.Main) { request(app, CHECK) }
    }

    /** A duplicate boot broadcast or quick boot of the same system respects a manual stop. */
    internal fun newBoot(action: String, previous: Int?, current: Int): Boolean =
        (action == Intent.ACTION_BOOT_COMPLETED || action == QUICK_BOOT) &&
            (previous == null || previous != current || (current < 0 && action == Intent.ACTION_BOOT_COMPLETED))

    internal fun granted(context: Context) = runCatching { VpnService.prepare(context) == null }.getOrDefault(false)

    suspend fun request(app: Context, action: String) {
        if (TunnelManager.sessionActive() || !LiteSettings(app).connectOnBoot.first()) return
        val prefs = store(app)
        val current = boot(app)
        val previous = if (prefs.contains(BOOT)) prefs.getInt(BOOT, -1) else null
        val cold = newBoot(action, previous, current)
        if (!cold && (session(app) == 0L || previous != current)) return
        if ((action == NETWORK || action == CHECK) && !app.getSystemService(PowerManager::class.java).isInteractive) return
        if (TunnelManager.sessionActive()) return
        if (cold) forget(app)
        if (!granted(app)) {
            forget(app)
            return
        }
        val id = remember(app)
        try {
            app.startForegroundService(Intent(app, TunnelService::class.java)
                .setAction(RESTORE).putExtra(EXTRA_SESSION, id))
        } catch (e: RuntimeException) {
            // Android 12+ and some vendor firmwares can defer a background start.
            // The next foreground entry may still restore the same request.
            RawLog.add("[СОН] Система не дала запустить подключение в фоне (${e.javaClass.simpleName}).")
        }
    }
}

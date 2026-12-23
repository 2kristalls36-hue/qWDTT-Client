package com.wdtt.client.ui.motion

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/** Battery saver as the app's root follows it; null outside the root (single components in tests). */
internal val LocalPowerSave = compositionLocalOf<Boolean?> { null }

/** Battery saver is on: decorative motion stands still. */
@Composable
internal fun powerSaveOn(): Boolean = LocalPowerSave.current ?: isPowerSaveOn(LocalContext.current)

private fun isPowerSaveOn(context: Context): Boolean =
    context.getSystemService(PowerManager::class.java)?.isPowerSaveMode == true

/**
 * Battery saver, followed while the app is open. It used to be asked for on every
 * recomposition of what moves (a call to the system each time), and a change was noticed
 * only when something else happened to compose the element again.
 */
@Composable
internal fun rememberPowerSave(): Boolean {
    val context = LocalContext.current
    var on by remember { mutableStateOf(isPowerSaveOn(context)) }
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) { on = isPowerSaveOn(context) }
        }
        val registered = runCatching {
            ContextCompat.registerReceiver(
                context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }.isSuccess
        on = isPowerSaveOn(context)
        onDispose { if (registered) runCatching { context.unregisterReceiver(receiver) } }
    }
    return on
}

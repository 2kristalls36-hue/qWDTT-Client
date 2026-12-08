package com.wdtt.client.lite

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * Leave from the system's battery optimisation, so that vendors with their own app sleep
 * (Samsung, Xiaomi, Huawei) do not stop the tunnel in the background.
 *
 * Until 1.4.2 the system dialog was opened at every start while the app was not exempt:
 * a «Запретить» came back at the next launch. Now it is asked once, after the first
 * connection that worked (then it is clear what it is for), and never again by itself;
 * «Работа в фоне» in the settings shows the state and opens the system screens.
 */
object BatteryExemption {
    private const val PREFS = "battery"
    private const val KEY_ASKED = "asked"

    fun exempt(context: Context): Boolean =
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true

    /** Asks once in the app's life; true when the dialog was opened now. */
    fun askOnce(context: Context): Boolean {
        if (exempt(context)) return false
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_ASKED, false)) return false
        prefs.edit().putBoolean(KEY_ASKED, true).apply()
        return ask(context)
    }

    /** The system dialog «Прекратить оптимизацию расхода заряда?» for this app. */
    fun ask(context: Context): Boolean = start(
        context,
        Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}")),
    )

    /** The system list of optimised apps: where the exemption is taken back. */
    fun openList(context: Context): Boolean = start(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))

    private fun start(context: Context, intent: Intent): Boolean = try {
        if (context !is android.app.Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (_: Exception) {
        // Not offered on this device.
        false
    }
}

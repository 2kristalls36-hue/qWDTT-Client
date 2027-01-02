package com.wdtt.client.lite

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings

/**
 * Leave from the system's battery optimisation, so that vendors with their own app sleep
 * (Samsung, Xiaomi, Huawei) do not stop the tunnel in the background.
 */
object BatteryExemption {
    fun exempt(context: Context): Boolean =
        (context.getSystemService(Context.POWER_SERVICE) as? PowerManager)
            ?.isIgnoringBatteryOptimizations(context.packageName) == true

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

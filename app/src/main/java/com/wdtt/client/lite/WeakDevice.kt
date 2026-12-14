package com.wdtt.client.lite

import android.app.ActivityManager
import android.content.Context

object WeakDevice {
    fun isWeak(lowRam: Boolean, totalMemBytes: Long): Boolean =
        lowRam || totalMemBytes < 3584L * 1024 * 1024

    fun detect(context: Context): Boolean {
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val info = ActivityManager.MemoryInfo()
        manager.getMemoryInfo(info)
        return isWeak(manager.isLowRamDevice, info.totalMem)
    }

    @Suppress("DEPRECATION")
    internal fun freshInstall(context: Context) = runCatching {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        info.firstInstallTime == info.lastUpdateTime
    }.getOrDefault(false)
}

package com.wdtt.client.lite

import android.content.Context
import android.os.Build

/**
 * «Что нового»: once after an update, the description of the installed version
 * (docs/releases/v<version>.md, put into the app at build time as an asset).
 * Not after a fresh install: there is nothing new to someone who has just come.
 */
object WhatsNew {
    const val ASSET = "release_notes.md"

    /** The description of this version, if the build has it. */
    fun notes(context: Context): String? =
        runCatching { context.assets.open(ASSET).bufferedReader().use { it.readText() } }.getOrNull()?.takeIf { it.isNotBlank() }

    /**
     * Whether to show it now. [seen] is the version it was last shown for (or the app
     * first started with); null — never recorded, which is either a fresh install or an
     * update from 1.2 and older, told apart by [updated].
     */
    fun due(seen: String?, current: String, updated: Boolean): Boolean = when {
        seen == null -> updated
        seen == current -> false
        else -> AppUpdate.isNewer(seen, current)
    }

    /** The app was installed over an older one rather than installed afresh. */
    fun wasUpdated(context: Context): Boolean = runCatching {
        val pm = context.packageManager
        val info = if (Build.VERSION.SDK_INT >= 33) {
            pm.getPackageInfo(context.packageName, android.content.pm.PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION") pm.getPackageInfo(context.packageName, 0)
        }
        info.lastUpdateTime > info.firstInstallTime
    }.getOrDefault(false)
}

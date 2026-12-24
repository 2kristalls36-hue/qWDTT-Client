package com.wdtt.client

import android.app.Application
import android.content.Context
import com.wireguard.android.backend.GoBackend
import kotlinx.coroutines.launch

class WdttApplication : Application() {
    @Volatile
    private var backendInstance: GoBackend? = null

    val backend: GoBackend
        get() = getBackend(this)

    override fun onCreate() {
        super.onCreate()
        com.wdtt.client.lite.CrashLog.install(this)
        // The crash report process needs nothing else from the app.
        if (com.wdtt.client.lite.CrashLog.isCrashProcess(this)) return
        com.wdtt.client.report.ReportRecorder.load(this)
        NotificationHelper.ensureTunnelChannel(this)
        AppShortcuts.refreshAsync(this)
        com.wdtt.client.lite.ExpiryWarningWorker.schedule(this)
        com.wdtt.client.lite.UpdateNoticeWorker.schedule(this)
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching {
                com.wdtt.client.lite.LiteSettings(this@WdttApplication).migrateSettings()
            }
        }
    }

    fun getBackend(context: Context): GoBackend {
        return backendInstance ?: synchronized(this) {
            backendInstance ?: GoBackend(context.applicationContext).also { backendInstance = it }
        }
    }
}

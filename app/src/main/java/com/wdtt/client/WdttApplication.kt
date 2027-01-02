package com.wdtt.client

import android.app.Application
import kotlinx.coroutines.launch

open class WdttApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        com.wdtt.client.lite.CrashLog.install(this)
        // The crash report process needs nothing else from the app.
        if (com.wdtt.client.lite.CrashLog.isCrashProcess(this)) return
        com.wdtt.client.lite.AutoConnect.install(this)
        com.wdtt.client.report.ReportRecorder.load(this)
        NotificationHelper.ensureTunnelChannel(this)
        AppShortcuts.refreshAsync(this)
        com.wdtt.client.lite.ExpiryWarningWorker.schedule(this)
        com.wdtt.client.lite.UpdateNoticeWorker.schedule(this)
        com.wdtt.client.report.ReportNoticeWorker.schedule(this)
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            runCatching {
                com.wdtt.client.lite.LiteSettings(this@WdttApplication).migrateSettings()
            }
        }
    }
}

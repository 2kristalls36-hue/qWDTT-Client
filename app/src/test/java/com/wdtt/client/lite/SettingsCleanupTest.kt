package com.wdtt.client.lite

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.test.core.app.ApplicationProvider
import androidx.work.Configuration
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import com.wdtt.client.TunnelManager
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SettingsCleanupTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val manager get() = app.getSystemService(NotificationManager::class.java)

    @Test fun cleanupRunsOnce() = runBlocking {
        WorkManager.initialize(app, Configuration.Builder().build())
        val wm = WorkManager.getInstance(app)
        val request = PeriodicWorkRequestBuilder<ExpiryWarningWorker>(30, TimeUnit.MINUTES).build()
        wm.enqueueUniquePeriodicWork("whitelist-watch", ExistingPeriodicWorkPolicy.KEEP, request).result.get()
        manager.createNotificationChannel(NotificationChannel("whitelists", "Белые списки", 3))
        val prefs = app.getSharedPreferences("whitelists", 0)
        prefs.edit().putBoolean("watch.confirmed", true).putLong("25001.at", 42L).commit()
        val flags = listOf("warn_enabled", "expiry_warn_enabled", "scheduled_reconnect", "whitelist_watch")
        val numbers = listOf("warn_days", "expiry_warn_days", "scheduled_reconnect_hours", "reconnect_limit")
        app.liteStore.edit { data ->
            flags.forEach { data[booleanPreferencesKey(it)] = true }
            numbers.forEach { data[intPreferencesKey(it)] = 5 }
        }
        val settings = LiteSettings(app)
        settings.migrateSettings()
        assertEquals(WorkInfo.State.CANCELLED, wm.getWorkInfoById(request.id).get()!!.state)
        assertNull(manager.getNotificationChannel("whitelists"))
        assertEquals(setOf("25001.at"), prefs.all.keys)
        assertTrue(app.liteStore.data.first().asMap().keys.none { it.name in flags + numbers })
        prefs.edit().putBoolean("watch.test", true).commit()
        settings.migrateSettings()
        assertTrue(prefs.contains("watch.test"))
    }

    @Test fun recoveryNotificationRequiresPermission() {
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val notifications = shadowOf(manager)
        assertFalse(RecoveryNotice.show(app))
        assertNull(notifications.getNotification(RecoveryNotice.NOTIFICATION_ID))
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        repeat(10) { assertTrue(TunnelManager.takeRecoveryAttempt(app, "test")) }
        assertNull(notifications.getNotification(RecoveryNotice.NOTIFICATION_ID))
        assertFalse(TunnelManager.takeRecoveryAttempt(app, "test"))
        val notice = notifications.getNotification(RecoveryNotice.NOTIFICATION_ID)!!
        assertEquals("qWDTT Client", notice.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Подключение остановлено после 10 неудачных попыток восстановления.",
            notice.extras.getString(Notification.EXTRA_TEXT))
        assertEquals(com.wdtt.client.MainActivity::class.java.name,
            shadowOf(notice.contentIntent).savedIntent.component!!.className)
    }
}

package com.wdtt.client.lite

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.MainActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdateNoticeTest {
    @Test fun toldOncePerVersionAndOnlyWhenOn() {
        assertTrue(UpdateNoticeWorker.due(enabled = true, available = "1.3.0", toldFor = null))
        assertTrue(UpdateNoticeWorker.due(enabled = true, available = "1.3.1", toldFor = "1.3.0"))
        assertFalse(UpdateNoticeWorker.due(enabled = true, available = "1.3.0", toldFor = "1.3.0"))
        assertFalse(UpdateNoticeWorker.due(enabled = true, available = null, toldFor = null))
        assertFalse(UpdateNoticeWorker.due(enabled = false, available = "1.3.0", toldFor = null))
    }

    @Test fun theNoticeSaysTheVersionAndOpensTheUpdates() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val nm = context.getSystemService(NotificationManager::class.java)
        shadowOf(nm).setNotificationsEnabled(true)
        val release = AppUpdate.Release(
            version = "1.3.0",
            notes = "Обновление qWDTT Client 1.3.0.\n\nНовое:\n- Окно «Что нового».\n",
            apkName = "qwdtt-client-1.3.0-arm64-v8a.apk",
            apkUrl = "https://example.org/a.apk",
            sumsUrl = null,
            pageUrl = "https://example.org/",
        )
        assertTrue(UpdateNoticeWorker.notify(context, release))
        val shown = shadowOf(nm).allNotifications.single()
        assertEquals("Доступна версия 1.3.0", shown.extras.getCharSequence(Notification.EXTRA_TITLE).toString())
        assertEquals(UpdateNoticeWorker.WHERE, shown.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        val big = shown.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString()
        assertEquals("Новое:\n• Окно «Что нового».\n${UpdateNoticeWorker.WHERE}", big)
        assertEquals(NotificationManager.IMPORTANCE_DEFAULT, nm.getNotificationChannel(UpdateNoticeWorker.CHANNEL_ID).importance)
        val tap = shadowOf(shown.contentIntent).savedIntent
        assertNotNull(tap)
        assertEquals(MainActivity.ACTION_OPEN_UPDATES, tap.action)

        UpdateNoticeWorker.clear(context)
        assertTrue(shadowOf(nm).allNotifications.isEmpty())
    }
}

package com.wdtt.client.lite

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.MainActivity
import kotlinx.coroutines.flow.flowOf
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * The update downloads in the app (no service of its own, see UpdateDownload) and says when
 * it is ready if the app is away; the notification opens the app, never the installer.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UpdateDownloadTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val release = AppUpdate.Release(
        version = "1.3.0", notes = "", apkName = "qwdtt-client-1.3.0-arm64-v8a.apk",
        apkUrl = "https://example.org/a.apk", sumsUrl = null, pageUrl = "https://example.org/",
    )
    private val shownBefore = MainActivity.activeActivities
    private val fetchBefore = UpdateDownload.fetch

    @Before fun setUp() {
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        shadowOf(context.getSystemService(NotificationManager::class.java)).setNotificationsEnabled(true)
        MainActivity.activeActivities = 0
        UpdateDownload.set(UpdateDownload.State.Idle)
    }

    @After fun tearDown() {
        MainActivity.activeActivities = shownBefore
        UpdateDownload.fetch = fetchBefore
        UpdateDownload.set(UpdateDownload.State.Idle)
    }

    private fun run() {
        UpdateDownload.start(context, release)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun readyInTheBackgroundIsToldByANotification() {
        val file = File(File(context.cacheDir, "updates").apply { mkdirs() }, "update.apk").apply { writeText("apk") }
        UpdateDownload.fetch = { _, _ -> flowOf(AppUpdate.Download.Progress(0.5f), AppUpdate.Download.Done(file)) }
        run()
        assertEquals(UpdateDownload.State.Done("1.3.0", file), UpdateDownload.state.value)
        val nm = context.getSystemService(NotificationManager::class.java)
        val shown = shadowOf(nm).allNotifications.single { it.extras.getCharSequence(Notification.EXTRA_TITLE) == "Обновление загружено" }
        assertEquals("Версия 1.3.0 готова к установке.", shown.extras.getCharSequence(Notification.EXTRA_TEXT).toString())
        // The app at «Обновления», not the installer.
        assertEquals(MainActivity.ACTION_OPEN_UPDATES, shadowOf(shown.contentIntent).savedIntent.action)
        assertEquals(NotificationManager.IMPORTANCE_LOW, nm.getNotificationChannel(UpdateDownload.CHANNEL_ID).importance)
    }

    @Test fun aFailureIsKeptForTheScreen() {
        UpdateDownload.fetch = { _, _ -> flowOf(AppUpdate.Download.Error("Не удалось скачать обновление.")) }
        run()
        assertEquals(UpdateDownload.State.Failed("Не удалось скачать обновление."), UpdateDownload.state.value)
        UpdateDownload.acknowledge()
        assertEquals(UpdateDownload.State.Idle, UpdateDownload.state.value)
    }

    @Test fun aSecondStartWhileRunningIsIgnored() {
        UpdateDownload.set(UpdateDownload.State.Running("1.3.0", 0.3f))
        UpdateDownload.start(context, release.copy(version = "1.3.1"))
        assertEquals(UpdateDownload.State.Running("1.3.0", 0.3f), UpdateDownload.state.value)
    }

    @Test fun noInstallerFromTheDownloadItself() {
        val file = File(File(context.cacheDir, "updates").apply { mkdirs() }, "update.apk").apply { writeText("apk") }
        MainActivity.activeActivities = 1
        UpdateDownload.fetch = { _, _ -> flowOf(AppUpdate.Download.Done(file)) }
        run()
        assertEquals(UpdateDownload.State.Done("1.3.0", file), UpdateDownload.state.value)
        // With the app shown nothing is started from here: the screen opens the installer.
        val app = shadowOf(context as android.app.Application)
        assertEquals(null, app.nextStartedActivity)
    }
}

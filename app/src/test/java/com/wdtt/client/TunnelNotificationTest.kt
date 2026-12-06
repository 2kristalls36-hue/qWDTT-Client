package com.wdtt.client

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.testing.shownList
import com.wdtt.client.testing.tab
import com.wdtt.client.ui.home.TunnelNotificationText
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The connection's notification: shown, the state and «Отключить»; hidden, only a silent
 * entry with the app's name on a channel of the least importance.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TunnelNotificationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun shownHasTheStateAndTheStopButton() {
        NotificationHelper.ensureTunnelChannel(context)
        val n = TunnelNotification.build(context, "Подключено", shown = true)
        assertEquals(NotificationHelper.TUNNEL_CHANNEL_ID, n.channelId)
        assertEquals("Подключено", n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertEquals("Отключить", n.actions.single().title.toString())
        assertEquals(Notification.VISIBILITY_PUBLIC, n.visibility)
    }

    @Test fun hiddenIsOnlyASilentEntry() {
        val n = TunnelNotification.build(context, "Подключено", shown = false)
        assertEquals(TunnelNotification.HIDDEN_CHANNEL_ID, n.channelId)
        assertEquals("qWDTT Client", n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        // No state, no button, nothing on the lock screen.
        assertNull(n.extras.getCharSequence(Notification.EXTRA_TEXT))
        assertTrue(n.actions.isNullOrEmpty())
        assertEquals(Notification.VISIBILITY_SECRET, n.visibility)
        val channel = context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(TunnelNotification.HIDDEN_CHANNEL_ID)
        assertEquals(NotificationManager.IMPORTANCE_MIN, channel.importance)
        assertNull(channel.sound)
        assertFalse(channel.canShowBadge())
    }

    @Test fun shownByDefault() {
        runBlocking {
            val lite = LiteSettings(context)
            assertTrue(lite.tunnelNotification.first())
            lite.saveTunnelNotification(false)
            assertFalse(lite.tunnelNotification.first())
            lite.saveTunnelNotification(true)
        }
    }
}

/** «Уведомление о подключении» in «Подключение»: the switch and its sentence. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-night-xxhdpi")
class TunnelNotificationSettingTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val lite = LiteSettings(ApplicationProvider.getApplicationContext())

    @After fun reset() { runBlocking { lite.saveTunnelNotification(true) } }

    @Test fun switchesTheNotification() {
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(800)
        compose.tab("Настройки").performClick()
        compose.mainClock.advanceTimeBy(1500)
        compose.shownList().performScrollToNode(hasText(TunnelNotificationText.OFF.substringBefore('\n'), substring = true) or hasText(TunnelNotificationText.ON))
        compose.mainClock.advanceTimeBy(600)
        compose.onNode(hasText(TunnelNotificationText.ON)).assertExists()
        // The switch on the line of the title (the section's switches are all siblings).
        val title = compose.onNode(hasText(TunnelNotificationText.TITLE)).fetchSemanticsNode().boundsInRoot
        val switches = compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch))
        val i = switches.fetchSemanticsNodes().withIndex()
            .minBy { kotlin.math.abs(it.value.boundsInRoot.center.y - title.center.y) }.index
        switches[i].performClick()
        // The setting is saved on another thread and comes back through the main one.
        repeat(10) {
            Thread.sleep(50)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            compose.mainClock.advanceTimeBy(150)
        }
        assertFalse(runBlocking { lite.tunnelNotification.first() })
        assertTrue(compose.onAllNodes(hasText(TunnelNotificationText.OFF)).fetchSemanticsNodes().isNotEmpty())
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings_tunnel_notification.png")
    }
}

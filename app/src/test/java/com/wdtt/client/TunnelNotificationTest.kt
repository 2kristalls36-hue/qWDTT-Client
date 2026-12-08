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

    private fun connected(whitelists: Boolean = false) = NotificationFaces.of(
        NotificationFacts(
            NotificationPhase.Connected, profile = "Дом", level = com.wdtt.client.lite.PowerLevel.Maximum,
            whitelists = whitelists, sinceMs = 1_000_000L, downMb = 1200.0, upMb = 131.0, pingMs = 48,
        ),
    )

    @Test fun shownHasTheStateFiguresAndTheStopButton() {
        NotificationHelper.ensureTunnelChannel(context)
        val n = TunnelNotification.build(context, connected(), shown = true)
        assertEquals(NotificationHelper.TUNNEL_CHANNEL_ID, n.channelId)
        assertEquals("Подключено", n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals("Трафик 1,3 ГБ · Пинг 48 мс", n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertEquals("Дом", n.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString())
        assertEquals("Отключить", n.actions.single().title.toString())
        assertEquals(NotificationFaces.MAXIMUM, n.color)
        // The system runs the session time from its start.
        assertEquals(1_000_000L, n.`when`)
        assertTrue(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        // Asked to be a Live Update (Android 16).
        assertTrue(n.extras.getBoolean("android.requestPromotedOngoing"))
        // The lock screen: only the state.
        assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
        val pub = n.publicVersion
        assertEquals("qWDTT Client", pub.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals("Подключено", pub.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertNull(pub.extras.getCharSequence(Notification.EXTRA_SUB_TEXT))
    }

    /** A long profile name is cut, not the app's name before it. */
    @Test fun longProfileNameIsCut() {
        val f = NotificationFaces.of(NotificationFacts(NotificationPhase.Connected, profile = "Очень длинное имя профиля"))
        assertEquals("Очень длинн…", f.sub)
        assertTrue(f.sub!!.length <= NotificationFaces.SUB_MAX)
        assertEquals("Дом", NotificationFaces.of(NotificationFacts(NotificationPhase.Connected, profile = " Дом ")).sub)
        assertTrue(NotificationFaces.WHITELISTS.length <= NotificationFaces.SUB_MAX)
    }

    @Test fun whitelistsTakeTheProfilesPlaceInOrange() {
        val n = TunnelNotification.build(context, connected(whitelists = true), shown = true)
        assertEquals(NotificationFaces.WHITELISTS, n.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString())
        assertEquals(NotificationFaces.WARN, n.color)
    }

    @Test fun connectingHasARunningBarAndCancel() {
        val face = NotificationFaces.of(NotificationFacts(NotificationPhase.Connecting("Получение доступа к звонку")))
        val n = TunnelNotification.build(context, face, shown = true)
        assertEquals("Подключение", n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals("Получение доступа к звонку", n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertTrue(n.extras.getBoolean(Notification.EXTRA_PROGRESS_INDETERMINATE))
        assertEquals("Отменить", n.actions.single().title.toString())
        assertFalse(n.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
    }

    @Test fun pausedIsQuietAndNotPromoted() {
        val face = NotificationFaces.of(NotificationFacts(NotificationPhase.Paused("Home"), profile = "Дом", whitelists = true))
        val n = TunnelNotification.build(context, face, shown = true)
        assertEquals("Пауза", n.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals("Доверенная сеть «Home».", n.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertEquals(NotificationFaces.QUIET, n.color)
        assertEquals("Дом", n.extras.getCharSequence(Notification.EXTRA_SUB_TEXT)?.toString())
        assertFalse(n.extras.getBoolean("android.requestPromotedOngoing"))
    }

    /** Interface text rules: no protocols, addresses or internal terms in any state. */
    @Test fun plainWordsOnly() {
        val phases = listOf(
            NotificationPhase.Connecting(), NotificationPhase.Connecting("Запуск туннеля…"),
            NotificationPhase.Connected, NotificationPhase.Restoring, NotificationPhase.WaitingNetwork,
            NotificationPhase.Paused("Home"),
        )
        phases.map { NotificationFaces.of(NotificationFacts(it, sinceMs = 1L, downMb = 3.0, pingMs = 40)) }.forEach { f ->
            listOf(f.title, f.text.orEmpty(), f.action).forEach { t ->
                listOf("RAW", "SOCKS", "VPN", "WG", "...", "TURN", "DTLS").forEach { bad -> assertFalse("$t has $bad", t.contains(bad)) }
                assertFalse(t, t.endsWith("…"))
            }
        }
    }

    @Test fun figuresAloneArePostedLessOften() {
        val a = connected()
        val b = a.copy(text = "Трафик 1,4 ГБ · Пинг 48 мс")
        assertTrue(NotificationFaces.onlyFiguresChanged(a, b))
        assertFalse(NotificationFaces.onlyFiguresChanged(a, a))
        assertFalse(NotificationFaces.onlyFiguresChanged(a, connected(whitelists = true)))
        assertEquals("Трафик —", NotificationFaces.statsLine(null, null, 0))
        assertEquals("Трафик 3,5 МБ", NotificationFaces.statsLine(3.0, 0.5, 0))
    }

    @Test fun hiddenIsOnlyASilentEntry() {
        val n = TunnelNotification.build(context, connected(), shown = false)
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

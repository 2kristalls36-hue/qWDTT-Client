package com.wdtt.client.ui

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.test.performScrollToIndex
import com.wdtt.client.ui.components.layout.headerAlpha
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.assertIsSelected
import com.wdtt.client.testing.tab
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.components.layout.GlassHeaderPage
import com.wdtt.client.ui.motion.pressHold
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.assertIsDisplayed
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A row of «Обход» held by a finger lights up; nothing else happens, and only while held. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PressHoldTest {
    @get:Rule val compose = createComposeRule()

    private var held = false
    private var everHeld = false

    private fun row(child: Boolean = false) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(80.dp)
                        .testTag("row")
                        .pressHold { held = it; if (it) everHeld = true },
                ) {
                    // A switch of the row: it takes its own presses.
                    if (child) Box(Modifier.size(40.dp).align(Alignment.CenterEnd).testTag("switch").pointerInput(Unit) { detectTapGestures { } })
                }
                Box(Modifier.fillMaxWidth().height(2000.dp))
            }
        }
        compose.mainClock.advanceTimeBy(100)
    }

    private fun step(ms: Long) = compose.mainClock.advanceTimeBy(ms)

    @Test fun heldLightsUpAndLiftingPutsItOut() {
        row()
        compose.onNodeWithTag("row").performTouchInput { down(center) }
        step(40)
        assertFalse("lit before the finger rested", held)
        step(120)
        assertTrue("not lit while held", held)
        step(600)
        assertTrue("went out while still held", held)
        compose.onNodeWithTag("row").performTouchInput { up() }
        step(32)
        assertFalse("still lit after the finger lifted", held)
    }

    @Test fun aQuickTapDoesNotLightIt() {
        row()
        compose.onNodeWithTag("row").performTouchInput { down(center) }
        step(40)
        compose.onNodeWithTag("row").performTouchInput { up() }
        step(300)
        assertFalse(everHeld)
    }

    @Test fun scrollingTheListPutsItOut() {
        row()
        compose.onNodeWithTag("row").performTouchInput { down(center) }
        step(200)
        assertTrue(held)
        // The list takes the finger: the row is no longer held.
        compose.onNodeWithTag("row").performTouchInput {
            repeat(6) { moveBy(Offset(0f, -40f)); advanceEventTime(16) }
        }
        step(32)
        assertFalse("still lit while the list scrolls", held)
        compose.onNodeWithTag("row").performTouchInput { up() }
    }

    @Test fun aFlickNeverLightsIt() {
        row()
        compose.onNodeWithTag("row").performTouchInput {
            down(center)
            repeat(4) { moveBy(Offset(0f, -60f)); advanceEventTime(10) }
        }
        step(400)
        compose.onNodeWithTag("row").performTouchInput { up() }
        step(32)
        assertFalse(everHeld)
    }

    @Test fun pressingItsSwitchIsNotHoldingTheRow() {
        row(child = true)
        compose.onNodeWithTag("switch").performTouchInput { down(center) }
        step(400)
        compose.onNodeWithTag("switch").performTouchInput { up() }
        step(32)
        assertFalse(everHeld)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h800dp")
class HeaderScrollTest {
    @get:Rule val compose = createComposeRule()

    @Test fun titleFadesWithOverlap() {
        assertEquals(1f, headerAlpha(0, 100), 0.001f)
        assertEquals(0.5f, headerAlpha(50, 100), 0.001f)
        assertEquals(0f, headerAlpha(100, 100), 0.001f)
        assertEquals(0f, headerAlpha(200, 100), 0.001f)
    }

    @Test fun scrolledListAndExportReceiveTouches() {
        var taps = 0
        var exports = 0
        compose.setContent {
            val state = rememberLazyListState()
            GlassHeaderPage(
                title = "Обход",
                listState = state,
                backdrop = null,
                actions = {
                    Box(Modifier.size(48.dp).testTag("export").clickable { exports++ })
                },
            ) { top ->
                LazyColumn(
                    state = state,
                    modifier = Modifier.testTag("list"),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(top = top),
                ) {
                    items(30) {
                        Box(Modifier.fillMaxWidth().height(250.dp).clickable { taps++ })
                    }
                }
            }
        }
        compose.onNodeWithTag("list").performScrollToIndex(5)
        compose.onRoot().performTouchInput { click(Offset(width / 2f, 30.dp.toPx())) }
        compose.onNodeWithTag("export").assertIsDisplayed().performTouchInput { click() }
        compose.runOnIdle {
            assertEquals(1, taps)
            assertEquals(1, exports)
        }
    }
}

/**
 * The add button of «Профили» sits where the search field of «Обход» is, at its height: the
 * bottom edge of the screen does not move between the tabs, floating or docked.
 */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xxhdpi")
class BottomAccessoryLineTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<com.wdtt.client.MainActivity>()

    private fun settle() = repeat(8) {
        Thread.sleep(100)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        compose.mainClock.advanceTimeBy(120)
    }

    private fun check(floating: Boolean) {
        compose.mainClock.autoAdvance = false
        val lite = com.wdtt.client.lite.LiteSettings(compose.activity)
        kotlinx.coroutines.runBlocking { lite.saveSimpleMode(!floating) }
        settle()
        // The pages beside the main one are made a little after the start.
        compose.mainClock.advanceTimeBy(KEEP_PAGES_AFTER_MS + 4 * KEEP_PAGES_STEP_MS)
        settle()
        val bar = compose.onNode(androidx.compose.ui.test.hasTestTag("tabBar"), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals("tab bar has a side margin", floating, bar.left > 0f)
        val add = compose.onNode(androidx.compose.ui.test.hasText("Добавить профиль") and androidx.compose.ui.test.hasClickAction())
            .fetchSemanticsNode().boundsInRoot
        val search = compose.onNode(androidx.compose.ui.test.hasContentDescription("Поиск"), useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot
        assertEquals("tops differ", search.top, add.top, 1.5f)
        assertEquals("bottoms differ", search.bottom, add.bottom, 1.5f)
        assertEquals("widths differ", search.width, add.width, 1.5f)
        kotlinx.coroutines.runBlocking { lite.saveSimpleMode(false) }
        settle()
    }

    @Test fun floating() = check(floating = true)

    @Test fun docked() = check(floating = false)
}

/** On a mobile network with whitelists, the main screen shows a badge under the profile; nothing else moves. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xxhdpi")
class WhitelistNoticeTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<com.wdtt.client.MainActivity>()

    @org.junit.Before
    @org.junit.After
    fun resetNetworkAndTunnel() {
        com.wdtt.client.lite.Whitelists.forget()
        com.wdtt.client.lite.DefaultNetwork.override = null
        com.wdtt.client.TunnelManager.running.value = false
        com.wdtt.client.TunnelManager.connectedSinceMs.value = 0L
        com.wdtt.client.TunnelManager.isConnecting.value = false
        com.wdtt.client.TunnelManager.trustedPause.value = null
        com.wdtt.client.TunnelManager.isReconnecting.value = false
        // A stop notice or failed stage takes precedence over the idle status.
        com.wdtt.client.TunnelManager.stopNotice.value = null
        com.wdtt.client.TunnelManager.connectionPipeline.value = com.wdtt.client.ConnectionPipelineState()
        // Other tests choose a profile; here the header says «Нет профиля».
        kotlinx.coroutines.runBlocking {
            com.wdtt.client.SettingsStore(androidx.test.core.app.ApplicationProvider.getApplicationContext()).saveCurrentProfile("", "")
        }
    }

    @Test fun clearSheet() = checkSheet(true, "Белые списки не обнаружены", "Оператор")

    @Test fun unavailableSheet() = checkSheet(false, "Проверка белых списков недоступна", "Мобильная сеть недоступна.")

    private fun checkSheet(available: Boolean, description: String, message: String) {
        compose.mainClock.autoAdvance = false
        val network = org.robolectric.shadows.ShadowNetwork.newInstance(105)
        com.wdtt.client.lite.Whitelists.pretend(network, detected = false)
        com.wdtt.client.lite.DefaultNetwork.override = com.wdtt.client.lite.DefaultNetwork.Info(network, cellular = true)
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(800)
        if (!available) {
            com.wdtt.client.lite.DefaultNetwork.override = com.wdtt.client.lite.DefaultNetwork.Info()
            Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(600)
        }
        compose.onNode(androidx.compose.ui.test.hasContentDescription(description)).assertIsDisplayed().performClick()
        // Let the dialog window lay out before advancing the sheet's entrance animation.
        compose.mainClock.advanceTimeBy(800)
        val result = compose.onNode(androidx.compose.ui.test.hasText(message))
        val checked = compose.onNode(androidx.compose.ui.test.hasText("Проверено"))
        result.assertExists()
        compose.waitUntil(timeoutMillis = 5_000) {
            compose.mainClock.advanceTimeBy(100)
            result.isDisplayed() && checked.isDisplayed()
        }
        result.assertIsDisplayed()
        compose.onNode(androidx.compose.ui.test.hasText(description)).assertIsDisplayed()
        checked.assertIsDisplayed()
        for (label in listOf(
            "Обнаружены", "Длительность", "Белые списки не обнаружены.",
            "Подключение проходит через сервисы VK из белых списков.",
        )) {
            assertEquals(0, compose.onAllNodes(androidx.compose.ui.test.hasText(label)).fetchSemanticsNodes().size)
        }
    }

    @Test fun shownOnMobileWithWhitelists() = check("home_whitelists")

    /** Paused on a trusted Wi‑Fi network: the mobile network's whitelists are still said. */
    @Test fun shownWhilePaused() {
        compose.mainClock.autoAdvance = false
        com.wdtt.client.TunnelManager.trustedPause.value = "Home"
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(800)
        val network = org.robolectric.shadows.ShadowNetwork.newInstance(104)
        com.wdtt.client.lite.Whitelists.pretend(network, detected = true, overWifi = true)
        com.wdtt.client.lite.DefaultNetwork.override = com.wdtt.client.lite.DefaultNetwork.Info(network, cellular = false)
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(600)
        compose.onNode(androidx.compose.ui.test.hasContentDescription(com.wdtt.client.ui.home.WHITELISTS_NOTICE)).assertIsDisplayed()
        compose.onNode(androidx.compose.ui.test.hasText("Пауза: доверенная сеть «Home».")).assertIsDisplayed()
    }

    /** Connected: the badge under the profile, the card with the details on a tap; nothing moves. */
    @Test fun markedWhileConnected() {
        compose.mainClock.autoAdvance = false
        com.wdtt.client.TunnelManager.connectedSinceMs.value = System.currentTimeMillis() - 125_000L
        com.wdtt.client.TunnelManager.running.value = true
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(1200)
        fun at(text: String) = compose.onNode(androidx.compose.ui.test.hasText(text)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val mark = androidx.compose.ui.test.hasContentDescription(com.wdtt.client.ui.home.WHITELISTS_NOTICE)
        assertEquals(0, compose.onAllNodes(mark).fetchSemanticsNodes().size)
        val status = at("Подключено")
        val traffic = at("Трафик")
        val card = at("РЕЖИМ")
        val network = org.robolectric.shadows.ShadowNetwork.newInstance(103)
        com.wdtt.client.lite.Whitelists.pretend(network, detected = true, at = System.currentTimeMillis() - 5 * 60_000L, overWifi = true)
        com.wdtt.client.lite.DefaultNetwork.override = com.wdtt.client.lite.DefaultNetwork.Info(network, cellular = false)
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(600)
        val shown = compose.onNode(mark).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        // Under the logo, above the button's status; the words, the tiles and the card stay where they were.
        assertTrue("badge $shown, status $status", shown.bottom < status.top)
        assertTrue("$status moved", kotlin.math.abs(at("Подключено").left - status.left) < 1.5f && kotlin.math.abs(at("Подключено").top - status.top) < 1.5f)
        assertTrue("$traffic moved", kotlin.math.abs(at("Трафик").top - traffic.top) < 1.5f && kotlin.math.abs(at("Трафик").left - traffic.left) < 1.5f)
        assertTrue("$card moved", kotlin.math.abs(at("РЕЖИМ").top - card.top) < 1.5f)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/home_whitelists_connected.png")
        // No card until tapped.
        assertEquals(0, compose.onAllNodes(androidx.compose.ui.test.hasText(com.wdtt.client.ui.home.WhitelistsText.CHECKED)).fetchSemanticsNodes().size)
        compose.onNode(mark).performClick()
        compose.mainClock.advanceTimeBy(800)
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(800)
        // Checked over Wi‑Fi: the time tile says so, the network stays «Мобильная».
        val sheet = androidx.compose.ui.test.hasText(com.wdtt.client.ui.home.WhitelistsText.CHECKED_OVER_WIFI)
        compose.onNode(sheet).assertExists()
        listOf(
            "Обнаружены белые списки в мобильной сети",
            com.wdtt.client.ui.home.WhitelistsText.NETWORK_MOBILE,
            com.wdtt.client.ui.home.WhitelistsText.LISTED_VALUE,
            com.wdtt.client.ui.home.WhitelistsText.OTHERS_VALUE,
            "5 минут назад",
        ).forEach { compose.onNode(androidx.compose.ui.test.hasText(it)).assertExists() }
        assertEquals(0, compose.onAllNodes(androidx.compose.ui.test.hasText("Подключение проходит через сервисы VK из белых списков."))
            .fetchSemanticsNodes().size)
        // The sheet is a window of its own: the whole screen is taken.
        compose.mainClock.advanceTimeBy(2000)
        com.github.takahirom.roborazzi.captureScreenRoboImage("build/outputs/roborazzi/home_whitelists_card.png")
        // It stays until closed.
        compose.mainClock.advanceTimeBy(4000)
        compose.onNode(sheet).assertExists()
    }

    /** The card's words: when it was checked, in plain words. */
    @Test fun checkedWords() {
        val zone = java.time.ZoneId.of("Europe/Moscow")
        val now = java.time.ZonedDateTime.of(2026, 12, 8, 14, 40, 0, 0, zone).toInstant().toEpochMilli()
        fun ago(min: Long) = com.wdtt.client.ui.home.WhitelistsText.checked(now - min * 60_000L, now, zone)
        assertEquals("только что", ago(0))
        assertEquals("1 минуту назад", ago(1))
        assertEquals("3 минуты назад", ago(3))
        assertEquals("11 минут назад", ago(11))
        assertEquals("21 минуту назад", ago(21))
        assertEquals("сегодня в 12:10", ago(150))
        assertEquals("вчера в 23:05", ago(15 * 60 + 35))
        assertEquals("6 декабря в 9:00", ago(2 * 24 * 60 + 5 * 60 + 40))
        assertEquals("—", com.wdtt.client.ui.home.WhitelistsText.checked(0L, now, zone))
    }

    @Test @Config(sdk = [35], qualifiers = "w400dp-h900dp-night-xxhdpi")
    fun shownOnMobileWithWhitelistsDark() = check("home_whitelists_dark")

    private fun check(shot: String) {
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(800)
        assertEquals(0, compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(com.wdtt.client.ui.home.WHITELISTS_NOTICE)).fetchSemanticsNodes().size)
        fun at(text: String) = compose.onNode(androidx.compose.ui.test.hasText(text)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        // The profile choice lives in a DataStore kept for the whole test JVM: a profile chosen by
        // another test is dropped in resetNetworkAndTunnel, and the header is measured once that is
        // read (off the main thread).
        compose.waitUntil(timeoutMillis = 10_000) {
            compose.mainClock.advanceTimeBy(100)
            compose.onAllNodes(androidx.compose.ui.test.hasText("Нет профиля")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.mainClock.advanceTimeBy(400)
        val button = at("Подключиться")
        val card = at("РЕЖИМ")
        val network = org.robolectric.shadows.ShadowNetwork.newInstance(101)
        com.wdtt.client.lite.Whitelists.pretend(network, detected = true)
        com.wdtt.client.lite.DefaultNetwork.override = com.wdtt.client.lite.DefaultNetwork.Info(network, cellular = true)
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(600)
        val notice = compose.onNode(androidx.compose.ui.test.hasContentDescription(com.wdtt.client.ui.home.WHITELISTS_NOTICE)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        // A badge under the profile, above the status and the power card; the button and the card
        // stay where they were.
        val status = at("Не подключено")
        assertTrue("badge $notice, status $status", notice.bottom <= status.top)
        assertTrue("badge $notice, card $card", notice.bottom <= card.top)
        assertEquals(52f, notice.height / compose.density.density, 0.6f)
        // On the right, under the profile.
        val profile = at("Нет профиля")
        assertTrue("badge $notice, profile $profile", notice.left > profile.left && notice.top >= profile.bottom)
        fun same(a: androidx.compose.ui.geometry.Rect, b: androidx.compose.ui.geometry.Rect) =
            assertTrue("$a moved to $b", kotlin.math.abs(a.top - b.top) < 1.5f && kotlin.math.abs(a.left - b.left) < 1.5f)
        same(button, at("Подключиться"))
        same(card, at("РЕЖИМ"))
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$shot.png")
        // On Wi‑Fi the mobile network keeps its whitelists (checked a moment ago): still said.
        com.wdtt.client.lite.DefaultNetwork.override = com.wdtt.client.lite.DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(102), cellular = false)
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(600)
        compose.onNode(androidx.compose.ui.test.hasContentDescription(com.wdtt.client.ui.home.WHITELISTS_NOTICE)).assertIsDisplayed()
        // No network at all: grey.
        com.wdtt.client.lite.DefaultNetwork.override = com.wdtt.client.lite.DefaultNetwork.Info(null, cellular = false)
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(600)
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Проверка белых списков недоступна")).assertIsDisplayed()
        // Connecting: no badge, though the whitelists stay found.
        com.wdtt.client.lite.DefaultNetwork.override = com.wdtt.client.lite.DefaultNetwork.Info(network, cellular = true)
        com.wdtt.client.TunnelManager.isConnecting.value = true
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(800)
        for (description in listOf(
            com.wdtt.client.ui.home.WHITELISTS_NOTICE,
            "Белые списки не обнаружены",
            "Проверка белых списков недоступна",
        )) {
            assertEquals(0, compose.onAllNodes(androidx.compose.ui.test.hasContentDescription(description)).fetchSemanticsNodes().size)
        }
    }

    /** The card names when the whitelists were found and how long they have gone on; nothing when unknown. */
    @Test fun cardSinceRows() {
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(800)
        val network = org.robolectric.shadows.ShadowNetwork.newInstance(105)
        com.wdtt.client.lite.Whitelists.pretend(network, detected = true, since = System.currentTimeMillis() - 65 * 60_000L)
        com.wdtt.client.lite.DefaultNetwork.override = com.wdtt.client.lite.DefaultNetwork.Info(network, cellular = true)
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(600)
        compose.onNode(androidx.compose.ui.test.hasContentDescription(com.wdtt.client.ui.home.WHITELISTS_NOTICE)).performClick()
        compose.mainClock.advanceTimeBy(800)
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(800)
        compose.onNode(androidx.compose.ui.test.hasText(com.wdtt.client.ui.home.WhitelistsText.DETECTED)).assertExists()
        compose.onNode(androidx.compose.ui.test.hasText(com.wdtt.client.ui.home.WhitelistsText.DURATION)).assertExists()
        compose.onNode(androidx.compose.ui.test.hasText("1 ч 05 мин")).assertExists()
    }

    @Test fun cardWithoutSinceRows() {
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(800)
        val network = org.robolectric.shadows.ShadowNetwork.newInstance(106)
        com.wdtt.client.lite.Whitelists.pretend(network, detected = true)
        com.wdtt.client.lite.DefaultNetwork.override = com.wdtt.client.lite.DefaultNetwork.Info(network, cellular = true)
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(600)
        compose.onNode(androidx.compose.ui.test.hasContentDescription(com.wdtt.client.ui.home.WHITELISTS_NOTICE)).performClick()
        compose.mainClock.advanceTimeBy(800)
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(800)
        compose.onNode(androidx.compose.ui.test.hasText(com.wdtt.client.ui.home.WhitelistsText.CHECKED)).assertExists()
        assertEquals(0, compose.onAllNodes(androidx.compose.ui.test.hasText(com.wdtt.client.ui.home.WhitelistsText.DETECTED)).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodes(androidx.compose.ui.test.hasText(com.wdtt.client.ui.home.WhitelistsText.DURATION)).fetchSemanticsNodes().size)
    }

    /** A short screen: the badge stays clear of the connect button, which is scaled down there. */
    @Test @Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi")
    fun shortScreenBadge() {
        compose.mainClock.autoAdvance = false
        compose.mainClock.advanceTimeBy(800)
        val network = org.robolectric.shadows.ShadowNetwork.newInstance(107)
        com.wdtt.client.lite.Whitelists.pretend(network, detected = true)
        com.wdtt.client.lite.DefaultNetwork.override = com.wdtt.client.lite.DefaultNetwork.Info(network, cellular = true)
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(600)
        val badge = compose.onNode(androidx.compose.ui.test.hasContentDescription(com.wdtt.client.ui.home.WHITELISTS_NOTICE)).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
        val status = compose.onNode(androidx.compose.ui.test.hasText("Не подключено")).fetchSemanticsNode().boundsInRoot
        assertTrue("badge $badge, status $status", badge.bottom <= status.top)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/home_whitelists_short.png")
    }

    /** The words of the card on when and how long. */
    @Test fun durationWords() {
        val d = com.wdtt.client.ui.home.WhitelistsText::duration
        assertEquals("меньше минуты", d(0L))
        assertEquals("меньше минуты", d(59_000L))
        assertEquals("12 мин", d(12 * 60_000L))
        assertEquals("1 ч 05 мин", d(65 * 60_000L))
        assertEquals("1 дн 2 ч", d(26 * 3_600_000L))
        val zone = java.time.ZoneId.of("Europe/Moscow")
        val now = java.time.ZonedDateTime.of(2026, 12, 12, 15, 0, 0, 0, zone).toInstant().toEpochMilli()
        fun at(day: Int, h: Int, m: Int) = java.time.ZonedDateTime.of(2026, 12, day, h, m, 0, 0, zone).toInstant().toEpochMilli()
        assertEquals("в 14:32", com.wdtt.client.ui.home.WhitelistsText.detected(at(12, 14, 32), now, zone))
        assertEquals("вчера в 23:10", com.wdtt.client.ui.home.WhitelistsText.detected(at(11, 23, 10), now, zone))
        assertEquals("9 декабря в 23:10", com.wdtt.client.ui.home.WhitelistsText.detected(at(9, 23, 10), now, zone))
    }
}

/** A newer version found at the start is offered once per run; «Скачать» leads to the settings. */
@RunWith(RobolectricTestRunner::class)
@org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xxhdpi")
class UpdateOfferTest {
    @get:Rule val compose = androidx.compose.ui.test.junit4.createAndroidComposeRule<com.wdtt.client.MainActivity>()

    private val release = com.wdtt.client.lite.AppUpdate.Release(
        version = "9.9.9", notes = "Новое:\n- Проверка.", apkName = "a.apk",
        apkUrl = "https://example.invalid/a.apk", sumsUrl = null, pageUrl = "https://example.invalid/",
    )

    @org.junit.Before fun reset() {
        com.wdtt.client.lite.AppUpdate.LaunchOffer.reset()
    }

    @org.junit.After fun clean() {
        com.wdtt.client.lite.AppUpdate.available.value = null
        com.wdtt.client.MainActivity.pendingUpdates.value = false
    }

    private fun offered() = compose.onAllNodes(androidx.compose.ui.test.hasText("Доступно обновление")).fetchSemanticsNodes().isNotEmpty()

    private fun step(ms: Long = 600) {
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(ms)
    }

    @Test fun laterKeepsItAwayForTheRun() {
        compose.mainClock.autoAdvance = false
        step()
        com.wdtt.client.lite.AppUpdate.available.value = release
        runCatching {
            compose.waitUntil(timeoutMillis = 15_000) { step(200); offered() }
        }
        assertTrue("not offered; available=${com.wdtt.client.lite.AppUpdate.available.value?.version}", offered())
        compose.onNode(androidx.compose.ui.test.hasText("Позже") and androidx.compose.ui.test.hasClickAction()).performClick()
        step(800)
        assertFalse(offered())
        // Found again in the same run: not offered again.
        com.wdtt.client.lite.AppUpdate.available.value = null
        step()
        com.wdtt.client.lite.AppUpdate.available.value = release.copy(version = "9.9.10")
        step()
        assertFalse("offered twice in one run", offered())
    }

    @Test fun downloadLeadsToTheUpdatesSection() {
        compose.mainClock.autoAdvance = false
        step()
        com.wdtt.client.lite.AppUpdate.available.value = release
        // The offer waits for the home screen to settle; on a busy run (CI) that takes longer.
        runCatching {
            compose.waitUntil(timeoutMillis = 15_000) { step(200); offered() }
        }
        assertTrue("not offered; available=${com.wdtt.client.lite.AppUpdate.available.value?.version}", offered())
        compose.onNode(androidx.compose.ui.test.hasText("Скачать") and androidx.compose.ui.test.hasClickAction()).performClick()
        step(1500)
        assertFalse(offered())
        compose.tab("Настройки").assertIsSelected()
        // The settings went down to «Обновления».
        compose.onNode(androidx.compose.ui.test.hasText("Установлена версия")).assertExists()
        assertFalse("the settings did not take the request", com.wdtt.client.MainActivity.pendingUpdates.value)
    }
}

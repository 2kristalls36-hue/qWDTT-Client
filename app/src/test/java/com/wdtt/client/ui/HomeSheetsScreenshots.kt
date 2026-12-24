package com.wdtt.client.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.Sample
import com.wdtt.client.Snapshot
import com.wdtt.client.lite.Whitelists
import com.wdtt.client.ui.home.SignalHistory
import com.wdtt.client.ui.home.StatKind
import com.wdtt.client.ui.home.StatSheet
import com.wdtt.client.ui.home.ToneColors
import com.wdtt.client.ui.home.WhitelistsSheet
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Test
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowNetwork

/** The home sheets on a 360×800 phone: one height, no gap at the bottom. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xhdpi")
class HomeSheetsScreenshots {
    @get:Rule val compose = createComposeRule()

    private val now = 1_800_000_000_000L
    private val data = Snapshot((0..100).map { i ->
        Sample(i * 3000L, i * 6.0 + 10 * kotlin.math.sin(i / 4.0),
            i * 1.5 + 3 * kotlin.math.sin(i / 3.0), 38L + i * 13 % 49)
    }, 0, 0)

    private val green = androidx.compose.ui.graphics.Color(0xFF22C55E)

    @Test fun time() = stat(StatKind.Time)
    @Test fun traffic() = stat(StatKind.Traffic)
    @Test fun ping() = stat(StatKind.Ping)

    private fun stat(kind: StatKind) = shot("stat_$kind") {
        StatSheet(kind, true, data, now - 5_076_000, true, 12_700.0, green, device = 48_300.0,
            wall = { now }, elapsed = { 300_000L }) {}
    }

    private fun operator(name: String) {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val phone = ctx.getSystemService(android.telephony.TelephonyManager::class.java)!!
        Shadows.shadowOf(phone).setNetworkOperatorName(name)
    }

    private fun signal() {
        SignalHistory.clear()
        val end = SystemClock.elapsedRealtime()
        val levels = listOf(4, 4, 3, 3, 4, 3, 2, 2, 3, 4, 4, 4, 3, 1, 0, 1, 2, 3, 3, 4, 4, 4, 4, 3, 3, 4, 4, 4, 3, 4)
        levels.forEachIndexed { i, l -> SignalHistory.add(end - (levels.size - 1 - i) * 10_000L, l, -125 + l * 10 + i % 3) }
    }

    /** The same form as [clear]; how long they have lasted stands in the place of the network. */
    @Test fun detected() {
        operator("МегаФон")
        signal()
        Whitelists.pretend(ShadowNetwork.newInstance(105), detected = true, at = System.currentTimeMillis(),
            since = System.currentTimeMillis() - 2_520_000)
        shot("whitelists_detected") {
            WhitelistsSheet(Whitelists.Notice(Whitelists.Badge.Detected, System.currentTimeMillis(), false), ToneColors.Warn) {}
        }
        for (text in listOf("МегаФон", "Длительность", "42 мин", "Уровень сигнала за 5 минут")) compose.onNodeWithText(text).assertExists()
        for (text in listOf("Доступны", "Недоступны", "Сеть")) compose.onNodeWithText(text).assertDoesNotExist()
    }

    @Test fun clear() {
        operator("МегаФон")
        signal()
        Whitelists.pretend(ShadowNetwork.newInstance(106), detected = false, at = System.currentTimeMillis())
        shot("whitelists_clear") {
            WhitelistsSheet(Whitelists.Notice(Whitelists.Badge.Clear, System.currentTimeMillis(), false), green) {}
        }
        compose.onNodeWithText("МегаФон").assertExists()
        compose.onNodeWithText("Уровень сигнала за 5 минут").assertExists()
    }

    @Test fun clearSelected() {
        operator("МегаФон")
        signal()
        Whitelists.pretend(ShadowNetwork.newInstance(109), detected = false, at = System.currentTimeMillis())
        shot("whitelists_clear_selected", after = {
            compose.onNode(hasContentDescription("Сейчас:", substring = true), useUnmergedTree = true)
                .performTouchInput {
                    val left = 38.dp.toPx()
                    val plotWidth = width - left - 6.dp.toPx()
                    click(Offset(left + plotWidth * 4.5f / 10f, height * 0.5f))
                }
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(200)
        }) {
            WhitelistsSheet(Whitelists.Notice(Whitelists.Badge.Clear, System.currentTimeMillis(), false), green) {}
        }
    }

    @Test fun unavailable() = shot("whitelists_unavailable") {
        WhitelistsSheet(Whitelists.Notice(Whitelists.Badge.Unavailable, 0L, false), MaterialTheme.colorScheme.outline) {}
    }

    @Test fun detectedOverWifi() {
        operator("МегаФон")
        signal()
        Whitelists.pretend(ShadowNetwork.newInstance(107), detected = true, at = System.currentTimeMillis(),
            since = System.currentTimeMillis() - 2_520_000)
        shot("whitelists_detected_wifi") {
            WhitelistsSheet(Whitelists.Notice(Whitelists.Badge.Detected, System.currentTimeMillis(), true), ToneColors.Warn) {}
        }
    }

    @Test fun clearOverWifi() {
        operator("МегаФон")
        SignalHistory.clear()
        Whitelists.pretend(ShadowNetwork.newInstance(108), detected = false, at = System.currentTimeMillis())
        shot("whitelists_clear_wifi") {
            WhitelistsSheet(Whitelists.Notice(Whitelists.Badge.Clear, System.currentTimeMillis(), true), green) {}
        }
    }

    @Test fun unavailableTried() = shot("whitelists_unavailable_tried") {
        WhitelistsSheet(Whitelists.Notice(Whitelists.Badge.Unavailable, System.currentTimeMillis() - 120_000, false),
            MaterialTheme.colorScheme.outline) {}
    }

    @Test fun disconnected() = shot("stat_disconnected") {
        StatSheet(StatKind.Traffic, false, data, 0L, true, 12_700.0, green, device = 48_300.0, wall = { now }, elapsed = { 300_000L }) {}
    }


    /** Two hours of history (one sample per 10 s): a swipe to the right shows the hour. */
    private val long = Snapshot((0..720).map { i ->
        val t = 3_000_000L + i * 10_000L
        Sample(t, i * 9.0 + 40 * kotlin.math.sin(i / 25.0), i * 2.0 + 8 * kotlin.math.sin(i / 17.0),
            if (i in 300..306) 0L else 40L + (i * 7 % 23) + if (i % 97 == 0) 160 else 0)
    }, 1, 18_000)

    @Test fun pingHour() = longShot(StatKind.Ping, "stat_Ping_hour")
    @Test fun trafficHour() = longShot(StatKind.Traffic, "stat_Traffic_hour")
    @Test fun pingSelected() = statSelected(StatKind.Ping, "stat_Ping_selected") { click() }
    @Test fun trafficSelected() = statSelected(StatKind.Traffic, "stat_Traffic_selected") {
        click(Offset(width * 0.6f, height * 0.5f))
    }

    private fun statSelected(kind: StatKind, name: String, tap: TouchInjectionScope.() -> Unit) {
        val description = if (kind == StatKind.Ping) "от " else "Получено до "
        shot(name, after = {
            compose.onNode(hasContentDescription(description, substring = true), useUnmergedTree = true)
                .performTouchInput(tap)
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(200)
        }) {
            StatSheet(kind, true, data, now - 5_076_000, true, 12_700.0, green, device = 48_300.0,
                wall = { now }, elapsed = { 300_000L }) {}
        }
    }

    private fun longShot(kind: StatKind, name: String) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("dark") {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    StatSheet(kind, true, long, now - 7_200_000, true, 12_700.0, green, device = 48_300.0,
                        wall = { now }, elapsed = { 10_200_000L }) {}
                }
            }
        }
        compose.mainClock.advanceTimeBy(2000)
        // The next period stands beside the one shown, so each is named in full.
        for (period in listOf("5 минут", "30 минут")) {
            compose.onNode(androidx.compose.ui.test.hasText((if (kind == StatKind.Ping) "Задержка за " else "Скорость за ") + period))
                .performTouchInput { swipeRight() }
            compose.mainClock.advanceTimeBy(600)
        }
        captureScreenRoboImage("build/outputs/roborazzi/homesheets/$name.png")
    }


    /** Anchored under the home tiles (49 % of a 1600 px screen): every sheet ends at the same line. */
    @Test fun anchoredTime() = anchored(StatKind.Time)
    @Test fun anchoredTraffic() = anchored(StatKind.Traffic)
    @Test fun anchoredPing() = anchored(StatKind.Ping)

    private fun anchored(kind: StatKind) {
        com.wdtt.client.ui.home.SheetAnchor.bottomPx = 784f
        // The main window's height, as the home screen stores it: not the sheet's own window.
        com.wdtt.client.ui.home.SheetAnchor.windowPx = 1600
        // The «Режим» card 8 dp under the tiles, as on the home screen (xhdpi).
        com.wdtt.client.ui.home.SheetAnchor.powerTopPx = 800f
        try {
            shot("anchored_$kind") {
                StatSheet(kind, true, data, now - 5_076_000, true, 12_700.0, green, device = 48_300.0,
                    wall = { now }, elapsed = { 300_000L }) {}
            }
        } finally {
            com.wdtt.client.ui.home.SheetAnchor.bottomPx = null
            com.wdtt.client.ui.home.SheetAnchor.windowPx = null
            com.wdtt.client.ui.home.SheetAnchor.powerTopPx = null
        }
    }

    private fun shot(
        name: String,
        after: () -> Unit = {},
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("dark") {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { content() }
            }
        }
        compose.mainClock.advanceTimeBy(2000)
        after()
        captureScreenRoboImage("build/outputs/roborazzi/homesheets/$name.png")
    }
}

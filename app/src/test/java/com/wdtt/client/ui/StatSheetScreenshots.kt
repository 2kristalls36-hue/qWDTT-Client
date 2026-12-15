package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.Sample
import com.wdtt.client.Snapshot
import com.wdtt.client.ui.home.StatKind
import com.wdtt.client.ui.home.StatSheet
import com.wdtt.client.ui.home.StatsRow
import com.wdtt.client.ui.home.Traffic
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The three stat sheets of the Home tiles, for review; and a tap on each tile opens its sheet. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-hdpi")
class StatSheetScreenshots {
    @get:Rule val compose = createComposeRule()

    private val now = 1_800_000_000_000L
    private val data = Snapshot((0..100).map { i ->
        Sample(i * 3000L, i * 6.0 + 10 * kotlin.math.sin(i / 4.0),
            i * 1.5 + 3 * kotlin.math.sin(i / 3.0), 38L + i * 13 % 49)
    }, 2, 18000)

    @Test fun timeLight() = shot(StatKind.Time, "light")
    @Test fun timeDark() = shot(StatKind.Time, "dark")
    @Test fun trafficLight() = shot(StatKind.Traffic, "light")
    @Test fun trafficDark() = shot(StatKind.Traffic, "dark")
    @Test fun pingLight() = shot(StatKind.Ping, "light")
    @Test fun pingDark() = shot(StatKind.Ping, "dark")
    @Test fun disconnectedLight() = shot(StatKind.Ping, "light", connected = false)
    @Test fun disconnectedDark() = shot(StatKind.Ping, "dark", connected = false)

    private fun shot(kind: StatKind, theme: String, connected: Boolean = true) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(theme) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    StatSheet(kind, connected, data, now - 3_723_000, false, 4280.0, MaterialTheme.colorScheme.primary,
                        wall = { now }, elapsed = { 300_000L }) {}
                }
            }
        }
        compose.mainClock.advanceTimeBy(2000)
        compose.onNodeWithText(kind.title).assertExists()
        if (!connected) compose.onNodeWithText("Нет подключения.", substring = true).assertExists()
        val name = if (connected) "${kind}_$theme" else "disconnected_$theme"
        captureScreenRoboImage("build/outputs/roborazzi/statsheets/$name.png")
    }

    @Test fun tapOnTimeOpensItsSheet() = tap("Время", StatKind.Time)
    @Test fun tapOnTrafficOpensItsSheet() = tap("Трафик", StatKind.Traffic)
    @Test fun tapOnPingOpensItsSheet() = tap("Пинг", StatKind.Ping)

    private fun tap(tile: String, kind: StatKind) {
        val selected = mutableStateOf<StatKind?>(null)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("light") {
                val accent = MaterialTheme.colorScheme.primary
                Box(Modifier.fillMaxSize()) {
                    StatsRow(true, 0, Traffic(600.0, 150.0, false, false), accent, 48L) { selected.value = it }
                    selected.value?.let {
                        StatSheet(it, true, data, now - 3_723_000, false, 4280.0, accent,
                            wall = { now }, elapsed = { 300_000L }) { selected.value = null }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithText(tile).performClick()
        compose.mainClock.advanceTimeBy(2000)
        org.junit.Assert.assertEquals(kind, selected.value)
        compose.onNodeWithText(kind.title).assertExists()
    }
}

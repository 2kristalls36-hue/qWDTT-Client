package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.ExperimentalRoborazziApi
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.Sample
import com.wdtt.client.Snapshot
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.LocalSimpleMode
import com.wdtt.client.ui.components.layout.LocalScreenShape
import com.wdtt.client.ui.components.layout.ScreenShape
import com.wdtt.client.ui.theme.ArdttTheme
import com.wdtt.client.ui.theme.LevelLook
import com.wdtt.client.ui.theme.LocalLevelLook
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The time in the row of the main screen and on its sheet: the same clock, the same rolling digits. */
@OptIn(ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class DurationRollTest {
    @get:Rule val compose = createComposeRule()

    private val base = 1_800_000_000_000L
    private val since = base - 709_240L
    private val data = Snapshot((0..100).map { Sample(it * 3000L, it * 6.0, it * 1.5, 40L) }, 0, 0)
    private val open = mutableStateOf(false)

    private fun wall() = base + compose.mainClock.currentTime

    @After fun clean() { homeTimeOverride = null }

    private fun frame() {
        compose.mainClock.advanceTimeByFrame()
        homeTimeOverride = wall()
        compose.waitForIdle()
    }

    private fun show(theme: String, level: PowerLevel, simple: Boolean = false) {
        compose.mainClock.autoAdvance = false
        homeTimeOverride = wall()
        compose.setContent {
            ArdttTheme(theme) {
                CompositionLocalProvider(
                    LocalSimpleMode provides simple,
                    LocalLevelLook provides if (simple) null else LevelLook.of(level, theme == "dark", festive = false),
                    LocalScreenShape provides ScreenShape(bottomCorner = 44.dp),
                ) {
                    val accent = MaterialTheme.colorScheme.primary
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                        StatsRow(true, since, Traffic(600.0, 150.0, false, false), accent, 48L, Modifier.padding(top = 340.dp)) {}
                        if (open.value) StatSheet(
                            StatKind.Time, true, data, since, false, 4280.0,
                            LevelLook.of(level, theme == "dark", festive = false).near, wall = ::wall, elapsed = { 300_000L },
                        ) {}
                    }
                }
            }
        }
    }

    private fun onSheet() = compose.onNodeWithContentDescription("Длительность сеанса:", substring = true)
        .fetchSemanticsNode().config[SemanticsProperties.ContentDescription].first { it.startsWith("Длительность") }.substringAfter(": ")

    private fun inRow(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @Test fun bothChangeAtTheSameMoment() {
        show("dark", PowerLevel.Stable)
        // Opened somewhere between two seconds.
        repeat(23) { frame() }
        open.value = true
        repeat(90) { frame() }
        var shown = onSheet()
        var changes = 0
        var apart = 0
        repeat(260) {
            frame()
            val now = onSheet()
            if (now != shown) { changes++; shown = now }
            if (!inRow(now)) apart++
        }
        assertTrue("$changes", changes in 4..5)
        // A frame at the change itself at most: two windows.
        assertTrue("$apart frames apart", apart <= changes)
        assertEquals(sessionDuration(wall() - since), shown)
    }

    @Test fun wholeSeconds() {
        assertEquals(1000L, toNextSecond(5000))
        assertEquals(240L, toNextSecond(5760))
        // Woken a moment early: not a loop without a pause.
        assertEquals(16L, toNextSecond(5999))
        assertEquals(500L, toNextSecond(-500))
    }

    private fun film(theme: String, level: PowerLevel, simple: Boolean = false) {
        show(theme, level, simple)
        open.value = true
        repeat(120) { frame() }
        val name = "$theme${if (simple) "_simple" else ""}"
        captureScreenRoboImage("build/outputs/roborazzi/duration/$name.png")
        val was = onSheet()
        while (onSheet() == was) frame()
        for (i in 0 until 17 step 3) {
            captureScreenRoboImage("build/outputs/roborazzi/duration/${name}_%02d.png".format(i))
            repeat(3) { frame() }
        }
    }

    @Test fun dark() = film("dark", PowerLevel.Stable)
    @Test fun light() = film("light", PowerLevel.Maximum)
    @Test fun simple() = film("dark", PowerLevel.Stable, simple = true)
}

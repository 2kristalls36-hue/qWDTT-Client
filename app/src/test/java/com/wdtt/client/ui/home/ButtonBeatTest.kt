package com.wdtt.client.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.ui.motion.AppHaptics
import com.wdtt.client.ui.motion.Haptic
import com.wdtt.client.ui.motion.Motor
import com.wdtt.client.ui.motion.beatTimes
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h400dp-xhdpi")
class ButtonBeatTest {
    @get:Rule val compose = createComposeRule()

    @Test fun theSizeFollowsTheStepsOfEveryMotor() {
        for (motor in Motor.entries) {
            fun size(kind: Haptic, ms: Float) = ButtonBeat.at(ButtonBeat.way(kind, motor), ms)
            for (kind in listOf(Haptic.Pulse, Haptic.Connected, Haptic.Disconnected)) {
                val way = ButtonBeat.way(kind, motor)
                assertEquals("$motor $kind $way", way.map { it.first }.sorted().distinct(), way.map { it.first })
                assertEquals(1f, size(kind, 0f), 0.001f)
                assertEquals(1f, size(kind, way.last().first + 1000f), 0f)
                // At rest well before the next beat of the pulse, a second later.
                assertTrue(way.last().first + ButtonBeat.REST_MS < 1000)
            }
            val (rise, first, second) = beatTimes(Haptic.Connected, motor)
            // Grows all through the rise, gives on the first click, locks on the second.
            assertTrue(size(Haptic.Connected, rise.ms * 0.4f) < size(Haptic.Connected, rise.ms * 0.8f))
            assertTrue(size(Haptic.Connected, first.at + 40f) < size(Haptic.Connected, rise.ms.toFloat()))
            assertEquals(1.065f, size(Haptic.Connected, second.at + 40f), 0.001f)
            val steps = beatTimes(Haptic.Disconnected, motor).map { size(Haptic.Disconnected, it.at + 40f) }
            assertEquals(steps.sortedDescending().distinct(), steps)
        }
    }

    @Test fun theButtonGrowsAndComesBack() {
        val played = mutableListOf<Haptic>()
        lateinit var beat: ButtonBeat
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val scope = rememberCoroutineScope()
            beat = androidx.compose.runtime.remember { ButtonBeat(scope) }
            ArdttTheme("dark") {
                Box(Modifier.fillMaxSize(), Alignment.Center) { ConnectButton(TunnelUiState.On, { 0f }, {}, beat = beat) }
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        fun width() = compose.onNodeWithContentDescription("Отключиться").fetchSemanticsNode().boundsInRoot.width
        val rest = width()
        captureScreenRoboImage("build/outputs/roborazzi/beat_rest.png")
        val haptics = AppHaptics(null, { played += it }) { true }
        compose.runOnUiThread { beat.play(haptics, Haptic.Connected, move = true) }
        compose.mainClock.advanceTimeBy(700)
        assertTrue("$rest ${width()}", width() > rest * 1.02f)
        captureScreenRoboImage("build/outputs/roborazzi/beat_connected.png")
        compose.mainClock.advanceTimeBy(1000)
        assertEquals(rest, width(), 0.5f)
        // Without animations it only vibrates.
        compose.runOnUiThread { beat.play(haptics, Haptic.Pulse, move = false) }
        compose.mainClock.advanceTimeBy(100)
        assertEquals(1f, beat.scale, 0f)
        assertEquals(listOf(Haptic.Connected, Haptic.Pulse), played)
    }
}

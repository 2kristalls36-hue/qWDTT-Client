package com.wdtt.client.ui.home

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.Lifecycle
import com.wdtt.client.ui.motion.LocalScreenShown
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.random.Random

/** The source of light sets out from the middle whenever the main screen opens (the owner's wish). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LightOpensTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val shown = mutableStateOf(true)
    private val state = mutableStateOf(TunnelUiState.Off)
    private val wander = LightWander(Random(4))

    private fun start() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("light") {
                CompositionLocalProvider(LocalScreenShown provides shown.value) {
                    ConnectButton(state.value, { 0.5f }, {}, Modifier, null, wander)
                }
            }
        }
        toTheEdge()
    }

    private fun run(ms: Long) { Snapshot.sendApplyNotifications(); compose.mainClock.advanceTimeBy(ms) }

    private fun toTheEdge() {
        var ms = 0
        while (wander.depth < 0.7f) { run(50); ms += 50; assertTrue("it does not go: ${wander.depth}", ms < 20_000) }
    }

    @Test fun theTabIsChosenAgain() {
        start()
        shown.value = false; run(500)
        val left = wander.depth
        run(3000)
        assertEquals("out of view it stands", left, wander.depth, 0f)
        shown.value = true; run(100)
        assertEquals(0f, wander.depth, 0.02f)
        toTheEdge()
    }

    @Test fun theAppIsBroughtBack() {
        start()
        compose.activityRule.scenario.moveToState(Lifecycle.State.CREATED); run(100)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED); run(100)
        assertEquals(0f, wander.depth, 0.02f)
        toTheEdge()
    }

    /** Connecting: out of view the light stands, back in view it goes on round from there, not from the middle. */
    @Test fun whileConnectingItGoesOnFromWhereItWas() {
        start()
        state.value = TunnelUiState.Connecting; run(1500)
        shown.value = false; run(200)
        val at = wander.angle
        run(3000)
        assertEquals("out of view it stands", at, wander.angle, 0f)
        shown.value = true; run(200)
        val gone = EclipseLight.turns(wander.angle - at) * EclipseLight.TAU
        assertTrue("$gone", gone > 0.05f && gone < 0.6f)
        assertTrue("${wander.depth}", wander.depth > 0.7f)
    }
}

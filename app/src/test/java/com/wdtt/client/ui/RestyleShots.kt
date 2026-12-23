package com.wdtt.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.components.layout.ArdttBackdrop
import com.wdtt.client.ui.home.ConnectButton
import com.wdtt.client.ui.home.ConnectWave
import com.wdtt.client.ui.home.ConnectWaveLayer
import com.wdtt.client.ui.home.TunnelUiState
import com.wdtt.client.ui.theme.ArdttTheme
import com.wdtt.client.ui.theme.LevelLook
import com.wdtt.client.ui.theme.LocalLevelLook
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The wave a connection sends over the wallpaper, and the wallpaper lit while the tunnel works. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h740dp-hdpi")
class RestyleShots {
    @get:Rule val compose = createComposeRule()

    private fun connect(theme: String, level: PowerLevel, simple: Boolean = false, shots: Boolean = true): Int {
        val state = mutableStateOf(TunnelUiState.Connecting)
        val before = ConnectWave.count
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(theme) {
                CompositionLocalProvider(
                    LocalSimpleMode provides simple,
                    LocalLevelLook provides LevelLook.of(level, theme == "dark", festive = false),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        ArdttBackdrop(level = level, animate = true, lit = state.value == TunnelUiState.On)
                        ConnectWaveLayer(Modifier.fillMaxSize())
                        Box(Modifier.align(Alignment.TopCenter).padding(top = 90.dp)) {
                            ConnectButton(state = state.value, blend = { level.ordinal / 2f }, stages = null, onClick = {})
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1200)
        fun shot(name: String) {
            if (shots) compose.onRoot().captureRoboImage("build/outputs/roborazzi/wave/${theme}_${level.name}_$name.png")
        }
        shot("0")
        state.value = TunnelUiState.On
        compose.waitForIdle()
        for (i in 1..6) {
            compose.mainClock.advanceTimeBy(if (i == 6) 1500 else 220)
            shot("$i")
        }
        return ConnectWave.count - before
    }

    @Test fun waveDark() { assertEquals(1, connect("dark", PowerLevel.Maximum)) }
    @Test fun waveLight() { assertEquals(1, connect("light", PowerLevel.Balanced)) }
    @Test fun noWaveInTheSimpleMode() { assertEquals(0, connect("light", PowerLevel.Stable, simple = true, shots = false)) }
}

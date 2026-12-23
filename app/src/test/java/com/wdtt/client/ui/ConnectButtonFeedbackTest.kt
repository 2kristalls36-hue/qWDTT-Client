package com.wdtt.client.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.wdtt.client.ui.home.ConnectButton
import com.wdtt.client.ui.home.TunnelUiState
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The connect button shows that it took the tap: «Отключение» until the tunnel stops. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h400dp-xhdpi")
class ConnectButtonFeedbackTest {
    @get:Rule val compose = createComposeRule()

    @Test fun stoppingIsShownUntilTheTunnelStops() {
        val state = mutableStateOf(TunnelUiState.On)
        var taps = 0
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("light") { ConnectButton(state = state.value, blend = { 0.5f }, onClick = { taps++ }) }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithContentDescription("Отключиться").performClick()
        compose.mainClock.advanceTimeBy(500)
        assertEquals(1, taps)
        compose.onNodeWithContentDescription("Отключение").fetchSemanticsNode()
        compose.onNodeWithText("Отключение").fetchSemanticsNode()
        // The tunnel stopped: the button offers to connect again.
        state.value = TunnelUiState.Off
        compose.mainClock.advanceTimeBy(1000)
        compose.onNodeWithContentDescription("Подключиться").fetchSemanticsNode()
    }

    @Test fun aTapOnConnectGoesStraightToConnecting() {
        val state = mutableStateOf(TunnelUiState.Off)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("light") {
                ConnectButton(state = state.value, blend = { 0.5f }, onClick = { state.value = TunnelUiState.Connecting })
            }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithContentDescription("Подключиться").performClick()
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithContentDescription("Подключение").fetchSemanticsNode()
    }
}

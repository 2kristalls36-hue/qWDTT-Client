package com.wdtt.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.lite.StageView
import com.wdtt.client.ui.components.layout.ArdttBackdrop
import com.wdtt.client.ui.home.ConnectButton
import com.wdtt.client.ui.home.LightWander
import com.wdtt.client.ui.home.TunnelUiState
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The word cut through the button, for the owner: not connected, connecting, connected. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w600dp-h600dp-hdpi")
class ThroughFilm {
    @get:Rule val compose = createComposeRule()

    @Test fun film() {
        val every = if (System.getenv("THROUGH_FILM") != null) 1 else 40
        val state = androidx.compose.runtime.mutableStateOf(TunnelUiState.Off)
        val at = androidx.compose.runtime.mutableStateOf<StageView?>(null)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Column {
                for (theme in listOf("dark", "light")) Row {
                    for (level in listOf(PowerLevel.Balanced, PowerLevel.Maximum)) {
                        ArdttTheme(theme) {
                            Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
                                ArdttBackdrop(level = level, animate = false)
                                ConnectButton(
                                    state = state.value, blend = { level.ordinal / 2f }, stages = at.value, onClick = {}, modifier = Modifier,
                                    wander = androidx.compose.runtime.remember { LightWander(kotlin.random.Random(11)) },
                                )
                            }
                        }
                    }
                }
            }
        }
        val dir = java.io.File("build/outputs/roborazzi/through").apply { deleteRecursively(); mkdirs() }
        for (i in 0 until 640) {
            if (i in 250..375 && (i - 250) % 18 == 0) {
                state.value = TunnelUiState.Connecting
                at.value = StageView((i - 250) / 18, 7, "Подключение", false)
            }
            if (i == 376) { state.value = TunnelUiState.On; at.value = null }
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(40)
            // A failed stage at the end: the light stands, the word stays legible.
            if (i == 620) { state.value = TunnelUiState.Off; at.value = StageView(3, 7, "Подключение", true) }
            if (i % every == 0 || i == 639) compose.onRoot().captureRoboImage(java.io.File(dir, "%04d.png".format(i)))
        }
    }

    /** A stage that takes too long: the light goes on round, fills and goes dark, until connected. */
    @Test fun rounds() {
        val every = if (System.getenv("ROUNDS_FILM") != null) 1 else 60
        val state = androidx.compose.runtime.mutableStateOf(TunnelUiState.Off)
        val at = androidx.compose.runtime.mutableStateOf<StageView?>(null)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Row {
                for (theme in listOf("dark", "light")) ArdttTheme(theme) {
                    Box(Modifier.size(300.dp), contentAlignment = Alignment.Center) {
                        val level = if (theme == "dark") PowerLevel.Maximum else PowerLevel.Balanced
                        ArdttBackdrop(level = level, animate = false)
                        ConnectButton(
                            state = state.value, blend = { level.ordinal / 2f }, stages = at.value, onClick = {}, modifier = Modifier,
                            wander = androidx.compose.runtime.remember { LightWander(kotlin.random.Random(11)) },
                        )
                    }
                }
            }
        }
        val dir = java.io.File("build/outputs/roborazzi/rounds").apply { deleteRecursively(); mkdirs() }
        for (i in 0 until 400) {
            when (i) {
                15 -> { state.value = TunnelUiState.Connecting; at.value = StageView(0, 6, "Подключение", false) }
                35 -> at.value = StageView(1, 6, "Подключение", false)
                55 -> at.value = StageView(2, 6, "Подключение", false)
                365 -> { state.value = TunnelUiState.On; at.value = null }
            }
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(40)
            if (i % every == 0) compose.onRoot().captureRoboImage(java.io.File(dir, "%04d.png".format(i)))
        }
    }
}

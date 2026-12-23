package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.*
import com.wdtt.client.lite.SubscriptionTone
import com.wdtt.client.ui.home.ProfileChip
import com.wdtt.client.ui.home.StatusWords
import com.wdtt.client.ui.home.TrustedNetworkRow
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.home.ConnectButton
import com.wdtt.client.ui.home.PowerCard
import com.wdtt.client.ui.home.TunnelUiState
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the home screen parts to PNG (build/outputs/roborazzi) for visual review. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xxhdpi")
class HomeScreenshots {
    @get:Rule val compose = createComposeRule()

    @Test fun stageAndTouchTargets() {
        compose.mainClock.autoAdvance = false
        var opened = false
        var removed = false
        val connected = androidx.compose.runtime.mutableStateOf(false)
        compose.setContent {
            ArdttTheme(themeMode = "dark") {
                Column(Modifier.background(MaterialTheme.colorScheme.background)) {
                    ProfileChip("Дом", "30 дней", SubscriptionTone.Normal, 25L) { opened = true }
                    StatusWords(
                        if (connected.value) "Подключено" else "Подключение", if (connected.value) null else "4 из 6", Color.White,
                    ) { androidx.compose.foundation.layout.Box(it.background(Color.Green)) }
                    TrustedNetworkRow("Home", true) { removed = true }
                }
            }
        }
        compose.mainClock.advanceTimeBy(800)
        val polite = SemanticsMatcher.expectValue(SemanticsProperties.LiveRegion, LiveRegionMode.Polite)
        compose.onNode(polite).assertContentDescriptionEquals("Подключение, 4 из 6")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/stage_and_targets.png")
        compose.onNodeWithText("Дом").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        compose.onNodeWithContentDescription("Удалить сеть «Home»")
            .assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp).performClick()
        compose.runOnIdle {
            org.junit.Assert.assertTrue(opened && removed)
            connected.value = true
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        }
        compose.mainClock.advanceTimeBy(800)
        compose.onNode(polite).assertContentDescriptionEquals("Подключено")
    }

    private fun shot(name: String, theme: String, state: TunnelUiState, level: PowerLevel) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(themeMode = theme) {
                Column(
                    Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.background).padding(16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    ConnectButton(state = state, blend = { level.ordinal / 2f }, onClick = {})
                    PowerCard(level = level, locked = state != TunnelUiState.Off, onLevelChange = {})
                }
            }
        }
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/$name.png")
    }

    @Test fun offBalancedLight() = shot("off_balanced_light", "light", TunnelUiState.Off, PowerLevel.Balanced)
    @Test fun onStableLight() = shot("on_stable_light", "light", TunnelUiState.On, PowerLevel.Stable)
    @Test fun onMaxLight() = shot("on_max_light", "light", TunnelUiState.On, PowerLevel.Maximum)
    @Test fun offMaxLight() = shot("off_max_light", "light", TunnelUiState.Off, PowerLevel.Maximum)
    @Test fun pausedMaxLight() = shot("paused_max_light", "light", TunnelUiState.Paused, PowerLevel.Maximum)
    @Test fun connectingMaxLight() = shot("connecting_max_light", "light", TunnelUiState.Connecting, PowerLevel.Maximum)
    @Test fun offMaxDark() = shot("off_max_dark", "dark", TunnelUiState.Off, PowerLevel.Maximum)
    @Test fun onMaxDark() = shot("on_max_dark", "dark", TunnelUiState.On, PowerLevel.Maximum)
    @Test fun connectingBalancedDark() = shot("connecting_balanced_dark", "dark", TunnelUiState.Connecting, PowerLevel.Balanced)
}

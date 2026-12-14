package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.components.control.ArdttChoice
import com.wdtt.client.ui.components.control.LiteSwitch
import com.wdtt.client.ui.components.control.LocalLevelAccent
import com.wdtt.client.ui.components.control.SettingsChoices
import com.wdtt.client.ui.components.surface.GlassBackdrop
import com.wdtt.client.ui.components.surface.LocalGlassBackdrop
import com.wdtt.client.ui.home.switchAccent
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Settings switches and the segment lens in each power level's accent. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h560dp-xxhdpi")
class SwitchAccentShots {
    @get:Rule val compose = createComposeRule()

    private fun shot(theme: String) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(themeMode = theme) {
                CompositionLocalProvider(
                    LocalGlassBackdrop provides GlassBackdrop(rememberGraphicsLayer()),
                    LocalSimpleMode provides false,
                ) {
                    Column(
                        Modifier.background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        PowerLevel.entries.forEach { level ->
                            CompositionLocalProvider(LocalLevelAccent provides switchAccent(level, festive = false)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(level.name, Modifier.width(80.dp), color = MaterialTheme.colorScheme.onSurface)
                                    LiteSwitch(true, {})
                                    LiteSwitch(false, {})
                                }
                                val labels = listOf("Светлая", "Системная", "Тёмная")
                                androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth().testTag("c$level")) {
                                    SettingsChoices(labels.map { ArdttChoice(it, it) }, labels[1], {})
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.onNodeWithTag("c${PowerLevel.Maximum}").performTouchInput {
            down(center)
            moveTo(Offset(width * 0.6f, centerY))
        }
        compose.mainClock.advanceTimeBy(600)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/switch_accent_$theme.png")
    }

    @Test fun light() = shot("light")
    @Test fun dark() = shot("dark")
}

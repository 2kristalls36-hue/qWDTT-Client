package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.home.SupportCard
import com.wdtt.client.ui.theme.ArdttTheme
import com.wdtt.client.ui.theme.LevelLook
import com.wdtt.client.ui.theme.LocalLevelLook
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The support card at a phone's width: cup and text stand together in the middle. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h340dp-420dpi")
class SupportCardShot {
    @get:Rule val compose = createComposeRule()

    private fun shot(theme: String, simple: Boolean = false) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(themeMode = theme) {
                // The light under the button stays inside the card.
                CompositionLocalProvider(
                    LocalSimpleMode provides simple,
                    LocalLevelLook provides if (simple) null else LevelLook.of(PowerLevel.Stable, theme == "dark", festive = false),
                ) {
                    Box(Modifier.background(MaterialTheme.colorScheme.background).padding(16.dp)) { SupportCard() }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/support_card_$theme${if (simple) "_simple" else ""}.png")
    }

    @Test fun dark() = shot("dark")
    @Test fun light() = shot("light")
    @Test fun simple() = shot("dark", simple = true)
}

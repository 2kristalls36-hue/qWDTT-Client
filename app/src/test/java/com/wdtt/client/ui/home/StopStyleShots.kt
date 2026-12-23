package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.components.surface.GlassBackdrop
import com.wdtt.client.ui.components.surface.LocalGlassBackdrop
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1080dp-h640dp-xhdpi")
class StopStyleShots {
    @get:Rule val compose = createComposeRule()

    @Test fun light() = shot("light")
    @Test fun dark() = shot("dark")

    private fun shot(theme: String) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(themeMode = theme) {
                CompositionLocalProvider(LocalGlassBackdrop provides GlassBackdrop(rememberGraphicsLayer())) {
                    val colors = MaterialTheme.colorScheme
                    val surface = com.wdtt.client.ui.theme.liteCardColor()
                    val panel = neonPanel()
                    val stable = levelColors(PowerLevel.Stable).accent
                    val balanced = levelColors(PowerLevel.Balanced).accent
                    val neon = levelColors(PowerLevel.Maximum).neon
                    Row(Modifier.fillMaxWidth().background(colors.background).padding(16.dp)) {
                        for (position in listOf(0f, 0.5f, 1f)) {
                            val max = position == 1f
                            GlassSlider(
                                modifier = Modifier.weight(1f)
                                    .background(if (max) panel.panel else surface)
                                    .padding(horizontal = 12.dp),
                                fraction = { position },
                                held = true,
                                trackColor = (if (max) panel.track else com.wdtt.client.ui.theme.liteInsetColor()).let { c -> { c } },
                                surface = surface,
                                panel = panel.panel,
                                stable = stable,
                                balanced = balanced,
                                neon = neon,
                            )
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(800)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/stopstyle/below_$theme.png")
    }
}

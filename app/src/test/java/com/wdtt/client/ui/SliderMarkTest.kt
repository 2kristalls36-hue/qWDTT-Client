package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.components.surface.GlassBackdrop
import com.wdtt.client.ui.components.surface.LocalGlassBackdrop
import com.wdtt.client.ui.home.GlassSlider
import com.wdtt.client.ui.home.SliderInset
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.roundToInt

/** The level mark under the glass lens: in the level colour, and only once. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h300dp-xxhdpi")
class SliderMarkTest {
    @get:Rule val compose = createComposeRule()

    private val levels = listOf(Color(0xFF1565C0), Color(0xFF1FA045), Color(0xFFB026FF))

    private fun far(a: Color, b: Color) = maxOf(abs(a.red - b.red), abs(a.green - b.green), abs(a.blue - b.blue))

    private fun check(stop: Int) {
        val px = 3f
        compose.setContent {
            ArdttTheme(themeMode = "light") {
                CompositionLocalProvider(LocalGlassBackdrop provides GlassBackdrop(rememberGraphicsLayer())) {
                    val card = Color(0xFFE3EAF4)
                    Box(Modifier.background(card).testTag("slider")) {
                        GlassSlider(
                            Modifier.fillMaxWidth().height(64.dp), { stop / 2f }, held = true, trackColor = { card },
                            surface = card, panel = card, stable = levels[0], balanced = levels[1], neon = listOf(levels[2], levels[0], levels[1]),
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
        val file = "build/outputs/roborazzi/slider_mark_$stop.png"
        compose.onNodeWithTag("slider").captureRoboImage(file)
        val map = android.graphics.BitmapFactory.decodeFile(file)
        fun at(x: Int, y: Int) = Color(map.getPixel(x, y))
        val inset = SliderInset.value * px
        val x = (inset + (map.width - 2 * inset) * stop / 2f).roundToInt()
        val cy = map.height / 2
        // Below the mark, down to the rim and past it: the same as a little to the side.
        val below = (19 * px).roundToInt()..(27 * px).roundToInt()
        val worst = below.maxOf { y -> far(at(x, cy + y), at(x + (4 * px).roundToInt(), cy + y)) }
        assertTrue("the mark shows again below, off by $worst", worst < 0.03f)
        val mark = at(x, cy + (14 * px).roundToInt())
        assertTrue("mark of level $stop is $mark", far(mark, levels[stop]) < 0.03f)
    }

    @Test fun stable() = check(0)
    @Test fun balanced() = check(1)
    @Test fun maximum() = check(2)
}

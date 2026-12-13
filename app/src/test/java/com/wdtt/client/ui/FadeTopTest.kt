package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.components.layout.GlassHeaderPage
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import javax.imageio.ImageIO

/**
 * Scrolled, the page fades out under the top edge (only that strip goes through a layer):
 * at the very top the page is gone, a little lower it is whole, and the rest of the page
 * is drawn as it is, with no seam where the strip ends.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h760dp-xhdpi")
class FadeTopTest {
    @get:Rule val compose = createComposeRule()

    @Test fun pageIsWholeFromEdgeToEdge() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("light") {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    GlassHeaderPage(title = "Обход", scrolled = true, backdrop = null) {
                        Box(Modifier.fillMaxSize().background(Color.Red))
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        val path = "build/outputs/roborazzi/fade_top.png"
        compose.onRoot().captureRoboImage(path)
        val img = ImageIO.read(File(path))
        val px = img.width / 400f // xhdpi: 2 px per dp
        fun redness(xDp: Float, yDp: Float): Float {
            val c = img.getRGB((xDp * px).toInt(), (yDp * px).toInt())
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            // White page under it: red shows as how much green is gone.
            return (r - g) / 255f
        }
        // Left of the header plate (it starts 10 dp in): no fade at the top or at the bottom.
        for (y in listOf(0.5f, 7f, 16f, 500f, 740f, 759f)) {
            val red = redness(2f, y)
            assertTrue("y=$y red=$red", red > 0.97f)
        }
    }
}

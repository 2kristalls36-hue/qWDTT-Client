package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.home.ABOUT_NEON_TAG
import com.wdtt.client.ui.home.AboutDialog
import com.wdtt.client.ui.home.AboutHeader
import com.wdtt.client.ui.theme.ArdttTheme
import com.wdtt.client.ui.theme.NeonLines
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * The head of «О приложении»: a film of it for review (build/outputs/about, 30 frames a
 * second, 16 seconds at the real speed) and the flight of its lines.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h400dp-420dpi")
class AboutFilm {
    @get:Rule val compose = createComposeRule()

    @Test fun film() {
        val dir = File("build/outputs/about").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme("dark") { Box(Modifier.width(363.dp)) { AboutHeader() } } }
        for (i in 0 until 480) {
            compose.mainClock.advanceTimeBy(if (i % 3 == 0) 32 else 34, ignoreFrameDuration = true)
            compose.onNodeWithTag(ABOUT_NEON_TAG).captureRoboImage(File(dir, "f_%04d.png".format(i)).path)
        }
    }

    private fun card(name: String, theme: String, simple: Boolean = false) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(theme) {
                CompositionLocalProvider(LocalSimpleMode provides simple) { AboutDialog(onDismiss = {}, onWhatsNew = {}) }
            }
        }
        compose.mainClock.advanceTimeBy(2_500)
        compose.onNode(isDialog()).captureRoboImage("build/outputs/roborazzi/about_$name.png")
    }

    @Test @Config(qualifiers = "w411dp-h800dp-420dpi") fun dark() = card("dark", "dark")

    @Test @Config(qualifiers = "w411dp-h800dp-420dpi") fun light() = card("light", "light")

    @Test @Config(qualifiers = "w411dp-h800dp-420dpi") fun simple() = card("simple", "dark", simple = true)

    @Test @Config(qualifiers = "w320dp-h640dp-xhdpi", fontScale = 1.3f) fun small() = card("small", "dark")

    @Test fun theLinesStayInsideTheHead() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(Modifier.width(363.dp).height(240.dp).background(Color.White).testTag("card")) { AboutHeader() }
        }
        val file = File("build/outputs/roborazzi/about_edge.png")
        repeat(24) { n ->
            compose.mainClock.advanceTimeBy(1_500)
            compose.onNodeWithTag("card").captureRoboImage(file.path)
            val shot = android.graphics.BitmapFactory.decodeFile(file.path)
            val from = shot.height * 166 / 240
            for (y in from until shot.height) for (x in 0 until shot.width) {
                assertEquals("a line on the card at $x,$y, shot $n", android.graphics.Color.WHITE, shot.getPixel(x, y))
            }
        }
    }

    @Test fun theLinesFlyOverTheWholeHeadWithoutJumps() {
        val lines = NeonLines()
        val low = FloatArray(3) { 1f }
        val high = FloatArray(3)
        for (n in 0 until 720) {
            val t = n / 720f
            var seen = 0
            for (i in 0..17) for (k in 0..20) {
                val u = i / 17f; val s = k / 20f
                val y = lines.height(u, s, t, 1f)
                if (y in 0f..1f) seen++
                // One step here is 150 ms.
                assertTrue("line $i jumps", abs(lines.height(u, s, t + 1f / 720f, 1f) - y) < 0.03f)
                val part = when (k) { 1 -> 0; 10 -> 1; 19 -> 2; else -> continue }
                low[part] = minOf(low[part], y); high[part] = maxOf(high[part], y)
            }
            assertTrue("at $t the head is almost empty: $seen", seen > 18 * 21 / 2)
        }
        // Left, middle and right: nowhere are the lines pinned.
        for (p in 0..2) assertTrue("part $p: ${low[p]}..${high[p]}", low[p] < 0.2f && high[p] > 0.8f)
        // The end of the loop is its beginning.
        assertEquals(lines.height(0.4f, 0.6f, 0f, 1f), lines.height(0.4f, 0.6f, 1f, 1f), 1e-4f)
    }
}

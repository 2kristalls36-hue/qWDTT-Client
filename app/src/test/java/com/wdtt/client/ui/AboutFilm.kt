package com.wdtt.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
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
 * second, 12 seconds at the real speed) and the bounds of its living lines.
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
        for (i in 0 until 300) {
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

    @Test fun theLinesStayInTheHeadAndMoveWithoutJumps() {
        val lines = NeonLines()
        for (n in 0 until 720) for (i in 0..17) for (k in 0..20) {
            val u = i / 17f; val s = k / 20f; val t = n / 720f
            val y = lines.height(u, s, t, 1f)
            // Only the free ends may pass over the edge; the middle stays under the words.
            assertTrue("line $i at $s goes below the head: $y", y < 1.02f)
            if (k in 4..13) assertTrue("line $i at $s is on the words: $y", y > 0.62f)
            // One step here is 50 ms.
            assertTrue("line $i jumps", abs(lines.height(u, s, t + 1f / 720f, 1f) - y) < 0.012f)
        }
        // The end of the loop is its beginning.
        assertEquals(lines.height(0.4f, 0.6f, 0f, 1f), lines.height(0.4f, 0.6f, 1f, 1f), 1e-4f)
    }
}

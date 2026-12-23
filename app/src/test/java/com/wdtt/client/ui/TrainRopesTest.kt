package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.components.layout.ArdttNavItem
import com.wdtt.client.ui.components.layout.ArdttNavigationBar
import com.wdtt.client.ui.components.surface.GlassBackdrop
import com.wdtt.client.ui.components.surface.LocalGlassBackdrop
import com.wdtt.client.ui.components.surface.glassBackdropSource
import com.wdtt.client.ui.festive.FestiveState
import com.wdtt.client.ui.festive.LocalFestive
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The ropes of Santa's train go on from tab to tab: each tab draws its own part of the train,
 * and where two tabs meet the ropes had a gap (all but those under the droplet).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h120dp-420dpi")
class TrainRopesTest {
    @get:Rule val compose = createComposeRule()

    @Test fun ropesGoOnAcrossTheTabs() {
        compose.mainClock.autoAdvance = false
        val pad = FloatArray(1)
        compose.setContent {
            ArdttTheme(themeMode = "light") {
                val glass = GlassBackdrop(androidx.compose.ui.graphics.rememberGraphicsLayer()).also { it.transparency = 0.9f }
                pad[0] = androidx.compose.ui.platform.LocalDensity.current.density
                CompositionLocalProvider(
                    LocalGlassBackdrop provides glass,
                    LocalFestive provides FestiveState(true, 2027, PowerLevel.Balanced, true, { 0f }, { false }),
                ) {
                    Box {
                        Box(Modifier.matchParentSize().glassBackdropSource(glass).background(MaterialTheme.colorScheme.background))
                        ArdttNavigationBar(
                            items = listOf("tunnel", "profiles", "apps", "settings").map { ArdttNavItem(it, it, Icons.Outlined.Settings) },
                            // The droplet over the trailer: the ropes from the sleigh on are outside it.
                            selectedRoute = "tunnel", onSelect = {}, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1500)
        val file = File("build/outputs/roborazzi/train_ropes.png")
        compose.onRoot().captureRoboImage(file)
        val image = javax.imageio.ImageIO.read(file)
        fun dark(x: Int, y: Int): Boolean {
            val c = image.getRGB(x, y)
            return 0.299 * (c shr 16 and 255) + 0.587 * (c shr 8 and 255) + 0.114 * (c and 255) < 150
        }
        // How many ropes a column goes through, from the top of the bar to below them.
        fun ropes(x: Int): Int {
            var n = 0
            var on = false
            for (y in image.height / 5 until image.height * 7 / 10) {
                val d = dark(x, y)
                if (d && !on) n++
                on = d
            }
            return n
        }
        // The gap between two figures where tabs meet: the sleigh and the first reindeer (the
        // reins and a trace), the two reindeer (a trace).
        for ((between, least) in listOf(2 to 2, 3 to 1)) {
            val at = image.width * between / 4
            val far = (12 * pad[0]).toInt()
            val seen = (at - far..at + far).map { ropes(it) }
            println("tabs ${between - 1} and $between meet at $at: ropes column by column $seen")
            assertTrue("a rope is cut where tabs ${between - 1} and $between meet: $seen", seen.all { it >= least })
        }
    }
}

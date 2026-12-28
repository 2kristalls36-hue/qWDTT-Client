package com.wdtt.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.home.GuidePlayer
import com.wdtt.client.ui.home.UserGuide
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** With animations at half their time in the system the films of the training still leave the time to read. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h804dp-xhdpi")
class GuideSpeedTest {
    private var scale = 1f
    @get:Rule val compose = createComposeRule(object : MotionDurationScale { override val scaleFactor get() = scale })

    @Test fun theSameAtAnySpeedOfAnimations() {
        var run by mutableIntStateOf(0)
        var shown by mutableStateOf(true)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("dark") { Box(Modifier.width(393.dp)) { if (shown) key(run) { GuidePlayer(UserGuide.Profiles.film, still = false) } } }
        }
        fun look(name: String): java.awt.image.BufferedImage {
            compose.mainClock.advanceTimeBy(8_000)
            val file = File("build/outputs/roborazzi/guide_speed_$name.png")
            com.github.takahirom.roborazzi.captureScreenRoboImage(file.path)
            return javax.imageio.ImageIO.read(file)
        }
        val usual = look("usual")
        fun change(what: () -> Unit) { compose.runOnUiThread(what); androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications(); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
        change { shown = false }; compose.mainClock.advanceTimeBy(100)
        change { scale = 0.5f; run++; shown = true }
        // The same moment of the run: the frame that brings the player in comes first, as before.
        val fast = look("fast")
        // The line on top tells how far the film has gone: its bright part.
        fun gone(image: java.awt.image.BufferedImage) = (0 until image.width).count { image.getRGB(it, 4) and 0xFF > 200 }
        println("${gone(usual)} ${gone(fast)}")
        assertTrue(gone(usual) > 40)
        assertTrue("${gone(usual)} ${gone(fast)}", kotlin.math.abs(gone(usual) - gone(fast)) <= 3)
    }
}

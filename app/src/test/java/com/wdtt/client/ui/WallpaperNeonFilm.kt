package com.wdtt.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.components.layout.ArdttBackdrop
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * A film of the bright wallpaper (Максимальный) for review: the neon through the dots the
 * two lights open (build/outputs/wallpaperneon, a frame every 0.4 s, 24 s).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
class WallpaperNeonFilm {
    @get:Rule val compose = createComposeRule()

    @Test fun film() {
        val dir = File("build/outputs/wallpaperneon").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("dark") {
                Box(Modifier.fillMaxSize()) { ArdttBackdrop(bright = mutableFloatStateOf(1f)) }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        for (i in 0 until 60) {
            compose.mainClock.advanceTimeBy(400)
            compose.onRoot().captureRoboImage(File(dir, "f_%03d.png".format(i)).path)
        }
    }
}

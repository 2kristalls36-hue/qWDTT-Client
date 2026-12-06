package com.wdtt.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.theme.NEON_FLOW_MS
import com.wdtt.client.ui.theme.drawFlowingNeon
import com.wdtt.client.ui.theme.Brand
import com.wdtt.client.ui.theme.BrandWordmark
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * A film of the flowing neon behind the logo in «О приложении» for review
 * (build/outputs/aboutneon, 10 frames a second, one whole turn at its real speed).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h200dp-xhdpi")
class AboutNeonFilm {
    @get:Rule val compose = createComposeRule()

    @Test fun film() {
        val dir = File("build/outputs/aboutneon").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        var t by mutableFloatStateOf(0f)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            Box(
                Modifier.size(360.dp, 148.dp).drawBehind { drawFlowingNeon(t) },
                contentAlignment = Alignment.Center,
            ) {
                BrandWordmark(
                    Modifier
                        .size(width = (64f * Brand.LOGO_WIDTH / Brand.LOGO_HEIGHT).dp, height = 64.dp)
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(Brand.White, blendMode = BlendMode.SrcIn)
                        },
                )
            }
        }
        val frames = NEON_FLOW_MS / 100
        for (i in 0 until frames) {
            t = i / frames.toFloat()
            compose.mainClock.advanceTimeByFrame()
            compose.onRoot().captureRoboImage(File(dir, "f_%04d.png".format(i)).path)
        }
    }
}

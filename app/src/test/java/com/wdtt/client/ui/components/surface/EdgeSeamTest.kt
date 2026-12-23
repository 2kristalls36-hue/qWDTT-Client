package com.wdtt.client.ui.components.surface

import android.graphics.Bitmap
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.theme.LevelLook
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * The light from behind an edge is put together from several rectangles. With corners of a
 * fractional number of pixels no thin lines may show between them.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class EdgeSeamTest {
    private val dp = 2.625f
    private val margin = 130
    private val w = 700
    private val h = 190
    private val look = LevelLook.of(PowerLevel.Stable, dark = true, festive = false).copy(near = Color.White, left = Color.White, right = Color.White)

    private fun picture(draw: DrawScope.() -> Unit): Bitmap =
        Bitmap.createBitmap(w + 2 * margin, h + 2 * margin, Bitmap.Config.ARGB_8888).also { b ->
            b.eraseColor(android.graphics.Color.BLACK)
            CanvasDrawScope().draw(Density(dp), LayoutDirection.Ltr, Canvas(b.asImageBitmap()), Size(w.toFloat(), h.toFloat())) {
                translate(margin.toFloat(), margin.toFloat()) { draw() }
            }
        }

    /** The most a pixel outside the box stands out from both its neighbours, across or along. */
    private fun line(b: Bitmap): String {
        var worst = 0
        var where = ""
        fun at(x: Int, y: Int) = b.getPixel(x, y) and 0xFF
        for (y in 1 until b.height - 1) for (x in 1 until b.width - 1) {
            if (x in margin - 3..margin + w + 2 && y in margin - 3..margin + h + 2) continue
            val here = at(x, y)
            for ((p, q) in listOf(at(x - 1, y) to at(x + 1, y), at(x, y - 1) to at(x, y + 1))) {
                val out = if (here > maxOf(p, q)) here - maxOf(p, q) else minOf(p, q) - here
                if (out > worst) { worst = out; where = "$out at ${x - margin}, ${y - margin}" }
            }
        }
        return if (worst > 4) where else ""
    }

    @Test fun underAButton() {
        for (radius in listOf(14f, 20.3f, 23.7f, 28f)) for (reach in listOf(15f, 40f)) {
            val light = EdgeLight.Under(Size(w.toFloat(), h.toFloat()), radius * dp, reach * dp, look, 0.85f)
            val seam = line(picture { with(light) { draw() } })
            assertTrue("$radius, $reach: $seam", seam.isEmpty())
        }
    }

    @Test fun besideACard() {
        for (radius in listOf(14f, 20.3f, 23.7f, 28f)) {
            val light = EdgeLight.Crescent(Size(w.toFloat(), h.toFloat()), radius * dp, 40 * dp, 120 * dp, 1.5f * dp, look, 0.95f)
            val seam = line(picture { with(light) { draw() } })
            assertTrue("$radius: $seam", seam.isEmpty())
        }
    }

    @Test fun overASheet() {
        for (radius in listOf(20.3f, 28f, 43.8f)) {
            val light = EdgeLight.Dawn(w.toFloat(), radius * dp, dp, look)
            val seam = line(picture { with(light) { draw(0f, 1f) } })
            assertTrue("$radius: $seam", seam.isEmpty())
        }
    }
}

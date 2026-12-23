package com.wdtt.client.ui.components.surface

import android.graphics.Bitmap
import android.graphics.Canvas
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.theme.LevelLook
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** The light over a sheet goes round its corners: cut off level with the edge, it left a step there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class DawnCornerTest {
    private val dp = 3f
    private val w = 1233
    private val top = 300

    private fun light(level: PowerLevel, radius: Float): Bitmap =
        Bitmap.createBitmap(w, 600, Bitmap.Config.ARGB_8888).also {
            it.eraseColor(android.graphics.Color.BLACK)
            EdgeLight.Dawn(w.toFloat(), radius, dp, LevelLook.of(level, dark = true, festive = false)).draw(Canvas(it), top.toFloat(), 1f)
        }

    private fun Bitmap.sum(x: Int, y: Int): Int = getPixel(x, y).let { (it shr 16 and 255) + (it shr 8 and 255) + (it and 255) }

    /** The greatest step between the rows just over the edge of the sheet and just under it, beside the corner. */
    private fun step(b: Bitmap, r: Int): Int {
        // Outside the sheet only: five pixels under the top the corner is this far away.
        val free = (r - kotlin.math.sqrt((r * r - (r - 5) * (r - 5)).toDouble())).toInt() - 3
        return (0 until free).maxOf { x -> maxOf(abs(b.sum(x, top - 2) - b.sum(x, top + 1)), abs(b.sum(w - 1 - x, top - 2) - b.sum(w - 1 - x, top + 1))) }
    }

    @Test fun noStepBesideTheCorner() {
        for (level in PowerLevel.entries) for (corner in listOf(28, 44, 56)) {
            val r = (corner * dp).toInt()
            val b = light(level, r.toFloat())
            assertTrue("$level, $corner dp: ${step(b, r)}", step(b, r) <= 9)
        }
    }

    @Test fun noSeamWhereTheCornerBegins() {
        for (level in PowerLevel.entries) for (corner in listOf(28, 44, 56)) {
            val r = (corner * dp).toInt()
            val b = light(level, r.toFloat())
            for (up in 2..200 step 6) for (x in listOf(r, w - r)) {
                val d = abs(b.sum(x - 2, top - up) - b.sum(x + 1, top - up))
                assertTrue("$level, $corner dp, $up px up: $d", d <= 12)
            }
        }
    }

    /** Along the corner the light only dies away, and at the side of the sheet nothing is left. */
    @Test fun itDiesAwayRoundTheCorner() {
        val r = (44 * dp).toInt()
        for (level in PowerLevel.entries) {
            val b = light(level, r.toFloat())
            var before = 3 * 255
            for (step in 0..20) {
                val a = Math.toRadians(270.0 - 4.5 * step)
                val x = (r + (r + 3) * cos(a)).toInt().coerceAtLeast(0)
                val y = (top + r + (r + 3) * sin(a)).toInt()
                val here = b.sum(x, y)
                assertTrue("$level at $step: $here after $before", here <= before + 6)
                before = here
            }
            assertEquals(0, before)
        }
    }
}

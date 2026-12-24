package com.wdtt.client.ui.theme

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** After this long the lines come back to where they started, ms. */
internal const val NEON_LINES_MS = 108_000

/**
 * The bundle of thin neon lines from the banner (docs/brand/readme-banner-dark.svg) on its
 * night ground, alive: the bundle flies over the whole picture, behind the logo too, opens and
 * gathers, and the colours drift along the lines. Standing still they are the lines of the banner.
 */
internal class NeonLines {
    private val path = Path()

    /**
     * The height (0..1 of the area) of line [u] (0 the dimmest, 1 the brightest) where [s] (0..1)
     * of it has passed. Nothing is pinned: the bundle climbs and dives, leans to either side,
     * waves run along it both ways, and it turns over like a ribbon. The turns are whole numbers
     * with no common measure, so a flight repeats only after the whole loop.
     */
    fun height(u: Float, s: Float, t: Float, sway: Float): Float {
        val still = banner(u, s)
        if (sway == 0f) return still
        val x = along(s)
        val v = u - 0.5f
        val lag = 0.10f * v
        val flight = 0.52f + 0.19f * wave(3f * t + 0.05f) + 0.09f * wave(5f * t + 0.3f)
        val lean = (x - 0.5f) * (0.42f * wave(2f * t + 0.15f) + 0.30f * wave(5f * t + 0.6f))
        val run = 0.12f * wave(0.75f * x - 4f * t + 0.1f + lag) + 0.055f * wave(1.5f * x + 7f * t + 0.4f + 2f * lag)
        val fan = v * (0.08f + 0.34f * wave(0.55f * x - 3f * t + 0.2f) + 0.18f * wave(1.2f * x + 4f * t))
        return still + sway * (flight + lean + run + fan - still)
    }

    fun DrawScope.draw(t: Float, sway: Float) {
        drawRect(Brand.Night)
        val (violet, blue, pink) = Brand.IconNeon
        val span = 2f * size.width
        val shift = 2f * t * span * sway
        val brush = Brush.linearGradient(
            0f to violet, 0.26f to blue, 0.5f to pink, 0.76f to blue, 1f to violet,
            start = Offset(shift, 0f),
            end = Offset(shift + span, 0f),
            tileMode = TileMode.Repeated,
        )
        val stroke = Stroke(1.dp.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Round)
        for (i in 0 until LINES) {
            val u = i / (LINES - 1f)
            path.rewind()
            for (k in 0..STEPS) {
                val s = k / STEPS.toFloat()
                val x = along(s) * size.width
                val y = height(u, s, t, sway) * size.height
                if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            drawPath(path, brush, alpha = 0.16f + 0.5f * u, style = stroke)
        }
    }

    companion object {
        const val LINES = 18
        private const val STEPS = 56

        private fun wave(turns: Float) = sin(2.0 * PI * turns).toFloat()

        private fun bezier(a: Float, b: Float, c: Float, d: Float, s: Float): Float {
            val r = 1f - s
            return r * r * r * a + 3f * r * r * s * b + 3f * r * s * s * c + s * s * s * d
        }

        private fun along(s: Float) = bezier(0f, 360f / 1280f, 735f / 1280f, 1f, s)

        /** The curves of the banner: the upper line, the lower one and those between them. */
        private fun banner(u: Float, s: Float) = bezier(
            325f + 51f * u, 210f + 153f * u, 620f - 187f * u, 78f + 238f * u, s,
        ) / 420f
    }
}

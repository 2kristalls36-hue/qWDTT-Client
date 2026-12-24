package com.wdtt.client.ui.theme

import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Matrix
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.asin

/** Tube width of the cane and the width of the edge round it, logo units. */
private const val TUBE = 2.15f
private const val EDGE = 0.34f
/** From one red stripe to the next along the tube, and how much of that is red. */
private const val STRIPE_PERIOD = 3.7f
private const val STRIPE_SHARE = 0.54f
/** How far a stripe runs along the tube while it goes round to the edge. */
private const val STRIPE_SLANT = 0.55f
/** The year is about as wide as «qWDTT» and starts under the tail of its «q». */
private const val YEAR_WIDTH = 35f
private const val YEAR_CENTRE = 54.2f
private const val YEAR_TOP = 68.3f
private const val YEAR_SQUASH = 0.86f

/**
 * The New Year form of the logo, laid over [BrandWordmark] drawn without «Client» (same
 * box). «Client» is a candy cane bent into the word: red stripes wind round a white tube
 * without a break, and where the script crosses itself one tube lies over the other. The
 * year stands under «qWDTT», about as wide, in red caramel.
 */
@Composable
fun BrandCandyCane(year: Int, modifier: Modifier = Modifier) {
    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val cane = remember(light) { CandyCane(light) }
    val digits = remember(year) { caneYear(year) }
    Canvas(modifier) {
        val k = size.width / Brand.LOGO_WIDTH
        withTransform({
            scale(k, k, pivot = Offset.Zero)
            translate(-Brand.LOGO_X, -Brand.LOGO_Y)
        }) {
            withTransform({ rotate(-6f, pivot = Offset(54f, 50f)) }) {
                drawIntoCanvas { cane.draw(it.nativeCanvas) }
            }
            val b = digits.getBounds()
            withTransform({ rotate(-6f, pivot = Offset(54f, b.center.y)) }) {
                drawPath(digits, Brush.verticalGradient(listOf(Color(0xFFFF4A5E), Color(0xFFC4122C)), b.top, b.bottom))
            }
        }
    }
}

/** The year in the digits of «qWDTT», centred under the word. */
internal fun caneYear(year: Int): androidx.compose.ui.graphics.Path {
    val out = androidx.compose.ui.graphics.Path()
    var x = 0f
    year.toString().map { it - '0' }.forEach { d ->
        out.addPath(PathParser().parsePathString(DIGIT_OUTLINES[d]).toPath(), Offset(x, 0f))
        x += DIGIT_ADVANCE[d]
    }
    val b = out.getBounds()
    val k = YEAR_WIDTH / b.width
    out.translate(Offset(-b.left, -b.top))
    out.transform(Matrix().apply { scale(k, k * YEAR_SQUASH) })
    out.translate(Offset(YEAR_CENTRE - YEAR_WIDTH / 2f, YEAR_TOP))
    return out
}

/** The cane of the word: shapes worked out once, then only drawn. Logo units. */
private class CandyCane(light: Boolean) {
    private val strokes = CLIENT_CANDY_STROKES.map { PathParser().parsePathString(it).toPath().asAndroidPath() }

    private fun stroke(color: Long, width: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        this.color = color.toInt()
    }

    private fun fill(color: Long) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color.toInt() }

    private val edge = stroke(if (light) 0xFF8E1023 else 0xFF5E0A18, TUBE + EDGE)
    private val under = stroke(0xFFD9C6CC, TUBE)
    private val white = stroke(0xFFFFFDFB, TUBE * 0.86f)
    private val red = fill(if (light) 0xFFD5122E else 0xFFE11D38)
    private val shadow = stroke(0x33780A23, TUBE * 0.26f)
    private val gloss = stroke(0xD9FFFFFF, TUBE * 0.15f)
    private val edgeFill = fill(if (light) 0xFF8E1023 else 0xFF5E0A18)
    private val whiteFill = fill(0xFFFFFDFB)
    private val glossFill = fill(0xE6FFFFFF)

    private val stripes = strokes.map { stripesOf(it) }
    private val dot = Path().apply { addCircle(CLIENT_DOT_X, DOT_Y, DOT_R, Path.Direction.CW) }
    private val dotStripes = Path().apply {
        for (y in floatArrayOf(-0.95f, 0.1f)) {
            addRect(RectF(CLIENT_DOT_X - 2f, DOT_Y + y * DOT_R, CLIENT_DOT_X + 2f, DOT_Y + (y + 0.6f) * DOT_R), Path.Direction.CW)
        }
        transform(android.graphics.Matrix().apply { setRotate(-35f, CLIENT_DOT_X, DOT_Y) })
        op(dot, Path.Op.INTERSECT)
    }

    /** The red of one tube: each stripe follows the curve and bows as it goes round the tube. */
    private fun stripesOf(line: Path): Path {
        val measure = PathMeasure(line, false)
        val length = measure.length
        val at = FloatArray(2)
        val way = FloatArray(2)
        val out = Path()
        fun point(s: Float, v: Float, first: Boolean) {
            val c = s.coerceIn(0f, length)
            measure.getPosTan(c, at, way)
            val past = s - c
            val x = at[0] + way[0] * past - way[1] * v
            val y = at[1] + way[1] * past + way[0] * v
            if (first) out.moveTo(x, y) else out.lineTo(x, y)
        }
        fun lead(v: Float) = asin(v * 0.96f) / 1.3f * STRIPE_SLANT * TUBE
        var s = 0.2f - STRIPE_PERIOD
        while (s < length + STRIPE_PERIOD) {
            for (k in -SIDE..SIDE) { val v = k / SIDE.toFloat(); point(s + lead(v), v * TUBE * 0.51f, k == -SIDE) }
            for (k in SIDE downTo -SIDE) { val v = k / SIDE.toFloat(); point(s + lead(v) + STRIPE_PERIOD * STRIPE_SHARE, v * TUBE * 0.51f, false) }
            out.close()
            s += STRIPE_PERIOD
        }
        // The stripes end where the tube ends, round tips included.
        val tube = Path().also { under.getFillPath(line, it) }
        out.op(tube, Path.Op.INTERSECT)
        return out
    }

    fun draw(canvas: android.graphics.Canvas) {
        // The edge goes under the whole word; then tube by tube, a later one over the earlier.
        strokes.forEach { canvas.drawPath(it, edge) }
        canvas.drawCircle(CLIENT_DOT_X, DOT_Y, DOT_R + EDGE / 2f, edgeFill)
        strokes.forEachIndexed { i, line ->
            canvas.drawPath(line, under)
            canvas.shifted(-TUBE * 0.05f, -TUBE * 0.06f) { drawPath(line, white) }
            canvas.drawPath(stripes[i], red)
            canvas.shifted(TUBE * 0.21f, TUBE * 0.27f) { drawPath(line, shadow) }
            canvas.shifted(-TUBE * 0.17f, -TUBE * 0.21f) { drawPath(line, gloss) }
        }
        canvas.drawPath(dot, whiteFill)
        canvas.drawPath(dotStripes, red)
        canvas.drawCircle(CLIENT_DOT_X - DOT_R * 0.35f, DOT_Y - DOT_R * 0.4f, DOT_R * 0.22f, glossFill)
    }

    private inline fun android.graphics.Canvas.shifted(x: Float, y: Float, draw: android.graphics.Canvas.() -> Unit) {
        save()
        translate(x, y)
        draw()
        restore()
    }

    private companion object {
        /** The dot of the «i» is a round sweet, a little larger and higher than the dot of the script. */
        const val DOT_Y = 41.2f
        const val DOT_R = 1.45f
        /** Points across half a stripe. */
        const val SIDE = 6
    }
}

package com.wdtt.client.ui.home

import android.graphics.ComposeShader
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Radius of the disc that covers the light, the core of the button. */
internal val EclipseDisc = 78.dp

/**
 * The connect button «Затмение» (the owner's choice, 1.5.2): the round core stays, the ring
 * around it is now light from behind it that melts into the wallpaper. Not connected — a thin
 * crescent with a bright point; connecting — the point goes round the disc by the stages and
 * leaves light behind; connected — the whole corona, alive but slow.
 *
 * What the light is like at every angle, worked out once a frame and used by every layer.
 * Angles in radians, 0 at three o'clock, clockwise as on the canvas.
 */
internal class EclipseLight {
    /** Colour, without its opacity, and the strength of the light near the disc and far from it. */
    val hue = IntArray(STEPS + 1)
    val near = FloatArray(STEPS + 1)
    val far = FloatArray(STEPS + 1)

    /** Where the bright point stands. */
    var point = START
        private set
    var pointColor = 0
        private set

    /**
     * [t] — time in seconds; [off], [run], [on] — shares of the states (0..1); [travel] — how
     * much of the way round is done, [next] — where the current stage ends (both 0..1);
     * [neon] — the colours round the disc and [flat] — the even one, mixed by [k].
     */
    fun update(
        t: Float, off: Float, run: Float, on: Float, travel: Float, next: Float,
        flat: Color, neon: List<Color>, k: Float,
        failedFrom: Float = -1f, failedTo: Float = -1f, failed: Color = flat,
    ) {
        val start = START + 0.12f * sin(t * 2.4f) * off
        val turn = -t * 0.3f
        val base = flat.toArgb()
        val round = IntArray(neon.size) { mix(base, neon[it].toArgb(), k) }
        val bad = failed.toArgb()
        val pulse = 0.5f + 0.5f * sin(t * 6f)
        for (i in 0..STEPS) {
            val a = i * TAU / STEPS
            var c = if (k <= 0f) base else {
                val x = turns(a + turn) * round.size
                val n = x.toInt().coerceIn(0, round.size - 1)
                mix(round[n], round[(n + 1) % round.size], smooth(x - n))
            }
            val moon = (0.5f + 0.5f * cos(a - start)).pow(7)
            // The way from the start of the round to here: lit behind the point and fading out
            // ahead of it; before the start the light comes in softly, so it has no cut edge.
            val way = turns(a - start)
            fun lit(soft: Float, rise: Float): Float {
                val done = smooth(((travel + soft - way) / soft).coerceIn(0f, 1f))
                val before = ((way - (1f - rise)) / rise).coerceIn(0f, 1f)
                return maxOf(done, smooth(before))
            }
            // The stage under way breathes ahead of the point.
            val ahead = if (way > travel && way < next) {
                0.10f + 0.26f * pulse * min(1f, min(way - travel, next - way) / 0.05f)
            } else 0f
            val rays = 0.62f + 0.20f * sin(a * 2f + t * 0.5f) + 0.13f * sin(a * 3f - t * 0.7f + 1f) + 0.05f * sin(a * 5f + t * 0.4f + 2f)
            var close = off * (0.09f + 0.80f * moon) + run * (0.08f + 0.85f * maxOf(lit(0.08f, 0.10f), ahead)) + on * (0.82f + 0.18f * rays)
            var wide = off * 0.55f * moon + run * 0.40f * lit(0.14f, 0.20f) + on * (0.35f + 0.65f * rays)
            if (failedTo > failedFrom) {
                val inside = min(way - failedFrom, failedTo - way)
                val s = smooth(((inside + 0.03f) / 0.07f).coerceIn(0f, 1f))
                c = mix(c, bad, smooth(((inside + 0.03f) / 0.04f).coerceIn(0f, 1f)))
                close = maxOf(close, 0.95f * s)
                wide = maxOf(wide, 0.45f * s * s)
            }
            hue[i] = c
            near[i] = close.coerceIn(0f, 1f)
            far[i] = wide.coerceIn(0f, 1f)
        }
        point = start + travel * TAU
        pointColor = hue[(turns(point) * STEPS).toInt().coerceIn(0, STEPS)]
    }

    companion object {
        /** Every six degrees: the light changes smoothly, more would not show. */
        const val STEPS = 60
        /** Where the crescent stands and the way round begins: between one and two o'clock. */
        const val START = -0.95f
        const val TAU = (2 * PI).toFloat()

        /** An angle as a share of the full turn, 0..1. */
        fun turns(a: Float): Float = (a / TAU % 1f + 1f) % 1f
        fun smooth(p: Float) = p * p * (3f - 2f * p)

        fun mix(a: Int, b: Int, p: Float): Int {
            if (p <= 0f) return a
            fun ch(shift: Int): Int {
                val from = a shr shift and 0xFF
                return (from + ((b shr shift and 0xFF) - from) * p).toInt().coerceIn(0, 255) shl shift
            }
            return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
        }
    }
}

/**
 * One layer of the light: brightest at [peak] from the centre, gone [inner] towards it and
 * [outer] away from it ([pow] — how fast). The colours round the circle and the fading along
 * the radius are two gradients multiplied in one shader: no layer off the screen, nothing cut
 * to a square, no bands (dithered).
 */
internal class LightRing(private val inner: Dp, private val outer: Dp, private val pow: Float) {
    private val colors = IntArray(EclipseLight.STEPS + 1)
    private val stops = FloatArray(EclipseLight.STEPS + 1) { it / EclipseLight.STEPS.toFloat() }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isDither = true }
    private var fade: Shader? = null
    private var fadeFor = Float.NaN
    private var radius = 0f

    fun DrawScope.light(hue: IntArray, at: FloatArray, alpha: Float, peak: Dp = EclipseDisc, tint: Float = 0f) {
        if (alpha <= 0.004f) return
        val p = peak.toPx()
        if (p != fadeFor || fade == null) {
            fadeFor = p
            radius = p + outer.toPx()
            val from = (p - inner.toPx()).coerceAtLeast(0f)
            val positions = FloatArray(RISE + FALL + 1)
            val masks = IntArray(RISE + FALL + 1)
            for (i in 0..RISE) {
                positions[i] = (from + (p - from) * i / RISE) / radius
                masks[i] = shade(EclipseLight.smooth(i / RISE.toFloat()))
            }
            for (i in 1..FALL) {
                positions[RISE + i] = ((p + (radius - p) * i / FALL) / radius).coerceAtMost(1f)
                masks[RISE + i] = shade((1f - i / FALL.toFloat()).pow(pow))
            }
            fade = RadialGradient(center.x, center.y, radius, masks, positions, Shader.TileMode.CLAMP)
        }
        for (i in colors.indices) {
            val c = if (tint > 0f) EclipseLight.mix(hue[i], -1, tint) else hue[i]
            colors[i] = (c and 0xFFFFFF) or ((at[i] * alpha * 255f).toInt().coerceIn(0, 255) shl 24)
        }
        paint.shader = ComposeShader(SweepGradient(center.x, center.y, colors, stops), fade!!, PorterDuff.Mode.DST_IN)
        val c = center
        val r = radius
        drawIntoCanvas { it.nativeCanvas.drawCircle(c.x, c.y, r, paint) }
    }

    private fun shade(a: Float) = (a * 255f).toInt().coerceIn(0, 255) shl 24

    private companion object {
        const val RISE = 6
        const val FALL = 12
    }
}

/** The light round the disc and on it, with the paints they keep from frame to frame. */
internal class EclipsePainter {
    val light = EclipseLight()
    private val corona = LightRing(inner = 6.dp, outer = 90.dp, pow = 2.1f)
    private val glow = LightRing(inner = 6.dp, outer = 38.dp, pow = 2f)
    private val edge = LightRing(inner = 5.dp, outer = 12.dp, pow = 1.5f)
    private val wave = LightRing(inner = 26.dp, outer = 30.dp, pow = 1.6f)
    private val spill = LightRing(inner = 24.dp, outer = 0.5.dp, pow = 1f)
    private val body = LightRing(inner = 34.dp, outer = 0.5.dp, pow = 1f)
    private val full = FloatArray(EclipseLight.STEPS + 1) { 1f }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val lineColors = IntArray(EclipseLight.STEPS + 1)
    private val lineStops = FloatArray(EclipseLight.STEPS + 1) { it / EclipseLight.STEPS.toFloat() }

    /** Behind the disc. [burst] 0..1 — a wave of light running out, of the strength [burstAlpha]. */
    fun DrawScope.behind(dark: Boolean, burst: Float, burstAlpha: Float) {
        with(corona) { light(light.hue, light.far, 0.6f) }
        with(glow) { light(light.hue, light.near, if (dark) 0.85f else 0.7f) }
        with(edge) { light(light.hue, light.near, if (dark) 1f else 0.85f, tint = if (dark) 0.45f else 0f) }
        if (burst < 1f) with(wave) { light(light.hue, full, burstAlpha * (1f - burst), peak = EclipseDisc + 60.dp * burst) }
    }

    /** On the disc: the neon of the filled one ([neon] 0..1), the light that comes over its edge, the edge. */
    fun DrawScope.over(dark: Boolean, on: Float, neon: Float) {
        if (neon > 0f) with(body) { light(light.hue, full, 0.9f * neon) }
        with(spill) { light(light.hue, light.near, if (dark) 0.38f else 0.10f + 0.22f * (1f - on)) }
        // Filled on a light ground the disc runs into the corona: no edge between them.
        val strength = if (dark) 1.1f else 1.1f * (1f - on)
        if (strength <= 0.01f) return
        val width = 1.6.dp.toPx()
        for (i in lineColors.indices) {
            lineColors[i] = (EclipseLight.mix(light.hue[i], -1, if (dark) 0.55f else 0.1f) and 0xFFFFFF) or
                ((light.near[i] * strength * 255f).toInt().coerceIn(0, 255) shl 24)
        }
        line.strokeWidth = width
        line.shader = SweepGradient(center.x, center.y, lineColors, lineStops)
        val c = center
        val r = EclipseDisc.toPx() - width / 2f
        drawIntoCanvas { it.nativeCanvas.drawCircle(c.x, c.y, r, line) }
    }

    /** The bright point on the edge of the disc. */
    fun DrawScope.point(dark: Boolean, alpha: Float) {
        if (alpha <= 0.01f) return
        val color = Color(light.pointColor)
        val r = EclipseDisc.toPx()
        val at = center + Offset(r * cos(light.point), r * sin(light.point))
        spot(at, 26.dp, color, 0.55f * alpha)
        if (dark) spot(at, 7.dp, Color.White, alpha, solid = 0.25f) else {
            spot(at, 7.5.dp, color, 0.9f * alpha, solid = 0.5f)
            spot(at, 4.6.dp, Color.White, alpha, solid = 0.55f)
        }
    }

    private fun DrawScope.spot(at: Offset, radius: Dp, color: Color, alpha: Float, solid: Float = 0f) {
        val stops = Array(FALLOFF + 2) {
            val p = (it - 1).coerceAtLeast(0) / FALLOFF.toFloat()
            (if (it == 0) 0f else solid + (1f - solid) * p) to color.copy(alpha = alpha * (1f - p) * (1f - p))
        }
        drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(*stops, center = at, radius = radius.toPx()), radius.toPx(), at)
    }

    private companion object { const val FALLOFF = 8 }
}

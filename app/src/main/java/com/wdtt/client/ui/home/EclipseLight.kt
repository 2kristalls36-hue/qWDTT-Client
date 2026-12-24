package com.wdtt.client.ui.home

import android.graphics.ComposeShader
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Radius of the disc that covers the light, the core of the button. */
internal val EclipseDisc = 78.dp

/**
 * The connect button «Затмение» (the owner's choice, 1.6.0): the round core stays, the ring
 * around it is now light from behind it that melts into the wallpaper. Not connected — a
 * source of light moves about behind the disc ([LightWander]) and shows past its edge as a
 * crescent; connecting — the light goes round the disc by the stages; connected
 * — the whole corona, alive but slow.
 *
 * What the light is like at every angle, worked out once a frame and used by every layer.
 * Angles in radians, 0 at three o'clock, clockwise as on the canvas.
 */
internal class EclipseLight {
    /** Colour, without its opacity, and the strength of the light near the disc and far from it. */
    val hue = IntArray(STEPS + 1)
    val near = FloatArray(STEPS + 1)
    val far = FloatArray(STEPS + 1)
    /** How far the light reaches past the disc: the source further ([SOURCE]) than the corona. */
    var reach = 1f
        private set

    /**
     * [t] — time in seconds; [off], [run], [on] — shares of the states (0..1); [start] — which
     * way from the middle the source is (there the way round begins too), [depth] — how far
     * from it, 0..1 of the radius; [travel] — how much of the way round is done, [next] —
     * where the current stage ends (both 0..1); [tail] — how much of the way, from its start,
     * has gone dark again behind the light (0..1, once the circle is full);
     * [neon] — the colours round the disc and [flat] — the even one, mixed by [k].
     */
    fun update(
        t: Float, off: Float, run: Float, on: Float, travel: Float, next: Float,
        flat: Color, neon: List<Color>, k: Float,
        failedFrom: Float = -1f, failedTo: Float = -1f, failed: Color = flat,
        start: Float = START, depth: Float = LightWander.EDGE, tail: Float = 0f,
    ) {
        val source = (off + run).coerceIn(0f, 1f)
        reach = 1f + (SOURCE - 1f) * source * (1f - on.coerceIn(0f, 1f))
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
            // How much of the source is seen here: by the distance to it, squared, in radii.
            val moon = exp(-(1f + depth * depth - 2f * depth * cos(a - start)) * 1.75f / (SOURCE * SOURCE))
            // The way from the start of the round to here: lit behind the point and fading out
            // ahead of it; before the start the light comes in softly, so it has no cut edge.
            val way = turns(a - start)
            fun lit(soft: Float, rise: Float): Float {
                val done = smooth(((travel + soft - way) / soft).coerceIn(0f, 1f))
                val before = ((way - (1f - rise)) / rise).coerceIn(0f, 1f)
                if (tail <= 0f) return maxOf(done, smooth(before))
                // Going dark from the start on. A little light stays at the start itself, the very
                // light the next round sets out with: so the rounds join without a jump.
                val left = 1f - smooth(((tail * (1f + soft) - way) / soft).coerceIn(0f, 1f))
                val over = smooth(((soft - way) / soft).coerceIn(0f, 1f))
                return maxOf(done * left, over, smooth(before))
            }
            // The stage under way breathes ahead of the point.
            val ahead = if (way > travel && way < next) {
                0.10f + 0.26f * pulse * min(1f, min(way - travel, next - way) / 0.05f)
            } else 0f
            val rays = 0.62f + 0.20f * sin(a * 2f + t * 0.5f) + 0.13f * sin(a * 3f - t * 0.7f + 1f) + 0.05f * sin(a * 5f + t * 0.4f + 2f)
            // The front of the light on its way round: a little fuller, that is what one follows.
            val gap = turns(a - start - (if (tail > 0f) tail else travel) * TAU + TAU / 2f) - 0.5f
            val front = exp(-(gap / 0.085f) * (gap / 0.085f))
            var close = off * (0.07f + 0.86f * moon) + run * (0.08f + 0.85f * maxOf(lit(0.08f, 0.10f), ahead, 0.95f * front)) + on * (0.82f + 0.18f * rays)
            var wide = off * 0.76f * moon + run * (0.36f * lit(0.14f, 0.20f) + 0.26f * front) + on * (0.35f + 0.65f * rays)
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
    }

    companion object {
        /** Every six degrees: the light changes smoothly, more would not show. */
        const val STEPS = 60
        /** Where the crescent stands without animations: between one and two o'clock. */
        const val START = -0.95f
        const val TAU = (2 * PI).toFloat()
        /** The size of the source of light, across and past the disc (the owner's choice: +20 %). */
        const val SOURCE = 1.2f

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
    private var fadeReach = Float.NaN
    private var radius = 0f

    fun DrawScope.light(hue: IntArray, at: FloatArray, alpha: Float, peak: Dp = EclipseDisc, tint: Float = 0f, reach: Float = 1f) {
        if (alpha <= 0.004f) return
        val p = peak.toPx()
        if (p != fadeFor || reach != fadeReach || fade == null) {
            fadeFor = p
            fadeReach = reach
            radius = p + outer.toPx() * reach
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
    private val corona = LightRing(inner = 6.dp, outer = 98.dp, pow = 1.85f)
    private val glow = LightRing(inner = 6.dp, outer = 46.dp, pow = 1.9f)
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
        with(corona) { light(light.hue, light.far, 0.72f, reach = light.reach) }
        with(glow) { light(light.hue, light.near, if (dark) 1f else 0.85f, reach = light.reach) }
        with(edge) { light(light.hue, light.near, if (dark) 1f else 0.85f, tint = if (dark) 0.45f else 0f, reach = light.reach) }
        if (burst < 1f) with(wave) { light(light.hue, full, burstAlpha * (1f - burst), peak = EclipseDisc + 60.dp * burst) }
    }

    /** On the disc: the neon of the filled one ([neon] 0..1), the light that comes over its edge, the edge. */
    fun DrawScope.over(dark: Boolean, on: Float, neon: Float) {
        if (neon > 0f) with(body) { light(light.hue, full, 0.9f * neon) }
        with(spill) { light(light.hue, light.near, if (dark) 0.38f else 0.10f + 0.22f * (1f - on)) }
        // Filled on a light ground the disc runs into the corona: no edge between them.
        // Off on a light ground it is only a hair where there is no light: over the light it
        // stood out as a pale ring of its own.
        val strength = if (dark) 1.1f else 1f - on
        if (strength <= 0.01f) return
        val width = 1.6.dp.toPx()
        for (i in lineColors.indices) {
            lineColors[i] = (EclipseLight.mix(light.hue[i], -1, if (dark) 0.55f else 0.1f) and 0xFFFFFF) or
                (((if (dark) light.near[i] else 0.10f * (1f - light.near[i])) * strength * 255f).toInt().coerceIn(0, 255) shl 24)
        }
        line.strokeWidth = width
        line.shader = SweepGradient(center.x, center.y, lineColors, lineStops)
        val c = center
        val r = EclipseDisc.toPx() - width / 2f
        drawIntoCanvas { it.nativeCanvas.drawCircle(c.x, c.y, r, line) }
    }
}

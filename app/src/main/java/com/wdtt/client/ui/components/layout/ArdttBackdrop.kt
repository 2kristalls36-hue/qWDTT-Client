package com.wdtt.client.ui.components.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import com.wdtt.client.ui.motion.parallaxShift
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.theme.isDarkSurface

private object ArdttBackdropDefaults {
    const val DarkTopBlend = 0.18f
    const val DarkBottomBlend = 0.72f
    const val LightTopBlend = 0.78f
    const val LightBottomBlend = 0.30f
}

/** The soft vertical gradient under every background. */
@Composable
private fun rememberBackdropBrush(): Brush {
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    return remember(colors.background, colors.surface, colors.surfaceVariant, dark) {
        Brush.verticalGradient(
            colors = if (dark) {
                listOf(
                    lerp(colors.background, colors.surface, ArdttBackdropDefaults.DarkTopBlend),
                    colors.background,
                    lerp(
                        colors.surfaceVariant,
                        colors.background,
                        ArdttBackdropDefaults.DarkBottomBlend,
                    ),
                )
            } else {
                listOf(
                    lerp(colors.background, colors.surface, ArdttBackdropDefaults.LightTopBlend),
                    colors.background,
                    lerp(
                        colors.surfaceVariant,
                        colors.background,
                        ArdttBackdropDefaults.LightBottomBlend,
                    ),
                )
            },
        )
    }
}

/**
 * How visible a dot of the background is: slow waves run across the grid and the dots on
 * their crests dissolve a little and come back as the crest passes, so the grid seems to
 * be moving. Never under [LEAST]: a dot only fades, it does not vanish.
 */
internal object DotField {
    const val LEAST = 0.45f

    /** [x], [y] in dp, [t] in seconds; 1 — fully there, [LEAST] — on the very crest. */
    fun visibility(x: Float, y: Float, t: Float): Float {
        // Three waves in different directions, 250..400 dp long, passing in 8..20 s.
        val a = kotlin.math.sin(x * 0.021f + y * 0.012f - t * 0.70f)
        val b = kotlin.math.sin(-x * 0.010f + y * 0.019f - t * 0.45f + 1.3f)
        val c = kotlin.math.sin((x + y) * 0.0062f + t * 0.31f + 2.1f)
        val v = ((a + 0.8f * b + 0.6f * c) / 2.4f + 1f) / 2f
        // Only the crests: most of the grid stays as it is.
        val crest = ((v - 0.55f) / 0.4f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
        return 1f - (1f - LEAST) * crest
    }
}

/**
 * The background of every screen: a soft gradient lit from the top and, over it, three
 * layers at different depths. Far: three wide glows in the colours of the app icon
 * (violet, pink, blue). Middle: a fine grid of dots, tinted by the glow nearest to them,
 * slow waves dissolving them a little as they pass ([DotField]). Near: larger soft dots,
 * few and scattered, as dots of the same grid closer to the eye and out of focus. With «Параллакс» on ([tilt] not null) the layers move as the phone
 * tilts, the nearer the more and the quicker (see Parallax). [animate] false (the
 * system's animations off, battery saver): the dots stand still.
 */
@Composable
fun ArdttBackdrop(
    modifier: Modifier = Modifier,
    tilt: androidx.compose.runtime.State<androidx.compose.ui.geometry.Offset>? = null,
    animate: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    // The three colours of the app icon's neon.
    val hues = listOf(Color(0xFFB026FF), Color(0xFF3D5AFE), Color(0xFFFF2BD6))
    val violet = hues[0].copy(alpha = if (dark) 0.20f else 0.13f)
    val blue = hues[1].copy(alpha = if (dark) 0.18f else 0.12f)
    val pink = hues[2].copy(alpha = if (dark) 0.10f else 0.065f)
    // A light from above the screen: the page is brighter at the top, as if lit.
    val light = (if (dark) Color(0xFF8FA8FF) else Color.White).copy(alpha = if (dark) 0.07f else 0.55f)
    // The dots catch the colour of the light nearest to them.
    val dotA = if (dark) 0.17f else 0.14f
    val dotVio = lerp(colors.onBackground, hues[0], 0.55f).copy(alpha = dotA)
    val dotMid = colors.onBackground.copy(alpha = dotA * 0.75f)
    val dotBlue = lerp(colors.onBackground, hues[1], 0.55f).copy(alpha = dotA)
    val nearA = if (dark) 0.30f else 0.24f

    val far = com.wdtt.client.ui.motion.rememberParallaxShift(tilt, com.wdtt.client.ui.motion.Parallax.FAR)
    val mid = com.wdtt.client.ui.motion.rememberParallaxShift(tilt, com.wdtt.client.ui.motion.Parallax.MID)
    val near = com.wdtt.client.ui.motion.rememberParallaxShift(tilt, com.wdtt.client.ui.motion.Parallax.NEAR)

    // The time of the dot waves, moved on about 20 times a second (they are slow): the grid
    // is redrawn at that rate, and not at all while the app is not shown.
    val time = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    if (animate) {
        androidx.compose.runtime.LaunchedEffect(Unit) {
            val start = androidx.compose.runtime.withFrameNanos { it } - (time.floatValue * 1e9f).toLong()
            while (true) {
                androidx.compose.runtime.withFrameNanos { now -> time.floatValue = (now - start) / 1e9f }
                kotlinx.coroutines.delay(48)
            }
        }
    }

    Box(modifier.fillMaxSize().background(rememberBackdropBrush())) {
        androidx.compose.foundation.Canvas(Modifier.matchParentSize().parallaxShift(far)) {
            val w = size.width
            val h = size.height
            // Past the edges: the layer slides, the screen's edge never shows its end.
            val m = 40.dp.toPx()
            val all = androidx.compose.ui.geometry.Size(w + m * 2, h + m * 2)
            val from = androidx.compose.ui.geometry.Offset(-m, -m)
            fun glow(c: Color, x: Float, y: Float, r: Float) = drawRect(
                Brush.radialGradient(listOf(c, Color.Transparent), center = androidx.compose.ui.geometry.Offset(w * x, h * y), radius = w * r),
                topLeft = from, size = all,
            )
            glow(light, 0.5f, -0.08f, 1.0f)
            glow(violet, 0.08f, 0.16f, 0.9f)
            glow(pink, 0.96f, 0.38f, 0.62f)
            glow(blue, 0.92f, 0.82f, 0.95f)
        }
        androidx.compose.foundation.layout.Spacer(
            Modifier
                .matchParentSize()
                .parallaxShift(mid)
                .drawWithCache {
                    val step = 22.dp.toPx()
                    val m = step * 2
                    val w = size.width
                    val h = size.height
                    // Dot positions in px and in dp (the waves are in dp, the same on every screen).
                    val px = ArrayList<Float>()
                    val dp = ArrayList<Float>()
                    var y = -m
                    while (y < h + m) {
                        var x = -m + step / 2f
                        while (x < w + m) {
                            px += x; px += y
                            dp += x / density; dp += y / density
                            x += step
                        }
                        y += step
                    }
                    val n = px.size / 2
                    val levels = 6
                    val counts = IntArray(levels)
                    val which = IntArray(n)
                    val paint = androidx.compose.ui.graphics.Paint().apply {
                        shader = androidx.compose.ui.graphics.LinearGradientShader(
                            from = androidx.compose.ui.geometry.Offset(0f, 0f),
                            to = androidx.compose.ui.geometry.Offset(w, h),
                            colors = listOf(dotVio, dotMid, dotBlue),
                        )
                        strokeWidth = 2.2.dp.toPx()
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
                    }
                    onDrawBehind {
                        val t = time.floatValue
                        // Each dot into one of a few levels of visibility, drawn level by level.
                        counts.fill(0)
                        for (i in 0 until n) {
                            val v = DotField.visibility(dp[i * 2], dp[i * 2 + 1], t)
                            val l = (((v - DotField.LEAST) / (1f - DotField.LEAST)) * (levels - 1) + 0.5f).toInt().coerceIn(0, levels - 1)
                            which[i] = l
                            counts[l]++
                        }
                        for (l in 0 until levels) {
                            if (counts[l] == 0) continue
                            val pts = FloatArray(counts[l] * 2)
                            var k = 0
                            for (i in 0 until n) if (which[i] == l) { pts[k++] = px[i * 2]; pts[k++] = px[i * 2 + 1] }
                            paint.alpha = DotField.LEAST + (1f - DotField.LEAST) * l / (levels - 1)
                            drawContext.canvas.drawRawPoints(androidx.compose.ui.graphics.PointMode.Points, pts, paint)
                        }
                    }
                },
        )
        androidx.compose.foundation.layout.Spacer(
            Modifier
                .matchParentSize()
                .parallaxShift(near)
                .drawWithCache {
                    // One dot in each cell of a coarse grid, at a place and of a size of its
                    // own (the same on every start), so they do not read as a second grid.
                    val cell = 96.dp.toPx()
                    val m = cell
                    val w = size.width
                    val h = size.height
                    class Near(val c: androidx.compose.ui.geometry.Offset, val r: Float, val brush: Brush)
                    val dots = ArrayList<Near>()
                    var row = 0
                    var y = -m
                    while (y < h + m) {
                        var col = 0
                        var x = -m
                        while (x < w + m) {
                            val k = row * 131 + col * 17
                            fun rnd(i: Int): Float {
                                val v = kotlin.math.sin((k * 12.9898f + i * 78.233f)) * 43758.547f
                                return v - kotlin.math.floor(v)
                            }
                            val c = androidx.compose.ui.geometry.Offset(x + rnd(1) * cell, y + rnd(2) * cell)
                            val r = (2.5f + rnd(3) * 3.5f).dp.toPx()
                            // The colour of the glow it is nearest to: violet at the top left, blue low.
                            val hue = if (c.y < h * 0.45f) (if (c.x > w * 0.7f) hues[2] else hues[0]) else hues[1]
                            val tone = lerp(colors.onBackground, hue, 0.6f)
                            dots += Near(
                                c, r,
                                Brush.radialGradient(
                                    0f to tone.copy(alpha = nearA),
                                    0.55f to tone.copy(alpha = nearA * 0.6f),
                                    1f to Color.Transparent,
                                    center = c, radius = r,
                                ),
                            )
                            x += cell
                            col++
                        }
                        y += cell
                        row++
                    }
                    onDrawBehind {
                        for (d in dots) drawCircle(d.brush, radius = d.r, center = d.c)
                    }
                },
        )
    }
}

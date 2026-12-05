package com.wdtt.client.ui.components.layout

import androidx.compose.animation.core.VectorConverter
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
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
/** How far the dots slide at the whole tilt of the phone, dp. */
internal const val DOT_LEAN_DP = 5f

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
 * The wallpaper of every screen: a soft gradient, wide glows in the colours of the app
 * icon and a fine grid of dots. Two of them, one flowing into the other by [bright] (0..1,
 * animated as the power level changes):
 * - calm (Стабильный, Сбалансированный): a violet glow at the top left, a blue one at the
 *   bottom right, plain dots;
 * - bright (Максимальный): the glows stronger, a pink one at the right and a light from
 *   above the screen, the dots tinted by the glow nearest to them, and slow waves running
 *   across the grid that dissolve the dots a little as they pass ([DotField]).
 * [animate] false (the system's animations off, battery saver): the dots stand still.
 */
@Composable
fun ArdttBackdrop(
    modifier: Modifier = Modifier,
    bright: androidx.compose.runtime.State<Float> = remember { androidx.compose.runtime.mutableFloatStateOf(0f) },
    animate: Boolean = true,
    /** The phone's tilt (see TiltFilter): the dots move a little with it; null — they stay. */
    tilt: androidx.compose.runtime.State<androidx.compose.ui.geometry.Offset>? = null,
) {
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    // The three colours of the app icon's neon.
    val violetHue = Color(0xFFB026FF)
    val blueHue = Color(0xFF3D5AFE)
    val pinkHue = Color(0xFFFF2BD6)
    val violetCalm = if (dark) 0.15f else 0.09f
    val violetBright = if (dark) 0.20f else 0.13f
    val blueCalm = if (dark) 0.13f else 0.08f
    val blueBright = if (dark) 0.18f else 0.12f
    val pinkBright = if (dark) 0.10f else 0.065f
    // A light from above the screen (bright only): the page is brighter at the top, as if lit.
    val lightHue = if (dark) Color(0xFF8FA8FF) else Color.White
    val lightBright = if (dark) 0.07f else 0.55f
    // Dots: plain and grey when calm; when bright, tinted by the light nearest to them.
    val dotCalm = colors.onBackground.copy(alpha = if (dark) 0.12f else 0.10f)
    val dotA = if (dark) 0.17f else 0.14f
    val dotVio = lerp(colors.onBackground, violetHue, 0.55f).copy(alpha = dotA)
    val dotMid = colors.onBackground.copy(alpha = dotA * 0.75f)
    val dotBlue = lerp(colors.onBackground, blueHue, 0.55f).copy(alpha = dotA)

    // The time of the dot waves, moved on about 20 times a second (they are slow), only
    // while the bright wallpaper is (even partly) shown; not at all while the app is away.
    val time = remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    val waving by remember { androidx.compose.runtime.derivedStateOf { bright.value > 0.001f } }
    if (animate && waving) {
        androidx.compose.runtime.LaunchedEffect(Unit) {
            val start = androidx.compose.runtime.withFrameNanos { it } - (time.floatValue * 1e9f).toLong()
            while (true) {
                androidx.compose.runtime.withFrameNanos { now -> time.floatValue = (now - start) / 1e9f }
                kotlinx.coroutines.delay(48)
            }
        }
    }

    // A light lean: the grid of dots slides a little downhill as the phone tilts (up to
    // 5 dp), following on a soft spring; the glows stay.
    val dotShift = remember { androidx.compose.animation.core.Animatable(androidx.compose.ui.geometry.Offset.Zero, androidx.compose.ui.geometry.Offset.VectorConverter) }
    androidx.compose.runtime.LaunchedEffect(tilt) {
        val spec = androidx.compose.animation.core.spring<androidx.compose.ui.geometry.Offset>(dampingRatio = 1f, stiffness = 60f)
        if (tilt == null) {
            dotShift.animateTo(androidx.compose.ui.geometry.Offset.Zero, spec)
            return@LaunchedEffect
        }
        androidx.compose.runtime.snapshotFlow { tilt.value }.collectLatest { t ->
            dotShift.animateTo(androidx.compose.ui.geometry.Offset(-t.x * DOT_LEAN_DP, t.y * DOT_LEAN_DP), spec)
        }
    }
    Box(modifier.fillMaxSize().background(rememberBackdropBrush())) {
        androidx.compose.foundation.Canvas(Modifier.matchParentSize()) {
            val k = bright.value.coerceIn(0f, 1f)
            val w = size.width
            val h = size.height
            fun glow(c: Color, alpha: Float, x: Float, y: Float, r: Float) {
                if (alpha <= 0.001f) return
                drawRect(Brush.radialGradient(listOf(c.copy(alpha = alpha), Color.Transparent), center = androidx.compose.ui.geometry.Offset(w * x, h * y), radius = w * r))
            }
            glow(lightHue, lightBright * k, 0.5f, -0.08f, 1.0f)
            glow(violetHue, androidx.compose.ui.util.lerp(violetCalm, violetBright, k), 0.08f, 0.16f, 0.9f)
            glow(pinkHue, pinkBright * k, 0.96f, 0.38f, 0.62f)
            glow(
                blueHue, androidx.compose.ui.util.lerp(blueCalm, blueBright, k),
                androidx.compose.ui.util.lerp(0.95f, 0.92f, k), androidx.compose.ui.util.lerp(0.80f, 0.82f, k),
                0.95f,
            )
        }
        androidx.compose.foundation.layout.Spacer(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    val d = dotShift.value
                    translationX = d.x * density
                    translationY = d.y * density
                }
                .drawWithCache {
                    val step = 22.dp.toPx()
                    val w = size.width
                    val h = size.height
                    // Dot positions in px and in dp (the waves are in dp, the same on every screen).
                    val px = ArrayList<Float>()
                    val dp = ArrayList<Float>()
                    var y = step / 2f
                    while (y < h) {
                        var x = step / 2f
                        while (x < w) {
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
                        strokeWidth = 2.2.dp.toPx()
                        strokeCap = androidx.compose.ui.graphics.StrokeCap.Round
                    }
                    var shaderFor = Float.NaN
                    onDrawBehind {
                        val k = bright.value.coerceIn(0f, 1f)
                        if (k != shaderFor) {
                            shaderFor = k
                            paint.shader = androidx.compose.ui.graphics.LinearGradientShader(
                                from = androidx.compose.ui.geometry.Offset(0f, 0f),
                                to = androidx.compose.ui.geometry.Offset(w, h),
                                colors = listOf(lerp(dotCalm, dotVio, k), lerp(dotCalm, dotMid, k), lerp(dotCalm, dotBlue, k)),
                            )
                        }
                        val t = time.floatValue
                        // Each dot into one of a few levels of visibility, drawn level by level;
                        // the waves deepen with the bright wallpaper and are gone in the calm one.
                        counts.fill(0)
                        for (i in 0 until n) {
                            val v = if (k <= 0.001f) 1f else 1f - k * (1f - DotField.visibility(dp[i * 2], dp[i * 2 + 1], t))
                            val l = (((v - DotField.LEAST) / (1f - DotField.LEAST)) * (levels - 1) + 0.5f).toInt().coerceIn(0, levels - 1)
                            which[i] = l
                            counts[l]++
                        }
                        for (l in 0 until levels) {
                            if (counts[l] == 0) continue
                            val pts = FloatArray(counts[l] * 2)
                            var j = 0
                            for (i in 0 until n) if (which[i] == l) { pts[j++] = px[i * 2]; pts[j++] = px[i * 2 + 1] }
                            paint.alpha = DotField.LEAST + (1f - DotField.LEAST) * l / (levels - 1)
                            drawContext.canvas.drawRawPoints(androidx.compose.ui.graphics.PointMode.Points, pts, paint)
                        }
                    }
                },
        )
    }
}

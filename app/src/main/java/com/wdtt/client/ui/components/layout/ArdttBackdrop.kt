package com.wdtt.client.ui.components.layout

import androidx.compose.foundation.background
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.nativeCanvas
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
                    lerp(colors.surfaceVariant, colors.background, ArdttBackdropDefaults.DarkBottomBlend),
                )
            } else {
                listOf(
                    lerp(colors.background, colors.surface, ArdttBackdropDefaults.LightTopBlend),
                    colors.background,
                    lerp(colors.surfaceVariant, colors.background, ArdttBackdropDefaults.LightBottomBlend),
                )
            },
        )
    }
}

/**
 * How a glow fades from its middle: eased, not straight, so it has no visible edge or
 * cone; share of the radius to share of the colour.
 */
internal val GLOW_STOPS = floatArrayOf(0f, 0.2f, 0.42f, 0.66f, 0.85f, 1f)
internal val GLOW_FADE = floatArrayOf(1f, 0.82f, 0.52f, 0.22f, 0.06f, 0f)

/**
 * Where the glows are at [t] seconds: each drifts slowly on its own (two sines with
 * unrelated periods of 17–43 s), by up to about a sixth of the screen's width, and swells
 * a little. Never still, never in a loop the eye can follow. Shares of the width and
 * height; r — share of the width.
 */
internal object GlowDrift {
    data class Glow(val x: Float, val y: Float, val r: Float)

    private const val TAU = (2 * Math.PI).toFloat()
    private fun wave(t: Float, period: Float, phase: Float) = kotlin.math.sin(t * TAU / period + phase)

    fun violet(t: Float) = Glow(
        x = 0.08f + 0.12f * wave(t, 31f, 0f) + 0.05f * wave(t, 17f, 1.3f),
        y = 0.12f + 0.09f * wave(t, 23f, 0.7f) + 0.03f * wave(t, 41f, 2.1f),
        r = 1.10f * (1f + 0.07f * wave(t, 19f, 0.4f)),
    )

    fun pink(t: Float) = Glow(
        x = 0.98f + 0.08f * wave(t, 27f, 2.0f) + 0.04f * wave(t, 13f, 0.2f),
        y = 0.42f + 0.14f * wave(t, 37f, 1.1f) + 0.04f * wave(t, 21f, 2.7f),
        r = 0.80f * (1f + 0.09f * wave(t, 23f, 1.8f)),
    )

    fun blue(t: Float) = Glow(
        x = 0.92f + 0.10f * wave(t, 29f, 3.0f) + 0.04f * wave(t, 43f, 0.9f),
        y = 0.86f + 0.08f * wave(t, 19f, 1.6f) + 0.03f * wave(t, 33f, 0.3f),
        r = 1.15f * (1f + 0.06f * wave(t, 29f, 2.4f)),
    )
}

/**
 * The wallpaper of every screen: a soft vertical gradient and wide glows in the colours of
 * the app icon, violet at the top left, blue at the bottom right and pink at the right
 * between them, slowly drifting ([GlowDrift]). The glows fade out eased and are drawn
 * dithered, so they melt into the page without bands. [bright] (0..1, animated as the
 * power level changes) makes it the wallpaper of Максимальный: the same glows, stronger and
 * the pink fuller. [animate] false (animations off in the system, battery saver): still.
 */
@Composable
fun ArdttBackdrop(
    modifier: Modifier = Modifier,
    bright: androidx.compose.runtime.State<Float> = remember { androidx.compose.runtime.mutableFloatStateOf(0f) },
    animate: Boolean = true,
) {
    val dark = isDarkSurface()
    // The three colours of the app icon's neon.
    val violetHue = Color(0xFFB026FF)
    val blueHue = Color(0xFF3D5AFE)
    val pinkHue = Color(0xFFFF2BD6)
    val violet = if (dark) 0.17f to 0.23f else 0.10f to 0.14f
    val blue = if (dark) 0.15f to 0.20f else 0.09f to 0.12f
    val pink = if (dark) 0.08f to 0.14f else 0.055f to 0.09f
    val brush = rememberBackdropBrush()
    // The glows' time, moved on 20 times a second: the drift is slow, so the steps do not
    // show, and the wallpaper costs a frame only that often (none while the app is away).
    // Where the drift starts, new at every launch.
    val time = remember { androidx.compose.runtime.mutableFloatStateOf(kotlin.random.Random.nextFloat() * 600f) }
    if (animate) {
        androidx.compose.runtime.LaunchedEffect(Unit) {
            var last = androidx.compose.runtime.withFrameNanos { it }
            while (true) {
                kotlinx.coroutines.delay(50)
                androidx.compose.runtime.withFrameNanos { now ->
                    time.floatValue += (now - last) / 1e9f
                    last = now
                }
            }
        }
    }
    // Kept in a layer of its own: a list scrolling over it only puts the layer on the
    // screen between the steps of the drift.
    androidx.compose.foundation.Canvas(
        modifier
            .fillMaxSize()
            .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
            .background(brush),
    ) {
        val k = bright.value.coerceIn(0f, 1f)
        val t = time.floatValue
        fun mix(p: Pair<Float, Float>) = androidx.compose.ui.util.lerp(p.first, p.second, k)
        fun at(g: GlowDrift.Glow) = Offset(size.width * g.x, size.height * g.y)
        val v = GlowDrift.violet(t)
        val p = GlowDrift.pink(t)
        val b = GlowDrift.blue(t)
        glow(violetHue, mix(violet), at(v), size.width * v.r)
        glow(pinkHue, mix(pink), at(p), size.width * p.r)
        glow(blueHue, mix(blue), at(b), size.width * b.r)
    }
}

/** One glow: eased, dithered (no bands in the faint colours of a dark page). */
private fun DrawScope.glow(c: Color, alpha: Float, center: Offset, radius: Float) {
    if (alpha <= 0.001f) return
    val colors = IntArray(GLOW_FADE.size) { c.copy(alpha = alpha * GLOW_FADE[it]).toArgb() }
    val paint = android.graphics.Paint().apply {
        isDither = true
        shader = android.graphics.RadialGradient(
            center.x, center.y, radius, colors, GLOW_STOPS, android.graphics.Shader.TileMode.CLAMP,
        )
    }
    drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
}

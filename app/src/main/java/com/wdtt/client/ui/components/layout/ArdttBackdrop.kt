package com.wdtt.client.ui.components.layout

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import com.wdtt.client.lite.PowerLevel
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
/** Owner's decision (1.5.0): the glows at half their former strength. */
internal const val GLOW_STRENGTH = 0.5f
/** How much stronger they are while the tunnel works. */
internal const val GLOW_LAMP = 0.6f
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

    fun side(t: Float) = Glow(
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

internal data class GlowColors(val top: Color, val bottom: Color, val middle: Color)

internal fun glowColors(level: PowerLevel, festive: Boolean = false): GlowColors = when (level) {
    PowerLevel.Stable -> GlowColors(Color(0xFF2465D4), Color(0xFF2476AA), Color(0xFF129AAE))
    PowerLevel.Balanced -> GlowColors(Color(0xFF14834E), Color(0xFF167565), Color(0xFF35A977))
    // The New Year decoration keeps its own (the owner's choice).
    PowerLevel.Maximum -> if (festive) GlowColors(Color(0xFFB026FF), Color(0xFF3D5AFE), Color(0xFFFF2BD6))
        else GlowColors(Color(0xFF6D6BFF), Color(0xFF12B5B0), Color(0xFF25C274))
}

/** Interpolate hue and opacity together, reading animation state only during drawing. */
@Composable
fun ArdttBackdrop(
    modifier: Modifier = Modifier,
    level: PowerLevel,
    animate: Boolean = true,
    /** The tunnel works: the glows are a little brighter (the owner's choice, 1.6.0). */
    lit: Boolean = false,
) {
    val festive = com.wdtt.client.ui.festive.LocalFestive.current.active
    val colors = glowColors(level, festive)
    val dark = isDarkSurface()
    val duration = if (animate) 800 else 0
    val top = animateColorAsState(colors.top, tween(duration), label = "top glow")
    val bottom = animateColorAsState(colors.bottom, tween(duration), label = "bottom glow")
    val middle = animateColorAsState(colors.middle, tween(duration), label = "middle glow")
    // The northern lights are quiet, the page stays nearly white; the New Year ones are the strongest.
    val strength = animateFloatAsState(
        if (level == PowerLevel.Maximum && festive) 1f else 0f, tween(duration), label = "wallpaper",
    )
    val quiet = animateFloatAsState(
        if (level == PowerLevel.Maximum && !festive) 0.8f else 1f, tween(duration), label = "wallpaper quiet",
    )
    val lamp = animateFloatAsState(if (lit) 1f else 0f, tween(if (animate) 1100 else 0), label = "lamp")
    val brush = rememberBackdropBrush()
    // The glows' time, moved on 20 times a second: the drift is slow, so the steps do not
    // show, and the wallpaper costs a frame only that often (none while the app is away).
    // Where the drift starts, new at every launch.
    val time = remember { androidx.compose.runtime.mutableFloatStateOf(backdropChance.nextFloat() * 600f) }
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
        fun opacity(normal: Float, maximum: Float) =
            androidx.compose.ui.util.lerp(normal, maximum, strength.value) * quiet.value * (1f + GLOW_LAMP * lamp.value)
        val t = time.floatValue
        fun at(g: GlowDrift.Glow) = Offset(size.width * g.x, size.height * g.y)
        val v = GlowDrift.violet(t)
        val p = GlowDrift.side(t)
        val b = GlowDrift.blue(t)
        glow(top.value, if (dark) opacity(0.17f, 0.23f) else opacity(0.10f, 0.14f), at(v), size.width * v.r)
        glow(middle.value, if (dark) opacity(0.08f, 0.14f) else opacity(0.055f, 0.09f), at(p), size.width * p.r)
        glow(bottom.value, if (dark) opacity(0.15f, 0.20f) else opacity(0.09f, 0.12f), at(b), size.width * b.r)
    }
}

/** One glow: eased, dithered (no bands in the faint colours of a dark page). */
private fun DrawScope.glow(c: Color, alpha: Float, center: Offset, radius: Float) {
    val a = alpha * GLOW_STRENGTH
    if (a <= 0.001f) return
    val colors = IntArray(GLOW_FADE.size) { c.copy(alpha = a * GLOW_FADE[it]).toArgb() }
    val paint = android.graphics.Paint().apply {
        isDither = true
        shader = android.graphics.RadialGradient(
            center.x, center.y, radius, colors, GLOW_STOPS, android.graphics.Shader.TileMode.CLAMP,
        )
    }
    drawIntoCanvas { it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint) }
}

/** Where the glows of the wallpaper begin; a test that compares two runs makes it the same. */
internal var backdropChance: kotlin.random.Random = kotlin.random.Random.Default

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

/** How far the dots slide at the whole tilt of the phone, dp. */
internal const val DOT_LEAN_DP = 5f

/**
 * The wallpaper of every screen, still: a soft gradient, two wide glows in the colours of
 * the app icon (violet at the top left, blue at the bottom right) and a fine grid of dots,
 * each dot faintly taking the colour of the glow nearest to it. [bright] (0..1, animated as
 * the power level changes) makes it the wallpaper of Максимальный: the glows a little
 * stronger, a soft pink one at the right, the dots' colour a little deeper. With [tilt] the
 * dots lean a little with the phone; nothing else moves.
 */
@Composable
fun ArdttBackdrop(
    modifier: Modifier = Modifier,
    bright: androidx.compose.runtime.State<Float> = remember { androidx.compose.runtime.mutableFloatStateOf(0f) },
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
    val violetBright = if (dark) 0.19f else 0.12f
    val blueCalm = if (dark) 0.13f else 0.08f
    val blueBright = if (dark) 0.17f else 0.11f
    val pinkBright = if (dark) 0.08f else 0.05f
    // Dots: grey, tinted by the nearest glow; a little more with the bright wallpaper.
    val dotA = if (dark) 0.12f else 0.10f
    val dotBrightA = if (dark) 0.15f else 0.12f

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
    // The page with its glows, and the dots, each in a layer of its own: drawn again only
    // when the level changes, a list scrolling over them only puts the layers on the screen.
    val brush = rememberBackdropBrush()
    Box(modifier.fillMaxSize()) {
        androidx.compose.foundation.Canvas(
            Modifier
                .matchParentSize()
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .background(brush),
        ) {
            val k = bright.value.coerceIn(0f, 1f)
            val w = size.width
            val h = size.height
            fun glow(c: Color, alpha: Float, x: Float, y: Float, r: Float) {
                if (alpha <= 0.001f) return
                drawRect(Brush.radialGradient(listOf(c.copy(alpha = alpha), Color.Transparent), center = androidx.compose.ui.geometry.Offset(w * x, h * y), radius = w * r))
            }
            glow(violetHue, androidx.compose.ui.util.lerp(violetCalm, violetBright, k), 0.08f, 0.16f, 0.9f)
            glow(pinkHue, pinkBright * k, 1.0f, 0.42f, 0.6f)
            glow(blueHue, androidx.compose.ui.util.lerp(blueCalm, blueBright, k), 0.95f, 0.80f, 0.95f)
        }
        androidx.compose.foundation.layout.Spacer(
            Modifier
                .matchParentSize()
                .graphicsLayer {
                    // Moving the layer does not draw the dots again.
                    compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                    val d = dotShift.value
                    translationX = d.x * density
                    translationY = d.y * density
                }
                .drawWithCache {
                    val step = 22.dp.toPx()
                    val w = size.width
                    val h = size.height
                    val pts = buildList {
                        var y = step / 2f
                        while (y < h) {
                            var x = step / 2f
                            while (x < w) {
                                add(androidx.compose.ui.geometry.Offset(x, y))
                                x += step
                            }
                            y += step
                        }
                    }
                    val r = 2.2.dp.toPx()
                    onDrawBehind {
                        val k = bright.value.coerceIn(0f, 1f)
                        val a = androidx.compose.ui.util.lerp(dotA, dotBrightA, k)
                        // From the violet corner to the blue one, grey in between.
                        val tint = androidx.compose.ui.util.lerp(0.30f, 0.50f, k)
                        drawPoints(
                            pts, androidx.compose.ui.graphics.PointMode.Points,
                            Brush.linearGradient(
                                listOf(
                                    lerp(colors.onBackground, violetHue, tint).copy(alpha = a),
                                    colors.onBackground.copy(alpha = a * 0.85f),
                                    lerp(colors.onBackground, blueHue, tint).copy(alpha = a),
                                ),
                                start = androidx.compose.ui.geometry.Offset.Zero,
                                end = androidx.compose.ui.geometry.Offset(w, h),
                            ),
                            strokeWidth = r, cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        )
                    }
                },
        )
    }
}

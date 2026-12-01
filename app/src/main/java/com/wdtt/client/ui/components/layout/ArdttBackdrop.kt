package com.wdtt.client.ui.components.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import com.wdtt.client.ui.motion.parallax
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
 * The background of every screen: a soft gradient lit from the top, three wide glows in
 * the colours of the app icon (violet, pink, blue) and a fine grid of dots tinted by the
 * glow nearest to them. With «Параллакс» on ([tilt] not null) the glows and the
 * grid lie far behind the screen and slide against the screens as the phone tilts, the
 * glows deepest; the grid is what the eye follows, the glows give the depth.
 */
@Composable
fun ArdttBackdrop(
    modifier: Modifier = Modifier,
    tilt: androidx.compose.runtime.State<androidx.compose.ui.geometry.Offset>? = null,
) {
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    // The three colours of the app icon's neon, each a wide soft light.
    val violetHue = Color(0xFFB026FF)
    val blueHue = Color(0xFF3D5AFE)
    val pinkHue = Color(0xFFFF2BD6)
    val violet = violetHue.copy(alpha = if (dark) 0.20f else 0.13f)
    val blue = blueHue.copy(alpha = if (dark) 0.18f else 0.12f)
    val pink = pinkHue.copy(alpha = if (dark) 0.10f else 0.065f)
    // A light from above the screen: the page is brighter at the top, as if lit.
    val light = (if (dark) Color(0xFF8FA8FF) else Color.White).copy(alpha = if (dark) 0.07f else 0.55f)
    // The dots catch the colour of the light nearest to them.
    val dotA = if (dark) 0.16f else 0.13f
    val dotVio = lerp(colors.onBackground, violetHue, 0.55f).copy(alpha = dotA)
    val dotMid = colors.onBackground.copy(alpha = dotA * 0.75f)
    val dotBlue = lerp(colors.onBackground, blueHue, 0.55f).copy(alpha = dotA)
    Box(modifier.fillMaxSize().background(rememberBackdropBrush())) {
        androidx.compose.foundation.Canvas(
            Modifier.matchParentSize().parallax(tilt, com.wdtt.client.ui.motion.Parallax.BACK_GLOW_DP),
        ) {
            val w = size.width
            val h = size.height
            // Past the edges: the layer slides, the screen's edge never shows its end.
            val m = 24.dp.toPx()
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
                .parallax(tilt, com.wdtt.client.ui.motion.Parallax.BACK_GRID_DP)
                .drawWithCache {
                    val step = 22.dp.toPx()
                    val m = step * 2
                    val w = size.width
                    val h = size.height
                    val points = buildList {
                        var y = -m
                        while (y < h + m) {
                            var x = -m + step / 2f
                            while (x < w + m) {
                                add(androidx.compose.ui.geometry.Offset(x, y))
                                x += step
                            }
                            y += step
                        }
                    }
                    val r = 2.2.dp.toPx()
                    val tint = Brush.linearGradient(
                        listOf(dotVio, dotMid, dotBlue),
                        start = androidx.compose.ui.geometry.Offset(0f, 0f),
                        end = androidx.compose.ui.geometry.Offset(w, h),
                    )
                    onDrawBehind {
                        drawPoints(points, androidx.compose.ui.graphics.PointMode.Points, tint, strokeWidth = r, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    }
                },
        )
    }
}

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
 * The background of every screen: a soft gradient, two wide glows in the colours of the
 * app icon and a fine grid of dots. With «Параллакс» on ([tilt] not null) the glows and the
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
    val violet = Color(0xFFB026FF).copy(alpha = if (dark) 0.15f else 0.09f)
    val blue = Color(0xFF3D5AFE).copy(alpha = if (dark) 0.13f else 0.08f)
    val dot = colors.onBackground.copy(alpha = if (dark) 0.12f else 0.10f)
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
            drawRect(
                Brush.radialGradient(listOf(violet, Color.Transparent), center = androidx.compose.ui.geometry.Offset(w * 0.08f, h * 0.16f), radius = w * 0.9f),
                topLeft = from, size = all,
            )
            drawRect(
                Brush.radialGradient(listOf(blue, Color.Transparent), center = androidx.compose.ui.geometry.Offset(w * 0.95f, h * 0.8f), radius = w * 0.95f),
                topLeft = from, size = all,
            )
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
                    onDrawBehind {
                        drawPoints(points, androidx.compose.ui.graphics.PointMode.Points, dot, strokeWidth = r, cap = androidx.compose.ui.graphics.StrokeCap.Round)
                    }
                },
        )
    }
}

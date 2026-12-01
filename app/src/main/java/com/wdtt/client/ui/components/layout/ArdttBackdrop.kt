package com.wdtt.client.ui.components.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import com.wdtt.client.ui.motion.parallax
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.theme.ArdttAlpha
import com.wdtt.client.ui.theme.ArdttSize
import com.wdtt.client.ui.theme.isDarkSurface

/** Placement and size of one decorative glow orb. */
private data class GlowOrb(
    val alignment: Alignment,
    val offsetX: Dp,
    val offsetY: Dp,
    val size: Dp,
    val outlined: Boolean,
)

private object ArdttBackdropDefaults {
    val GlowOrbs = listOf(
        GlowOrb(Alignment.TopStart, (-86).dp, (-126).dp, 258.dp, outlined = true),
        GlowOrb(Alignment.CenterStart, (-44).dp, 28.dp, 146.dp, outlined = true),
        GlowOrb(Alignment.BottomEnd, 72.dp, 96.dp, 220.dp, outlined = false),
    )

    const val DarkTopBlend = 0.18f
    const val DarkBottomBlend = 0.72f
    const val LightTopBlend = 0.78f
    const val LightBottomBlend = 0.30f

    const val DarkPrimaryGlowAlpha = 0.04f
    const val DarkTertiaryGlowAlpha = 0.03f
    const val DarkBottomGlowAlpha = 0.028f

    const val LightPrimaryBlend = 0.72f
    const val LightTertiaryBlend = 0.74f
    const val LightSecondaryBlend = 0.70f
    const val LightPrimaryGlowAlpha = ArdttAlpha.Outline
    const val LightTertiaryGlowAlpha = ArdttAlpha.Contour
    const val LightSecondaryGlowAlpha = 0.14f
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
 * The background with «Параллакс» on: the same soft gradient, and over it two layers far
 * behind the screen that slide against the screens as the phone tilts ([tilt]): two wide
 * glows in the colours of the app icon, deepest, and a fine grid of dots, nearer. The
 * grid is what the eye follows; the glows give the depth.
 */
@Composable
fun ParallaxBackdrop(tilt: androidx.compose.runtime.State<androidx.compose.ui.geometry.Offset>, modifier: Modifier = Modifier) {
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

/** Soft gradient + glow orbs behind non-tunnel screens. */
@Composable
fun ArdttBackdrop(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    val baseBrush = rememberBackdropBrush()

    val glowColors = if (dark) {
        listOf(
            colors.primary.copy(alpha = ArdttBackdropDefaults.DarkPrimaryGlowAlpha),
            colors.tertiary.copy(alpha = ArdttBackdropDefaults.DarkTertiaryGlowAlpha),
            colors.primary.copy(alpha = ArdttBackdropDefaults.DarkBottomGlowAlpha),
        )
    } else {
        listOf(
            lerp(
                colors.primary,
                colors.primaryContainer,
                ArdttBackdropDefaults.LightPrimaryBlend,
            ).copy(alpha = ArdttBackdropDefaults.LightPrimaryGlowAlpha),
            lerp(
                colors.tertiary,
                colors.secondaryContainer,
                ArdttBackdropDefaults.LightTertiaryBlend,
            ).copy(alpha = ArdttBackdropDefaults.LightTertiaryGlowAlpha),
            lerp(
                colors.secondary,
                colors.primaryContainer,
                ArdttBackdropDefaults.LightSecondaryBlend,
            ).copy(alpha = ArdttBackdropDefaults.LightSecondaryGlowAlpha),
        )
    }
    val orbOutline = colors.outlineVariant.copy(alpha = ArdttAlpha.Fill)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseBrush),
    ) {
        ArdttBackdropDefaults.GlowOrbs.forEachIndexed { index, orb ->
            Box(
                modifier = Modifier
                    .align(orb.alignment)
                    .offset(x = orb.offsetX, y = orb.offsetY)
                    .size(orb.size)
                    .clip(CircleShape)
                    .background(glowColors[index])
                    .then(orbBorder(dark = dark, orb = orb, outline = orbOutline)),
            )
        }
    }
}

private fun orbBorder(dark: Boolean, orb: GlowOrb, outline: Color): Modifier = when {
    dark || !orb.outlined -> Modifier
    orb.alignment == Alignment.TopStart ->
        Modifier.border(ArdttSize.Border, outline, CircleShape)
    else ->
        Modifier.border(
            ArdttSize.Border,
            outline.copy(alpha = ArdttAlpha.Outline),
            CircleShape,
        )
}

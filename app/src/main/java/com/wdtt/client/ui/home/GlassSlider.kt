package com.wdtt.client.ui.home

import kotlin.math.abs
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.ui.platform.testTag
import kotlin.math.roundToInt

internal val SliderInset = 22.dp

// Keep Material's continuous input, keyboard handling and accessibility, with empty drawing slots.
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun TransparencySlider(value: Float, onValueChange: (Float) -> Unit, onValueChangeFinished: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val dragged by interactions.collectIsDraggedAsState()
    val colors = SliderDefaults.colors()
    val card = com.wdtt.client.ui.theme.liteCardColor()
    Box {
        GlassSlider(
            modifier = Modifier, fraction = { value }, held = pressed || dragged,
            trackColor = colors.inactiveTrackColor, surface = card, panel = card,
            stable = colors.activeTrackColor, balanced = colors.activeTrackColor,
        )
        Slider(
            value = value, onValueChange = onValueChange, onValueChangeFinished = onValueChangeFinished,
            modifier = Modifier.matchParentSize().testTag("transparency-slider"),
            interactionSource = interactions,
            thumb = { Box(Modifier.size(SliderInset * 2, 52.dp)) },
            track = { Box(Modifier.fillMaxWidth().height(8.dp)) },
        )
    }
}

@Composable
internal fun GlassSlider(
    modifier: Modifier,
    fraction: () -> Float,
    held: Boolean,
    trackColor: Color,
    surface: Color,
    panel: Color,
    stable: Color,
    balanced: Color,
    neon: List<Color> = emptyList(),
    flow: Float = 0f,
    halo: Float = 1f,
) {
    // Liquid glass on: while held, the thumb swells into a lens that magnifies the track.
    val glassOn = com.wdtt.client.ui.components.surface.LocalGlassBackdrop.current != null &&
        com.wdtt.client.ui.components.surface.LiquidGlass.refracts
    val trackLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val trackGlass = remember(trackLayer) { com.wdtt.client.ui.components.surface.GlassBackdrop(trackLayer) }
    val lift by animateFloatAsState(
        if (held) 1f else 0f,
        spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "lift",
    )
    val amount = lift.coerceIn(0f, 1f)
    val lens = if (glassOn) amount else 0f
    val pad = with(LocalDensity.current) { SliderInset.toPx() }
    BoxWithConstraints(
        modifier.fillMaxWidth().height(52.dp).onGloballyPositioned { trackGlass.origin = it.positionInRoot() },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val p = fraction()
            val g = (p * 2f).coerceIn(0f, 1f)
            val k = if (neon.isEmpty()) 0f else ((p - 0.5f) * 2f).coerceIn(0f, 1f)
            val base = lerp(stable, balanced, g)
            val blended = neon.map { lerp(balanced, it, k) }
            val cy = size.height / 2f
            val trackH = 8.dp.toPx()
            val left = pad
            val right = size.width - pad
            val x = left + (right - left) * p
            val r = CornerRadius(trackH / 2f)
            val drawTrack: androidx.compose.ui.graphics.drawscope.DrawScope.(Boolean) -> Unit = { withStops ->
                drawRoundRect(trackColor, Offset(left, cy - trackH / 2f), Size(right - left, trackH), r)
                val fillBrush = if (k > 0f) {
                    val period = (right - left).coerceAtLeast(1f)
                    Brush.linearGradient(
                        blended + blended.first(),
                        start = Offset(left + flow * period, 0f),
                        end = Offset(left + flow * period + period, 0f),
                        tileMode = TileMode.Repeated,
                    )
                } else Brush.linearGradient(listOf(base, base))
                if (k > 0f) {
                    drawRoundRect(neon[0].copy(alpha = 0.35f * k), Offset(left, cy - trackH), Size(x - left, trackH * 2), CornerRadius(trackH))
                }
                // Exactly up to the thumb: at the first stop there is nothing to fill (a minimum
                // width used to leave a stub that the glass thumb showed magnified).
                if (x - left > 0.5f) {
                    drawRoundRect(fillBrush, Offset(left, cy - trackH / 2f), Size(x - left, trackH), r)
                }
                // Balanced: a faint light band running along the fill.
                val bal = (1f - abs(p - 0.5f) * 2f).coerceIn(0f, 1f)
                if (neon.isNotEmpty() && bal > 0.01f && x - left > trackH) {
                    val fillW = x - left
                    val bx = left + ((flow * 1.6f) % 1.6f - 0.3f) * fillW
                    drawRoundRect(
                        Brush.horizontalGradient(
                            listOf(Color.Transparent, Color.White.copy(alpha = 0.38f * bal), Color.Transparent),
                            startX = bx - 28.dp.toPx(), endX = bx + 28.dp.toPx(),
                        ),
                        Offset(left, cy - trackH / 2f), Size(fillW, trackH), r,
                    )
                }
                if (withStops) for (i in 0..2) {
                    val sx = left + (right - left) * i / 2f
                    val passed = i / 2f <= p + 0.01f
                    drawCircle(if (passed) Color.White else trackColor.copy(alpha = 1f), 6.dp.toPx(), Offset(sx, cy), alpha = if (passed) 0.9f else 1f)
                    if (!passed) drawCircle(Color.Gray, 6.dp.toPx(), Offset(sx, cy), alpha = 0.35f)
                }
            }
            // While held with glass on, the track is also recorded for the lens to refract.
            // Explicit density and size: recording through this Canvas's own draw scope
            // would make it reference itself.
            val recDensity = androidx.compose.ui.unit.Density(density, fontScale)
            if (lens > 0.01f) {
                // The lens bends an opaque picture: the track over the card color.
                val cardBehind = lerp(surface, panel, k)
                trackLayer.record(recDensity, layoutDirection, androidx.compose.ui.unit.IntSize(size.width.toInt(), size.height.toInt())) {
                    drawRect(cardBehind)
                    // With the stop dots: the dot under the thumb shows magnified in its centre.
                    drawTrack(neon.isNotEmpty())
                }
            }
            drawTrack(neon.isNotEmpty())
            if (k > 0f) {
                drawCircle(
                    Brush.radialGradient(listOf(neon[0].copy(alpha = 0.55f * k), neon[1].copy(alpha = 0.2f * k), Color.Transparent), Offset(x, cy), 48.dp.toPx() * halo),
                    48.dp.toPx() * halo, Offset(x, cy),
                )
            }
        }
        // One capsule throughout the gesture, including on devices without refraction.
        val h = (33f + 17f * amount).dp
        val w = (50f + 26f * amount).dp
        val shape = RoundedCornerShape(50)
        val white = 1f - if (glassOn) lens else 0.55f * amount
        Box(
            Modifier
                .offset {
                    val track = constraints.maxWidth - 2 * pad
                    val cx = pad + track * fraction()
                    IntOffset((cx - w.toPx() / 2f).roundToInt(), ((constraints.maxHeight - h.toPx()) / 2f).roundToInt())
                }
                .size(w, h)
                .shadow((4f + 4f * amount).dp, shape)
                .background(Color.White.copy(alpha = white), shape),
        ) {
            if (lens > 0.01f) {
                val dark = com.wdtt.client.ui.theme.isDarkSurface()
                com.wdtt.client.ui.components.surface.LiquidGlassPanel(
                    backdrop = trackGlass,
                    cornerRadius = h / 2,
                    tint = (if (dark) Color.White.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.10f)),
                    dark = dark,
                    // A steep rim that bends the track at the rounded ends. Across the top and
                    // bottom edges it bends only a little, so the track colour is not pulled
                    // up to them as a band; no colour split.
                    bezel = h * 0.22f,
                    depth = h * 0.42f,
                    zoom = 0f,
                    fringe = 0f, steepRim = true, dispersion = 0f,
                    verticalBend = PowerThumbVerticalBend,
                    blur = 0.dp,
                    underlay = lerp(surface, panel, ((fraction() - 0.5f) * 2f).coerceIn(0f, 1f)),
                    modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = lens.coerceIn(0f, 1f) },
                ) {}
            }
        }
    }
}

package com.wdtt.client.ui.home

import com.wdtt.client.ui.components.control.GrooveRim
import com.wdtt.client.ui.welcome.lifted
import com.wdtt.client.ui.components.control.drawGroove
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.abs
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlin.math.roundToInt

internal val SliderInset = 22.dp

// Keep Material's continuous input, keyboard handling and accessibility, with empty drawing slots.
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun TransparencySlider(value: Float, onValueChange: (Float) -> Unit, onValueChangeFinished: () -> Unit) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val dragged by interactions.collectIsDraggedAsState()
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    val lastNotch = remember { androidx.compose.runtime.mutableIntStateOf(-1) }
    val colors = SliderDefaults.colors()
    val card = com.wdtt.client.ui.theme.liteCardColor()
    val accent = if (com.wdtt.client.ui.LocalSimpleMode.current) colors.activeTrackColor
        else com.wdtt.client.ui.components.control.LocalLevelAccent.current.takeIf { it != androidx.compose.ui.graphics.Color.Unspecified } ?: colors.activeTrackColor
    Box {
        GlassSlider(
            modifier = Modifier, fraction = { value }, held = pressed || dragged,
            trackColor = { colors.inactiveTrackColor }, surface = card, panel = card,
            // As the switches beside it: the colour of the level.
            stable = accent, balanced = accent,
        )
        Slider(
            value = value,
            onValueChange = { next ->
                if (dragged) {
                    val notch = (next * NOTCHES).roundToInt()
                    if (lastNotch.intValue != notch && lastNotch.intValue >= 0) {
                        haptics.perform(com.wdtt.client.ui.motion.Haptic.Detent, notchStrength(0.5f))
                    }
                    lastNotch.intValue = notch
                }
                onValueChange(next)
            },
            onValueChangeFinished = {
                lastNotch.intValue = -1
                onValueChangeFinished()
            },
            modifier = Modifier.matchParentSize().testTag("transparency-slider").semantics { contentDescription = "Прозрачность" },
            interactionSource = interactions,
            thumb = { Box(Modifier.size(SliderInset * 2, 52.dp)) },
            track = { Box(Modifier.fillMaxWidth().height(10.dp)) },
        )
    }
}

@Composable
internal fun GlassSlider(
    modifier: Modifier,
    fraction: () -> Float,
    held: Boolean,
    trackColor: () -> Color,
    surface: Color,
    panel: Color,
    stable: Color,
    balanced: Color,
    neon: List<Color> = emptyList(),
    // Read while drawing: the running light does not compose the slider again.
    flow: () -> Float = { 0f },
    halo: () -> Float = { 1f },
    growOnPress: Boolean = true,
) {
    val dark = com.wdtt.client.ui.theme.isDarkSurface()
    val edge = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
    val glassOn = com.wdtt.client.ui.components.surface.LocalGlassBackdrop.current != null
    val trackLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val trackGlass = remember(trackLayer) { com.wdtt.client.ui.components.surface.GlassBackdrop(trackLayer) }
    // With glass on the thumb is always a glass capsule; holding it activates refraction.
    val lens by animateFloatAsState(if (glassOn) 1f else 0f, spring(dampingRatio = 0.62f, stiffness = 420f), label = "lens")
    val lift by animateFloatAsState(
        if (glassOn && held) 1f else 0f,
        spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "lift",
    )
    val pad = with(LocalDensity.current) { SliderInset.toPx() }
    BoxWithConstraints(
        modifier.fillMaxWidth().height(54.dp).onGloballyPositioned { trackGlass.origin = it.positionInRoot() },
    ) {
        Canvas(Modifier.matchParentSize()) {
            val p = fraction()
            val g = (p * 2f).coerceIn(0f, 1f)
            val k = if (neon.isEmpty()) 0f else ((p - 0.5f) * 2f).coerceIn(0f, 1f)
            val base = lerp(stable, balanced, g)
            val blended = neon.map { lerp(balanced, it, k) }
            val cy = size.height / 2f
            val trackH = 10.dp.toPx()
            val left = pad
            val right = size.width - pad
            val x = left + (right - left) * p
            val r = CornerRadius(trackH / 2f)
            val drawTrack: androidx.compose.ui.graphics.drawscope.DrawScope.(Boolean) -> Unit = track@{ withStops ->
                if (right - left <= trackH) return@track
                val top = cy - trackH / 2f
                val outline = androidx.compose.ui.graphics.Path().apply {
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(left, top, right, top + trackH, r))
                }
                clipPath(outline) {
                    drawRect(lerp(surface, panel, k))
                    val rim = GrooveRim.toPx()
                    val inner = androidx.compose.ui.graphics.Path().apply {
                        addRoundRect(androidx.compose.ui.geometry.RoundRect(
                            left + rim, top + rim, right - rim, top + trackH - rim,
                            CornerRadius(trackH / 2f - rim),
                        ))
                    }
                    clipPath(inner) {
                        val fillBrush = if (k > 0f) {
                            val period = (right - left).coerceAtLeast(1f)
                            Brush.linearGradient(
                                blended + blended.first(),
                                start = Offset(left + flow() * period, 0f),
                                end = Offset(left + flow() * period + period, 0f),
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
                            val bx = left + ((flow() * 1.6f) % 1.6f - 0.3f) * fillW
                            drawRoundRect(
                                Brush.horizontalGradient(
                                    listOf(Color.Transparent, Color.White.copy(alpha = 0.38f * bal), Color.Transparent),
                                    startX = bx - 28.dp.toPx(), endX = bx + 28.dp.toPx(),
                                ),
                                Offset(left, cy - trackH / 2f), Size(fillW, trackH), r,
                            )
                        }
                    }
                    inset(left, top) { drawGroove(edge, dark) }
                }
                if (withStops) for (i in 0..2) {
                    val sx = left + (right - left) * i / 2f
                    val passed = i / 2f <= p + 0.01f
                    // The mark under the lens is covered by the glass and drawn over it (lensMarks).
                    val visibility = ((abs(sx - x) - pad) / trackH).coerceIn(0f, 1f)
                    if (visibility == 0f) continue
                    levelMark(sx, cy + trackH, 1.5.dp.toPx(), 5.dp.toPx(), edge, visibility * if (passed) 0.5f else 0.3f)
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
                    drawTrack(false)
                }
            }
            drawTrack(neon.isNotEmpty())
            if (k > 0f) {
                val reach = 48.dp.toPx() * halo()
                drawCircle(
                    Brush.radialGradient(listOf(neon[0].copy(alpha = 0.55f * k), neon[1].copy(alpha = 0.2f * k), Color.Transparent), Offset(x, cy), reach),
                    reach, Offset(x, cy),
                )
            }
            val solid = 1f - lens
            if (solid > 0.01f) {
                drawCircle(Color.Black.copy(alpha = 0.12f * solid), 22.5.dp.toPx(), Offset(x, cy + 2.25.dp.toPx()))
                // The thumb itself takes the level color: blue → green, then a light core in a neon ring.
                drawCircle(lerp(base, Neon.NightText, k), 21.dp.toPx(), Offset(x, cy), alpha = solid)
                drawCircle(Color.White, 18.75.dp.toPx(), Offset(x, cy), alpha = 0.9f * (1f - k) * solid, style = Stroke(3.dp.toPx()))
                if (k > 0f) {
                    drawCircle(Brush.sweepGradient(blended + blended.first(), Offset(x, cy)), 18.75.dp.toPx(), Offset(x, cy), alpha = k * solid, style = Stroke(4.5.dp.toPx()))
                }
                drawCircle(Color.White, 6.dp.toPx(), Offset(x, cy), alpha = 0.85f * (1f - k) * solid)
            }
        }
        // Liquid glass lens: a capsule that bends the track along its rim (the fill wraps
        // around the edge, the background is squeezed into a bright band) and magnifies the middle.
        if (lens > 0.01f) {
            val growth = if (growOnPress) lift else 0f
            val h = (45f + 3f * growth).dp * 1.1f
            val w = h * (1.4f + 0.12f * growth)
            val track = constraints.maxWidth - 2 * pad
            SliderLens(
                trackGlass, h, lift, lens,
                remember(surface, panel, fraction) { { lerp(surface, panel, ((fraction() - 0.5f) * 2f).coerceIn(0f, 1f)) } },
                Modifier
                    .offset {
                        val cx = pad + track * fraction()
                        IntOffset((cx - w.toPx() / 2f).roundToInt(), ((constraints.maxHeight - h.toPx()) / 2f).roundToInt())
                    }
                    .size(w, h),
                growOnPress = growOnPress,
            ) {
                if (neon.isNotEmpty()) Canvas(Modifier.matchParentSize()) {
                    val p = fraction()
                    val level = lerp(lerp(stable, balanced, (p * 2f).coerceIn(0f, 1f)), neon[0], ((p - 0.5f) * 2f).coerceIn(0f, 1f))
                    lensMarks(p, track, lift, level)
                }
            }
        }
    }
}

/** A level mark under the track: a small capsule. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.levelMark(
    x: Float, cy: Float, width: Float, length: Float, color: Color, alpha: Float,
) = drawRoundRect(color, Offset(x - width / 2f, cy), Size(width, length), CornerRadius(width / 2f), alpha = alpha)

/**
 * The level mark under the lens, in the level [color]: magnified, as through the glass, but
 * drawn over it. In the picture the lens bends, the rim showed it a second time as a dash on
 * the bottom edge and smeared it into a hook on the way. Fades out before it reaches the rim.
 */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.lensMarks(p: Float, track: Float, lift: Float, color: Color) {
    val zoom = 1f + 0.08f * lift
    val top = center.y + 10.dp.toPx() * zoom
    val length = 7.dp.toPx() * zoom
    // Half the width of the capsule at the mark's lower end, less the bright rim.
    val r = size.height / 2f
    val down = (top + length - center.y).coerceAtMost(r)
    val reach = size.width / 2f - r + kotlin.math.sqrt(r * r - down * down) - 3.dp.toPx()
    for (i in 0..2) {
        val dx = track * (i / 2f - p) * zoom
        val visibility = ((reach - abs(dx)) / 8.dp.toPx()).coerceIn(0f, 1f)
        if (visibility > 0f) levelMark(center.x + dx, top, 2.dp.toPx() * zoom, length, color, visibility)
    }
}

/** In the welcome film the lens hangs this much, dp, over its track. */
private const val LENS_LIFT = 6f

@Composable
internal fun SliderLens(
    trackGlass: com.wdtt.client.ui.components.surface.GlassBackdrop,
    h: androidx.compose.ui.unit.Dp,
    lift: Float,
    lens: Float,
    /** The colour under the track, read while drawing. */
    surface: () -> Color,
    modifier: Modifier,
    growOnPress: Boolean = true,
    /** Corner radius at most; a capsule by default. */
    corner: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Infinity,
    /** Share of the rim bend at the left and right ends, see [com.wdtt.client.ui.components.surface.LiquidGlassPanel]. */
    sideBend: Float = 1f,
    /** Drawn over the glass, not bent by it. */
    content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit = {},
) {
    val dark = com.wdtt.client.ui.theme.isDarkSurface()
    val radius = minOf(h / 2, corner)
    // The rim is that of a capsule: a lens grown to two lines of text keeps it as narrow, so it
    // does not fold the lines at its top and bottom edges.
    val rim = radius * 2
    Box(
        modifier.lifted(LENS_LIFT).shadow((2f + 5f * (if (growOnPress) lift else 0f)).dp * lens, RoundedCornerShape(radius), ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f)),
    ) {
        com.wdtt.client.ui.components.surface.LiquidGlassPanel(
            backdrop = trackGlass,
            lensing = com.wdtt.client.ui.components.surface.heldLensing(lift),
            cornerRadius = radius,
            tint = (if (dark) Color.White.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.10f)),
            dark = dark,
            // A steep rim that bends the track at the rounded ends. Across the top and
            // bottom edges it bends only a little, so the track colour is not pulled
            // up to them as a band. Colour splits only while lifted.
            bezel = rim * 0.22f,
            depth = rim * 0.42f,
            zoom = 0.04f,
            fringe = 0f, steepRim = true, dispersion = 0f,
            verticalBend = PowerThumbVerticalBend, sideBend = sideBend,
            blur = 0.dp,
            underlay = surface,
            modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = lens.coerceIn(0f, 1f) },
            content = content,
        )
    }
}

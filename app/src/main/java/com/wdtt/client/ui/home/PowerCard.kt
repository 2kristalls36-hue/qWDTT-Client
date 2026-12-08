package com.wdtt.client.ui.home

import com.wdtt.client.ui.festive.frost
import com.wdtt.client.ui.festive.snowCap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.wdtt.client.ui.theme.liteCard
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wdtt.client.lite.PowerLevel
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.sqrt
import com.wdtt.client.ui.motion.magnetTo
import kotlin.math.roundToInt

private const val LOCK_HINT = "Изменение мощности доступно после отключения."

/**
 * Power card: level title, three-stop slider, description. At the maximum level the card
 * turns into a neon panel: a night one in the dark theme, a light lavender one with a
 * neon title in the light theme.
 * While [locked] the slider ignores input and shows why.
 */
@Composable
fun PowerCard(
    level: PowerLevel,
    locked: Boolean,
    onLevelChange: (PowerLevel) -> Unit,
    modifier: Modifier = Modifier,
    // Thumb position 0..1 drives every color, so dragging blends them continuously:
    // blue → green on the first half, green → neon night panel on the second.
    // Hoisted so the connect button can blend with it.
    pos: Animatable<Float, androidx.compose.animation.core.AnimationVector1D> = remember { Animatable(level.ordinal / 2f) },
) {
    val colors = levelColors(level)
    val scheme = MaterialTheme.colorScheme
    val k = ((pos.value - 0.5f) * 2f).coerceIn(0f, 1f)
    val titleBlend = lerp(levelColors(PowerLevel.Stable).accent, levelColors(PowerLevel.Balanced).accent, (pos.value * 2f).coerceIn(0f, 1f))
    val night = neonPanel()
    val cardColor = lerp(com.wdtt.client.ui.theme.liteCardColor(), night.panel, k)
    // Text switches to night colors faster than the panel darkens, so it never sits
    // grey-on-grey in the middle of the blend.
    val tk = ((k - 0.3f) / 0.2f).coerceIn(0f, 1f)
    val textMuted = lerp(scheme.onSurfaceVariant, night.muted, tk)
    val textFaint = lerp(scheme.outline, night.faint, tk)
    val shape = com.wdtt.client.ui.components.layout.fitShape(24.dp)
    val festive = com.wdtt.client.ui.festive.LocalFestive.current.active
    // Where the thumb is, in card coordinates: the neon light of the maximum level comes from it.
    var cardRoot by remember { mutableStateOf(Offset.Zero) }
    val puck = remember { PuckAnchor() }

    Box(
        modifier
            .fillMaxWidth()
            .onGloballyPositioned { cardRoot = it.positionInRoot() }
            .snowCap(com.wdtt.client.ui.components.layout.fitRadius(24.dp), seed = 3)
            // Frosted like the other cards; the night panel of the maximum level is solid,
            // the light one keeps a little of the frost.
            .liteCard(shape, cardColor, glass = 1f - k * (if (night.dark) 1f else 0.6f))
            .frost(seed = 3)
            .then(
                when {
                    k <= 0.01f || festive -> Modifier
                    night.dark -> Modifier.border(1.dp, colors.neon[1].copy(alpha = 0.45f * k), shape)
                    // Light: the gradient of the brand mark along the edge.
                    else -> Modifier.border(1.dp, Brush.linearGradient(Neon.Brand.map { it.copy(alpha = 0.55f * k) }), shape)
                },
            ),
    ) {
        if (k > 0.01f && !festive) NeonAura(colors.neon, k * (if (night.dark) 1f else 0.7f)) { puck.center(pos.value) - cardRoot }
        Column(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "МОЩНОСТЬ",
                style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold),
                color = textFaint,
            )
            AnimatedContent(
                targetState = level,
                transitionSpec = {
                    (fadeIn(tween(200)) + slideInVertically(tween(200)) { -it / 3 }) togetherWith
                        (fadeOut(tween(140)) + slideOutVertically(tween(140)) { it / 3 })
                },
                label = "title",
            ) { l ->
                if (l == PowerLevel.Maximum) NeonTitle(l.title, colors.neon, night, festive)
                else SheenTitle(l.title, titleBlend, (1f - abs(pos.value - 0.5f) * 2f).coerceIn(0f, 1f))
            }
            PowerSlider(
                puck = puck,
                level = level,
                pos = pos,
                neon = colors.neon,
                locked = locked,
                trackColor = lerp(com.wdtt.client.ui.theme.liteInsetColor(), night.track, k),
                panel = night.panel,
                onLevelChange = onLevelChange,
            )
            AnimatedVisibility(
                visible = locked,
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically(),
            ) {
                Text(LOCK_HINT, style = MaterialTheme.typography.bodySmall, color = textFaint)
            }
            AnimatedContent(
                targetState = level,
                // The old description dissolves, then the new one fades in; the height eases.
                transitionSpec = {
                    (fadeIn(tween(420, delayMillis = 180)) togetherWith fadeOut(tween(260)))
                        .using(androidx.compose.animation.SizeTransform(clip = false) { _, _ -> tween(380) })
                },
                label = "desc",
            ) { l ->
                Text(
                    l.description,
                    style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp),
                    color = textMuted,
                )
            }
        }
    }
}

/**
 * Level title; at the balanced level a soft light sheen passes over it now and then
 * ([strength] 0..1 fades it in as the thumb nears the middle).
 */
@Composable
private fun SheenTitle(text: String, color: Color, strength: Float) {
    val style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp)
    // Out of view (another tab) the title rests without the sheen.
    if (strength <= 0.01f || !com.wdtt.client.ui.motion.LocalScreenShown.current) {
        Text(text, style = style, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
        return
    }
    val motion = rememberMotionScale()
    // One pass every ~4 s: the band crosses in the first 40%, then rests.
    val p by com.wdtt.client.ui.motion.loopWhileShown((4200 / motion.coerceAtLeast(0.05f)).toInt(), "sheen")
    val width = with(LocalDensity.current) { 260.dp.toPx() }
    val x = (p / 0.4f).coerceAtMost(1.2f) * width * 1.6f - width * 0.4f
    val light = lerp(color, Color.White, 0.55f * strength)
    val brush = Brush.linearGradient(
        0f to color, 0.42f to color, 0.5f to light, 0.58f to color, 1f to color,
        start = Offset(x - width * 0.5f, 0f), end = Offset(x + width * 0.5f, 0f),
    )
    Text(text, style = style.copy(brush = brush), maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/**
 * Dark theme: a near-white title with a thin flowing neon outline and a soft glow.
 * Light theme: the title itself is filled with the flowing neon of the brand mark.
 */
@Composable
private fun NeonTitle(text: String, neon: List<Color>, night: NeonPanel, festive: Boolean) {
    val motion = rememberMotionScale()
    val shift by com.wdtt.client.ui.motion.loopWhileShown((2600 / motion).toInt(), "neonShift")
    val pulse by com.wdtt.client.ui.motion.loopWhileShown(
        (1600 / motion).toInt(), "neonPulse",
        easing = androidx.compose.animation.core.FastOutSlowInEasing, repeat = RepeatMode.Reverse,
    )
    val period = with(LocalDensity.current) { 220.dp.toPx() }
    // On a light panel the pale cyan of the neon does not read as text: the brand colours.
    val flow = if (night.dark || festive) neon else Neon.Brand
    val brush = remember(shift, flow) {
        Brush.linearGradient(
            colors = flow + flow.first(),
            start = Offset(shift * period, 0f),
            end = Offset(shift * period + period, 0f),
            tileMode = TileMode.Repeated,
        )
    }
    val base = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.2).sp)
    if (!night.dark) {
        Text(
            text,
            style = base.copy(brush = brush, shadow = Shadow(flow[0].copy(alpha = 0.22f + 0.18f * pulse), blurRadius = 10f + 8f * pulse)),
            maxLines = 1,
        )
        return
    }
    Box {
        Text(
            text,
            style = base.copy(
                brush = brush,
                drawStyle = Stroke(width = with(LocalDensity.current) { 2.4.dp.toPx() }),
                shadow = Shadow(neon[1].copy(alpha = 0.5f + 0.3f * pulse), blurRadius = 14f + 10f * pulse),
            ),
            maxLines = 1,
        )
        Text(text, style = base.copy(color = Neon.NightText), maxLines = 1)
    }
}

/**
 * Neon light of the maximum level, coming from the thumb: the colours turn slowly around
 * it and fade with the distance from it. Follows the thumb while it is dragged.
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.NeonAura(neon: List<Color>, strength: Float, source: () -> Offset) {
    val motion = rememberMotionScale()
    val angle by com.wdtt.client.ui.motion.loopWhileShown((9000 / motion).toInt(), "aura", to = 360f)
    Canvas(
        Modifier
            .matchParentSize()
            .graphicsLayer {
                alpha = 0.34f * strength
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
            },
    ) {
        val c = source()
        val reach = size.maxDimension * 1.6f
        rotate(angle, c) {
            drawCircle(Brush.sweepGradient(neon + neon.first(), c), radius = reach, center = c)
        }
        drawRect(
            Brush.radialGradient(
                0f to Color.Black, 0.25f to Color.Black.copy(alpha = 0.7f), 1f to Color.Transparent,
                center = c, radius = size.maxDimension * 0.85f,
            ),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn,
        )
    }
}

/** Reach of each stop's pull, as a share of the track. */
private const val MAGNET_RADIUS = 0.13f

/** Inside this the thumb is caught and stays on the stop. */
private const val MAGNET_CAPTURE = 0.035f

/**
 * Magnet while dragging. Entering the reach, the thumb lags the finger a little; the
 * closer it gets, the faster it is drawn in (distance ~ sqrt), until it is caught on
 * the stop. Leaving, the same curve: it holds, then breaks free.
 */
internal fun magnet(f: Float): Float {
    val stop = (f * 2f).roundToInt() / 2f
    val d = f - stop
    val x = abs(d)
    if (x >= MAGNET_RADIUS) return f
    if (x <= MAGNET_CAPTURE) return stop
    val u = (x - MAGNET_CAPTURE) / (MAGNET_RADIUS - MAGNET_CAPTURE)
    return stop + kotlin.math.sign(d) * MAGNET_RADIUS * sqrt(u)
}

/**
 * Three-stop slider. The thumb follows the finger exactly while dragging, the level
 * (title, colors) switches when the nearest stop changes, and on release the thumb
 * glides to the stop. Tapping anywhere on the track jumps to the nearest stop.
 */
/** Slider geometry in root coordinates, for whatever follows the thumb. */
private class PuckAnchor {
    var origin by mutableStateOf(Offset.Zero)
    var width by mutableFloatStateOf(0f)
    var height by mutableFloatStateOf(0f)
    var pad = 0f
    fun center(p: Float): Offset = origin + Offset(pad + (width - 2 * pad) * p, height / 2f)
}

@Composable
private fun PowerSlider(
    puck: PuckAnchor,
    level: PowerLevel,
    pos: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>,
    neon: List<Color>,
    locked: Boolean,
    trackColor: Color,
    /** The card colour the maximum level turns to (the lens bends the track over it). */
    panel: Color,
    onLevelChange: (PowerLevel) -> Unit,
) {
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    val scope = rememberCoroutineScope()
    val stable = levelColors(PowerLevel.Stable).accent
    val balanced = levelColors(PowerLevel.Balanced).accent
    // The card behind the track (the lens bends an opaque picture of both).
    val surface = com.wdtt.client.ui.theme.liteCardColor()
    var dragging by remember { mutableStateOf(false) }
    var caught by remember { mutableStateOf(-1) }
    // Read through state: gesture handlers outlive recompositions.
    val magnetOn by androidx.compose.runtime.rememberUpdatedState(com.wdtt.client.ui.motion.LocalMagnetEnabled.current)
    var pressed by remember { mutableStateOf(false) }
    // Liquid glass on: while held, the thumb swells into a lens that magnifies the track.
    val glassOn = com.wdtt.client.ui.components.surface.LocalGlassBackdrop.current != null
    val trackLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val trackGlass = remember(trackLayer) { com.wdtt.client.ui.components.surface.GlassBackdrop(trackLayer) }
    // With glass on the thumb is always a glass capsule; holding it lifts and enlarges it.
    val lens by animateFloatAsState(if (glassOn) 1f else 0f, spring(dampingRatio = 0.62f, stiffness = 420f), label = "lens")
    val lift by animateFloatAsState(
        if (glassOn && !locked && (pressed || dragging)) 1f else 0f,
        spring(dampingRatio = 0.62f, stiffness = 420f),
        label = "lift",
    )
    LaunchedEffect(level, dragging) {
        if (!dragging) pos.magnetTo(level.ordinal / 2f, enabled = magnetOn)
    }
    val motion = rememberMotionScale()
    val flow by com.wdtt.client.ui.motion.loopWhileShown((2400 / motion).toInt(), "sliderFlow")
    val halo by com.wdtt.client.ui.motion.loopWhileShown(
        900, "sliderHalo", from = 0.85f, to = 1.1f,
        easing = androidx.compose.animation.core.FastOutSlowInEasing, repeat = RepeatMode.Reverse,
    )
    val alpha by animateFloatAsState(if (locked) 0.45f else 1f, tween(300), label = "lock")
    var widthPx by remember { mutableFloatStateOf(1f) }
    // Track ends inset so the (large) thumb stays inside the card at both stops.
    val pad = with(LocalDensity.current) { 22.dp.toPx() }

    // Gesture handlers live across level changes (keyed on Unit), so a drag is never
    // cut off when the level switches under the finger; they read the latest values here.
    val currentLevel by rememberUpdatedState(level)
    val currentOnChange by rememberUpdatedState(onLevelChange)
    var lastNotch by remember { mutableIntStateOf(-1) }
    var lastFrac by remember { mutableFloatStateOf(-1f) }
    fun fracAt(x: Float) = ((x - pad) / (widthPx - 2 * pad)).coerceIn(0f, 1f)
    fun select(frac: Float) {
        val next = PowerLevel.fromIndex((frac * 2).roundToInt())
        if (next != currentLevel) {
            // Felt where the thumb passes the level's point, not here at the halfway.
            currentOnChange(next)
        }
    }
    fun settle() {
        dragging = false
        val stop = (pos.value * 2).roundToInt() / 2f
        select(stop)
        scope.launch { pos.magnetTo(stop, enabled = magnetOn, onContact = { feelStop(haptics, (stop * 2).roundToInt()) }) }
    }

    BoxWithConstraints(
        Modifier
            .testTag("power-slider")
            .fillMaxWidth()
            .height(52.dp)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .onGloballyPositioned {
                trackGlass.origin = it.positionInRoot()
                puck.origin = it.positionInRoot()
                puck.width = it.size.width.toFloat()
                puck.height = it.size.height.toFloat()
                puck.pad = pad
            }
            // Fade without an offscreen buffer: one would clip the glass thumb where it
            // reaches past these bounds (at the end stops).
            .graphicsLayer {
                this.alpha = alpha
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.ModulateAlpha
            }
            .semantics {
                stateDescription = level.title
                progressBarRangeInfo = ProgressBarRangeInfo(level.ordinal.toFloat(), 0f..2f, steps = 1)
                if (locked) disabled() else setProgress { v -> select(v / 2f); true }
            }
            .then(
                if (locked) Modifier else Modifier
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                pressed = true
                                tryAwaitRelease()
                                pressed = false
                            },
                        ) { o ->
                            val f = fracAt(o.x)
                            select(f)
                            scope.launch {
                                pos.magnetTo((f * 2).roundToInt() / 2f, enabled = magnetOn, onContact = { feelStop(haptics, (f * 2).roundToInt()) })
                            }
                        }
                    }
                    .pointerInput(Unit) {
                        detectHorizontalDragGestures(
                            onDragStart = { o -> dragging = true; lastNotch = -1; lastFrac = fracAt(o.x) },
                            onDragEnd = { settle() },
                            onDragCancel = { settle() },
                        ) { change, _ ->
                            val f = fracAt(change.position.x)
                            val shown = if (magnetOn) magnet(f) else f
                            val stop = (f * 2).roundToInt()
                            if (abs(f - stop / 2f) > MAGNET_RADIUS) caught = -1
                            // A level is felt where the thumb passes its point.
                            val passed = (0..2).firstOrNull { i -> passes(lastFrac, f, i / 2f) }
                            if (passed != null && caught != passed) {
                                caught = passed
                                feelStop(haptics, passed)
                            } else {
                                // Notches all along the track, felt only while the thumb moves:
                                // each a little firmer than the one before towards the top.
                                val notch = (f * NOTCHES).roundToInt()
                                if (notch != lastNotch) {
                                    if (lastNotch >= 0 && notch % (NOTCHES / 2) != 0) {
                                        haptics.perform(com.wdtt.client.ui.motion.Haptic.Detent, notchStrength(f))
                                    }
                                    lastNotch = notch
                                }
                            }
                            lastFrac = f
                            scope.launch { pos.snapTo(shown) }
                            select(f)
                        }
                    }
            ),
    ) {
        Canvas(Modifier.matchParentSize()) {
            val p = pos.value
            val g = (p * 2f).coerceIn(0f, 1f)
            val k = ((p - 0.5f) * 2f).coerceIn(0f, 1f)
            val base = lerp(stable, balanced, g)
            val blended = neon.map { lerp(balanced, it, k) }
            val cy = size.height / 2f
            val trackH = 10.dp.toPx()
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
                if (bal > 0.01f && x - left > trackH) {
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
                    drawTrack(true)
                }
            }
            drawTrack(true)
            if (k > 0f) {
                drawCircle(
                    Brush.radialGradient(listOf(neon[0].copy(alpha = 0.55f * k), neon[1].copy(alpha = 0.2f * k), Color.Transparent), Offset(x, cy), 48.dp.toPx() * halo),
                    48.dp.toPx() * halo, Offset(x, cy),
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
            val dark = com.wdtt.client.ui.theme.isDarkSurface()
            // 1.5× the former 30 dp capsule. Held, it grows only a little: at the end stops
            // it must still fit inside the card (track inset + card padding ≈ 42 dp each side).
            val h = (45f + 3f * lift).dp
            val w = h * (1.4f + 0.12f * lift)
            val density = LocalDensity.current
            Box(
                Modifier
                    .offset {
                        val track = widthPx - 2 * pad
                        val cx = pad + track * pos.value
                        IntOffset((cx - w.toPx() / 2f).roundToInt(), ((constraints.maxHeight - h.toPx()) / 2f).roundToInt())
                    }
                    .size(w, h)
                    .shadow((2f + 5f * lift).dp * lens, RoundedCornerShape(50), ambientColor = Color.Black.copy(alpha = 0.3f), spotColor = Color.Black.copy(alpha = 0.3f)),
            ) {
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
                    zoom = 0.04f,
                    fringe = 0f, steepRim = true, dispersion = 0f,
                    verticalBend = PowerThumbVerticalBend,
                    blur = 0.dp,
                    underlay = lerp(surface, panel, ((pos.value - 0.5f) * 2f).coerceIn(0f, 1f)),
                    modifier = Modifier.fillMaxSize().graphicsLayer { this.alpha = lens.coerceIn(0f, 1f) },
                ) {}
            }
        }
    }
}

/** Share of the thumb lens bend across its top and bottom edges (see LiquidGlassPanel). */
internal const val PowerThumbVerticalBend = 0.45f

/** A stop of the power slider is felt the stronger, the higher the level: light, medium, full. */
internal fun levelStrength(stop: Int): Float = when (stop.coerceIn(0, 2)) {
    0 -> 0.45f
    1 -> 0.7f
    else -> 1f
}

/** Notches along the whole track (twenty between two levels): felt as a steady roll, not as steps. */
internal const val NOTCHES = 40

/**
 * A notch at [f] along the track: already clear at the bottom, firmer the higher the power,
 * short of full at the top.
 */
internal fun notchStrength(f: Float): Float = 0.32f + 0.5f * f.coerceIn(0f, 1f)

/** The thumb went from [from] to [to] across (or onto) the point [at]; the ends count when reached. */
internal fun passes(from: Float, to: Float, at: Float): Boolean {
    if (from < 0f || from == to) return false
    if (to == at) return from != at
    return (from - at) * (to - at) < 0f
}

/** A level reached: a swell that ends in a click, longer and firmer the higher the level. */
internal fun feelStop(haptics: com.wdtt.client.ui.motion.AppHaptics, stop: Int) {
    haptics.perform(com.wdtt.client.ui.motion.Haptic.Level, levelStrength(stop))
}

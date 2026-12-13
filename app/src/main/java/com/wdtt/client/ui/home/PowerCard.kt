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
import com.wdtt.client.ui.motion.settleTo
import kotlin.math.roundToInt

private const val LOCK_HINT = "Изменение режима доступно после отключения."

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
        if (k > 0.01f && !festive && !com.wdtt.client.ui.LocalSimpleMode.current) NeonAura(colors.neon, k * (if (night.dark) 1f else 0.7f)) { puck.center(pos.value) - cardRoot }
        Column(
            Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                "РЕЖИМ",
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
                Text(LOCK_HINT, style = MaterialTheme.typography.bodySmall, color = scheme.onSurface)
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
            style = base.copy(brush = brush, shadow = Shadow(flow[0].copy(alpha = 0.15f + 0.12f * pulse), blurRadius = 10f + 8f * pulse)),
            maxLines = 1,
        )
        return
    }
    Box {
        Text(
            text,
            style = base.copy(
                brush = brush,
                drawStyle = Stroke(width = with(LocalDensity.current) { 1.6.dp.toPx() }),
                shadow = Shadow(neon[1].copy(alpha = 0.33f + 0.2f * pulse), blurRadius = 14f + 10f * pulse),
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

/** Distance from a stop beyond which the level counts as left (felt again on return). */
private const val STOP_RADIUS = 0.13f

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
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(level, dragging) {
        if (!dragging) pos.settleTo(level.ordinal / 2f)
    }
    if (com.wdtt.client.ui.LocalSimpleMode.current) {
        val accent = levelColors(level).accent
        androidx.compose.material3.Slider(
            value = level.ordinal.toFloat(),
            valueRange = 0f..2f,
            steps = 1,
            enabled = !locked,
            onValueChange = { value ->
                val next = PowerLevel.fromIndex(value.roundToInt())
                if (!locked && next != level) {
                    feelStop(haptics, next.ordinal)
                    onLevelChange(next)
                }
            },
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = accent, activeTrackColor = accent,
            ),
            modifier = Modifier.fillMaxWidth().testTag("power-slider")
                .semantics { stateDescription = level.title }
                // Observe movement without consuming Material's gestures.
                .pointerInput(locked, haptics) {
                    if (locked) return@pointerInput
                    awaitPointerEventScope {
                        var previous = -1
                        while (true) {
                            val change = awaitPointerEvent().changes.first()
                            if (!change.pressed) {
                                previous = -1
                                continue
                            }
                            val f = (change.position.x / size.width).coerceIn(0f, 1f)
                            val notch = (f * NOTCHES).roundToInt()
                            if (previous >= 0 && previous != notch && notch % (NOTCHES / 2) != 0) {
                                haptics.perform(com.wdtt.client.ui.motion.Haptic.Detent, notchStrength(f))
                            }
                            previous = notch
                        }
                    }
                },
        )
        return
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
    val pad = with(LocalDensity.current) { SliderInset.toPx() }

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
        scope.launch { pos.settleTo(stop) }
    }

    GlassSlider(
        fraction = { pos.value }, held = !locked && (pressed || dragging),
        trackColor = trackColor, surface = surface, panel = panel,
        stable = stable, balanced = balanced, neon = neon, flow = flow, halo = halo,
        modifier = Modifier
            .testTag("power-slider")
            .fillMaxWidth()
            .height(52.dp)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .onGloballyPositioned {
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
                                pos.settleTo((f * 2).roundToInt() / 2f)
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
                            val stop = (f * 2).roundToInt()
                            if (abs(f - stop / 2f) > STOP_RADIUS) caught = -1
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
                            scope.launch { pos.snapTo(f) }
                            select(f)
                        }
                    }
            ),
    )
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

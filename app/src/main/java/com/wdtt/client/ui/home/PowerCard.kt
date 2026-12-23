package com.wdtt.client.ui.home

import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.SolidColor
import com.wdtt.client.ui.theme.fadingEdge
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
import androidx.compose.ui.layout.layout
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
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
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
internal fun PowerCard(
    level: PowerLevel,
    locked: Boolean,
    onLevelChange: (PowerLevel) -> Unit,
    modifier: Modifier = Modifier,
    // Thumb position 0..1 drives every color, so dragging blends them continuously:
    // blue → green on the first half, green → neon night panel on the second.
    // Hoisted so the connect button can blend with it.
    pos: Animatable<Float, androidx.compose.animation.core.AnimationVector1D> = remember { Animatable(level.ordinal / 2f) },
    room: PowerCardRoom? = null,
) {
    val colors = levelColors(level)
    val scheme = MaterialTheme.colorScheme
    // Read while drawing or through the flags below: a drag repaints the card, it does not compose it.
    fun k() = ((pos.value - 0.5f) * 2f).coerceIn(0f, 1f)
    val neonOn by remember(pos) { androidx.compose.runtime.derivedStateOf { pos.value > 0.505f } }
    val stable = levelColors(PowerLevel.Stable).accent
    val balanced = levelColors(PowerLevel.Balanced).accent
    val night = neonPanel()
    val plain = com.wdtt.client.ui.theme.liteCardColor()
    // What follows the thumb inside the card reads its position while drawing, through these:
    // passed as values they composed the title and the whole slider again on every frame of a drag.
    val titleBlend = remember(stable, balanced, pos) { { lerp(stable, balanced, (pos.value * 2f).coerceIn(0f, 1f)) } }
    val sheen = remember(pos) { { (1f - abs(pos.value - 0.5f) * 2f).coerceIn(0f, 1f) } }
    val inset = com.wdtt.client.ui.theme.liteInsetColor()
    val trackColor = remember(inset, night, pos) { { lerp(inset, night.track, ((pos.value - 0.5f) * 2f).coerceIn(0f, 1f)) } }
    // Text switches to night colors faster than the panel darkens, so it never sits
    // grey-on-grey in the middle of the blend.
    fun tk() = ((k() - 0.3f) / 0.2f).coerceIn(0f, 1f)
    val textMuted = ColorProducer { lerp(scheme.onSurfaceVariant, night.muted, tk()) }
    val textFaint = ColorProducer { lerp(scheme.outline, night.faint, tk()) }
    val shape = com.wdtt.client.ui.components.layout.fitShape(24.dp)
    val festive = com.wdtt.client.ui.festive.LocalFestive.current.active
    val simple = com.wdtt.client.ui.LocalSimpleMode.current
    // Where the thumb is, in card coordinates: the neon light of the maximum level comes from it.
    var cardRoot by remember { mutableStateOf(Offset.Zero) }
    val puck = remember { PuckAnchor() }

    Box(
        modifier
            .fillMaxWidth()
            .onGloballyPositioned { cardRoot = it.positionInRoot() }
            .snowCap(com.wdtt.client.ui.components.layout.fitRadius(24.dp), seed = 3)
            .then(
                // The normal look: one light card at every level, the wallpaper shows through it.
                if (!simple) Modifier.liteCard(shape)
                // Frosted like the other cards; the night panel of the maximum level is solid,
                // the light one keeps a little of the frost.
                else Modifier.liteCard(shape, fill = { lerp(plain, night.panel, k()) }, glass = { 1f - k() * (if (night.dark) 1f else 0.6f) })
            )
            .frost(seed = 3)
            .then(
                when {
                    !neonOn || festive || !simple -> Modifier
                    night.dark -> Modifier.fadingEdge(shape, SolidColor(colors.neon[1])) { 0.45f * k() }
                    // Light: the gradient of the brand mark along the edge.
                    else -> Modifier.fadingEdge(shape, Brush.linearGradient(Neon.Brand)) { 0.55f * k() }
                },
            ),
    ) {
        if (neonOn && !festive && !com.wdtt.client.ui.LocalSimpleMode.current) NeonAura(colors.neon, { ((pos.value - 0.5f) * 2f).coerceIn(0f, 1f) * (if (night.dark) 1f else 0.7f) }) { puck.center(pos.value) - cardRoot }
        // The normal look is a little tighter: the room goes to the larger connect button.
        val gap = if (simple) 16.dp else 12.dp
        Column(
            if (simple) Modifier.padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 20.dp)
            else Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(gap),
        ) {
            BasicText(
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
                else SheenTitle(l.title, titleBlend, sheen)
            }
            PowerSlider(
                puck = puck,
                level = level,
                pos = pos,
                neon = colors.neon,
                locked = locked,
                trackColor = trackColor,
                panel = if (simple) night.panel else plain,
                onLevelChange = onLevelChange,
            )
            val hintStyle = MaterialTheme.typography.bodySmall
            val textStyle = MaterialTheme.typography.bodyMedium.copy(lineHeight = 21.sp)
            Column(Modifier.cardRoom(room, hintStyle, textStyle, gap)) {
                AnimatedVisibility(
                    visible = locked,
                    enter = fadeIn() + expandVertically(),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Text(LOCK_HINT, Modifier.padding(bottom = gap), style = hintStyle, color = scheme.onSurface)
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
                    BasicText(l.description, style = textStyle, color = textMuted)
                }
            }
        }
    }
}

/**
 * How much higher the card may still become: with the hint of the locked slider and the longest
 * description. Written while the card is measured, read by the layout of the main screen right
 * after it.
 */
internal class PowerCardRoom { var spare = 0 }

@Composable
private fun Modifier.cardRoom(
    room: PowerCardRoom?, hint: androidx.compose.ui.text.TextStyle, text: androidx.compose.ui.text.TextStyle, gap: androidx.compose.ui.unit.Dp,
): Modifier {
    if (room == null) return this
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(8)
    return layout { measurable, constraints ->
        val p = measurable.measure(constraints)
        val line = androidx.compose.ui.unit.Constraints(maxWidth = constraints.maxWidth)
        fun height(s: String, style: androidx.compose.ui.text.TextStyle) = measurer.measure(s, style, constraints = line).size.height
        val highest = height(LOCK_HINT, hint) + gap.roundToPx() + PowerLevel.entries.maxOf { height(it.description, text) }
        room.spare = (highest - p.height).coerceAtLeast(0)
        layout(p.width, p.height) { p.place(0, 0) }
    }
}

/**
 * Level title; at the balanced level a soft light sheen passes over it now and then
 * ([strength] 0..1 fades it in as the thumb nears the middle).
 */
@Composable
private fun SheenTitle(text: String, color: () -> Color, strength: () -> Float) {
    val motion = rememberMotionScale()
    val near by remember(strength) { androidx.compose.runtime.derivedStateOf { strength() > 0.01f } }
    // One pass every ~4 s: the band crosses in the first 40%, then rests. Out of view (another
    // tab) or away from the balanced level the title rests without the sheen.
    val pass = com.wdtt.client.ui.motion.loopWhileShown((4200 / motion).toInt(), "sheen", active = near)
    LiveTitle(text) { layout ->
        val color = color()
        val width = 260.dp.toPx()
        val x = (pass.value / 0.4f).coerceAtMost(1.2f) * width * 1.6f - width * 0.4f
        val light = lerp(color, Color.White, 0.55f * strength())
        drawText(
            layout,
            brush = Brush.linearGradient(
                0f to color, 0.42f to color, 0.5f to light, 0.58f to color, 1f to color,
                start = Offset(x - width * 0.5f, 0f), end = Offset(x + width * 0.5f, 0f),
            ),
        )
    }
}

/** Title of a level: the same size, weight and spacing for all three. */
@Composable
private fun levelTitleStyle() = MaterialTheme.typography.headlineMedium.copy(
    fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp,
)

/**
 * A title whose light moves: [paint] draws the laid out text itself, so a frame of the light
 * draws the title again without composing or laying it out.
 */
@Composable
private fun LiveTitle(text: String, paint: DrawScope.(TextLayoutResult) -> Unit) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    Text(
        text,
        // Drawn smaller when the card is narrower than the word (a double system font).
        modifier = Modifier.layout { measurable, constraints ->
            val p = measurable.measure(androidx.compose.ui.unit.Constraints())
            val k = if (constraints.hasBoundedWidth && p.width > constraints.maxWidth) constraints.maxWidth / p.width.toFloat() else 1f
            layout((p.width * k).roundToInt(), (p.height * k).roundToInt()) {
                if (k == 1f) p.place(0, 0) else p.placeWithLayer(0, 0) {
                    scaleX = k; scaleY = k
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                }
            }
        }.drawWithContent { layout?.let { paint(it) } },
        style = levelTitleStyle(), maxLines = 1, overflow = TextOverflow.Visible, softWrap = false,
        onTextLayout = { layout = it },
    )
}

/**
 * Dark theme: a near-white title with a thin flowing neon outline and a soft glow.
 * Light theme: the title itself is filled with the flowing neon of the brand mark.
 */
@Composable
private fun NeonTitle(text: String, neon: List<Color>, night: NeonPanel, festive: Boolean) {
    val motion = rememberMotionScale()
    val shift = com.wdtt.client.ui.motion.loopWhileShown((2600 / motion).toInt(), "neonShift")
    val pulse = com.wdtt.client.ui.motion.loopWhileShown(
        (1600 / motion).toInt(), "neonPulse",
        easing = androidx.compose.animation.core.FastOutSlowInEasing, repeat = RepeatMode.Reverse,
    )
    // On a light panel the pale cyan of the neon does not read as text: the brand colours.
    val flow = if (night.dark || festive) neon else Neon.Brand
    LiveTitle(text) { layout ->
        val period = 220.dp.toPx()
        val from = shift.value * period
        val brush = Brush.linearGradient(
            colors = flow + flow.first(),
            start = Offset(from, 0f), end = Offset(from + period, 0f),
            tileMode = TileMode.Repeated,
        )
        val beat = pulse.value
        if (night.dark) {
            drawText(
                layout, brush = brush,
                shadow = Shadow(neon[1].copy(alpha = 0.33f + 0.2f * beat), blurRadius = 14f + 10f * beat),
                drawStyle = Stroke(width = 1.6.dp.toPx()),
            )
            drawText(layout, color = Neon.NightText, shadow = Shadow.None, drawStyle = Fill)
        } else {
            drawText(layout, brush = brush, shadow = Shadow(flow[0].copy(alpha = 0.15f + 0.12f * beat), blurRadius = 10f + 8f * beat))
        }
    }
}

/**
 * Neon light of the maximum level, coming from the thumb: the colours turn slowly around
 * it and fade with the distance from it. Follows the thumb while it is dragged.
 */
@Composable
private fun androidx.compose.foundation.layout.BoxScope.NeonAura(neon: List<Color>, strength: () -> Float, source: () -> Offset) {
    val motion = rememberMotionScale()
    val angle = com.wdtt.client.ui.motion.loopWhileShown((9000 / motion).toInt(), "aura", to = 360f)
    Canvas(
        Modifier
            .matchParentSize()
            .graphicsLayer {
                alpha = 0.34f * strength()
                compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
            },
    ) {
        val c = source()
        val reach = size.maxDimension * 1.6f
        rotate(angle.value, c) {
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
    trackColor: () -> Color,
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
    // The light runs along the fill from the first level on, the halo is the neon's.
    val lit by remember(pos) { androidx.compose.runtime.derivedStateOf { pos.value > 0.005f } }
    val neonOn by remember(pos) { androidx.compose.runtime.derivedStateOf { pos.value > 0.5f } }
    val flow = com.wdtt.client.ui.motion.loopWhileShown((2400 / motion).toInt(), "sliderFlow", active = lit)
    val halo = com.wdtt.client.ui.motion.loopWhileShown(
        900, "sliderHalo", from = 0.85f, to = 1.1f,
        easing = androidx.compose.animation.core.FastOutSlowInEasing, repeat = RepeatMode.Reverse, active = neonOn,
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
        stable = stable, balanced = balanced, neon = neon, flow = { flow.value }, halo = { halo.value },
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

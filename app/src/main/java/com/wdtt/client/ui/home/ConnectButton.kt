package com.wdtt.client.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.togetherWith
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text as semanticText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.dp
import androidx.lifecycle.repeatOnLifecycle
import com.wdtt.client.lite.PowerLevel
import kotlin.math.cos
import kotlin.math.sin

/** Paused: on a trusted Wi‑Fi network the tunnel is down and waits for the device to leave it. */
enum class TunnelUiState { Off, Connecting, On, Paused }

/**
 * Round connect button, «Затмение» (1.6.0, the owner's choice): a round core and light from
 * behind it that melts into the wallpaper ([EclipseLight]): when off, a source of light moves
 * about behind the disc and shows as crescents; while connecting the light goes round by the
 * stages; connected, the whole corona. In the simple mode the button stays as it was before
 * 1.6.0: a flat core and a ring round it with a progress arc, radiating rings when connected
 * and, at the maximum level, a rotating neon rim, a soft glow and orbiting sparks. Decorative
 * speeds ease smoothly between «off» and «on» instead of jumping.
 */
@Composable
fun ConnectButton(
    state: TunnelUiState,
    /** The power thumb position 0..1, read while drawing: a drag repaints the button without composing it. */
    blend: () -> Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Real connection stages; null — the client does not report them, a timed arc is shown. */
    stages: com.wdtt.client.lite.StageView? = null,
    /** The size that goes with the vibration; null — it does not. */
    beat: ButtonBeat? = null,
) = ConnectButton(state, blend, onClick, modifier, stages, remember { LightWander() }, beat)

/** With the source of light given from outside: its way is by chance, the tests need the same one. */
@Composable
internal fun ConnectButton(
    state: TunnelUiState,
    blend: () -> Float,
    onClick: () -> Unit,
    modifier: Modifier,
    stages: com.wdtt.client.lite.StageView?,
    wander: LightWander,
    beat: ButtonBeat? = null,
) {
    // The power thumb position: blue → green on the first half,
    // green → neon on the second. Every layer mixes by it, so dragging the slider
    // repaints the button continuously.
    fun g() = (blend() * 2f).coerceIn(0f, 1f)
    fun k() = ((blend() - 0.5f) * 2f).coerceIn(0f, 1f)
    val stableColors = levelColors(PowerLevel.Stable)
    val balancedColors = levelColors(PowerLevel.Balanced)
    val neon = levelColors(PowerLevel.Maximum).neon
    fun accent() = lerp(stableColors.accent, balancedColors.accent, g())
    fun onAccent() = lerp(stableColors.onAccent, balancedColors.onAccent, g())
    // What is there at all: these change only as the thumb passes a level.
    val moved by remember(blend) { androidx.compose.runtime.derivedStateOf { blend() > 0f } }
    val between by remember(blend) { androidx.compose.runtime.derivedStateOf { blend().let { it > 0f && it < 1f } } }
    val neonOn by remember(blend) { androidx.compose.runtime.derivedStateOf { blend() > 0.5f } }
    val live = state == TunnelUiState.Connecting || state == TunnelUiState.On
    val on = state == TunnelUiState.On
    val paused = state == TunnelUiState.Paused
    val motion = rememberMotionScale()
    // The new look stands still in battery saver as well, as the wallpaper it melts into.
    val eclipse = !com.wdtt.client.ui.LocalSimpleMode.current
    val still = com.wdtt.client.ui.motion.powerSaveOn()
    val reduced = motion < 1f || (eclipse && still)

    // The state the last tap was made in, until the state changes (see «Feedback» below).
    var tappedIn by remember { androidx.compose.runtime.mutableStateOf<TunnelUiState?>(null) }
    val stopping = tappedIn == TunnelUiState.On || tappedIn == TunnelUiState.Paused

    // Shared clock for every rotating layer. Speed (turns per second) eases toward the target.
    val speed by animateFloatAsState(
        targetValue = if (live) 1f else 0.24f,
        animationSpec = tween(1400),
        label = "speed",
    )
    var phase by remember { mutableFloatStateOf(0f) }
    // Only while the main screen is in view and something turns or breathes: out of view the
    // rings stay where they were, and at the stable level, not connected, nothing moves.
    val turning = com.wdtt.client.ui.motion.LocalScreenShown.current &&
        if (eclipse) !reduced else (moved || state == TunnelUiState.Connecting || paused || stopping)
    // The corona only drifts: a step 30 times a second does not show. The source of light
    // moves about by itself: the slower it goes, the fewer steps it needs.
    val roaming = eclipse && state == TunnelUiState.Off && stages?.failed != true
    val pause = if (!eclipse) 0L else when {
        state == TunnelUiState.Connecting || stopping || paused -> 0L
        on -> 33L
        else -> 50L
    }
    // The main screen opens — a tab chosen, the app brought back: the source sets out from the
    // middle anew. Not while the light shows the stages: they would jump to another place.
    val shown = com.wdtt.client.ui.motion.LocalScreenShown.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val roams by androidx.compose.runtime.rememberUpdatedState(roaming)
    val screenShown by androidx.compose.runtime.rememberUpdatedState(shown)
    LaunchedEffect(shown, owner) {
        if (shown && eclipse) owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) { if (roams) wander.open() }
    }
    LaunchedEffect(turning, pause, roaming) {
        if (!turning) return@LaunchedEffect
        var last = 0L
        while (true) {
            val wait = if (!roaming) pause else when {
                wander.pace > 0.45f -> 10L
                wander.pace > 0.1f -> 25L
                else -> pause
            }
            if (wait > 0L) kotlinx.coroutines.delay(wait)
            withFrameNanos { t ->
                if (last != 0L) {
                    val dt = (t - last) / 1e9f * motion
                    if (eclipse) wander.step(dt, roaming)
                    phase += dt * speed
                }
                last = t
            }
        }
    }

    val surface = MaterialTheme.colorScheme.surface
    // Paused: a pale core, the session is kept but nothing goes through the tunnel.
    // Stopping (after a tap on «Отключиться»): the core already fades half way.
    val onState = animateFloatAsState(
        when {
            on && stopping -> 0.5f
            on -> 1f
            paused -> 0.22f
            else -> 0f
        },
        tween(400), label = "on",
    )
    // Maximum level: a night core in the dark theme. In the light theme a light core with a
    // violet glyph; connected, it fills with the flowing neon of the brand mark (the app
    // icon) under a white glyph, instead of a black spot on a light screen.
    val night = neonPanel()
    fun onF() = onState.value
    fun lightNeon() = if (night.dark) 0f else k()
    fun core(): Color {
        val k = k()
        return lerp(lerp(surface, night.panel, k), lerp(accent(), if (night.dark) night.panel else Neon.Brand[1], k), onF())
    }
    // The glyph takes the colour for a filled core only once the core is filled well enough:
    // paused (a pale core) it keeps the colour of the level, so it reads.
    fun fullGlyph(): Color {
        val k = k()
        val onF = onF()
        // The disc of the eclipse stays dark in the dark theme: a light glyph on it.
        if (eclipse && night.dark) return lerp(
            lerp(accent(), Neon.NightMuted, k),
            lerp(lerp(accent(), Color.White, 0.55f), Neon.NightText, k),
            onF,
        )
        val filled = ((onF - 0.3f) / 0.3f).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
        return if (night.dark) {
            lerp(lerp(accent(), Neon.NightFaint, k), lerp(onAccent(), Neon.NightText, k), filled + (onF - filled) * k)
        } else {
            lerp(lerp(accent(), night.ink, k), lerp(onAccent(), Color.White, k), filled)
        }
    }
    // The icon and the word are cut through the disc: this is the hole, almost unlit; the source
    // behind fills it ([ThroughLight], never less than [ThroughLight.FLOOR]), connected it is
    // full of light.
    fun glyph(): Color {
        if (!eclipse) return fullGlyph()
        val full = fullGlyph()
        val hole = lerp(lerp(surface, night.panel, k()), full, if (night.dark) 0.2f else 0.28f)
        return lerp(hole, full, EclipseLight.smooth((onF() / 0.3f).coerceIn(0f, 1f)))
    }
    fun coreFlow() = lightNeon() * onF()
    // Balanced level: a restrained motion of its own, strongest exactly in the middle.
    fun bal() = (1f - kotlin.math.abs(blend() - 0.5f) * 2f).coerceIn(0f, 1f)
    val lit by remember { androidx.compose.runtime.derivedStateOf { onState.value > 0f } }

    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val press by animateFloatAsState(
        if (pressed) 0.93f else 1f,
        spring(dampingRatio = 0.45f, stiffness = 600f), label = "press",
    )

    // Feedback that the button took the tap and what it is doing about it:
    // - a tap: the core gives and springs back (also for a tap too quick for «pressed»),
    //   and a ring runs out from it;
    // - a tap on «Отключиться»: until the tunnel stops the button says «Отключение», the
    //   rings stop and the glyph breathes;
    // - connected: one bright ring runs out; a connection that ends without connecting
    //   (and was not cancelled by a tap) shakes the button a little.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    val bounce = remember { Animatable(1f) }
    val burst = remember { Animatable(1f) }
    val bursting by remember { androidx.compose.runtime.derivedStateOf { burst.value < 1f } }
    var burstStrong by remember { androidx.compose.runtime.mutableStateOf(false) }
    val shake = remember { Animatable(0f) }
    var previous by remember { androidx.compose.runtime.mutableStateOf(state) }
    fun runBurst(strong: Boolean) {
        if (reduced) return
        burstStrong = strong
        scope.launch {
            burst.snapTo(0f)
            burst.animateTo(1f, tween(if (strong) 700 else 480, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        }
    }
    LaunchedEffect(state) {
        val was = previous
        previous = state
        val cancelled = tappedIn == TunnelUiState.Connecting
        if (state != tappedIn) tappedIn = null
        when {
            was == TunnelUiState.Connecting && state == TunnelUiState.On -> {
                runBurst(strong = true)
                if (eclipse && !reduced) ConnectWave.run()
            }
            was == TunnelUiState.Connecting && state == TunnelUiState.Off && !cancelled -> {
                haptics.perform(com.wdtt.client.ui.motion.Haptic.Reject)
                if (reduced) return@LaunchedEffect
                shake.snapTo(0f)
                for (x in listOf(10f, -8f, 6f, -4f, 2f, 0f)) shake.animateTo(x, tween(55))
            }
        }
    }
    // A tap whose state never changes (the tunnel did not answer) lets go after a while.
    LaunchedEffect(tappedIn) {
        if (tappedIn != null) {
            kotlinx.coroutines.delay(10_000)
            tappedIn = null
        }
    }
    val tap: () -> Unit = {
        tappedIn = state
        runBurst(strong = false)
        scope.launch {
            bounce.snapTo(0.9f)
            bounce.animateTo(1f, spring(dampingRatio = 0.4f, stiffness = 500f))
        }
        onClick()
    }

    // Connecting arc: fills once per attempt, while the whole arc turns.
    val arc = remember { Animatable(0f) }
    LaunchedEffect(state) {
        if (state == TunnelUiState.Connecting) {
            arc.snapTo(0f)
            arc.animateTo(0.92f, tween(6000, easing = LinearEasing))
        } else {
            arc.snapTo(0f)
        }
    }

    // Stage ring: segments fill up to the reported stage; the fill glides between stages.
    val stageFill by animateFloatAsState(
        targetValue = stages?.let { if (it.failed) it.index + 1f else it.index.toFloat() } ?: 0f,
        animationSpec = tween(650),
        label = "stageFill",
    )

    // The eclipse: how much of the way round the light has gone, 0..1. It follows the stages,
    // closes the circle once connected and goes back to the crescent when the attempt ends.
    // A stage that takes long does not freeze it: the light goes on, fills the circle, goes
    // dark behind itself from the start on (1..2), and round again until the state changes.
    val travel = remember { Animatable(0f) }
    val failed = stages?.failed == true
    val total = (stages?.total ?: 1).coerceAtLeast(1)
    val goal = stages?.let { it.index.coerceIn(0, total) / total.toFloat() }
    val looping = remember { booleanArrayOf(false) }
    LaunchedEffect(state, goal, failed, eclipse, reduced) {
        if (!eclipse) return@LaunchedEffect
        if (state != TunnelUiState.Connecting || failed || reduced) looping[0] = false
        when {
            on || paused -> travel.animateTo(1f, tween(450))
            failed && goal != null -> travel.animateTo(goal, tween(450))
            state == TunnelUiState.Connecting -> {
                if (!looping[0]) {
                    if (travel.value > (goal ?: 0f)) travel.snapTo(0f)
                    if (goal != null) {
                        travel.animateTo(goal, tween(650))
                        if (!reduced) kotlinx.coroutines.delay(STAGE_WAIT_MS)
                    } else if (reduced) travel.snapTo(0.92f)
                }
                // Without animations it stands where the stage is.
                if (reduced) return@LaunchedEffect
                looping[0] = true
                while (true) {
                    androidx.compose.runtime.snapshotFlow { screenShown }.first { it }
                    val to = if (travel.value < 1f) 1f else 2f
                    travel.animateTo(to, tween(((to - travel.value) * ROUND_MS).toInt().coerceAtLeast(1), easing = LinearEasing))
                    if (to == 2f) travel.snapTo(0f)
                }
            }
            // After the full circle the light is back where the crescent stands.
            travel.value > 0.99f -> travel.snapTo(0f)
            else -> travel.animateTo(0f, tween(450))
        }
    }
    val shareTime = if (reduced) 0 else 400
    val offF = animateFloatAsState(if (state == TunnelUiState.Off && !failed) 1f else 0f, tween(shareTime), label = "crescent")
    val runF = animateFloatAsState(if (state == TunnelUiState.Connecting || (failed && !on)) 1f else 0f, tween(shareTime), label = "round")
    val eclipsePainter = remember { EclipsePainter() }
    val through = remember { ThroughLight() }
    /** The light of this frame, for the layer that draws it. */
    fun shine() = eclipsePainter.light.update(
        t = phase,
        off = offF.value,
        run = runF.value * (if (failed) 0.6f else 1f),
        // Paused: the session is kept, so the light stays round the disc, only faint.
        on = if (paused) onF() * (1.5f + 0.3f * sin(phase * 1.6f)) else onF(),
        travel = travel.value.coerceAtMost(1f),
        next = if (stages == null || failed) travel.value else ((stages.index + 1f) / total).coerceAtMost(1f),
        tail = (travel.value - 1f).coerceAtLeast(0f),
        flat = accent(),
        neon = neon,
        k = k(),
        failedFrom = if (failed && goal != null) goal else -1f,
        failedTo = if (failed && goal != null) goal + 1f / total else -1f,
        failed = FailedStage,
        // Animations off: it stands still near the edge, always in the same place.
        start = if (reduced) EclipseLight.START else wander.angle,
        depth = if (reduced) LightWander.EDGE else wander.depth,
    )

    val rippling = !eclipse && on && !reduced && !stopping
    val ripplePhase by com.wdtt.client.ui.motion.loopWhileShown(2700, "ripple", active = rippling)

    val label = when {
        stopping -> "Отключение"
        state == TunnelUiState.Off -> "Подключиться"
        state == TunnelUiState.Connecting -> "Подключение"
        state == TunnelUiState.On -> "Отключиться"
        else -> "Пауза"
    }

    Box(
        modifier.size(236.dp)
            .onGloballyPositioned {
                if (!eclipse) return@onGloballyPositioned
                // Through the layer that sizes the button, so the wave starts at the disc as drawn.
                val mid = Offset(it.size.width / 2f, it.size.height / 2f)
                val center = it.localToRoot(mid)
                ConnectWave.center = center
                ConnectWave.disc = it.localToRoot(mid + Offset(it.size.width * (EclipseDisc / 236.dp), 0f)).x - center.x
            }
            .graphicsLayer {
                translationX = shake.value * density
                // The disc, its light and the word together.
                val size = beat?.scale ?: 1f
                scaleX = size
                scaleY = size
            },
        contentAlignment = Alignment.Center,
    ) {
        // The light behind the disc, far past the button's own box: it melts into the wallpaper.
        if (eclipse) {
            Canvas(Modifier.size(236.dp)) {
                shine()
                with(eclipsePainter) { behind(night.dark, burst.value, if (burstStrong) 0.7f else 0.4f) }
            }
        }
        // The ring a tap (or a connection made) sends out from the core.
        if (bursting && !eclipse) {
            Canvas(Modifier.size(236.dp)) {
                val p = burst.value
                val r = size.minDimension / 2f * (0.66f + 0.34f * p)
                drawCircle(
                    color = lerp(accent(), neon[1], k()),
                    radius = r,
                    alpha = (1f - p) * (if (burstStrong) 0.7f else 0.45f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = (if (burstStrong) 5f else 3f) * density * (1f - 0.6f * p)),
                )
            }
        }
        // Radiating rings, three staggered.
        if (rippling) {
            Canvas(Modifier.size(236.dp)) {
                for (i in 0 until 3) {
                    val p = (ripplePhase + i / 3f) % 1f
                    val r = size.minDimension / 2f * (0.71f + 0.29f * p)
                    drawCircle(
                        color = lerp(accent(), neon[1], k()),
                        radius = r,
                        alpha = 0.7f * (1f - p),
                        style = Stroke(width = 2.dp.toPx()),
                    )
                }
            }
        }
        // Balanced: soft breathing halo while connected.
        if (!eclipse && between && lit && !reduced) {
            Canvas(Modifier.size(236.dp)) {
                val breath = 0.5f + 0.5f * sin(phase * 2.4f)
                val r = size.minDimension / 2f
                drawCircle(
                    Brush.radialGradient(
                        0f to Color.Transparent, 0.6f to Color.Transparent,
                        0.72f to accent().copy(alpha = 0.22f * bal() * onF() * (0.55f + 0.45f * breath)),
                        1f to Color.Transparent,
                        center = center, radius = r,
                    ),
                    radius = r,
                )
            }
        }
        // Neon glow behind the rim: a wide rotating sweep ring faded in and out by a radial
        // mask. Drawn, not blurred, so nothing is clipped to a square on any device.
        if (neonOn && !eclipse) {
            Canvas(
                Modifier
                    .size(236.dp)
                    .graphicsLayer {
                        alpha = k() * (0.3f + 0.6f * onF())
                        compositingStrategy = CompositingStrategy.Offscreen
                    },
            ) {
                val r = size.minDimension / 2f
                rotate(phase * 120f) {
                    drawCircle(Brush.sweepGradient(neon + neon.first()), radius = r * 0.83f, style = Stroke(width = r * 0.34f))
                }
                drawCircle(
                    Brush.radialGradient(
                        0f to Color.Transparent, 0.62f to Color.Transparent,
                        0.8f to Color.Black, 1f to Color.Transparent,
                        center = center, radius = r,
                    ),
                    radius = r,
                    blendMode = BlendMode.DstIn,
                )
            }
        }
        // Track ring: soft level tint, or a rotating neon rim at the maximum.
        if (!eclipse) Canvas(Modifier.size(196.dp)) {
            val w = 7.dp.toPx()
            val r = size.minDimension / 2f - w / 2f
            val k = k()
            val onF = onF()
            val bal = bal()
            val accent = accent()
            if (k < 1f) drawCircle(color = accent, radius = r, alpha = 0.16f * (1f - k), style = Stroke(width = w))
            // Balanced: one soft highlight gliding slowly along the ring.
            if (bal > 0f) {
                rotate(phase * 75f) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            0f to Color.Transparent, 0.72f to Color.Transparent,
                            0.97f to accent, 1f to Color.Transparent,
                        ),
                        radius = r,
                        alpha = bal * (0.35f + 0.4f * onF),
                        style = Stroke(width = w, cap = StrokeCap.Round),
                    )
                }
            }
            if (k > 0f) {
                rotate(phase * 120f) {
                    drawCircle(
                        brush = Brush.sweepGradient(neon + neon.first()),
                        radius = r,
                        alpha = k * (0.7f + 0.3f * onF),
                        style = Stroke(width = 3.dp.toPx()),
                    )
                }
            }
            // After a failed attempt the ring stays, with the failed stage in red,
            // until the next attempt resets it.
            if (stages != null && (state == TunnelUiState.Connecting || stages.failed)) {
                // One segment per stage: done ones full, the current one breathing and
                // filling, pending ones faint, a failed one red.
                val n = stages.total.coerceAtLeast(1)
                val gap = if (n > 1) 6f else 0f
                val seg = 360f / n
                val pulse = 0.5f + 0.5f * sin(phase * 7f)
                val stroke = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                val color = lerp(accent, night.ink, k)
                for (i in 0 until n) {
                    val start = -90f + i * seg + gap / 2f
                    val sweep = seg - gap
                    drawArc(color.copy(alpha = 0.16f), start, sweep, false, style = stroke)
                    val fill = (stageFill - i).coerceIn(0f, 1f)
                    val isFailed = stages.failed && i == stages.index
                    when {
                        isFailed -> drawArc(FailedStage, start, sweep, false, style = stroke)
                        fill > 0f -> drawArc(color, start, sweep * fill, false, style = stroke)
                    }
                    if (!stages.failed && state == TunnelUiState.Connecting && i == stages.index && fill < 1f) {
                        drawArc(color.copy(alpha = 0.25f + 0.45f * pulse), start, sweep, false, style = stroke)
                    }
                }
            } else if (arc.value > 0f) {
                rotate(-90f + phase * 360f * 0.6f) {
                    drawArc(
                        color = lerp(accent, night.ink, k),
                        startAngle = 0f,
                        sweepAngle = 360f * arc.value,
                        useCenter = false,
                        style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                    )
                }
            }
        }
        // Orbiting sparks, maximum level only.
        if (neonOn && !eclipse) {
            Canvas(Modifier.size(208.dp).graphicsLayer { alpha = k() }) {
                val outer = size.minDimension / 2f
                val inner = outer - 12.dp.toPx()
                val c = Offset(size.width / 2f, size.height / 2f)
                val spots = listOf(
                    Triple(outer, 0f, 0), Triple(outer, 120f, 2), Triple(outer, 240f, 0),
                    Triple(inner, 90f, 1), Triple(inner, 270f, 3),
                )
                spots.forEachIndexed { i, (radius, start, colorIndex) ->
                    val dir = if (radius == inner) -1f else 1f
                    val deg = start + dir * phase * 360f / 6.6f
                    val rad = Math.toRadians(deg.toDouble())
                    val twinkle = 0.5f + 0.5f * sin((phase * (2.2f + i * 0.4f) + i) * 2f * Math.PI.toFloat())
                    val base = if (i == 1) 2.5.dp.toPx() else 3.5.dp.toPx()
                    val p = c + Offset((radius * cos(rad)).toFloat(), (radius * sin(rad)).toFloat())
                    // White inner sparks would vanish on a light screen: the brand blue there.
                    val color = if (radius == inner) (if (night.dark) Color.White else Neon.Brand[1]) else neon[colorIndex]
                    drawCircle(color.copy(alpha = 0.35f), radius = base * (1.4f + 1.6f * twinkle), center = p)
                    drawCircle(color, radius = base * (0.6f + 0.9f * twinkle), center = p, alpha = 0.45f + 0.55f * twinkle)
                }
            }
        }
        // Core.
        Box(
            Modifier
                .size(156.dp)
                .graphicsLayer {
                    val s = press * bounce.value
                    scaleX = s
                    scaleY = s
                }
                .then(if (eclipse) Modifier else Modifier.graphicsLayer {
                    val lift = (14f * onF() * (1f - k()) + 12f * coreFlow()).dp.toPx()
                    val glow = lerp(accent(), Neon.Brand[0], lightNeon())
                    shadowElevation = lift
                    shape = CircleShape
                    clip = lift > 0f
                    ambientShadowColor = glow
                    spotShadowColor = glow
                })
                .then(if (!eclipse) Modifier else Modifier.drawBehind {
                    // The light keeps its angles outside the snapshot state: worked out here too,
                    // so the disc is drawn again (its edge) whenever the light moves.
                    shine()
                    val k = k()
                    val onF = onF()
                    // Dark: the disc stays dark, that is what makes it an eclipse. Light: it fills
                    // with the colour of the level up to the corona, a little deeper in the middle.
                    val off = lerp(surface, night.panel, k)
                    val rim = if (night.dark) lerp(off, lerp(lerp(night.panel, surface, 0.3f), night.panel, k), onF)
                    else lerp(off, lerp(accent(), EclipseFill, k), onF)
                    val middle = if (night.dark) lerp(rim, Color.White, 0.05f) else lerp(rim, Color.Black, 0.12f * onF)
                    drawCircle(Brush.radialGradient(0f to middle, 0.45f to middle, 1f to rim))
                    with(eclipsePainter) {
                        over(night.dark, onF, if (night.dark) 0f else k * onF)
                    }
                })
                .then(if (eclipse) Modifier else Modifier.drawBehind {
                    drawCircle(core())
                    val flow = coreFlow()
                    // The brand gradient turning slowly inside the core.
                    if (flow > 0.01f) rotate(phase * 40f) {
                        drawCircle(
                            Brush.linearGradient(Neon.Brand, start = Offset(0f, 0f), end = Offset(size.width, size.height)),
                            alpha = flow,
                        )
                    }
                    fun edge(width: Float, color: Color) {
                        if (color.alpha > 0f) drawCircle(color, radius = size.minDimension / 2f - width / 2f, style = Stroke(width))
                    }
                    edge(2.dp.toPx(), accent().copy(alpha = 0.35f * (1f - onF()) * (1f - k())))
                    // Light, off: a thin violet edge sets the light core apart from the screen.
                    edge(1.5.dp.toPx(), night.ink.copy(alpha = 0.28f * lightNeon() * (1f - onF())))
                })
                .clickable(interactionSource = interaction, indication = null, onClick = tap)
                .clearAndSetSemantics {
                    semanticText = AnnotatedString(label)
                    contentDescription = if (paused) "Пауза. Отключиться" else label
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                if (!eclipse) Modifier else Modifier
                    .size(156.dp)
                    .drawWithContent {
                        shine()
                        // A layer of the canvas, not of the view tree: the icon has one of its own.
                        val canvas = drawContext.canvas
                        canvas.saveLayer(androidx.compose.ui.geometry.Rect(Offset.Zero, size), androidx.compose.ui.graphics.Paint())
                        drawContent()
                        with(through) {
                            fill(
                                eclipsePainter.light, night.dark,
                                off = offF.value * (1f - onF()), run = runF.value * (1f - onF()),
                                angle = if (reduced) EclipseLight.START else wander.angle,
                                depth = if (reduced) LightWander.EDGE else wander.depth,
                            )
                        }
                        canvas.restore()
                    },
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val duration = if (com.wdtt.client.ui.components.control.instantValues()) 0 else 250
                    androidx.compose.animation.AnimatedContent(
                        targetState = paused,
                        transitionSpec = {
                            (androidx.compose.animation.fadeIn(tween(duration)) +
                                androidx.compose.animation.scaleIn(tween(duration), initialScale = 0.9f))
                                .togetherWith(androidx.compose.animation.fadeOut(tween(duration)))
                        },
                        label = "trustedPause",
                    ) { showPause ->
                        val icon = androidx.compose.ui.graphics.vector.rememberVectorPainter(
                            if (showPause) Icons.Rounded.Pause else Icons.Rounded.PowerSettingsNew,
                        )
                        Box(
                            Modifier
                                .size(46.dp)
                                // Read in the layer, not in composition: the breath does not make the
                                // button compose again every frame.
                                .graphicsLayer {
                                    alpha = when {
                                        // Cut through, it breathes less: the light in it stays at three quarters.
                                    eclipse && state == TunnelUiState.Connecting -> ThroughLight.FLOOR + (1f - ThroughLight.FLOOR) * ((sin(phase * 9f) + 1f) / 2f)
                                    state == TunnelUiState.Connecting || stopping -> 0.55f + 0.45f * ((sin(phase * 9f) + 1f) / 2f)
                                        // Paused: a slow breath, the session is waiting.
                                        paused -> 0.6f + 0.4f * ((sin(phase * 8.5f) + 1f) / 2f)
                                        else -> 1f
                                    }
                                }
                                .drawBehind { with(icon) { draw(size, colorFilter = androidx.compose.ui.graphics.ColorFilter.tint(glyph())) } },
                        )
                    }
                    // The label changes with a short fade and rise instead of a jump.
                    androidx.compose.animation.AnimatedContent(
                        targetState = label,
                        transitionSpec = {
                            (androidx.compose.animation.fadeIn(tween(220)) + androidx.compose.animation.slideInVertically(tween(220)) { it / 3 })
                                .togetherWith(androidx.compose.animation.fadeOut(tween(160)) + androidx.compose.animation.slideOutVertically(tween(160)) { -it / 3 })
                        },
                        label = "connectLabel",
                    ) { text ->
                        // One line inside the core: a large system font used to break the word in two.
                        com.wdtt.client.ui.components.control.FitText(
                            text,
                            Modifier.widthIn(max = 128.dp),
                            minScale = 0.45f,
                            style = com.wdtt.client.ui.theme.ArdttButtonLabelStyle,
                            paint = { layout ->
                                val k = k()
                                drawText(
                                    layout,
                                    color = glyph(),
                                    shadow = when {
                                        k <= 0.5f || !on -> null
                                        night.dark -> Shadow(neon[1].copy(alpha = k), blurRadius = 16f)
                                        // White on the brand gradient: a soft dark shade keeps it legible.
                                        else -> Shadow(Color(0xFF2A0A5E).copy(alpha = 0.35f * k), blurRadius = 8f)
                                    },
                                )
                            },
                        )
                    }
                }
            }
        }
    }
}

/** A stage longer than this no longer holds the light still: it goes on round the disc. */
private const val STAGE_WAIT_MS = 3_000L
/** The circle filling, and then going dark, this long each. */
private const val ROUND_MS = 2_600

/** Middle of the filled disc at the maximum level on a light ground, under the neon of its edge. */
private val EclipseFill = Color(0xFF5B45F5)

/** The stage that was not done, on the way round the button. */
private val FailedStage = Color(0xFFEF4444)

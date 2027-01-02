package com.wdtt.client.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.layout
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wdtt.client.ui.LocalSimpleMode
import com.wdtt.client.ui.motion.hapticClick
import com.wdtt.client.ui.theme.Brand
import com.wdtt.client.ui.theme.mainColor
import kotlinx.coroutines.flow.first
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** One press of the film's finger: at [x], [y] at the moment [at]; [until] later than that — held and led to [toX], [toY]. */
internal class GuideTap(val x: Float, val y: Float, val at: Float, val until: Float = at, val toX: Float = x, val toY: Float = y)

/**
 * A note at what is spoken of, one at a time; [y] is the edge it points at, from under it or from over it.
 * [pinned] — at something of [GuideFilm.over], which the camera does not move.
 */
internal class GuideTip(val from: Float, val to: Float, val y: Float, val under: Boolean, val text: String, val x: Float = SCREEN_W / 2, val pinned: Boolean = false)

/** From [from] to [to] the camera goes to where [y] of the screen is in the middle of the window, as near to it as the edges of the screen let. */
internal class GuideMove(val from: Float, val to: Float, val y: Float)

/** The places of the camera. The window shows most of the screen: it only goes to what is out of view. */
internal object GuidePlace {
    const val TOP = 0f
    /** The main screen without the tab bar. */
    const val HOME = 180f
    /** A list from its title to the button over the tab bar. */
    const val LIST = 196f
    /** The first row of a list and the tab bar. */
    const val TABS = 243f
    const val BOTTOM = 440f
}

/**
 * A film that shows how to do something in four steps. It has no pictures: the app draws it
 * in its own colours, a screen of [SCREEN_W] × [SCREEN_H] with a camera and a finger over it.
 */
internal class GuideFilm(
    val title: String,
    val steps: List<String>,
    val seconds: Float,
    val starts: List<Float>,
    /** The moment that tells the most about each step, for when nothing may move. */
    val stills: List<Float>,
    val taps: List<GuideTap>,
    val tips: List<GuideTip>,
    val moves: List<GuideMove>,
    /** What is to be looked at or read without a note at it, from and to. */
    val focus: List<ClosedFloatingPointRange<Float>> = emptyList(),
    /** What lies on the window and not on the screen in it: the frame and the island of the recording. */
    val over: (@Composable BoxScope.(at: () -> Float, corner: Dp) -> Unit)? = null,
    val screen: @Composable BoxScope.(at: () -> Float) -> Unit,
) {
    val pace: GuidePace by lazy { GuidePace(this) }
}

/** Seconds it takes to see that there are words, to read them and to look at what they are about. */
internal fun readingTime(text: String) = 1.2f + 0.06f * text.length

/**
 * How long the moments of a film last on the screen. A film is written in its own time, brisk
 * enough for its motion; where something is pressed, read or looked at it goes at half of that
 * speed or slower, and the scrolls, the passages and the waiting between keep theirs.
 */
internal class GuidePace(film: GuideFilm) {
    private val step = 0.02f
    private val passed: FloatArray

    init {
        val count = (film.seconds / step).roundToInt()
        fun speed(t: Float): Float {
            val tip = film.tips.filter { t in it.from..it.to }.minOfOrNull { minOf(SHORT, (it.to - it.from) / readingTime(it.text)) }
            val pressing = film.taps.any { t > it.at - 0.45f && t < it.until + 0.2f }
            val shown = if (pressing || film.focus.any { t in it }) SLOW else 1f
            return tip?.let { minOf(it, shown) } ?: if (shown < 1f) shown else if (film.moves.any { t in it.from..it.to }) PASSING else 1f
        }
        val speeds = FloatArray(count) { speed((it + 0.5f) * step) }
        // The change of speed is not a jerk.
        val soft = 6
        passed = FloatArray(count + 1)
        for (i in 0 until count) {
            val near = maxOf(0, i - soft)..minOf(count - 1, i + soft)
            passed[i + 1] = passed[i] + step / (near.sumOf { speeds[it].toDouble() }.toFloat() / near.count())
        }
    }

    /** The whole film on the screen, seconds. */
    val seconds: Float get() = passed.last()

    /** When the moment [t] of the film comes on the screen. */
    fun real(t: Float): Float {
        val x = (t / step).coerceIn(0f, passed.lastIndex.toFloat()); val i = minOf(x.toInt(), passed.lastIndex - 1)
        return passed[i] + (passed[i + 1] - passed[i]) * (x - i)
    }

    /** The moment of the film [real] seconds after its beginning. */
    fun at(real: Float): Float {
        val found = passed.binarySearch(real)
        if (found >= 0) return found * step
        val i = (-found - 2).coerceIn(0, passed.lastIndex - 1)
        return (i + ((real - passed[i]) / (passed[i + 1] - passed[i])).coerceIn(0f, 1f)) * step
    }

    companion object {
        const val SLOW = 0.5f
        /** A short note does not hang about for twice as long as it is read. */
        const val SHORT = 0.65f
        const val PASSING = 0.8f
    }
}

/** This long into a step a tap at the left begins it again; sooner — goes to the step before. */
private const val AGAIN_AFTER = 1.5f
internal const val NEXT_STEP = "Следующий шаг"
internal const val PREVIOUS_STEP = "Предыдущий шаг"

/** Where a tap leads from the moment [now] on the screen, as in stories; after the last step — to the beginning. */
internal fun GuideFilm.turned(now: Float, forward: Boolean): Float {
    val begins = starts.map { pace.real(it) }
    val step = begins.indexOfLast { now >= it - 0.001f }.coerceAtLeast(0)
    return when {
        forward -> begins.getOrElse(step + 1) { 0f }
        now - begins[step] > AGAIN_AFTER -> begins[step]
        else -> begins[maxOf(0, step - 1)]
    }
}

internal const val SCREEN_W = 260f
internal const val SCREEN_H = 440f
/** The least of the screen in view: with less, what is pressed would be out of it. A low window is narrower instead. */
internal const val LEAST_H = 345f

private fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
internal fun part(t: Float, from: Float, to: Float) = ease((t - from) / (to - from))
/** 1 from [from] to [to], with short passages at both ends. */
internal fun during(t: Float, from: Float, to: Float, turn: Float = 0.25f) = part(t, from, from + turn) * (1 - part(t, to - turn, to))

/** How far a button pressed at the moment [at] is in. */
internal fun pressAt(t: Float, at: Float) = part(t, at - 0.12f, at) * (1 - part(t, at + 0.12f, at + 0.3f))

/** Where the finger is, how visible and how far pressed. */
internal class GuideFinger(val x: Float, val y: Float, val alpha: Float, val press: Float)

/** Presses closer than this are one visit of the finger: it does not go away between them. */
private const val ONE_VISIT = 1.6f

/** How much faster than the film the finger goes from one press to another (the owner's choice). */
private const val FINGER_PACE = 1.5f

internal fun GuideFilm.finger(t: Float): GuideFinger {
    fun stays(i: Int) = i in 0 until taps.lastIndex && taps[i + 1].at - taps[i].until < ONE_VISIT
    val i = taps.indices.firstOrNull { t < taps[it].until + if (stays(it)) 0.3f else 0.6f } ?: return GuideFinger(0f, 0f, 0f, 0f)
    val tap = taps[i]
    val before = if (stays(i - 1)) taps[i - 1] else null
    // The way to the next press is made by the clock on the wall: the slowing of the film does not drag it out.
    val now = pace.real(t)
    val there = pace.real(tap.at - 0.25f)
    val away = there - (there - pace.real(maxOf(tap.at - 1.0f, before?.let { it.until + 0.3f } ?: 0f))) / FINGER_PACE
    val come = part(now, away, there)
    val led = if (tap.until > tap.at) part(t, tap.at + 0.15f, tap.until - 0.1f) else 0f
    // Comes from inside the screen: at its edge the finger would be cut.
    val fromX = before?.toX ?: minOf(tap.x + 40f, SCREEN_W - 22f)
    val fromY = before?.toY ?: (tap.y + if (tap.y > 300f) -86f else 86f)
    return GuideFinger(
        fromX + (tap.x - fromX) * come + (tap.toX - tap.x) * led,
        fromY + (tap.y - fromY) * come + (tap.toY - tap.y) * led,
        (if (before != null) 1f else part(now, away, away + 0.3f)) * (if (stays(i)) 1f else 1 - part(t, tap.until + 0.3f, tap.until + 0.55f)),
        part(t, tap.at - 0.12f, tap.at) * (1 - part(t, tap.until + 0.12f, tap.until + 0.3f)),
    )
}

/** What of the screen is at the top of a window [height] high. Every place is within the screen, so the way between two of them is even. */
internal fun GuideFilm.top(t: Float, height: Float): Float {
    fun GuideMove.top() = (y - height / 2).coerceIn(0f, maxOf(0f, SCREEN_H - height))
    var y = moves.first().top()
    for (move in moves) y += (move.top() - y) * part(t, move.from, move.to)
    return y
}

/** Between a film and the sides of its window. */
private val FilmSide = 8.dp
internal val WordsSide = 20.dp
private val SceneCorner = 20.dp

/** The colours of the training: the same in both themes and at every level, so a window of a film is never taken for one of the application. */
internal object TrainingColors {
    val Ground = Color(0xFF1746A8)
    val Light = Color(0xFF2F6FE0)
    val Low = Color(0xFF2557C8)
    val Ink = Color.White

    /** The deep blue with a light from the upper left and a weaker one from below. */
    val ground = Modifier.drawBehind {
        drawRect(Ground)
        drawRect(Brush.radialGradient(listOf(Light, Light.copy(alpha = 0f)), Offset.Zero, size.maxDimension * 0.62f))
        drawRect(Brush.radialGradient(listOf(Low, Low.copy(alpha = 0f)), Offset(size.width, size.height), size.maxDimension * 0.55f))
    }
}

/** The ground of a training window; the simple mode keeps the plain sheet. */
@Composable
internal fun trainingGround() = if (LocalSimpleMode.current) null else
    com.wdtt.client.ui.components.surface.SheetGround(TrainingColors.Ground, TrainingColors.Ink.copy(alpha = 0.5f), TrainingColors.ground)

/** What the words of a film's window are drawn in: white on the blue, or the plain colours of the simple mode. */
@Composable
internal fun guideInk(): Color = if (LocalSimpleMode.current) MaterialTheme.colorScheme.onSurface else TrainingColors.Ink

/** The button under a film. */
@Composable
internal fun GuideAction(text: String, onClick: () -> Unit) {
    val simple = LocalSimpleMode.current
    com.wdtt.client.ui.components.control.ArdttButton(
        text = text, onClick = hapticClick(onClick), modifier = Modifier.fillMaxWidth(),
        containerColor = if (simple) null else TrainingColors.Ink, contentColor = if (simple) null else TrainingColors.Ground,
    )
}

/** That this is the training, what it is about (null — the list of all films), and the way out of it. */
@Composable
internal fun GuideHeader(title: String?, onDismiss: () -> Unit) {
    val ink = guideInk()
    // Simple mode: a flat grey band instead of the blue window.
    val band = if (LocalSimpleMode.current) Modifier.padding(horizontal = FilmSide).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f), RoundedCornerShape(SceneCorner)).padding(start = 12.dp) else Modifier.padding(start = WordsSide, end = FilmSide)
    Row(Modifier.fillMaxWidth().then(band), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
        androidx.compose.material3.Icon(Icons.Rounded.School, null, Modifier.size(28.dp), ink)
        Column(Modifier.weight(1f)) {
            if (title != null) Text(GUIDE_MARK, color = ink, style = MaterialTheme.typography.labelMedium)
            Text(title ?: GUIDE_MARK, Modifier.semantics { heading() }, ink, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
        }
        androidx.compose.material3.IconButton(onDismiss, Modifier.size(48.dp)) { androidx.compose.material3.Icon(Icons.Rounded.Close, ReportText.CLOSE, Modifier.size(24.dp), ink) }
    }
}

internal const val GUIDE_MARK = "Обучение"

/**
 * The window of a film: as high as the screen lets it be, the film takes all the height the
 * words and the button under it leave. Still pictures and a very low window scroll instead.
 */
@Composable
internal fun GuideSheet(film: GuideFilm, onDismiss: () -> Unit, under: (@Composable ColumnScope.() -> Unit)? = null) {
    val still = reducedMotion() || com.wdtt.client.ui.motion.powerSaveOn()
    val tall = !still && LocalConfiguration.current.screenHeightDp >= 520
    com.wdtt.client.ui.components.surface.ArdttBottomSheet(
        onDismissRequest = onDismiss, scrollable = !tall, compact = true, verticalArrangement = Arrangement.spacedBy(10.dp),
        ground = trainingGround(),
    ) {
        GuidePlayer(film, if (tall) Modifier.weight(1f, fill = false) else Modifier, still, tall) { GuideHeader(film.title, onDismiss) }
        if (under != null) Column(Modifier.padding(horizontal = WordsSide), verticalArrangement = Arrangement.spacedBy(12.dp), content = under)
    }
}

/**
 * The film between the lines of its steps with [header] under them and the words of the step, nearly
 * from side to side; [tall] — in all the height given; without animations — the four steps as still pictures.
 */
@Composable
internal fun GuidePlayer(
    film: GuideFilm, modifier: Modifier = Modifier, still: Boolean = reducedMotion() || com.wdtt.client.ui.motion.powerSaveOn(), tall: Boolean = false,
    header: @Composable () -> Unit = {},
) {
    val ink = guideInk()
    val said = film.steps.mapIndexed { i, s -> "${i + 1}. $s." }.joinToString(" ")
    val spoken = Modifier.clearAndSetSemantics { contentDescription = "${film.title}. $said" }
    if (still) {
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            header()
            Column(spoken.padding(horizontal = WordsSide), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                for (row in 0..1) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    for (i in row * 2..row * 2 + 1) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Scene(film, { film.stills[i] }, Modifier.fillMaxWidth().aspectRatio(SCREEN_W / LEAST_H))
                        Text("${i + 1}. ${film.steps[i]}", style = MaterialTheme.typography.bodySmall, color = ink, textAlign = TextAlign.Center)
                    }
                }
            }
        }
        return
    }
    // The window comes up with the first picture in it; the film goes once it is there.
    var up by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(400); up = true }
    // The film's own clock and not an endless animation: a tap turns to another step, a hold stops it.
    val clock = remember(film) { mutableFloatStateOf(0f) }
    var held by remember { mutableStateOf(false) }
    if (up && !held && com.wdtt.client.ui.motion.LocalScreenShown.current) LaunchedEffect(film) {
        // Not the speed of animations set in the system: reading takes as long whatever it is.
        var last = androidx.compose.runtime.withFrameNanos { it }
        while (true) androidx.compose.runtime.withFrameNanos { now ->
            clock.floatValue = (clock.floatValue + minOf((now - last) / 1e9f, 0.1f)) % film.pace.seconds
            last = now
        }
    }
    val at = remember(film) { { film.pace.at(clock.floatValue) } }
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    fun turn(forward: Boolean) {
        haptics.perform(com.wdtt.client.ui.motion.Haptic.Tick)
        clock.floatValue = film.turned(clock.floatValue, forward)
    }
    val turns = Modifier.pointerInput(film) {
        detectTapGestures(
            onPress = { held = true; try { tryAwaitRelease() } finally { held = false } },
            // Held to look at the picture: letting go only starts the film again.
            onLongPress = {},
            onTap = { turn(forward = it.x > size.width / 3f) },
        )
    }
    var again by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { snapshotFlow { at() > film.seconds - 0.3f }.first { it }; again = true }
    val step by remember { derivedStateOf { film.starts.indexOfLast { at() >= it } } }
    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = WordsSide), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            repeat(4) { i ->
                Canvas(Modifier.weight(1f).height(4.dp)) {
                    val from = film.pace.real(film.starts[i])
                    val to = film.pace.real(film.starts.getOrElse(i + 1) { film.seconds })
                    val done = ((clock.floatValue - from) / (to - from)).coerceIn(0f, 1f)
                    drawLine(ink.copy(alpha = 0.28f), Offset(0f, size.height / 2), Offset(size.width, size.height / 2), size.height, StrokeCap.Round)
                    if (done > 0f) drawLine(ink, Offset(0f, size.height / 2), Offset(size.width * done, size.height / 2), size.height, StrokeCap.Round)
                }
            }
        }
        header()
        val picture = Modifier.clearAndSetSemantics {
            contentDescription = "${film.title}. $said"
            customActions = listOf(
                CustomAccessibilityAction(NEXT_STEP) { turn(forward = true); true },
                CustomAccessibilityAction(PREVIOUS_STEP) { turn(forward = false); true },
            )
        }
        if (tall) BoxWithConstraints(picture.weight(1f, fill = false).padding(horizontal = FilmSide).then(turns)) {
            // Never higher than the whole screen in the film.
            val height = minOf(maxHeight, maxWidth * (SCREEN_H / SCREEN_W))
            Scene(film, at, Modifier.size(minOf(maxWidth, height * (SCREEN_W / LEAST_H)), height)) { again }
        } else {
            val height = (LocalConfiguration.current.screenHeightDp * 0.5f).coerceIn(230f, 310f).dp
            Scene(film, at, picture.then(turns).size(height * (SCREEN_W / LEAST_H), height)) { again }
        }
        // The place of the longest step always: the film keeps its size.
        Box(Modifier.padding(horizontal = WordsSide).clearAndSetSemantics {}, contentAlignment = Alignment.TopCenter) {
            film.steps.forEachIndexed { i, s ->
                Text("${i + 1}. $s", Modifier.graphicsLayer { alpha = if (i == step) 1f else 0f }, ink, style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.Bold), textAlign = TextAlign.Center)
            }
        }
    }
}

/** The moment [at] of the film: the screen as wide as the window, moved up and down by the camera. [fades] — it comes out of the end of the film before. */
@Composable
private fun Scene(film: GuideFilm, at: () -> Float, modifier: Modifier, fades: () -> Boolean = { false }) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.clip(RoundedCornerShape(SceneCorner)).background(scheme.background).border(1.dp, scheme.onSurface.copy(alpha = 0.12f), RoundedCornerShape(SceneCorner))) {
        val unit = constraints.maxWidth / SCREEN_W
        val height = constraints.maxHeight / unit
        val corner = with(LocalDensity.current) { SceneCorner.toPx() / unit }.dp
        CompositionLocalProvider(LocalDensity provides Density(unit, 1f)) {
            // The screen is laid out once; the camera only moves what is drawn, by whole pixels: the words stay sharp.
            val screen = Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(SCREEN_W.dp, SCREEN_H.dp)
                .graphicsLayer { translationY = -(film.top(at(), height) * unit).roundToInt().toFloat() }
            Box(Modifier.fillMaxSize().graphicsLayer {
                val t = at()
                // The end flows into the beginning.
                alpha = (if (fades()) part(t, 0f, 0.35f) else 1f) * (1 - part(t, film.seconds - 0.35f, film.seconds))
            }) {
                Box(screen) {
                    film.screen(this, at)
                    film.tips.forEach { if (!it.pinned) TipPicture(it, at) }
                }
                film.over?.let { over ->
                    Box(Modifier.fillMaxSize()) {
                        over(at, corner)
                        film.tips.forEach { if (it.pinned) TipPicture(it, at) }
                    }
                }
                Box(screen) { FingerPicture(film, at) }
            }
        }
    }
}

/** The main screen of a film, without the tab bar; [state]: 0 off, 1 connecting, 2 on, 3 failed. The rest is read while drawing. */
@Composable
internal fun BoxScope.GuideHome(
    at: () -> Float, state: Int, status: String,
    /** When the light began to go round and when it stopped. */
    from: Float, to: Float,
    press: (Float) -> Float,
    /** When it was turned off before that: the light goes back to its edge. */
    off: Float? = null,
    multipleProfiles: Boolean = true,
    card: @Composable ColumnScope.() -> Unit = { ModePicture("Сбалансированный", locked = state == 1 || state == 2) { 0.5f } },
) {
    val scheme = MaterialTheme.colorScheme
    val simple = LocalSimpleMode.current
    val light = mainColor()
    val dark = com.wdtt.client.ui.theme.isDarkSurface()
    val red = scheme.error
    Canvas(Modifier.fillMaxSize()) {
        val t = at()
        if (!simple) drawRect(Brush.radialGradient(listOf(light.copy(alpha = 0.16f), Color.Transparent), Offset(size.width, size.height * 0.75f), size.width * 0.95f))
        val c = Offset(size.width / 2, 156.dp.toPx())
        val r = 62.dp.toPx() * (1 - 0.03f * press(t))
        val failed = if (state == 3) part(t, to, to + 0.25f) else 0f
        val on = if (state == 2) part(t, to, to + 0.35f) else if (off != null) 1 - part(t, off, off + 0.35f) else 0f
        val glow = lerp(light, red, failed)
        // The light behind the button: rests at its edge, goes round while connecting, stops red or stands all round.
        val angle = -0.8f + (minOf(t, to) - from).coerceAtLeast(0f) * 4.2f
        if (simple) drawCircle(if (state == 2) light else scheme.outline, r, c, style = Stroke(5.dp.toPx()))
        else {
            val away = c + Offset(cos(angle), sin(angle)) * (r * 0.42f * (1 - on))
            val reach = r * (1.28f + 0.12f * on)
            drawCircle(Brush.radialGradient(0.62f to glow.copy(alpha = 0.95f), 0.78f to glow.copy(alpha = 0.32f), 1f to Color.Transparent, center = away, radius = reach), reach, away)
        }
        drawCircle(if (dark) Color(0xFF10151F) else Color.White, r, c)
        if (!dark && !simple && on > 0f) drawCircle(light.copy(alpha = 0.16f * on), r, c)
    }
    // The logo and the profile, as over the button of the application.
    com.wdtt.client.ui.theme.BrandWordmark(
        Modifier.align(Alignment.TopStart).offset(18.dp, 42.dp).size((30f * Brand.LOGO_WIDTH / Brand.LOGO_HEIGHT).dp, 30.dp)
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent { drawContent(); drawRect(light, blendMode = BlendMode.SrcIn) },
    )
    Row(Modifier.align(Alignment.TopEnd).offset((-14).dp, 45.dp),
        Arrangement.spacedBy(6.dp), Alignment.CenterVertically) {
        Row(Modifier.height(24.dp).background(scheme.surfaceVariant, CircleShape).padding(horizontal = 8.dp),
            Arrangement.spacedBy(4.dp), Alignment.CenterVertically) {
            Label("Дом", 11.sp, weight = FontWeight.SemiBold)
            if (multipleProfiles) Box(Modifier.size(1.dp, 12.dp).background(scheme.outline))
            val term = TermColors.label("30 дней", TermColors.of(com.wdtt.client.lite.SubscriptionTone.Normal, 30), scheme.surfaceVariant)
            Text(term, color = scheme.onSurfaceVariant, style = MaterialTheme.typography.labelSmall,
                fontSize = 10.sp, maxLines = 1)
            if (multipleProfiles) Picture(Icons.Filled.KeyboardArrowDown, 12.dp, scheme.onSurfaceVariant)
        }
        Picture(Icons.Rounded.NotificationsNone, 17.dp, scheme.onSurface)
    }
    val word = if (state == 3) red else light
    Picture(Icons.Rounded.PowerSettingsNew, 26.dp, word, Modifier.align(Alignment.TopCenter).offset(y = 133.dp))
    Label(listOf("Подключиться", "Подключение", "Отключиться", "Подключиться")[state], 13.sp, Modifier.align(Alignment.TopCenter).offset(y = 160.dp), FontWeight.SemiBold, word)
    Label(status, 13.sp, Modifier.align(Alignment.TopCenter).offset(y = 234.dp), FontWeight.Medium, if (state == 3) red else scheme.onSurfaceVariant)
    Column(
        Modifier.align(Alignment.TopCenter).offset(y = 286.dp).size(228.dp, 54.dp).background(scheme.onSurface.copy(alpha = 0.06f), RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.SpaceBetween, content = card,
    )
}

@Composable
internal fun GuideSwitch() {
    val scheme = MaterialTheme.colorScheme
    Box(Modifier.size(30.dp, 16.dp).background(scheme.onSurface.copy(alpha = .12f), CircleShape).padding(2.dp)) {
        Box(Modifier.size(12.dp).background(scheme.onSurfaceVariant, CircleShape))
    }
}

/** The mode and its slider, the thumb at [place] of the way. */
@Composable
internal fun ColumnScope.ModePicture(name: String, locked: Boolean = false, place: () -> Float) {
    val color = mainColor().copy(alpha = if (locked) 0.55f else 1f)
    val rest = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
        Label(name, 13.sp, weight = FontWeight.Bold, color = mainColor())
        if (locked) Picture(Icons.Rounded.Lock, 10.dp, MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Canvas(Modifier.fillMaxWidth().height(12.dp)) {
        val y = size.height / 2
        val x = 9.dp.toPx() + (size.width - 18.dp.toPx()) * place()
        drawLine(rest, Offset(0f, y), Offset(size.width, y), 5.dp.toPx(), StrokeCap.Round)
        drawLine(color, Offset(0f, y), Offset(x, y), 5.dp.toPx(), StrokeCap.Round)
        drawCircle(color, 6.dp.toPx(), Offset(x, y)); drawCircle(Color.White, 3.dp.toPx(), Offset(x, y))
    }
}

/** The tab «Главная» is pressed at [from]: the main screen comes from the left, the screen of the tab [tab] goes to the right; the bar stays. */
@Composable
internal fun BoxScope.GuideTurn(at: () -> Float, from: Float, tab: Int, home: @Composable BoxScope.() -> Unit, before: @Composable BoxScope.() -> Unit) {
    val here by remember { derivedStateOf { at() >= from } }
    val there by remember { derivedStateOf { at() < from + 0.5f } }
    val turned: () -> Float = { part(at(), from, from + 0.45f) }
    if (here) Box(Modifier.fillMaxSize().graphicsLayer { translationX = -size.width * (1 - turned()) }) { home() }
    if (there) Box(Modifier.fillMaxSize().graphicsLayer { translationX = size.width * turned() }) { before() }
    GuideTabs(if (here) 0 else tab)
}

private val Tabs = listOf("Главная" to Icons.Outlined.VpnKey, "Профили" to Icons.Outlined.Folder, "Обход" to Icons.Outlined.FilterList, "Настройки" to Icons.Outlined.Settings)

/** The tab bar with the tab [chosen] of four. */
@Composable
internal fun BoxScope.GuideTabs(chosen: Int) {
    val scheme = MaterialTheme.colorScheme
    Row(
        // Opaque: the screens change under it.
        Modifier.align(Alignment.TopCenter).offset(y = 376.dp).size(228.dp, 46.dp).background(lerp(scheme.background, scheme.onSurface, 0.09f), CircleShape).padding(3.dp),
    ) {
        Tabs.forEachIndexed { i, (name, icon) ->
            val color = if (i == chosen) mainColor() else scheme.onSurface.copy(alpha = 0.75f)
            Column(
                Modifier.weight(1f).fillMaxHeight().background(if (i == chosen) scheme.onSurface.copy(alpha = 0.1f) else Color.Transparent, CircleShape),
                Arrangement.Center, Alignment.CenterHorizontally,
            ) {
                Picture(icon, 15.dp, color)
                Label(name, 8.5.sp, weight = if (i == chosen) FontWeight.SemiBold else FontWeight.Medium, color = color)
            }
        }
    }
}

/** The dark over the screen under a window that is [open]. */
@Composable
internal fun BoxScope.GuideDim(open: () -> Float) = Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = 0.45f * open())) })

@Composable
internal fun BoxScope.GuideWindow(down: () -> Float, height: Dp = 290.dp, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(height).graphicsLayer { translationY = size.height * down() }
        // A shade off the card the film is shown on.
        .background(lerp(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.onSurface, 0.07f), RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).padding(start = 18.dp, end = 18.dp, top = 9.dp, bottom = 22.dp),
    verticalArrangement = Arrangement.spacedBy(13.dp),
) {
    Box(Modifier.align(Alignment.CenterHorizontally).size(28.dp, 3.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), CircleShape))
    content()
}

@Composable
private fun BoxScope.TipPicture(tip: GuideTip, at: () -> Float) {
    val shown by remember(tip) { derivedStateOf { at() in tip.from..tip.to } }
    if (!shown) return
    val scheme = MaterialTheme.colorScheme
    val fill = scheme.inverseSurface
    fun Density.left(width: Float) = (tip.x.dp.toPx() - width / 2).coerceIn(10.dp.toPx(), maxOf(10.dp.toPx(), (SCREEN_W - 10).dp.toPx() - width))
    Box(
        Modifier.align(Alignment.TopCenter).offset(y = if (tip.under) tip.y.dp else (tip.y - 35f).dp).height(35.dp).layout { measurable, limits ->
            val placed = measurable.measure(limits)
            // Over what it points at, but never past the sides of the screen.
            layout(placed.width, placed.height) { placed.place((left(placed.width.toFloat()) - (SCREEN_W.dp.toPx() - placed.width) / 2).toInt(), 0) }
        }.graphicsLayer {
            val k = part(at(), tip.from, tip.from + 0.25f) * (1 - part(at(), tip.to - 0.2f, tip.to))
            alpha = k
            scaleX = 0.85f + 0.15f * k; scaleY = scaleX
            transformOrigin = TransformOrigin((tip.x.dp.toPx() - left(size.width)) / size.width, if (tip.under) 0f else 1f)
        }.drawBehind {
            val arrow = 6.dp.toPx()
            val top = if (tip.under) arrow else 0f
            drawRoundRect(fill, Offset(0f, top), androidx.compose.ui.geometry.Size(size.width, size.height - arrow), androidx.compose.ui.geometry.CornerRadius(9.dp.toPx()))
            val base = if (tip.under) arrow + 0.5f else size.height - arrow - 0.5f
            val c = tip.x.dp.toPx() - left(size.width)
            drawPath(androidx.compose.ui.graphics.Path().apply {
                moveTo(c - arrow, base); lineTo(c, if (tip.under) 0f else size.height); lineTo(c + arrow, base); close()
            }, fill)
        }.padding(start = 11.dp, end = 11.dp, top = if (tip.under) 6.dp else 0.dp, bottom = if (tip.under) 0.dp else 6.dp),
        Alignment.Center,
    ) { Label(tip.text, 12.sp, weight = FontWeight.Medium, color = scheme.inverseOnSurface) }
}

@Composable
private fun FingerPicture(film: GuideFilm, at: () -> Float) {
    val dark = com.wdtt.client.ui.theme.isDarkSurface()
    Canvas(Modifier.fillMaxSize()) {
        val f = film.finger(at())
        if (f.alpha <= 0f) return@Canvas
        val c = Offset(f.x.dp.toPx(), f.y.dp.toPx())
        val r = (17f - 4f * f.press).dp.toPx()
        if (f.press > 0f) drawCircle((if (dark) Color.White else Color.Black).copy(alpha = 0.18f * f.press), r * (1f + f.press), c)
        drawCircle((if (dark) Color.White else Color(0xFF2B3442)).copy(alpha = (0.3f + 0.25f * f.press) * f.alpha), r, c)
        drawCircle(Color.White.copy(alpha = 0.9f * f.alpha), r, c, style = Stroke(1.5.dp.toPx()))
    }
}

/** A button of a window; [main] — filled, or in the soft colour of the second ones. */
@Composable
internal fun GuideButton(text: String, main: Boolean = true, icon: ImageVector? = null, tint: Color = mainColor()) {
    val color = if (main) com.wdtt.client.ui.theme.levelLook()?.onButton ?: MaterialTheme.colorScheme.onPrimary else tint
    Row(
        Modifier.fillMaxWidth().height(if (main) 42.dp else 38.dp)
            .background(if (main) com.wdtt.client.ui.theme.levelLook()?.button ?: MaterialTheme.colorScheme.primary else tint.copy(alpha = 0.12f), RoundedCornerShape(15.dp)),
        Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        icon?.let { Picture(it, 14.dp, color) }
        Label(text, if (icon == null || main) 13.sp else 11.5.sp, weight = FontWeight.SemiBold, color = color)
    }
}

@Composable
internal fun Picture(icon: ImageVector, size: Dp, color: Color, modifier: Modifier = Modifier) = androidx.compose.material3.Icon(icon, null, modifier.size(size), color)

@Composable
internal fun Bar(width: Dp, height: Dp) = Box(Modifier.size(width, height).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f), CircleShape))

@Composable
internal fun Label(text: String, size: androidx.compose.ui.unit.TextUnit, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Normal, color: Color = MaterialTheme.colorScheme.onSurface, digits: String? = null, centered: Boolean = false) =
    Text(text, modifier, color, style = MaterialTheme.typography.bodyMedium.copy(textAlign = if (centered) androidx.compose.ui.text.style.TextAlign.Center else androidx.compose.ui.text.style.TextAlign.Unspecified, fontSize = size, lineHeight = size * 1.3f, fontWeight = weight, fontFeatureSettings = digits), maxLines = 2)

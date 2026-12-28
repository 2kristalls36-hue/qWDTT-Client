package com.wdtt.client.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wdtt.client.ui.LocalSimpleMode
import com.wdtt.client.ui.theme.mainColor
import kotlin.math.cos
import kotlin.math.sin

/** One press of the film's finger: at [x], [y] at the moment [at]; [until] later than that — held and led to [toX], [toY]. */
internal class GuideTap(val x: Float, val y: Float, val at: Float, val until: Float = at, val toX: Float = x, val toY: Float = y)

/** A note at what the camera is on, one at a time; [y] is the edge it points at, from under it or from over it. */
internal class GuideTip(val from: Float, val to: Float, val y: Float, val under: Boolean, val text: String, val x: Float = SCREEN_W / 2)

/** What of the screen is in view: the middle of it and how much nearer than its whole width. */
internal class GuideView(val x: Float, val y: Float, val zoom: Float)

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
    /** The camera comes up to what the step is about and draws back between the steps. */
    val shots: List<Pair<Float, GuideView>>,
    /** Under the film: what a picture cannot say. */
    val note: String? = null,
    val screen: @Composable BoxScope.(at: () -> Float) -> Unit,
)

internal const val SCREEN_W = 260f
internal const val SCREEN_H = 440f

private fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
internal fun part(t: Float, from: Float, to: Float) = ease((t - from) / (to - from))
/** 1 from [from] to [to], with short passages at both ends. */
internal fun during(t: Float, from: Float, to: Float, turn: Float = 0.25f) = part(t, from, from + turn) * (1 - part(t, to - turn, to))

/** How far a button pressed at the moment [at] is in. */
internal fun pressAt(t: Float, at: Float) = part(t, at - 0.12f, at) * (1 - part(t, at + 0.12f, at + 0.3f))

/** Where the finger is, how visible and how far pressed. */
internal class GuideFinger(val x: Float, val y: Float, val alpha: Float, val press: Float)

internal fun GuideFilm.finger(t: Float): GuideFinger {
    val tap = taps.firstOrNull { t < it.until + 0.7f } ?: return GuideFinger(0f, 0f, 0f, 0f)
    val come = part(t, tap.at - 1.0f, tap.at - 0.25f)
    val led = if (tap.until > tap.at) part(t, tap.at + 0.15f, tap.until - 0.1f) else 0f
    return GuideFinger(
        tap.x + (1 - come) * 40f + (tap.toX - tap.x) * led,
        tap.y + (1 - come) * (if (tap.y > 300f) -86f else 86f) + (tap.toY - tap.y) * led,
        part(t, tap.at - 1.0f, tap.at - 0.6f) * (1 - part(t, tap.until + 0.35f, tap.until + 0.65f)),
        part(t, tap.at - 0.12f, tap.at) * (1 - part(t, tap.until + 0.12f, tap.until + 0.3f)),
    )
}

private fun GuideFilm.view(t: Float): GuideView {
    val next = shots.firstOrNull { it.first > t } ?: return shots.last().second
    val (from, a) = shots.last { it.first <= t }
    val k = part(t, from, next.first)
    fun mix(p: Float, q: Float) = p + (q - p) * k
    return GuideView(mix(a.x, next.second.x), mix(a.y, next.second.y), mix(a.zoom, next.second.zoom))
}

/** The film with the steps under it; without animations — the four steps as still pictures. */
@Composable
internal fun GuidePlayer(film: GuideFilm, modifier: Modifier = Modifier, still: Boolean = reducedMotion() || com.wdtt.client.ui.motion.powerSaveOn()) {
    val said = film.steps.mapIndexed { i, s -> "${i + 1}. $s." }.joinToString(" ")
    val spoken = modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "${film.title}. $said" }
    if (still) {
        Column(spoken, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            for (row in 0..1) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                for (i in row * 2..row * 2 + 1) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Scene(film, { film.stills[i] }, Modifier.fillMaxWidth().height(128.dp))
                    Text("${i + 1}. ${film.steps[i]}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
                }
            }
        }
        return
    }
    val clock = com.wdtt.client.ui.motion.loopWhileShown((film.seconds * 1000).toInt(), "guide", to = film.seconds)
    val step by remember { derivedStateOf { film.starts.indexOfLast { clock.value >= it } } }
    // As tall as a low screen lets it be: the button under the film stays in view.
    val height = minOf(LocalConfiguration.current.screenHeightDp * 0.36f, 310f).dp
    Column(spoken, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Scene(film, { clock.value }, Modifier.fillMaxWidth().height(height))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            val color = mainColor()
            val rest = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
            repeat(4) { i ->
                Canvas(Modifier.weight(1f).height(3.dp)) {
                    val to = film.starts.getOrElse(i + 1) { film.seconds }
                    val done = ((clock.value - film.starts[i]) / (to - film.starts[i])).coerceIn(0f, 1f)
                    drawLine(rest, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), size.height, StrokeCap.Round)
                    if (done > 0f) drawLine(color, Offset(0f, size.height / 2), Offset(size.width * done, size.height / 2), size.height, StrokeCap.Round)
                }
            }
        }
        // The place of two lines always: a longer step moves nothing.
        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.TopCenter) {
            Text("${step + 1}. ${film.steps[step]}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center)
        }
    }
}

/** The moment [at] of the film: a part of the screen as wide as the place for it, or nearer. */
@Composable
private fun Scene(film: GuideFilm, at: () -> Float, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.clip(RoundedCornerShape(20.dp)).background(scheme.background).border(1.dp, scheme.onSurface.copy(alpha = 0.12f), RoundedCornerShape(20.dp))) {
        val unit = constraints.maxWidth / SCREEN_W
        // The screen is laid out once; the camera only moves and scales what is drawn.
        CompositionLocalProvider(LocalDensity provides Density(unit, 1f)) {
            Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(SCREEN_W.dp, SCREEN_H.dp).graphicsLayer {
                val t = at()
                val v = film.view(t)
                val halfW = constraints.maxWidth / 2f / v.zoom
                val halfH = constraints.maxHeight / 2f / v.zoom
                // Never past the edges of the screen.
                val x = (v.x * unit).coerceIn(halfW, size.width - halfW)
                val y = (v.y * unit).coerceIn(halfH, maxOf(halfH, size.height - halfH))
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = v.zoom; scaleY = v.zoom
                translationX = (halfW - x) * v.zoom; translationY = (halfH - y) * v.zoom
                // The end flows into the beginning.
                alpha = part(t, 0f, 0.35f) * (1 - part(t, film.seconds - 0.35f, film.seconds))
            }) {
                film.screen(this@Box, at)
                film.tips.forEach { TipPicture(it, at) }
                FingerPicture(film, at)
            }
        }
    }
}

/** The main screen of a film; [state]: 0 off, 1 connecting, 2 on, 3 failed. The rest is read while drawing. */
@Composable
internal fun BoxScope.GuideHome(
    at: () -> Float, state: Int, status: String,
    /** When the light began to go round and when it stopped. */
    from: Float, to: Float,
    press: (Float) -> Float,
    card: @Composable ColumnScope.() -> Unit = { Bar(74.dp, 8.dp); Bar(200.dp, 6.dp) },
) {
    val scheme = MaterialTheme.colorScheme
    val simple = LocalSimpleMode.current
    val light = mainColor()
    val dark = com.wdtt.client.ui.theme.isDarkSurface()
    val red = scheme.error
    Canvas(Modifier.fillMaxSize()) {
        val t = at()
        if (!simple) drawRect(Brush.radialGradient(listOf(light.copy(alpha = 0.16f), Color.Transparent), Offset(size.width, size.height * 0.75f), size.width * 0.95f))
        val c = Offset(size.width / 2, 176.dp.toPx())
        val r = 62.dp.toPx() * (1 - 0.03f * press(t))
        val failed = if (state == 3) part(t, to, to + 0.25f) else 0f
        val on = if (state == 2) part(t, to, to + 0.35f) else 0f
        val glow = lerp(light, red, failed)
        // The light behind the button: rests at its edge, goes round while connecting, stops red or stands all round.
        val angle = -0.8f + (minOf(t, to) - from).coerceAtLeast(0f) * 4.2f
        if (simple) drawCircle(if (failed > 0.5f) red else if (state == 2) light else scheme.outline, r, c, style = Stroke(5.dp.toPx()))
        else {
            val away = c + Offset(cos(angle), sin(angle)) * (r * 0.42f * (1 - on))
            val reach = r * (1.28f + 0.12f * on)
            drawCircle(Brush.radialGradient(0.62f to glow.copy(alpha = 0.95f), 0.78f to glow.copy(alpha = 0.32f), 1f to Color.Transparent, center = away, radius = reach), reach, away)
        }
        drawCircle(if (dark) Color(0xFF10151F) else Color.White, r, c)
        if (!dark && !simple && on > 0f) drawCircle(light.copy(alpha = 0.16f * on), r, c)
    }
    Label(
        listOf("Подключиться", "Подключение", "Отключиться", "Подключиться")[state], 13.sp,
        Modifier.align(Alignment.TopCenter).offset(y = 168.dp), FontWeight.SemiBold, if (state == 3) red else light,
    )
    Label(status, 13.sp, Modifier.align(Alignment.TopCenter).offset(y = 264.dp), FontWeight.Medium, if (state == 3) red else scheme.onSurfaceVariant)
    Column(
        Modifier.align(Alignment.TopCenter).offset(y = 304.dp).size(228.dp, 58.dp).background(scheme.onSurface.copy(alpha = 0.06f), RoundedCornerShape(18.dp)).padding(horizontal = 14.dp, vertical = 11.dp),
        verticalArrangement = Arrangement.SpaceBetween, content = card,
    )
    GuideTabs(0)
}

/** The tab bar with the tab [chosen] of four. */
@Composable
internal fun BoxScope.GuideTabs(chosen: Int) = Row(
    Modifier.align(Alignment.TopCenter).offset(y = 376.dp).size(228.dp, 46.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f), CircleShape).padding(horizontal = 18.dp),
    Arrangement.SpaceBetween, Alignment.CenterVertically,
) { repeat(4) { Box(Modifier.size(if (it == chosen) 30.dp else 16.dp, 16.dp).background(if (it == chosen) mainColor() else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.3f), CircleShape)) } }

/** The dark over the screen under a window that is [open]. */
@Composable
internal fun BoxScope.GuideDim(open: () -> Float) = Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = 0.45f * open())) })

@Composable
internal fun BoxScope.GuideWindow(down: () -> Float, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(290.dp).graphicsLayer { translationY = size.height * down() }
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
    fun Density.left(width: Float) = (tip.x.dp.toPx() - width / 2).coerceIn(8.dp.toPx(), maxOf(8.dp.toPx(), (SCREEN_W - 8).dp.toPx() - width))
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

@Composable
internal fun ColumnScope.MainButton(text: String) = Box(
    Modifier.align(Alignment.CenterHorizontally).size(180.dp, 44.dp).background(com.wdtt.client.ui.theme.levelLook()?.button ?: MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)), Alignment.Center,
) { Label(text, 14.sp, weight = FontWeight.SemiBold, color = com.wdtt.client.ui.theme.levelLook()?.onButton ?: MaterialTheme.colorScheme.onPrimary) }

@Composable
internal fun Bar(width: Dp, height: Dp) = Box(Modifier.size(width, height).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f), CircleShape))

@Composable
internal fun Label(text: String, size: androidx.compose.ui.unit.TextUnit, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Normal, color: Color = MaterialTheme.colorScheme.onSurface) =
    Text(text, modifier, color, style = MaterialTheme.typography.bodyMedium.copy(fontSize = size, lineHeight = size * 1.3f, fontWeight = weight, fontFeatureSettings = "tnum"), maxLines = 2)

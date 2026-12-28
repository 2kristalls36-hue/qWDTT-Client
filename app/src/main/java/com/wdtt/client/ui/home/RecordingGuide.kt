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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.semantics.Role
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
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.theme.mainColor
import kotlin.math.cos
import kotlin.math.sin

internal object GuideText {
    const val TITLE = "Как работает запись"
    val STEPS = listOf("Начните запись", "Повторите проблему", "Остановите запись", "Опишите проблему и отправьте отчёт")
    const val NEVER = "Больше не показывать"
}

/** The film in seconds; it has no pictures: the app draws it in its own colours. */
internal const val GUIDE_SECONDS = 16f
private val StepStarts = listOf(0f, 3.2f, 7.8f, 9.6f)
/** The moment that tells the most about each step, for when nothing may move. */
private val StepStills = listOf(2.0f, 6.9f, 8.75f, 12.2f)
private const val SCREEN_W = 260f
private const val SCREEN_H = 440f
private const val WORDS = "Дома не подключается"

/** A note at what the camera is on, one at a time; [y] is the edge it points at, from under it or from over it. */
private data class Tip(val from: Float, val to: Float, val y: Float, val under: Boolean, val text: String)
private val Tips = listOf(
    Tip(1.35f, 2.3f, 370f, false, "Начинает запись"),
    Tip(2.95f, 3.8f, 48f, true, "Запись идёт"),
    Tip(6.75f, 7.7f, 284f, true, "Проблема попала в запись"),
    Tip(8.0f, 8.95f, 48f, true, "Останавливает запись"),
    Tip(10.0f, 11.5f, 317f, true, "Когда и что произошло"),
    Tip(11.85f, 12.7f, 370f, false, "Отправляет отчёт"),
)

private fun ease(x: Float) = x.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
private fun part(t: Float, from: Float, to: Float) = ease((t - from) / (to - from))

/** Where the finger is, how visible and how far pressed. */
private data class Finger(val x: Float, val y: Float, val alpha: Float, val press: Float)

private fun finger(t: Float): Finger {
    // Arrival, press, departure for every tap of the film.
    data class Tap(val x: Float, val y: Float, val at: Float)
    val taps = listOf(Tap(198f, 402f, 2.0f), Tap(160f, 208f, 4.6f), Tap(190f, 38f, 8.7f), Tap(198f, 402f, 12.4f))
    val tap = taps.firstOrNull { t < it.at + 0.7f } ?: return Finger(0f, 0f, 0f, 0f)
    val come = part(t, tap.at - 1.0f, tap.at - 0.25f)
    return Finger(
        tap.x + (1 - come) * 40f, tap.y + (1 - come) * (if (tap.y > 300f) -86f else 86f),
        part(t, tap.at - 1.0f, tap.at - 0.6f) * (1 - part(t, tap.at + 0.35f, tap.at + 0.65f)),
        part(t, tap.at - 0.12f, tap.at) * (1 - part(t, tap.at + 0.12f, tap.at + 0.3f)),
    )
}

/** Up: 0, away under the edge: 1. */
private fun listDown(t: Float) = part(t, 2.2f, 2.7f)
private fun reportDown(t: Float) = 1 - part(t, 9.1f, 9.7f)
private fun recording(t: Float) = part(t, 2.6f, 2.95f) * (1 - part(t, 8.85f, 9.1f))

/** What of the screen is in view: the middle of it and how much nearer than its whole width. */
private data class View(val x: Float, val y: Float, val zoom: Float)

/** The camera comes up to what the step is about and draws back between the steps. */
private val Shots = listOf(
    0.0f to View(130f, 270f, 1f), 0.9f to View(130f, 270f, 1f), 1.8f to View(130f, 380f, 1.3f), 2.2f to View(130f, 380f, 1.3f),
    3.1f to View(130f, 0f, 1f), 3.7f to View(130f, 0f, 1f), 4.4f to View(130f, 185f, 1f), 6.3f to View(130f, 185f, 1f),
    6.9f to View(130f, 246f, 1.15f), 7.5f to View(130f, 246f, 1.15f), 8.4f to View(130f, 0f, 1.4f), 9.0f to View(130f, 0f, 1.4f),
    9.8f to View(130f, 262f, 1.12f), 11.4f to View(130f, 262f, 1.12f), 12.2f to View(130f, 380f, 1.3f), 12.7f to View(130f, 380f, 1.3f),
    13.4f to View(130f, 305f, 1.12f),
)

private fun view(t: Float): View {
    val next = Shots.firstOrNull { it.first > t } ?: return Shots.last().second
    val (from, a) = Shots.last { it.first <= t }
    val k = part(t, from, next.first)
    fun mix(p: Float, q: Float) = p + (q - p) * k
    return View(mix(a.x, next.second.x), mix(a.y, next.second.y), mix(a.zoom, next.second.zoom))
}

/** The film with the steps under it; without animations — the four steps as still pictures. */
@Composable
internal fun RecordingGuide(modifier: Modifier = Modifier, still: Boolean = reducedMotion() || com.wdtt.client.ui.motion.powerSaveOn()) {
    val said = GuideText.STEPS.mapIndexed { i, s -> "${i + 1}. $s." }.joinToString(" ")
    val spoken = modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "${GuideText.TITLE}. $said" }
    if (still) {
        Column(spoken, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            for (row in 0..1) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                for (i in row * 2..row * 2 + 1) Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Scene({ StepStills[i] }, Modifier.fillMaxWidth().height(128.dp))
                    Text("${i + 1}. ${GuideText.STEPS[i]}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
                }
            }
        }
        return
    }
    val clock = com.wdtt.client.ui.motion.loopWhileShown((GUIDE_SECONDS * 1000).toInt(), "recording guide", to = GUIDE_SECONDS)
    val step by remember { derivedStateOf { StepStarts.indexOfLast { clock.value >= it } } }
    // As tall as a low screen lets it be: the button under the film stays in view.
    val height = minOf(LocalConfiguration.current.screenHeightDp * 0.36f, 310f).dp
    Column(spoken, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Scene({ clock.value }, Modifier.fillMaxWidth().height(height))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            val color = mainColor()
            val rest = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
            repeat(4) { i ->
                Canvas(Modifier.weight(1f).height(3.dp)) {
                    val to = StepStarts.getOrElse(i + 1) { GUIDE_SECONDS }
                    val done = ((clock.value - StepStarts[i]) / (to - StepStarts[i])).coerceIn(0f, 1f)
                    drawLine(rest, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), size.height, StrokeCap.Round)
                    if (done > 0f) drawLine(color, Offset(0f, size.height / 2), Offset(size.width * done, size.height / 2), size.height, StrokeCap.Round)
                }
            }
        }
        // The place of two lines always: a longer step moves nothing.
        Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.TopCenter) {
            Text("${step + 1}. ${GuideText.STEPS[step]}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), textAlign = TextAlign.Center)
        }
    }
}

/** The moment [at] of the film: a part of the screen as wide as the place for it, or nearer. */
@Composable
private fun Scene(at: () -> Float, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.clip(RoundedCornerShape(20.dp)).background(scheme.background).border(1.dp, scheme.onSurface.copy(alpha = 0.12f), RoundedCornerShape(20.dp))) {
        val unit = constraints.maxWidth / SCREEN_W
        // The screen is laid out once; the camera only moves and scales what is drawn.
        CompositionLocalProvider(LocalDensity provides Density(unit, 1f)) {
            Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(SCREEN_W.dp, SCREEN_H.dp).graphicsLayer {
                val t = at()
                val v = view(t)
                val halfW = constraints.maxWidth / 2f / v.zoom
                val halfH = constraints.maxHeight / 2f / v.zoom
                // Never past the edges of the screen.
                val x = (v.x * unit).coerceIn(halfW, size.width - halfW)
                val y = (v.y * unit).coerceIn(halfH, maxOf(halfH, size.height - halfH))
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = v.zoom; scaleY = v.zoom
                translationX = (halfW - x) * v.zoom; translationY = (halfH - y) * v.zoom
                // The end flows into the beginning.
                alpha = part(t, 0f, 0.35f) * (1 - part(t, GUIDE_SECONDS - 0.35f, GUIDE_SECONDS))
            }) {
                HomePicture(at)
                Box(Modifier.fillMaxSize().drawBehind { drawRect(Color.Black.copy(alpha = 0.45f * (1 - minOf(listDown(at()), reportDown(at()))))) })
                Window({ listDown(at()) }) { ListPicture() }
                Window({ reportDown(at()) }) { ReportPicture(at) }
                RecordingPicture(at)
                Tips.forEach { TipPicture(it, at) }
                FingerPicture(at)
            }
        }
    }
}

@Composable
private fun BoxScope.HomePicture(at: () -> Float) {
    val scheme = MaterialTheme.colorScheme
    val simple = LocalSimpleMode.current
    val light = mainColor()
    val dark = com.wdtt.client.ui.theme.isDarkSurface()
    val red = scheme.error
    val state by remember { derivedStateOf { at().let { if (it < 4.65f) 0 else if (it < 6.4f) 1 else 2 } } }
    Canvas(Modifier.fillMaxSize()) {
        val t = at()
        if (!simple) drawRect(Brush.radialGradient(listOf(light.copy(alpha = 0.16f), Color.Transparent), Offset(size.width, size.height * 0.75f), size.width * 0.95f))
        val c = Offset(size.width / 2, 176.dp.toPx())
        val press = if (t in 4f..5.2f) finger(t).press else 0f
        val r = 62.dp.toPx() * (1 - 0.03f * press)
        val failed = part(t, 6.4f, 6.65f)
        val glow = lerp(light, red, failed)
        // The light behind the button: rests at its edge, goes round while connecting, stops red.
        val angle = -0.8f + (minOf(t, 6.4f) - 4.65f).coerceAtLeast(0f) * 4.2f
        if (simple) drawCircle(if (failed > 0.5f) red else scheme.outline, r, c, style = Stroke(5.dp.toPx()))
        else {
            val from = c + Offset(cos(angle), sin(angle)) * (r * 0.42f)
            drawCircle(Brush.radialGradient(0.62f to glow.copy(alpha = 0.95f), 0.78f to glow.copy(alpha = 0.32f), 1f to Color.Transparent, center = from, radius = r * 1.28f), r * 1.28f, from)
        }
        drawCircle(if (dark) Color(0xFF10151F) else Color.White, r, c)
    }
    Label(
        if (state == 1) "Подключение" else "Подключиться", 13.sp,
        Modifier.align(Alignment.TopCenter).offset(y = 168.dp), FontWeight.SemiBold, if (state == 2) red else light,
    )
    Label(
        listOf("Не подключено", "Подключение…", "Сервер не отвечает.")[state], 13.sp,
        Modifier.align(Alignment.TopCenter).offset(y = 264.dp), FontWeight.Medium, if (state == 2) red else scheme.onSurfaceVariant,
    )
    Column(
        Modifier.align(Alignment.TopCenter).offset(y = 304.dp).size(228.dp, 58.dp).background(scheme.onSurface.copy(alpha = 0.06f), RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) { Bar(74.dp, 8.dp); Bar(200.dp, 6.dp) }
    Row(
        Modifier.align(Alignment.TopCenter).offset(y = 376.dp).size(228.dp, 46.dp).background(scheme.onSurface.copy(alpha = 0.09f), CircleShape).padding(horizontal = 18.dp),
        Arrangement.SpaceBetween, Alignment.CenterVertically,
    ) { repeat(4) { Box(Modifier.size(if (it == 0) 30.dp else 16.dp, 16.dp).background(if (it == 0) light else scheme.onSurface.copy(alpha = 0.3f), CircleShape)) } }
}

@Composable
private fun BoxScope.Window(down: () -> Float, content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(290.dp).graphicsLayer { translationY = size.height * down() }
        // A shade off the card the film is shown on.
        .background(lerp(MaterialTheme.colorScheme.surface, MaterialTheme.colorScheme.onSurface, 0.07f), RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).padding(start = 18.dp, end = 18.dp, top = 9.dp, bottom = 22.dp),
    verticalArrangement = Arrangement.spacedBy(13.dp),
) {
    Box(Modifier.align(Alignment.CenterHorizontally).size(28.dp, 3.dp).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f), CircleShape))
    content()
}

@Composable
private fun ColumnScope.ListPicture() {
    val scheme = MaterialTheme.colorScheme
    Label(ReportText.ENTRY, 17.sp, weight = FontWeight.Bold)
    Row(Modifier.fillMaxWidth().height(38.dp).border(1.dp, scheme.onSurface.copy(alpha = 0.18f), CircleShape).padding(2.dp)) {
        Box(Modifier.weight(1f).fillMaxHeight(), Alignment.Center) { Label(ReportText.TAB_JOURNAL, 13.sp) }
        Box(Modifier.weight(1f).fillMaxHeight().background(scheme.onSurface.copy(alpha = 0.1f), CircleShape), Alignment.Center) {
            Label(ReportText.TAB_RECORDS, 13.sp, weight = FontWeight.SemiBold, color = mainColor())
        }
    }
    Label(ReportText.NONE, 12.sp, color = scheme.onSurfaceVariant)
    Box(Modifier.weight(1f))
    MainButton(ReportText.START)
}

@Composable
private fun ColumnScope.ReportPicture(at: () -> Float) {
    val scheme = MaterialTheme.colorScheme
    val sent by remember { derivedStateOf { at() >= 12.75f } }
    val typed by remember { derivedStateOf { (((at() - 9.9f) / 1.4f).coerceIn(0f, 1f) * WORDS.length).toInt() } }
    if (sent) {
        val color = mainColor()
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Canvas(Modifier.size(64.dp)) {
                    val k = part(at(), 12.75f, 13.25f)
                    drawCircle(color.copy(alpha = 0.16f * k))
                    val a = Offset(size.width * 0.29f, size.height * 0.52f); val b = Offset(size.width * 0.44f, size.height * 0.67f); val c = Offset(size.width * 0.72f, size.height * 0.36f)
                    val pen = 4.dp.toPx()
                    if (k > 0f) drawLine(color, a, a + (b - a) * (k / 0.4f).coerceAtMost(1f), pen, StrokeCap.Round)
                    if (k > 0.4f) drawLine(color, b, b + (c - b) * ((k - 0.4f) / 0.6f), pen, StrokeCap.Round)
                }
                Label("Отчёт отправлен", 17.sp, weight = FontWeight.Bold)
            }
        }
        return
    }
    Label(ReportText.SHEET, 17.sp, weight = FontWeight.Bold)
    Label(ReportText.WORDS, 12.sp, color = scheme.onSurfaceVariant)
    Box(Modifier.fillMaxWidth().height(74.dp).border(1.5.dp, mainColor(), RoundedCornerShape(12.dp)).padding(11.dp)) { Label(WORDS.take(typed), 14.sp) }
    Box(Modifier.weight(1f))
    MainButton(ReportText.SEND)
}

@Composable
private fun BoxScope.RecordingPicture(at: () -> Float) {
    val red = Color(0xFFFF453A)
    val clock by remember { derivedStateOf { ReportText.clock(((at() - 2.6f).coerceAtLeast(0f) * 1000).toLong()) } }
    // The corners of the place it is shown in.
    val corner = RoundedCornerShape(16.dp)
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = recording(at()) }.border(3.dp, red, corner))
    Row(
        Modifier.align(Alignment.TopCenter).offset(y = 16.dp).graphicsLayer { recording(at()).let { alpha = it; scaleX = 0.6f + 0.4f * it; scaleY = scaleX } }
            .height(28.dp).background(Color.Black, CircleShape).padding(horizontal = 12.dp),
        Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(red, CircleShape))
        Label(clock, 12.sp, weight = FontWeight.SemiBold, color = Color.White)
        Label(ReportText.ISLAND_STOP, 12.sp, weight = FontWeight.SemiBold, color = Color.White)
    }
}

@Composable
private fun BoxScope.TipPicture(tip: Tip, at: () -> Float) {
    val shown by remember(tip) { derivedStateOf { at() in tip.from..tip.to } }
    if (!shown) return
    val scheme = MaterialTheme.colorScheme
    val fill = scheme.inverseSurface
    Box(
        Modifier.align(Alignment.TopCenter).offset(y = if (tip.under) tip.y.dp else (tip.y - 35f).dp).height(35.dp).graphicsLayer {
            val k = part(at(), tip.from, tip.from + 0.25f) * (1 - part(at(), tip.to - 0.2f, tip.to))
            alpha = k
            scaleX = 0.85f + 0.15f * k; scaleY = scaleX
            transformOrigin = TransformOrigin(0.5f, if (tip.under) 0f else 1f)
        }.drawBehind {
            val arrow = 6.dp.toPx()
            val top = if (tip.under) arrow else 0f
            drawRoundRect(fill, Offset(0f, top), androidx.compose.ui.geometry.Size(size.width, size.height - arrow), androidx.compose.ui.geometry.CornerRadius(9.dp.toPx()))
            val base = if (tip.under) arrow + 0.5f else size.height - arrow - 0.5f
            val c = size.width / 2
            drawPath(androidx.compose.ui.graphics.Path().apply {
                moveTo(c - arrow, base); lineTo(c, if (tip.under) 0f else size.height); lineTo(c + arrow, base); close()
            }, fill)
        }.padding(start = 11.dp, end = 11.dp, top = if (tip.under) 6.dp else 0.dp, bottom = if (tip.under) 0.dp else 6.dp),
        Alignment.Center,
    ) { Label(tip.text, 12.sp, weight = FontWeight.Medium, color = scheme.inverseOnSurface) }
}

@Composable
private fun FingerPicture(at: () -> Float) {
    val dark = com.wdtt.client.ui.theme.isDarkSurface()
    Canvas(Modifier.fillMaxSize()) {
        val f = finger(at())
        if (f.alpha <= 0f) return@Canvas
        val c = Offset(f.x.dp.toPx(), f.y.dp.toPx())
        val r = (17f - 4f * f.press).dp.toPx()
        if (f.press > 0f) drawCircle((if (dark) Color.White else Color.Black).copy(alpha = 0.18f * f.press), r * (1f + f.press), c)
        drawCircle((if (dark) Color.White else Color(0xFF2B3442)).copy(alpha = (0.3f + 0.25f * f.press) * f.alpha), r, c)
        drawCircle(Color.White.copy(alpha = 0.9f * f.alpha), r, c, style = Stroke(1.5.dp.toPx()))
    }
}

@Composable
private fun ColumnScope.MainButton(text: String) = Box(
    Modifier.align(Alignment.CenterHorizontally).size(180.dp, 44.dp).background(com.wdtt.client.ui.theme.levelLook()?.button ?: MaterialTheme.colorScheme.primary, RoundedCornerShape(16.dp)), Alignment.Center,
) { Label(text, 14.sp, weight = FontWeight.SemiBold, color = com.wdtt.client.ui.theme.levelLook()?.onButton ?: MaterialTheme.colorScheme.onPrimary) }

@Composable
private fun Bar(width: Dp, height: Dp) = Box(Modifier.size(width, height).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.2f), CircleShape))

@Composable
private fun Label(text: String, size: androidx.compose.ui.unit.TextUnit, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Normal, color: Color = MaterialTheme.colorScheme.onSurface) =
    Text(text, modifier, color, style = MaterialTheme.typography.bodyMedium.copy(fontSize = size, lineHeight = size * 1.3f, fontWeight = weight, fontFeatureSettings = "tnum"), maxLines = 2)

/** Before a recording: the film, «Больше не показывать» and the button that starts it. */
@Composable
internal fun RecordingGuideSheet(onStart: (never: Boolean) -> Unit, onDismiss: () -> Unit) {
    var never by rememberSaveable { mutableStateOf(true) }
    ArdttBottomSheet(onDismissRequest = onDismiss, scrollable = false, maxHeightFraction = 0.92f, modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(GuideText.TITLE, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.semantics { heading() })
        RecordingGuide(Modifier.weight(1f, fill = false))
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(never, role = Role.Checkbox) { never = it }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = never, onCheckedChange = null)
            Text(GuideText.NEVER, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
        }
        ArdttButton(text = ReportText.START, onClick = { onStart(never) }, modifier = Modifier.fillMaxWidth())
    }
}

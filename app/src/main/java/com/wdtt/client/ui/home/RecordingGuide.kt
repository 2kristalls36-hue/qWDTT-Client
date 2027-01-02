package com.wdtt.client.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wdtt.client.ui.theme.mainColor

/** The film of the recording among the keys of [UserGuide]. */
internal const val RECORDING_GUIDE = "recording"

internal object GuideText {
    const val TITLE = "Как работает запись"
    const val NEVER = "Больше не показывать"
}

private const val WORDS = "Режим не переключается"

/** Up: 0, away under the edge: 1. */
private fun listDown(t: Float) = 1 - part(t, 0.65f, 1.15f) + part(t, 4.2f, 4.7f)
private fun reportDown(t: Float) = 1 - part(t, 12.75f, 13.3f) + part(t, 17.9f, 18.4f)
private fun answerDown(t: Float) = 1 - part(t, 18.6f, 19.1f)
private fun recording(t: Float) = part(t, 4.6f, 4.95f) * (1 - part(t, 12.5f, 12.75f))

internal val RecordingFilm = GuideFilm(
    title = GuideText.TITLE,
    steps = listOf("Начните запись в настройках", "Повторите проблему", "Опишите проблему и отправьте отчёт", "Получите ответ разработчика"),
    seconds = 22.5f,
    starts = listOf(0f, 5.8f, 12.8f, 18.0f),
    stills = listOf(4.0f, 10.8f, 14.8f, 21.0f),
    taps = listOf(
        GuideTap(218f, 342f, 0.5f), GuideTap(188f, 262f, 2.2f), GuideTap(218f, 397f, 4.1f), GuideTap(47f, 399f, 6.5f),
        GuideTap(130f, 323f, 8.2f, 9.3f, 196f, 323f), GuideTap(182f, 27f, 12.4f), GuideTap(212f, 397f, 16.0f), GuideTap(212f, 397f, 17.8f),
    ),
    tips = listOf(
        GuideTip(1.2f, 2.4f, 296f, true, "Выберите, что произошло", 186f),
        GuideTip(3.1f, 4.2f, 374f, false, "Начните запись"),
        GuideTip(5.0f, 6.3f, 42f, true, "Запись идёт", pinned = true),
        GuideTip(9.6f, 11.2f, 286f, false, "Проблема попала в запись"),
        GuideTip(11.5f, 12.5f, 42f, true, "Остановите запись", pinned = true),
        GuideTip(13.5f, 15.0f, 316f, true, "Опишите, что произошло"),
        GuideTip(15.1f, 16.1f, 374f, false, "Отправьте отчёт"),
        GuideTip(19.8f, 21.8f, 296f, true, "Здесь появится ответ разработчика"),
    ),
    moves = listOf(GuideMove(0f, 0.01f, GuidePlace.BOTTOM), GuideMove(6.7f, 7.3f, GuidePlace.HOME), GuideMove(11.2f, 11.6f, GuidePlace.TOP), GuideMove(12.7f, 13.3f, GuidePlace.BOTTOM)),
    focus = listOf(16.4f..17.7f, 19.2f..22.3f),
    over = { at, corner -> RecordingPicture(at, corner) },
) { at ->
    // From the settings, scrolled to their end, to the main screen where the problem is.
    GuideTurn(at, 6.6f, 3, home = {
        // The slider does not follow the finger.
        GuideHome(at, 0, "Не подключено", 99f, 99f, { 0f })
    }) { SettingsPicture(at) }
    GuideDim { 1 - minOf(listDown(at()), reportDown(at()), answerDown(at())) }
    GuideWindow({ listDown(at()) }) { ListPicture(at) }
    GuideWindow({ reportDown(at()) }) { ReportPicture(at) }
    GuideWindow({ answerDown(at()) }) { AnswerPicture(at) }
}

@Composable
private fun BoxScope.SettingsPicture(at: () -> Float) {
    val scheme = MaterialTheme.colorScheme
    val coffee = if (com.wdtt.client.ui.theme.isDarkSurface()) SupportColors.Night else SupportColors.Day
    // The end of the list: the end of the updates, the coffee and the two buttons.
    Column(
        Modifier.align(Alignment.TopCenter).offset(y = (-31).dp).size(228.dp, 175.dp).background(scheme.onSurface.copy(alpha = 0.06f), RoundedCornerShape(18.dp)).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.Bottom),
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            Label("Установлена версия", 11.sp, color = scheme.onSurfaceVariant)
            Label(com.wdtt.client.BuildConfig.VERSION_NAME, 11.sp, weight = FontWeight.SemiBold)
        }
        Box(Modifier.fillMaxWidth().height(36.dp)) { GuideButton("Проверить обновления", main = false) }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Label("Сообщать о новых версиях", 11.sp, weight = FontWeight.SemiBold)
            GuideSwitch()
        }
    }
    Column(
        Modifier.align(Alignment.TopCenter).offset(y = 156.dp).size(228.dp, 104.dp).background(coffee.container, RoundedCornerShape(18.dp)).padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
            Canvas(Modifier.size(32.dp, 36.dp)) { drawCoffeeCup(coffee, 0.4f) }
            Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Label(SupportText.TITLE, 13.sp, weight = FontWeight.SemiBold, color = coffee.label)
                for (w in listOf(128, 100)) Box(Modifier.size(w.dp, 5.dp).background(coffee.body.copy(alpha = 0.35f), CircleShape))
            }
        }
        Box(Modifier.fillMaxWidth().height(32.dp).background(coffee.button, RoundedCornerShape(12.dp)), Alignment.Center) { Label(SupportText.ACTION, 12.sp, weight = FontWeight.SemiBold, color = coffee.onButton) }
    }
    Box(Modifier.align(Alignment.TopCenter).offset(y = 272.dp).size(228.dp, 40.dp)) { GuideButton(TrainingText.TITLE, main = false) }
    Box(Modifier.align(Alignment.TopCenter).offset(y = 322.dp).size(228.dp, 40.dp).graphicsLayer { scaleX = 1 - 0.04f * pressAt(at(), 0.5f); scaleY = scaleX }) { GuideButton(ReportText.ENTRY, main = false) }
}

@Composable
private fun ColumnScope.ListPicture(at: () -> Float) {
    val scheme = MaterialTheme.colorScheme
    val chosen by remember { derivedStateOf { at() >= 2.3f } }
    val topic = ReportTopic.Screen
    if (!chosen) {
        Label(ReportText.ENTRY, 17.sp, weight = FontWeight.Bold)
        Label(ReportText.WORDS, 12.sp, weight = FontWeight.SemiBold)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (pair in ReportTopic.entries.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach {
                    val (icon, tint) = it.look()
                    Column(
                        Modifier.weight(1f).height(56.dp).graphicsLayer { if (it == topic) { scaleX = 1 - 0.04f * pressAt(at(), 2.2f); scaleY = scaleX } }
                            .background(scheme.onSurface.copy(alpha = 0.06f), RoundedCornerShape(12.dp)).padding(8.dp),
                        verticalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Picture(icon, 16.dp, tint)
                        Label(it.title, 9.sp, weight = FontWeight.SemiBold)
                    }
                }
            }
        }
        return
    }
    Label(topic.title, 16.sp, weight = FontWeight.Bold)
    Column(Modifier.fillMaxWidth().background(scheme.onSurface.copy(alpha = 0.06f), RoundedCornerShape(14.dp)).padding(11.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
        ReportText.STEPS.forEachIndexed { i, step ->
            Row(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(20.dp).background(mainColor().copy(alpha = 0.16f), CircleShape), Alignment.Center) { Label("${i + 1}", 11.sp, weight = FontWeight.Bold, color = mainColor()) }
                Label(step, 11.sp)
            }
        }
    }
    Box(Modifier.weight(1f))
    GuideButton(ReportText.START)
}

@Composable
private fun ColumnScope.ReportPicture(at: () -> Float) {
    val scheme = MaterialTheme.colorScheme
    val sent by remember { derivedStateOf { at() >= 16.05f } }
    val typed by remember { derivedStateOf { (((at() - 13.5f) / 1.3f).coerceIn(0f, 1f) * WORDS.length).toInt() } }
    if (sent) {
        Box(Modifier.weight(1f).fillMaxWidth(), Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StateRing(ReportTone.Going, RingSign.Sent, 1, 64.dp) { part(at(), 16.05f, 16.55f) }
                Label(ReportText.sent(12), 17.sp, weight = FontWeight.Bold)
                Label(ReportText.NUMBER_HINT, 10.sp, color = scheme.onSurfaceVariant, centered = true)
            }
        }
        GuideButton(ReportText.CLOSE)
        return
    }
    Label(ReportText.SHEET, 17.sp, weight = FontWeight.Bold)
    Label(ReportText.COMMENT, 12.sp, color = scheme.onSurfaceVariant)
    Box(Modifier.fillMaxWidth().height(74.dp).border(1.5.dp, mainColor(), RoundedCornerShape(12.dp)).padding(11.dp)) { Label(WORDS.take(typed), 14.sp) }
    Box(Modifier.weight(1f))
    GuideButton(ReportText.SEND)
}

/** Later: the answer is over everything else in «Обратная связь». */
@Composable
private fun ColumnScope.AnswerPicture(at: () -> Float) {
    val scheme = MaterialTheme.colorScheme
    val simple = com.wdtt.client.ui.LocalSimpleMode.current
    val color = ReportTone.Done.color()
    val shape = RoundedCornerShape(16.dp)
    Label(ReportText.ENTRY, 17.sp, weight = FontWeight.Bold)
    Row(
        Modifier.fillMaxWidth()
            .then(
                if (simple) Modifier.background(scheme.onSurface.copy(alpha = 0.06f), shape)
                else Modifier.background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.30f), color.copy(alpha = 0.06f))), shape).border(1.dp, color.copy(alpha = 0.32f), shape),
            ).padding(12.dp),
        Arrangement.spacedBy(12.dp), Alignment.CenterVertically,
    ) {
        StateRing(ReportTone.Done, RingSign.Done, 3, 44.dp) { 3 * part(at(), 19.0f, 19.8f) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Label(ReportText.FRESH, 10.sp, weight = FontWeight.SemiBold, color = color)
            Label(WORDS, 13.sp, weight = FontWeight.SemiBold)
            Label("Исправлено в новой версии", 10.sp, color = scheme.onSurfaceVariant)
        }
    }
}

/** The frame along the edge of the window, with its corners, and the island. */
@Composable
private fun BoxScope.RecordingPicture(at: () -> Float, corner: Dp) {
    val red = Color(0xFFFF453A)
    val clock by remember { derivedStateOf { ReportText.clock(((RecordingFilm.pace.real(at()) - RecordingFilm.pace.real(4.6f)).coerceAtLeast(0f) * 1000).toLong()) } }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = recording(at()) }.border(3.dp, red, RoundedCornerShape(corner)))
    Row(
        Modifier.align(Alignment.TopCenter).offset(y = 12.dp).graphicsLayer { recording(at()).let { alpha = it; scaleX = 0.6f + 0.4f * it; scaleY = scaleX } }
            .height(26.dp).background(Color.Black, CircleShape).padding(horizontal = 12.dp),
        Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).background(red, CircleShape))
        Label(clock, 12.sp, weight = FontWeight.SemiBold, color = Color.White, digits = "tnum")
        Label(ReportText.ISLAND_STOP, 12.sp, weight = FontWeight.SemiBold, color = Color.White)
    }
}

/**
 * Before a recording ([onStart]): the film, «Больше не показывать» and the button that starts it.
 * Opened to be looked at, without [onStart], it only closes.
 */
@Composable
internal fun RecordingGuideSheet(onStart: ((never: Boolean) -> Unit)?, onDismiss: () -> Unit) {
    var never by rememberSaveable { mutableStateOf(true) }
    GuideSheet(RecordingFilm, onDismiss) {
        if (onStart == null) return@GuideSheet
        val ink = guideInk()
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(never, role = Role.Checkbox) { never = it }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = never, onCheckedChange = null,
                colors = if (com.wdtt.client.ui.LocalSimpleMode.current) androidx.compose.material3.CheckboxDefaults.colors()
                else androidx.compose.material3.CheckboxDefaults.colors(checkedColor = ink, uncheckedColor = ink, checkmarkColor = TrainingColors.Ground),
            )
            Text(GuideText.NEVER, color = ink, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
        }
        GuideAction(ReportText.START) { onStart(never) }
    }
}

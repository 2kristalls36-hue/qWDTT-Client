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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.theme.mainColor

internal object GuideText {
    const val TITLE = "Как работает запись"
    const val NEVER = "Больше не показывать"
}

private const val WORDS = "Дома не подключается"

/** Up: 0, away under the edge: 1. */
private fun listDown(t: Float) = part(t, 2.2f, 2.7f)
private fun reportDown(t: Float) = 1 - part(t, 9.1f, 9.7f)
private fun recording(t: Float) = part(t, 2.6f, 2.95f) * (1 - part(t, 8.85f, 9.1f))

internal val RecordingFilm = GuideFilm(
    title = GuideText.TITLE,
    steps = listOf("Начните запись", "Повторите проблему", "Остановите запись", "Опишите проблему и отправьте отчёт"),
    seconds = 16f,
    starts = listOf(0f, 3.2f, 7.8f, 9.6f),
    stills = listOf(2.0f, 6.9f, 8.75f, 12.2f),
    taps = listOf(GuideTap(198f, 402f, 2.0f), GuideTap(160f, 208f, 4.6f), GuideTap(190f, 38f, 8.7f), GuideTap(198f, 402f, 12.4f)),
    tips = listOf(
        GuideTip(1.35f, 2.3f, 370f, false, "Начинает запись"),
        GuideTip(2.95f, 3.8f, 48f, true, "Запись идёт"),
        GuideTip(6.75f, 7.7f, 284f, true, "Проблема попала в запись"),
        GuideTip(8.0f, 8.95f, 48f, true, "Останавливает запись"),
        GuideTip(10.0f, 11.5f, 317f, true, "Когда и что произошло"),
        GuideTip(11.85f, 12.7f, 370f, false, "Отправляет отчёт"),
    ),
    shots = listOf(
        0.0f to GuideView(130f, 270f, 1f), 0.9f to GuideView(130f, 270f, 1f), 1.8f to GuideView(130f, 380f, 1.3f), 2.2f to GuideView(130f, 380f, 1.3f),
        3.1f to GuideView(130f, 0f, 1f), 3.7f to GuideView(130f, 0f, 1f), 4.4f to GuideView(130f, 185f, 1f), 6.3f to GuideView(130f, 185f, 1f),
        6.9f to GuideView(130f, 246f, 1.15f), 7.5f to GuideView(130f, 246f, 1.15f), 8.4f to GuideView(130f, 0f, 1.4f), 9.0f to GuideView(130f, 0f, 1.4f),
        9.8f to GuideView(130f, 262f, 1.12f), 11.4f to GuideView(130f, 262f, 1.12f), 12.2f to GuideView(130f, 380f, 1.3f), 12.7f to GuideView(130f, 380f, 1.3f),
        13.4f to GuideView(130f, 305f, 1.12f),
    ),
) { at ->
    val state by remember { derivedStateOf { at().let { if (it < 4.65f) 0 else if (it < 6.4f) 1 else 3 } } }
    GuideHome(at, state, listOf("Не подключено", "Подключение…", "", "Сервер не отвечает.")[state], 4.65f, 6.4f, { pressAt(it, 4.6f) })
    GuideDim { 1 - minOf(listDown(at()), reportDown(at())) }
    GuideWindow({ listDown(at()) }) { ListPicture() }
    GuideWindow({ reportDown(at()) }) { ReportPicture(at) }
    RecordingPicture(at)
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

/**
 * Before a recording ([onStart]): the film, «Больше не показывать» and the button that starts it.
 * Opened to be looked at, without [onStart], it only closes.
 */
@Composable
internal fun RecordingGuideSheet(onStart: ((never: Boolean) -> Unit)?, onDismiss: () -> Unit) {
    var never by rememberSaveable { mutableStateOf(true) }
    ArdttBottomSheet(onDismissRequest = onDismiss, maxHeightFraction = 0.92f, modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(GuideText.TITLE, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.semantics { heading() })
        GuidePlayer(RecordingFilm)
        if (onStart == null) {
            ArdttButton(text = ReportText.CLOSE, onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            return@ArdttBottomSheet
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(never, role = Role.Checkbox) { never = it }, verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = never, onCheckedChange = null)
            Text(GuideText.NEVER, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 12.dp))
        }
        ArdttButton(text = ReportText.START, onClick = { onStart(never) }, modifier = Modifier.fillMaxWidth())
    }
}

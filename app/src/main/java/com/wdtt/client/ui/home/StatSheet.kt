package com.wdtt.client.ui.home

import android.os.SystemClock
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wdtt.client.Sample
import com.wdtt.client.Snapshot
import com.wdtt.client.pingRange
import com.wdtt.client.speed
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToLong
import kotlinx.coroutines.delay

internal enum class StatKind(val title: String) {
    Time("Время подключения"),
    Traffic("Трафик за сеанс"),
    Ping("Задержка")
}

@Composable
private fun StatIcon(kind: StatKind, accent: Color) {
    Canvas(Modifier.size(22.dp)) {
        val unit = size.minDimension / 22f
        fun line(x: Int, y: Int, endX: Int, endY: Int) = drawLine(
            accent, Offset(x * unit, y * unit), Offset(endX * unit, endY * unit),
            2.dp.toPx(), StrokeCap.Round
        )
        when (kind) {
            StatKind.Time -> {
                drawCircle(accent, 9 * unit, style = Stroke(2.dp.toPx()))
                line(11, 6, 11, 11)
                line(11, 11, 15, 13)
            }
            StatKind.Traffic -> {
                line(6, 3, 6, 19)
                line(2, 15, 6, 19)
                line(10, 15, 6, 19)
                line(16, 19, 16, 3)
                line(12, 7, 16, 3)
                line(20, 7, 16, 3)
            }
            StatKind.Ping -> {
                line(1, 11, 6, 11)
                line(6, 11, 9, 3)
                line(9, 3, 13, 19)
                line(13, 19, 16, 11)
                line(16, 11, 21, 11)
            }
        }
    }
}

private fun rate(v: Double) = if (v < 1) "${(v * 1024).roundToLong()} КБ/с" else "${formatMb(v)}/с"
private fun ms(v: Long?) = if (v == null || v <= 0) "—" else "$v мс"

@Composable
internal fun StatSheet(
    kind: StatKind, connected: Boolean, data: Snapshot, since: Long, mobile: Boolean,
    lifetime: Double?, accent: Color, wall: () -> Long = System::currentTimeMillis,
    elapsed: () -> Long = SystemClock::elapsedRealtime, onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var now by remember { mutableLongStateOf(wall()) }
    var end by remember(data) { mutableLongStateOf(elapsed()) }
    LaunchedEffect(connected, data) {
        while (connected) {
            now = wall()
            end = elapsed()
            delay(1000)
        }
    }
    ArdttBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(accent.copy(alpha = .16f))
                .border(1.dp, accent.copy(alpha = .45f), CircleShape), contentAlignment = Alignment.Center) {
                StatIcon(kind, accent)
            }
            Text(kind.title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold)
        }
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(scheme.surfaceVariant)
            .padding(horizontal = 16.dp, vertical = 4.dp)) {
            val all = data.samples
            val indices = all.indices.filter { all[it].time in (end - 300_000)..end }
            when {
                !connected || all.isEmpty() -> Text(
                    if (connected) "Ожидание данных." else "Нет подключения.\nДанные доступны во время подключения.",
                    Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
                kind == StatKind.Time -> {
                    val duration = sessionDuration(now - since)
                    Text(duration,
                        Modifier.padding(vertical = 12.dp).align(Alignment.CenterHorizontally)
                            .semantics { contentDescription = "Длительность сеанса: $duration" },
                        style = MaterialTheme.typography.displaySmall)
                    val zone = ZoneId.systemDefault()
                    val start = Instant.ofEpochMilli(since).atZone(zone)
                    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                    val pattern = if (start.toLocalDate() == today) "HH:mm" else "d MMM, HH:mm"
                    Rule()
                    DetailRow("Начало сеанса", start.format(DateTimeFormatter.ofPattern(pattern, Locale("ru"))))
                    Rule()
                    DetailRow("Перерывы в подключении", if (data.breaks == 0) "Нет"
                        else "${data.breaks} · всего ${data.breakMs / 1000} с")
                    Rule()
                    DetailRow("Сеть", if (mobile) "Мобильная сеть" else "Wi‑Fi")
                }
                kind == StatKind.Ping -> {
                    val recent = indices.map { all[it] }
                    val range = pingRange(recent)
                    DetailRow("Сейчас", ms(recent.lastOrNull()?.pingMs))
                    Rule()
                    DetailRow("Средняя", ms(range?.avg))
                    Rule()
                    DetailRow("Наименьшая", ms(range?.min))
                    Rule()
                    DetailRow("Наибольшая", ms(range?.max))
                    Rule()
                    SessionChart("Задержка за 5 минут", end, listOf(Line(accent,
                        recent.filter { it.pingMs > 0 }.map { Point(it.time, it.pingMs.toDouble(), PingColors.of(it.pingMs)) },
                        range?.let { "от ${it.min} до ${it.max} мс" } ?: "Ожидание данных.")))
                }
                else -> {
                    fun series(counter: (Sample) -> Double) = indices.filter { it > 0 }.map {
                        Point(all[it].time, speed(all, it, counter))
                    }
                    val down = series(Sample::downMb)
                    val up = series(Sample::upMb)
                    val secondary = scheme.secondary
                    TrafficAmount(true, all.last().downMb, accent)
                    Rule()
                    TrafficAmount(false, all.last().upMb, accent)
                    Rule()
                    DetailRow("Скорость получения", down.lastOrNull()?.let { rate(it.value) } ?: "—")
                    Rule()
                    DetailRow("Скорость отправки", up.lastOrNull()?.let { rate(it.value) } ?: "—")
                    Rule()
                    SessionChart("Скорость за 5 минут", end, listOf(
                        Line(accent, down, "Получено", true), Line(secondary, up, "Отправлено", true)))
                    Rule()
                    DetailRow("За всё время на этом устройстве", lifetime?.let(::formatMb) ?: "—")
                }
            }
        }
    }
}

@Composable private fun Rule() = HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .18f))

@Composable private fun TrafficAmount(down: Boolean, amount: Double, accent: Color) {
    DetailRow(if (down) "Получено" else "Отправлено", formatMb(amount)) {
        Canvas(Modifier.size(15.dp)) {
            drawTrafficGlyph(TrafficStyle.Drawn, down, accent, accent, 1f, DRAWN_ARROW_WHOLE)
        }
    }
}

private data class Point(val time: Long, val value: Double, val tint: Color? = null)
private data class Line(val color: Color, val points: List<Point>, val label: String, val legend: Boolean = false)

@Composable private fun SessionChart(caption: String, end: Long, lines: List<Line>) {
    val grid = MaterialTheme.colorScheme.outline.copy(alpha = .18f)
    val max = lines.maxOf { line -> line.points.maxOfOrNull { it.value } ?: 0.0 }.coerceAtLeast(.001)
    val summary = lines.joinToString(", ") { line ->
        if (!line.legend) line.label else line.label + " " +
            (line.points.maxOfOrNull { it.value }?.let { "до ${rate(it)}" } ?: "—")
    }
    Column(Modifier.semantics(mergeDescendants = true) {}) {
        Text(caption, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.titleSmall)
        Canvas(Modifier.fillMaxWidth().height(120.dp).padding(4.dp).semantics {
            contentDescription = summary
        }) {
            repeat(4) {
                val y = size.height * it / 3
                drawLine(grid, Offset(0f, y), Offset(size.width, y), 1.dp.toPx())
            }
            for (line in lines) {
                val path = Path()
                var prev: Offset? = null
                for (point in line.points) {
                    val x = size.width * (1f - (end - point.time) / 300000f)
                    val y = size.height * (1 - point.value / max).toFloat()
                    val a = prev
                    if (a == null) path.moveTo(x, y) else {
                        val mid = (a.x + x) / 2
                        path.cubicTo(mid, a.y, mid, y, x, y)
                    }
                    prev = Offset(x, y)
                }
                drawPath(path, line.color, style = Stroke(2.dp.toPx()))
                prev?.let { drawCircle(line.points.last().tint ?: line.color, 4.dp.toPx(), it) }
            }
        }
    }
    if (lines.first().legend) Row(Modifier.padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (line in lines) {
            Box(Modifier.size(8.dp).background(line.color, CircleShape))
            Text(line.label, style = MaterialTheme.typography.bodySmall)
        }
    }
}

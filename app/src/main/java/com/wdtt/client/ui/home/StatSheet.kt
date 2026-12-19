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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import com.wdtt.client.Sample
import com.wdtt.client.Snapshot
import com.wdtt.client.pingRange
import com.wdtt.client.speed
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.components.surface.LocalGlassBackdrop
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
    val minHeight = sheetBodyMinHeight()
    ArdttBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 20.dp)) {
      StretchColumn(minHeight) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(accent.copy(alpha = .16f))
                .border(1.dp, accent.copy(alpha = .45f), CircleShape), contentAlignment = Alignment.Center) {
                StatIcon(kind, accent)
            }
            Text(kind.title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold)
        }
        val all = data.samples
        val indices = all.indices.filter { all[it].time in (end - 300_000)..end }
        when {
            !connected || all.isEmpty() -> HeroTile(
                if (connected) "Ожидание данных." else "Нет подключения.\nДанные доступны во время подключения.",
                if (connected) accent else scheme.outline, Modifier.layoutId(SheetStretch), large = false,
            )
            kind == StatKind.Time -> TileGroup(Modifier.layoutId(SheetStretch)) {
                val duration = sessionDuration(now - since)
                HeroTile(duration, accent, Modifier.weight(1.3f).fillMaxWidth(),
                    valueModifier = Modifier.semantics { contentDescription = "Длительность сеанса: $duration" })
                val zone = ZoneId.systemDefault()
                val start = Instant.ofEpochMilli(since).atZone(zone)
                val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
                val pattern = if (start.toLocalDate() == today) "HH:mm" else "d MMM, HH:mm"
                TileRow(Modifier.weight(1f)) {
                    StatTile("Начало сеанса", start.format(DateTimeFormatter.ofPattern(pattern, Locale("ru"))), cell())
                    StatTile("Сеть", if (mobile) "Мобильная сеть" else "Wi‑Fi", cell())
                }
                StatTile("Перерывы в подключении", if (data.breaks == 0) "Нет"
                    else "${data.breaks} · всего ${data.breakMs / 1000} с", Modifier.weight(1f).fillMaxWidth())
            }
            kind == StatKind.Ping -> {
                val recent = indices.map { all[it] }
                val range = pingRange(recent)
                TileGroup {
                    TileRow(Modifier.height(IntrinsicSize.Min)) {
                        StatTile("Сейчас", ms(recent.lastOrNull()?.pingMs), cell())
                        StatTile("Средняя", ms(range?.avg), cell())
                    }
                    TileRow(Modifier.height(IntrinsicSize.Min)) {
                        StatTile("Наименьшая", ms(range?.min), cell())
                        StatTile("Наибольшая", ms(range?.max), cell())
                    }
                }
                PingChart(
                    caption = "Задержка за 5 минут",
                    end = end,
                    points = recent.filter { it.pingMs > 0 }.map { ChartPoint(it.time, it.pingMs.toDouble()) },
                    summary = range?.let { "от ${it.min} до ${it.max} мс" } ?: "Ожидание данных.",
                    accent = accent,
                    modifier = Modifier.layoutId(SheetStretch),
                )
            }
            else -> {
                fun series(counter: (Sample) -> Double) = indices.filter { it > 0 }.map {
                    ChartPoint(all[it].time, speed(all, it, counter))
                }
                val down = series(Sample::downMb)
                val up = series(Sample::upMb)
                val secondary = scheme.secondary
                TileGroup {
                    TileRow(Modifier.height(IntrinsicSize.Min)) {
                        TrafficAmount(true, all.last().downMb, accent, cell())
                        TrafficAmount(false, all.last().upMb, accent, cell())
                    }
                    TileRow(Modifier.height(IntrinsicSize.Min)) {
                        StatTile("Скорость получения", down.lastOrNull()?.let { rate(it.value) } ?: "—", cell())
                        StatTile("Скорость отправки", up.lastOrNull()?.let { rate(it.value) } ?: "—", cell())
                    }
                }
                SpeedChart("Скорость за 5 минут", end, down, up, accent, secondary, Modifier.layoutId(SheetStretch))
                StatTile("За всё время на этом устройстве", lifetime?.let(::formatMb) ?: "—", Modifier.fillMaxWidth())
            }
        }
      }
    }
}

@Composable private fun TrafficAmount(down: Boolean, amount: Double, accent: Color, modifier: Modifier) {
    StatTile(if (down) "Получено" else "Отправлено", formatMb(amount), modifier) {
        Canvas(Modifier.size(15.dp)) {
            drawTrafficGlyph(TrafficStyle.Drawn, down, accent, accent, 1f, DRAWN_ARROW_WHOLE)
        }
    }
}

internal data class ChartPoint(val time: Long, val value: Double)

internal fun pingBuckets(
    points: List<ChartPoint>, end: Long, count: Int = 30, stepMs: Long = 10_000L,
): LongArray {
    val buckets = LongArray(count)
    val firstSlot = end / stepMs - count + 1
    for (point in points) {
        if (point.value <= 0.0) continue
        val index = point.time / stepMs - firstSlot
        if (index < 0L || index >= count.toLong()) continue
        val slot = index.toInt()
        buckets[slot] = maxOf(buckets[slot], point.value.toLong())
    }
    return buckets
}

@Composable private fun SpeedChart(
    caption: String, end: Long, down: List<ChartPoint>, up: List<ChartPoint>,
    accent: Color, secondary: Color, modifier: Modifier = Modifier,
) {
    val downMax = down.maxOfOrNull { it.value }
    val upMax = up.maxOfOrNull { it.value }
    val peak = if (downMax != null && upMax != null) maxOf(downMax, upMax) else downMax ?: upMax
    val max = (peak ?: 0.0).coerceAtLeast(.001)
    val summary = "Получено " + (downMax?.let { "до ${rate(it)}" } ?: "—") +
        ", Отправлено " + (upMax?.let { "до ${rate(it)}" } ?: "—")
    val scale = if (peak == null) "до —" else "до ${rate(max)}"
    val glass = LocalGlassBackdrop.current != null
    val surface = MaterialTheme.colorScheme.surfaceVariant
    StatChart(
        caption = caption,
        summary = summary,
        scale = scale,
        legend = listOf("Получено" to accent, "Отправлено" to secondary),
        modifier = modifier,
    ) { plot ->
        val downOffsets = down.map { chartOffset(it, end, plot, max) }
        val upOffsets = up.map { chartOffset(it, end, plot, max) }
        drawSpeedSeries(
            points = downOffsets, baseline = plot.bottom, color = accent, surface = surface,
            fillAlpha = .24f, glow = glass, strokeWidth = 2.5.dp.toPx(),
        )
        drawSpeedSeries(
            points = upOffsets, baseline = plot.bottom, color = secondary, surface = surface,
            fillAlpha = .16f, glow = false, strokeWidth = 1.8.dp.toPx(),
        )
    }
}

@Composable private fun PingChart(
    caption: String, end: Long, points: List<ChartPoint>, summary: String, accent: Color,
    modifier: Modifier = Modifier,
) {
    val peak = points.maxOfOrNull { it.value }
    val max = (peak ?: 0.0).coerceAtLeast(.001)
    val scale = peak?.let { "до ${it.roundToLong()} мс" } ?: "до —"
    val buckets = pingBuckets(points, end)
    StatChart(caption = caption, summary = summary, scale = scale, modifier = modifier) { plot ->
        drawPingBars(buckets, plot, max, accent)
    }
}

@Composable internal fun StatChart(
    caption: String, summary: String, scale: String,
    legend: List<Pair<String, Color>> = emptyList(),
    modifier: Modifier = Modifier,
    drawPlot: DrawScope.(Rect) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    val leftLayout = remember(measurer, labelStyle) { measurer.measure("−5 мин", labelStyle) }
    val rightLayout = remember(measurer, labelStyle) { measurer.measure("сейчас", labelStyle) }
    val gap = 6.dp
    val density = LocalDensity.current
    val bottomInset = with(density) { maxOf(leftLayout.size.height, rightLayout.size.height).toDp() } + gap
    // The chart takes the height the sheet leaves (SheetStretch), not less than a small plot.
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(colors.surfaceVariant)
        .padding(horizontal = 12.dp, vertical = 4.dp)) {
      Column(Modifier.weight(1f).semantics(mergeDescendants = true) {}) {
        // The scale stands on the caption line; it is not read by TalkBack (the summary is).
        Row(Modifier.padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(caption, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            Text(scale, Modifier.clearAndSetSemantics {}, style = labelStyle, color = colors.onSurfaceVariant)
        }
        Canvas(
            Modifier.fillMaxWidth()
                .weight(1f)
                .heightIn(min = 48.dp + gap + bottomInset)
                .semantics { contentDescription = summary }
        ) {
            val left = 6.dp.toPx()
            val right = size.width - 6.dp.toPx()
            val top = gap.toPx()
            val bottom = size.height - bottomInset.toPx()
            val plot = Rect(left, top, right, bottom)
            val grid = colors.onSurface.copy(alpha = .12f)
            val gridStroke = 1.dp.toPx()
            drawLine(grid, Offset(left, (top + bottom) / 2f), Offset(right, (top + bottom) / 2f), gridStroke)
            drawLine(grid, Offset(left, bottom), Offset(right, bottom), gridStroke)
            drawPlot(plot)
            val timeY = bottom + gap.toPx()
            drawText(leftLayout, color = colors.onSurfaceVariant, topLeft = Offset(left, timeY))
            drawText(
                rightLayout,
                color = colors.onSurfaceVariant,
                topLeft = Offset(right - rightLayout.size.width, timeY),
            )
        }
      }
      if (legend.isNotEmpty()) Row(Modifier.padding(top = 2.dp, bottom = 8.dp),
          verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          for ((label, color) in legend) {
              Box(Modifier.size(8.dp).background(color, CircleShape))
              Text(label, style = MaterialTheme.typography.bodySmall)
          }
      }
      if (legend.isEmpty()) Box(Modifier.height(4.dp))
    }
}

private fun chartOffset(point: ChartPoint, end: Long, plot: Rect, max: Double): Offset {
    val xFraction = (1f - (end - point.time) / 300_000f).coerceIn(0f, 1f)
    val yFraction = (point.value / max).toFloat().coerceIn(0f, 1f)
    return Offset(plot.left + plot.width * xFraction, plot.bottom - plot.height * yFraction)
}

private fun smoothPath(points: List<Offset>): Path = Path().apply {
    if (points.isEmpty()) return@apply
    moveTo(points.first().x, points.first().y)
    for (i in 1 until points.size) {
        val previous = points[i - 1]
        val current = points[i]
        val mid = (previous.x + current.x) / 2f
        cubicTo(mid, previous.y, mid, current.y, current.x, current.y)
    }
}

private fun smoothArea(points: List<Offset>, baseline: Float): Path = Path().apply {
    if (points.isEmpty()) return@apply
    addPath(smoothPath(points))
    lineTo(points.last().x, baseline)
    lineTo(points.first().x, baseline)
    close()
}

private fun DrawScope.drawSpeedSeries(
    points: List<Offset>, baseline: Float, color: Color, surface: Color,
    fillAlpha: Float, glow: Boolean, strokeWidth: Float,
) {
    if (points.isEmpty()) return
    val trace = smoothPath(points)
    val top = points.minOf { it.y }
    if (baseline > top) {
        drawPath(
            path = smoothArea(points, baseline),
            brush = Brush.verticalGradient(
                colors = listOf(color.copy(alpha = fillAlpha), color.copy(alpha = 0f)),
                startY = top,
                endY = baseline,
            ),
        )
    }
    if (glow) {
        drawPath(
            path = trace,
            color = color.copy(alpha = .09f),
            style = Stroke(7.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
    drawPath(
        path = trace,
        color = color,
        style = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
    val last = points.last()
    drawCircle(surface, 5.dp.toPx(), last)
    drawCircle(color, 3.5.dp.toPx(), last)
}

private fun DrawScope.drawPingBars(
    buckets: LongArray, plot: Rect, max: Double, accent: Color,
) {
    val bucketWidth = plot.width / buckets.size
    val barWidth = bucketWidth * .65f
    for (i in buckets.indices) {
        val ping = buckets[i]
        if (ping <= 0L) continue
        val height = plot.height * (ping / max).toFloat()
        val left = plot.left + bucketWidth * i + (bucketWidth - barWidth) / 2f
        val radius = CornerRadius(minOf(barWidth / 2f, height / 2f))
        val bar = Path().apply {
            addRoundRect(
                RoundRect(
                    left = left,
                    top = plot.bottom - height,
                    right = left + barWidth,
                    bottom = plot.bottom,
                    topLeftCornerRadius = radius,
                    topRightCornerRadius = radius,
                    bottomRightCornerRadius = CornerRadius.Zero,
                    bottomLeftCornerRadius = CornerRadius.Zero,
                )
            )
        }
        drawPath(
            path = bar,
            color = PingColors.of(ping) ?: accent,
        )
    }
}

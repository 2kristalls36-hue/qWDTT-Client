package com.wdtt.client.ui.home

import android.os.SystemClock
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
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
import com.wdtt.client.ui.motion.Haptic
import com.wdtt.client.ui.motion.LocalAppHaptics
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

internal enum class ChartRange(val ms: Long, val caption: String, val axis: String) {
    M5(300_000, "5 минут", "−5 мин"),
    M30(1_800_000, "30 минут", "−30 мин"),
    H1(3_600_000, "1 час", "−1 ч"),
    H3(10_800_000, "3 часа", "−3 ч")
}

internal fun availableRanges(sessionMs: Long): List<ChartRange> = buildList {
    add(ChartRange.M5)
    if (sessionMs > ChartRange.M5.ms) add(ChartRange.M30)
    if (sessionMs > ChartRange.M30.ms) add(ChartRange.H1)
    if (sessionMs > ChartRange.H1.ms) add(ChartRange.H3)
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

/**
 * Speed in bits, as connection speed is always quoted; traffic stays in bytes (МБ, ГБ).
 * [v] is in MiB/s, as the engine counts traffic: 1 MiB/s = 8,388608 Мбит/с.
 */
internal fun rate(v: Double): String {
    val mbit = v * 8.388608
    return when {
        mbit < 1 -> "${(mbit * 1000).roundToLong()} Кбит/с"
        mbit < 10 -> "%.1f Мбит/с".format(java.util.Locale.ROOT, mbit).replace('.', ',')
        else -> "${mbit.roundToLong()} Мбит/с"
    }
}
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
    val all = data.samples
    val sessionMs = when {
        all.isNotEmpty() -> (end - all.first().time).coerceAtLeast(0)
        since > 0 -> (now - since).coerceAtLeast(0)
        else -> 0L
    }
    val ranges = availableRanges(sessionMs)
    var chosen by rememberSaveable(kind) { mutableStateOf(ChartRange.M5) }
    val range = ranges.getOrElse(chosen.ordinal) { ranges.last() }
    LaunchedEffect(ranges.size) {
        if (chosen.ordinal > ranges.lastIndex) chosen = ranges.last()
    }
    val haptics = LocalAppHaptics.current
    val select: (ChartRange) -> Unit = { next ->
        if (next != range) {
            chosen = next
            haptics.perform(Haptic.Tick)
        }
    }
    val currentRanges by rememberUpdatedState(ranges)
    val currentRange by rememberUpdatedState(range)
    val currentSelect by rememberUpdatedState(select)
    val chartSwipe = Modifier.pointerInput(Unit) {
        val threshold = 40.dp.toPx()
        var total = 0f
        var handled = false
        detectHorizontalDragGestures(
            onDragStart = { total = 0f; handled = false },
            onDragEnd = { total = 0f; handled = false },
            onDragCancel = { total = 0f; handled = false },
        ) { change, dragAmount ->
            change.consume()
            if (handled) return@detectHorizontalDragGestures
            total += dragAmount
            if (total > threshold || total < -threshold) {
                handled = true
                val list = currentRanges
                val index = list.indexOf(currentRange)
                val nextIndex = if (total > 0) index + 1 else index - 1
                list.getOrNull(nextIndex)?.let(currentSelect)
            }
        }
    }
    val onLonger: (() -> Unit)? = ranges.getOrNull(range.ordinal + 1)?.let { next -> { select(next) } }
    val onShorter: (() -> Unit)? = ranges.getOrNull(range.ordinal - 1)?.let { next -> { select(next) } }
    val dots = if (ranges.size > 1) ChartDots(ranges.size, ranges.indexOf(range), accent) else null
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
                val recent = all.filter { it.time in (end - range.ms)..end }
                val stats = pingRange(recent)
                TileGroup {
                    TileRow(Modifier.height(IntrinsicSize.Min)) {
                        StatTile("Сейчас", ms(recent.lastOrNull()?.pingMs), cell())
                        StatTile("Средняя", ms(stats?.avg), cell())
                    }
                    TileRow(Modifier.height(IntrinsicSize.Min)) {
                        StatTile("Наименьшая", ms(stats?.min), cell())
                        StatTile("Наибольшая", ms(stats?.max), cell())
                    }
                }
                PingChart(
                    range = range,
                    end = end,
                    samples = all,
                    accent = accent,
                    dots = dots,
                    onLonger = onLonger,
                    onShorter = onShorter,
                    modifier = Modifier.layoutId(SheetStretch).then(chartSwipe),
                )
            }
            else -> {
                val secondary = scheme.secondary
                val recent5 = all.indices.filter {
                    it > 0 && all[it].time in (end - ChartRange.M5.ms)..end
                }
                val currentDown = recent5.lastOrNull()?.let { speed(all, it, Sample::downMb) }
                val currentUp = recent5.lastOrNull()?.let { speed(all, it, Sample::upMb) }
                TileGroup {
                    TileRow(Modifier.height(IntrinsicSize.Min)) {
                        TrafficAmount(true, all.last().downMb, accent, cell())
                        TrafficAmount(false, all.last().upMb, accent, cell())
                    }
                    TileRow(Modifier.height(IntrinsicSize.Min)) {
                        StatTile("Скорость получения", currentDown?.let(::rate) ?: "—", cell())
                        StatTile("Скорость отправки", currentUp?.let(::rate) ?: "—", cell())
                    }
                }
                SpeedChart(
                    range = range,
                    end = end,
                    samples = all,
                    accent = accent,
                    secondary = secondary,
                    dots = dots,
                    onLonger = onLonger,
                    onShorter = onShorter,
                    modifier = Modifier.layoutId(SheetStretch).then(chartSwipe),
                )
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

internal fun bucketSpeeds(
    samples: List<Sample>, end: Long, rangeMs: Long, counter: (Sample) -> Double,
): List<ChartPoint> {
    val step = rangeMs / 60
    if (step <= 0 || samples.isEmpty()) return emptyList()
    val inRange = samples.filter { it.time in (end - rangeMs)..end }
    if (inRange.isEmpty()) return emptyList()
    val firstSlot = end / step - 60 + 1
    val points = ArrayList<ChartPoint>(60)
    var before: Sample? = null
    var index = 0
    while (index < inRange.size && inRange[index].time < firstSlot * step) {
        before = inRange[index]
        index++
    }
    for (slot in firstSlot until firstSlot + 60) {
        val slotEnd = (slot + 1) * step
        var lastInSlot: Sample? = null
        while (index < inRange.size && inRange[index].time < slotEnd) {
            lastInSlot = inRange[index]
            index++
        }
        if (lastInSlot != null && before != null) {
            val delta = counter(lastInSlot) - counter(before)
            val elapsed = lastInSlot.time - before.time
            if (delta >= 0.0 && elapsed > 0) {
                points += ChartPoint(lastInSlot.time, delta * 1000.0 / elapsed)
            }
        }
        if (lastInSlot != null) before = lastInSlot
    }
    return points
}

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

private data class ChartDots(val count: Int, val current: Int, val accent: Color)

private fun chartActions(
    onLonger: (() -> Unit)?, onShorter: (() -> Unit)?,
): List<CustomAccessibilityAction> = buildList {
    if (onLonger != null) add(CustomAccessibilityAction("Больший период") { onLonger(); true })
    if (onShorter != null) add(CustomAccessibilityAction("Меньший период") { onShorter(); true })
}

@Composable
private fun ChartCard(
    hasLegend: Boolean = false,
    modifier: Modifier = Modifier,
    dots: ChartDots? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier.clip(RoundedCornerShape(16.dp)).background(colors.surfaceVariant)
        .padding(horizontal = 12.dp, vertical = 4.dp)) {
        content()
        if (!hasLegend) Box(Modifier.height(4.dp))
        if (dots != null && dots.count > 1) {
            Row(
                Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(dots.count) { i ->
                    Box(
                        Modifier.size(6.dp).background(
                            if (i == dots.current) dots.accent
                            else colors.onSurfaceVariant.copy(alpha = .35f),
                            CircleShape,
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartBody(
    caption: String, summary: String, scale: String, axis: String,
    actions: List<CustomAccessibilityAction>,
    legend: List<Pair<String, Color>> = emptyList(),
    modifier: Modifier = Modifier,
    drawPlot: DrawScope.(Rect) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelSmall
    val measurer = rememberTextMeasurer()
    val leftLayout = remember(measurer, labelStyle, axis) { measurer.measure(axis, labelStyle) }
    val rightLayout = remember(measurer, labelStyle) { measurer.measure("сейчас", labelStyle) }
    val legendLayouts = remember(measurer, labelStyle, legend) {
        legend.map { (label, _) -> measurer.measure(label, labelStyle, softWrap = false, maxLines = 1) }
    }
    val gap = 6.dp
    val density = LocalDensity.current
    val bottomInset = with(density) { maxOf(leftLayout.size.height, rightLayout.size.height).toDp() } + gap
    Column(modifier.semantics(mergeDescendants = true) {
        if (actions.isNotEmpty()) customActions = actions
    }) {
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
            if (legend.isNotEmpty()) {
                val spacing = 8.dp.toPx()
                val dotRadius = 4.dp.toPx()
                val dotSize = dotRadius * 2f
                val startX = left + leftLayout.size.width
                val endX = right - rightLayout.size.width
                val available = (endX - startX).coerceAtLeast(0f)
                var fullWidth = 0f
                legendLayouts.forEachIndexed { i, layout ->
                    if (i > 0) fullWidth += spacing
                    fullWidth += dotSize + spacing + layout.size.width
                }
                val dotsWidth = dotSize * legend.size + spacing * (legend.size - 1).coerceAtLeast(0)
                val showWords = fullWidth + spacing * 2f <= available
                val groupWidth = if (showWords) fullWidth else dotsWidth
                var x = startX + (available - groupWidth) / 2f
                val axisHeight = maxOf(leftLayout.size.height, rightLayout.size.height)
                val rowCenterY = timeY + axisHeight / 2f
                for (i in legend.indices) {
                    if (i > 0) x += spacing
                    drawCircle(legend[i].second, dotRadius, Offset(x + dotRadius, rowCenterY))
                    x += dotSize
                    if (showWords) {
                        val layout = legendLayouts[i]
                        x += spacing
                        drawText(
                            layout,
                            color = colors.onSurfaceVariant,
                            topLeft = Offset(x, timeY + (axisHeight - layout.size.height) / 2f),
                        )
                        x += layout.size.width
                    }
                }
            }
        }
    }
}

private fun speedSeries(
    samples: List<Sample>, end: Long, range: ChartRange, counter: (Sample) -> Double,
): List<ChartPoint> = if (range == ChartRange.M5) {
    samples.indices
        .filter { it > 0 && samples[it].time in (end - range.ms)..end }
        .map { ChartPoint(samples[it].time, speed(samples, it, counter)) }
} else {
    bucketSpeeds(samples, end, range.ms, counter)
}

@Composable private fun SpeedChart(
    range: ChartRange, end: Long, samples: List<Sample>,
    accent: Color, secondary: Color, dots: ChartDots?,
    onLonger: (() -> Unit)?, onShorter: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val reduced = reducedMotion()
    val legend = remember(accent, secondary) {
        listOf("Получено" to accent, "Отправлено" to secondary)
    }
    ChartCard(
        hasLegend = true,
        modifier = modifier,
        dots = dots,
    ) {
        Crossfade(
            targetState = range,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            animationSpec = if (reduced) snap() else tween(200),
            label = "speedRange",
        ) { r ->
            val down = speedSeries(samples, end, r, Sample::downMb)
            val up = speedSeries(samples, end, r, Sample::upMb)
            val downMax = down.maxOfOrNull { it.value }
            val upMax = up.maxOfOrNull { it.value }
            val peak = if (downMax != null && upMax != null) maxOf(downMax, upMax) else downMax ?: upMax
            val max = (peak ?: 0.0).coerceAtLeast(.001)
            val summary = "Получено " + (downMax?.let { "до ${rate(it)}" } ?: "—") +
                ", Отправлено " + (upMax?.let { "до ${rate(it)}" } ?: "—")
            val scale = if (peak == null) "до —" else "до ${rate(max)}"
            val glass = LocalGlassBackdrop.current != null
            val surface = MaterialTheme.colorScheme.surfaceVariant
            ChartBody(
                caption = "Скорость за ${r.caption}",
                summary = summary,
                scale = scale,
                axis = r.axis,
                actions = chartActions(onLonger, onShorter),
                legend = legend,
                modifier = Modifier.fillMaxSize(),
            ) { plot ->
                val downOffsets = down.map { chartOffset(it, end, r.ms, plot, max) }
                val upOffsets = up.map { chartOffset(it, end, r.ms, plot, max) }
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
    }
}

@Composable private fun PingChart(
    range: ChartRange, end: Long, samples: List<Sample>,
    accent: Color, dots: ChartDots?,
    onLonger: (() -> Unit)?, onShorter: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val reduced = reducedMotion()
    ChartCard(modifier = modifier, dots = dots) {
        Crossfade(
            targetState = range,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            animationSpec = if (reduced) snap() else tween(200),
            label = "pingRange",
        ) { r ->
            val recent = samples.filter { it.time in (end - r.ms)..end }
            val stats = pingRange(recent)
            val points = recent.filter { it.pingMs > 0 }.map { ChartPoint(it.time, it.pingMs.toDouble()) }
            val peak = points.maxOfOrNull { it.value }
            val max = (peak ?: 0.0).coerceAtLeast(.001)
            val scale = peak?.let { "до ${it.roundToLong()} мс" } ?: "до —"
            val buckets = pingBuckets(points, end, count = 30, stepMs = r.ms / 30)
            ChartBody(
                caption = "Задержка за ${r.caption}",
                summary = stats?.let { "от ${it.min} до ${it.max} мс" } ?: "Ожидание данных.",
                scale = scale,
                axis = r.axis,
                actions = chartActions(onLonger, onShorter),
                modifier = Modifier.fillMaxSize(),
            ) { plot ->
                drawPingBars(buckets, plot, max, accent)
            }
        }
    }
}

@Composable internal fun StatChart(
    caption: String, summary: String, scale: String,
    axis: String = "−5 мин",
    legend: List<Pair<String, Color>> = emptyList(),
    modifier: Modifier = Modifier,
    drawPlot: DrawScope.(Rect) -> Unit,
) {
    // The chart takes the height the sheet leaves (SheetStretch), not less than a small plot.
    ChartCard(hasLegend = legend.isNotEmpty(), modifier = modifier) {
        ChartBody(
            caption = caption,
            summary = summary,
            scale = scale,
            axis = axis,
            actions = emptyList(),
            legend = legend,
            modifier = Modifier.weight(1f),
            drawPlot = drawPlot,
        )
    }
}

private fun chartOffset(point: ChartPoint, end: Long, rangeMs: Long, plot: Rect, max: Double): Offset {
    val xFraction = (1f - (end - point.time) / rangeMs.toFloat()).coerceIn(0f, 1f)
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

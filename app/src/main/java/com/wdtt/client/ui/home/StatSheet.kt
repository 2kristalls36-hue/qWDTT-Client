package com.wdtt.client.ui.home

import com.wdtt.client.ui.motion.everyWhileVisible
import android.os.SystemClock
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wdtt.client.Sample
import com.wdtt.client.Snapshot
import com.wdtt.client.pingRange
import com.wdtt.client.speed
import com.wdtt.client.ui.components.surface.LocalGlassBackdrop
import com.wdtt.client.ui.motion.Haptic
import com.wdtt.client.ui.motion.LocalAppHaptics
import java.time.ZoneId
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import com.wdtt.client.lite.UptimeLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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

internal data class YTick(val fraction: Float, val label: String)

internal data class ChartMarker(
    val fraction: Float,
    val text: String,
    val color: Color,
    val textColor: Color,
)

internal fun ago(ms: Long): String {
    val value = ms.coerceAtLeast(0L)
    return when {
        value < 60_000L -> "\u2212${value / 1000L} с"
        value < 3_600_000L -> "\u2212${value / 60_000L} мин"
        else -> {
            val hours = value / 3_600_000L
            val minutes = (value % 3_600_000L) / 60_000L
            if (minutes > 0L) "\u2212$hours ч $minutes мин" else "\u2212$hours ч"
        }
    }
}

internal fun niceTicks(max: Double, maxCount: Int = 3): List<Double> {
    if (max <= 0.0 || maxCount < 0) return emptyList()
    val base = floor(log10(max)).toInt()
    val candidates = buildList {
        for (exp in (base - 3)..(base + 1)) {
            val scale = 10.0.pow(exp)
            add(1.0 * scale)
            add(2.0 * scale)
            add(2.5 * scale)
            add(5.0 * scale)
        }
    }.sorted()
    for (step in candidates) {
        val ticks = ticksForStep(step, max, maxCount)
        if (ticks != null) return ticks
    }
    return emptyList()
}

private fun ticksForStep(step: Double, max: Double, maxCount: Int): List<Double>? {
    val limit = max - max * 1e-12
    val ticks = ArrayList<Double>()
    var index = 1
    while (true) {
        val value = snapTick(step * index)
        if (value >= limit) break
        if (ticks.size >= maxCount) return null
        ticks += value
        index++
    }
    return ticks
}

private fun snapTick(value: Double): Double {
    if (value == 0.0) return 0.0
    val digits = 12 - (floor(log10(abs(value))).toInt() + 1)
    val factor = 10.0.pow(digits)
    return round(value * factor) / factor
}

private fun formatTickNumber(value: Double): String {
    val rounded = round(value * 10.0) / 10.0
    return if (abs(rounded - rounded.roundToLong()) < 1e-9) {
        rounded.roundToLong().toString()
    } else {
        "%.1f".format(Locale.ROOT, rounded).replace('.', ',')
    }
}

internal fun pillText(bg: Color): Color {
    val contrast = (1.0 + 0.05) / (bg.luminance().toDouble() + 0.05)
    return if (contrast >= 3.0) Color.White else Color(0xFF111111)
}

private fun ms(v: Long?) = if (v == null || v <= 0) "—" else "$v мс"

@Composable
internal fun StatSheet(
    kind: StatKind, connected: Boolean, data: Snapshot, since: Long, mobile: Boolean,
    lifetime: Double?, accent: Color, wall: () -> Long = System::currentTimeMillis,
    elapsed: () -> Long = SystemClock::elapsedRealtime,
    /** All profiles on this device, deleted and moved ones included. */
    device: Double? = null,
    /** The history of the connection; null — the one kept on the device. */
    uptime: List<com.wdtt.client.lite.UptimeMark>? = null,
    onDismiss: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    var now by remember { mutableLongStateOf(wall()) }
    var end by remember(data) { mutableLongStateOf(elapsed()) }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(connected, data, owner) {
        if (connected) owner.lifecycle.everyWhileVisible({ 1000L }) { end = elapsed() }
    }
    LaunchedEffect(connected, since, owner) {
        if (connected) owner.lifecycle.everyWhileVisible({ toNextSecond(wall() - since) }) { now = wall() }
    }
    val all = data.samples
    val sessionMs = when {
        all.isNotEmpty() -> (end - all.first().time).coerceAtLeast(0)
        since > 0 -> (now - since).coerceAtLeast(0)
        else -> 0L
    }
    val ranges = availableRanges(sessionMs)
    // The periods lie side by side, the longer to the left, and follow the finger.
    val pager = key(kind) { rememberPagerState { if (kind == StatKind.Time) UPTIME_DAYS else ranges.size } }
    val range = ranges.getOrElse(pager.currentPage) { ranges.last() }
    val haptics = LocalAppHaptics.current
    LaunchedEffect(pager) {
        snapshotFlow { pager.currentPage }.drop(1).collect { haptics.perform(Haptic.Tick) }
    }
    val scope = rememberCoroutineScope()
    val select: (Int) -> Unit = { page -> scope.launch { pager.animateScrollToPage(page) } }
    val onLonger: (() -> Unit)? = if (range.ordinal < ranges.lastIndex) ({ select(range.ordinal + 1) }) else null
    val onShorter: (() -> Unit)? = if (range.ordinal > 0) ({ select(range.ordinal - 1) }) else null
    val dots = if (ranges.size > 1) ChartDots(ranges.size, ranges.indexOf(range), accent) else null
    HomeSheet(onDismiss) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(accent.copy(alpha = .16f))
                .border(1.dp, accent.copy(alpha = .45f), CircleShape), contentAlignment = Alignment.Center) {
                StatIcon(kind, accent)
            }
            Text(kind.title, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold)
        }
        when {
            // The history is kept without a connection too.
            kind == StatKind.Time -> {
                val context = androidx.compose.ui.platform.LocalContext.current
                if (uptime == null) LaunchedEffect(Unit) {
                    withContext(Dispatchers.IO) { UptimeLog.load(context.applicationContext) }
                }
                val kept by UptimeLog.marks.collectAsState()
                val marks = uptime ?: kept
                val zone = ZoneId.systemDefault()
                val days = remember(marks, now / 10_000, zone) { uptimeDays(marks, now, zone) }
                TileRow {
                    val duration = if (since > 0) sessionDuration(now - since) else "—"
                    StatTile("Текущий сеанс", duration, cell(), rolling = true,
                        valueModifier = Modifier.semantics { contentDescription = "Длительность сеанса: $duration" })
                    StatTile("За 30 дней", span(days.sumOf { it.total }), cell())
                }
                UptimeCard(days, now, pager, zone, Modifier.layoutId(SheetStretch))
            }
            !connected || all.isEmpty() -> HeroTile(
                if (connected) "Ожидание данных." else "Нет подключения.\nДанные доступны во время подключения.",
                if (connected) accent else scheme.outline, Modifier.layoutId(SheetStretch), large = false,
            )
            kind == StatKind.Ping -> {
                val recent = all.filter { it.time in (end - range.ms)..end }
                val stats = pingRange(recent)
                TileGroup {
                    TileRow {
                        StatTile("Сейчас", ms(recent.lastOrNull()?.pingMs), cell())
                        StatTile("Средняя", ms(stats?.avg), cell())
                    }
                    TileRow {
                        StatTile("Наименьшая", ms(stats?.min), cell())
                        StatTile("Наибольшая", ms(stats?.max), cell())
                    }
                }
                PingChart(
                    pager = pager,
                    ranges = ranges,
                    end = end,
                    samples = all,
                    accent = accent,
                    dots = dots,
                    onLonger = onLonger,
                    onShorter = onShorter,
                    modifier = Modifier.layoutId(SheetStretch),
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
                    TileRow {
                        TrafficAmount(true, all.last().downMb, currentDown, accent, cell())
                        // The arrow in the colour of its line: the tiles are the legend of the chart.
                        TrafficAmount(false, all.last().upMb, currentUp, secondary, cell())
                    }
                }
                SpeedChart(
                    pager = pager,
                    ranges = ranges,
                    end = end,
                    samples = all,
                    accent = accent,
                    secondary = secondary,
                    dots = dots,
                    onLonger = onLonger,
                    onShorter = onShorter,
                    modifier = Modifier.layoutId(SheetStretch),
                )
                // All-time counts kept on this device: the server does not report traffic.
                TileRow {
                    StatTile("Текущий профиль", lifetime?.let(::formatMb) ?: "—", cell())
                    StatTile("Всего на устройстве", device?.let(::formatMb) ?: "—", cell())
                }
            }
        }
    }
}

@Composable private fun TrafficAmount(
    down: Boolean,
    amount: Double,
    speed: Double?,
    accent: Color,
    modifier: Modifier,
) {
    StatTile(
        if (down) "Получено" else "Отправлено",
        speed?.let(::rate) ?: "—",
        modifier,
        sub = formatMb(amount),
    ) {
        Canvas(Modifier.size(13.dp)) {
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

private val ChartSideInset = 6.dp
private val ChartScaleStrip = 32.dp
private val ChartScaleLabelGap = 4.dp
internal val ChartCardPaddingHorizontal = 12.dp

internal fun chartPlotLeftPx(hasScale: Boolean, density: Density): Float = with(density) {
    (ChartSideInset + if (hasScale) ChartScaleStrip else 0.dp).toPx()
}

internal fun chartPlotRightPx(widthPx: Float, density: Density): Float =
    widthPx - with(density) { ChartSideInset.toPx() }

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
        .padding(horizontal = ChartCardPaddingHorizontal, vertical = 4.dp)) {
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
    scaleColor: Color? = null,
    legend: List<Pair<String, Color>> = emptyList(),
    yTicks: List<YTick> = emptyList(),
    onPlotTap: ((x: Float, plot: Rect) -> Unit)? = null,
    markers: List<ChartMarker> = emptyList(),
    selectX: ((Rect) -> Float)? = null,
    verticalAt: ((Rect) -> Float)? = null,
    selectedAgo: String? = null,
    modifier: Modifier = Modifier,
    drawPlot: DrawScope.(Rect) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val labelStyle = MaterialTheme.typography.labelSmall
    val pillStyle = remember(labelStyle) { labelStyle.copy(fontWeight = FontWeight.Bold) }
    val measurer = rememberTextMeasurer()
    val leftLayout = remember(measurer, labelStyle, axis) { measurer.measure(axis, labelStyle) }
    val rightLayout = remember(measurer, labelStyle) { measurer.measure("сейчас", labelStyle) }
    val legendLayouts = remember(measurer, labelStyle, legend) {
        legend.map { (label, _) -> measurer.measure(label, labelStyle, softWrap = false, maxLines = 1) }
    }
    val tickLayouts = remember(measurer, labelStyle, yTicks) {
        yTicks.map { measurer.measure(it.label, labelStyle, softWrap = false, maxLines = 1) }
    }
    val markerLayouts = remember(measurer, pillStyle, markers) {
        markers.map { measurer.measure(it.text, pillStyle, softWrap = false, maxLines = 1) }
    }
    val gap = 6.dp
    val density = LocalDensity.current
    val bottomInset = with(density) { maxOf(leftLayout.size.height, rightLayout.size.height).toDp() } + gap
    val hasScale = yTicks.isNotEmpty()
    val currentOnPlotTap by rememberUpdatedState(onPlotTap)
    val plotTap = if (onPlotTap == null) Modifier else Modifier.pointerInput(hasScale, bottomInset, gap) {
        detectTapGestures { offset ->
            val plot = Rect(
                left = chartPlotLeftPx(hasScale, this),
                top = gap.toPx(),
                right = chartPlotRightPx(size.width.toFloat(), this),
                bottom = size.height - bottomInset.toPx(),
            )
            if (plot.contains(offset)) currentOnPlotTap?.invoke(offset.x, plot)
        }
    }
    Column(modifier.semantics(mergeDescendants = true) {
        if (actions.isNotEmpty()) customActions = actions
    }) {
        // The scale stands on the caption line; it is not read by TalkBack (the summary is).
        Row(
            Modifier.padding(top = 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            com.wdtt.client.ui.components.control.FitText(
                caption, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall,
                textAlign = androidx.compose.ui.text.style.TextAlign.Start, minScale = 0.7f,
            )
            Text(
                selectedAgo ?: scale, Modifier.clearAndSetSemantics {}, style = labelStyle,
                color = (if (selectedAgo == null) scaleColor else null) ?: colors.onSurfaceVariant, maxLines = 1, softWrap = false,
            )
        }
        Canvas(
            Modifier.fillMaxWidth()
                .weight(1f)
                .heightIn(min = 40.dp + gap + bottomInset)
                .then(plotTap)
                .semantics { contentDescription = summary }
        ) {
            val stripLeft = ChartSideInset.toPx()
            val left = chartPlotLeftPx(hasScale, this)
            val right = chartPlotRightPx(size.width, this)
            val top = gap.toPx()
            val bottom = size.height - bottomInset.toPx()
            val plot = Rect(left, top, right, bottom)
            val grid = colors.onSurface.copy(alpha = .12f)
            val gridStroke = 1.dp.toPx()
            if (hasScale) {
                for (tick in yTicks) {
                    val y = plot.bottom - plot.height * tick.fraction.coerceIn(0f, 1f)
                    drawLine(grid, Offset(plot.left, y), Offset(plot.right, y), gridStroke)
                }
            } else {
                drawLine(grid, Offset(left, (top + bottom) / 2f), Offset(right, (top + bottom) / 2f), gridStroke)
            }
            drawLine(grid, Offset(left, bottom), Offset(right, bottom), gridStroke)
            drawPlot(plot)

            if (verticalAt != null || markers.isNotEmpty()) {
                val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))
                val selectionLine = colors.onSurface.copy(alpha = .6f)
                if (verticalAt != null) {
                    val x = verticalAt(plot).coerceIn(plot.left, plot.right)
                    drawLine(
                        color = selectionLine,
                        start = Offset(x, plot.top),
                        end = Offset(x, plot.bottom),
                        strokeWidth = 1.dp.toPx(),
                        pathEffect = dash,
                    )
                } else {
                    val endX = (selectX?.invoke(plot) ?: plot.right).coerceIn(plot.left, plot.right)
                    for (marker in markers) {
                        val y = plot.bottom - plot.height * marker.fraction.coerceIn(0f, 1f)
                        drawLine(
                            color = selectionLine,
                            start = Offset(plot.left, y),
                            end = Offset(endX, y),
                            strokeWidth = 1.dp.toPx(),
                            pathEffect = dash,
                        )
                    }
                }
            }

            val timeY = bottom + gap.toPx()
            drawText(leftLayout, color = colors.onSurfaceVariant, topLeft = Offset(stripLeft, timeY))
            drawText(
                rightLayout,
                color = colors.onSurfaceVariant,
                topLeft = Offset(right - rightLayout.size.width, timeY),
            )
            if (legend.isNotEmpty()) {
                val spacing = 8.dp.toPx()
                val dotRadius = 4.dp.toPx()
                val dotSize = dotRadius * 2f
                val startX = stripLeft + leftLayout.size.width
                val endX = right - rightLayout.size.width
                val available = (endX - startX).coerceAtLeast(0f)
                var fullWidth = 0f
                legendLayouts.forEachIndexed { i, layout ->
                    if (i > 0) fullWidth += spacing
                    fullWidth += dotSize + spacing + layout.size.width
                }
                // Points without words say nothing: with no room for the words there is no
                // legend, and the arrows of the tiles above, in the same colours, explain the lines.
                if (fullWidth + spacing * 2f <= available) {
                    var x = startX + (available - fullWidth) / 2f
                    val axisHeight = maxOf(leftLayout.size.height, rightLayout.size.height)
                    val rowCenterY = timeY + axisHeight / 2f
                    legendLayouts.forEachIndexed { i, layout ->
                        if (i > 0) x += spacing
                        drawCircle(legend[i].second, dotRadius, Offset(x + dotRadius, rowCenterY))
                        x += dotSize + spacing
                        drawText(
                            layout,
                            color = colors.onSurfaceVariant,
                            topLeft = Offset(x, timeY + (axisHeight - layout.size.height) / 2f),
                        )
                        x += layout.size.width
                    }
                }
            }

            val pillPadH = 6.dp.toPx()
            val pillPadV = 2.dp.toPx()
            val pills = if (markers.isEmpty()) emptyList() else {
                val pillLeft = if (hasScale) stripLeft else plot.left
                val placed = markers.mapIndexed { i, marker ->
                    val layout = markerLayouts[i]
                    val pillWidth = layout.size.width + pillPadH * 2f
                    val pillHeight = layout.size.height + pillPadV * 2f
                    val centerY = plot.bottom - plot.height * marker.fraction.coerceIn(0f, 1f)
                    val nominalTop = (centerY - pillHeight / 2f)
                        .coerceIn(plot.top, (plot.bottom - pillHeight).coerceAtLeast(plot.top))
                    Rect(pillLeft, nominalTop, pillLeft + pillWidth, nominalTop + pillHeight)
                }.toMutableList()
                val gapPx = 2.dp.toPx()
                var previousBottom: Float? = null
                for (index in placed.indices.sortedBy { placed[it].top }) {
                    val rect = placed[index]
                    val top = previousBottom?.let { maxOf(rect.top, it + gapPx) } ?: rect.top
                    val shifted = Rect(rect.left, top, rect.right, top + rect.height)
                    placed[index] = shifted
                    previousBottom = shifted.bottom
                }
                placed
            }

            if (hasScale) {
                val labelGap = ChartScaleLabelGap.toPx()
                // From the top down: on a low chart a label that would lie over the one above it is left out.
                var free = Float.NEGATIVE_INFINITY
                for (i in yTicks.indices.sortedByDescending { yTicks[it].fraction }) {
                    val tick = yTicks[i]
                    val layout = tickLayouts[i]
                    val y = plot.bottom - plot.height * tick.fraction.coerceIn(0f, 1f)
                    val tickTop = y - layout.size.height / 2f
                    val tickBottom = tickTop + layout.size.height
                    if (tickTop < free) continue
                    free = tickBottom
                    val covered = pills.any { pill -> tickTop < pill.bottom && tickBottom > pill.top }
                    if (!covered) {
                        drawText(
                            layout,
                            color = colors.onSurfaceVariant,
                            topLeft = Offset(plot.left - labelGap - layout.size.width, tickTop),
                        )
                    }
                }
            }

            pills.forEachIndexed { i, rect ->
                val marker = markers[i]
                drawRoundRect(
                    color = marker.color,
                    topLeft = Offset(rect.left, rect.top),
                    size = Size(rect.width, rect.height),
                    cornerRadius = CornerRadius(6.dp.toPx()),
                )
                drawText(
                    markerLayouts[i],
                    color = marker.textColor,
                    topLeft = Offset(rect.left + pillPadH, rect.top + pillPadV),
                )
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

/**
 * The periods of a chart, one page each: the finger pulls the next one in, let go it settles on
 * the nearer (the way the owner asked for; before, a swipe only switched them).
 */
@Composable private fun ChartPages(
    pager: PagerState, ranges: List<ChartRange>, modifier: Modifier, page: @Composable (ChartRange) -> Unit,
) {
    val edge = ChartCardPaddingHorizontal
    androidx.compose.ui.layout.Layout(
        content = {
            HorizontalPager(
                pager, contentPadding = PaddingValues(horizontal = edge), pageSpacing = edge * 2,
                // To the right — further back in time, as before.
                reverseLayout = true, verticalAlignment = Alignment.Top,
                userScrollEnabled = ranges.size > 1, key = { it },
            ) { ranges.getOrNull(it)?.let { r -> page(r) } }
        },
        modifier = modifier.fillMaxWidth(),
        measurePolicy = PagesPolicy,
    )
}

/** Lets the pages run to the edges of the card, and answers for the pager, which cannot tell its least height. */
private object PagesPolicy : MeasurePolicy {
    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val edge = ChartCardPaddingHorizontal.roundToPx()
        val height = if (constraints.hasBoundedHeight) constraints.maxHeight else least()
        val p = measurables.single().measure(Constraints.fixed(constraints.maxWidth + edge * 2, height))
        return layout(constraints.maxWidth, height) { p.place(-edge, 0) }
    }
    /** The caption, a low plot and the times under it. */
    private fun Density.least() = (58.dp.toPx() + 36.sp.toPx()).roundToInt()
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = least()
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = least()
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = 0
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = 0
}

@Composable private fun SpeedChart(
    pager: PagerState, ranges: List<ChartRange>, end: Long, samples: List<Sample>,
    accent: Color, secondary: Color, dots: ChartDots?,
    onLonger: (() -> Unit)?, onShorter: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    val density = LocalDensity.current
    val deselectRadius = with(density) { 24.dp.toPx() }
    val legend = remember(accent, secondary) {
        listOf("Получено" to accent, "Отправлено" to secondary)
    }
    ChartCard(
        hasLegend = true,
        modifier = modifier,
        dots = dots,
    ) {
        ChartPages(pager, ranges, Modifier.weight(1f)) { r ->
            var selectedTime by remember(r) { mutableStateOf<Long?>(null) }
            val down = speedSeries(samples, end, r, Sample::downMb)
            val up = speedSeries(samples, end, r, Sample::upMb)
            val downMax = down.maxOfOrNull { it.value }
            val upMax = up.maxOfOrNull { it.value }
            val peak = if (downMax != null && upMax != null) maxOf(downMax, upMax) else downMax ?: upMax
            val max = (peak ?: 0.0).coerceAtLeast(.001)
            val baseSummary = "Получено " + (downMax?.let { "до ${rate(it)}" } ?: "—") +
                ", Отправлено " + (upMax?.let { "до ${rate(it)}" } ?: "—")
            val scale = if (peak == null) "до —" else "до ${rate(max)}"
            val selectedDown = selectedTime?.let { time -> down.firstOrNull { it.time == time } }
            val selectedUp = selectedDown?.let { point -> up.minByOrNull { abs(it.time - point.time) } }
            val selectedAgo = selectedDown?.let { ago(end - it.time) }
            val selectionLost = selectedTime != null && selectedDown == null
            LaunchedEffect(selectionLost) {
                if (selectionLost) selectedTime = null
            }
            val summary = if (selectedDown != null && selectedAgo != null) {
                "$baseSummary, выбрано: $selectedAgo, получено ${rate(selectedDown.value)}, отправлено " +
                    (selectedUp?.let { rate(it.value) } ?: "—")
            } else baseSummary
            val maxMbit = max * 8.388608
            val yTicks = if (peak == null) emptyList() else niceTicks(maxMbit).map { value ->
                YTick((value / maxMbit).toFloat(), formatTickNumber(value))
            }
            val glass = LocalGlassBackdrop.current != null
            val surface = MaterialTheme.colorScheme.surfaceVariant
            run {
                val selectedX: ((Rect) -> Float)? = selectedDown?.let { point ->
                    { plot: Rect -> plot.left + plot.width * chartXFraction(point.time, end, r.ms) }
                }
                val markers = buildList {
                    selectedDown?.let { point ->
                        add(
                            ChartMarker(
                                fraction = (point.value / max).toFloat().coerceIn(0f, 1f),
                                text = rate(point.value),
                                color = accent,
                                textColor = pillText(accent),
                            )
                        )
                    }
                    selectedUp?.let { point ->
                        add(
                            ChartMarker(
                                fraction = (point.value / max).toFloat().coerceIn(0f, 1f),
                                text = rate(point.value),
                                color = secondary,
                                textColor = pillText(secondary),
                            )
                        )
                    }
                }
                ChartBody(
                    caption = "Скорость за ${r.caption}",
                    summary = summary,
                    scale = scale,
                    axis = r.axis,
                    actions = chartActions(onLonger, onShorter),
                    legend = legend,
                    yTicks = yTicks,
                    onPlotTap = { x, plot ->
                        val nearest = down.minByOrNull { point ->
                            val pointX = plot.left + plot.width * chartXFraction(point.time, end, r.ms)
                            abs(pointX - x)
                        }
                        if (nearest == null) {
                            selectedTime = null
                        } else {
                            val currentX = selectedDown?.let { point ->
                                plot.left + plot.width * chartXFraction(point.time, end, r.ms)
                            }
                            if (currentX != null && abs(x - currentX) <= deselectRadius) {
                                selectedTime = null
                            } else if (selectedTime != nearest.time) {
                                selectedTime = nearest.time
                                haptics.perform(Haptic.Tick)
                            }
                        }
                    },
                    markers = markers,
                    verticalAt = selectedX,
                    selectedAgo = selectedAgo,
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
                    selectedDown?.let { point ->
                        drawSpeedDot(chartOffset(point, end, r.ms, plot, max), accent, surface)
                    }
                    selectedUp?.let { point ->
                        drawSpeedDot(chartOffset(point, end, r.ms, plot, max), secondary, surface)
                    }
                }
            }
        }
    }
}

@Composable private fun PingChart(
    pager: PagerState, ranges: List<ChartRange>, end: Long, samples: List<Sample>,
    accent: Color, dots: ChartDots?,
    onLonger: (() -> Unit)?, onShorter: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    val density = LocalDensity.current
    ChartCard(modifier = modifier, dots = dots) {
        ChartPages(pager, ranges, Modifier.weight(1f)) { r ->
            var selectedStart by remember(r) { mutableStateOf<Long?>(null) }
            val stepMs = r.ms / 30L
            val firstSlot = end / stepMs - 29L
            val recent = samples.filter { it.time in (end - r.ms)..end }
            val stats = pingRange(recent)
            val points = recent.filter { it.pingMs > 0 }.map { ChartPoint(it.time, it.pingMs.toDouble()) }
            val peak = points.maxOfOrNull { it.value }
            val max = (peak ?: 0.0).coerceAtLeast(.001)
            val scale = peak?.let { "до ${it.roundToLong()} мс" } ?: "до —"
            val buckets = pingBuckets(points, end, count = 30, stepMs = stepMs)
            val selectedIndex = selectedStart?.let { start ->
                val index = start / stepMs - firstSlot
                if (index in 0L until buckets.size.toLong()) {
                    index.toInt().takeIf { buckets[it] > 0L }
                } else null
            }
            val selectedPing = selectedIndex?.let { buckets[it] }
            val selectedAgo = selectedIndex?.let { index ->
                val start = (firstSlot + index) * stepMs
                ago(end - (start + stepMs / 2L))
            }
            val selectionLost = selectedStart != null && selectedIndex == null
            LaunchedEffect(selectionLost) {
                if (selectionLost) selectedStart = null
            }
            val baseSummary = stats?.let { "от ${it.min} до ${it.max} мс" } ?: "Ожидание данных."
            val summary = if (selectedPing != null && selectedAgo != null) {
                "$baseSummary, выбрано: $selectedAgo, $selectedPing мс"
            } else baseSummary
            val yTicks = if (peak == null) emptyList() else niceTicks(max).map { value ->
                YTick((value / max).toFloat(), formatTickNumber(value))
            }
            val selectedColor = selectedPing?.let { PingColors.of(it) ?: accent }
            val markers = if (selectedPing != null && selectedColor != null) listOf(
                ChartMarker(
                    fraction = (selectedPing / max).toFloat().coerceIn(0f, 1f),
                    text = "$selectedPing мс",
                    color = selectedColor,
                    textColor = pillText(selectedColor),
                )
            ) else emptyList()
            run {
                // The left edge of the selected bar, as drawPingBars places it.
                val selectX: ((Rect) -> Float)? = selectedIndex?.let { index ->
                    { plot: Rect ->
                        val bucketWidth = plot.width / 30f
                        plot.left + bucketWidth * index + (bucketWidth - bucketWidth * .65f) / 2f
                    }
                }
                ChartBody(
                    caption = "Задержка за ${r.caption}",
                    summary = summary,
                    scale = scale,
                    axis = r.axis,
                    actions = chartActions(onLonger, onShorter),
                    yTicks = yTicks,
                    onPlotTap = { x, plot ->
                        val index = ((x - plot.left) / (plot.width / 30f)).toInt().coerceIn(0, 29)
                        val ping = buckets[index]
                        if (ping <= 0L) {
                            selectedStart = null
                        } else {
                            val start = (firstSlot + index) * stepMs
                            if (selectedStart == start) {
                                selectedStart = null
                            } else {
                                selectedStart = start
                                haptics.perform(Haptic.Tick)
                            }
                        }
                    },
                    markers = markers,
                    selectX = selectX,
                    selectedAgo = selectedAgo,
                    modifier = Modifier.fillMaxSize(),
                ) { plot ->
                    drawPingBars(buckets, plot, max, accent, selectedIndex)
                }
            }
        }
    }
}

@Composable internal fun StatChart(
    caption: String, summary: String, scale: String,
    axis: String = "−5 мин",
    /** Colour of [scale]; muted by default. */
    scaleColor: Color? = null,
    legend: List<Pair<String, Color>> = emptyList(),
    modifier: Modifier = Modifier,
    yTicks: List<YTick> = emptyList(),
    onPlotTap: ((x: Float, plot: Rect) -> Unit)? = null,
    markers: List<ChartMarker> = emptyList(),
    selectX: ((Rect) -> Float)? = null,
    verticalAt: ((Rect) -> Float)? = null,
    selectedAgo: String? = null,
    drawPlot: DrawScope.(Rect) -> Unit,
) {
    // The chart takes the height the sheet leaves (SheetStretch), not less than a small plot.
    ChartCard(hasLegend = legend.isNotEmpty(), modifier = modifier) {
        ChartBody(
            caption = caption,
            summary = summary,
            scale = scale,
            scaleColor = scaleColor,
            axis = axis,
            actions = emptyList(),
            legend = legend,
            yTicks = yTicks,
            onPlotTap = onPlotTap,
            markers = markers,
            selectX = selectX,
            verticalAt = verticalAt,
            selectedAgo = selectedAgo,
            modifier = Modifier.weight(1f),
            drawPlot = drawPlot,
        )
    }
}

private fun chartXFraction(time: Long, end: Long, rangeMs: Long): Float =
    (1f - (end - time) / rangeMs.toFloat()).coerceIn(0f, 1f)

private fun chartOffset(point: ChartPoint, end: Long, rangeMs: Long, plot: Rect, max: Double): Offset {
    val xFraction = chartXFraction(point.time, end, rangeMs)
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
    drawSpeedDot(last, color, surface)
}

private fun DrawScope.drawSpeedDot(offset: Offset, color: Color, surface: Color) {
    drawCircle(surface, 5.dp.toPx(), offset)
    drawCircle(color, 3.5.dp.toPx(), offset)
}

private fun DrawScope.drawPingBars(
    buckets: LongArray, plot: Rect, max: Double, accent: Color, selected: Int? = null,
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
            color = (PingColors.of(ping) ?: accent).let { base ->
                if (selected != null && selected != i) base.copy(alpha = .3f) else base
            },
        )
    }
}

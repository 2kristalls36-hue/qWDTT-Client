package com.wdtt.client.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.IntrinsicMeasurable
import androidx.compose.ui.layout.IntrinsicMeasureScope
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasurePolicy
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.lite.Uptime
import com.wdtt.client.ui.components.control.FitText
import com.wdtt.client.ui.motion.Haptic
import com.wdtt.client.ui.motion.LocalAppHaptics
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/** The colours of the states; the words under the chart name them. */
@Composable
private fun uptimeColor(state: Uptime): Color = when (state) {
    Uptime.Works -> levelColors(PowerLevel.Balanced).accent
    Uptime.Lists -> ToneColors.Warn
    Uptime.Down -> ToneColors.Critical
    Uptime.Paused, Uptime.Off -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = .55f)
}

private val shownStates = listOf(Uptime.Works, Uptime.Lists, Uptime.Down, Uptime.Paused)

/** How bright the days beside the chosen one, and the runs beside the chosen one, are. */
private const val ASIDE = 0.5f

/**
 * The time card (variant C, the owner's choice): the ribbon of the chosen day from 0 to 24
 * hours, and under it the last 30 days as columns. The ribbon is pulled sideways to the day
 * before; a tap or a drag along the columns picks a day; a tap on the ribbon tells the time of
 * the stretch under the finger.
 */
@Composable
internal fun UptimeCard(days: List<UptimeDay>, now: Long, pager: PagerState, zone: ZoneId, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val scope = rememberCoroutineScope()
    val tight = LocalTightSheet.current
    val current = pager.currentPage.coerceIn(days.indices)
    val colors = Uptime.entries.map { uptimeColor(it) }
    val used = remember(days) { shownStates.filter { s -> s != Uptime.Paused || days.any { it.ms(s) > 0 } } }
    val goTo: (Int) -> Boolean = { page ->
        if (page in days.indices) { scope.launch { pager.animateScrollToPage(page) }; true } else false
    }
    val actions = buildList {
        if (current < days.lastIndex) add(CustomAccessibilityAction("Предыдущий день") { goTo(current + 1) })
        if (current > 0) add(CustomAccessibilityAction("Следующий день") { goTo(current - 1) })
    }
    Layout(
        content = {
            // The day: its pages run to the edges of the card.
            HorizontalPager(
                pager, contentPadding = PaddingValues(horizontal = ChartCardPaddingHorizontal),
                pageSpacing = ChartCardPaddingHorizontal * 2, reverseLayout = true, key = { it },
            ) { i ->
                days.getOrNull(i)?.let { day -> DayRibbon(day, days[0], now, zone, colors, actions.takeIf { i == current }.orEmpty()) }
            }
            Column(Modifier.padding(horizontal = ChartCardPaddingHorizontal)) {
                CardLine("30 дней", "без сбоев ${flawlessText(flawless(days))}", scheme.onSurfaceVariant)
                DayColumns(days, current, colors, Modifier.weight(1f)) { page, animate ->
                    if (page != pager.targetPage) scope.launch { if (animate) pager.animateScrollToPage(page) else pager.scrollToPage(page) }
                }
                Legend(used.map { stateText(it) to colors[it.ordinal] }, if (tight) Modifier.padding(top = 3.dp, bottom = 7.dp) else Modifier.padding(top = 6.dp, bottom = 10.dp))
            }
        },
        modifier = modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(scheme.surfaceVariant),
        measurePolicy = if (tight) HalvesPolicy.Tight else HalvesPolicy.Usual,
    )
}

/** The ribbon gets [RIBBON] of the spare height, the columns the rest; the pager has no intrinsic sizes of its own. */
private class HalvesPolicy(private val ribbon: Dp, private val columns: Dp) : MeasurePolicy {
    companion object {
        private const val RIBBON = 0.3f
        val Usual = HalvesPolicy(54.dp, 74.dp)
        /** On a low sheet: the ribbon and the columns give up height, their words do not. */
        val Tight = HalvesPolicy(34.dp, 44.dp)
    }
    private fun Density.letters(sp: Float) = sp * density * fontScale
    private fun Density.need(): Pair<Int, Int> =
        (ribbon.toPx() + letters(36f)).roundToInt() to (columns.toPx() + letters(54f)).roundToInt()

    override fun MeasureScope.measure(measurables: List<Measurable>, constraints: Constraints): MeasureResult {
        val (a, b) = need()
        val spare = if (constraints.hasBoundedHeight) (constraints.maxHeight - a - b).coerceAtLeast(0) else 0
        val top = a + (spare * RIBBON).roundToInt()
        val bottom = b + spare - (spare * RIBBON).roundToInt()
        val w = constraints.maxWidth
        val day = measurables[0].measure(Constraints.fixed(w, top))
        val month = measurables[1].measure(Constraints.fixed(w, bottom))
        return layout(w, top + bottom) { day.place(0, 0); month.place(0, top) }
    }
    override fun IntrinsicMeasureScope.minIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = need().let { it.first + it.second }
    override fun IntrinsicMeasureScope.maxIntrinsicHeight(measurables: List<IntrinsicMeasurable>, width: Int) = need().let { it.first + it.second }
    override fun IntrinsicMeasureScope.minIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = 0
    override fun IntrinsicMeasureScope.maxIntrinsicWidth(measurables: List<IntrinsicMeasurable>, height: Int) = 0
}

@Composable
private fun CardLine(title: String, value: String, valueColor: Color) {
    Row(
        Modifier.fillMaxWidth().padding(top = if (LocalTightSheet.current) 6.dp else 8.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        FitText(title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Start, minScale = 0.7f)
        Text(value, style = MaterialTheme.typography.labelSmall, color = valueColor, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun axisStyle(): TextStyle = MaterialTheme.typography.labelSmall

@Composable
private fun DayRibbon(
    day: UptimeDay, today: UptimeDay, now: Long, zone: ZoneId, colors: List<Color>, actions: List<CustomAccessibilityAction>,
) {
    val scheme = MaterialTheme.colorScheme
    val haptics = LocalAppHaptics.current
    // By its start: the last stretch of today grows while it is chosen.
    var chosenFrom by remember(day.date) { mutableStateOf<Long?>(null) }
    val chosen = chosenFrom?.let { f -> day.drawn.find { it.from == f } }
    val currentDay by rememberUpdatedState(day)
    Column(Modifier.fillMaxSize().semantics(mergeDescendants = true) { if (actions.isNotEmpty()) customActions = actions }) {
        val title = dayTitle(day.date, today.date)
        if (chosen == null) CardLine(title, if (day.total > 0) span(day.total) else "не подключалось", scheme.onSurfaceVariant)
        else CardLine("${runTimes(chosen, day, zone)} · ${span(chosen.ms)}", stateText(chosen.state), scheme.onSurface)
        val hours = rememberTextMeasurer()
        val style = axisStyle()
        val labels = remember(hours, style) { listOf("00", "06", "12", "18", "24").map { hours.measure(it, style) } }
        val label = with(androidx.compose.ui.platform.LocalDensity.current) { labels[0].size.height.toDp() }
        val track = scheme.onSurface.copy(alpha = .10f)
        Canvas(
            Modifier.fillMaxWidth().weight(1f)
                .pointerInput(Unit) {
                    detectTapGestures { at ->
                        val d = currentDay
                        val perPx = (d.end - d.start) / size.width.toFloat()
                        val hit = runAt(d.drawn, d.start + (at.x * perPx).toLong(), (8.dp.toPx() * perPx).toLong())
                        val next = hit?.from?.takeIf { it != chosenFrom }
                        if (next != chosenFrom) haptics.perform(Haptic.Tick)
                        chosenFrom = next
                    }
                }
                .semantics { contentDescription = daySummary(day) }
        ) {
            val bottom = size.height - (label + 4.dp).toPx()
            val whole = (day.end - day.start).toFloat()
            fun x(t: Long) = size.width * (t - day.start) / whole
            val shape = Path().apply { addRoundRect(RoundRect(Rect(0f, 0f, size.width, bottom), CornerRadius(8.dp.toPx()))) }
            clipPath(shape) {
                drawRect(track, size = Size(size.width, bottom))
                for (r in day.drawn) {
                    val c = colors[r.state.ordinal]
                    val from = x(r.from)
                    drawRect(
                        if (chosen == null || r == chosen) c else c.copy(alpha = c.alpha * ASIDE),
                        Offset(from, 0f), Size((x(r.to) - from).coerceAtLeast(1f), bottom),
                    )
                }
                if (now in day.start until day.end) {
                    drawRect(scheme.onSurface, Offset(x(now) - 1.dp.toPx(), 0f), Size(2.dp.toPx(), bottom))
                }
            }
            labels.forEachIndexed { i, l ->
                val left = (size.width * i / 4f - l.size.width / 2f).coerceIn(0f, size.width - l.size.width)
                drawText(l, scheme.onSurfaceVariant, Offset(left, bottom + 4.dp.toPx()))
            }
        }
    }
}

@Composable
private fun DayColumns(days: List<UptimeDay>, current: Int, colors: List<Color>, modifier: Modifier, onPick: (Int, Boolean) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val style = axisStyle()
    val first = remember(days.last().date, style) { measurer.measure(dayShort(days.last().date), style) }
    val last = remember(style) { measurer.measure("сегодня", style) }
    val label = with(androidx.compose.ui.platform.LocalDensity.current) { first.size.height.toDp() }
    val pick by rememberUpdatedState(onPick)
    val count = days.size
    val top = days.maxOf { it.total }.coerceAtLeast(60_000L).toFloat()
    // Today stands at the right.
    fun page(x: Float, width: Int) = count - 1 - (x / width * count).toInt().coerceIn(0, count - 1)
    Canvas(
        modifier.fillMaxWidth()
            .pointerInput(count) { detectTapGestures { pick(page(it.x, size.width), true) } }
            .pointerInput(count) { detectHorizontalDragGestures { change, _ -> change.consume(); pick(page(change.position.x, size.width), false) } }
            .semantics { contentDescription = "Включено за 30 дней: ${span(days.sumOf { it.total })}" }
    ) {
        val bottom = size.height - (label + 4.dp).toPx()
        val cell = size.width / count
        val w = (cell * 0.66f)
        val gap = 1.dp.toPx()
        days.forEachIndexed { i, day ->
            val left = cell * (count - 1 - i) + (cell - w) / 2
            val alpha = if (i == current) 1f else ASIDE
            if (day.total <= 0) {
                val h = 2.dp.toPx()
                drawRoundRect(scheme.onSurface.copy(alpha = if (i == current) .6f else .18f), Offset(left, bottom - h), Size(w, h), CornerRadius(h / 2))
                return@forEachIndexed
            }
            val height = (bottom * day.total / top).coerceAtLeast(3.dp.toPx())
            val shape = Path().apply { addRoundRect(RoundRect(Rect(left, bottom - height, left + w, bottom), CornerRadius(w * .28f))) }
            clipPath(shape) {
                var y = bottom
                for (s in shownStates) {
                    val part = height * day.ms(s) / day.total
                    // Thinner than a line it says nothing.
                    if (part < 0.5f) continue
                    val c = colors[s.ordinal]
                    drawRect(c.copy(alpha = c.alpha * alpha), Offset(left, y - part), Size(w, (part - gap).coerceAtLeast(gap)))
                    y -= part
                }
            }
        }
        drawText(first, scheme.onSurfaceVariant, Offset(0f, bottom + 4.dp.toPx()))
        drawText(last, scheme.onSurfaceVariant, Offset(size.width - last.size.width, bottom + 4.dp.toPx()))
    }
}

/** The words of the colours, all of one size: the largest at which the row fits. */
@Composable
private fun Legend(items: List<Pair<String, Color>>, modifier: Modifier) {
    val measurer = rememberTextMeasurer()
    val style = axisStyle()
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val height = with(androidx.compose.ui.platform.LocalDensity.current) { remember(style, this) { measurer.measure("Рб", style).size.height }.toDp() }
    // Each day is read out with its states; here only the colours are named.
    Canvas(modifier.fillMaxWidth().height(height).clearAndSetSemantics {}) {
        val dot = 8.dp.toPx()
        val gap = 5.dp.toPx()
        fun words(scale: Float) = items.map { measurer.measure(it.first, style.copy(fontSize = style.fontSize * scale), softWrap = false, maxLines = 1) }
        var scale = 1f
        var texts = words(scale)
        fun wide() = texts.sumOf { it.size.width } + (dot + gap) * items.size
        val least = 8.dp.toPx() * (items.size - 1)
        while (wide() + least > size.width && scale > 0.6f) { scale -= 0.05f; texts = words(scale) }
        val between = if (items.size < 2) 0f else ((size.width - wide()) / (items.size - 1)).coerceIn(0f, 16.dp.toPx())
        var x = (size.width - wide() - between * (items.size - 1)) / 2
        texts.forEachIndexed { i, text ->
            drawCircle(items[i].second, dot / 2, Offset(x + dot / 2, size.height / 2))
            x += dot + gap
            drawText(text, color, Offset(x, (size.height - text.size.height) / 2))
            x += text.size.width + between
        }
    }
}

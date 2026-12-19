package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import com.wdtt.client.lite.Whitelists
import com.wdtt.client.ui.components.surface.ArdttBottomSheet

/** Words of the card on whitelists (interface text rules in CLAUDE.md). */
internal object WhitelistsText {
    fun title(badge: Whitelists.Badge) = when (badge) {
        Whitelists.Badge.Detected -> "Обнаружены белые списки в мобильной сети"
        Whitelists.Badge.Clear -> "Белые списки не обнаружены"
        Whitelists.Badge.Unavailable, Whitelists.Badge.Unknown -> "Проверка белых списков недоступна"
    }

    const val OPERATOR = "Оператор"
    const val OPERATOR_UNKNOWN = "Не определён"
    const val NETWORK = "Сеть"
    const val NETWORK_MOBILE = "Мобильная"
    const val LISTED = "Сервисы из белых списков"
    const val LISTED_VALUE = "Доступны"
    const val OTHERS = "Остальные сервисы"
    const val OTHERS_VALUE = "Недоступны"
    const val DETECTED = "Обнаружены"
    const val DURATION = "Длительность"
    const val CHECKED = "Проверено"
    /** Checked over Wi‑Fi: the network tile stays «Мобильная», the time says where it was checked. */
    const val CHECKED_OVER_WIFI = "Проверено при Wi‑Fi"

    /** «только что», «5 минут назад», «сегодня в 14:32», «вчера в 23:10», «2 декабря в 9:05». */
    fun checked(at: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        if (at <= 0L) return "—"
        val minutes = (now - at).coerceAtLeast(0L) / 60_000L
        if (minutes < 1) return "только что"
        if (minutes < 60) return "$minutes ${plural(minutes, "минуту", "минуты", "минут")} назад"
        return day(at, now, zone, "сегодня ")
    }

    /** «в 14:32» (today), «вчера в 23:10», «11 декабря в 23:10»: when the whitelists were found. */
    fun detected(at: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String =
        if (at <= 0L) "—" else day(at, now, zone, "")

    private fun day(at: Long, now: Long, zone: java.time.ZoneId, todayPrefix: String): String {
        val then = java.time.Instant.ofEpochMilli(at).atZone(zone)
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val time = "%d:%02d".format(then.hour, then.minute)
        return when (then.toLocalDate()) {
            today -> "${todayPrefix}в $time"
            today.minusDays(1) -> "вчера в $time"
            else -> "${then.dayOfMonth} ${MONTHS[then.monthValue - 1]} в $time"
        }
    }

    /** «меньше минуты», «12 мин», «1 ч 05 мин», «2 дн 3 ч»: how long the whitelists have gone on. */
    fun duration(ms: Long): String {
        val minutes = ms.coerceAtLeast(0L) / 60_000L
        return when {
            minutes < 1 -> "меньше минуты"
            minutes < 60 -> "$minutes мин"
            minutes < 24 * 60 -> "${minutes / 60} ч %02d мин".format(minutes % 60)
            else -> "${minutes / (24 * 60)} дн ${minutes % (24 * 60) / 60} ч"
        }
    }

    private val MONTHS = listOf(
        "января", "февраля", "марта", "апреля", "мая", "июня",
        "июля", "августа", "сентября", "октября", "ноября", "декабря",
    )

    private fun plural(n: Long, one: String, few: String, many: String): String {
        val d = n % 10
        val dd = n % 100
        return when {
            d == 1L && dd != 11L -> one
            d in 2L..4L && dd !in 12L..14L -> few
            else -> many
        }
    }
}

/**
 * Whitelists of the mobile network in detail: the operator, how the network was checked,
 * what answers, when they were found, how long they have gone on and when it was checked.
 * Opened from the badge under the logo.
 */
@Composable
internal fun WhitelistsSheet(notice: Whitelists.Notice, tone: Color, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val detected = notice.badge == Whitelists.Badge.Detected
    val details = remember(notice) { Whitelists.details(context) }
    // Once a minute while open: the duration and «только что» move on.
    var now by androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(homeTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000L)
            now = homeTimeMillis()
        }
    }
    val scheme = MaterialTheme.colorScheme
    val minHeight = sheetBodyMinHeight()
    ArdttBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 20.dp)) {
      StretchColumn(minHeight) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(tone.copy(alpha = 0.16f))
                    .border(1.dp, tone.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                // Still, as the icons of the other sheets (owner's decision).
                androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
                    drawTower(TowerColors(tone, tone, tone), null)
                }
            }
            Text(
                WhitelistsText.title(notice.badge),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f),
            )
        }
        val checked = if (notice.at > 0L) WhitelistsText.checked(notice.at, now) else null
        val network = WhitelistsText.NETWORK_MOBILE
        // A third of a row is too narrow for «при Wi‑Fi»: there the title already names the mobile network.
        fun checkedLabel(narrow: Boolean) =
            if (notice.overWifi && !narrow) WhitelistsText.CHECKED_OVER_WIFI else WhitelistsText.CHECKED
        val operator = details.operator ?: WhitelistsText.OPERATOR_UNKNOWN
        when (notice.badge) {
            Whitelists.Badge.Detected -> {
                TileGroup(Modifier.layoutId(SheetStretch)) {
                    TileRow(Modifier.weight(1f)) {
                        RevealedTile(0, WhitelistsText.LISTED, WhitelistsText.LISTED_VALUE, AnswerGreen, cell())
                        RevealedTile(1, WhitelistsText.OTHERS, WhitelistsText.OTHERS_VALUE, ToneColors.Warn, cell())
                    }
                    // When, for how long and when checked: three short values in one row.
                    if (details.since > 0L || checked != null) TileRow(Modifier.weight(1f)) {
                        if (details.since > 0L) {
                            StatTile(WhitelistsText.DETECTED, WhitelistsText.detected(details.since, now), cell(), compact = true)
                            StatTile(WhitelistsText.DURATION, WhitelistsText.duration(now - details.since), cell(), compact = true)
                        }
                        if (checked != null) StatTile(checkedLabel(details.since > 0L), checked, cell(), compact = details.since > 0L)
                    }
                    TileRow(Modifier.weight(1f)) {
                        StatTile(WhitelistsText.OPERATOR, operator, cell())
                        StatTile(WhitelistsText.NETWORK, network, cell())
                    }
                }
            }
            Whitelists.Badge.Clear -> {
                val chart = SignalHistory.supported
                CompactOperatorTile(
                    operator, tone,
                    (if (chart) Modifier else Modifier.layoutId(SheetStretch)).fillMaxWidth()
                        .heightIn(min = 64.dp, max = 72.dp),
                )
                TileRow(Modifier.height(IntrinsicSize.Min)) {
                    StatTile(WhitelistsText.NETWORK, network, cell())
                    if (checked != null) StatTile(checkedLabel(false), checked, cell())
                }
                if (chart) SignalChart(Modifier.layoutId(SheetStretch))
            }
            else -> {
                HeroTile(
                    if (notice.badge == Whitelists.Badge.Unavailable) "Мобильная сеть недоступна."
                        else "Не удалось проверить мобильную сеть.",
                    tone, Modifier.layoutId(SheetStretch).fillMaxWidth(), large = false,
                )
                if (checked != null) StatTile(checkedLabel(false), checked, Modifier.fillMaxWidth())
            }
        }
      }
    }
}

/** A service tile shown once on opening: fades in and rises 4 dp, 60 ms after the previous. */
@Composable
private fun RevealedTile(index: Int, label: String, value: String, tint: Color, modifier: Modifier) {
    val instant = com.wdtt.client.ui.components.control.instantValues()
    val reveal = remember { androidx.compose.animation.core.Animatable(if (instant) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(instant) {
        if (instant) reveal.snapTo(1f)
        else reveal.animateTo(1f, androidx.compose.animation.core.tween(300, serviceDelay(index)))
    }
    StatTile(label, value, modifier.graphicsLayer {
        alpha = reveal.value
        translationY = 4.dp.toPx() * (1f - reveal.value)
    }, tint = tint, dot = true, labelLines = 2)
}

@Composable
private fun CompactOperatorTile(value: String, accent: Color, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val valueStyle = MaterialTheme.typography.headlineMedium.copy(
        fontSize = 32.sp,
        fontWeight = FontWeight.SemiBold,
    )
    Column(
        modifier
            .semantics(mergeDescendants = true) {}
            .clip(RoundedCornerShape(16.dp))
            .background(accent.copy(alpha = 0.12f))
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            WhitelistsText.OPERATOR,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
        )
        AutoSizeValue(
            text = value,
            style = valueStyle,
            color = accent,
            maxSize = valueStyle.fontSize,
            minSize = 24.sp,
        )
    }
}

/**
 * The signal level of the mobile network over 5 minutes: 10 bars of 30 s aligned to absolute
 * boundaries, the lowest level of each, with the lowest power in dBm written along the bar;
 * the power now at the top right.
 */
@Composable
private fun SignalChart(modifier: Modifier) {
    val version by SignalHistory.version.collectAsState()
    val points = remember(version) { SignalHistory.snapshot() }
    val end = remember(version) { android.os.SystemClock.elapsedRealtime() }
    val slots = remember(points, end) { signalBuckets(points, end) }
    val buckets = slots.level
    val last = points.lastOrNull()
    val current = last?.level
    val currentText = last?.let { p -> p.dbm?.let(SignalHistory::dbmText) ?: SignalHistory.word(p.level) }
    val scheme = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
    )
    // The number alone in the bars: the unit is in the reading at the top right.
    val labels = remember(measurer, labelStyle, slots) {
        slots.dbm.map { dbm ->
            dbm?.let {
                measurer.measure(
                    text = it.toString().replace('-', '\u2212'),
                    style = labelStyle,
                    softWrap = false,
                    maxLines = 1,
                )
            }
        }
    }
    val headerHeight = with(LocalDensity.current) {
        MaterialTheme.typography.titleSmall.lineHeight.toDp()
    }
    Box(modifier) {
    StatChart(
        caption = "Уровень сигнала за 5 минут",
        summary = currentText?.let { "Сейчас: " + it.lowercase() } ?: "Ожидание данных.",
        scale = "",
        modifier = Modifier.fillMaxSize(),
    ) { plot ->
        val step = plot.width / SIGNAL_SLOTS
        val bar = step * 0.78f
        val radius = CornerRadius(6.dp.toPx())
        for (i in buckets.indices) {
            val level = buckets[i]
            if (level < 0) continue
            // Level 0 is still a short bar: «no signal» was read, unlike a gap.
            val height = plot.height * (level + 3) / 7f
            val left = plot.left + step * i + (step - bar) / 2f
            drawRoundRect(
                color = signalColor(level),
                topLeft = Offset(left, plot.bottom - height),
                size = Size(bar, height),
                cornerRadius = radius,
            )
        }
        val bottomPadding = 4.dp.toPx()
        val aboveGap = 2.dp.toPx()
        for (i in buckets.indices) {
            val level = buckets[i]
            if (level < 0) continue
            val layout = labels[i] ?: continue
            val wordLength = layout.size.width.toFloat()
            val wordThickness = layout.size.height.toFloat()
            val height = plot.height * (level + 3) / 7f
            val left = plot.left + step * i + (step - bar) / 2f
            val barTop = plot.bottom - height
            val inside = wordLength + bottomPadding <= height
            if (!inside && wordLength + aboveGap > barTop - plot.top) continue
            val centerX = left + bar / 2f
            val pivotX = centerX - wordThickness / 2f
            val pivotY = if (inside) plot.bottom - bottomPadding else barTop - aboveGap
            val color = if (inside) signalLabelColor(signalColor(level)) else scheme.onSurfaceVariant
            rotate(-90f, Offset(pivotX, pivotY)) {
                drawText(
                    textLayoutResult = layout,
                    color = color,
                    topLeft = Offset(pivotX, pivotY),
                )
            }
        }
    }
    if (current != null) {
        Row(
            Modifier.align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 12.dp)
                .height(headerHeight)
                .clearAndSetSemantics {},
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                currentText ?: "",
                style = MaterialTheme.typography.labelSmall,
                color = signalColor(current),
                maxLines = 1,
                softWrap = false,
            )
        }
    }
    // No reading yet: say so instead of an empty plot (the summary already tells TalkBack).
    if (current == null) Text("Ожидание данных.", Modifier.align(Alignment.Center).clearAndSetSemantics {}
        .background(scheme.surfaceVariant).padding(horizontal = 8.dp),
        style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
    }
}

private const val SIGNAL_SLOT_MS = 30_000L
private const val SIGNAL_SLOTS = 10

/** Per slot the lowest level (−1 — no reading) and the lowest power in dBm, if reported. */
internal class SignalSlots(val level: IntArray, val dbm: List<Int?>)

internal fun signalBuckets(points: List<SignalHistory.Point>, end: Long): SignalSlots {
    val out = IntArray(SIGNAL_SLOTS) { -1 }
    val dbm = arrayOfNulls<Int>(SIGNAL_SLOTS)
    val lastSlot = end / SIGNAL_SLOT_MS
    val firstSlot = lastSlot - SIGNAL_SLOTS + 1
    for (point in points) {
        if (point.at > end) continue
        val slot = point.at / SIGNAL_SLOT_MS
        if (slot < firstSlot || slot > lastSlot) continue
        val i = (slot - firstSlot).toInt()
        out[i] = if (out[i] < 0) point.level else minOf(out[i], point.level)
        point.dbm?.let { d -> dbm[i] = dbm[i]?.let { minOf(it, d) } ?: d }
    }
    return SignalSlots(out, dbm.toList())
}

private val SignalBarColors = listOf(
    Color(0xFFE53935),
    Color(0xFFFB8C00),
    Color(0xFFFDD835),
    Color(0xFF7CB342),
    Color(0xFF2E7D32),
)

internal fun signalColor(level: Int): Color =
    SignalBarColors[level.coerceIn(0, SignalHistory.MAX_LEVEL)]

private val SignalWordInk = Color(0xFF111111)

private fun signalLabelColor(background: Color): Color {
    val luminance = background.luminance()
    val lightContrast = 1.05f / (luminance + 0.05f)
    val darkContrast = (luminance + 0.05f) / (SignalWordInk.luminance() + 0.05f)
    return if (lightContrast >= darkContrast) Color.White else SignalWordInk
}

/** As the active subscription in the profile card. */
private val AnswerGreen = Color(0xFF22C55E)

internal fun serviceDelay(index: Int) = index * 60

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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.layoutId
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.collectAsState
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
                HeroTile(
                    operator, tone,
                    (if (chart) Modifier else Modifier.layoutId(SheetStretch)).fillMaxWidth()
                        .heightIn(min = 92.dp),
                    label = WhitelistsText.OPERATOR,
                    valueStyle = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                TileRow(Modifier.height(IntrinsicSize.Min)) {
                    StatTile(WhitelistsText.NETWORK, network, cell())
                    if (checked != null) StatTile(checkedLabel(false), checked, cell())
                }
                if (chart) SignalChart(tone, Modifier.layoutId(SheetStretch))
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

/**
 * The signal level of the mobile network over 5 minutes: 30 bars of 10 s, the lowest level
 * of each; the word for the level now at the top right.
 */
@Composable
private fun SignalChart(tone: Color, modifier: Modifier) {
    val version by SignalHistory.version.collectAsState()
    val points = remember(version) { SignalHistory.snapshot() }
    val end = remember(version) { android.os.SystemClock.elapsedRealtime() }
    val buckets = remember(points, end) { SignalHistory.buckets(points, end) }
    val current = points.lastOrNull()?.level
    Box(modifier) {
    StatChart(
        caption = "Уровень сигнала за 5 минут",
        summary = current?.let { "Сейчас: " + SignalHistory.word(it).lowercase() } ?: "Ожидание данных.",
        scale = current?.let { SignalHistory.word(it) } ?: "",
        modifier = Modifier.fillMaxSize(),
    ) { plot ->
        val step = plot.width / SignalHistory.BUCKETS
        val bar = step * 0.65f
        for (i in buckets.indices) {
            val level = buckets[i]
            if (level < 0) continue
            // Level 0 is still a short bar: «no signal» was read, unlike a gap.
            val height = plot.height * (level + 1) / (SignalHistory.MAX_LEVEL + 1f)
            val left = plot.left + step * i + (step - bar) / 2f
            drawRoundRect(
                color = signalColor(level, tone),
                topLeft = androidx.compose.ui.geometry.Offset(left, plot.bottom - height),
                size = androidx.compose.ui.geometry.Size(bar, height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(minOf(bar / 2f, height / 2f)),
            )
        }
    }
    // No reading yet: say so instead of an empty plot (the summary already tells TalkBack).
    if (current == null) Text("Ожидание данных.", Modifier.align(Alignment.Center).clearAndSetSemantics {}
        .background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 8.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

internal fun signalColor(level: Int, tone: Color): Color = when {
    level <= 1 -> ToneColors.Critical
    level == 2 -> ToneColors.Warn
    else -> tone
}

/** As the active subscription in the profile card. */
private val AnswerGreen = Color(0xFF22C55E)

internal fun serviceDelay(index: Int) = index * 60

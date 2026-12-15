package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
    const val NETWORK_OVER_WIFI = "Мобильная, проверена при Wi‑Fi"
    const val LISTED = "Сервисы из белых списков"
    const val LISTED_VALUE = "Доступны"
    const val OTHERS = "Остальные сервисы"
    const val OTHERS_VALUE = "Недоступны"
    const val DETECTED = "Обнаружены"
    const val DURATION = "Длительность"
    const val CHECKED = "Проверено"
    const val ABOUT = "Подключение проходит через сервисы VK из белых списков."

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
    var now by androidx.compose.runtime.remember { androidx.compose.runtime.mutableLongStateOf(System.currentTimeMillis()) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000L)
            now = System.currentTimeMillis()
        }
    }
    val scheme = MaterialTheme.colorScheme
    ArdttBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(tone.copy(alpha = 0.16f))
                    .border(1.dp, tone.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                // While the sheet is open the waves keep drawing, the same 900 ms cycle as the badge;
                // still without animations and in power saving.
                val context = androidx.compose.ui.platform.LocalContext.current
                val moving = remember {
                    context.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode != true &&
                        android.provider.Settings.Global.getFloat(
                            context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
                        ) > 0f
                }
                val loop = if (moving) com.wdtt.client.ui.motion.loopWhileShown(900, "sheetTower") else null
                androidx.compose.foundation.Canvas(Modifier.size(24.dp)) {
                    drawTower(TowerColors(tone, tone, tone), loop?.value)
                }
            }
            Text(
                WhitelistsText.title(notice.badge),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(scheme.surfaceVariant)
                .padding(horizontal = 16.dp, vertical = 4.dp),
        ) {
            val rows = buildList<Triple<String, String, Color?>> {
                when (notice.badge) {
                    Whitelists.Badge.Clear -> Unit
                    Whitelists.Badge.Unavailable -> add(Triple("", "Мобильная сеть недоступна.", null))
                    Whitelists.Badge.Unknown -> add(Triple("", "Не удалось проверить мобильную сеть.", null))
                    Whitelists.Badge.Detected -> {
                        add(Triple(WhitelistsText.LISTED, WhitelistsText.LISTED_VALUE, AnswerGreen))
                        add(Triple(WhitelistsText.OTHERS, WhitelistsText.OTHERS_VALUE, ToneColors.Warn))
                        if (details.since > 0L) {
                            add(Triple(WhitelistsText.DETECTED, WhitelistsText.detected(details.since, now), null))
                            add(Triple(WhitelistsText.DURATION, WhitelistsText.duration(now - details.since), null))
                        }
                    }
                }
                if (detected || notice.badge == Whitelists.Badge.Clear) {
                    add(Triple(WhitelistsText.OPERATOR, details.operator ?: WhitelistsText.OPERATOR_UNKNOWN, null))
                    add(Triple(WhitelistsText.NETWORK,
                        if (notice.overWifi) WhitelistsText.NETWORK_OVER_WIFI else WhitelistsText.NETWORK_MOBILE, null))
                }
                if (notice.at > 0L) add(Triple(WhitelistsText.CHECKED, WhitelistsText.checked(notice.at, now), null))
            }
            rows.forEachIndexed { i, (label, value, tint) ->
                if (i > 0) HorizontalDivider(color = scheme.outline.copy(alpha = 0.18f))
                if (label.isEmpty()) {
                    Text(value, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.bodyMedium)
                } else if (tint == null) DetailRow(label, value, null)
                else {
                    val instant = com.wdtt.client.ui.components.control.instantValues()
                    val reveal = remember { androidx.compose.animation.core.Animatable(if (instant) 1f else 0f) }
                    androidx.compose.runtime.LaunchedEffect(instant) {
                        if (instant) reveal.snapTo(1f)
                        else reveal.animateTo(1f, androidx.compose.animation.core.tween(300, serviceDelay(i)))
                    }
                    DetailRow(label, value, tint, Modifier.graphicsLayer {
                        alpha = reveal.value
                        translationY = 4.dp.toPx() * (1f - reveal.value)
                    })
                }
            }
        }
        if (detected) Text(
            WhitelistsText.ABOUT,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
    }
}

/** As the active subscription in the profile card. */
private val AnswerGreen = Color(0xFF22C55E)

@Composable
internal fun DetailRow(label: String, value: String, tint: Color? = null, modifier: Modifier = Modifier, leading: (@Composable () -> Unit)? = null) {
    Row(
        modifier
            .semantics(mergeDescendants = true) {}
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically) {
            leading?.invoke()
            if (tint != null) Box(Modifier.padding(end = 4.dp).size(6.dp).background(tint, CircleShape))
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                color = tint ?: MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.End,
            )
        }
    }
}

internal fun serviceDelay(index: Int) = index * 60

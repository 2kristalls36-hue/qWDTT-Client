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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.wdtt.client.lite.Whitelists
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import androidx.compose.material.icons.rounded.SignalCellularAlt

/** Words of the card on whitelists (interface text rules in CLAUDE.md). */
internal object WhitelistsText {
    const val TITLE = WHITELISTS_NOTICE
    const val OPERATOR = "Оператор"
    const val OPERATOR_UNKNOWN = "Не определён"
    const val NETWORK = "Сеть"
    const val NETWORK_MOBILE = "Мобильная"
    const val NETWORK_OVER_WIFI = "Мобильная, проверена при Wi‑Fi"
    const val LISTED = "Сервисы из белых списков"
    const val LISTED_VALUE = "Доступны"
    const val OTHERS = "Остальные сервисы"
    const val OTHERS_VALUE = "Недоступны"
    const val CHECKED = "Проверено"
    const val ABOUT =
        "Оператор пропускает только сервисы из белых списков.\n" +
            "Подключение проходит через сервисы VK, они входят в белые списки."

    /** «только что», «5 минут назад», «сегодня в 14:32», «вчера в 23:10», «2 декабря в 9:05». */
    fun checked(at: Long, now: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        if (at <= 0L) return "—"
        val minutes = (now - at).coerceAtLeast(0L) / 60_000L
        if (minutes < 1) return "только что"
        if (minutes < 60) return "$minutes ${plural(minutes, "минуту", "минуты", "минут")} назад"
        val then = java.time.Instant.ofEpochMilli(at).atZone(zone)
        val today = java.time.Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val time = "%d:%02d".format(then.hour, then.minute)
        return when (then.toLocalDate()) {
            today -> "сегодня в $time"
            today.minusDays(1) -> "вчера в $time"
            else -> "${then.dayOfMonth} ${MONTHS[then.monthValue - 1]} в $time"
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
 * what answers and when it was checked. Opened from the mark on the statistics or from the
 * notice before connecting.
 */
@Composable
internal fun WhitelistsSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    val details = remember { Whitelists.details(context) }
    val now = remember { System.currentTimeMillis() }
    val scheme = MaterialTheme.colorScheme
    ArdttBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(ToneColors.Warn.copy(alpha = 0.16f))
                    .border(1.dp, ToneColors.Warn.copy(alpha = 0.45f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    androidx.compose.material.icons.Icons.Rounded.SignalCellularAlt, contentDescription = null,
                    tint = ToneColors.Warn, modifier = Modifier.size(22.dp),
                )
            }
            Text(
                WhitelistsText.TITLE,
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
            val rows = listOf(
                Triple(WhitelistsText.OPERATOR, details.operator ?: WhitelistsText.OPERATOR_UNKNOWN, null),
                Triple(
                    WhitelistsText.NETWORK,
                    if (details.overWifi) WhitelistsText.NETWORK_OVER_WIFI else WhitelistsText.NETWORK_MOBILE,
                    null,
                ),
                Triple(WhitelistsText.LISTED, WhitelistsText.LISTED_VALUE, AnswerGreen),
                Triple(WhitelistsText.OTHERS, WhitelistsText.OTHERS_VALUE, ToneColors.Warn),
                Triple(WhitelistsText.CHECKED, WhitelistsText.checked(details.checkedAt, now), null),
            )
            rows.forEachIndexed { i, (label, value, tint) ->
                if (i > 0) HorizontalDivider(color = scheme.outline.copy(alpha = 0.18f))
                DetailRow(label, value, tint)
            }
        }
        Text(
            WhitelistsText.ABOUT,
            style = MaterialTheme.typography.bodyMedium,
            color = scheme.onSurfaceVariant,
        )
    }
}

/** As the active subscription in the profile card. */
private val AnswerGreen = Color(0xFF22C55E)

@Composable
private fun DetailRow(label: String, value: String, tint: Color?) {
    Row(
        Modifier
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
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = tint ?: MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
        )
    }
}

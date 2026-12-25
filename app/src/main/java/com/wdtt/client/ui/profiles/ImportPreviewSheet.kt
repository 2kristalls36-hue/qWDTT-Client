package com.wdtt.client.ui.profiles

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.PeerAddress
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.ParsedImport
import com.wdtt.client.lite.ProfileStatusClient
import com.wdtt.client.lite.RawSupport
import com.wdtt.client.lite.SubscriptionText
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.home.ToneColors
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope

private val Good = Color(0xFF22C55E)

/**
 * Card shown before a profile is added: the server is asked about each profile
 * (reachable, takes the app's connections, free places for devices, subscription end) and only
 * then «Добавить» saves it. Adding is allowed in any case, also before the answer; the card only informs.
 */
@Composable
fun ImportPreviewSheet(
    parsed: ParsedImport,
    onAdd: (checks: Map<String, ProfileStatusClient.Check>) -> Unit,
    onDismiss: () -> Unit,
    check: suspend (android.content.Context, ConnectionProfile) -> ProfileStatusClient.Check =
        { context, p -> ProfileStatusClient.check(context, p.peer, p.password) },
    rawSupport: suspend (android.content.Context, ConnectionProfile) -> RawSupport = RawSupport::ask,
) {
    val context = LocalContext.current
    val checks = remember(parsed) { mutableStateMapOf<String, ProfileStatusClient.Check>() }
    val raw = remember(parsed) { mutableStateMapOf<String, RawSupport>() }
    LaunchedEffect(parsed) {
        coroutineScope {
            parsed.profiles.forEach { p ->
                launch { checks[p.id] = check(context, p) }
                launch { raw[p.id] = rawSupport(context, p) }
            }
        }
    }
    val single = parsed.profiles.size == 1

    ArdttBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(
            if (single) "Новый профиль" else "Новые профили: ${parsed.profiles.size}",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        )
        parsed.profiles.forEach { p -> ProfileCheckCard(p, checks[p.id], raw[p.id]) }
        ArdttButton(
            text = if (single) "Добавить" else "Добавить все",
            onClick = { onAdd(checks.toMap()) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ProfileCheckCard(profile: ConnectionProfile, check: ProfileStatusClient.Check?, raw: RawSupport?) {
    Column(
        Modifier
            .fillMaxWidth()
            .animateContentSize()
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column {
            Text(profile.name.ifBlank { "Профиль" }, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
            Text(PeerAddress.host(profile.peer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (raw == RawSupport.No) NoRawNotice()
        // The RAW port is answered with the password of the profile: the server is there and knows it,
        // even when it says nothing about the profile itself.
        if (raw == RawSupport.Yes && check != null && check !is ProfileStatusClient.Check.Ok) CheckLine(Good, "Сервер доступен.")
        when (check) {
            null -> {}
            ProfileStatusClient.Check.Unreachable -> CheckLine(ToneColors.Warn, "Не удалось получить сведения о профиле.\nПриложение повторит запрос при подключении.")
            ProfileStatusClient.Check.Rejected -> CheckLine(
                ToneColors.Warn,
                "Сервер не предоставил сведения о профиле.\nСрок подписки истёк, профиль недействителен или сведения для него не ведутся.",
            )
            is ProfileStatusClient.Check.Ok -> {
                CheckLine(Good, "Сервер доступен.")
                val info = check.info
                val free = (info.maxDevices - info.boundDevices).coerceAtLeast(0)
                when {
                    check.thisDeviceBound -> CheckLine(Good, "Это устройство уже привязано к профилю.")
                    free > 0 -> CheckLine(Good, "Свободно мест для устройств: $free из ${info.maxDevices}.")
                    else -> CheckLine(
                        ToneColors.Critical,
                        "Свободных мест для устройств нет.\nОсвободите место переносом профиля с другого устройства.",
                    )
                }
                val sub = SubscriptionText.view(info, LiteSettings.WARN_DAYS)
                CheckLine(
                    when (sub.tone) {
                        com.wdtt.client.lite.SubscriptionTone.Warn -> ToneColors.Warn
                        com.wdtt.client.lite.SubscriptionTone.Critical, com.wdtt.client.lite.SubscriptionTone.Expired -> ToneColors.Critical
                        else -> Good
                    },
                    if (sub.untilText.isEmpty()) sub.hint else "${sub.hint}\nДействует ${sub.untilText}.",
                )
            }
        }
        if (check == null || raw == null) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text("Проверка сервера…", style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** The one thing here that adding the profile cannot get past, so it is no line among the others. */
@Composable
private fun NoRawNotice() {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ToneColors.Critical.copy(alpha = 0.14f))
            .padding(12.dp)
            .semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(Icons.Outlined.ErrorOutline, contentDescription = null, tint = ToneColors.Critical, modifier = Modifier.size(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Сервер не принимает подключения\u00A0RAW.", style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
            Text("Подключение через этот профиль невозможно.", style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun CheckLine(color: Color, text: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.padding(top = 6.dp).size(8.dp).background(color, CircleShape))
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

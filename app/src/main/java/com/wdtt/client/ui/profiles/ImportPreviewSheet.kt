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
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.PeerAddress
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.ParsedImport
import com.wdtt.client.lite.ProfileStatusClient
import com.wdtt.client.lite.SubscriptionText
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.home.ToneColors
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope

private val Good = Color(0xFF22C55E)

/**
 * Card shown before a profile is added: the server is asked about each profile
 * (reachable, free places for devices, subscription end, VK call link) and only then
 * «Добавить» saves it. Adding is allowed in any case, also before the answer; the card only informs.
 */
@Composable
fun ImportPreviewSheet(
    parsed: ParsedImport,
    onAdd: (checks: Map<String, ProfileStatusClient.Check>) -> Unit,
    onDismiss: () -> Unit,
    check: suspend (android.content.Context, ConnectionProfile) -> ProfileStatusClient.Check =
        { context, p -> ProfileStatusClient.check(context, p.peer, p.password) },
) {
    val context = LocalContext.current
    val checks = remember(parsed) { mutableStateMapOf<String, ProfileStatusClient.Check>() }
    LaunchedEffect(parsed) {
        coroutineScope {
            parsed.profiles.forEach { p ->
                launch { checks[p.id] = check(context, p) }
            }
        }
    }
    val single = parsed.profiles.size == 1

    ArdttBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(
            if (single) "Новый профиль" else "Новые профили: ${parsed.profiles.size}",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        )
        parsed.profiles.forEach { p -> ProfileCheckCard(p, checks[p.id]) }
        ArdttButton(
            text = if (single) "Добавить" else "Добавить все",
            onClick = { onAdd(checks.toMap()) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun ProfileCheckCard(profile: ConnectionProfile, check: ProfileStatusClient.Check?) {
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
        when (check) {
            null -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                Text("Проверка сервера…", style = MaterialTheme.typography.bodyMedium)
            }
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
        val ctx = LocalContext.current
        val defaultLink by remember { com.wdtt.client.SettingsStore(ctx).globalVkHashes }.collectAsState("")
        // The call link is checked only for connecting with a call link and no VK account.
        val linkMode by remember { com.wdtt.client.lite.LiteSettings(ctx).callLinkMode }.collectAsState(false)
        if (!linkMode) {
            // Connecting through the VK account: nothing to check here.
        } else if (profile.vkHashes.isBlank() && defaultLink.isNotBlank()) {
            CheckLine(Good, "Ссылка на звонок VK не указана.\nБудет использоваться ссылка из настроек.")
        } else if (profile.vkHashes.isBlank()) {
            CheckLine(ToneColors.Warn, "Ссылка на звонок VK не указана.\nЕё можно добавить в настройках профиля.")
        } else {
            CheckLine(Good, "Ссылка на звонок VK указана.")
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

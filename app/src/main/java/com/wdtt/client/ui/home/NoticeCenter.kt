package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.lite.NoticeHistory
import com.wdtt.client.lite.NoticeHistory.Kind
import com.wdtt.client.report.ReportAnswers
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.motion.hapticClick
import com.wdtt.client.ui.theme.mainColor
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

@Composable
internal fun NoticeBell(profiles: List<ConnectionProfile>, onOpen: (NoticeHistory.Event) -> Unit) {
    val context = LocalContext.current
    val events by remember(context) { NoticeHistory.observe(context) }.collectAsStateWithLifecycle(emptyList())
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    val count = events.count { it.unread }
    val color = mainColor()
    IconButton(onClick = hapticClick { open = true }) {
        Box {
            Icon(Icons.Rounded.NotificationsNone, if (count == 0) "Уведомления" else "Уведомления, новых $count")
            if (count > 0) Box(Modifier.align(Alignment.TopEnd).size(9.dp).background(color, CircleShape))
        }
    }
    if (!open) return
    var confirmClear by remember { mutableStateOf(false) }
    if (confirmClear) com.wdtt.client.ui.components.surface.ArdttConfirmDialog(
        title = "Очистить уведомления?",
        body = "История уведомлений на этом устройстве будет удалена. Отчёты и ответы останутся в разделе «Обратная связь».",
        confirmText = "Очистить",
        onConfirm = { confirmClear = false; scope.launch { NoticeHistory.clear(context) } },
        onDismiss = { confirmClear = false },
    )
    LaunchedEffect(events) { if (count > 0) NoticeHistory.seen(context, events) }
    ArdttBottomSheet(onDismissRequest = { open = false }, modifier = Modifier.padding(horizontal = 20.dp),
        maxHeightFraction = .85f, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageHeader("Уведомления") {
            if (events.isNotEmpty()) IconButton(onClick = hapticClick { confirmClear = true }) {
                Icon(Icons.Rounded.DeleteSweep, "Очистить уведомления")
            }
        }
        if (events.isEmpty()) Muted("Здесь появятся ответы на отчёты, обновления, напоминания о подписке и восстановление связи.")
        val date = remember { SimpleDateFormat("d MMMM, HH:mm", Locale.forLanguageTag("ru")) }
        for (event in events) {
            val profile = profiles.firstOrNull { it.id == event.ref }
            val (icon, title) = when (event.kind) {
                Kind.Update -> Icons.Rounded.SystemUpdate to "Доступна версия ${event.ref}"
                Kind.Report -> Icons.Rounded.ChatBubbleOutline to "Отчёт №${event.ref} · " + when (event.detail) {
                    ReportAnswers.State.Fixed.name -> "исправлен"
                    ReportAnswers.State.Reviewed.name -> "рассмотрен"
                    else -> "в работе"
                }
                Kind.Expiry -> Icons.Rounded.Event to ("Подписка до " + event.detail.toLongOrNull()?.let {
                    SimpleDateFormat("dd.MM.yyyy", Locale.ROOT).format(Date(it * 1000))
                }.orEmpty())
                Kind.Recovered -> Icons.Rounded.Wifi to "Соединение восстановлено"
            }
            val available = event.kind != Kind.Expiry || profile != null
            Row(Modifier.plate().clickable(enabled = available, role = Role.Button, onClick = hapticClick { open = false; onOpen(event) })
                .padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, tint = color)
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall)
                    val label = if (event.kind == Kind.Expiry) (profile?.name ?: "Профиль удалён") + " · " else ""
                    Muted(label + date.format(Date(event.at)))
                }
                if (available) Icon(Icons.Rounded.ChevronRight, null, tint = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

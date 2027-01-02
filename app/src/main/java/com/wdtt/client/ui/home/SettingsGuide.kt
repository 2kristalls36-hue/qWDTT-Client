package com.wdtt.client.ui.home

import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wdtt.client.lite.AppUpdate
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.control.ArdttButtonVariant
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.motion.hapticClick
import com.wdtt.client.ui.theme.ArdttSurface
import com.wdtt.client.ui.theme.mainColor

/** Public Android settings intents open different pages. Show the path from that page. */
internal enum class AccessGuide(val path: String, val step: String) {
    Phone("Разрешения → Телефон", "Выберите «Разрешить». После возврата приложение сможет точнее определять окончание звонка."),
    Location("Разрешения → Местоположение", when {
        Build.VERSION.SDK_INT >= 31 -> "Разрешите доступ при использовании приложения и включите точное местоположение. Так Android сможет показать имя сети Wi-Fi."
        Build.VERSION.SDK_INT >= 29 -> "Разрешите доступ при использовании приложения, чтобы Android мог показать имя сети Wi-Fi."
        else -> "Разрешите доступ к местоположению, чтобы Android мог показать имя сети Wi-Fi."
    }),
    Background("Разрешения → Местоположение", "Выберите «Разрешить в любом режиме», чтобы распознавать доверенные сети Wi-Fi в фоне."),
    Notifications("Уведомления → Разрешить уведомления", "Включите уведомления для qWDTT Client."),
    Live("Уведомления → Обновления в реальном времени", "Разрешите показывать ход подключения в строке состояния."),
    DeviceLocation("Местоположение", "Включите геолокацию устройства, чтобы Android мог показать имя сети Wi-Fi."),
    Install("Установка неизвестных приложений", "Включите «Разрешить установку из этого источника» для qWDTT Client, затем вернитесь к обновлению."),
    Battery("Батарея → Без ограничений", "Разрешите qWDTT Client работать в фоне, чтобы система не останавливала VPN при выключенном экране.");

    fun open(context: Context) {
        runCatching {
            when (this) {
                Notifications, Live -> openNotifications(context)
                DeviceLocation -> context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                Install -> AppUpdate.openInstallPermission(context)
                else -> openAppAccess(context)
            }
        }.onFailure { openAppAccess(context) }
    }
}

@Composable
internal fun SettingsGuide(guide: AccessGuide, dismiss: () -> Unit, proceed: () -> Unit) {
    ArdttBottomSheet(onDismissRequest = dismiss, compact = true, modifier = Modifier.padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Что выбрать в Android", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        val accent = mainColor()
        val fill = accent.copy(alpha = .12f)
        Text(guide.path, Modifier.fillMaxWidth().background(fill, RoundedCornerShape(14.dp)).padding(14.dp),
            color = ArdttSurface.readable(accent, MaterialTheme.colorScheme.surface),
            style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(guide.step, style = MaterialTheme.typography.bodyMedium)
        Muted("На вашем устройстве названия пунктов могут отличаться.")
        ArdttButton(text = "Открыть настройки", modifier = Modifier.fillMaxWidth(), onClick = hapticClick { dismiss(); proceed() })
        ArdttButton(text = "Не сейчас", modifier = Modifier.fillMaxWidth(), variant = ArdttButtonVariant.Tonal, onClick = dismiss)
    }
}

package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import com.wdtt.client.report.ReportSender
import com.wdtt.client.ui.components.control.ArdttTextField
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.profiles.VkAccountText
import com.wdtt.client.ui.theme.mainColor

internal data class SettingTarget(val item: Int, val title: String, val terms: String) {
    private fun normalize(s: String) = s.lowercase().replace('ё', 'е').replace('‑', '-')
    fun matches(query: String): Boolean {
        val all = normalize("$title $terms")
        return normalize(query).trim().split(Regex("\\s+")).all { it in all }
    }
}

internal object AutoConnectText {
    const val TITLE = "Автоподключение"
    const val ENABLED = "VPN подключится при запуске устройства. После сна он восстановится, если был включён."
    const val DISABLED = "Подключать VPN при запуске и восстанавливать после сна."
}

internal const val TRUSTED_NETWORKS = "Доверенные сети Wi‑Fi"
internal val wifiTarget = SettingTarget(-1, "Пауза в доверенных сетях Wi‑Fi", "wifi вай фай домашняя сеть доверенные сети")
internal val notificationTarget = SettingTarget(-1, TunnelNotificationText.TITLE, "уведомления шторка значок")
internal val backgroundTarget = SettingTarget(-1, BackgroundWorkText.TITLE, "батарея аккумулятор заряд энергосбережение")
internal val callTarget = SettingTarget(-1, CallRecoveryText.TITLE, "телефон звонок звонка звонки разговор мобильный интернет восстановление разрешение")
internal val permissionsTarget = SettingTarget(-1, "Разрешения", "разрешение права доступ геолокация местоположение vpn системные")
internal val bypassTarget = SettingTarget(-1, "Обход приложений и сайтов", "исключения список разделение трафика")

internal fun settingsIndex(support: Boolean, reports: Boolean, glass: Boolean, calls: Boolean = false) = buildList {
    add(SettingTarget(0, VkAccountText.METHOD_TITLE, "звонки vk teams вк"))
    add(SettingTarget(0, VkAccountText.ACCOUNT_TITLE, "вход выход авторизация вк"))
    add(permissionsTarget)
    add(SettingTarget(1, AutoConnectText.TITLE, "подключаться при включении устройства автозапуск загрузка запуск старт сон после сна пробуждение восстановить восстанавливать туннель vpn магнитола зажигание acc"))
    add(notificationTarget)
    add(backgroundTarget)
    if (calls) add(callTarget)
    add(wifiTarget)
    add(bypassTarget)
    add(SettingTarget(2, "Тема", "интерфейс тёмная светлая системная оформление"))
    add(SettingTarget(2, SimpleModeText.TITLE, "анимации стекло эффекты" + if (glass) "" else " прозрачность"))
    if (glass) add(SettingTarget(2, "Прозрачность", "стекло"))
    add(SettingTarget(2, "Вибрация", "отклик нажатия"))
    add(SettingTarget(3, "Обновления", "версия скачать установить apk"))
    add(SettingTarget(3, "Сообщать о новых версиях", "уведомления обновления"))
    if (support) add(SettingTarget(4, SupportText.TITLE, "поддержка автора"))
    val last = if (support) 5 else 4
    add(SettingTarget(last, TrainingText.TITLE, "помощь инструкция"))
    add(SettingTarget(last, if (reports) ReportText.ENTRY else ReportText.JOURNAL_TITLE, "журнал логи отчёты поддержка"))
}

internal val LocalSetting = compositionLocalOf<String?> { null }

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun Modifier.settingTarget(title: String): Modifier {
    if (LocalSetting.current != title) return this
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(requester) {
        withFrameNanos { }
        requester.bringIntoView()
    }
    return bringIntoViewRequester(requester).background(mainColor().copy(alpha = .22f), RoundedCornerShape(10.dp))
}

@Composable
internal fun SettingsSearch(glass: Boolean, close: () -> Unit, pick: (SettingTarget) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val calls = hasPhoneCalls()
    val items = remember(glass, calls) { settingsIndex(AboutLinks.DONATE.isNotBlank(), ReportSender.available, glass, calls) }
    ArdttBottomSheet(onDismissRequest = close, modifier = Modifier.padding(horizontal = 20.dp).imePadding(),
        maxHeightFraction = .9f, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageHeader("Поиск в настройках", close)
        ArdttTextField(query, { query = it.take(80) }, Modifier.fillMaxWidth().focusRequester(focus),
            placeholder = "Например, батарея", trailingIcon = if (query.isEmpty()) null else ({
                IconButton(onClick = { query = "" }) { Icon(Icons.Rounded.Close, "Очистить поиск") }
            }))
        LaunchedEffect(Unit) { focus.requestFocus() }
        val results = items.filter { it.matches(query) }
        if (results.isEmpty()) Muted("Совпадений нет. Попробуйте другое слово.")
        results.forEach { item -> OpenRow(item.title) { pick(item) } }
    }
}

package com.wdtt.client.ui.home

import android.Manifest.permission as Permission
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.wdtt.client.ui.motion.hapticClick
import com.wdtt.client.ui.motion.Haptic
import com.wdtt.client.ui.motion.LocalAppHaptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.NotificationHelper
import com.wdtt.client.TunnelNotification
import com.wdtt.client.lite.AppUpdate
import com.wdtt.client.lite.BatteryExemption
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.TrustedWifi
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.theme.ArdttSurface

internal enum class AccessState(val label: String) {
    Allowed("Разрешено"), Pending("Не предоставлено"), Denied("Отклонено"),
    Blocked("Запрещено"), Partial("Частичный доступ"), Unavailable("Недоступно"),
}

private const val REQUESTS = "permission_results"

// Android returns false for the rationale both before the first prompt and after a
// permanent refusal. Remember an actual refusal, never infer one from opening a screen.
internal fun recordPermissionResult(context: Context, permission: String, granted: Boolean) {
    context.getSharedPreferences(REQUESTS, Context.MODE_PRIVATE).edit().putBoolean(permission, !granted).apply()
}

internal fun accessState(granted: Boolean, refused: Boolean, canAskAgain: Boolean): AccessState = when {
    granted -> AccessState.Allowed
    canAskAgain -> AccessState.Denied
    refused -> AccessState.Blocked
    else -> AccessState.Pending
}

private fun Context.allowed(permission: String) =
    ContextCompat.checkSelfPermission(this, permission) == PackageManager.PERMISSION_GRANTED

internal fun runtimeAccess(context: Context, permission: String): AccessState {
    val refused = context.getSharedPreferences(REQUESTS, Context.MODE_PRIVATE).getBoolean(permission, false)
    val granted = context.allowed(permission)
    if (granted && refused) recordPermissionResult(context, permission, true)
    return accessState(granted, refused, (context as? Activity)?.shouldShowRequestPermissionRationale(permission) == true)
}

internal fun appAccessIntent(context: Context) =
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))

internal fun openAppAccess(context: Context) {
    runCatching { context.startActivity(appAccessIntent(context)) }.onFailure {
        Toast.makeText(context, "Откройте настройки приложения в Android.", Toast.LENGTH_SHORT).show()
    }
}

internal fun openNotifications(context: Context) {
    runCatching { NotificationHelper.openAppNotificationSettings(context) }.onFailure { openAppAccess(context) }
}

internal const val BATTERY_WHY = "Исключение из экономии заряда помогает сохранить VPN при выключенном экране."
internal const val WIFI_WHY = "Android требует доступ к геолокации, чтобы узнать название сети Wi-Fi и приостановить VPN в доверенной сети. Приложение не определяет ваши координаты."
internal fun wifiLocationAccess(context: Context): AccessState {
    val fine = runtimeAccess(context, Permission.ACCESS_FINE_LOCATION)
    if (fine == AccessState.Allowed || !TrustedWifi.hasLocationPermission(context)) return fine
    return if (Build.VERSION.SDK_INT >= 29) AccessState.Partial else AccessState.Allowed
}

internal const val BACKGROUND_WHY = "Чтобы узнавать доверенную сеть Wi-Fi при закрытом приложении, выберите «Разрешить в любом режиме» в настройках геолокации."

/** Only access the user can manage. Automatic grants and the device location switch are separate. */
internal data class PermissionCount(val allowed: Int, val total: Int) {
    val short get() = "$allowed из $total"
    val label get() = "Разрешено $short"
}

internal fun permissionCount(states: Collection<AccessState>) = PermissionCount(
    states.count { it == AccessState.Allowed }, states.count { it != AccessState.Unavailable },
)

private enum class Access { Vpn, Notifications, Live, Battery, Phone, Location, Background, Install }

/** One set of capability and API checks for both the summary and the detailed sheet. */
private fun userAccess(context: Context): Map<Access, AccessState> = buildMap {
    fun access(on: Boolean) = if (on) AccessState.Allowed else AccessState.Pending
    val api = Build.VERSION.SDK_INT
    put(Access.Vpn, runCatching { access(VpnService.prepare(context) == null) }.getOrDefault(AccessState.Unavailable))
    val notify = when {
        api >= 33 && !NotificationHelper.hasPostNotificationsPermission(context) ->
            runtimeAccess(context, Permission.POST_NOTIFICATIONS)
        NotificationHelper.areNotificationsEnabled(context) -> AccessState.Allowed
        else -> AccessState.Blocked
    }
    put(Access.Notifications, notify)
    TunnelNotification.promotionAllowed(context)?.let { enabled ->
        put(Access.Live, if (enabled) access(notify == AccessState.Allowed) else AccessState.Blocked)
    }
    put(Access.Battery, access(BatteryExemption.exempt(context)))
    if (com.wdtt.client.supportsPhoneCalls(context)) put(Access.Phone, runtimeAccess(context, Permission.READ_PHONE_STATE))
    put(Access.Location, wifiLocationAccess(context))
    if (api >= 29) put(Access.Background, runtimeAccess(context, Permission.ACCESS_BACKGROUND_LOCATION))
    put(Access.Install, runCatching { access(AppUpdate.canInstall(context)) }.getOrDefault(AccessState.Unavailable))
}

@Composable
internal fun PermissionsRow(covered: Boolean, open: () -> Unit) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val visible = !covered && com.wdtt.client.ui.motion.LocalScreenShown.current
    // The settings tab can stay composed off screen. Never poll or query Android on a hidden tab.
    val count by produceState<PermissionCount?>(null, context, lifecycle, visible) {
        if (visible) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            value = withContext(Dispatchers.IO) { permissionCount(userAccess(context).values) }
        }
    }
    val compact = androidx.compose.ui.platform.LocalConfiguration.current.run { screenWidthDp / fontScale < 340 }
    OpenRow(permissionsTarget.title, if (compact) count?.short else count?.label, onClick = open)
}

@Composable
internal fun PermissionsSheet(lite: LiteSettings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    var guide by rememberSaveable { mutableStateOf<AccessGuide?>(null) }
    var explainBattery by rememberSaveable { mutableStateOf(false) }
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    val precise by lite.preciseCallDetection.collectAsStateWithLifecycle(false)
    val calls = rememberEnablePreciseCalls(lite) { refresh++ }
    val vpn = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { refresh++ }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        result.forEach { (key, granted) -> recordPermissionResult(context, key, granted) }
        refresh++
    }
    val api = Build.VERSION.SDK_INT
    val items = remember(context, refresh, precise) {
        val states = userAccess(context)
        val granted = AccessState.Allowed
        val blocked = AccessState.Blocked
        val appSettings = { openAppAccess(context) }
        val settings: (String) -> Unit = { action -> context.startActivity(Intent(action)) }
        buildList {
            fun entry(title: String, info: String, state: AccessState, control: PermissionControl? = null,
                      click: (() -> Unit)? = null) {
                add(PermissionEntry(title, info, state, control, click))
            }
            entry("VPN", "Нужен для создания туннеля. Выдача разрешения здесь не запускает подключение.",
                states.getValue(Access.Vpn)) {
                val intent = VpnService.prepare(context)
                if (intent != null) vpn.launch(intent) else settings(Settings.ACTION_VPN_SETTINGS)
            }
            val notify = states.getValue(Access.Notifications)
            entry("Уведомления", "Состояние VPN, ответы на отчёты и напоминания о подписке.", notify, PermissionControl.Notification) {
                if (api >= 33 && notify != granted && notify != blocked) request.launch(arrayOf(Permission.POST_NOTIFICATIONS))
                else if (notify == granted) openNotifications(context) else guide = AccessGuide.Notifications
            }
            states[Access.Live]?.let { live ->
                entry("Обновления в реальном времени", "Показывают ход подключения в строке состояния.",
                    live) {
                    when {
                        notify != granted -> guide = AccessGuide.Notifications
                        live == blocked -> guide = AccessGuide.Live
                        else -> openNotifications(context)
                    }
                }
            }
            val battery = states.getValue(Access.Battery) == granted
            entry(BackgroundWorkText.TITLE, if (battery) BackgroundWorkText.ON else BackgroundWorkText.OFF, states.getValue(Access.Battery)) {
                if (!battery) explainBattery = true
                else if (!BatteryExemption.openList(context)) appSettings()
            }
            states[Access.Phone]?.let { phone ->
                entry("Телефон", "Для проверки связи после звонка. Без доступа к номерам, журналу звонков и микрофону.",
                    phone, PermissionControl.Phone) {
                    if (phone == granted) appSettings() else calls()
                }
            }
            val location = states.getValue(Access.Location)
            val foreground = location == granted
            val inSettings = location == blocked || location == AccessState.Partial
            val why = if (location == AccessState.Partial) "Чтобы узнать имя сети Wi-Fi, Android требует точную геолокацию. Приложение не определяет ваши координаты." else WIFI_WHY
            entry("Геолокация для Wi-Fi", why, location) {
                when {
                    foreground -> appSettings()
                    inSettings -> guide = AccessGuide.Location
                    else -> request.launch(arrayOf(Permission.ACCESS_COARSE_LOCATION, Permission.ACCESS_FINE_LOCATION))
                }
            }
            if (foreground && TrustedWifi.accessProblem(context, false) == TrustedWifi.AccessProblem.LocationOff) {
                entry("Геолокация устройства", "Android скрывает имя сети, пока геолокация выключена.", AccessState.Pending) {
                    guide = AccessGuide.DeviceLocation
                }
            }
            states[Access.Background]?.let { background ->
                entry("Геолокация в фоне", if (foreground) BACKGROUND_WHY else "Сначала разрешите геолокацию для Wi-Fi. Фоновый доступ нужен для паузы VPN при закрытом приложении.",
                    background) {
                    when {
                        !foreground && !inSettings -> request.launch(arrayOf(Permission.ACCESS_COARSE_LOCATION, Permission.ACCESS_FINE_LOCATION))
                        !foreground -> guide = AccessGuide.Location
                        api == 29 && background != blocked && background != granted -> request.launch(arrayOf(Permission.ACCESS_BACKGROUND_LOCATION))
                        background != granted -> guide = AccessGuide.Background
                        else -> appSettings()
                    }
                }
            }
            val install = states.getValue(Access.Install)
            entry("Установка обновлений", "Нужна для установки APK, загруженного через приложение.",
                install) {
                if (install == granted) AppUpdate.openInstallPermission(context) else guide = AccessGuide.Install
            }
        }
    }
    ArdttBottomSheet(onDismissRequest = onDismiss, modifier = Modifier.padding(horizontal = 16.dp),
        maxHeightFraction = .94f, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        PageHeader(permissionsTarget.title, onDismiss)
        Muted("Для подключения нужен VPN. Остальные разрешения зависят от того, какими функциями вы пользуетесь.")
        items.forEach { PermissionRow(it, lite) }
        PartTitle("Системные разрешения")
        Muted("Эти разрешения Android выдаёт при установке приложения.")
        automatic.forEach { (title, info, permissions) ->
            val state = if (permissions.all { context.allowed(it) }) AccessState.Allowed else AccessState.Unavailable
            PermissionRow(PermissionEntry(title, info, state), lite)
        }
    }
    if (explainBattery) PermissionExplanation(BackgroundWorkText.TITLE, BATTERY_WHY, { explainBattery = false }) {
        if (!BatteryExemption.ask(context)) guide = AccessGuide.Battery
    }
    guide?.let { target -> SettingsGuide(target, { guide = null }) { target.open(context) } }
}

private enum class PermissionControl { Phone, Notification }
private data class PermissionEntry(
    val title: String,
    val info: String,
    val state: AccessState,
    val control: PermissionControl? = null,
    val click: (() -> Unit)? = null,
)

private val automatic = buildList {
    add(Triple("Сеть и Wi-Fi", "Доступ в интернет, проверка состояния сети и переключение между сетями.",
        listOf(Permission.INTERNET, Permission.ACCESS_NETWORK_STATE, Permission.CHANGE_NETWORK_STATE, Permission.ACCESS_WIFI_STATE)))
    add(Triple("Служба VPN", "Поддерживает туннель при свёрнутом приложении и удерживает процессор активным во время работы.",
        buildList {
            add(Permission.WAKE_LOCK)
            if (Build.VERSION.SDK_INT >= 28) add(Permission.FOREGROUND_SERVICE)
            if (Build.VERSION.SDK_INT >= 34) add(Permission.FOREGROUND_SERVICE_SPECIAL_USE)
        }))
    add(Triple("Включение устройства", "Позволяет выполнить автоподключение после загрузки Android.", listOf(Permission.RECEIVE_BOOT_COMPLETED)))
    if (Build.VERSION.SDK_INT >= 30) add(Triple("Список приложений", "Для выбора приложений в разделе «Обход».", listOf(Permission.QUERY_ALL_PACKAGES)))
    add(Triple("Вибрация", "Для отклика на нажатия и изменение состояния VPN.", listOf(Permission.VIBRATE)))
}

@Composable
internal fun AccessState.indicator(): Pair<androidx.compose.ui.graphics.vector.ImageVector, Color> {
    val (icon, tint) = when (this) {
        AccessState.Allowed -> Icons.Rounded.CheckCircle to Color(0xFF26B774)
        AccessState.Pending -> Icons.Rounded.Schedule to Color(0xFFF5A623)
        AccessState.Partial -> Icons.Rounded.Info to Color(0xFFF5A623)
        AccessState.Denied -> Icons.Rounded.Cancel to Color(0xFFE26732)
        AccessState.Blocked -> Icons.Rounded.Block to Color(0xFFEA5252)
        AccessState.Unavailable -> Icons.Rounded.Info to MaterialTheme.colorScheme.outline
    }
    return icon to ArdttSurface.readable(tint, MaterialTheme.colorScheme.surface)
}

@Composable
private fun PermissionRow(item: PermissionEntry, lite: LiteSettings) {
    val context = LocalContext.current
    val (icon, color) = item.state.indicator()
    val haptics = LocalAppHaptics.current
    val action = item.click
    Column(Modifier.plate().settingTarget(item.title)) {
        Row(Modifier.fillMaxWidth().then(if (action == null) Modifier else Modifier.clickable(role = Role.Button) {
            haptics.perform(Haptic.Click)
            runCatching { action() }.onFailure { openAppAccess(context) }
        }).padding(14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(24.dp), tint = color)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(item.title, style = MaterialTheme.typography.titleSmall)
                Text(item.state.label, style = MaterialTheme.typography.labelMedium, color = color)
                Muted(item.info)
            }
            if (action != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        item.control?.let { control ->
            Column(Modifier.padding(horizontal = 14.dp).padding(bottom = 12.dp)) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = .18f))
                when (control) {
                    PermissionControl.Notification -> TunnelNotificationSetting(lite)
                    PermissionControl.Phone -> CallRecoverySetting(lite)
                }
            }
        }
    }
}

@Composable
internal fun PermissionExplanation(title: String, why: String, dismiss: () -> Unit, proceed: () -> Unit) {
    com.wdtt.client.ui.components.surface.ArdttConfirmDialog(
        title = title, body = why, confirmText = "Продолжить", dismissText = "Не сейчас",
        destructive = false, onDismiss = dismiss, onConfirm = hapticClick { dismiss(); proceed() },
    )
}

/** Keep the user's preference if Android temporarily disables notifications. */
@Composable
internal fun NotificationSwitch(
    title: String,
    enabled: Boolean,
    why: String,
    onHint: String? = null,
    offHint: String? = null,
    save: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    var allowed by remember { mutableStateOf(NotificationHelper.areNotificationsEnabled(context)) }
    var explain by rememberSaveable { mutableStateOf(false) }
    var settingsOpened by rememberSaveable { mutableStateOf(false) }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        recordPermissionResult(context, Permission.POST_NOTIFICATIONS, granted)
        allowed = NotificationHelper.areNotificationsEnabled(context)
        if (allowed) save(true)
    }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        allowed = NotificationHelper.areNotificationsEnabled(context)
        if (settingsOpened && allowed) save(true)
        settingsOpened = false
    }
    if (explain) {
        if (Build.VERSION.SDK_INT >= 33 && !NotificationHelper.hasPostNotificationsPermission(context) &&
            runtimeAccess(context, Permission.POST_NOTIFICATIONS) != AccessState.Blocked
        ) {
            PermissionExplanation("Доступ к уведомлениям", why, { explain = false }) {
                request.launch(Permission.POST_NOTIFICATIONS)
            }
        } else {
            SettingsGuide(AccessGuide.Notifications, { explain = false }) {
                settingsOpened = true
                openNotifications(context)
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SwitchLine(title, enabled && allowed) { on ->
            if (on && !allowed) explain = true else save(on)
        }
        if (allowed) (if (enabled) onHint else offHint)?.let { Hint(it) }
    }
}

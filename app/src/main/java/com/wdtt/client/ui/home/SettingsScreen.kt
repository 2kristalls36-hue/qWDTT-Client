package com.wdtt.client.ui.home

import com.wdtt.client.ui.festive.frost
import com.wdtt.client.ui.festive.snowCap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.wdtt.client.ui.theme.liteCard
import kotlin.math.roundToInt
import com.wdtt.client.ui.components.layout.ArdttBottomChrome
import com.wdtt.client.ui.components.layout.ArdttPageHeader
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import com.wdtt.client.lite.AppUpdate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.SettingsStore
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.control.ArdttButtonVariant
import com.wdtt.client.ui.components.control.ArdttChoice
import com.wdtt.client.ui.components.control.FitText
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import com.wdtt.client.ui.components.control.liteSwitchOnColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.LayoutDirection
import com.wdtt.client.ui.components.surface.GlassBackdrop
import com.wdtt.client.ui.components.surface.glassBackdropSource
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.selection.selectableGroup
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen() {
    var logsOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    val lite = remember { LiteSettings(context) }
    val settings = remember { SettingsStore(context) }
    val theme by settings.themeMode.collectAsStateWithLifecycle("system")
    val onBoot by lite.connectOnBoot.collectAsStateWithLifecycle(false)

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // From the update notification: down to «Обновления», near the end of the list.
    val openUpdates by com.wdtt.client.MainActivity.pendingUpdates
    LaunchedEffect(openUpdates) {
        if (!openUpdates) return@LaunchedEffect
        kotlinx.coroutines.delay(350)
        val last = listState.layoutInfo.totalItemsCount - 1
        if (last >= 0) listState.animateScrollToItem(last)
        com.wdtt.client.MainActivity.pendingUpdates.value = false
    }
    com.wdtt.client.ui.motion.FrameMeter(listState, "Настройки")
    com.wdtt.client.ui.components.layout.GlassHeaderPage(
        title = "Настройки",
        listState = listState,
        backdrop = com.wdtt.client.ui.components.surface.rememberScreenGlass(),
    ) { top ->
        androidx.compose.foundation.lazy.LazyColumn(
            state = listState,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                top = top + 4.dp, bottom = ArdttBottomChrome.navigationReserve() + 16.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            item {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    // The way of connecting (VK Teams by default), then the VK account: the way
                    // itself, the way on when VK Teams is unavailable, or call links made by it.
                    var vkSignedIn by com.wdtt.client.ui.profiles.rememberVkSignedIn()
                    var vkBusy by remember { mutableStateOf(false) }
                    var confirmSignOut by remember { mutableStateOf(false) }
                    var vkNote by remember { mutableStateOf<String?>(null) }
                    val method by lite.connectMethod.collectAsStateWithLifecycle(com.wdtt.client.lite.ConnectMethod.Default)
                    val linkMode = method == com.wdtt.client.lite.ConnectMethod.CallLink
                    val tunnelRunning by com.wdtt.client.TunnelManager.running.collectAsStateWithLifecycle()
                    val tunnelConnecting by com.wdtt.client.TunnelManager.isConnecting.collectAsStateWithLifecycle()
                    val methodLocked = tunnelRunning || tunnelConnecting
                    Section(com.wdtt.client.ui.profiles.VkAccountText.METHOD_TITLE) {
                        SettingsChoices(
                            choices = com.wdtt.client.lite.ConnectMethod.entries.map { ArdttChoice(it, it.title) },
                            selected = method,
                            onSelect = { picked -> scope.launch { lite.saveConnectMethod(picked); vkNote = null } },
                            enabled = !methodLocked,
                        )
                        Hint(com.wdtt.client.ui.profiles.VkAccountText.methodHint(method))
                        if (methodLocked) Hint(com.wdtt.client.ui.profiles.VkAccountText.METHOD_LOCKED)
                        Text(
                            com.wdtt.client.ui.profiles.VkAccountText.ACCOUNT_TITLE,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        // Which account: asked each time the settings come into view signed in
                        // (the screen is made once, at the start, often before the network is
                        // back), forgotten with the session.
                        val vkProfile by lite.vkProfile.collectAsStateWithLifecycle(null)
                        var vkProfileAsking by remember { mutableStateOf(false) }
                        var vkProfileFailed by remember { mutableStateOf(false) }
                        val settingsShown = com.wdtt.client.ui.motion.LocalScreenShown.current
                        LaunchedEffect(vkSignedIn, settingsShown) {
                            if (!vkSignedIn) { vkProfileFailed = false; lite.saveVkProfile(null); return@LaunchedEffect }
                            if (!settingsShown) return@LaunchedEffect
                            vkProfileFailed = false
                            vkProfileAsking = true
                            val asked = com.wdtt.client.VkAccountProfile.fetch(context)
                            if (asked != null) {
                                // The photo is saved first, so the row shows it with the name.
                                val had = lite.vkProfile.first()?.photo.orEmpty()
                                lite.saveVkProfile(asked.copy(photo = com.wdtt.client.VkAvatar.sync(context, asked.photo, had)))
                            } else vkProfileFailed = true
                            vkProfileAsking = false
                        }
                        if (vkSignedIn) {
                            // The last known account stays when VK does not answer; with none
                            // known yet, the answer is said plainly.
                            val shown = vkProfile
                            when {
                                shown != null -> com.wdtt.client.ui.profiles.VkAccountRow(shown, Modifier.padding(vertical = 2.dp))
                                vkProfileAsking -> Hint(com.wdtt.client.ui.profiles.VkAccountText.PROFILE_LOADING)
                                vkProfileFailed -> Hint(com.wdtt.client.ui.profiles.VkAccountText.PROFILE_UNKNOWN)
                            }
                        }
                        Hint(com.wdtt.client.ui.profiles.VkAccountText.status(vkSignedIn, method))
                        vkNote?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        ArdttButton(
                            text = if (vkSignedIn) com.wdtt.client.ui.profiles.VkAccountText.SIGN_OUT else com.wdtt.client.ui.profiles.VkAccountText.SIGN_IN,
                            variant = if (vkSignedIn) ArdttButtonVariant.Outlined else ArdttButtonVariant.Primary,
                            busy = vkBusy,
                            enabled = !vkBusy,
                            onClick = {
                                if (vkSignedIn) { confirmSignOut = true; return@ArdttButton }
                                scope.launch {
                                    vkBusy = true
                                    val activity = context as? android.app.Activity
                                    val r = com.wdtt.client.vkauth.VkLoginActivity.login(activity ?: context)
                                    vkSignedIn = com.wdtt.client.vkauth.VkSession.hasSessionCookie()
                                    if (r.isFailure || !vkSignedIn) {
                                        // Drop a half-made session so the button stays «Войти».
                                        com.wdtt.client.vkauth.VkSession.clear()
                                        vkSignedIn = false
                                        vkNote = com.wdtt.client.ui.profiles.VkAccountText.LOGIN_CANCELLED
                                        haptics.perform(com.wdtt.client.ui.motion.Haptic.Reject)
                                    } else if (method == com.wdtt.client.lite.ConnectMethod.Teams) {
                                        // VK Teams needs nothing from the account until it is unavailable.
                                        vkNote = null
                                        haptics.perform(com.wdtt.client.ui.motion.Haptic.Confirm)
                                    } else if (!linkMode) {
                                        // Right after sign-in the account's calls for the power level are prepared.
                                        vkNote = com.wdtt.client.ui.profiles.VkAccountText.PREPARING
                                        val level = lite.powerLevel.first()
                                        val made = com.wdtt.client.lite.AccountCalls.ensure(context, level.calls)
                                        vkNote = made.fold({ com.wdtt.client.ui.profiles.VkAccountText.READY }, { com.wdtt.client.ui.profiles.VkAccountText.notPrepared(it) })
                                        haptics.perform(if (made.isSuccess) com.wdtt.client.ui.motion.Haptic.Confirm else com.wdtt.client.ui.motion.Haptic.Reject)
                                    } else {
                                        // With a call link: a link is created and saved as the default.
                                        vkNote = com.wdtt.client.ui.profiles.VkAccountText.CREATING
                                        val made = com.wdtt.client.lite.TunnelActions.createDefaultCallLink(context)
                                        vkNote = made.fold({ com.wdtt.client.ui.profiles.VkAccountText.CREATED }, { com.wdtt.client.ui.profiles.VkAccountText.notCreated(it) })
                                        haptics.perform(if (made.isSuccess) com.wdtt.client.ui.motion.Haptic.Confirm else com.wdtt.client.ui.motion.Haptic.Reject)
                                    }
                                    vkBusy = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )

                        // Connecting with a call link and no account (VK closed anonymous
                        // joining): its link settings show with it.
                        androidx.compose.animation.AnimatedVisibility(
                            visible = linkMode,
                            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
                            exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically(),
                        ) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        // Default call link: used by profiles without their own link.
                        val defaultLink by settings.globalVkHashes.collectAsStateWithLifecycle("")
                        var linkDraft by remember(defaultLink) { mutableStateOf(defaultLink) }
                        Text(
                            com.wdtt.client.ui.profiles.VkAccountText.DEFAULT_TITLE,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        Hint(com.wdtt.client.ui.profiles.VkAccountText.DEFAULT_HINT)
                        com.wdtt.client.ui.components.control.ArdttTextField(
                            value = linkDraft,
                            onValueChange = { linkDraft = it },
                            placeholder = "https://vk.com/call/join/…",
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (linkDraft.trim() != defaultLink.trim()) {
                            ArdttButton(
                                text = "Сохранить",
                                onClick = {
                                    scope.launch {
                                        com.wdtt.client.lite.TunnelActions.saveDefaultCallLink(context, linkDraft)
                                        vkNote = null
                                        haptics.perform(com.wdtt.client.ui.motion.Haptic.Confirm)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (vkSignedIn) {
                            var creating by remember { mutableStateOf(false) }
                            ArdttButton(
                                text = if (defaultLink.isBlank()) com.wdtt.client.ui.profiles.VkAccountText.CREATE_LINK else com.wdtt.client.ui.profiles.VkAccountText.CREATE_NEW_LINK,
                                variant = ArdttButtonVariant.Outlined,
                                busy = creating,
                                enabled = !creating && !vkBusy,
                                onClick = {
                                    scope.launch {
                                        creating = true
                                        vkNote = com.wdtt.client.ui.profiles.VkAccountText.CREATING
                                        val made = com.wdtt.client.lite.TunnelActions.createDefaultCallLink(context)
                                        vkNote = made.fold({ com.wdtt.client.ui.profiles.VkAccountText.CREATED }, { com.wdtt.client.ui.profiles.VkAccountText.notCreated(it) })
                                        haptics.perform(if (made.isSuccess) com.wdtt.client.ui.motion.Haptic.Confirm else com.wdtt.client.ui.motion.Haptic.Reject)
                                        creating = false
                                    }
                                },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            // A dead link replaced by a new call (TunnelManager.recreateCallLinkOrStop).
                            val recreate by lite.recreateCallLink.collectAsStateWithLifecycle(true)
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SwitchLine(com.wdtt.client.ui.profiles.VkAccountText.RECREATE_TITLE, recreate) { scope.launch { lite.saveRecreateCallLink(it) } }
                                Hint(if (recreate) com.wdtt.client.ui.profiles.VkAccountText.RECREATE_ON else com.wdtt.client.ui.profiles.VkAccountText.RECREATE_OFF)
                            }
                        }
                        }
                        }
                    }
                    if (confirmSignOut) {
                        com.wdtt.client.ui.components.surface.ArdttDialog(
                            title = com.wdtt.client.ui.profiles.VkAccountText.SIGN_OUT_TITLE,
                            onDismissRequest = { confirmSignOut = false },
                            confirmAction = com.wdtt.client.ui.components.surface.ArdttDialogAction("Выйти", destructive = true, onClick = {
                                scope.launch {
                                    com.wdtt.client.vkauth.VkSession.clear()
                                    // The calls and the name belong to the account signed out of.
                                    lite.saveAccountCalls(emptyList())
                                    lite.saveVkProfile(null)
                                    vkSignedIn = false
                                    vkNote = null
                                    confirmSignOut = false
                                }
                            }),
                            dismissAction = com.wdtt.client.ui.components.surface.ArdttDialogAction("Отмена", onClick = { confirmSignOut = false }),
                        ) {
                            Text(com.wdtt.client.ui.profiles.VkAccountText.SIGN_OUT_BODY, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            }
            item {
                Box(Modifier.padding(horizontal = 16.dp)) {
                Section("Подключение") {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        SwitchLine("Подключаться при включении устройства", onBoot) { scope.launch { lite.saveConnectOnBoot(it) } }
                        Hint(
                            if (onBoot) "Приложение подключится к активному профилю после включения устройства."
                            else "Приложение не будет подключаться автоматически."
                        )
                    }
                    TunnelNotificationSetting(lite)
                    BackgroundWorkSetting()
                    TrustedWifiSettings(lite)
                }
                }
            }
            item {
                Box(Modifier.padding(horizontal = 16.dp)) {
                    val vibration by lite.haptics.collectAsStateWithLifecycle(true)
                    Section("Интерфейс") {
                        Text("Тема", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                        SettingsChoices(
                            choices = listOf(
                                ArdttChoice("system", "Системная"),
                                ArdttChoice("light", "Светлая"),
                                ArdttChoice("dark", "Тёмная"),
                            ),
                            selected = theme,
                            onSelect = { scope.launch { settings.saveThemeMode(it) } },
                        )
                        val simple by lite.simpleMode.collectAsStateWithLifecycle(false)
                        val glassSupported = com.wdtt.client.ui.components.surface.LiquidGlass.supported
                        val glassOn = !simple && glassSupported
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SwitchLine(SimpleModeText.TITLE, simple || !glassSupported, enabled = glassSupported) {
                                scope.launch { lite.saveSimpleMode(it) }
                            }
                            Hint(SimpleModeText.hint(simple, glassSupported, com.wdtt.client.ui.components.surface.LiquidGlass.refracts))
                            androidx.compose.animation.AnimatedVisibility(
                                visible = glassOn,
                                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.expandVertically(),
                                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.shrinkVertically(),
                            ) {
                                val saved by lite.glassTransparency.collectAsStateWithLifecycle(LiteSettings.DEFAULT_GLASS_TRANSPARENCY)
                                var value by remember { mutableStateOf<Float?>(null) }
                                Column {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text("Прозрачность", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                                        Text(
                                            "${((value ?: saved) * 100).roundToInt()}%",
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    // Applies live while dragging: the tab bar below changes at once.
                                    TransparencySlider(
                                        value = value ?: saved,
                                        onValueChange = { v -> value = v; scope.launch { lite.saveGlassTransparency(v) } },
                                        onValueChangeFinished = { value = null },
                                    )
                                }
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            SwitchLine("Вибрация", vibration) { scope.launch { lite.saveHaptics(it) } }
                            Hint(
                                if (vibration) "Приложение подтверждает нажатия, переключения и результаты действий вибрацией."
                                else "Приложение не использует вибрацию."
                            )
                        }
                    }
                }
            }
            item {
                Box(Modifier.padding(horizontal = 16.dp)) {
                UpdateSection()
                }
            }
            // Voluntary support: a quiet section at the end, nothing asks for it elsewhere.
            if (AboutLinks.DONATE.isNotBlank()) {
                item {
                    Box(Modifier.padding(horizontal = 16.dp)) {
                        SupportCard(Modifier.fillMaxWidth())
                    }
                }
            }
            item {
                Box(Modifier.padding(horizontal = 16.dp)) {
                ArdttButton(
                    text = "Журнал подключения",
                    variant = ArdttButtonVariant.Tonal,
                    onClick = { logsOpen = true },
                    modifier = Modifier.fillMaxWidth(),
                )
                }
            }
        }
    }
    if (logsOpen) LogsSheet(onDismiss = { logsOpen = false })
}

/** The switch «Сообщать о новых версиях» and what it means. */
/** «Уведомление о подключении»: the connection's notification in the shade, or only the silent entry. */
internal object TunnelNotificationText {
    const val TITLE = "Уведомление о подключении"
    const val ON = "Приложение показывает состояние подключения в шторке уведомлений."
    const val OFF = "Приложение не показывает состояние подключения.\nПока подключение работает, система оставляет беззвучную служебную запись."
}

@Composable
private fun TunnelNotificationSetting(lite: LiteSettings) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val shown by lite.tunnelNotification.collectAsStateWithLifecycle(true)
    // Android 13 and newer show nothing without the permission to notify: asked when it is
    // switched on without it.
    val permission = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) {}
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SwitchLine(TunnelNotificationText.TITLE, shown) { on ->
            scope.launch { lite.saveTunnelNotification(on) }
            if (on && android.os.Build.VERSION.SDK_INT >= 33 && !com.wdtt.client.NotificationHelper.hasPostNotificationsPermission(context)) {
                permission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        Hint(if (shown) TunnelNotificationText.ON else TunnelNotificationText.OFF)
    }
}

internal object SimpleModeText {
    const val TITLE = "Упрощённый режим"
    const val GLASS = "Панель вкладок отображается в виде стекла и парит над экраном."
    const val GLASS_SIMPLIFIED = "Панель вкладок отображается в виде стекла и парит над экраном.\nНа этом устройстве стекло отображается в упрощённом виде."
    const val SIMPLE = "Панель вкладок отображается у края экрана без эффекта стекла, вкладки переключаются без анимации."
    const val UNSUPPORTED = "Эффект стекла доступен на Android 13 и новее."

    fun hint(simple: Boolean, supported: Boolean, refracts: Boolean): String = when {
        !supported -> UNSUPPORTED
        simple -> SIMPLE
        !refracts -> GLASS_SIMPLIFIED
        else -> GLASS
    }
}

internal object BackgroundWorkText {
    const val TITLE = "Работа в фоне"
    const val ON = "Система не ограничивает работу приложения в фоне."
    const val OFF = "Система может останавливать подключение в фоне для экономии заряда."
}

@Composable
private fun BackgroundWorkSetting() {
    val context = LocalContext.current
    var exempt by remember { mutableStateOf(com.wdtt.client.lite.BatteryExemption.exempt(context)) }
    // The answer is given in a system window: read again whenever the app comes back.
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        exempt = com.wdtt.client.lite.BatteryExemption.exempt(context)
        onPauseOrDispose { }
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SwitchLine(BackgroundWorkText.TITLE, exempt) { on ->
            // Only the system changes it: the dialog to allow, its list to take it back.
            if (on) com.wdtt.client.lite.BatteryExemption.ask(context)
            else com.wdtt.client.lite.BatteryExemption.openList(context)
        }
        Hint(if (exempt) BackgroundWorkText.ON else BackgroundWorkText.OFF)
    }
}

internal object UpdateNoticeText {
    const val ON = "Приложение сообщит о выходе новой версии уведомлением."
    const val OFF = "Приложение не будет сообщать о новых версиях."
}

/** How old an update check may be when the settings come into view again. */
private const val UPDATE_RECHECK_MS = 15 * 60_000L

/** Version, check for a newer GitHub release, download with progress, install. */
@Composable
private fun UpdateSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    val installed = remember { AppUpdate.installedVersion(context) }
    var check by remember { mutableStateOf<AppUpdate.Check?>(null) }
    var checking by remember { mutableStateOf(false) }
    // The download lives in UpdateDownload: it goes on when another tab is opened or the
    // app is put away, and the screen shows where it is when it comes back.
    val download by com.wdtt.client.lite.UpdateDownload.state.collectAsStateWithLifecycle()
    val progress = (download as? com.wdtt.client.lite.UpdateDownload.State.Running)?.fraction
    val error = (download as? com.wdtt.client.lite.UpdateDownload.State.Failed)?.message
    val downloaded = download as? com.wdtt.client.lite.UpdateDownload.State.Done
    var needsPermission by remember { mutableStateOf(false) }
    // Finished while this screen was in view: the installer opens, as in 1.2. Finished
    // elsewhere (another tab, the app put away): the button «Установить» waits for a tap.
    // The settings stay composed on other tabs, so «in view» is asked, not assumed.
    val shown = com.wdtt.client.ui.motion.LocalScreenShown.current
    var watchedRunning by remember { mutableStateOf(false) }
    LaunchedEffect(download, shown) {
        val d = download
        if (!shown) {
            watchedRunning = false
            return@LaunchedEffect
        }
        if (d is com.wdtt.client.lite.UpdateDownload.State.Running) watchedRunning = true
        if (d is com.wdtt.client.lite.UpdateDownload.State.Done && watchedRunning) {
            watchedRunning = false
            runCatching { AppUpdate.install(context, d.file) }
        }
    }
    // A vibration when the result comes while the screen is in view, not each time it is opened.
    val shownNow by androidx.compose.runtime.rememberUpdatedState(shown)
    var lastDownload by remember { mutableStateOf(download) }
    LaunchedEffect(download) {
        if (shownNow && lastDownload is com.wdtt.client.lite.UpdateDownload.State.Running) when (download) {
            is com.wdtt.client.lite.UpdateDownload.State.Done -> haptics.perform(com.wdtt.client.ui.motion.Haptic.Confirm)
            is com.wdtt.client.lite.UpdateDownload.State.Failed -> haptics.perform(com.wdtt.client.ui.motion.Haptic.Reject)
            else -> Unit
        }
        lastDownload = download
    }

    var checkedAt by remember { androidx.compose.runtime.mutableLongStateOf(0L) }
    fun runCheck() {
        if (checking) return
        checking = true
        com.wdtt.client.lite.UpdateDownload.acknowledge()
        scope.launch {
            check = AppUpdate.check(context)
            checkedAt = android.os.SystemClock.elapsedRealtime()
            checking = false
        }
    }
    // Checked when the settings come into view: the first time, after a failed check, and
    // again when the last answer is old (the screen is kept, so its answer is still shown).
    LaunchedEffect(shown) {
        val stale = check == null || check == AppUpdate.Check.Failed ||
            android.os.SystemClock.elapsedRealtime() - checkedAt > UPDATE_RECHECK_MS
        if (shown && stale) runCheck()
    }

    // Coming back from the permission screen: continue only if it was granted.
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, e ->
            if (e == androidx.lifecycle.Lifecycle.Event.ON_RESUME && needsPermission && AppUpdate.canInstall(context)) needsPermission = false
        }
        lifecycle.lifecycle.addObserver(obs)
        onDispose { lifecycle.lifecycle.removeObserver(obs) }
    }

    fun startDownload(release: AppUpdate.Release) {
        if (!AppUpdate.canInstall(context)) {
            needsPermission = true
            return
        }
        com.wdtt.client.lite.UpdateDownload.start(context.applicationContext, release)
    }

    val lite = remember { LiteSettings(context) }
    val notices by lite.updateNotices.collectAsStateWithLifecycle(true)
    Section("Обновления") {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Установлена версия", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
            Text(installed, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
        }
        val c = check
        val status = when {
            checking -> "Проверка обновлений…"
            c is AppUpdate.Check.Available -> "Доступна версия ${c.release.version}."
            c is AppUpdate.Check.UpToDate -> "Установлена последняя версия."
            c is AppUpdate.Check.Failed -> "Не удалось проверить обновления."
            else -> ""
        }
        if (status.isNotEmpty()) Hint(status)
        val brief = if (c is AppUpdate.Check.Available) com.wdtt.client.lite.ReleaseNotes.brief(c.release.notes) else emptyList()
        if (brief.isNotEmpty()) {
            Text(
                brief.joinToString("\n"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        progress?.let {
            androidx.compose.material3.LinearProgressIndicator(
                progress = { it },
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(6.dp)),
            )
        }
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = ToneColors.Critical) }
        if (needsPermission) {
            Hint("Для установки обновления требуется разрешение на установку приложений.")
            ArdttButton(
                text = "Открыть разрешение",
                variant = ArdttButtonVariant.Outlined,
                onClick = { AppUpdate.openInstallPermission(context) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (progress != null) Hint("Приложение продолжит загрузку при переходе на другую вкладку.")
        when {
            // Downloaded while the app was away (or the installer was closed): install it.
            c is AppUpdate.Check.Available && downloaded?.version == c.release.version -> ArdttButton(
                text = "Установить",
                onClick = { AppUpdate.install(context, downloaded.file) },
                modifier = Modifier.fillMaxWidth(),
            )
            c is AppUpdate.Check.Available -> ArdttButton(
                text = "Скачать и установить",
                busy = progress != null,
                enabled = progress == null && !needsPermission,
                onClick = { startDownload(c.release) },
                modifier = Modifier.fillMaxWidth(),
            )
            else -> ArdttButton(
                text = "Проверить обновления",
                variant = ArdttButtonVariant.Outlined,
                busy = checking,
                enabled = !checking,
                onClick = { runCheck() },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // The version and its check first, then the setting.
        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            SwitchLine("Сообщать о новых версиях", notices) { on ->
                scope.launch { lite.saveUpdateNotices(on) }
                if (!on) com.wdtt.client.lite.UpdateNoticeWorker.clear(context)
            }
            Hint(if (notices) UpdateNoticeText.ON else UpdateNoticeText.OFF)
        }
    }
}

/** A settings section: a rounded card with its name in small capitals. The support card
 *  is the same section in its own colours ([container], [label]). */
@Composable
internal fun Section(
    title: String,
    modifier: Modifier = Modifier,
    container: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.surfaceVariant,
    label: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.outline,
    /** False: the content places the name itself with [SectionLabel] (the support card). */
    labeled: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .snowCap(com.wdtt.client.ui.components.layout.fitRadius(20.dp), seed = title.length)
            // Frosted over the page; a section of its own colour (the support card) stays as it is.
            .liteCard(
                com.wdtt.client.ui.components.layout.fitShape(20.dp), container,
                glass = if (container == MaterialTheme.colorScheme.surfaceVariant) 1f else 0f,
            )
            .frost(seed = title.length, strength = 0.45f)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        if (labeled) SectionLabel(title, label)
        content()
    }
}

/** The name of a section in small capitals. */
@Composable
internal fun SectionLabel(title: String, color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.outline) {
    Text(
        title.uppercase(),
        style = MaterialTheme.typography.labelMedium.copy(letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold),
        color = color,
    )
}

@Composable
internal fun SwitchLine(title: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(checked, enabled, role = androidx.compose.ui.semantics.Role.Switch) {
                haptics.toggle(it)
                onChange(it)
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.weight(1f),
        )
        com.wdtt.client.ui.components.control.LiteSwitch(checked = checked, enabled = enabled, onCheckedChange = null)
    }
}

@Composable
internal fun Hint(text: String) {
    // The sentence changes with the switch: the old one fades out, the new one fades in.
    AnimatedContent(text, transitionSpec = { fadeIn(tween(300, 120)) togetherWith fadeOut(tween(200)) }, label = "hint") {
        Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun ArdttChoice<*>.symbolModifier(): Modifier =
    spoken?.let { text -> Modifier.clearAndSetSemantics { contentDescription = text } } ?: Modifier

private fun ArdttChoice<*>.symbolStyle(style: androidx.compose.ui.text.TextStyle) =
    if (spoken != null) style.copy(fontSize = style.fontSize * 1.45f, lineHeight = style.lineHeight * 1.1f) else style

private fun DrawScope.drawGroove(onSurface: Color, dark: Boolean) {
    val shade = Color.Black.copy(alpha = if (dark) 0.42f else 0.24f)
    drawRect(Brush.verticalGradient(
        listOf(shade, Color.Transparent), endY = 4.dp.toPx(),
    ))

    val light = Color.White.copy(alpha = if (dark) 0.22f else 0.72f)
    val edge = onSurface.copy(alpha = if (dark) 0.16f else 0.14f)
    val width = 1.5.dp.toPx()
    val inset = width / 2
    drawRoundRect(
        Brush.verticalGradient(listOf(edge, edge, light)),
        Offset(inset, inset), Size(size.width - width, size.height - width),
        CornerRadius(size.height / 2 - inset), style = Stroke(width),
    )
}

@Composable
internal fun <T> SettingsChoices(
    choices: List<ArdttChoice<T>>,
    selected: T,
    onSelect: (T) -> Unit,
    enabled: Boolean = true,
) {
    if (choices.isEmpty()) return
    val count = choices.size
    val group = Modifier.fillMaxWidth().selectableGroup().alpha(if (enabled) 1f else 0.38f)
    val style = MaterialTheme.typography.labelLarge
    if (com.wdtt.client.ui.LocalSimpleMode.current) {
        SingleChoiceSegmentedButtonRow(group) {
            choices.forEachIndexed { i, choice ->
                SegmentedButton(
                    selected = choice.value == selected,
                    onClick = { onSelect(choice.value) },
                    shape = SegmentedButtonDefaults.itemShape(i, count),
                    modifier = Modifier.heightIn(min = 48.dp),
                    enabled = enabled,
                    icon = {},
                ) {
                    // Plain Text: FitText re-measures itself, and the row sizes segments from their content,
                    // so the two could keep resizing each other without ever settling.
                    Text(
                        choice.label, choice.symbolModifier(), style = choice.symbolStyle(style), maxLines = 2,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    )
                }
            }
        }
        return
    }

    val index = choices.indexOfFirst { it.value == selected }.coerceAtLeast(0)
    val current by rememberUpdatedState(index)
    val select by rememberUpdatedState(onSelect)
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    var drag by remember(enabled, choices) { mutableStateOf<Float?>(null) }
    val position by animateFloatAsState(
        drag ?: index.toFloat(),
        if (drag != null) androidx.compose.animation.core.snap() else spring(dampingRatio = 1f),
        label = "choice",
    )
    val lift by animateFloatAsState(
        if (pressed || drag != null) 1f else 0f,
        spring(dampingRatio = 0.62f, stiffness = 420f), label = "choiceLift",
    )
    val layer = rememberGraphicsLayer()
    val backdrop = remember(layer) { GlassBackdrop(layer) }
    val card = com.wdtt.client.ui.theme.liteCardColor()
    val dark = com.wdtt.client.ui.theme.isDarkSurface()
    val onSurface = MaterialTheme.colorScheme.onSurface
    val accent = liteSwitchOnColor()
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == LayoutDirection.Rtl
    BoxWithConstraints(group) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val padding = with(density) { 2 * 3.dp.roundToPx() }
        val available = constraints.maxWidth
        val edges = remember(choices, style, measurer, density, available) {
            val small = style.copy(fontSize = style.fontSize * 0.85f, fontWeight = FontWeight.SemiBold)
            val minimum = with(density) { 48.dp.roundToPx() }
            val whitespace = Regex("\\s+")
            val minima = choices.map { choice ->
                val longest = choice.label.split(whitespace).maxOf {
                    measurer.measure(it, small, softWrap = false).size.width
                }
                maxOf(minimum, longest + padding)
            }
            val total = minima.sum()
            // Round cumulative offsets so the segments fill the track exactly.
            var sum = 0
            buildList<Int> {
                add(0)
                minima.forEachIndexed { i, min ->
                    sum += min
                    add(if (total > available) (sum.toDouble() * available / total).roundToInt()
                        else sum + (available - total) * (i + 1) / count)
                }
            }
        }
        val widths = edges.zipWithNext { left, right -> right - left }
        val gestures = if (!enabled) Modifier else Modifier.pointerInput(choices, rtl, haptics, edges) {
            fun move(x: Float) {
                val logicalX = if (rtl) size.width - x else x
                val i = edges.indexOfLast { it <= logicalX }.coerceIn(0, count - 1)
                // Each boundary is halfway between consecutive animation indices.
                val next = (i + (logicalX - edges[i]) / widths[i].coerceAtLeast(1) - 0.5f)
                    .coerceIn(0f, count - 1f)
                val previous = drag ?: current.toFloat()
                repeat(choiceClicks(previous, next, count)) { feelStop(haptics, 1) }
                drag = next
            }
            try {
                detectHorizontalDragGestures(
                    onDragStart = { move(it.x) },
                    onDragCancel = { drag = null },
                    onDragEnd = {
                        val target = drag?.roundToInt()
                        drag = null
                        if (target != null) select(choices[target].value)
                    },
                ) { change, _ -> move(change.position.x) }
            } finally {
                drag = null
            }
        }

        val pos = (drag ?: position).coerceIn(0f, count - 1f)
        val i = pos.toInt()
        val j = minOf(i + 1, count - 1)
        fun interpolate(values: List<Int>) = with(density) {
            (values[i] + (values[j] - values[i]) * (pos - i)).toDp()
        }
        val slot = interpolate(widths)
        val w = (slot - 3.dp).coerceAtLeast(1.dp) * (1f + 0.12f * lift)
        val start = interpolate(edges) + slot / 2 - w / 2
        val gap = 4.dp
        // Record the groove and prism-coloured labels together, below the lens.
        Box(Modifier.glassBackdropSource(backdrop, card)) {
            Box(Modifier.matchParentSize()
                .padding(vertical = 2.dp).clip(RoundedCornerShape(50)).drawBehind {
                    drawGroove(onSurface, dark)
                })
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min).then(gestures)
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val width = w.roundToPx().toFloat()
                    val offset = start.roundToPx().toFloat()
                    val left = if (rtl) size.width - offset - width else offset
                    val top = gap.roundToPx().toFloat()
                    val bottom = size.height - top
                    val lens = Path().apply {
                        addRoundRect(RoundRect(left, top, left + width, bottom, CornerRadius((bottom - top) / 2)))
                    }
                    clipPath(lens) { drawRect(accent, blendMode = BlendMode.SrcAtop) }
                }) {
                choices.forEachIndexed { i, choice ->
                    val active = choice.value == selected
                    val weight = if (active) FontWeight.SemiBold else FontWeight.Normal
                    Box(
                        Modifier.width(with(density) { widths[i].toDp() }).heightIn(min = 48.dp).fillMaxHeight()
                            .selectable(active, interactions, null, enabled, Role.RadioButton) {
                                if (!active) feelStop(haptics, 1)
                                onSelect(choice.value)
                            }.padding(horizontal = 3.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val minWidth = measurer.measure(
                            choice.label, style.copy(fontSize = style.fontSize * 0.85f, fontWeight = weight),
                            softWrap = false,
                        ).size.width
                        FitText(
                            choice.label, choice.symbolModifier(), style = choice.symbolStyle(style), fontWeight = weight,
                            maxLines = if (minWidth > widths[i] - padding) 2 else 1,
                            color = if (active) MaterialTheme.colorScheme.onSurface
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.matchParentSize()) {
            SliderLens(
                backdrop, maxHeight - gap * 2, lift, 1f, card,
                Modifier.offset(start, gap).size(w, maxHeight - gap * 2),
            )
        }
    }
}

internal fun choiceClicks(from: Float, to: Float, count: Int): Int =
    (0 until count).count { passes(from, to, it.toFloat()) }

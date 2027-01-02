package com.wdtt.client.ui.home

import com.wdtt.client.ui.motion.Haptic
import kotlinx.coroutines.flow.first
import com.wdtt.client.ui.motion.everyWhileVisible
import com.wdtt.client.lite.Whitelists
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.layout.offset
import android.widget.Toast
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import com.wdtt.client.ui.profiles.hasProfileIcon
import com.wdtt.client.ui.profiles.homeTitle
import com.wdtt.client.ui.profiles.iconCaption
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Density
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.runtime.mutableIntStateOf
import com.wdtt.client.ui.theme.liteCard
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.animation.togetherWith
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.foundation.layout.width
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.graphics.lerp
import androidx.compose.material3.Icon
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.Icons
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text as semanticText
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.compose.ui.text.TextStyle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.MainActivity
import com.wdtt.client.ProfilesStore
import com.wdtt.client.SettingsStore
import com.wdtt.client.TunnelManager
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.NoticeHistory
import com.wdtt.client.lite.ConnectionStages
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.lite.SubscriptionText
import com.wdtt.client.lite.SubscriptionTone
import com.wdtt.client.lite.TunnelActions
import com.wdtt.client.ui.components.layout.ArdttBottomChrome
import com.wdtt.client.ui.profiles.ProfileSheet
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

/** The description of the whitelists badge under the profile. */
internal const val WHITELISTS_NOTICE = "Белые списки обнаружены"

internal object ToneColors {
    val Warn = Color(0xFFF59E0B)
    val Critical = Color(0xFFEF4444)
}

@Composable
fun HomeScreen(settingsStore: SettingsStore, onOpenProfiles: () -> Unit, onOpenSettings: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lite = remember { LiteSettings(context) }
    val profilesStore = remember { ProfilesStore(context) }
    DisposableEffect(Unit) {
        onDispose {
            SheetAnchor.bottomPx = null
            SheetAnchor.windowPx = null
            SheetAnchor.powerTopPx = null
        }
    }

    val running by TunnelManager.running.collectAsStateWithLifecycle()
    val connecting by TunnelManager.isConnecting.collectAsStateWithLifecycle()
    val reconnecting by TunnelManager.isReconnecting.collectAsStateWithLifecycle()
    val since by TunnelManager.connectedSinceMs.collectAsStateWithLifecycle()
    val ping by TunnelManager.pingMs.collectAsStateWithLifecycle()
    val downMb by TunnelManager.trafficDownMb.collectAsStateWithLifecycle()
    val upMb by TunnelManager.trafficUpMb.collectAsStateWithLifecycle()
    val downActive by TunnelManager.downActive.collectAsStateWithLifecycle()
    val upActive by TunnelManager.upActive.collectAsStateWithLifecycle()
    val trustedPause by TunnelManager.trustedPause.collectAsStateWithLifecycle()
    val vkWait by TunnelManager.vkWait.collectAsStateWithLifecycle()
    val state = when {
        trustedPause != null -> TunnelUiState.Paused
        connecting || reconnecting -> TunnelUiState.Connecting
        running -> TunnelUiState.On
        else -> TunnelUiState.Off
    }

    // The saved level; until it is read here, as it was read when the app started (the
    // first frame waits for that): the card and the button appear with the right level and
    // colours at once instead of sliding over from the default one.
    val levelRead by lite.powerLevel.collectAsStateWithLifecycle(null)
    val levelLoaded = levelRead ?: com.wdtt.client.lite.StartupSettings.powerLevel
    val level = levelLoaded ?: PowerLevel.Default
    // Slider thumb position, shared by the power card and the connect button.
    val powerPos = remember(levelLoaded != null) { androidx.compose.animation.core.Animatable(level.ordinal / 2f) }
    val profileId by settingsStore.currentProfileId.collectAsStateWithLifecycle("")
    val profiles by profilesStore.profiles.collectAsStateWithLifecycle(emptyList())
    val profile = profiles.firstOrNull { it.id == profileId }
    var statSheet by remember { mutableStateOf<StatKind?>(null) }
    // The statistics are shown while the slider is locked: the colour of the level, not of the thumb.
    val arrowColor = levelColors(level).accent
    statSheet?.let { kind ->
        val snapshot by TunnelManager.sessionStats.collectAsStateWithLifecycle()
        val mobile by TunnelManager.mobile.collectAsStateWithLifecycle()
        val device by profilesStore.deviceTrafficMb.collectAsStateWithLifecycle(null)
        StatSheet(kind, state == TunnelUiState.On || state == TunnelUiState.Paused, snapshot, since, mobile, profile?.trafficMb,
            arrowColor, wall = ::homeTimeMillis, device = device, onDismiss = { statSheet = null })
    }
    val subFlow = remember(profileId) { if (profileId.isBlank()) flowOf(null) else lite.subscription(profileId) }
    val sub by androidx.compose.runtime.key(profileId) { subFlow.collectAsState(null) }
    val subView = SubscriptionText.view(sub, LiteSettings.WARN_DAYS)
    // Not connected and in view: the server's ping measured directly. Whitelists of the
    // mobile network are looked for both before connecting and while connected.
    val screenShown = com.wdtt.client.ui.motion.LocalScreenShown.current
    // Paused on a trusted Wi‑Fi network too: the mobile network is what the device falls back to.
    val noticeState = com.wdtt.client.lite.rememberWhitelists(screenShown && state != TunnelUiState.Connecting)

    var sheetProfileId by remember { mutableStateOf<String?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var aboutOpen by remember { mutableStateOf(false) }
    var guideOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    if (guideOpen) UserGuideSheet(UserGuide.Start) { guideOpen = false }

    // A failed start ends quietly in the engine; show its reason once.
    val fatal by TunnelManager.lastFatalError.collectAsStateWithLifecycle()
    LaunchedEffect(fatal) {
        val reason = fatal ?: return@LaunchedEffect
        Toast.makeText(context, reason, Toast.LENGTH_LONG).show()
        // The binding can be reset right in the profile sheet.
        if (reason.contains("другому устройству")) sheetProfileId = profileId
    }

    // The home screen widget mirrors level, profile and state.
    LaunchedEffect(level, profile?.name, state, ping) { com.wdtt.client.TunnelWidgetProvider.refresh(context) }

    // Real connection stages from the client, for the ring and the line under the button.
    val pipeline by TunnelManager.connectionPipeline.collectAsStateWithLifecycle()
    val stageView = com.wdtt.client.lite.ConnectionStages.view(pipeline)
        // While paused on a trusted network the line names the pause, not the last attempt;
        // while the engine waits out a VK limit, the line says that instead of a stage.
        ?.takeIf { state != TunnelUiState.Paused && !(vkWait && state == TunnelUiState.Connecting) && (state == TunnelUiState.Connecting || it.failed) }

    // Vibration on results: connected, or an attempt that ended without connecting.
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    // The button moves with it, except in the simple mode and without animations.
    val beat = androidx.compose.runtime.rememberCoroutineScope().let { s -> remember { ButtonBeat(s) } }
    val beatMoves = !com.wdtt.client.ui.LocalSimpleMode.current && rememberMotionScale() >= 1f && !com.wdtt.client.ui.motion.powerSaveOn()
    var prevState by remember { mutableStateOf(state) }
    LaunchedEffect(state) {
        // A failed attempt is felt from the button, with its shake (ConnectButton).
        val was = prevState
        prevState = state
        when {
            state == TunnelUiState.On && was != TunnelUiState.On -> beat.play(haptics, Haptic.Connected, beatMoves)
            state == TunnelUiState.Off && was == TunnelUiState.On -> beat.play(haptics, Haptic.Disconnected, beatMoves)
        }
    }
    // While connecting with the screen in front of the user: a soft heartbeat, ten at most.
    val lifecycleNow = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    val resumedNow by lifecycleNow.currentStateFlow.collectAsStateWithLifecycle()
    val beating = state == TunnelUiState.Connecting && com.wdtt.client.ui.motion.LocalScreenShown.current &&
        resumedNow.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
    LaunchedEffect(beating) {
        if (!beating) return@LaunchedEffect
        repeat(10) {
            delay(1000)
            beat.play(haptics, Haptic.Pulse, beatMoves)
        }
    }

    // Refresh the subscription once the tunnel is up: the server is surely reachable then.
    LaunchedEffect(state, profileId) {
        if (state == TunnelUiState.On && profileId.isNotBlank()) TunnelActions.refreshSubscription(context, profileId)
    }

    val wideWindow = com.wdtt.client.ui.components.layout.Adaptive.wide()
    val statsShown = state == TunnelUiState.On || state == TunnelUiState.Paused
    // «Режим» right above the tab bar, the button larger, in the middle of what is left.
    val low = !wideWindow && !com.wdtt.client.ui.LocalSimpleMode.current
    var localError by remember(profileId) { mutableStateOf<String?>(null) }
    fun toggle() {
        localError = null
        haptics.perform(Haptic.Click)
        when (state) {
            TunnelUiState.Off -> {
                val activity = context as? MainActivity ?: return
                TunnelActions.connect(activity) { problem ->
                    localError = TunnelActions.problemText(problem)
                    when (problem) {
                        TunnelActions.Problem.NoProfile -> {
                            Toast.makeText(context, "Профиль не выбран.", Toast.LENGTH_SHORT).show()
                            onOpenProfiles()
                        }
                        // The VK account is in the settings, the first section after «Подключение».
                        TunnelActions.Problem.NoVkAccount -> {
                            Toast.makeText(context, TunnelActions.problemText(problem), Toast.LENGTH_LONG).show()
                            onOpenSettings()
                        }
                        TunnelActions.Problem.NoAccountCalls ->
                            Toast.makeText(context, TunnelActions.problemText(problem), Toast.LENGTH_LONG).show()
                    }
                }
            }
            else -> TunnelActions.disconnect(context)
        }
    }
    val notice by TunnelManager.stopNotice.collectAsStateWithLifecycle()
    val message = (localError ?: notice ?: fatal).takeIf { state == TunnelUiState.Off }
        ?: trustedPause?.let { "Пауза: доверенная сеть «$it»." }
        ?: VK_WAIT_NOTICE.takeIf { vkWait && state == TunnelUiState.Connecting }
    val issue = if (state != TunnelUiState.Off) null else when {
        localError != null -> Diagnosis(com.wdtt.client.ConnectionPipelineState(), localError!!)
        stageView?.failed == true -> Diagnosis(pipeline, ConnectionStages.line(stageView))
        message != null -> Diagnosis(pipeline, message)
        else -> null
    }
    var diagnosis by remember { mutableStateOf<Diagnosis?>(null) }
    val diagnose: (() -> Unit)? = issue?.let { { haptics.perform(Haptic.Click); diagnosis = it } }
    diagnosis?.let { d ->
        DiagnosisSheet(d, { diagnosis = null }, { if (state == TunnelUiState.Off) toggle() })
    }
    val header: @Composable () -> Unit = {
        val narrow = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 350
        // A wide window: as wide as what is under it (HomeColumn).
        Row(
            Modifier.then(if (wideWindow) Modifier else Modifier.widthIn(max = 460.dp)).fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BrandTitle(
                blend = { powerPos.value },
                modifier = Modifier
                    // A little air between the logo and the screen edge.
                    .padding(start = if (narrow) 0.dp else 6.dp, end = if (narrow) 6.dp else 8.dp)
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .pointerInput(Unit) { logoHold(haptics) { aboutOpen = true } }
                    .wrapContentHeight(),
            )
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                val menuDrag = remember { MenuDrag() }
                val use: (String) -> Unit = { id ->
                    haptics.perform(Haptic.Click)
                    TunnelActions.useProfile(context, context as? MainActivity, id) { problem ->
                        Toast.makeText(context, TunnelActions.problemText(problem), Toast.LENGTH_LONG).show()
                    }
                }
                ProfileChip(
                    profile = profile,
                    name = profile?.name ?: "Нет профиля",
                    value = if (profile == null) null else subView.short,
                    tone = if (profile == null) SubscriptionTone.Unknown else subView.tone,
                    daysLeft = if (profile == null) null else subView.daysLeft,
                    // With one profile there is nothing to choose from: no arrow, and one button.
                    onChoose = if (profile != null && profiles.size > 1) ({ haptics.perform(Haptic.Click); menuOpen = true }) else null,
                    drag = menuDrag,
                    onLed = { id -> menuOpen = false; if (id != null && id != profileId) use(id) },
                    onClick = {
                        haptics.perform(Haptic.Click)
                        if (profile == null) onOpenProfiles() else sheetProfileId = profileId
                    },
                )
                ProfileMenu(
                    open = menuOpen, profiles = profiles, activeId = profileId, drag = menuDrag,
                    onDismiss = { menuOpen = false },
                    onUse = use,
                )
            }
            NoticeBell(profiles) { event ->
                when (event.kind) {
                    NoticeHistory.Kind.Update -> { MainActivity.pendingUpdates.value = true; onOpenSettings() }
                    NoticeHistory.Kind.Report -> {
                        MainActivity.pendingReport.value = event.ref.toIntOrNull()
                        onOpenSettings()
                    }
                    NoticeHistory.Kind.Expiry -> sheetProfileId = event.ref
                    NoticeHistory.Kind.Recovered -> statSheet = StatKind.Time
                }
            }
        }
    }
    HomeColumn(
        sizes = if (com.wdtt.client.ui.LocalSimpleMode.current) ButtonSizes.Simple else ButtonSizes.Eclipse,
        wide = wideWindow,
        stats = statsShown,
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(top = LocalIslandRoom.current)
            .padding(horizontal = 16.dp)
            .padding(top = 20.dp, bottom = ArdttBottomChrome.navigationReserve() + if (low) 6.dp else 16.dp),
    ) {
        header()
        ConnectButton(
            state = state,
            blend = { powerPos.value },
            // A failure belongs to the diagnostic row. The button returns to its normal idle glow.
            stages = stageView?.takeUnless { it.failed },
            beat = beat,
            onClick = ::toggle,
        )
        if (diagnose == null) {
            StatusLine(state, level, stageView, notice = message)
        } else Row(Modifier.clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.error.copy(alpha = .08f))
            .clickable(role = Role.Button, onClickLabel = "Открыть диагностику", onClick = diagnose)
            .heightIn(min = 48.dp).padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.weight(1f, fill = false)) { StatusLine(state, level, stageView, notice = message) }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.error)
        }
        // Whitelists found on the mobile network: a badge under the profile. HomeColumn hangs it
        // there without a place of its own, so nothing moves when it comes or goes.
        androidx.compose.animation.AnimatedVisibility(
            visible = noticeState != null && state != TunnelUiState.Connecting,
            modifier = Modifier.layoutId(HomeSlot.Badge),
            enter = androidx.compose.animation.fadeIn(tween(260)) + androidx.compose.animation.scaleIn(tween(260), initialScale = 0.92f),
            exit = androidx.compose.animation.fadeOut(tween(160)),
        ) {
            noticeState?.let { WhitelistsBadge(it) }
        }
        // The session goes on in a trusted-network pause: the tiles stay, the ping is unknown.
        StatsRow(
            visible = statsShown,
            sinceMs = since,
            traffic = Traffic(downMb, upMb, downActive, upActive),
            arrowColor = arrowColor,
            onOpen = { haptics.perform(Haptic.Click); statSheet = it },
            ping = if (state == TunnelUiState.Paused) 0L else ping,
            modifier = Modifier.onGloballyPositioned {
                SheetAnchor.bottomPx = it.boundsInWindow().bottom
                SheetAnchor.windowPx = it.findRootCoordinates().size.height
            },
        )

        PowerCard(
            level = level,
            locked = state != TunnelUiState.Off,
            onLevelChange = { scope.launch { lite.savePowerLevel(it) } },
            modifier = Modifier
                .widthIn(max = 460.dp)
                // Closer to the status line: the place kept for the statistics made the gap
                // look large. When they are shown, the card stays as far from them as the
                // tiles are from each other.
                .layout { measurable, constraints ->
                    val p = measurable.measure(constraints)
                    val up = PowerCardLift.roundToPx()
                    layout(p.width, (p.height - up).coerceAtLeast(0)) { p.place(0, -up) }
                }
                // The sheets rise to just above this card's top (seen after the lift above).
                .onGloballyPositioned { SheetAnchor.powerTopPx = it.boundsInWindow().top },
            pos = powerPos,
        )
    }

    // «Что нового»: the parts of this version's description, shown once after an update
    // (not over the crash report) and from «О приложении».
    val releaseSections = remember {
        com.wdtt.client.lite.WhatsNew.notes(context)?.let(com.wdtt.client.lite.ReleaseNotes::sections).orEmpty()
    }
    var whatsNewOpen by remember { mutableStateOf(false) }
    // A long press on the logo: about the app. The journal is in the settings.
    if (aboutOpen) AboutDialog(
        onDismiss = { aboutOpen = false },
        onWhatsNew = if (releaseSections.isEmpty()) null else ({ aboutOpen = false; whatsNewOpen = true }),
        onGuide = { aboutOpen = false; guideOpen = true },
    )


    // The app crashed last time: show what happened so it can be sent to the developer.
    // A build that sends reports offers the whole report instead (ReportLayer).
    var crash by remember {
        mutableStateOf(if (com.wdtt.client.report.ReportSender.available) null else com.wdtt.client.lite.CrashLog.read(context))
    }
    val crashOffered by ReportWindows.crash.collectAsStateWithLifecycle()
    crash?.let { text ->
        com.wdtt.client.ui.components.surface.ArdttDialog(
            title = "Приложение было закрыто из-за ошибки",
            onDismissRequest = { com.wdtt.client.lite.CrashLog.clear(context); crash = null },
            confirmAction = com.wdtt.client.ui.components.surface.ArdttDialogAction("Скопировать", onClick = {
                val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Ошибка qWDTT Client", text))
                Toast.makeText(context, "Текст ошибки скопирован.", Toast.LENGTH_SHORT).show()
                com.wdtt.client.lite.CrashLog.clear(context)
                crash = null
            }),
            dismissAction = com.wdtt.client.ui.components.surface.ArdttDialogAction("Закрыть", onClick = {
                com.wdtt.client.lite.CrashLog.clear(context); crash = null
            }),
        ) {
            Text(
                text.lineSequence().take(14).joinToString("\n"),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
            )
        }
    }

    // One thing after another: the welcome film, «Что нового» after an update, and for whoever
    // has no profile yet — how to connect for the first time.
    val inView by androidx.compose.runtime.rememberUpdatedState(screenShown)
    LaunchedEffect(Unit) {
        com.wdtt.client.ui.welcome.welcomeOver()
        val current = com.wdtt.client.BuildConfig.VERSION_NAME
        val seen = lite.whatsNewSeen()
        val due = com.wdtt.client.lite.WhatsNew.due(seen, current, com.wdtt.client.lite.WhatsNew.wasUpdated(context))
        if (seen != current) lite.saveWhatsNewSeen(current)
        kotlinx.coroutines.delay(600)
        whatsNewOpen = due && releaseSections.isNotEmpty()
        if (!com.wdtt.client.lite.StartupSettings.films) return@LaunchedEffect
        androidx.compose.runtime.snapshotFlow { inView && !whatsNewOpen && crash == null && !crashOffered }.first { it }
        val none = com.wdtt.client.ProfilesStore(context).profiles.first().isEmpty()
        if (none && lite.takeGuide(UserGuide.Start.key)) guideOpen = true
    }

    if (whatsNewOpen && crash == null && !crashOffered) {
        WhatsNewSheet(com.wdtt.client.BuildConfig.VERSION_NAME, releaseSections, onDismiss = { whatsNewOpen = false })
    }

    profiles.firstOrNull { it.id == sheetProfileId }?.let { selected ->
        val active = selected.id == profileId
        ProfileSheet(
            profile = selected,
            isActive = active,
            ping = if (active && state == TunnelUiState.On) ping else 0L,
            onDismiss = { sheetProfileId = null },
            onOtherProfiles = { sheetProfileId = null; onOpenProfiles() },
        )
    }
}

/** Two buttons in one chip: the name opens the profile's card, the term with the arrow — the list of profiles (the owner's decision). */
@Composable
internal fun ProfileChip(
    name: String,
    value: String?,
    tone: SubscriptionTone,
    /** Day count used for the term colour. */
    daysLeft: Long?,
    modifier: Modifier = Modifier,
    /** The term and the arrow; null — there is no arrow and the whole chip opens the card. */
    onChoose: (() -> Unit)? = null,
    /** The list can be opened by holding the arrow and led over; [onLed] — where the finger was lifted. */
    drag: MenuDrag? = null,
    onLed: (String?) -> Unit = {},
    profile: com.wdtt.client.ConnectionProfile? = null,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    val arrowInteractions = remember { MutableInteractionSource() }
    val press = rememberPress(interactions, "chip")
    val arrowPress = rememberPress(arrowInteractions, "arrow")
    val line = scheme.onSurfaceVariant.copy(alpha = 0.45f)
    val bg = scheme.surfaceVariant
    val termColor = TermColors.of(tone, daysLeft)
    // The drawing shrinks as one, about the middle of the chip; the two places to tap stay as they are.
    val still = reducedMotion()
    var width by remember { mutableIntStateOf(0) }
    /** [atRight]: the part ends with the chip, otherwise it begins with it. */
    fun Modifier.shrinkWithChip(atRight: Boolean = false) = graphicsLayer {
        scaleX = PressMotion.scale(maxOf(press.value, arrowPress.value), still)
        scaleY = scaleX
        if (size.width > 0f) transformOrigin = TransformOrigin((width / 2f - if (atRight) width - size.width else 0f) / size.width, 0.5f)
    }
    BoxWithConstraints(
        modifier
            // Another profile or a new term: the chip eases to its new width.
            .animateContentSize(tween(260))
            .onSizeChanged { width = it.width },
    ) {
        val hasMark = profile != null && profile.hasProfileIcon()
        val title = profile?.homeTitle() ?: name
        val customCaption = profile?.iconCaption() != null
        val whole = onChoose == null
        val density = androidx.compose.ui.platform.LocalDensity.current
        val style = MaterialTheme.typography.labelLarge
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        fun widthOf(text: String, font: TextStyle = style) = with(density) {
            measurer.measure(text, style = font, maxLines = 1).size.width.toDp()
        }
        val term = value?.takeIf { tone != SubscriptionTone.Unknown && it.isNotBlank() }
        // The profile and the term always share one line. Reserve the fixed controls
        // and the full term first, then let Compose ellipsize only the profile name.
        val wideMark = if (hasMark) 30.dp else 0.dp
        val titleWidth = widthOf(title, style.copy(fontWeight = FontWeight.SemiBold))
        val endWidth = term?.let { widthOf(it) } ?: 0.dp
        val preferred = if (whole) {
            28.dp + wideMark + titleWidth + (if (term == null) 0.dp else 8.dp + endWidth)
        } else {
            maxOf(48.dp, 24.dp + wideMark + titleWidth) + maxOf(48.dp, 50.dp + endWidth)
        }
        val tight = preferred > maxWidth
        val textStyle = if (tight) MaterialTheme.typography.labelMedium else style
        val markGap = if (tight) 4.dp else 8.dp
        val startInset = if (tight) 8.dp else 14.dp
        val endInset = if (tight) 6.dp else if (whole) 14.dp else 10.dp
        val arrowStart = if (tight) 5.dp else 10.dp
        val arrowEnd = if (tight) 6.dp else 14.dp
        val arrowSize = if (tight) 18.dp else 20.dp
        val arrowGap = if (tight) 2.dp else 6.dp
        val arrowWidth = arrowStart + arrowGap + arrowSize + arrowEnd
        val captionStyle = textStyle.copy(fontWeight = FontWeight.SemiBold)
        val termText: @Composable () -> Unit = {
            if (term != null) {
                // On narrow screens with enlarged fonts keep room for both tap targets.
                val scale = if (tight) {
                    val left = startInset + endInset + (if (hasMark) 22.dp + markGap else 0.dp) + 34.dp
                    val room = if (whole) maxWidth - left - markGap else maxWidth - maxOf(48.dp, left) - arrowWidth
                    (room / (widthOf(term, textStyle) + 1.dp)).coerceIn(.5f, 1f)
                } else 1f
                Text(TermColors.label(term, termColor, bg), style = textStyle, color = scheme.onSurfaceVariant,
                    fontSize = textStyle.fontSize * scale, maxLines = 1, softWrap = false)
            }
        }
        val ink = if (hasMark) com.wdtt.client.ui.profiles.profileInk(profile, bg) else scheme.onSurface
        Box(
            Modifier
                .matchParentSize()
                .shrinkWithChip()
                // 48 dp to tap, 36 dp to see.
                .padding(vertical = 6.dp)
                .clip(RoundedCornerShape(50))
                .background(bg),
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f, fill = false)
                    .clickable(
                        interactionSource = interactions, indication = PressMotion.indication,
                        role = Role.Button, onClickLabel = "Открыть сведения о профиле", onClick = onClick,
                    )
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .shrinkWithChip()
                    // Under a finger each button is marked by itself, up to the other.
                    .padding(vertical = 6.dp)
                    .clip(if (whole) RoundedCornerShape(50) else RoundedCornerShape(topStart = 18.dp, bottomStart = 18.dp))
                    .tintWhilePressed(press)
                    .padding(start = startInset, end = endInset)
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(markGap),
            ) {
                if (hasMark) com.wdtt.client.ui.profiles.ProfileMark(profile, compact = true, showPin = false, tint = ink)
                if (title.isNotBlank()) {
                    // A long custom caption stays intact. In simple mode it scrolls by hand.
                    val scroll = when {
                        !tight || !customCaption -> Modifier
                        still || com.wdtt.client.ui.LocalSimpleMode.current -> Modifier.horizontalScroll(rememberScrollState())
                        else -> Modifier.basicMarquee()
                    }
                    Text(title, modifier = Modifier.weight(1f, fill = false).then(scroll), style = captionStyle,
                        color = ink, maxLines = 1, softWrap = false,
                        overflow = if (customCaption) TextOverflow.Clip else TextOverflow.Ellipsis)
                }
                if (whole) termText()
            }
            if (onChoose != null) Row(
                Modifier
                    .clickable(
                        interactionSource = arrowInteractions, indication = PressMotion.indication,
                        role = Role.Button, onClick = onChoose,
                    )
                    .then(if (drag == null) Modifier else Modifier.dragIntoMenu(drag, onOpen = onChoose, onOver = { haptics.perform(Haptic.Tick) }, onEnd = onLed))
                    .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                    .shrinkWithChip(atRight = true)
                    .padding(vertical = 6.dp)
                    // Where one button ends and the other begins, not to be noticed: the chip stays one (the owner's decision).
                    .drawBehind {
                        val half = 8.dp.toPx()
                        drawLine(line, Offset(0f, size.height / 2 - half), Offset(0f, size.height / 2 + half), 1.dp.toPx(), StrokeCap.Round)
                    }
                    .clip(RoundedCornerShape(topEnd = 18.dp, bottomEnd = 18.dp))
                    .tintWhilePressed(arrowPress)
                    .padding(start = arrowStart, end = arrowEnd, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(arrowGap, Alignment.End),
            ) {
                termText()
                Icon(Icons.Filled.KeyboardArrowDown, "Выбрать профиль", Modifier.size(arrowSize), tint = scheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * How the profile chip and the time, traffic and ping tiles answer a finger: a little smaller
 * and a shade towards the text colour, back without a bounce. The place to tap stays as it was.
 */
internal object PressMotion {
    val indication: Indication? = null
    fun scale(progress: Float, still: Boolean) = if (still) 1f else 1f - 0.04f * progress
    fun tint(progress: Float) = 0.08f * progress.coerceIn(0f, 1f)
}

/** 0 at rest, 1 under a finger. Read while drawing: a press does not compose anything again. */
@Composable
internal fun rememberPress(interactions: MutableInteractionSource, name: String): androidx.compose.runtime.State<Float> {
    val pressed by interactions.collectIsPressedAsState()
    // The welcome film presses the same buttons by itself.
    val shown = com.wdtt.client.ui.welcome.LocalFilmPress.current == name
    return animateFloatAsState(if (pressed || shown) 1f else 0f, spring(dampingRatio = 1f), label = "press")
}

@Composable
internal fun Modifier.shrinkWhilePressed(press: androidx.compose.runtime.State<Float>): Modifier {
    val still = reducedMotion()
    return graphicsLayer {
        scaleX = PressMotion.scale(press.value, still)
        scaleY = scaleX
    }
}

@Composable
internal fun Modifier.tintWhilePressed(press: androidx.compose.runtime.State<Float>): Modifier {
    val color = MaterialTheme.colorScheme.onSurface
    return drawBehind { if (press.value > 0f) drawRect(color, alpha = PressMotion.tint(press.value)) }
}

/** Tags for [HomeColumn] children that are not always there. */
internal enum class HomeSlot { Badge }

/** The whitelists badge: its circle and the place to tap around it. */
internal val BADGE_SIZE = 43.dp
internal val BADGE_TOUCH = 52.dp

@Composable
internal fun StatusLine(
    state: TunnelUiState, level: PowerLevel, stage: com.wdtt.client.lite.StageView?, notice: String? = null,
) {
    val failed = stage?.failed == true
    val text = when {
        stage != null -> com.wdtt.client.lite.ConnectionStages.line(stage)
        // Stopped by the system (e.g. another VPN took over): say why.
        notice != null -> notice
        state == TunnelUiState.Off -> "Не подключено"
        state == TunnelUiState.Connecting -> "Подключение…"
        else -> "Подключено"
    }
    // Shown while connecting: which stage out of how many.
    val counter = stage?.takeIf { !it.failed && it.index < it.total }?.let { "${it.index + 1} из ${it.total}" }
    val scheme = MaterialTheme.colorScheme
    val look = com.wdtt.client.ui.theme.levelLook()
    if (look != null) {
        val word by animateColorAsState(
            when {
                failed -> com.wdtt.client.ui.theme.ArdttSurface.readable(PingColors.Bad, scheme.background)
                state == TunnelUiState.Off -> scheme.onSurfaceVariant
                else -> scheme.onSurface
            },
            tween(300), label = "word",
        )
        StatusWords(text, counter, word, androidx.compose.ui.text.font.FontWeight.Medium, markSize = 12.dp, gap = 10.dp) {
            StatusEclipse(look, state, stage, notice != null, it)
        }
        return
    }
    // The simple mode: a flat dot.
    val led = if (state == TunnelUiState.Off) scheme.outline.copy(alpha = 0.5f) else levelColors(level).accent
    val ledColor by animateColorAsState(if (failed) PingColors.Bad else led, tween(300), label = "led")
    StatusWords(text, counter, if (failed) PingColors.Bad else scheme.onSurfaceVariant) { Box(it.background(ledColor, CircleShape)) }
}

internal fun statusDescription(text: String, counter: String?): String =
    if (counter == null) text else "$text, $counter"

/** The words of the status with a [mark] by their first line; one line for TalkBack, said when it changes. */
@Composable
internal fun StatusWords(
    text: String, counter: String?, color: Color,
    weight: androidx.compose.ui.text.font.FontWeight? = null,
    markSize: androidx.compose.ui.unit.Dp = 8.dp, gap: androidx.compose.ui.unit.Dp = 8.dp,
    mark: @Composable (Modifier) -> Unit,
) {
    val style = MaterialTheme.typography.bodySmall
    val line = with(androidx.compose.ui.platform.LocalDensity.current) { style.lineHeight.toDp() }
    Row(
        Modifier.clearAndSetSemantics {
            semanticText = AnnotatedString(text)
            contentDescription = statusDescription(text, counter)
            liveRegion = LiveRegionMode.Polite
        },
        verticalAlignment = Alignment.Top,
    ) {
        mark(Modifier.padding(top = ((line - markSize) / 2).coerceAtLeast(0.dp)).size(markSize))
        Spacer(Modifier.width(gap))
        androidx.compose.animation.AnimatedContent(
            targetState = text,
            transitionSpec = {
                (androidx.compose.animation.fadeIn(tween(260, 100)) togetherWith androidx.compose.animation.fadeOut(tween(160)))
                    .using(androidx.compose.animation.SizeTransform(clip = false))
            },
            label = "stage",
        ) { t ->
            Text(t, style = style, fontWeight = weight, color = color)
        }
        if (counter != null) {
            Spacer(Modifier.width(8.dp))
            Text(counter, style = style, color = MaterialTheme.colorScheme.outline)
        }
    }
}

/**
 * «qWDTT» in the colour of the power level and the handwritten «Client» of the app icon.
 * Follows the slider like the rest of the screen: blue, green, and at the maximum level
 * the neon of its card flows through the letters.
 */
@Composable
internal fun BrandTitle(blend: () -> Float, modifier: Modifier = Modifier) {
    // The position is read while drawing: a drag repaints the logo without composing it.
    val stable = levelColors(PowerLevel.Stable).accent
    val balanced = levelColors(PowerLevel.Balanced).accent
    fun k() = ((blend() - 0.5f) * 2f).coerceIn(0f, 1f)
    val neonOn by remember(blend) { androidx.compose.runtime.derivedStateOf { blend() > 0.505f } }
    // The neon of «qWDTT» stays as it is, also in the New Year days.
    val neon = if (MaterialTheme.colorScheme.background.luminance() < 0.5f) Neon.Pale else Neon.Deep
    val motion = rememberMotionScale()
    // The neon drifts only while it is visible (the maximum level, the main screen in view).
    val drift = if (!com.wdtt.client.ui.LocalSimpleMode.current && neonOn && motion > 0.01f && com.wdtt.client.ui.motion.LocalScreenShown.current) {
        val t = androidx.compose.animation.core.rememberInfiniteTransition(label = "brand")
        t.animateFloat(
            0f, 1f,
            androidx.compose.animation.core.infiniteRepeatable(tween((2600 / motion).toInt(), easing = androidx.compose.animation.core.LinearEasing)),
            label = "brandDrift",
        )
    } else null
    val period = with(androidx.compose.ui.platform.LocalDensity.current) { 220.dp.toPx() }
    val festive = com.wdtt.client.ui.festive.LocalFestive.current
    // New Year: «qWDTT» in the warm yellow of the garland, like the chosen tab; a deeper
    // yellow on a light ground.
    val festiveAccent = if (!festive.active) null
        else if (MaterialTheme.colorScheme.background.luminance() < 0.5f) com.wdtt.client.ui.festive.GarlandColors[1] else Color(0xFFE0A100)
    // Two-tone level colour, deeper at the start of the word; neon laid over it by k.
    val fill = Modifier
        .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val k = k()
            val titleAccent = festiveAccent ?: lerp(stable, balanced, (blend() * 2f).coerceIn(0f, 1f))
            drawRect(
                Brush.linearGradient(listOf(lerp(titleAccent, Color.Black, 0.12f), lerp(titleAccent, Color.White, 0.18f)), end = Offset(size.width, size.height)),
                blendMode = androidx.compose.ui.graphics.BlendMode.SrcIn,
            )
            if (k > 0.01f && !festive.active) {
                val shift = (drift?.value ?: 0.3f) * period
                drawRect(
                    Brush.linearGradient(
                        colors = neon + neon.first(),
                        start = Offset(shift, 0f),
                        end = Offset(shift + period, period * 0.35f),
                        tileMode = androidx.compose.ui.graphics.TileMode.Repeated,
                    ),
                    alpha = k,
                    blendMode = androidx.compose.ui.graphics.BlendMode.SrcAtop,
                )
            }
        }
    // The logo of the brandbook, in two lines as on the app icon, 50 dp tall. Its size is
    // fixed and does not shrink. New Year: «Client» becomes a candy cane and the year stands
    // under «qWDTT».
    Box(modifier.clearAndSetSemantics { contentDescription = "qWDTT Client" }) {
        val logo = Modifier.requiredSize(
            width = (50f * com.wdtt.client.ui.theme.Brand.LOGO_WIDTH / com.wdtt.client.ui.theme.Brand.LOGO_HEIGHT).dp,
            height = 50.dp,
        )
        com.wdtt.client.ui.theme.BrandWordmark(logo.then(fill), withClient = !festive.active)
        if (festive.active) {
            // The simple mode keeps the logo it had.
            if (com.wdtt.client.ui.LocalSimpleMode.current) com.wdtt.client.ui.theme.BrandCandyClient(festive.year, logo)
            else com.wdtt.client.ui.theme.BrandCandyCane(festive.year, logo)
        }
    }
}

internal fun sessionDuration(elapsedMs: Long): String {
        val s = (elapsedMs / 1000).coerceAtLeast(0)
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, (s % 3600) / 60, s % 60) else "%02d:%02d".format(s / 60, s % 60)
}

/**
 * How long to wait for the next whole second of the session: the time in the row and on the
 * sheet over it changes at the same moment, whenever either of them was opened.
 */
internal fun toNextSecond(elapsedMs: Long): Long = (1000L - Math.floorMod(elapsedMs, 1000L)).coerceAtLeast(16L)

internal data class Traffic(val downMb: Double?, val upMb: Double?, val downActive: Boolean, val upActive: Boolean)

/** Uptime, traffic, ping. Space is reserved even when hidden, so the screen does not jump. */
@Composable
internal fun StatsRow(
    visible: Boolean,
    sinceMs: Long,
    traffic: Traffic,
    arrowColor: Color,
    ping: Long,
    modifier: Modifier = Modifier,
    onOpen: (StatKind) -> Unit,
) {
    fun open(kind: StatKind): (() -> Unit)? = if (visible) ({ onOpen(kind) }) else null
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(400), label = "stats")
    val shown = com.wdtt.client.ui.motion.LocalScreenShown.current
    var seconds by remember(sinceMs) { mutableLongStateOf((homeTimeMillis() - sinceMs) / 1000) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(visible, shown, sinceMs, lifecycle) {
        if (visible && shown && sinceMs > 0) lifecycle.everyWhileVisible({ toNextSecond(homeTimeMillis() - sinceMs) }) {
            seconds = (homeTimeMillis() - sinceMs) / 1000
        }
    }
    // While the row fades out, the last figures stay in it: the clock used to run through «00:00».
    val figures = Triple(
        if (sinceMs > 0) sessionDuration(seconds * 1000) else "00:00",
        traffic.downMb?.let { it + (traffic.upMb ?: 0.0) }?.let { formatMb(it) } ?: "—",
        ping,
    )
    val last = remember { arrayOf(Triple("00:00", "—", 0L)) }
    if (visible) last[0] = figures
    val (uptime, total, pingNow) = last[0]
    Box(
        modifier
            .widthIn(max = 340.dp)
            .fillMaxWidth()
            .graphicsLayer {
                this.alpha = alpha
                translationY = (1f - alpha) * 10.dp.toPx()
            },
    ) {
        val pingText = if (pingNow > 0) "$pingNow мс" else "—"
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val scale = tileScale(maxWidth, uptime, total, pingText)
            Row(Modifier.fillMaxWidth().tileDividers(), horizontalArrangement = Arrangement.spacedBy(TileGap)) {
                StatTile("Пинг", pingText, PingColors.of(pingNow), scale, Modifier.weight(1f), open(StatKind.Ping))
                StatTile("Время", uptime, null, scale, Modifier.weight(1f), open(StatKind.Time))
                TrafficTile(traffic, total, arrowColor, scale, Modifier.weight(1f), open(StatKind.Traffic))
            }
        }
    }
}

/** The normal look has no boxes round the three figures: thin lines between them that fade at the ends. */
@Composable
private fun Modifier.tileDividers(): Modifier {
    if (com.wdtt.client.ui.LocalSimpleMode.current) return this
    val color = MaterialTheme.colorScheme.outline
    return drawBehind {
        val inset = 5.dp.toPx()
        val width = 1.dp.toPx()
        val line = Brush.verticalGradient(
            0f to color.copy(alpha = 0f), 0.5f to color.copy(alpha = 0.6f), 1f to color.copy(alpha = 0f),
            startY = inset, endY = size.height - inset,
        )
        for (i in 1..2) {
            val x = (size.width + TileGap.toPx()) * i / 3f - TileGap.toPx() / 2f
            drawRect(line, Offset(x - width / 2f, inset), androidx.compose.ui.geometry.Size(width, size.height - 2 * inset))
        }
    }
}

/** Between the tiles, and inside one from its edge to the text. */
private val TileGap = 8.dp
private val TilePadding = 4.dp
private val ArrowSize = 15.dp
private val ArrowOverlap = 3.dp
private val ArrowGap = 4.dp
private val DotSize = 7.dp
private val DotGap = 6.dp

/**
 * How much the figures of the three tiles shrink so that the longest still fits its tile: with
 * a large system font «13,2 ГБ» used to lose its unit. One share for all three, so the row does
 * not show figures of different sizes. Digits are measured as zeros (they are all of one
 * width), so a ticking clock does not measure again.
 */
@Composable
private fun tileScale(row: androidx.compose.ui.unit.Dp, time: String, traffic: String, ping: String): Float {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer(8)
    val density = androidx.compose.ui.platform.LocalDensity.current
    fun shape(text: String) = text.map { if (it.isDigit()) '0' else it }.joinToString("")
    val shapes = listOf(shape(time), shape(traffic), shape(ping))
    return remember(row, shapes, density, measurer) {
        with(density) {
            val room = ((row - TileGap * 2) / 3 - TilePadding * 2).toPx()
            val beside = listOf(0f, (ArrowSize * 2 - ArrowOverlap + ArrowGap).toPx(), (DotSize + DotGap).toPx())
            val style = tileValueStyle().copy(fontFeatureSettings = "tnum")
            var scale = 1f
            // Measured again at the size found: a large system font does not grow in proportion
            // (Android 14), a smaller text shrinks less than asked.
            repeat(3) {
                val more = shapes.mapIndexed { i, text ->
                    val width = measurer.measure(text, style.copy(fontSize = style.fontSize * scale), softWrap = false, maxLines = 1).size.width
                    if (width <= 0) 1f else (room - beside[i]) * 0.98f / width
                }.min()
                if (more < 1f) scale = (scale * more).coerceAtLeast(0.4f)
            }
            scale
        }
    }
}

/**
 * Whitelists of the mobile network: a badge under the profile. A tap brings up the card with the
 * details from below.
 */
@Composable
private fun WhitelistsBadge(notice: Whitelists.Notice) {
    val tone = when (notice.badge) {
        Whitelists.Badge.Detected -> ToneColors.Warn
        Whitelists.Badge.Clear -> levelColors(PowerLevel.Balanced).accent
        else -> MaterialTheme.colorScheme.outline
    }
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    var open by remember { mutableStateOf(false) }
    // The signal level for the chart of the sheet: every 10 s while the home screen is in view
    // and the app in front.
    val signalContext = LocalContext.current
    val shown = com.wdtt.client.ui.motion.LocalScreenShown.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(shown, owner) {
        if (!shown || !SignalHistory.supported) return@LaunchedEffect
        owner.lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (true) {
                SignalHistory.read(signalContext)?.let { SignalHistory.add(android.os.SystemClock.elapsedRealtime(), it.level, it.dbm) }
                kotlinx.coroutines.delay(SignalHistory.STEP_MS)
            }
        }
    }
    // A finger-sized place to tap, the badge drawn smaller in its middle.
    Box(
        Modifier
            .size(BADGE_TOUCH)
            .semantics {
                contentDescription = when (notice.badge) {
                    Whitelists.Badge.Detected -> WHITELISTS_NOTICE
                    Whitelists.Badge.Clear -> "Белые списки не обнаружены"
                    else -> "Проверка белых списков недоступна"
                }
                role = androidx.compose.ui.semantics.Role.Button
            }
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
            ) {
                haptics.perform(Haptic.Click)
                open = true
            },
        contentAlignment = Alignment.Center,
    ) {
        val context = androidx.compose.ui.platform.LocalContext.current
        fun motionAllowed() =
            context.getSystemService(android.os.PowerManager::class.java)?.isPowerSaveMode != true &&
                android.provider.Settings.Global.getFloat(
                    context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
                ) > 0f

        // A new result starts from the colours on screen, even mid-way through the last change.
        val shown = remember { mutableStateOf(TowerColors(tone, tone, tone)) }
        val previous = remember(notice.badge) { shown.value }
        val progress = remember(notice.badge) {
            val animate = previous != TowerColors(tone, tone, tone) && motionAllowed()
            androidx.compose.animation.core.Animatable(if (animate) 0f else 1f)
        }
        LaunchedEffect(progress) {
            if (progress.value < 1f) progress.animateTo(1f, tween(380, easing = LinearEasing))
        }
        val colors = towerColors(previous, tone, progress.value)
        androidx.compose.runtime.SideEffect { shown.value = colors }
        val phase = remember { mutableStateOf<Float?>(null) }
        LaunchedEffect(notice.visibleCheck) {
            phase.value = null
            val check = notice.visibleCheck ?: return@LaunchedEffect
            var completed = 0
            do {
                if (!motionAllowed()) break
                phase.value = 0f
                val start = androidx.compose.runtime.withFrameMillis { it }
                do {
                    val elapsed = androidx.compose.runtime.withFrameMillis { it } - start
                    phase.value = (elapsed / 900f).coerceAtMost(1f)
                } while (elapsed < 900L)
                completed++
            } while (continueWhitelistWave(completed, check.isActive))
            phase.value = null
        }
        TowerBadge(colors, phase)
    }
    if (open) WhitelistsSheet(notice, tone, onDismiss = { open = false })
}

@Composable
internal fun TowerBadge(colors: TowerColors, phase: androidx.compose.runtime.State<Float?>) {
    val shape = androidx.compose.foundation.shape.CircleShape
    Box(
        Modifier
            .size(BADGE_SIZE)
            .liteCard(shape, colors.outer.copy(alpha = 0.16f).compositeOver(com.wdtt.client.ui.theme.liteCardColor()))
            .border(1.dp, colors.outer.copy(alpha = 0.45f), shape),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(26.dp)) { drawTower(colors, phase.value) }
    }
}

/**
 * At least two waves; more while the check lasts, but no more than [MAX_WAVES]: a check answers
 * within 3.5 s, and a stuck one must not keep the screen redrawing.
 */
internal fun continueWhitelistWave(completed: Int, checking: Boolean): Boolean =
    completed < 2 || (checking && completed < MAX_WAVES)

internal const val MAX_WAVES = 5

/** As in the notification: one way of writing traffic. */
internal fun formatMb(mb: Double): String = com.wdtt.client.NotificationFaces.formatMb(mb)

/**
 * Total session traffic with two arrows. While data moves one way, its arrow lights up and
 * draws itself again and again; idle, it fades back to a whole grey arrow.
 */
@Composable
private fun TrafficTile(traffic: Traffic, total: String, accent: Color, scale: Float, modifier: Modifier, onOpen: (() -> Unit)?) {
    Tile("Трафик", total, ArrowGap, scale, modifier, onOpen) {
        Row(horizontalArrangement = Arrangement.spacedBy(-ArrowOverlap)) {
            FlowArrow(down = true, active = traffic.downActive, accent = accent)
            FlowArrow(down = false, active = traffic.upActive, accent = accent)
        }
    }
}

@Composable
private fun FlowArrow(down: Boolean, active: Boolean, accent: Color) {
    val idle = MaterialTheme.colorScheme.outline.copy(alpha = 0.55f)
    val on = animateFloatAsState(if (active) 1f else 0f, tween(500), label = "arrow")
    val lit by remember { androidx.compose.runtime.derivedStateOf { on.value > 0f } }
    // Drawn style (owner's choice): while data moves, the arrow draws itself shaft first,
    // then the head, holds and fades; idle, it stands whole and grey. Without animations
    // it stays drawn in full.
    val whole = com.wdtt.client.ui.LocalSimpleMode.current || reducedMotion()
    val drift = com.wdtt.client.ui.motion.loopWhileShown(1200, "traffic", active = !whole && (active || lit))
    androidx.compose.foundation.Canvas(
        Modifier
            .size(ArrowSize)
            .semantics { contentDescription = if (down) "Загрузка" else "Отдача" },
    ) {
        drawTrafficGlyph(TrafficStyle.Drawn, down, accent, idle, on.value, if (whole) DRAWN_ARROW_WHOLE else drift.value)
    }
}

/** The phase where the drawn arrow is complete and fully opaque. */
internal const val DRAWN_ARROW_WHOLE = 0.67f

@Composable
private fun StatTile(label: String, value: String, dot: Color?, scale: Float, modifier: Modifier, onOpen: (() -> Unit)?) =
    Tile(label, value, DotGap, scale, modifier, onOpen) {
        if (dot != null) Box(Modifier.size(DotSize).background(dot, CircleShape))
    }

/** A tile under the button: its name, [mark] and value. Without [onOpen] it is not a button. */
@Composable
private fun Tile(
    label: String, value: String, gap: androidx.compose.ui.unit.Dp, scale: Float, modifier: Modifier,
    onOpen: (() -> Unit)?, mark: @Composable () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val interactions = remember { MutableInteractionSource() }
    val press = rememberPress(interactions, label)
    Column(
        modifier
            .heightIn(min = 48.dp)
            .then(
                if (onOpen != null) Modifier.clickable(
                    interactionSource = interactions, indication = PressMotion.indication,
                    role = Role.Button, onClickLabel = "Подробнее", onClick = onOpen,
                ) else Modifier
            )
            .shrinkWhilePressed(press)
            .then(
                if (com.wdtt.client.ui.LocalSimpleMode.current) Modifier.liteCard(RoundedCornerShape(14.dp), scheme.surfaceVariant)
                else Modifier.clip(RoundedCornerShape(14.dp)),
            )
            .tintWhilePressed(press)
            .padding(vertical = 7.dp, horizontal = TilePadding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        TileLabel(label)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(gap)) {
            mark()
            TileValue(value, scheme.onSurface, scale)
        }
    }
}

@Composable
private fun TileLabel(label: String) =
    Text(label, style = tileLabelStyle(), color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)

@Composable
private fun TileValue(value: String, color: Color, scale: Float) {
    val roll = com.wdtt.client.ui.components.control.valueRoll(value)
    val style = tileValueStyle()
    Text(value, modifier = roll.modifier, onTextLayout = roll.layout,
        style = style.copy(fontSize = style.fontSize * scale, fontFeatureSettings = "tnum"), color = color, maxLines = 1, softWrap = false)
}

// Tile texts without the font's own top and bottom padding: the label sits right on the value.
private val TightLines = androidx.compose.ui.text.style.LineHeightStyle(
    alignment = androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
    trim = androidx.compose.ui.text.style.LineHeightStyle.Trim.Both,
)

private fun tileLabelStyle() = TextStyle(
    fontFamily = com.wdtt.client.ui.theme.InterFontFamily,
    fontSize = 11.sp,
    lineHeight = 13.sp,
    platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = TightLines,
)

private fun tileValueStyle() = TextStyle(
    fontFamily = com.wdtt.client.ui.theme.InterFontFamily,
    fontSize = 14.sp,
    lineHeight = 17.sp,
    fontWeight = FontWeight.SemiBold,
    platformStyle = androidx.compose.ui.text.PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = TightLines,
)

/** How much the power card is drawn up into the gap above it. */
internal val PowerCardLift = 16.dp

/**
 * How large the connect button is drawn and how much height is kept for it, before scaling.
 * [place] — its height in the column; [min] — no smaller than this on a short screen; [full] —
 * below this the gaps narrow first; [max] on a phone and [wide] on a wide window (Adaptive),
 * room allowing.
 */
internal enum class ButtonSizes(val place: androidx.compose.ui.unit.Dp, val min: Float, val full: Float, val max: Float, val wide: Float) {
    /** The ring and the waves fill the whole box of the button. */
    Simple(place = 236.dp, min = 0.72f, full = 0.72f, max = 1f, wide = 1.25f),
    /**
     * «Затмение» (the owner's choice, 1.6.0): a disc of 195 dp, as large as the former ring. Its
     * light melts away under what is round it, so only 24 dp are kept past the disc.
     */
    Eclipse(place = 204.dp, min = 0.77f, full = 1f, max = 1.25f, wide = 1.5f),
}

/** Gaps of the main screen: above the button and above the card ([PowerCardLift] of it is the card's), and around the status line. */
private val GapWide = 24.dp
/** The least the gap above the button and the ones around the status line narrow to; the card keeps its own. */
private val GapTopMin = 10.dp
private val GapNarrow = 14.dp
private val GapNarrowMin = 8.dp

/** On a phone: the part of the spare room the button takes past [ButtonSizes.max], and its limit (a disc of 230 dp). */
private const val LowGrow = 0.5f
private const val LowMax = 1.475f
/** The part of the gaps' share that goes above the button; the statistics have their place under it. */
private const val LowAbove = 0.6f

/** A wide window this much wider than high: the button and the power card stand side by side. */
private const val SideBySideRatio = 1.15f

/**
 * The main screen top to bottom: the header, the connect button, the status line, the
 * statistics, the power card. On a short screen (or with a large font) the button is drawn
 * smaller, as much as it takes for the power card to fit above the tab bar (see [ButtonSizes];
 * the gaps narrow too; beyond that the screen scrolls). The card has one height, locked or not
 * and at any level (PowerDetails), so the button keeps its size
 * when the tunnel connects or the level changes. The status line takes the place of one
 * line: a longer one (a notice, a failed stage) runs over the place of the statistics while
 * they are hidden (not [stats]), so the card does not move and the button does not change its size. A child
 * tagged [HomeSlot.Badge] (whitelists) takes no place of its own: it hangs under the profile.
 * Everything is worked out in one layout pass, from the height the screen leaves without
 * scrolling (the minimum height the scroll passes on).
 *
 * A wide window ([wide], a tablet): the button may grow up to [ButtonSizes.wide], and what is
 * under the header stands in the middle of the room left, not at its top. Held across (wider
 * than high by [SideBySideRatio]), the button with the status and the statistics stands on the
 * left and the power card on the right, both in the middle of the height.
 */
@Composable
internal fun HomeColumn(
    modifier: Modifier, sizes: ButtonSizes,
    wide: Boolean = false, stats: Boolean = false, content: @Composable () -> Unit,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val line = MaterialTheme.typography.bodySmall.lineHeight
    androidx.compose.ui.layout.Layout(content, modifier) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity)
        // The badge comes and goes; the five others are always there, in this order.
        val badgeAt = measurables.firstOrNull { it.layoutId == HomeSlot.Badge }
        val fixed = measurables.filter { it !== badgeAt }
        check(fixed.size == 5) { "HomeColumn: ${fixed.size} children, 5 expected" }
        val room = constraints.minHeight
        val width = constraints.maxWidth
        val across = wide && room > 0 && width > room * SideBySideRatio
        val (button, status, tiles) = fixed.subList(1, 4).map { it.measure(loose) }
        val place = sizes.place.roundToPx()
        // A wide window: the header (logo, profile) as wide as what is under it, not the window.
        val leftWidth = maxOf((button.width * (if (wide) sizes.wide else 1f)).roundToInt(), tiles.width)
        // Held across, the card takes what the left column leaves: on a narrower window (a head
        // unit) the gap between them shrinks first, then the card.
        val sideGap = if (across) (width - leftWidth - 460.dp.roundToPx()).coerceIn(24.dp.roundToPx(), 56.dp.roundToPx()) else 56.dp.roundToPx()
        val card = fixed[4].measure(if (across) loose.copy(maxWidth = (width - leftWidth - sideGap).coerceAtLeast(0)) else loose)
        val contentWidth = if (across) leftWidth + sideGap + card.width else maxOf(card.width, tiles.width)
        val header = fixed[0].measure(if (wide) loose.copy(maxWidth = contentWidth.coerceAtMost(width)) else loose)
        val badge = badgeAt?.measure(loose)
        val oneLine = with(density) { line.toPx() }
        // One line of status; more runs over the statistics, unless they are shown (a pause).
        val statusPlace = if (stats || status.height < oneLine * 1.5f) status.height else kotlin.math.ceil(oneLine).toInt()
        val maxScale = if (wide) sizes.wide else sizes.max
        // The gaps between the parts: full, or narrower on a screen where the button (of the size
        // sizes.full) leaves no room for the whole card above the tab bar (its last line used
        // to lie under the bar while connected).
        val squeeze = if (room <= 0 || across) 0f else {
            val full = header.height + statusPlace + tiles.height + card.height + place * sizes.full +
                (GapWide * 2 + GapNarrow * 2).toPx()
            val spareGaps = (GapWide - GapTopMin + (GapNarrow - GapNarrowMin) * 2).toPx()
            ((full - room) / spareGaps).coerceIn(0f, 1f)
        }
        val gap = GapWide.roundToPx()
        val small = (GapNarrow - (GapNarrow - GapNarrowMin) * squeeze).roundToPx()
        // The button with the status and the statistics under it, from the button's top.
        val underButton = small + statusPlace + small + tiles.height
        val top = header.height + (GapWide - (GapWide - GapTopMin) * squeeze).roundToPx()
        // A phone, not the simple mode: what is left over goes to the button and the gaps round it.
        val low = !wide && room > 0 && sizes == ButtonSizes.Eclipse
        val scale = when {
            room <= 0 -> 1f
            across -> ((room - top - underButton).toFloat() / place).coerceIn(sizes.min, maxScale)
            else -> {
                val whole = (room - (top + underButton + gap + card.height)).toFloat() / place
                // Past the usual size it takes only a part of the room, the gaps the rest.
                val grown = if (low && whole > maxScale) minOf(maxScale + (whole - maxScale) * LowGrow, LowMax) else whole
                grown.coerceIn(sizes.min, if (low) LowMax else maxScale)
            }
        }
        val buttonPlace = (place * scale).roundToInt()
        val group = buttonPlace + underButton
        val rest = if (across) top + maxOf(group, card.height) else top + group + gap + card.height
        val height = maxOf(rest, constraints.minHeight)
        // What is left under the header on a wide window: what is under it goes to its middle.
        val spare = if (wide) (height - rest).coerceAtLeast(0) else 0
        // The card ends right above the tab bar.
        val lowSpare = if (low) (height - (top + group + gap + card.height)).coerceAtLeast(0) else 0
        layout(width, height) {
            fun androidx.compose.ui.layout.Placeable.centre() = (width - this.width) / 2
            header.place(header.centre(), 0)
            // The left column's middle, and the card's left edge, held across.
            val startX = (width - (leftWidth + sideGap + card.width)) / 2
            val leftMid = if (across) startX + leftWidth / 2 else width / 2
            fun androidx.compose.ui.layout.Placeable.at() = (leftMid - this.width / 2).coerceAtLeast(0)
            var y = top + if (across) (maxOf(group, card.height) - group) / 2 + spare / 2 else spare / 2 + (lowSpare * LowAbove).roundToInt()
            // Scaled about its centre, its top where the place for it begins.
            button.placeWithLayer(button.at(), y - (button.height - buttonPlace) / 2) {
                scaleX = scale
                scaleY = scale
            }
            y += buttonPlace + small
            status.place(status.at(), y)
            y += statusPlace + small
            tiles.place(tiles.at(), y)
            // Under the logo, in line with it (the circle starts where the logo does, 6 dp in): it takes no room.
            // Under the profile, its circle flush with the profile's right edge.
            badge?.let {
                val inset = (it.width - BADGE_SIZE.roundToPx()) / 2
                it.place(header.centre() + header.width - it.width + inset, header.height + 6.dp.roundToPx() - inset)
            }
            y += tiles.height + gap
            if (across) {
                // On a low window the middle is right under the header: clear of the badge, which
                // hangs there, whether it is shown or not (as long as the screen has the room).
                val clear = (header.height + (6.dp + BADGE_SIZE + 8.dp + PowerCardLift).roundToPx()).coerceAtMost(height - card.height)
                card.place(startX + leftWidth + sideGap, maxOf(top + (maxOf(group, card.height) - card.height) / 2 + spare / 2, clear))
            } else {
                card.place(card.centre(), y + lowSpare - (lowSpare * LowAbove).roundToInt())
            }
        }
    }
}

/** Under the button while the engine waits out a VK limit and retries by itself. */
internal const val VK_WAIT_NOTICE = "VK временно ограничил запросы.\nПриложение повторит подключение автоматически."

/**
 * Holding the logo opens «О приложении». While it is held the vibration grows under the
 * finger, coming quicker and stronger, and at its peak the window opens. The touch itself
 * is felt at once with a light click; letting go early stops the rise.
 */
internal suspend fun androidx.compose.ui.input.pointer.PointerInputScope.logoHold(
    haptics: com.wdtt.client.ui.motion.AppHaptics,
    onOpen: () -> Unit,
) = kotlinx.coroutines.coroutineScope {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        // Felt at once under the finger; the rise follows if it stays.
        haptics.perform(Haptic.Click, 0.6f)
        // Longer than a plain long press: the rise has time to be felt.
        val hold = maxOf(viewConfiguration.longPressTimeoutMillis, LOGO_HOLD_MS)
        val charge = launch {
            // A tap is over before the rise begins.
            delay(LOGO_QUIET_MS)
            for ((at, strength) in logoCharge(hold - LOGO_QUIET_MS)) {
                delay(at)
                haptics.perform(Haptic.Charge, strength)
            }
        }
        var ended = false
        withTimeoutOrNull(hold) {
            waitForUpOrCancellation()
            ended = true
        }
        charge.cancel()
        if (!ended) onOpen()
    }
}

internal const val LOGO_HOLD_MS = 900L

private const val LOGO_QUIET_MS = 120L

/**
 * The rise while the logo is held, spread over [spanMs]: pauses before each step (shorter
 * and shorter) and the strength of each (growing to full at the last).
 */
internal fun logoCharge(spanMs: Long, steps: Int = 12): List<Pair<Long, Float>> {
    // Pauses shrink in a steady ratio; scaled so that they fill the span.
    val ratio = 0.85
    val weights = List(steps) { Math.pow(ratio, it.toDouble()) }
    val unit = spanMs / weights.sum()
    return List(steps) { i ->
        val t = i / (steps - 1f)
        (weights[i] * unit).toLong().coerceAtLeast(16L) to (0.12f + 0.88f * t * t)
    }
}

/**
 * Once, after simple mode was turned on for a weak device: what happened and where to undo it.
 * Floats above the tab bar over the main screen, so the layout under it does not move and
 * it fits short screens; opaque, with a light shadow.
 */
@Composable
internal fun SimpleModeNotice(onClose: () -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    androidx.compose.material3.Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = scheme.surfaceContainerHigh,
        shadowElevation = 6.dp,
    ) {
        Column(Modifier.padding(start = 16.dp, top = 4.dp, end = 4.dp, bottom = 4.dp)) {
            Row {
                Text(
                    SimpleModeNoticeText.BODY,
                    Modifier.weight(1f).padding(top = 12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface,
                )
                androidx.compose.material3.IconButton(onClick = onClose, modifier = Modifier.size(48.dp)) {
                    androidx.compose.material3.Icon(Icons.Outlined.Close, contentDescription = "Закрыть", tint = scheme.onSurfaceVariant)
                }
            }
            androidx.compose.material3.TextButton(
                onClick = onSettings,
                modifier = Modifier.align(Alignment.End).sizeIn(minHeight = 48.dp),
            ) { Text(SimpleModeNoticeText.ACTION) }
        }
    }
}

internal object SimpleModeNoticeText {
    const val BODY = "Упрощённый режим включён для плавной работы на этом устройстве.\n" +
        "Выключить его можно в разделе «Настройки» → «Интерфейс»."
    const val ACTION = "Открыть настройки"
}

// Full-screen screenshot tests also freeze the wall clock used by the session and network details.
internal var homeTimeOverride: Long? = null
internal fun homeTimeMillis(): Long = homeTimeOverride ?: System.currentTimeMillis()

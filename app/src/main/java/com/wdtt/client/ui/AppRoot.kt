package com.wdtt.client.ui

import kotlin.math.roundToInt
import kotlinx.coroutines.flow.collectLatest
import com.wdtt.client.ui.welcome.WelcomeShow
import com.wdtt.client.ui.welcome.underWelcome
import com.wdtt.client.ui.welcome.welcomeOver
import androidx.compose.foundation.layout.ime
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import com.wdtt.client.ui.components.surface.glassBackdropSource
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.runtime.collectAsState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer
import com.wdtt.client.SettingsStore
import com.wdtt.client.report.recordTaps
import com.wdtt.client.ui.components.layout.ArdttBackdrop
import com.wdtt.client.ui.components.layout.ArdttNavItem
import com.wdtt.client.ui.components.layout.ArdttNavigationBar

internal object Routes {
    const val HOME = "tunnel"
    const val PROFILES = "profiles"
    const val APPS = "exceptions"
    const val SETTINGS = "settings"
}

/** The other screens are made this long after the start, one every [KEEP_PAGES_STEP_MS]. */
internal const val KEEP_PAGES_AFTER_MS = 2000L
internal const val KEEP_PAGES_STEP_MS = 300L

@Composable
fun AppRoot(settingsStore: SettingsStore) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lite = androidx.compose.runtime.remember { com.wdtt.client.lite.LiteSettings(context) }
    val startup = com.wdtt.client.lite.StartupSettings
    val simpleSaved by lite.simpleMode.collectAsState(null)
    val simple = simpleSaved ?: startup.simpleMode ?: false
    val glassOn = !simple
    var route by rememberSaveable { mutableStateOf(Routes.HOME) }
    var openInterface by rememberSaveable { mutableStateOf(false) }
    val pageOrder = listOf(Routes.HOME, Routes.PROFILES, Routes.APPS, Routes.SETTINGS)
    val pager = androidx.compose.foundation.pager.rememberPagerState(initialPage = pageOrder.indexOf(route).coerceAtLeast(0)) { pageOrder.size }
    // Position of the tab bar droplet, in tabs; the page strip is kept at the same place.
    var dropletPos by androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(pageOrder.indexOf(route).coerceAtLeast(0).toFloat()) }
    // Keep visited screens in the pager, including their drafts and ongoing operations.
    // In simple mode the other pages are empty until the first visit.
    var keptPages by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(simple) {
        welcomeOver()
        if (simple) {
            keptPages = pageOrder.lastIndex
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(KEEP_PAGES_AFTER_MS)
        while (keptPages < pageOrder.size - 1) {
            keptPages++
            kotlinx.coroutines.delay(KEEP_PAGES_STEP_MS)
        }
    }
    // A jump over several tabs after a tap: while the droplet travels, the screen left and
    // the chosen one slide side by side as neighbours do (see TabJump), instead of the
    // strip sliding through every screen on the way.
    var jumpTo by androidx.compose.runtime.remember { mutableStateOf<Int?>(null) }
    var jump by androidx.compose.runtime.remember { mutableStateOf<TabJump?>(null) }
    androidx.compose.runtime.LaunchedEffect(pager) {
        androidx.compose.runtime.snapshotFlow { dropletPos to jumpTo }.collect { (p, to) ->
            if (to != null) {
                val target = to.coerceIn(0, pageOrder.size - 1)
                val held = jump
                if (held?.to == target) return@collect
                val next = TabJump.toward(target, p, held, keptPages)
                // The strip and the shift change together: no frame shows one without the other.
                pager.scrollToPage(next?.from ?: target)
                jump = next
                return@collect
            }
            val page = kotlin.math.round(p).toInt().coerceIn(0, pageOrder.size - 1)
            pager.scrollToPage(page, (p - page).coerceIn(-0.5f, 0.5f))
            jump = null
        }
    }
    val update by com.wdtt.client.lite.AppUpdate.available.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) {
        // The version the update notification told about is installed: the notice goes.
        val told = com.wdtt.client.lite.LiteSettings(context).updateToldFor()
        if (told != null && !com.wdtt.client.lite.AppUpdate.isNewer(com.wdtt.client.lite.AppUpdate.installedVersion(context), told)) {
            com.wdtt.client.lite.UpdateNoticeWorker.clear(context)
        }
        com.wdtt.client.lite.AppUpdate.checkIfDue(context)
    }
    // A newer version found at the start is offered once per run of the app. «Скачать»
    // leads to «Обновления» in the settings, where it is downloaded and installed.
    var updateOffer by androidx.compose.runtime.remember { mutableStateOf<com.wdtt.client.lite.AppUpdate.Release?>(null) }
    androidx.compose.runtime.LaunchedEffect(Unit) {
        val found = kotlinx.coroutines.withTimeoutOrNull(com.wdtt.client.lite.AppUpdate.LaunchOffer.WINDOW_MS) {
            androidx.compose.runtime.snapshotFlow { update }.first { it != null }
        } ?: return@LaunchedEffect
        if (com.wdtt.client.lite.AppUpdate.LaunchOffer.claim()) updateOffer = found
    }
    updateOffer?.takeIf { !WelcomeShow.open && !com.wdtt.client.lite.StartupSettings.loading }?.let { release ->
        com.wdtt.client.ui.components.surface.ArdttDialog(
            title = "Доступно обновление",
            onDismissRequest = { updateOffer = null },
            confirmAction = com.wdtt.client.ui.components.surface.ArdttDialogAction("Скачать", onClick = {
                updateOffer = null
                route = Routes.SETTINGS
                com.wdtt.client.MainActivity.pendingUpdates.value = true
            }),
            dismissAction = com.wdtt.client.ui.components.surface.ArdttDialogAction("Позже", onClick = { updateOffer = null }),
        ) {
            androidx.compose.material3.Text(
                "Доступна версия ${release.version}.",
                style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
            )
            val brief = androidx.compose.runtime.remember(release) { com.wdtt.client.lite.ReleaseNotes.brief(release.notes, limit = 4) }
            if (brief.isNotEmpty()) {
                androidx.compose.material3.Text(
                    brief.joinToString("\n"),
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
    // Only prefetch the list for the full interface. AppsScreen also refreshes it on entry.
    androidx.compose.runtime.LaunchedEffect(simple) {
        com.wdtt.client.ui.apps.InstalledApps.setSimpleMode(simple)
        if (simple) return@LaunchedEffect
        welcomeOver()
        kotlinx.coroutines.delay(1500)
        com.wdtt.client.ui.apps.InstalledApps.refresh(context)
    }
    val glassLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
    val backdrop = androidx.compose.runtime.remember(glassLayer) { com.wdtt.client.ui.components.surface.GlassBackdrop(glassLayer) }
        .takeIf { glassOn && com.wdtt.client.ui.components.surface.LiquidGlass.supported }
    // Stay quiet until the saved preference is known, including on a cold start.
    val hapticsOn by lite.haptics.collectAsState(false)
    // Motion in the background (the dot waves): not with the system's animations off or in
    // battery saver.
    val animationsOn = androidx.compose.runtime.remember {
        android.provider.Settings.Global.getFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f) > 0f
    }
    val powerSave = com.wdtt.client.ui.motion.rememberPowerSave()
    val appHaptics = com.wdtt.client.ui.motion.rememberAppHaptics(hapticsOn)
    // Read outside the composition: while the slider is dragged only the glass is drawn again.
    androidx.compose.runtime.remember(backdrop) {
        backdrop?.transparency = startup.glassTransparency ?: com.wdtt.client.lite.LiteSettings.DEFAULT_GLASS_TRANSPARENCY
    }
    androidx.compose.runtime.LaunchedEffect(backdrop) {
        lite.glassTransparency.collect { backdrop?.transparency = it; startup.keep(glassTransparency = it) }
    }
    // The glass rim takes the colour of the power level, like the connect button;
    // only the maximum level keeps the rainbow.
    val powerSaved by lite.powerLevel.collectAsState(null)
    val power = powerSaved ?: startup.powerLevel ?: com.wdtt.client.lite.PowerLevel.Default
    // What is read here is what a screen made again later starts from (see StartupSettings).
    androidx.compose.runtime.LaunchedEffect(powerSaved, simpleSaved) {
        startup.keep(powerLevel = powerSaved, simpleMode = simpleSaved)
    }
    val rimTarget = com.wdtt.client.ui.home.levelColors(
        if (power == com.wdtt.client.lite.PowerLevel.Maximum) com.wdtt.client.lite.PowerLevel.Balanced else power,
    ).accent
    val rimColor by androidx.compose.animation.animateColorAsState(rimTarget, label = "rim")
    backdrop?.rim = if (power == com.wdtt.client.lite.PowerLevel.Maximum) null else rimColor
    val items = listOf(
        // Tab icons; the motions follow the routes (key turn, folder lift,
        // filter slide, gear half turn).
        ArdttNavItem(Routes.HOME, "Главная", Icons.Outlined.VpnKey),
        ArdttNavItem(Routes.PROFILES, "Профили", Icons.Outlined.Folder),
        ArdttNavItem(Routes.APPS, "Обход", Icons.Outlined.FilterList),
        ArdttNavItem(Routes.SETTINGS, "Настройки", Icons.Outlined.Settings, dot = update != null),
    )
    // A link or file opened from another app is imported on the profiles tab.
    val incoming by com.wdtt.client.MainActivity.pendingFileUri
    androidx.compose.runtime.LaunchedEffect(incoming) { if (incoming != null) route = Routes.PROFILES }
    // The update notification opens the settings at «Обновления» (see SettingsScreen).
    val openUpdates by com.wdtt.client.MainActivity.pendingUpdates
    val report by com.wdtt.client.MainActivity.pendingReport
    androidx.compose.runtime.LaunchedEffect(openUpdates, report) { if (openUpdates || report != null) route = Routes.SETTINGS }
    androidx.compose.runtime.CompositionLocalProvider(
        androidx.compose.material3.LocalContentColor provides androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
    ) {
    val measuredShape = com.wdtt.client.ui.components.layout.rememberScreenShape()
    // Off: as if the corners were unknown, everything keeps its usual shape.
    val screenShape = if (glassOn) measuredShape else com.wdtt.client.ui.components.layout.ScreenShape.Unknown
    // New Year: wakes up only from 31 December to 8 January.
    // Santa's train goes while the connection is on or being made, not while it is paused.
    val tunnelOn by com.wdtt.client.TunnelManager.running.collectAsState()
    val tunnelConnecting by com.wdtt.client.TunnelManager.isConnecting.collectAsState()
    val tunnelReconnecting by com.wdtt.client.TunnelManager.isReconnecting.collectAsState()
    val tunnelPaused by com.wdtt.client.TunnelManager.trustedPause.collectAsState()
    val travelling = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    travelling.value = tunnelPaused == null && (tunnelOn || tunnelConnecting || tunnelReconnecting)
    val festive = com.wdtt.client.ui.festive.rememberFestive(power, travelling, still = powerSave || simple)
    // Switches and the settings lens take the colour of the power level; it flows on a change.
    val recording by com.wdtt.client.report.ReportRecorder.state.collectAsState()
    val levelAccent = com.wdtt.client.ui.home.switchAccent(power, festive.active)
    // Headings, buttons, links and the light of the normal mode.
    val darkNow = com.wdtt.client.ui.theme.isDarkSurface()
    val levelLook = androidx.compose.runtime.remember(power, darkNow, festive.active) {
        com.wdtt.client.ui.theme.LevelLook.of(power, darkNow, festive.active)
    }
    androidx.compose.runtime.CompositionLocalProvider(
        com.wdtt.client.ui.festive.LocalFestive provides festive,
        com.wdtt.client.ui.motion.LocalPowerSave provides powerSave,
        com.wdtt.client.ui.components.layout.LocalScreenShape provides screenShape,
        com.wdtt.client.ui.components.layout.LocalBarDocked provides !glassOn,
        LocalSimpleMode provides simple,
        com.wdtt.client.ui.home.LocalIslandRoom provides com.wdtt.client.ui.home.islandRoom(
            com.wdtt.client.report.ReportSender.available && recording is com.wdtt.client.report.ReportRecorder.State.On,
        ),
        com.wdtt.client.ui.theme.LocalLevelLook provides levelLook,
        com.wdtt.client.ui.components.surface.LocalGlassBackdrop provides backdrop,
        com.wdtt.client.ui.motion.LocalAppHaptics provides appHaptics,
        androidx.compose.ui.platform.LocalHapticFeedback provides androidx.compose.runtime.remember(appHaptics) { com.wdtt.client.ui.motion.SettingAwareHapticFeedback(appHaptics) },
    ) {
    Box(Modifier.fillMaxSize().recordTaps()) {
        // Everything under the tab bar is recorded once per frame for the glass to refract.
        Box(Modifier.fillMaxSize().underWelcome().glassBackdropSource(backdrop)) {
        ArdttBackdrop(
            Modifier.fillMaxSize(), level = power, animate = !simple && animationsOn && !powerSave && !WelcomeShow.covers,
            lit = glassOn && tunnelOn && !tunnelConnecting && tunnelPaused == null,
        )
        // From the button: only where it is.
        if (route == Routes.HOME) com.wdtt.client.ui.home.ConnectWaveLayer(Modifier.fillMaxSize())
        // The screens are pages of one strip that follows the droplet of the tab bar: drag
        // the droplet and the screens slide along with it; a tap moves both together. The
        // content itself does not swipe between screens (lists and sliders keep the gesture).
        // The screens stay composed once made (see LocalScreenShown): a tab opens as it was
        // left, at once, instead of being made again from default values in front of the user.
        // The full interface prepares the others one by one a little after the start.
        androidx.compose.foundation.pager.HorizontalPager(
            state = pager,
            userScrollEnabled = false,
            key = { pageOrder[it] },
            beyondViewportPageCount = keptPages,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val shown by androidx.compose.runtime.remember(page) {
                androidx.compose.runtime.derivedStateOf {
                    kotlin.math.abs(pager.currentPage + pager.currentPageOffsetFraction - page) < 0.999f || jump?.to == page
                }
            }
            var visited by androidx.compose.runtime.remember { mutableStateOf(false) }
            if (simple && !shown && !visited) return@HorizontalPager
            // A screen that goes out of view gives up the keyboard (the search of «Обход»).
            val focus = androidx.compose.ui.platform.LocalFocusManager.current
            var wasShown by androidx.compose.runtime.remember { mutableStateOf(false) }
            androidx.compose.runtime.LaunchedEffect(shown) {
                if (shown) visited = true
                if (!shown && wasShown) focus.clearFocus()
                wasShown = shown
            }
            val presence: () -> Float = androidx.compose.runtime.remember(page) {
                {
                    val at = page - pager.currentPage - pager.currentPageOffsetFraction + (jump?.shift(page, dropletPos) ?: 0f)
                    1f - kotlin.math.abs(at)
                }
            }
            androidx.compose.runtime.CompositionLocalProvider(
                com.wdtt.client.ui.motion.LocalScreenShown provides (shown && !WelcomeShow.covers),
                com.wdtt.client.ui.components.surface.LocalPagePresence provides presence,
            ) {
            com.wdtt.client.ui.components.control.LevelAccent(levelAccent, shown) {
            // During a jump the screen left and the chosen one are moved side by side (read
            // in the layer: the droplet's travel only redraws them).
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { translationX = (jump?.shift(page, dropletPos) ?: 0f) * size.width },
            ) {
            when (pageOrder[page]) {
                Routes.HOME -> Box(Modifier.fillMaxSize()) {
                    com.wdtt.client.ui.home.HomeScreen(
                        settingsStore = settingsStore,
                        onOpenProfiles = { route = Routes.PROFILES },
                        onOpenSettings = { route = Routes.SETTINGS },
                    )
                    // New Year, maximum level: one garland across the top of the main screen,
                    // under the status bar; it slides away with the screen.
                    com.wdtt.client.ui.festive.TopGarland(
                        Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .windowInsetsPadding(androidx.compose.foundation.layout.WindowInsets.statusBars)
                            .padding(top = com.wdtt.client.ui.home.LocalIslandRoom.current)
                            .height(18.dp),
                    )
                }
                // Wide windows: lists and settings in one column in the middle (Adaptive).
                Routes.PROFILES -> com.wdtt.client.ui.components.layout.AdaptiveColumn { com.wdtt.client.ui.profiles.ProfilesScreen(settingsStore) }
                Routes.SETTINGS -> com.wdtt.client.ui.components.layout.AdaptiveColumn {
                    com.wdtt.client.ui.home.SettingsScreen(openInterface, onOpenBypass = { route = Routes.APPS }) { openInterface = false }
                }
                else -> com.wdtt.client.ui.components.layout.AdaptiveColumn { com.wdtt.client.ui.apps.AppsScreen(settingsStore) }
            }
            }
            }
            }
        }
        }
        val level = power
        val levelColors = com.wdtt.client.ui.home.levelColors(level)
        // The tab chosen by hand, not by a link or a notification.
        var tapped by androidx.compose.runtime.remember { mutableStateOf<String?>(null) }
        // The tab bar's height, for the notice that floats just above it.
        var barHeight by androidx.compose.runtime.remember { mutableStateOf(0) }
        ArdttNavigationBar(
            items = items,
            selectedRoute = route,
            onSelect = { route = it; tapped = it },
            onPosition = { dropletPos = it },
            onJump = { jumpTo = it },
            modifier = Modifier.align(Alignment.BottomCenter).underWelcome().onSizeChanged { barHeight = it.height },
            accent = when (level) {
                com.wdtt.client.lite.PowerLevel.Stable -> com.wdtt.client.ui.components.layout.NavAccent.Plain
                com.wdtt.client.lite.PowerLevel.Balanced -> com.wdtt.client.ui.components.layout.NavAccent.Sheen(levelColors.accent)
                // New Year: garland lights instead of the neon, the tab glints warm.
                com.wdtt.client.lite.PowerLevel.Maximum -> if (festive.active) com.wdtt.client.ui.components.layout.NavAccent.Sheen(levelColors.accent)
                    else com.wdtt.client.ui.components.layout.NavAccent.Neon(levelColors.letters)
            },
        )
        // Simple mode turned on for a weak device: told once, on the main screen.
        val noticePending by lite.simpleModeNotice.collectAsState(false)
        val noticeScope = androidx.compose.runtime.rememberCoroutineScope()
        if (noticePending && !glassOn && route == Routes.HOME) {
            com.wdtt.client.ui.home.SimpleModeNotice(
                onClose = { noticeScope.launch { lite.dismissSimpleModeNotice() } },
                onSettings = {
                    noticeScope.launch { lite.dismissSimpleModeNotice() }
                    openInterface = true
                    route = Routes.SETTINGS
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .widthIn(max = 460.dp)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = with(androidx.compose.ui.platform.LocalDensity.current) { barHeight.toDp() } + 8.dp),
            )
        }
        // The film about a tab opens by itself the first time it is chosen, once its screen has
        // come: by a tap, or by the droplet held over the tab — the screen is there already,
        // though the tab is chosen only when the finger is lifted.
        var guideOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
        androidx.compose.runtime.LaunchedEffect(Unit) {
            androidx.compose.runtime.snapshotFlow {
                val near = dropletPos.roundToInt().coerceIn(0, items.lastIndex)
                // Off the chosen tab the droplet stands only under a finger.
                val held = items[near].route.takeIf { it != route && kotlin.math.abs(dropletPos - near) < 0.2f }
                held ?: route.takeIf { it == tapped }
            }.collectLatest { shown ->
                val key = com.wdtt.client.ui.home.guideOfTab(shown) ?: return@collectLatest
                if (!com.wdtt.client.lite.StartupSettings.films) return@collectLatest
                kotlinx.coroutines.delay(600)
                if (lite.takeGuide(key)) guideOpen = key
            }
        }
        com.wdtt.client.ui.home.GuideByKey(guideOpen) { guideOpen = null }
        com.wdtt.client.ui.festive.SnowfallOverlay(Modifier.fillMaxSize())
        if (WelcomeShow.open) {
            val scene = WelcomeShow.scene()
            scene.home = power.ordinal / 2f
            com.wdtt.client.ui.welcome.WelcomeFilm(scene, onTime = WelcomeShow::keep) { WelcomeShow.end() }
        }
        // The recording for the developer: its island, the report, the offer after a crash.
        com.wdtt.client.ui.home.ReportLayer(items.first { it.route == route }.label)
    }
    }
}
}

internal val LocalSimpleMode = androidx.compose.runtime.staticCompositionLocalOf { false }

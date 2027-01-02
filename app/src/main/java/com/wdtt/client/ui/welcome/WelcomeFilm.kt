package com.wdtt.client.ui.welcome

import kotlinx.coroutines.flow.first
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.wdtt.client.ConnectionPipelineState
import com.wdtt.client.lite.ConnectionStages
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.lite.SubscriptionTone
import com.wdtt.client.ui.LocalSimpleMode
import com.wdtt.client.ui.components.layout.ArdttBottomChrome
import com.wdtt.client.ui.components.layout.ArdttNavItem
import com.wdtt.client.ui.components.layout.ArdttNavigationBar
import com.wdtt.client.ui.components.layout.LocalBarDocked
import com.wdtt.client.ui.components.layout.NavAccent
import com.wdtt.client.ui.components.surface.GlassBackdrop
import com.wdtt.client.ui.components.surface.LiquidGlass
import com.wdtt.client.ui.components.surface.LocalGlassBackdrop
import com.wdtt.client.ui.components.surface.glassBackdropSource
import com.wdtt.client.ui.home.BADGE_TOUCH
import com.wdtt.client.ui.home.BrandTitle
import com.wdtt.client.ui.home.ButtonBeat
import com.wdtt.client.ui.home.ButtonSizes
import com.wdtt.client.ui.home.ConnectButton
import com.wdtt.client.ui.home.HomeColumn
import com.wdtt.client.ui.home.HomeSlot
import com.wdtt.client.ui.home.LightWander
import com.wdtt.client.ui.home.MenuWidth
import com.wdtt.client.ui.home.NOTCHES
import com.wdtt.client.ui.home.PowerCard
import com.wdtt.client.ui.home.PowerCardLift
import com.wdtt.client.ui.home.ProfileChip
import com.wdtt.client.ui.home.ProfileLine
import com.wdtt.client.ui.home.StatsRow
import com.wdtt.client.ui.home.StatusLine
import com.wdtt.client.ui.home.TermColors
import com.wdtt.client.ui.home.ToneColors
import com.wdtt.client.ui.home.Traffic
import com.wdtt.client.ui.home.TunnelUiState
import com.wdtt.client.ui.home.feelStop
import com.wdtt.client.ui.home.levelColors
import com.wdtt.client.ui.home.notchStrength
import com.wdtt.client.ui.home.switchAccent
import com.wdtt.client.ui.motion.AppHaptics
import com.wdtt.client.ui.motion.Haptic
import com.wdtt.client.ui.motion.LocalAppHaptics
import com.wdtt.client.ui.motion.LocalScreenShown
import com.wdtt.client.ui.theme.LevelLook
import com.wdtt.client.ui.theme.LocalLevelLook
import com.wdtt.client.ui.theme.isDarkSurface
import com.wdtt.client.ui.theme.liteCardColor
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * The welcome film over the whole application: whether it is on, and its time, which a window made
 * again keeps. Only the time: the [Scene] itself holds the places of one window, and shared by two
 * of them it closed the application (1.6.1b №27).
 */
internal object WelcomeShow {
    var open by mutableStateOf(false)
        private set
    /** Nothing under the film is seen, so nothing under it is drawn. */
    var covers by mutableStateOf(false)
    var time = 0f
        private set
    /** Counts the starts: each one is a new film. */
    private var run by mutableIntStateOf(0)

    fun start() { time = 0f; run++; covers = false; open = true }
    fun end() { open = false; covers = false }
    fun keep(at: Float) { time = at }

    /** The scene of this window, at the time the film has come to. */
    @Composable
    fun scene(): Scene = remember(run) { Scene().also { it.time = time } }

    const val TITLE = "Приветствие"
}

/** Other startup prompts wait for both the film and the optional phone permission result. */
internal suspend fun welcomeOver() {
    val startup = com.wdtt.client.lite.StartupSettings
    androidx.compose.runtime.snapshotFlow { startup.loading || WelcomeShow.open }.first { !it }
}

/** Does not draw what the film covers whole. */
internal fun Modifier.underWelcome() = drawWithContent { if (!WelcomeShow.covers) drawContent() }

/**
 * The welcome film: the logo, the tower with the services, a flight over the main screen that
 * works by itself. The main screen in it is the real one — the same elements with the same motion
 * and vibration, only the data are made up — so it looks as the application does on this device,
 * in its theme. At the end it lies where the real screen is and melts into it.
 */
@Composable
internal fun WelcomeFilm(
    scene: Scene,
    /** false — the time is set from outside (pictures). */
    running: Boolean = true,
    onTime: (Float) -> Unit = {},
    onEnd: () -> Unit,
) {
    val density = LocalDensity.current
    val haptics = LocalAppHaptics.current
    val scope = rememberCoroutineScope()
    val beat = remember { ButtonBeat(scope) }
    val fade = remember { Animatable(1f) }
    val end by rememberUpdatedState(onEnd)
    // The main screen is made before the film starts, a frame after its window.
    var made by remember { mutableStateOf(!running) }
    if (running) LaunchedEffect(scene) {
        withFrameNanos { }; made = true
        repeat(3) { withFrameNanos { } }
        WelcomeShow.covers = true
        var last = withFrameNanos { it }
        while (scene.time < Story.END) {
            val was = scene.time
            withFrameNanos { now ->
                // A slow frame does not make the film jump.
                scene.time += ((now - last) / 1e9f).coerceIn(0f, 0.1f)
                last = now
            }
            onTime(scene.time)
            feel(was, scene.time, haptics, beat)
            if (scene.time >= Story.MELT) WelcomeShow.covers = false
        }
        end()
    }
    fun skip() {
        if (fade.targetValue == 0f) return
        WelcomeShow.covers = false
        scope.launch { fade.animateTo(0f, tween(350)); end() }
    }
    BackHandler(enabled = running) { skip() }

    val context = LocalContext.current
    val dark = isDarkSurface()
    val scheme = MaterialTheme.colorScheme
    val amber = ToneColors.Warn
    val coin = amber.copy(alpha = 0.16f).compositeOver(liteCardColor())
    val art = remember(scene, dark, scheme.background) {
        WelcomeArt(context.applicationContext, scene, dark, scheme.background.toArgb(), coin.toArgb(), amber.toArgb())
    }
    val wander = remember { LightWander() }
    var chip by remember { mutableStateOf(Rect.Zero) }
    Box(
        Modifier
            .fillMaxSize()
            .graphicsLayer { alpha = fade.value * (1f - Story.melted(scene.time)) }
            .onSizeChanged { scene.width = it.width.toFloat(); scene.height = it.height.toFloat(); scene.density = density.density }
            .onPlaced { scene.root = it },
    ) {
        Box(Modifier.fillMaxSize().clearAndSetSemantics {}) {
            CompositionLocalProvider(LocalScene provides scene) {
                FilmLook(scene, art) {
                    Box(Modifier.fillMaxSize().drawBehind { art.back(drawContext.canvas.nativeCanvas, wander.angle) })
                    val home by remember { derivedStateOf { scene.time > Story.HOME } }
                    if (made) CompositionLocalProvider(LocalScreenShown provides home) {
                        // One fade for the whole screen; nothing of it is drawn before.
                        Box(Modifier.fillMaxSize().graphicsLayer { alpha = Story.homeShown(scene.time) }) {
                            FilmHome(scene, wander, beat) { chip = it }
                        }
                    }
                    Box(Modifier.fillMaxSize().drawBehind { art.tower(drawContext.canvas.nativeCanvas) })
                    FilmMenu(scene, chip)
                    Box(Modifier.fillMaxSize().drawBehind { art.logo(drawContext.canvas.nativeCanvas) })
                }
            }
            val large = with(LocalConfiguration.current) { Story.sceneScale(screenWidthDp.toFloat(), screenHeightDp.toFloat()) }.coerceAtLeast(0.9f)
            Text(
                "Белые списки",
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    // Under the services on a low screen (a head unit) too.
                    .padding(bottom = if (LocalConfiguration.current.screenHeightDp < 560) 28.dp else 76.dp)
                    .graphicsLayer {
                        val t = scene.time
                        alpha = pt(t, 5.2f, 5.45f) * (1f - pt(t, 7.35f, 7.6f))
                        translationY = (1f - alpha) * 14.dp.toPx()
                    },
                color = Color.White, fontSize = (25 * large).sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
            )
        }
        // The film presses its buttons by itself: a finger reaches neither them nor what is under the film.
        Box(Modifier.fillMaxSize().pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } })
        SkipButton(scene, Modifier.align(Alignment.TopEnd)) { skip() }
    }
}

@Composable
private fun SkipButton(scene: Scene, modifier: Modifier, onSkip: () -> Unit) {
    val there by remember { derivedStateOf { scene.time < Story.SKIP_END } }
    if (!there) return
    Box(
        modifier
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(top = 4.dp, end = 8.dp)
            .graphicsLayer { alpha = pt(scene.time, 0.2f, 0.6f) * (1f - pt(scene.time, Story.SKIP_END - 0.5f, Story.SKIP_END)) }
            .clip(RoundedCornerShape(24.dp))
            .clickable(role = Role.Button, onClick = onSkip)
            .heightIn(min = 48.dp)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "Пропустить",
            Modifier
                .background(Color(0xD9151C2C), RoundedCornerShape(18.dp))
                .border(1.dp, Color(0x33FFFFFF), RoundedCornerShape(18.dp))
                .padding(horizontal = 18.dp, vertical = 8.dp),
            color = Color(0xFFE6ECFA), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
        )
    }
}

/** The colours of the level the film stands at, as the application gives them to its screens. */
@Composable
private fun FilmLook(scene: Scene, art: WelcomeArt, content: @Composable BoxScope.() -> Unit) {
    val level by remember { derivedStateOf { Story.level(scene.time, scene.home) } }
    val dark = isDarkSurface()
    val look = remember(level, dark) { LevelLook.of(level, dark, festive = false) }
    val layer = rememberGraphicsLayer()
    val glass = remember(layer) { GlassBackdrop(layer).apply { transparency = LiteSettings.DEFAULT_GLASS_TRANSPARENCY } }
        .takeIf { LiquidGlass.supported }
    glass?.rim = if (level == PowerLevel.Maximum) null else levelColors(level).accent
    CompositionLocalProvider(
        LocalLevelLook provides look,
        LocalSimpleMode provides false,
        LocalBarDocked provides false,
        LocalGlassBackdrop provides glass,
        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
        com.wdtt.client.ui.festive.LocalFestive provides com.wdtt.client.ui.festive.FestiveState.Off,
    ) {
        com.wdtt.client.ui.components.control.LevelAccent(switchAccent(level, false), true) {
            Box(Modifier.fillMaxSize()) {
                // What the glass of the tab bar shows through: the wall alone, covered by the film itself.
                Box(Modifier.fillMaxSize().glassBackdropSource(glass)) {
                    Box(Modifier.fillMaxSize().drawBehind { drawRect(Color(art.homeWall())) })
                }
                content()
            }
        }
    }
}

private fun plane(name: String, at: (Scene.(Place) -> Unit)? = null): Plane {
    val z = WelcomeArt.DEPTHS.getValue(name)
    return Plane { p -> p.z = z * depth; at?.invoke(this, p) }
}

/** The main screen of the film: the real elements, each on a plane of its own. */
@Composable
private fun BoxScope.FilmHome(scene: Scene, wander: LightWander, beat: ButtonBeat, onChip: (Rect) -> Unit) {
    val state by remember { derivedStateOf { Story.tunnel(scene.time) } }
    val level by remember { derivedStateOf { Story.level(scene.time, scene.home) } }
    val pressed by remember { derivedStateOf { Story.pressed(scene.time) } }
    val held by remember { derivedStateOf { Story.held(scene.time) } }
    val chosen by remember { derivedStateOf { scene.time >= Story.PICK + 0.3f } }
    val stage by remember { derivedStateOf { Story.stage(scene.time) } }
    val pos = remember { Animatable(Story.knob(scene.time, scene.home)) }
    LaunchedEffect(Unit) { snapshotFlow { Story.knob(scene.time, scene.home) }.collect { pos.snapTo(it) } }
    val header = remember { plane("chip") }
    val button = remember {
        plane(Story.CONNECT_BUTTON) { p ->
            val t = time
            val down = pt(t, Story.PRESS, Story.PRESS + 0.3f) * (1f - pt(t, Story.CONNECT, Story.CONNECT + 0.35f) * 0.45f) * (1f - pt(t, Story.ON - 0.02f, Story.ON + 0.12f)) +
                pt(t, Story.OFF - 0.3f, Story.OFF) * (1f - pt(t, Story.OFF + 0.04f, Story.OFF + 0.36f))
            val pulse = exp(-((t - Story.ON - 0.12f) / 0.13f).let { it * it })
            p.z += (8f * pulse - 14f * down) * depth
        }
    }
    val status = remember { plane("status") }
    val stats = remember { plane("stats") }
    val card = remember { plane("card") }
    val tabs = remember { plane("tabs") }
    val wide = com.wdtt.client.ui.components.layout.Adaptive.wide()
    val core = with(LocalDensity.current) { 156.dp.toPx() }
    CompositionLocalProvider(LocalFilmPress provides pressed) {
        HomeColumn(
            sizes = ButtonSizes.Eclipse, wide = wide, stats = state == TunnelUiState.On,
            // As on the main screen: at the end the one lies over the other.
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState(), enabled = false)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = com.wdtt.client.ui.home.LocalIslandRoom.current)
                .padding(horizontal = 16.dp)
                .padding(top = 20.dp, bottom = ArdttBottomChrome.navigationReserve() + if (wide) 16.dp else 6.dp),
        ) {
            Row(
                Modifier.on(header).then(if (wide) Modifier else Modifier.widthIn(max = 460.dp)).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                BrandTitle({ pos.value }, Modifier.padding(start = 6.dp, end = 8.dp).wrapContentHeight())
                Box(
                    Modifier.weight(1f).wrapContentWidth(Alignment.End).onPlaced { c ->
                        scene.find(c)?.let(onChip)
                    },
                ) {
                    // The chip is seen 36 dp high of the 48 that can be pressed.
                    Box(Modifier.matchParentSize().padding(vertical = 6.dp).spot(scene, "chip"))
                    ProfileChip(
                        name = if (chosen) "Работа" else "Дом", value = if (chosen) "16 дней" else "23 дня",
                        tone = SubscriptionTone.Normal, daysLeft = if (chosen) 16 else 23, onChoose = {}, onClick = {},
                    )
                }
                Box(Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.NotificationsNone, contentDescription = null)
                }
            }
            ConnectButton(
                state, { pos.value }, {},
                Modifier.on(button).onPlaced { c ->
                    val at = scene.find(c) ?: return@onPlaced
                    scene.spots[Story.CONNECT_BUTTON] = at
                    // The button is scaled to its place: so is its disc.
                    scene.spots[Story.CONNECT_BUTTON + ".core"] = Rect(Offset.Zero, Size(core * at.width / c.size.width.coerceAtLeast(1), 1f))
                },
                stages = stageView(state, stage), wander = wander, beat = beat,
            )
            Box(Modifier.on(status)) { StatusLine(state, level, stageView(state, stage)) }
            Box(Modifier.layoutId(HomeSlot.Badge).size(BADGE_TOUCH).spot(scene, "badge"))
            val since = remember { System.currentTimeMillis() - SESSION_MS }
            Box(Modifier.on(stats)) {
                StatsRow(
                    visible = state == TunnelUiState.On, sinceMs = since,
                    traffic = Traffic(604.0, 57.0, downActive = state == TunnelUiState.On, upActive = false),
                    arrowColor = levelColors(level).accent, ping = 26, onOpen = {},
                )
            }
            CompositionLocalProvider(LocalPlane provides card) {
                PowerCard(
                    level = level, locked = state != TunnelUiState.Off, onLevelChange = {}, pos = pos, held = held,
                    modifier = Modifier
                        .widthIn(max = 460.dp)
                        .layout { measurable, constraints ->
                            val p = measurable.measure(constraints)
                            val up = PowerCardLift.roundToPx()
                            layout(p.width, (p.height - up).coerceAtLeast(0)) { p.place(0, -up) }
                        }
                        .spot(scene, "card")
                        .on(card),
                )
            }
        }
        ArdttNavigationBar(
            items = FilmTabs, selectedRoute = FilmTabs.first().route, onSelect = {},
            modifier = Modifier.align(Alignment.BottomCenter).on(tabs).spot(scene, "tabs"),
            accent = when (level) {
                PowerLevel.Stable -> NavAccent.Plain
                PowerLevel.Balanced -> NavAccent.Sheen(levelColors(level).accent)
                PowerLevel.Maximum -> NavAccent.Neon(levelColors(level).letters)
            },
        )
    }
}

private const val SESSION_MS = 3_723_000L

private fun stageView(state: TunnelUiState, stage: Int) = if (state != TunnelUiState.Connecting) null else ConnectionPipelineState().stepsToShow().let { steps ->
    ConnectionStages.view(ConnectionPipelineState(current = steps[stage], completed = steps.take(stage).toSet(), visible = true))
}

private val FilmTabs = listOf(
    ArdttNavItem("home", "Главная", Icons.Outlined.VpnKey),
    ArdttNavItem("profiles", "Профили", Icons.Outlined.Folder),
    ArdttNavItem("apps", "Обход", Icons.Outlined.FilterList),
    ArdttNavItem("settings", "Настройки", Icons.Outlined.Settings),
)

/** The list of profiles under the chip, as [com.wdtt.client.ui.home.ProfileMenu] shows it. */
@Composable
private fun FilmMenu(scene: Scene, chip: Rect) {
    val on by remember { derivedStateOf { scene.time > Story.HOME && scene.time < Story.MENU_END } }
    if (!on) return
    val picked by remember { derivedStateOf { scene.time >= Story.PICK } }
    val menu = remember {
        Plane { p -> val v = Story.menu(time); p.z = 42f * depth; p.alpha = v; p.scale = mix(0.86f, 1f, v); p.dy = -22f * (1f - v) }
    }
    Column(
        Modifier
            .offset { IntOffset((chip.right - MenuWidth.toPx()).roundToInt(), (chip.bottom + 4.dp.toPx()).roundToInt()) }
            .on(menu)
            .width(MenuWidth)
            .shadow(8.dp, RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLowest, RoundedCornerShape(20.dp))
            .padding(horizontal = 6.dp, vertical = 8.dp),
    ) {
        for ((i, p) in listOf("Дом" to 23, "Работа" to 16, "Дача" to 28).withIndex()) {
            ProfileLine(
                p.first, com.wdtt.client.lite.SubscriptionText.days(p.second.toLong()),
                TermColors.of(SubscriptionTone.Normal, p.second.toLong()), active = i == if (picked) 1 else 0,
            ) {}
        }
    }
}

/** The vibration of the film, from [was] to [now]: what these buttons give under a finger, and a few steps of its own. */
internal fun feel(was: Float, now: Float, haptics: AppHaptics, beat: ButtonBeat?) {
    for (cue in cues) if (cue.at > was && cue.at <= now) {
        if (cue.button && beat != null) beat.play(haptics, cue.kind, move = true) else haptics.perform(cue.kind, cue.strength)
    }
    val from = Story.knob(was); val to = Story.knob(now)
    if (from != to && now < Story.OFF) {
        val a = (from * NOTCHES).roundToInt(); val b = (to * NOTCHES).roundToInt()
        for (stop in 1..2) if (from < stop / 2f && to >= stop / 2f) { feelStop(haptics, stop); return }
        if (a != b && b % (NOTCHES / 2) != 0) haptics.perform(Haptic.Detent, notchStrength(to))
    }
}

/** One vibration of the film; [button] — the connect button moves with it. */
internal class Cue(val at: Float, val kind: Haptic, val strength: Float = 1f, val button: Boolean = false)

internal val cues: List<Cue> = buildList {
    // The light runs along the letters: quicker and stronger towards the end.
    var at = 0.2f
    for (i in 0 until 11) { add(Cue(at, Haptic.Charge, 0.10f + 0.55f * (i / 10f) * (i / 10f))); at += 0.15f - 0.008f * i }
    // It strikes the aerial.
    add(Cue(Story.LAND, Haptic.Click))
    // The services fly out.
    for (i in 0..5) add(Cue(3.0f + i * 0.11f, Haptic.Detent, 0.35f))
    // The whitelists: two low knocks, and a light one for every service that closes.
    add(Cue(Story.LISTS + 0.2f, Haptic.Reject))
    for (s in Service.all.filter { it.kind == 2 }.map { it.closedAt }.sorted().filter { it > Story.LISTS + 0.75f }) add(Cue(s, Haptic.Detent, 0.5f))
    add(Cue(Story.RINGS, Haptic.Detent, 0.6f))
    add(Cue(Story.SLIDE, Haptic.Click))
    add(Cue(Story.MENU - 0.15f, Haptic.Click))
    add(Cue(Story.PICK, Haptic.Click))
    add(Cue(Story.PRESS + 0.2f, Haptic.Click))
    add(Cue(Story.CONNECT + 0.75f, Haptic.Pulse, button = true))
    add(Cue(Story.ON, Haptic.Connected, button = true))
    add(Cue(Story.OFF - 0.15f, Haptic.Click))
    add(Cue(Story.OFF, Haptic.Disconnected, button = true))
}.sortedBy { it.at }

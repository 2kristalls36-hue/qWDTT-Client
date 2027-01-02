package com.wdtt.client.ui

import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.activity.compose.setContent
import com.wdtt.client.testing.shownList
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.MainActivity
import com.wdtt.client.ProfilesStore
import com.wdtt.client.Sample
import com.wdtt.client.SessionStats
import com.wdtt.client.SettingsStore
import com.wdtt.client.TunnelManager
import com.wdtt.client.lite.SubscriptionInfo
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.lite.Whitelists
import com.wdtt.client.testing.FakeAndroidKeyStore
import com.wdtt.client.testing.tab
import com.wdtt.client.ui.components.layout.ScreenShape
import com.wdtt.client.ui.components.layout.screenShapeOverride
import com.wdtt.client.ui.festive.festiveDateOverride
import com.wdtt.client.ui.home.ToneColors
import com.wdtt.client.ui.home.WhitelistsSheet
import com.wdtt.client.ui.theme.ArdttTheme
import com.wdtt.client.ui.home.homeTimeOverride
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.exp
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowNetwork

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ReadmeScreenshots {
    @get:Rule val compose = createEmptyComposeRule()
    private val date = LocalDate.of(2026, 9, 16)
    private val now = date.atTime(14, 32).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    @After fun reset() {
        TunnelManager.running.value = false
        TunnelManager.isConnecting.value = false
        TunnelManager.connectionPipeline.value = com.wdtt.client.ConnectionPipelineState()
        TunnelManager.connectedSinceMs.value = 0L
        TunnelManager.resetLiveStats()
        Whitelists.forget()
        homeTimeOverride = null
        festiveDateOverride = null
        screenShapeOverride = null
        com.wdtt.client.ui.home.LightWander.chance = kotlin.random.Random.Default
    }

    private fun settle() = repeat(10) {
        Thread.sleep(100)
        ShadowLooper.idleMainLooper()
        compose.mainClock.advanceTimeBy(160)
    }

    private fun capture(name: String) {
        val dir = File("../docs/screenshots").canonicalFile
        check(dir.isDirectory)
        captureScreenRoboImage(File(dir, "$name.png").absolutePath)
    }

    private fun render(dark: Boolean = false, simple: Boolean = false, showNotice: Boolean = false, shots: () -> Unit) {
        festiveDateOverride = date
        homeTimeOverride = now
        screenShapeOverride = ScreenShape(44.dp, true)
        // A way on which the crescent stands at the upper right while the pictures are taken.
        com.wdtt.client.ui.home.LightWander.chance = kotlin.random.Random(1040)
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        FakeAndroidKeyStore.install()
        runBlocking {
            val lite = LiteSettings(ctx)
            lite.savePowerLevel(when {
                simple -> PowerLevel.Stable
                dark -> PowerLevel.Maximum
                else -> PowerLevel.Balanced
            })
            lite.saveSimpleMode(simple)
            lite.saveGlassTransparency(0.9f)
            val store = ProfilesStore(ctx)
            val zone = ZoneId.systemDefault()
            val today = LocalDate.now(zone)
            listOf("Дом", "Работа", "Дача").forEachIndexed { index, name ->
                store.saveProfile(ConnectionProfile(
                    id = "demo$index", name = name, peer = "", vkHashes = "",
                    workersPerHash = 18, listenPort = 9000, password = "", trafficMb = 4280.0,
                ))
                // SubscriptionText counts calendar days in the device time zone.
                val expiry = today.plusDays(listOf(23L, 16L, 28L)[index])
                lite.saveSubscription("demo$index", SubscriptionInfo(
                    expiresAt = expiry.atTime(18, 0).atZone(zone).toEpochSecond(),
                    maxDevices = 3, boundDevices = 1, checkedAt = System.currentTimeMillis(),
                ))
            }
            SettingsStore(ctx).apply {
                saveThemeMode(if (dark) "dark" else "light")
                saveCurrentProfile("demo0", "Дом")
            }
        }
        compose.mainClock.autoAdvance = false
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            if (showNotice) scenario.onActivity { activity ->
                val phone = activity.getSystemService(android.telephony.TelephonyManager::class.java)!!
                org.robolectric.Shadows.shadowOf(phone).setNetworkOperatorName("Оператор")
                val end = android.os.SystemClock.elapsedRealtime()
                com.wdtt.client.ui.home.SignalHistory.clear()
                listOf(-96, -92, -88, -91, -99, -106, -101, -93, -87, -84).forEachIndexed { i, dbm ->
                    com.wdtt.client.ui.home.SignalHistory.add(end - (9 - i) * 30_000L, 3, dbm)
                }
                Whitelists.pretend(ShadowNetwork.newInstance(105), detected = true,
                    at = now, since = now - 7_200_000)
                val notice = Whitelists.Notice(Whitelists.Badge.Detected, now, overWifi = false)
                val settings = SettingsStore(activity)
                activity.setContent {
                    ArdttTheme("light") {
                        AppRoot(settingsStore = settings)
                        // Beside the app here, not inside it: given the look of the level by hand.
                        androidx.compose.runtime.CompositionLocalProvider(
                            com.wdtt.client.ui.theme.LocalLevelLook provides
                                com.wdtt.client.ui.theme.LevelLook.of(com.wdtt.client.lite.PowerLevel.Balanced, dark = false, festive = false),
                        ) { WhitelistsSheet(notice, ToneColors.Warn) {} }
                    }
                }
            }
            settle()
            shots()
        }
    }

    @Test fun light() = render {
        // The light sets out from the middle: three seconds to the edge.
        settle()
        capture("home-light")
        compose.tab("Профили").performClick()
        settle()
        capture("profiles-light")
    }

    @Test fun simple() = render(dark = true, simple = true) {
        connect()
        capture("simple-dark")
    }

    @Test fun settings() = render(dark = true) {
        compose.tab("Настройки").performClick()
        settle()
        compose.shownList().performScrollToIndex(2)
        settle()
        // Place the divider below the update button behind the floating tabs.
        val offset = with(compose.density) { 143.dp.toPx() }
        compose.shownList().performSemanticsAction(SemanticsActions.ScrollBy) { scroll ->
            scroll(0f, -offset)
        }
        settle()
        compose.onNodeWithText("Упрощённый режим").assertExists()
        capture("settings-dark")
    }

    @Test fun whitelists() = render(showNotice = true) {
        compose.onNodeWithText("Длительность").assertExists()
        capture("whitelists-light")
    }

    private fun connect(wait: Boolean = true) {
        // Populate the real rolling history without starting the VPN service.
        val history = TunnelManager::class.java.getDeclaredField("history").apply {
            isAccessible = true
        }.get(TunnelManager) as SessionStats
        val end = SystemClock.elapsedRealtime()
        val random = Random(150)
        var down = 0.0
        var up = 0.0
        var rate = 1.2
        var upload = 0.15
        val samples = (0..100).map { i ->
            fun burst(center: Int, width: Double): Double {
                val x = (i - center) / width
                return exp(-x * x)
            }
            rate = 0.72 * rate + 0.28 * random.nextDouble(0.05, 2.4)
            upload = 0.65 * upload + 0.35 * random.nextDouble(0.02, 0.32)
            down += 3 * (rate + 4.2 * burst(24, 5.0) + 2.9 * burst(73, 8.0))
            up += 3 * (upload + 0.55 * burst(39, 4.0) + 0.32 * burst(78, 6.0))
            val ping = random.nextLong(34, 52) + if (random.nextInt(14) == 0) 27L else 0L
            Sample(end - (100 - i) * 3000L, down, up, ping)
        }
        samples.forEach { history.record(it) }
        with(TunnelManager) {
            connectedSinceMs.value = now - 3_723_000
            pingMs.value = samples.last().pingMs
            trafficDownMb.value = samples.last().downMb
            trafficUpMb.value = samples.last().upMb
            running.value = true
        }
        if (wait) settle()
    }

    @Test fun connected() = render(dark = true) {
        connect()
        capture("home-dark-max")
        compose.onNodeWithText("Трафик").performClick()
        settle()
        compose.onNodeWithText("Трафик за сеанс").assertExists()
        capture("traffic-dark")
    }

    /**
     * The films in the description of a release (docs/releases/media), a frame every 60 ms:
     * RELEASE_FILM=1, then tools/release_gifs.sh. Not a part of the usual run.
     */
    private class Reel(name: String) {
        private val dir = File("build/outputs/roborazzi/release/$name").apply { deleteRecursively(); mkdirs() }
        private var n = 0
        fun next() = File(dir, "%04d.png".format(n++))
    }

    private fun Reel.roll(ms: Int, at: (Int) -> Unit = {}) = repeat(ms / 60) { i ->
        at(i)
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        ShadowLooper.idleMainLooper()
        compose.mainClock.advanceTimeBy(60)
        captureScreenRoboImage(next().absolutePath)
    }

    private fun filmed() = org.junit.Assume.assumeTrue(System.getenv("RELEASE_FILM") != null)

    @Test @Config(qualifiers = "w411dp-h891dp-hdpi") fun filmOfConnecting() {
        filmed()
        render(dark = true) {
            settle()
            val reel = Reel("connect")
            reel.roll(540)
            val steps = com.wdtt.client.ConnectionPipelineState().stepsToShow()
            TunnelManager.isConnecting.value = true
            reel.roll(3000) { i ->
                val at = i * steps.size / 50
                TunnelManager.connectionPipeline.value = com.wdtt.client.ConnectionPipelineState(
                    current = steps[at], completed = steps.take(at).toSet(), visible = true,
                )
            }
            TunnelManager.isConnecting.value = false
            TunnelManager.connectionPipeline.value = com.wdtt.client.ConnectionPipelineState()
            with(TunnelManager) {
                // The session has just begun.
                connectedSinceMs.value = now
                pingMs.value = 38
                trafficDownMb.value = 0.4
                trafficUpMb.value = 0.1
                running.value = true
            }
            reel.roll(1440) { i -> homeTimeOverride = now + i * 60; TunnelManager.trafficDownMb.value = 0.4 + i * 0.12 }
        }
    }

    /** The new look: whole screens, one after another; tools/release_gifs.sh makes them flow into each other. */
    @Test @Config(qualifiers = "w411dp-h891dp-hdpi") fun filmOfInterface() {
        filmed()
        val reel = Reel("interface")
        fun still() = captureScreenRoboImage(reel.next().absolutePath)
        fun level(l: PowerLevel) { runBlocking { LiteSettings(ApplicationProvider.getApplicationContext()).savePowerLevel(l) }; settle(); settle() }
        render(dark = true) {
            connect()
            settle()
            still()
            compose.tab("Профили").performClick()
            settle()
            still()
            compose.tab("Главная").performClick()
            settle()
            compose.onNodeWithText("Трафик").performClick()
            settle()
            still()
        }
        reset()
        render {
            settle()
            still()
            level(PowerLevel.Stable)
            still()
            compose.tab("Настройки").performClick()
            settle()
            still()
        }
    }

    /** «Время подключения»: a fault of today, the days under the finger. */
    @Test @Config(qualifiers = "w411dp-h891dp-hdpi") fun filmOfHistory() {
        filmed()
        val zone = ZoneId.systemDefault()
        fun at(day: Int, h: Int, m: Int = 0) = date.minusDays(day.toLong()).atTime(h, m).atZone(zone).toInstant().toEpochMilli()
        fun mark(day: Int, h: Int, m: Int, state: com.wdtt.client.lite.Uptime) = com.wdtt.client.lite.UptimeMark(at(day, h, m), state)
        val marks = with(com.wdtt.client.lite.Uptime.Companion) {
            val works = com.wdtt.client.lite.Uptime.Works
            val lists = com.wdtt.client.lite.Uptime.Lists
            val down = com.wdtt.client.lite.Uptime.Down
            val off = com.wdtt.client.lite.Uptime.Off
            val r = java.util.Random(7)
            buildList {
                for (d in 29 downTo 1) {
                    if (d in setOf(16, 17, 24)) continue
                    val from = 7 + r.nextInt(3)
                    add(mark(d, from, 0, works))
                    if (r.nextInt(3) == 0) { add(mark(d, from + 1, 0, lists)); add(mark(d, from + 2 + r.nextInt(2), 0, works)) }
                    if (r.nextInt(2) == 0) { add(mark(d, 14, 0, down)); add(mark(d, 14, 8 + r.nextInt(40), works)) }
                    add(mark(d, 18 + r.nextInt(5), 20, off))
                }
                add(mark(0, 6, 30, works)); add(mark(0, 8, 10, lists)); add(mark(0, 9, 40, works))
                add(mark(0, 11, 5, down)); add(mark(0, 11, 50, works))
            }
        }
        @Suppress("UNCHECKED_CAST")
        val kept = com.wdtt.client.lite.UptimeLog::class.java.getDeclaredField("state").apply { isAccessible = true }
            .get(com.wdtt.client.lite.UptimeLog) as kotlinx.coroutines.flow.MutableStateFlow<List<com.wdtt.client.lite.UptimeMark>>
        try {
            render {
                connect()
                kept.value = marks
                var ms = 0
                val reel = Reel("history")
                fun go(n: Int, each: (Int) -> Unit = {}) = reel.roll(n) { i -> ms += 60; homeTimeOverride = now + ms; each(i) }
                go(300)
                compose.onNodeWithText("Время").performClick()
                go(1140)
                val today = compose.onNode(androidx.compose.ui.test.hasText("Сегодня, 16 сентября"))
                today.performTouchInput { down(androidx.compose.ui.geometry.Offset(width * 11.4f / 24f, height * .5f)); up() }
                go(1140)
                val columns = compose.onNode(androidx.compose.ui.test.hasContentDescription("Включено за 30 дней", substring = true))
                columns.performTouchInput { down(androidx.compose.ui.geometry.Offset(width * .97f, height * .5f)) }
                go(1500) { i -> columns.performTouchInput { moveTo(androidx.compose.ui.geometry.Offset(width * (.97f - .5f * i / 25f), height * .5f)) } }
                columns.performTouchInput { up() }
                go(780)
            }
        } finally { kept.value = emptyList() }
    }

    /** Another profile from the home screen, and the rows changing places. */
    @Test @Config(qualifiers = "w411dp-h891dp-hdpi") fun filmOfProfiles() {
        filmed()
        render {
            val text = { t: String -> androidx.compose.ui.test.hasText(t) }
            settle()
            val reel = Reel("profiles")
            reel.roll(300)
            compose.onNode(androidx.compose.ui.test.hasContentDescription("Выбрать профиль")).performClick()
            reel.roll(840)
            compose.onNode(text("Работа") and androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(androidx.compose.ui.semantics.SemanticsProperties.Selected))
                .performSemanticsAction(SemanticsActions.OnClick)
            reel.roll(840)
            compose.tab("Профили").performClick()
            reel.roll(600)
            fun row() = compose.onNode(text("Дача") and androidx.compose.ui.test.hasClickAction())
            val height = row().fetchSemanticsNode().size.height
            row().performTouchInput { down(center) }
            reel.roll(540)
            repeat(12) { row().performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, -height * .19f)) }; reel.roll(60) }
            reel.roll(180)
            row().performTouchInput { up() }
            reel.roll(840)
        }
        // The order outlives the test.
        runBlocking { ProfilesStore(ApplicationProvider.getApplicationContext()).reorderProfiles(listOf("demo0", "demo1", "demo2")) }
    }

    /** The card of a profile whose server takes no RAW connections. */
    @Test @Config(qualifiers = "w411dp-h891dp-hdpi") fun filmOfCheck() {
        filmed()
        render(dark = true) {
            val shown = androidx.compose.runtime.mutableStateOf(false)
            val answer = kotlinx.coroutines.CompletableDeferred<com.wdtt.client.lite.RawSupport>()
            val parsed = com.wdtt.client.lite.ProfileImport.parse("qwdtt://config?name=%D0%94%D0%B0%D1%87%D0%B0&peer=vpn.example.com%3A56000&hashes=&workers=16&port=9000&pass=x")!!
            androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).first().let { activity ->
                    val settings = SettingsStore(activity)
                    (activity as MainActivity).setContent {
                        ArdttTheme("dark") {
                            AppRoot(settingsStore = settings)
                            androidx.compose.runtime.CompositionLocalProvider(
                                com.wdtt.client.ui.theme.LocalLevelLook provides
                                    com.wdtt.client.ui.theme.LevelLook.of(PowerLevel.Maximum, dark = true, festive = false),
                            ) {
                                if (shown.value) com.wdtt.client.ui.profiles.ImportPreviewSheet(
                                    parsed, onAdd = {}, onDismiss = {},
                                    check = { _, _: ConnectionProfile -> answer.await(); com.wdtt.client.lite.ProfileStatusClient.Check.Unreachable },
                                    rawSupport = { _, _ -> answer.await() },
                                )
                            }
                        }
                    }
                }
            settle()
            compose.tab("Профили").performClick()
            settle()
            val reel = Reel("check")
            reel.roll(300)
            shown.value = true
            reel.roll(1200)
            answer.complete(com.wdtt.client.lite.RawSupport.No)
            reel.roll(2700)
        }
    }

    /** GitHub played by the test: takes the report and gives it a number. Nothing leaves the machine. */
    private object GitHubPlayed {
        private var on = false
        fun start() {
            if (on) return
            on = true
            java.net.URL.setURLStreamHandlerFactory { protocol ->
                if (protocol != "https") null else object : java.net.URLStreamHandler() {
                    override fun openConnection(u: java.net.URL) = object : java.net.HttpURLConnection(u) {
                        private fun ours() { if (u.path?.endsWith("/issues") != true) throw java.io.IOException("offline") }
                        override fun connect() = ours()
                        override fun disconnect() {}
                        override fun usingProxy() = false
                        override fun getOutputStream(): java.io.OutputStream { ours(); return java.io.ByteArrayOutputStream() }
                        override fun getResponseCode(): Int { ours(); return HTTP_CREATED }
                        override fun getInputStream(): java.io.InputStream { ours(); return "{\"number\":12}".byteInputStream() }
                    }
                    override fun openConnection(u: java.net.URL, p: java.net.Proxy) = openConnection(u)
                }
            }
        }
    }

    /** The recording for the developer: started in the settings, the red line and the island, stopped on the home screen, sent. */
    @Test @Config(qualifiers = "w411dp-h891dp-hdpi") fun filmOfRecording() {
        filmed()
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        com.wdtt.client.report.ReportSender.available = true
        com.wdtt.client.report.ReportRecorder.clear(ctx)
        runBlocking { LiteSettings(ctx).run { saveReportConsent(); saveRecordingGuideHidden(true) } }
        @Suppress("UNCHECKED_CAST")
        val state = com.wdtt.client.report.ReportRecorder::class.java.getDeclaredField("_state").apply { isAccessible = true }
            .get(com.wdtt.client.report.ReportRecorder) as kotlinx.coroutines.flow.MutableStateFlow<com.wdtt.client.report.ReportRecorder.State>
        var filmMs = 0L
        // The island counts by the clock of the device, and a frame takes longer to draw than it lasts.
        fun Reel.recording(ms: Int) = roll(ms) {
            filmMs += 60
            if (state.value is com.wdtt.client.report.ReportRecorder.State.On)
                state.value = com.wdtt.client.report.ReportRecorder.State.On(System.currentTimeMillis() - filmMs)
        }
        fun press(text: String) = compose.onNode(androidx.compose.ui.test.hasText(text) and androidx.compose.ui.test.hasClickAction())
            .performSemanticsAction(SemanticsActions.OnClick)
        try {
            render(dark = true) {
                compose.tab("Настройки").performClick()
                settle()
                compose.shownList().performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 100_000f) }
                settle()
                var reel = Reel("record-start")
                reel.roll(360)
                com.wdtt.client.lite.RawLog.clear()
                press("Обратная связь")
                reel.roll(1020)
                press("Неверно работает экран")
                reel.roll(1020)
                press("Начать запись")
                reel.recording(1800)
                // On the way: the timer goes and the line stays over every tab.
                reel = Reel("record-on")
                compose.tab("Профили").performClick()
                reel.recording(1500)
                compose.tab("Главная").performClick()
                reel.recording(3000)
                reel = Reel("record-send")
                reel.recording(300)
                compose.onNode(androidx.compose.ui.test.hasContentDescription("Остановить запись")).performSemanticsAction(SemanticsActions.OnClick)
                reel.roll(900)
                val words = "Плитка «Трафик» не открывается"
                val field = compose.onNode(androidx.compose.ui.test.hasSetTextAction())
                for (n in 1..words.length step 3) {
                    field.performSemanticsAction(SemanticsActions.SetText) { it(androidx.compose.ui.text.AnnotatedString(words.take(n + 2))) }
                    reel.roll(60)
                }
                reel.roll(360)
                GitHubPlayed.start()
                press("Отправить")
                val sent = androidx.compose.ui.test.hasText("Отчёт №12 отправлен")
                var waited = 0
                while (compose.onAllNodes(sent).fetchSemanticsNodes().isEmpty()) {
                    check(waited++ < 40) { "not sent" }
                    Thread.sleep(50)
                    reel.roll(60)
                }
                reel.roll(1860)
            }
        } finally {
            com.wdtt.client.report.ReportSender.available = false
            com.wdtt.client.ui.home.ReportWindows.open.value = null
            com.wdtt.client.report.ReportRecorder.clear(ctx)
            runBlocking { com.wdtt.client.report.SentReports.clear(ctx) }
        }
    }
}

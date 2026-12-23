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

    private fun connect() {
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
        settle()
    }

    @Test fun connected() = render(dark = true) {
        connect()
        capture("home-dark-max")
        compose.onNodeWithText("Трафик").performClick()
        settle()
        compose.onNodeWithText("Трафик за сеанс").assertExists()
        capture("traffic-dark")
    }
}

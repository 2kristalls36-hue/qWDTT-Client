package com.wdtt.client.audit

import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.MainActivity
import com.wdtt.client.ProfilesStore
import com.wdtt.client.SettingsStore
import com.wdtt.client.TunnelManager
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.testing.FakeAndroidKeyStore
import com.wdtt.client.testing.shownList
import com.wdtt.client.testing.tab
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * How much of the interface composes again in one second (60 frames) of each screen at rest
 * and in use. A measure, not an assertion: the table is for review
 * (build/outputs/roborazzi/audit/recomposition_<level>.txt).
 */
@OptIn(InternalComposeTracingApi::class)
abstract class RecompositionProfileBase(
    private val level: PowerLevel, private val glass: Boolean = true, private val festive: Boolean = false,
    private val deviceSuffix: String = "",
) {
    @get:Rule val compose = createEmptyComposeRule()

    private val ctx get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private val report = StringBuilder()
    private val counts = HashMap<String, Int>()
    @Volatile private var counting = false

    private val tracer = object : CompositionTracer {
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
            if (counting) synchronized(counts) { counts.merge(info, 1, Int::plus) }
        }
        override fun traceEventEnd() = Unit
        override fun isTraceInProgress() = counting
    }

    private val silent = object : CompositionTracer {
        override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) = Unit
        override fun traceEventEnd() = Unit
        override fun isTraceInProgress() = false
    }

    private fun settle(rounds: Int = 6) = repeat(rounds) {
        Thread.sleep(60)
        ShadowLooper.idleMainLooper()
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(200)
    }

    private fun measure(name: String, each: (Int) -> Unit = {}) {
        synchronized(counts) { counts.clear() }
        counting = true
        val start = System.nanoTime()
        repeat(60) {
            each(it)
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeByFrame()
        }
        val ms = (System.nanoTime() - start) / 1e6
        counting = false
        val ours = synchronized(counts) { counts.toMap() }
        report.append("== %-28s %6d composables in 60 frames, %5.0f ms\n".format(name, ours.values.sum(), ms))
        ours.entries.filter { "com.wdtt" in it.key }.sortedByDescending { it.value }.take(14).forEach {
            report.append("   %5d  %s\n".format(it.value, it.key.removePrefix("com.wdtt.client.")))
        }
        File("build/outputs/roborazzi/audit").mkdirs()
        File("build/outputs/roborazzi/audit/recomposition_${level.name}${if (glass) "" else "_simple"}${if (festive) "_festive" else ""}$deviceSuffix.txt").writeText(report.toString())
    }

    protected fun profile() {
        runBlocking {
            FakeAndroidKeyStore.install()
            val store = ProfilesStore(ctx)
            store.profiles.first().forEach { store.deleteProfile(it.id) }
            val home = store.createProfile("Дом", "203.0.113.10:56002", "", 18, 9000, "secret")
            store.applyProfile(ctx, home.id)
            LiteSettings(ctx).savePowerLevel(level)
            LiteSettings(ctx).saveSimpleMode(!glass)
            SettingsStore(ctx).saveBypassRoutes("example.com\n*.example.org")
        }
        if (festive) com.wdtt.client.ui.festive.festiveDateOverride = java.time.LocalDate.of(2027, 1, 1)
        compose.mainClock.autoAdvance = false
        Composer.setTracer(tracer)
        ActivityScenario.launch(MainActivity::class.java)
        try {
            settle(10)
            measure("home, off")
            TunnelManager.running.value = true
            TunnelManager.connectedSinceMs.value = System.currentTimeMillis() - 754_000
            TunnelManager.pingMs.value = 34
            TunnelManager.trafficDownMb.value = 312.4
            TunnelManager.trafficUpMb.value = 41.2
            settle(10)
            measure("home, connected, idle")
            TunnelManager.downActive.value = true
            settle(4)
            measure("home, connected, traffic")
            TunnelManager.downActive.value = false
            TunnelManager.running.value = false
            settle(8)
            val slider = compose.onAllNodesWithTag("power-slider").fetchSemanticsNodes()
            if (slider.isNotEmpty()) {
                val node = compose.onNodeWithTag("power-slider")
                node.performTouchInput { down(center) }
                measure("home, dragging the level") { i -> node.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(if (i < 30) 3f else -3f, 0f)) } }
                node.performTouchInput { up() }
            } else report.append("(no powerSlider tag)\n")
            settle(6)
            compose.tab("Профили").performClick()
            measure("switching home → profiles")
            settle(6)
            measure("profiles, at rest")
            compose.tab("Обход").performClick()
            settle(8)
            measure("bypass, at rest")
            compose.tab("Настройки").performClick()
            settle(8)
            measure("settings, at rest")
            val list = compose.shownList()
            list.performTouchInput { down(center) }
            measure("settings, scrolling") { list.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(0f, -10f)) } }
            list.performTouchInput { up() }
            settle(6)
            compose.tab("Главная").performClick()
            settle(8)
            val bar = compose.onNodeWithTag("tabBar")
            bar.performTouchInput { down(androidx.compose.ui.geometry.Offset(width / 8f, height / 2f)) }
            measure("dragging the droplet") { bar.performTouchInput { moveBy(androidx.compose.ui.geometry.Offset(width / 90f, 0f)) } }
            bar.performTouchInput { up() }
            settle(8)
        } finally {
            Composer.setTracer(silent)
            com.wdtt.client.ui.festive.festiveDateOverride = null
            TunnelManager.running.value = false
            TunnelManager.downActive.value = false
        }
    }
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-night-xhdpi")
class ProfileMaximum : RecompositionProfileBase(PowerLevel.Maximum) { @Test fun run() = profile() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class ProfileStable : RecompositionProfileBase(PowerLevel.Stable) { @Test fun run() = profile() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class ProfileBalancedSimple : RecompositionProfileBase(PowerLevel.Balanced, glass = false) { @Test fun run() = profile() }

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [28], qualifiers = "w800dp-h480dp-land-mdpi")
class ProfileBalancedSimpleHeadUnit : RecompositionProfileBase(PowerLevel.Balanced, glass = false, deviceSuffix = "_headunit") {
    @Test fun run() = profile()
}

@RunWith(RobolectricTestRunner::class) @GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-night-xhdpi")
class ProfileFestive : RecompositionProfileBase(PowerLevel.Maximum, festive = true) { @Test fun run() = profile() }

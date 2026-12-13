package com.wdtt.client.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import com.wdtt.client.lite.PowerLevel
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.components.layout.ArdttBackdrop
import com.wdtt.client.ui.components.layout.fitShape
import com.wdtt.client.ui.theme.ArdttTheme
import com.wdtt.client.ui.theme.liteCard
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** All power levels and a transition, for review. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h760dp-xhdpi")
class WallpaperShots {
    @get:Rule val compose = createComposeRule()
    private val level = mutableStateOf(PowerLevel.Stable)
    private var animate = true

    private fun screen(theme: String) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(theme) {
                Box(Modifier.fillMaxSize()) {
                    ArdttBackdrop(level = level.value, animate = animate)
                    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Настройки", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
                        listOf("Подключение", "Аккаунт VK").forEach {
                            Box(Modifier.fillMaxWidth().height(120.dp).liteCard(fitShape(20.dp)).padding(16.dp)) {
                                Text(it, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
    }

    private fun shot(name: String, target: PowerLevel, elapsed: Long = 2000) {
        level.value = target
        // Written from the test, outside a frame: let the drawing know (in the app the value
        // is moved by an animation, inside the frames).
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(elapsed)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/wallpaper_$name.png")
    }

    @Test fun light() {
        screen("light")
        shot("stable", PowerLevel.Stable)
        shot("balanced", PowerLevel.Balanced)
        shot("half", PowerLevel.Maximum, elapsed = 400)
        shot("bright", PowerLevel.Maximum)
    }

    @Test fun dark() {
        screen("dark")
        shot("dark_stable", PowerLevel.Stable)
        shot("dark_balanced", PowerLevel.Balanced)
        shot("dark_bright", PowerLevel.Maximum)
    }

    private fun same(): Boolean {
        val a = java.io.File("build/outputs/roborazzi/wallpaper_dark_move_a.png").readBytes()
        val b = java.io.File("build/outputs/roborazzi/wallpaper_dark_move_b.png").readBytes()
        return a.contentEquals(b)
    }

    /** The glows drift: the picture some seconds apart is not the same. */
    @Test fun drifts() {
        screen("dark")
        shot("dark_move_a", PowerLevel.Stable)
        compose.mainClock.advanceTimeBy(8000)
        shot("dark_move_b", PowerLevel.Stable)
        org.junit.Assert.assertFalse(same())
    }

    /** With animations off in the system (battery saver): still. */
    @Test fun stillWithoutAnimations() {
        animate = false
        screen("dark")
        shot("dark_move_a", PowerLevel.Maximum)
        compose.mainClock.advanceTimeBy(8000)
        shot("dark_move_b", PowerLevel.Maximum)
        org.junit.Assert.assertTrue(same())
    }

    /** Slow (at most some 6 % of the screen in a second, at the fastest moment) but seen within a minute. */
    @Test fun driftIsSlowButSeen() {
        val glows = listOf<(Float) -> com.wdtt.client.ui.components.layout.GlowDrift.Glow>(
            com.wdtt.client.ui.components.layout.GlowDrift::violet,
            com.wdtt.client.ui.components.layout.GlowDrift::pink,
            com.wdtt.client.ui.components.layout.GlowDrift::blue,
        )
        for (g in glows) {
            var fastest = 0f
            var far = 0f
            val start = g(0f)
            var t = 0f
            while (t < 120f) {
                val a = g(t)
                val b = g(t + 1f)
                fastest = maxOf(fastest, kotlin.math.hypot(b.x - a.x, b.y - a.y))
                if (t <= 60f) far = maxOf(far, kotlin.math.hypot(a.x - start.x, a.y - start.y))
                t += 0.5f
            }
            org.junit.Assert.assertTrue("too fast: $fastest", fastest < 0.06f)
            org.junit.Assert.assertTrue("not seen: $far", far > 0.08f)
        }
    }
}

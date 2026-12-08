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
import androidx.compose.runtime.mutableFloatStateOf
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

/** The calm wallpaper (Стабильный, Сбалансированный), the bright one (Максимальный) and halfway between, for review. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h760dp-xhdpi")
class WallpaperShots {
    @get:Rule val compose = createComposeRule()
    private val bright = mutableFloatStateOf(0f)

    private fun screen(theme: String) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(theme) {
                Box(Modifier.fillMaxSize()) {
                    ArdttBackdrop(bright = bright)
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

    private fun shot(name: String, k: Float) {
        bright.floatValue = k
        // Written from the test, outside a frame: let the drawing know (in the app the value
        // is moved by an animation, inside the frames).
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(2000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/wallpaper_$name.png")
    }

    @Test fun light() {
        screen("light")
        shot("calm", 0f)
        shot("half", 0.5f)
        shot("bright", 1f)
    }

    @Test fun dark() {
        screen("dark")
        shot("dark_calm", 0f)
        shot("dark_bright", 1f)
    }

    /** Nothing moves on the wallpaper: the same picture some seconds apart, calm and bright. */
    @Test fun still() {
        screen("dark")
        for (k in listOf(0f, 1f)) {
            shot("dark_still_a", k)
            compose.mainClock.advanceTimeBy(8000)
            shot("dark_still_b", k)
            val a = java.io.File("build/outputs/roborazzi/wallpaper_dark_still_a.png").readBytes()
            val b = java.io.File("build/outputs/roborazzi/wallpaper_dark_still_b.png").readBytes()
            org.junit.Assert.assertArrayEquals("level $k", a, b)
        }
    }
}

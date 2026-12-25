package com.wdtt.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.lite.StageView
import com.wdtt.client.ui.components.layout.ArdttBackdrop
import com.wdtt.client.ui.home.ConnectButton
import com.wdtt.client.ui.home.EclipseDisc
import com.wdtt.client.ui.home.EclipseLight
import com.wdtt.client.ui.home.LightWander
import com.wdtt.client.ui.home.TunnelUiState
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Every state of the connect button at every level over the real wallpaper, one picture a theme. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h1600dp-xhdpi")
class EclipseButtonShots {
    @get:Rule val compose = createComposeRule()

    private companion object { const val FILM = 20 }

    private fun stage(i: Int, failed: Boolean = false) = StageView(i, 6, "Подключение через звонок", failed)

    private fun shot(theme: String, simple: Boolean = false) {
        val rows = listOf(
            TunnelUiState.Off to null,
            TunnelUiState.Connecting to stage(3),
            TunnelUiState.On to null,
            TunnelUiState.Paused to null,
            TunnelUiState.Off to stage(3, failed = true),
        )
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalSimpleMode provides simple) {
                ArdttTheme(theme) {
                    Column {
                        rows.forEach { (state, stages) ->
                            Row {
                                PowerLevel.entries.forEach { level ->
                                    Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
                                        ArdttBackdrop(level = level, animate = false)
                                        ConnectButton(state = state, blend = { level.ordinal / 2f }, stages = stages, onClick = {})
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1800)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/eclipse_$theme${if (simple) "_simple" else ""}.png")
    }

    /** The way from a tap to the corona and back, a picture every 0.2 s. */
    @Test fun motion() {
        val way = LightWander(kotlin.random.Random(1))
        val state = androidx.compose.runtime.mutableStateOf(TunnelUiState.Off)
        val at = androidx.compose.runtime.mutableStateOf<StageView?>(null)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("dark") {
                Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
                    ArdttBackdrop(level = PowerLevel.Balanced, animate = false)
                    ConnectButton(state = state.value, blend = { 0.5f }, stages = at.value, onClick = {}, modifier = Modifier, wander = way)
                }
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        for (i in 0 until 24) {
            when (i) {
                2 -> { state.value = TunnelUiState.Connecting; at.value = stage(0) }
                5 -> at.value = stage(2)
                8 -> at.value = stage(4)
                11 -> at.value = stage(5)
                14 -> { state.value = TunnelUiState.On; at.value = null }
                20 -> state.value = TunnelUiState.Off
            }
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            compose.mainClock.advanceTimeBy(200)
            val file = java.io.File("build/outputs/roborazzi/eclipse_motion_%02d.png".format(i))
            compose.onRoot().captureRoboImage(file)
            // Four stages of six done: the source is the brightest, and all round there is light by now.
            if (i == 10) {
                val picture = android.graphics.BitmapFactory.decodeFile(file.path)
                // [out] dp past the edge of the disc: there one layer draws, short of it another.
                fun light(turn: Float, out: Float): Float {
                    val a = way.angle + turn * EclipseLight.TAU
                    val r = (EclipseDisc.value + out) * 2f
                    return android.graphics.Color.valueOf(picture.getPixel((320 + r * kotlin.math.cos(a)).toInt(), (320 + r * kotlin.math.sin(a)).toInt())).green()
                }
                for (out in listOf(4f, -0.8f)) org.junit.Assert.assertTrue(
                    "$out dp: source ${light(0f, out)}, opposite ${light(0.5f, out)}",
                    light(0f, out) > 1.4f * light(0.5f, out) && light(0.5f, out) > 0.15f,
                )
            }
        }
    }

    /** The light left to itself, for the owner: a picture every 1/25 s of [FILM] seconds. */
    @Test fun wander() {
        org.junit.Assume.assumeTrue(System.getenv("ECLIPSE_FILM") != null)
        val dark = System.getenv("ECLIPSE_FILM") == "dark"
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(if (dark) "dark" else "light") {
                Box(Modifier.size(320.dp), contentAlignment = Alignment.Center) {
                    ArdttBackdrop(level = PowerLevel.Balanced, animate = false)
                    ConnectButton(
                        state = TunnelUiState.Off, blend = { if (dark) 1f else 0.5f }, stages = null, onClick = {}, modifier = Modifier,
                        wander = androidx.compose.runtime.remember { LightWander(kotlin.random.Random(11)) },
                    )
                }
            }
        }
        java.io.File("build/outputs/roborazzi/wander").mkdirs()
        for (i in 0 until FILM * 25) {
            compose.mainClock.advanceTimeBy(40)
            compose.onRoot().captureRoboImage(java.io.File("build/outputs/roborazzi/wander/%04d.png".format(i)))
        }
    }

    @Test fun light() = shot("light")
    @Test fun dark() = shot("dark")
    @Test fun simple() = shot("light", simple = true)
}

package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.components.layout.ArdttNavItem
import com.wdtt.client.ui.components.layout.ArdttNavigationBar
import com.wdtt.client.ui.components.layout.ArdttBackdrop
import com.wdtt.client.ui.components.surface.glassBackdropSource
import com.wdtt.client.ui.motion.LocalParallax
import com.wdtt.client.ui.motion.parallaxShift
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Параллакс» for review: the background, the cards and the glass tab bar in their layers, held still and tilted. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h760dp-xhdpi")
class ParallaxShots {
    @get:Rule val compose = createComposeRule()
    private val tilt = mutableStateOf(Offset.Zero)

    @After fun reset() { com.wdtt.client.ui.motion.deviceTiltOverride = null }

    private fun screen(theme: String) {
        com.wdtt.client.ui.motion.deviceTiltOverride = tilt
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(theme) {
                val glass = com.wdtt.client.ui.components.surface.GlassBackdrop(androidx.compose.ui.graphics.rememberGraphicsLayer())
                CompositionLocalProvider(
                    com.wdtt.client.ui.components.surface.LocalGlassBackdrop provides glass,
                    LocalParallax provides tilt,
                ) {
                    val back = com.wdtt.client.ui.motion.rememberParallaxShift(tilt, com.wdtt.client.ui.motion.Parallax.BACK)
                    val mid = com.wdtt.client.ui.motion.rememberParallaxShift(tilt, com.wdtt.client.ui.motion.Parallax.MID)
                    val front = com.wdtt.client.ui.motion.rememberParallaxShift(tilt, com.wdtt.client.ui.motion.Parallax.FRONT)
                    Box(Modifier.fillMaxSize()) {
                        Box(Modifier.fillMaxSize().glassBackdropSource(glass)) {
                            ArdttBackdrop(shift = back)
                            Column(
                                Modifier.fillMaxSize().parallaxShift(mid).padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Text("qWDTT Client", style = MaterialTheme.typography.headlineSmall)
                                listOf("Подключение", "Подписка", "Профиль").forEach {
                                    Box(
                                        Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(20.dp))
                                            .background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp),
                                    ) { Text(it, style = MaterialTheme.typography.titleSmall) }
                                }
                            }
                        }
                        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().parallaxShift(front)) {
                            ArdttNavigationBar(
                                items = listOf(
                                    ArdttNavItem("home", "Главная", Icons.Outlined.VpnKey),
                                    ArdttNavItem("profiles", "Профили", Icons.Outlined.Folder),
                                    ArdttNavItem("apps", "Обход", Icons.Outlined.FilterList),
                                    ArdttNavItem("settings", "Настройки", Icons.Outlined.Settings),
                                ),
                                selectedRoute = "home",
                                onSelect = {},
                            )
                        }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1500)
    }

    private fun shot(name: String, t: Offset) {
        tilt.value = t
        // The layers settle on their springs (the far one is the slowest).
        compose.mainClock.advanceTimeBy(1500)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/parallax_$name.png")
    }

    @Test fun light() {
        screen("light")
        shot("still", Offset.Zero)
        shot("left_down", Offset(1f, 0f))
        shot("right_down", Offset(-1f, 0f))
        shot("top_down", Offset(0f, -1f))
    }

    /** Mid-motion: 120 ms after a tilt the tab bar has gone far, the background hardly at all. */
    @Test fun layersLag() {
        screen("light")
        tilt.value = Offset(1f, 0f)
        compose.mainClock.advanceTimeBy(120)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/parallax_moving.png")
    }

    @Test fun dark() {
        screen("dark")
        shot("dark_still", Offset.Zero)
        shot("dark_left_down", Offset(1f, 0f))
    }
}

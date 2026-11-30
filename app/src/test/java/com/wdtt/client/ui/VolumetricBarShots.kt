package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.components.layout.ArdttNavItem
import com.wdtt.client.ui.components.layout.ArdttNavigationBar
import com.wdtt.client.ui.components.layout.LocalVolumetricBar
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Объёмная панель» for review: at rest, pressed at an end and in the middle, the phone tilted. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h220dp-xhdpi")
class VolumetricBarShots {
    @get:Rule val compose = createComposeRule()
    private val tilt = mutableStateOf(Offset.Zero)

    @After fun reset() { com.wdtt.client.ui.motion.deviceTiltOverride = null }

    private fun bar() {
        com.wdtt.client.ui.motion.deviceTiltOverride = tilt
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("light") {
                val glass = com.wdtt.client.ui.components.surface.GlassBackdrop(androidx.compose.ui.graphics.rememberGraphicsLayer())
                CompositionLocalProvider(
                    com.wdtt.client.ui.components.surface.LocalGlassBackdrop provides glass,
                    LocalVolumetricBar provides true,
                ) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentAlignment = Alignment.Center) {
                        Box(Modifier.fillMaxWidth()) {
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

    @Test fun shots() {
        bar()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/volumetric_rest.png")
        val home = compose.onNodeWithText("Главная").fetchSemanticsNode().boundsInRoot.center
        compose.onRoot().performTouchInput { down(home) }
        compose.mainClock.advanceTimeBy(800)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/volumetric_pressed_left.png")
        compose.onRoot().performTouchInput { up() }
        compose.mainClock.advanceTimeBy(1500)
        tilt.value = Offset(-0.8f, 0f)
        compose.mainClock.advanceTimeBy(100)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/volumetric_tilt_right.png")
        tilt.value = Offset(0f, 0.8f)
        compose.mainClock.advanceTimeBy(100)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/volumetric_tilt_up.png")
    }
}

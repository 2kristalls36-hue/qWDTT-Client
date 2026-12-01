package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.components.surface.glassBackdropSource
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
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The glass tray for review: at rest, pressed at an end, the phone tilted (parallax on). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h220dp-xhdpi")
class VolumetricBarShots {
    @get:Rule val compose = createComposeRule()
    private val tilt = mutableStateOf(Offset.Zero)

    @After fun reset() { com.wdtt.client.ui.motion.deviceTiltOverride = null }

    /** The glass on or off: the glass bar is the tray with the drop. */
    private val glassOn = mutableStateOf(true)
    /** The parallax on or off: the tray needs both. */
    private val parallaxOn = mutableStateOf(true)

    private fun bar(withGlass: Boolean = true, theme: String = "light") {
        com.wdtt.client.ui.motion.deviceTiltOverride = tilt
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(theme) {
                val glass = com.wdtt.client.ui.components.surface.GlassBackdrop(androidx.compose.ui.graphics.rememberGraphicsLayer())
                CompositionLocalProvider(
                    com.wdtt.client.ui.components.surface.LocalGlassBackdrop provides glass.takeIf { withGlass && glassOn.value },
                    com.wdtt.client.ui.motion.LocalParallax provides tilt.takeIf { parallaxOn.value },
                ) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        // The page behind the bar, recorded for the glass as in the app.
                        androidx.compose.foundation.layout.Column(
                            Modifier.fillMaxSize()
                                .then(if (withGlass) Modifier.glassBackdropSource(glass) else Modifier)
                                .background(MaterialTheme.colorScheme.background),
                        ) {
                            repeat(9) { i ->
                                androidx.compose.material3.Text(
                                    "Строка страницы под панелью $i",
                                    Modifier.padding(horizontal = 24.dp, vertical = 2.dp),
                                    color = MaterialTheme.colorScheme.onBackground,
                                )
                            }
                        }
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
        tilt.value = Offset(0.8f, 0f)
        compose.mainClock.advanceTimeBy(100)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/volumetric_tilt_left.png")
        tilt.value = Offset(0f, 0.8f)
        compose.mainClock.advanceTimeBy(100)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/volumetric_tilt_up.png")
    }

    @Test fun withoutGlassFlat() {
        // Without the glass: no groove, no drop; with the parallax the bar only leans a little.
        tilt.value = Offset(0.8f, -0.5f)
        bar(withGlass = false)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/volumetric_plain_flat.png")
    }

    /** Turning the glass on: frames of the change for review (volumetric_on_<ms>.png). */
    @Test fun turningOn() {
        glassOn.value = false
        bar()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/volumetric_on_0000.png")
        glassOn.value = true
        var t = 0L
        listOf(16L, 64L, 80L, 80L, 80L, 100L, 120L, 200L, 400L).forEach {
            compose.mainClock.advanceTimeBy(it)
            t += it
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/volumetric_on_%04d.png".format(t))
        }
        // Turning off goes back without a jump.
        glassOn.value = false
        compose.mainClock.advanceTimeBy(1000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/volumetric_off.png")
    }

    /** The glass without the parallax: the flat glass bar as before, no groove. */
    @Test fun glassWithoutParallaxIsFlat() {
        parallaxOn.value = false
        bar()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/volumetric_glass_flat.png")
        // Turning the parallax on brings the tray in.
        parallaxOn.value = true
        compose.mainClock.advanceTimeBy(1000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/volumetric_glass_parallax.png")
    }

    @Test fun darkGlass() {
        bar(theme = "dark")
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/volumetric_dark_rest.png")
    }

}

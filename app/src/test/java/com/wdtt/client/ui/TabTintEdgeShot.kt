package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.components.layout.ArdttNavItem
import com.wdtt.client.ui.components.layout.ArdttNavigationBar
import com.wdtt.client.ui.components.layout.LocalScreenShape
import com.wdtt.client.ui.components.layout.NavAccent
import com.wdtt.client.ui.components.layout.ScreenShape
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The colour of a label under the droplet stays inside the glass: on a bar fitted to round
 * screen corners the droplet is a capsule whose ends curve in at the label's height, and a
 * straight cut coloured the letters there outside the glass (shot for review).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h300dp-xxhdpi")
class TabTintEdgeShot {
    @get:Rule val compose = createComposeRule()

    private fun shot(theme: String) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(themeMode = theme) {
                val glass = com.wdtt.client.ui.components.surface.GlassBackdrop(androidx.compose.ui.graphics.rememberGraphicsLayer())
                CompositionLocalProvider(
                    com.wdtt.client.ui.components.surface.LocalGlassBackdrop provides glass,
                    LocalScreenShape provides ScreenShape(58.dp, gestureNav = true),
                ) {
                    Box(Modifier.fillMaxWidth().background(androidx.compose.material3.MaterialTheme.colorScheme.background)) {
                        ArdttNavigationBar(
                            items = listOf(
                                ArdttNavItem("tunnel", "Главная", Icons.Outlined.VpnKey),
                                ArdttNavItem("profiles", "Профили", Icons.Outlined.Folder),
                                ArdttNavItem("apps", "Обход", Icons.Outlined.FilterList),
                                ArdttNavItem("settings", "Настройки", Icons.Outlined.Settings),
                            ),
                            selectedRoute = "settings",
                            onSelect = {},
                            accent = NavAccent.Sheen(androidx.compose.ui.graphics.Color(0xFF34D399)),
                        )
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        val a = compose.onNodeWithText("Настройки").fetchSemanticsNode().boundsInRoot.center
        val b = compose.onNodeWithText("Обход").fetchSemanticsNode().boundsInRoot.center
        // Held so the droplet's left end lies over the last letters of «Обход».
        compose.onRoot().performTouchInput {
            down(Offset(a.x, a.y))
            for (i in 1..20) moveTo(Offset(a.x + (b.x - a.x) * 0.62f * i / 20, a.y))
        }
        compose.mainClock.advanceTimeBy(600)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/tab_tint_edge_$theme.png")
        compose.onRoot().performTouchInput { up() }
        compose.mainClock.advanceTimeBy(800)
    }

    @Test fun dark() = shot("dark")

    @Test fun light() = shot("light")
}

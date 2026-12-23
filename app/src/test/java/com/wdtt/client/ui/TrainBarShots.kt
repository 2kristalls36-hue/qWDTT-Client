package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FilterList
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.components.layout.ArdttNavItem
import com.wdtt.client.ui.components.layout.ArdttNavigationBar
import com.wdtt.client.ui.components.surface.GlassBackdrop
import com.wdtt.client.ui.components.surface.LocalGlassBackdrop
import com.wdtt.client.ui.components.surface.glassBackdropSource
import com.wdtt.client.ui.festive.FestiveState
import com.wdtt.client.ui.festive.LocalFestive
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Santa's train in the real tab bar, over clear glass as by default, standing and going. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h120dp-xxhdpi")
class TrainBarShots {
    @get:Rule val compose = createComposeRule()

    private fun shot(theme: String) {
        compose.mainClock.autoAdvance = false
        val going = androidx.compose.runtime.mutableStateOf(false)
        val route = androidx.compose.runtime.mutableStateOf("settings")
        compose.setContent {
            ArdttTheme(themeMode = theme) {
                val glass = GlassBackdrop(androidx.compose.ui.graphics.rememberGraphicsLayer()).also { it.transparency = 0.9f }
                CompositionLocalProvider(
                    LocalGlassBackdrop provides glass,
                    LocalFestive provides FestiveState(true, 2027, PowerLevel.Balanced, true, { 0f }, { going.value }),
                ) {
                    Box {
                        Box(Modifier.matchParentSize().glassBackdropSource(glass).background(MaterialTheme.colorScheme.background))
                        ArdttNavigationBar(
                            items = listOf(
                                ArdttNavItem("tunnel", "Главная", Icons.Outlined.VpnKey),
                                ArdttNavItem("profiles", "Профили", Icons.Outlined.Folder),
                                ArdttNavItem("apps", "Обход", Icons.Outlined.FilterList),
                                ArdttNavItem("settings", "Настройки", Icons.Outlined.Settings),
                            ),
                            selectedRoute = route.value, onSelect = {}, modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        for ((n, r) in listOf("settings", "tunnel", "apps").withIndex()) {
            route.value = r
            compose.mainClock.advanceTimeBy(1200)
            compose.onRoot().captureRoboImage("build/outputs/roborazzi/train_bar_${theme}_$n.png")
        }
        route.value = "tunnel"
        going.value = true
        compose.mainClock.advanceTimeBy(7000)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/train_bar_${theme}_going.png")
    }

    @Test fun light() = shot("light")

    @Test fun dark() = shot("dark")
}

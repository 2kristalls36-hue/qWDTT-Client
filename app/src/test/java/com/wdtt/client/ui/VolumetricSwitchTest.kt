package com.wdtt.client.ui

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.ui.home.SettingsScreen
import com.wdtt.client.ui.home.VolumetricText
import com.wdtt.client.ui.theme.ArdttTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Объёмная панель» is offered only with the liquid glass on, right under it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h4000dp-xhdpi")
class VolumetricSwitchTest {
    @get:Rule val compose = createComposeRule()
    private val lite = LiteSettings(ApplicationProvider.getApplicationContext<Context>())

    @After fun reset() = runBlocking { lite.saveLiquidGlass(false); Unit }

    @Test fun shownUnderTheGlassOnlyWithIt() {
        runBlocking { lite.saveLiquidGlass(false) }
        compose.setContent { ArdttTheme("light") { SettingsScreen() } }
        compose.waitForIdle()
        compose.onNodeWithText("Жидкое стекло").fetchSemanticsNode()
        compose.onAllNodesWithText(VolumetricText.TITLE).assertCountEquals(0)

        runBlocking { lite.saveLiquidGlass(true) }
        compose.waitForIdle()
        fun top(text: String, substring: Boolean = false) =
            compose.onNodeWithText(text, substring = substring).fetchSemanticsNode().boundsInRoot
        val glassHint = top("Панель вкладок отображается в виде стекла.", substring = true)
        val volumetric = top(VolumetricText.TITLE)
        val magnet = top("Магнит")
        assertTrue("under the glass: $glassHint / $volumetric", volumetric.top >= glassHint.bottom)
        assertTrue("before the magnet: $volumetric / $magnet", volumetric.bottom <= magnet.top)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings_beta_glass.png")
        println("SHOT ${top("Функции в разработке.", substring = true).top} ${magnet.bottom}")

        runBlocking { lite.saveLiquidGlass(false) }
        compose.waitForIdle()
        compose.onAllNodesWithText(VolumetricText.TITLE).assertCountEquals(0)
    }
}

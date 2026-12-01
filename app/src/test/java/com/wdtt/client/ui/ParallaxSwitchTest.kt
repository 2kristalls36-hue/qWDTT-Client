package com.wdtt.client.ui

import android.content.Context
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.ui.home.ParallaxText
import com.wdtt.client.ui.home.SettingsScreen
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

/** «Параллакс» is a beta switch of its own, after the glass; «Объёмная панель» is gone (it is the glass bar now). */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h4000dp-xhdpi")
class ParallaxSwitchTest {
    @get:Rule val compose = createComposeRule()
    private val lite = LiteSettings(ApplicationProvider.getApplicationContext<Context>())

    @After fun reset() = runBlocking { lite.saveParallax(false); lite.saveLiquidGlass(false); Unit }

    @Test fun ownSwitchAfterTheGlass() {
        runBlocking { lite.saveParallax(false); lite.saveLiquidGlass(true) }
        compose.setContent { ArdttTheme("light") { SettingsScreen() } }
        compose.waitForIdle()
        compose.onAllNodesWithText("Объёмная панель").assertCountEquals(0)
        fun box(text: String, substring: Boolean = false) =
            compose.onNodeWithText(text, substring = substring).fetchSemanticsNode().boundsInRoot
        val glassHint = box("Панель вкладок отображается в виде стекла.", substring = true)
        val parallax = box(ParallaxText.TITLE)
        val magnet = box("Магнит")
        assertTrue("after the glass: $glassHint / $parallax", parallax.top >= glassHint.bottom)
        assertTrue("before the magnet: $parallax / $magnet", parallax.bottom <= magnet.top)
        compose.onNodeWithText(ParallaxText.OFF).fetchSemanticsNode()

        runBlocking { lite.saveParallax(true) }
        compose.waitForIdle()
        // With the glass on the parallax also makes the glass bar a tray.
        compose.onNodeWithText(ParallaxText.ON_GLASS).fetchSemanticsNode()
        // Not tied to the glass.
        runBlocking { lite.saveLiquidGlass(false) }
        compose.waitForIdle()
        compose.onNodeWithText(ParallaxText.TITLE).fetchSemanticsNode()
        compose.onNodeWithText(ParallaxText.ON).fetchSemanticsNode()
    }
}

package com.wdtt.client.ui

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.MainActivity
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.testing.FakeAndroidKeyStore
import com.wdtt.client.testing.tab
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/**
 * A tap on a tab far away: the screen left and the chosen one slide side by side, as
 * between neighbours, while the droplet travels; the screens in between never show.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xxhdpi")
class FarTabTransitionTest {
    @get:Rule val compose = createEmptyComposeRule()

    /** The name of the first section of the settings: in view whatever comes below it. */
    private val SETTINGS_TOP = com.wdtt.client.ui.profiles.VkAccountText.METHOD_TITLE.uppercase()

    private fun step(ms: Long) { compose.mainClock.advanceTimeBy(ms); ShadowLooper.idleMainLooper() }

    private fun start() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        runBlocking {
            FakeAndroidKeyStore.install()
            LiteSettings(ctx).savePowerLevel(PowerLevel.Balanced)
            LiteSettings(ctx).saveSimpleMode(false)
        }
        compose.mainClock.autoAdvance = false
        ActivityScenario.launch(MainActivity::class.java)
        repeat(10) { Thread.sleep(100); ShadowLooper.idleMainLooper(); step(160) }
        // The other screens are made a little after the start.
        step(KEEP_PAGES_AFTER_MS + 4 * KEEP_PAGES_STEP_MS)
        repeat(4) { Thread.sleep(50); step(100) }
    }

    /** Left and right edges of the first node with [text] (or that description), not cut by the screen. */
    private fun span(text: String, description: Boolean = false): ClosedFloatingPointRange<Float> {
        val nodes = (if (description) compose.onAllNodesWithContentDescription(text, useUnmergedTree = true)
            else compose.onAllNodesWithText(text, substring = true, useUnmergedTree = true)).fetchSemanticsNodes()
        assertTrue("no «$text»", nodes.isNotEmpty())
        // The topmost: a screen's title, not the tab of the same name at the bottom.
        val n = nodes.minBy { it.positionInRoot.y }
        return n.positionInRoot.x..(n.positionInRoot.x + n.size.width)
    }

    private fun onScreen(s: ClosedFloatingPointRange<Float>, width: Float) = s.endInclusive > 1f && s.start < width - 1f

    @Test fun farTabSlidesOnlyTheTwoScreens() {
        start()
        val width = compose.onRoot().fetchSemanticsNode().boundsInRoot.width
        val homeAtRest = span("Подключиться", description = true)
        // Before the tap the settings are three screens to the right in the strip.
        val settingsAtRest = span(SETTINGS_TOP).start - 3 * width
        compose.tab("Настройки").performClick()
        var both = 0
        repeat(70) { i ->
            step(16)
            if (i % 3 == 0) captureScreenRoboImage("build/outputs/roborazzi/fartab/%02d.png".format(i / 3))
            val home = span("Подключиться", description = true)
            val settings = span(SETTINGS_TOP)
            // The screens in between («Профили», «Обход») never come into view.
            assertTrue("frame $i: «Обход» in view", !onScreen(span("Мимо туннеля"), width))
            assertTrue("frame $i: «Профили» in view", !onScreen(span("Профили"), width))
            if (onScreen(home, width) && onScreen(settings, width)) {
                both++
                // Side by side: the chosen screen follows right behind the one left.
                assertEquals("frame $i", home.start - homeAtRest.start + width, settings.start - settingsAtRest, width * 0.02f)
            }
        }
        assertTrue("the two screens were never seen sliding together ($both frames)", both >= 4)
        // Landed: the settings are where they belong, the main screen is out of view.
        assertEquals(settingsAtRest, span(SETTINGS_TOP).start, width * 0.01f)
        assertTrue(!onScreen(span("Подключиться", description = true), width))

        // And back: the main screen comes in from the left, right beside the settings.
        compose.tab("Главная").performClick()
        both = 0
        repeat(70) { i ->
            step(16)
            val home = span("Подключиться", description = true)
            val settings = span(SETTINGS_TOP)
            assertTrue("back, frame $i: «Обход» in view", !onScreen(span("Мимо туннеля"), width))
            assertTrue("back, frame $i: «Профили» in view", !onScreen(span("Профили"), width))
            if (onScreen(home, width) && onScreen(settings, width)) {
                both++
                assertEquals("back, frame $i", home.start - homeAtRest.start + width, settings.start - settingsAtRest, width * 0.02f)
            }
        }
        assertTrue("back: the two screens were never seen sliding together ($both frames)", both >= 4)
        assertEquals(homeAtRest.start, span("Подключиться", description = true).start, width * 0.01f)
    }
}

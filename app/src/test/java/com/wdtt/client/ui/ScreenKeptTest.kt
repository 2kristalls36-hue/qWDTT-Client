package com.wdtt.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import com.wdtt.client.testing.tab
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import com.wdtt.client.MainActivity
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.motion.LocalScreenShown
import com.wdtt.client.ui.motion.loopWhileShown
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The screens of the tab strip are kept: going back to the main screen after another tab
 * shows it as it was left. Before, it was made again and began with the power level read at
 * the start of the app, then slid over to the saved one (seen as a dark card and a grey
 * button flashing by).
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xxhdpi")
class ScreenKeptTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun step(ms: Long) = compose.mainClock.advanceTimeBy(ms)


    private fun settle() {
        // DataStore writes and reads come back on other threads.
        repeat(6) {
            Thread.sleep(100)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            step(100)
        }
    }

    @Test fun mainScreenComesBackAsItWasLeft() {
        compose.mainClock.autoAdvance = false
        step(800)
        val lite = LiteSettings(compose.activity)
        val started = runBlocking { lite.powerLevel.first() }
        val simple = runBlocking { lite.simpleMode.first() }
        runBlocking { lite.saveSimpleMode(false) }
        // A level other than the one read at the start, chosen while the app is open.
        val chosen = if (started == PowerLevel.Maximum) PowerLevel.Stable else PowerLevel.Maximum
        runBlocking { lite.savePowerLevel(chosen) }
        settle()
        // The other screens are made a little after the start.
        step(com.wdtt.client.ui.KEEP_PAGES_AFTER_MS + 4 * com.wdtt.client.ui.KEEP_PAGES_STEP_MS)
        settle()
        compose.onAllNodesWithText(chosen.title).fetchSemanticsNodes().let { assert(it.isNotEmpty()) { "level not shown" } }
        // The settings are already there while the main screen is shown.
        assert(compose.onAllNodesWithText(com.wdtt.client.ui.profiles.VkAccountText.METHOD_TITLE.uppercase()).fetchSemanticsNodes().isNotEmpty()) {
            "the settings are not kept beside the main screen"
        }

        compose.tab("Настройки").performClick()
        step(1500)
        compose.tab("Главная").performClick()
        // Frame by frame on the way back: never the level of the start.
        repeat(40) {
            step(16)
            assertEquals(
                "the main screen showed the level of the start on the way back",
                0, compose.onAllNodesWithText(started.title).fetchSemanticsNodes().size,
            )
        }
        runBlocking { lite.savePowerLevel(started); lite.saveSimpleMode(simple) }
        settle()
    }
}

/** An endless animation stops out of view and goes on in view. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LoopWhileShownTest {
    @get:Rule val compose = createComposeRule()

    @Test fun simpleModeFreezesDecorationUntilDisabled() {
        compose.mainClock.autoAdvance = false
        var simple by mutableStateOf(true)
        var value = -1f
        compose.setContent {
            CompositionLocalProvider(LocalSimpleMode provides simple) {
                value = loopWhileShown(1000, "test", from = 0.4f).value
            }
        }
        compose.mainClock.advanceTimeBy(500)
        assertEquals(0.4f, value)
        simple = false
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(500)
        assertNotEquals(0.4f, value)
        simple = true
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(500)
        assertEquals(0.4f, value)
    }

    @Test fun restsOutOfViewMovesInView() {
        compose.mainClock.autoAdvance = false
        var shown by mutableStateOf(false)
        var value = -1f
        compose.setContent {
            CompositionLocalProvider(LocalScreenShown provides shown) {
                val v by loopWhileShown(1000, "test")
                value = v
            }
        }
        compose.mainClock.advanceTimeBy(700)
        assertEquals(0f, value)
        shown = true
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(300)
        compose.mainClock.advanceTimeBy(300)
        assertNotEquals(0f, value)
        shown = false
        Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(100)
        assertEquals(0f, value)
    }
}

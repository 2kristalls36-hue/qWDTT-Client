package com.wdtt.client.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.lite.StartupSettings
import com.wdtt.client.ui.home.TunnelUiState
import com.wdtt.client.ui.motion.Haptic
import com.wdtt.client.ui.theme.ArdttTheme
import com.wdtt.client.ui.welcome.Scene
import com.wdtt.client.ui.welcome.Story
import com.wdtt.client.ui.welcome.WelcomeFilm
import com.wdtt.client.ui.welcome.cues
import kotlin.math.abs
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class WelcomeFilmTest {
    @get:Rule val compose = createComposeRule()

    private fun scene(w: Float, h: Float) = Scene().apply {
        width = w; height = h; density = 1f
        spots["badge"] = androidx.compose.ui.geometry.Rect(w - 68f, 90f, w - 16f, 142f)
    }

    /** Neither the camera nor what it shows jumps: checked on every kind of window. */
    @Test fun theCameraIsSmooth() {
        for ((w, h) in listOf(390f to 844f, 360f to 640f, 800f to 1280f, 1280f to 800f)) {
            val scene = scene(w, h)
            val step = 1f / 60f
            val out = FloatArray(3)
            fun at(t: Float): FloatArray { Story.eye(t, scene).see(0f, 0f, 0f, out); return out.copyOf() }
            var worst = 0f; var where = 0f
            var a = at(Story.LAND + 0.01f); var b = at(Story.LAND + 0.01f + step); var t = Story.LAND + 0.01f + 2 * step
            while (t < Story.END) {
                val c = at(t)
                // In screen heights, relative to how near it is.
                val jerk = maxOf(abs(c[0] - 2 * b[0] + a[0]), abs(c[1] - 2 * b[1] + a[1])) / maxOf(1f, c[2]) / h
                if (jerk > worst) { worst = jerk; where = t }
                a = b; b = c; t += step
            }
            assertTrue("$w×$h: $worst at $where", worst < 0.002f)
        }
    }

    /** At the end every piece lies exactly where the real main screen has it. */
    @Test fun theEndIsFlat() {
        for ((w, h) in listOf(390f to 844f, 800f to 1280f, 1280f to 800f)) {
            // The film melts only over a picture that stands still.
            for (at in listOf(Story.MELT, Story.END)) {
            val eye = Story.eye(at, scene(w, h)); val out = FloatArray(3)
            for ((x, y) in listOf(0f to 0f, 150f to -300f, -190f to 400f)) {
                eye.see(x, y, 0f, out)
                assertEquals(x, out[0], 0.5f); assertEquals(y, out[1], 0.5f)
            }
            assertTrue(Story.apart(at) < 0.01f)
            }
        }
    }

    @Test fun theStoryGoesInOrder() {
        val order = listOf(Story.LAND, Story.LISTS, Story.HOME, Story.RINGS, Story.SLIDE, Story.MENU, Story.PICK, Story.MENU_END, Story.PRESS, Story.CONNECT, Story.ON, Story.OFF, Story.MELT, Story.END)
        assertEquals(order.sorted(), order)
        assertEquals(PowerLevel.Maximum, Story.level(Story.MENU)); assertEquals(TunnelUiState.On, Story.tunnel(Story.ON))
        // It ends in the colours of the real screen.
        for (level in PowerLevel.entries) assertEquals(level, Story.level(Story.MELT, level.ordinal / 2f))
        // Long enough to see it connected, with the figures.
        assertTrue(Story.OFF - Story.ON >= 3f)
        assertEquals(TunnelUiState.Off, Story.tunnel(Story.END))
    }

    @Test fun theVibrationFollowsTheScript() {
        assertTrue(cues.any { it.kind == Haptic.Connected && it.at == Story.ON && it.button })
        assertTrue(cues.any { it.kind == Haptic.Disconnected && it.at == Story.OFF && it.button })
        assertTrue(cues.any { it.kind == Haptic.Reject && it.at > Story.LISTS && it.at < Story.LISTS + 0.5f })
        assertTrue(cues.zipWithNext().all { (a, b) -> a.at <= b.at })
    }

    @Test fun itCanBeSkippedAndEndsByItself() {
        var ended = 0
        compose.mainClock.autoAdvance = false
        val scene = Scene()
        compose.setContent { ArdttTheme("dark") { WelcomeFilm(scene) { ended++ } } }
        repeat(60) { compose.mainClock.advanceTimeByFrame() }
        assertTrue(scene.time > 0.3f)
        compose.onNodeWithText("Пропустить").performSemanticsAction(SemanticsActions.OnClick)
        repeat(60) { compose.mainClock.advanceTimeByFrame() }
        assertEquals(1, ended)
    }

    @Test fun onlyTheFirstOpeningAndNotInSimpleMode() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val lite = LiteSettings(context)
        lite.takeWelcome()
        assertFalse(lite.takeWelcome())
        assertTrue(StartupSettings.welcomes(context, simple = false))
        assertFalse(StartupSettings.welcomes(context, simple = true))
        android.provider.Settings.Global.putFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        assertFalse(StartupSettings.welcomes(context, simple = false))
        android.provider.Settings.Global.putFloat(context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        Unit
    }
}

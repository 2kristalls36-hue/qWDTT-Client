package com.wdtt.client.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.wdtt.client.MainActivity
import com.wdtt.client.ui.welcome.Story
import com.wdtt.client.ui.welcome.WelcomeShow
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The welcome film in the real window of the application, which the system makes again in the middle of it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class WelcomeRecreateTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @After fun end() = WelcomeShow.end()

    @Test fun theFilmGoesOnInAWindowMadeAgain() {
        compose.mainClock.autoAdvance = false
        fun run(frames: Int) = repeat(frames) {
            androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
            ShadowLooper.idleMainLooper()
            compose.mainClock.advanceTimeBy(40, ignoreFrameDuration = true)
            if (it % 5 == 0) com.github.takahirom.roborazzi.captureScreenRoboImage(java.io.File("build/outputs/welcome_recreate.png").path)
        }
        run(20)
        WelcomeShow.start()
        run(20)
        assertTrue(WelcomeShow.time > 0.3f)
        // Before the main screen has come, and over it.
        for (until in listOf(1f, Story.HOME + 1f)) {
            var left = 400
            while (WelcomeShow.time < until && left-- > 0) run(1)
            val at = WelcomeShow.time
            compose.activityRule.scenario.recreate()
            run(20)
            assertTrue("$at → ${WelcomeShow.time}", WelcomeShow.open && WelcomeShow.time > at)
        }
    }
}

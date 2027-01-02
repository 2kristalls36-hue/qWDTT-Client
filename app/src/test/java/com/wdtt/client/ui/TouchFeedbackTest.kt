package com.wdtt.client.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.ui.components.control.ArdttChoiceChip
import com.wdtt.client.ui.home.NoticeBell
import com.wdtt.client.ui.home.OpenRow
import com.wdtt.client.ui.motion.AppHaptics
import com.wdtt.client.ui.motion.Haptic
import com.wdtt.client.ui.motion.LocalAppHaptics
import com.wdtt.client.ui.motion.rememberAppHaptics
import com.wdtt.client.ui.profiles.ProfileStyleSheet
import com.wdtt.client.ui.profiles.colorStop
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TouchFeedbackTest {
    @get:Rule val compose = createComposeRule()
    private val felt = mutableListOf<Haptic>()
    private var enabled = true
    private val feedback = AppHaptics(null, { felt += it }) { enabled }

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) {
        compose.setContent {
            ArdttTheme("dark") {
                CompositionLocalProvider(LocalAppHaptics provides feedback, content = content)
            }
        }
    }

    private fun expect(vararg signals: Haptic) {
        compose.waitForIdle()
        assertEquals(signals.toList(), felt)
        felt.clear()
        // A second tap on the same option must stay silent even outside the tick limiter.
        ShadowSystemClock.advanceBy(Duration.ofMillis(120))
    }

    @Test fun feedbackIsMutedWhilePausedAndDoesNotReplayOnResume() {
        val owner = object : LifecycleOwner {
            override val lifecycle = LifecycleRegistry(this)
        }
        val activity = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        var clicks = 0
        val view = object : android.view.View(activity) {
            override fun performHapticFeedback(feedbackConstant: Int): Boolean { clicks++; return true }
        }
        lateinit var haptics: AppHaptics
        compose.setContent {
            CompositionLocalProvider(LocalView provides view, LocalLifecycleOwner provides owner) {
                haptics = rememberAppHaptics(true)
            }
        }
        compose.runOnIdle {
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
            haptics.perform(Haptic.Click)
            assertEquals(1, clicks)
            owner.lifecycle.currentState = Lifecycle.State.STARTED
            haptics.perform(Haptic.Confirm)
            owner.lifecycle.currentState = Lifecycle.State.RESUMED
            assertEquals(1, clicks)
            haptics.perform(Haptic.Click)
            assertEquals(2, clicks)
        }
    }

    @Test fun profileChoicesOnlyTickOnChange() {
        val p = ConnectionProfile("1", "Дом", "example.org", "", 8, 9000, "")
        show { ProfileStyleSheet(p, {}, {}) }
        expect()
        fun tap(name: String) = compose.onNode(hasContentDescription(name) and hasClickAction())
            .performScrollTo().performClick()
        tap("Сервер")
        expect(Haptic.Tick)
        tap("Сервер")
        expect()
        tap("Зелёный")
        expect(Haptic.Tick)
        tap("Зелёный")
        expect()
        tap("Палитра цветов")
        expect(Haptic.Click)
        compose.onNodeWithContentDescription("Яркость цвета")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(.3f) }
        expect(Haptic.Detent)
        compose.onNodeWithContentDescription("Яркость цвета")
            .performSemanticsAction(SemanticsActions.SetProgress) { it(.31f) }
        expect()
    }

    @Test fun colorWheelDoesNotRattleAtItsCentreOrAtRed() {
        assertEquals(colorStop(0f, .04f), colorStop(170f, .04f))
        assertEquals(colorStop(359f, 1f), colorStop(1f, 1f))
        assertNotEquals(colorStop(60f, .8f), colorStop(90f, .8f))
    }

    @Test fun permissionSummaryRefreshIsSilentAndTurningOffFeedbackKeepsActionsWorking() {
        val count = mutableStateOf(1)
        var taps = 0
        show { OpenRow("Разрешения", "Разрешено ${count.value} из 6") { taps++ } }
        expect()
        compose.runOnIdle { count.value++ }
        expect()
        compose.onNodeWithText("Разрешения").performClick()
        expect(Haptic.Click)
        enabled = false
        compose.onNodeWithText("Разрешения").performClick()
        expect()
        assertEquals(2, taps)
    }

    @Test fun notificationBellHasOneClickAndNoPulseOnOpen() {
        show { NoticeBell(emptyList()) {} }
        expect()
        compose.onNodeWithContentDescription("Уведомления").performClick()
        expect(Haptic.Click)
    }

    @Test fun subdomainFilterTicksInBothDirections() {
        val checked = mutableStateOf(false)
        show {
            ArdttChoiceChip("С поддоменами", checked.value, true,
                onClick = { checked.value = !checked.value }, canDeselect = true)
        }
        repeat(2) {
            compose.onNodeWithText("С поддоменами").performClick()
            expect(Haptic.Tick)
        }
    }
}

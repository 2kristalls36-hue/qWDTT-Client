package com.wdtt.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.ui.home.CallRecoveryText
import com.wdtt.client.ui.home.TrainingEntry
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Обучение» in the settings: one button, every film in the list behind it. */
@OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h804dp-xhdpi")
class TrainingSettingsTest {
    @get:Rule val compose = createComposeRule()

    /** The button is there alone; a tap brings the list up. */
    private fun show(theme: String = "dark", simple: Boolean = false, recording: Boolean = true) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(theme) {
                CompositionLocalProvider(LocalSimpleMode provides simple) { Box(Modifier.padding(16.dp)) { TrainingEntry(recording = recording) } }
            }
        }
        settle()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.onNode(hasText("Настройка обхода")).assertDoesNotExist()
        tap("Обучение")
        compose.onNode(hasText("Настройка обхода") and inWindow).assertExists()
    }

    private val inWindow = hasAnyAncestor(isDialog())
    private val close = hasContentDescription("Закрыть") and inWindow

    private fun settle() = repeat(8) { compose.mainClock.advanceTimeBy(100); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
    private fun tap(title: String) { compose.onNode(hasText(title) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick); settle() }
    private fun close() { compose.onNode(close).performSemanticsAction(SemanticsActions.OnClick); settle() }

    /** The film takes the place of the list; closed, it gives the list back; the list closes for good. */
    private fun opens(title: String) {
        show()
        tap(title)
        compose.onNode(hasText(title) and hasClickAction()).assertDoesNotExist()
        compose.onNode(hasText(title) and inWindow).assertExists()
        close()
        compose.onNode(hasText(title) and hasClickAction()).assertExists()
        close()
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    private fun phone(available: Boolean) {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        org.robolectric.Shadows.shadowOf(app.packageManager)
            .setSystemFeature(android.content.pm.PackageManager.FEATURE_TELEPHONY_CALLING, available)
    }

    @Test fun callLessonOpensAndGoesBackToTheList() {
        phone(true)
        show()
        tap(CallRecoveryText.GUIDE)
        // The saved choice is read asynchronously before the sheet appears.
        compose.waitUntil(5_000) {
            compose.mainClock.advanceTimeBy(80)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            compose.onAllNodes(hasText(CallRecoveryText.PRIVACY) and inWindow).fetchSemanticsNodes().isNotEmpty()
        }
        settle()
        compose.onNode(hasText(CallRecoveryText.PRIVACY) and inWindow).assertExists()
        picture("calls")
        tap(CallRecoveryText.SKIP)
        compose.onNode(hasText(CallRecoveryText.GUIDE) and hasClickAction()).assertExists()
    }

    @Test fun noCallLessonOnADeviceWithoutVoiceCalls() {
        phone(false)
        show()
        compose.onNode(hasText(CallRecoveryText.GUIDE)).assertDoesNotExist()
    }

    @Test fun first() = opens("Первое подключение")
    @Test fun profiles() = opens("Работа с профилями")
    @Test fun bypass() = opens("Настройка обхода")
    @Test fun access() = opens("Подключение и разрешения")
    @Test fun recording() = opens("Как работает запись")

    @Test fun withoutRecordingThereIsNoFilmAboutIt() {
        show(recording = false)
        compose.onNode(hasText("Как работает запись")).assertDoesNotExist()
    }

    /** The welcome film covers the whole application: the list goes, the film starts; simple mode has none. */
    @Test fun welcome() {
        show()
        tap("Приветствие")
        assertTrue(com.wdtt.client.ui.welcome.WelcomeShow.open)
        compose.onNode(isDialog()).assertDoesNotExist()
        com.wdtt.client.ui.welcome.WelcomeShow.end()
    }
    @Test fun noWelcomeInSimpleMode() { show(simple = true); compose.onNode(hasText("Приветствие")).assertDoesNotExist() }

    private fun picture(name: String) = captureScreenRoboImage("build/outputs/roborazzi/training_$name.png")
    @Test fun dark() { show("dark"); picture("dark") }
    @Test fun simple() { show("light", simple = true); picture("simple") }
}

package com.wdtt.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.home.TrainingSection
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Обучение» in the settings: every film is in the list and opens at once. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w393dp-h804dp-xhdpi")
class TrainingSettingsTest {
    @get:Rule val compose = createComposeRule()

    private fun show(theme: String = "dark", simple: Boolean = false, recording: Boolean = true) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(theme) {
                CompositionLocalProvider(LocalSimpleMode provides simple) { Box(Modifier.testTag("list").padding(16.dp)) { TrainingSection(recording) } }
            }
        }
        settle()
    }

    private fun settle() = repeat(8) { compose.mainClock.advanceTimeBy(100); org.robolectric.shadows.ShadowLooper.idleMainLooper() }

    private fun opens(title: String) {
        show()
        compose.onNode(isDialog()).assertDoesNotExist()
        compose.onNode(hasText(title) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        compose.onNode(hasText(title) and hasAnyAncestor(isDialog())).assertExists()
        // Only looked at: nothing starts from here.
        compose.onNode(androidx.compose.ui.test.hasContentDescription("Закрыть") and hasAnyAncestor(isDialog())).performSemanticsAction(SemanticsActions.OnClick)
        settle()
        compose.onNode(isDialog()).assertDoesNotExist()
    }

    @Test fun first() = opens("Первое подключение")
    @Test fun profiles() = opens("Работа с профилями")
    @Test fun bypass() = opens("Настройка обхода")
    @Test fun recording() = opens("Как работает запись")

    @Test fun withoutRecordingThereIsNoFilmAboutIt() {
        show(recording = false)
        compose.onNode(hasText("Как работает запись")).assertDoesNotExist()
        compose.onNode(hasText("Настройка обхода")).assertExists()
    }

    /** The welcome film covers the whole application, so it only starts here; simple mode has none. */
    @Test fun welcome() {
        show()
        compose.onNode(hasText("Приветствие") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        assertTrue(com.wdtt.client.ui.welcome.WelcomeShow.open)
        com.wdtt.client.ui.welcome.WelcomeShow.end()
    }
    @Test fun noWelcomeInSimpleMode() { show(simple = true); compose.onNode(hasText("Приветствие")).assertDoesNotExist() }

    private fun picture(name: String) { compose.onNodeWithTag("list").captureRoboImage("build/outputs/roborazzi/training_$name.png") }
    @Test fun dark() { show("dark"); picture("dark") }
    @Test fun light() { show("light"); picture("light") }
    @Test fun simple() { show("light", simple = true); picture("simple") }
}

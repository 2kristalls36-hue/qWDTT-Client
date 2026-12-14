package com.wdtt.client.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import com.wdtt.client.ui.components.layout.GlassHeaderPage
import com.wdtt.client.ui.components.layout.LocalBarDocked
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.components.control.ArdttChoice
import com.wdtt.client.ui.components.control.filledButtonPair
import com.wdtt.client.ui.components.control.SettingsChoices
import com.wdtt.client.ui.home.SwitchLine
import com.wdtt.client.ui.theme.ArdttDarkColorScheme
import com.wdtt.client.ui.theme.ArdttLightColorScheme
import com.wdtt.client.ui.theme.ArdttSurface
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class FilledButtonContrastTest {
    @Test fun bothThemesAndBackdropExtremes() {
        for (scheme in listOf(ArdttLightColorScheme, ArdttDarkColorScheme)) {
            for (fill in listOf(scheme.primary, scheme.error)) {
                for (alpha in listOf(1f, 0.8f)) {
                    val pair = filledButtonPair(fill.copy(alpha = alpha), fill)
                    for (backdrop in listOf(Color.Black, Color.White, scheme.surface)) {
                        assertTrue(ArdttSurface.contrastRatio(pair.content, pair.container.compositeOver(backdrop)) >= 4.5f)
                    }
                }
            }
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsControlsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun switchHasOneTarget() {
        val checked = mutableStateOf(false)
        compose.setContent { SwitchLine("Вибрация", checked.value) { checked.value = it } }
        compose.onAllNodes(isToggleable(), useUnmergedTree = true).assertCountEquals(1)
        val row = compose.onNodeWithText("Вибрация")
        row.assertHeightIsAtLeast(48.dp).assertIsOff().performTouchInput { click(androidx.compose.ui.geometry.Offset(10f, center.y)) }
        row.assertIsOn()
    }

    @Test fun switchRowFeltAgainOnlyAfterHold() {
        assertTrue(!com.wdtt.client.ui.home.switchHeld(1_000L, 1_100L))
        assertTrue(com.wdtt.client.ui.home.switchHeld(1_000L, 1_000L + com.wdtt.client.ui.motion.DROPLET_TAP_MS))
        assertTrue(!com.wdtt.client.ui.home.switchHeld(0L, 5_000L))
    }

    @Test fun narrowChoicesWrapInOneRow() {
        val labels = listOf("VK Teams", "Аккаунт VK", "Ссылка")
        compose.setContent {
            Column(Modifier.width(260.dp)) {
                SettingsChoices(labels.map { ArdttChoice(it, it) }, labels.last(), {})
            }
        }
        val bounds = labels.map { compose.onNodeWithText(it).assertIsDisplayed().getUnclippedBoundsInRoot() }
        assertTrue(bounds.zipWithNext().all { (a, b) -> a.right <= b.left && a.top == b.top })
        compose.onNodeWithText(labels.last()).assertIsSelected()
        // Equal segments: label centres are evenly spaced.
        val steps = bounds.map { (it.left + it.right) / 2 }.zipWithNext { a, b -> b - a }
        assertTrue(steps.all { kotlin.math.abs(it.value - steps.first().value) <= 1f })
        val results = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
        compose.onNodeWithText(labels.last(), useUnmergedTree = true)
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) {
                it(results)
            }
        val layout = results.single()
        assertTrue(layout.lineCount <= 2 && !layout.hasVisualOverflow)
        assertTrue((0 until layout.lineCount).none { layout.isLineEllipsized(it) })
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings_choices_narrow.png")
    }

    private fun choices(enabled: Boolean = true, simple: Boolean = false) {
        val selected = mutableStateOf("A")
        compose.setContent {
            CompositionLocalProvider(LocalSimpleMode provides simple) {
                Column(Modifier.width(300.dp)) {
                    SettingsChoices(listOf("A", "B", "C").map { ArdttChoice(it, it) },
                        selected.value, { selected.value = it }, enabled)
                }
            }
        }
    }

    @Test fun tapSelects() {
        choices()
        compose.onNodeWithText("B").assertHeightIsAtLeast(52.dp).performTouchInput { click() }
        compose.onNodeWithText("B").assertIsSelected()
    }

    @Test fun dragSnapsToNearest() {
        choices()
        compose.onNodeWithText("A").performTouchInput {
            swipe(center, androidx.compose.ui.geometry.Offset(width * 1.8f, center.y))
        }
        compose.onNodeWithText("B").assertIsSelected()
    }

    @Test fun disabledIgnoresTouch() {
        choices(enabled = false)
        compose.onNodeWithText("B").assertIsNotEnabled().performTouchInput { click() }
        compose.onNodeWithText("A").performTouchInput { swipeRight() }
        compose.onNodeWithText("A").assertIsSelected()
    }

    @Test fun simpleSegments() {
        choices(simple = true)
        compose.onAllNodes(isSelectable()).assertCountEquals(3)
        compose.onNodeWithText("C").performClick().assertIsSelected()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings_segments_simple.png")
    }

    @Test fun contentUnderChrome() {
        compose.mainClock.autoAdvance = false
        val docked = mutableStateOf(false)
        compose.setContent {
            CompositionLocalProvider(LocalBarDocked provides docked.value) {
                GlassHeaderPage(title = "Настройки", scrolled = true, backdrop = null) {
                    Column {
                        repeat(80) { Text("Подключение • Интерфейс • Подписка") }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(800)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings_edges_floating.png")
        compose.runOnIdle { docked.value = true }
        compose.mainClock.advanceTimeBy(800)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings_edges_docked.png")
    }
}

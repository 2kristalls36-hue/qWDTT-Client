package com.wdtt.client.ui.apps

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.click
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Обход»: an app is turned on or off only by its switch, not by a tap on the row. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h200dp-xhdpi")
class AppRowTest {
    @get:Rule val compose = createComposeRule()

    @Test fun onlyTheSwitchToggles() {
        val toggles = mutableListOf<Boolean>()
        compose.setContent {
            ArdttTheme("light") {
                AppRow(AppItem("org.example.maps", "Карты", system = false), checked = false) { toggles += it }
            }
        }
        // A tap on the name (as when scrolling stops on a row): nothing changes.
        compose.onNodeWithText("Карты", useUnmergedTree = true).performTouchInput { click() }
        compose.onNodeWithText("org.example.maps", useUnmergedTree = true).performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(emptyList<Boolean>(), toggles)
        // The switch turns it on.
        compose.onNode(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Switch), useUnmergedTree = true).performClick()
        compose.waitForIdle()
        assertEquals(listOf(true), toggles)
    }
}

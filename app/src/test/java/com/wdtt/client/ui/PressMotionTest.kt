package com.wdtt.client.ui

import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import com.wdtt.client.lite.SubscriptionTone
import com.wdtt.client.ui.home.PressMotion
import com.wdtt.client.ui.home.ProfileChip
import com.wdtt.client.ui.home.StatKind
import com.wdtt.client.ui.home.StatsRow
import com.wdtt.client.ui.home.Traffic
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.unit.dp
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The profile chip and the tiles under the button shrink a little under a finger. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h400dp-xxhdpi")
class PressMotionTest {
    @get:Rule val compose = createComposeRule()
    private val opened = mutableListOf<String>()

    private fun show(visible: Boolean = true) {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(themeMode = "light") {
                Column {
                    ProfileChip("Home", null, SubscriptionTone.Normal, null) { opened += "Home" }
                    StatsRow(visible, 1L, Traffic(1.0, 1.0, false, false), Color.Blue, 48L) {
                        opened += when (it) { StatKind.Time -> "Время"; StatKind.Traffic -> "Трафик"; StatKind.Ping -> "Пинг" }
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(1000)
    }

    private fun words(text: String): SemanticsNode = compose.onNodeWithText(text, useUnmergedTree = true).fetchSemanticsNode()

    /** Width of the words under a finger to that at rest; the button's own bounds must not change. */
    private fun pressed(text: String): Float {
        val button = compose.onNode(hasText(text) and hasClickAction())
        val rest = words(text).boundsInRoot
        val place = button.fetchSemanticsNode().touchBoundsInRoot
        button.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(600)
        val held = words(text).boundsInRoot
        assertEquals("the place to tap of $text", place, button.fetchSemanticsNode().touchBoundsInRoot)
        button.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(600)
        assertEquals("$text back at rest", rest.width, words(text).boundsInRoot.width, 0.5f)
        return held.width / rest.width
    }

    @Test fun shrinksAndOpens() {
        show()
        val all = listOf("Home", "Время", "Трафик", "Пинг")
        for (text in all) assertEquals(text, 0.96f, pressed(text), 0.01f)
        assertEquals(all, opened)
    }

    @Test fun staysStillWithoutAnimations() {
        Settings.Global.putFloat(RuntimeEnvironment.getApplication().contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 0f)
        show()
        for (text in listOf("Home", "Время", "Трафик", "Пинг")) assertEquals(text, 1f, pressed(text), 0.0001f)
        assertEquals(4, opened.size)
    }

    /** The name opens the card, the term with the arrow the list; without a choice there is one button. */
    @Test fun theArrowIsAButtonOfItsOwn() {
        compose.mainClock.autoAdvance = false
        val more = mutableStateOf(true)
        compose.setContent {
            ArdttTheme(themeMode = "light") {
                ProfileChip(
                    "Home", "23 дня", SubscriptionTone.Normal, 23L,
                    onChoose = if (more.value) ({ opened += "list" }) else null,
                ) { opened += "card" }
            }
        }
        compose.mainClock.advanceTimeBy(1000)
        val arrow = compose.onNode(hasContentDescription("Выбрать профиль") and hasClickAction())
        val chip = compose.onNode(hasText("Home") and hasClickAction())
        for (node in listOf(arrow, chip)) node.assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        // Held at its very edge the arrow keeps the finger, and the whole chip shrinks with it.
        val rest = words("Home").boundsInRoot.width
        arrow.performTouchInput { down(centerRight.copy(x = right - 1f)) }
        compose.mainClock.advanceTimeBy(600)
        assertEquals(0.96f, words("Home").boundsInRoot.width / rest, 0.01f)
        arrow.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(600)
        assertEquals(listOf("list"), opened)
        chip.performTouchInput { click() }
        compose.mainClock.advanceTimeBy(600)
        assertEquals(listOf("list", "card"), opened)
        // The term belongs to the arrow.
        compose.onNode(hasText("· 23 дня") and hasClickAction()).performTouchInput { down(centerLeft.copy(x = left + 6f)); up() }
        compose.mainClock.advanceTimeBy(600)
        assertEquals(listOf("list", "card", "list"), opened)
        more.value = false
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        compose.mainClock.advanceTimeBy(600)
        arrow.assertDoesNotExist()
    }

    @Test fun hiddenTilesAreNotButtons() {
        show(visible = false)
        assertTrue(compose.onAllNodes(hasText("Время") and hasClickAction()).fetchSemanticsNodes().isEmpty())
    }

    @Test fun values() {
        assertNull(PressMotion.indication)
        assertEquals(1f, PressMotion.scale(0f, false), 0f)
        assertEquals(0.96f, PressMotion.scale(1f, false), 0.0001f)
        assertEquals(1f, PressMotion.scale(1f, true), 0f)
    }
}

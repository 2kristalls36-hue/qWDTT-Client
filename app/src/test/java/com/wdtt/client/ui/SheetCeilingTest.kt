package com.wdtt.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.components.surface.ArdttSheetDefaults
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** No sheet runs into the status bar, however long it is and however high it asks to be. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class SheetCeilingTest {
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val bar = 100

    /** Top of the sheet over the free strip, px: the content starts right under the handle. */
    private fun top(fraction: Float?, scrollable: Boolean, height: Int): Float {
        // Stepped by hand: after other screen tests in the same process «idle» may never come, though
        // nothing is drawn any more. That the sheet itself comes to rest is checked below.
        compose.mainClock.autoAdvance = false
        var open by mutableStateOf(false)
        var measured = 0
        compose.setContent {
            ArdttTheme("light") {
                // The screens always read the insets; without a reader Compose does not listen to them.
                Box(Modifier.fillMaxWidth().statusBarsPadding())
                if (open) ArdttBottomSheet(onDismissRequest = {}, scrollable = scrollable, maxHeightFraction = fraction) {
                    val inner = if (scrollable) Modifier else Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                    Box(
                        Modifier.testTag("top").fillMaxWidth().height(1.dp)
                            .layout { m, c -> measured++; val p = m.measure(c); layout(p.width, p.height) { p.place(0, 0) } },
                    )
                    Column(inner) { Box(Modifier.fillMaxWidth().height(height.dp)) }
                }
            }
        }
        compose.runOnUiThread {
            val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.statusBars(), Insets.of(0, bar, 0, 0)).build()
            val content = compose.activity.findViewById<android.view.ViewGroup>(android.R.id.content)
            ViewCompat.dispatchApplyWindowInsets(content.getChildAt(0), insets)
        }
        steps(3)
        compose.runOnUiThread { open = true }
        steps(8)
        val before = measured
        assertTrue("the sheet was not laid out", before > 0)
        steps(10)
        assertEquals("the sheet keeps being laid out", before, measured)
        val handle = with(compose.density) { ArdttSheetDefaults.Handle.toPx() }
        return compose.onNodeWithTag("top").fetchSemanticsNode().positionInWindow.y - handle
    }

    private fun steps(n: Int) = repeat(n) {
        androidx.compose.runtime.snapshots.Snapshot.sendApplyNotifications()
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        compose.mainClock.advanceTimeBy(200)
    }

    private val limit get() = bar + with(compose.density) { ArdttSheetDefaults.TopGap.toPx() }

    @Test fun aLongSheetStopsUnderTheStatusBar() = assertEquals(limit, top(null, true, 3000), 2f)

    @Test fun aSheetOfAlmostTheWholeScreenDoesToo() = assertEquals(limit, top(0.99f, false, 3000), 2f)

    @Test fun aShortSheetIsAsHighAsItsContent() = assertTrue(top(null, true, 200) > 900f)
}

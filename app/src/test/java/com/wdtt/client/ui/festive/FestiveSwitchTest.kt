package com.wdtt.client.ui.festive

import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.wdtt.client.lite.PowerLevel
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

/** The New Year decoration comes on 31 December and goes on 3 January without a restart. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FestiveSwitchTest {
    @get:Rule val compose = createComposeRule()

    @After fun reset() { festiveDateOverride = null }

    @Test fun comesAndGoesWhileTheAppIsOpen() {
        festiveDateOverride = LocalDate.of(2026, 12, 30)
        val travelling = mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            val f = rememberFestive(PowerLevel.Maximum, travelling)
            Text(if (f.active) "on ${f.year}" else "off")
        }
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("off").assertExists()

        festiveDateOverride = LocalDate.of(2026, 12, 31)
        compose.mainClock.advanceTimeBy(61_000)
        compose.onNodeWithText("on 2027").assertExists()

        festiveDateOverride = LocalDate.of(2027, 1, 3)
        compose.mainClock.advanceTimeBy(61_000)
        compose.onNodeWithText("off").assertExists()
    }
}

package com.wdtt.client.ui.home

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.motion.AppHaptics
import com.wdtt.client.ui.motion.Haptic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Holding the logo: a charge that grows, then the secret, then the window. A tap: nothing. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LogoHoldTest {
    @get:Rule val compose = createComposeRule()

    @Test fun holdChargesThenOpens() {
        val felt = mutableListOf<Haptic>()
        val haptics = AppHaptics(null, { felt += it }) { true }
        var opened = 0
        compose.setContent {
            Box(Modifier.size(200.dp).testTag("logo").pointerInput(Unit) { logoHold(haptics) { opened++ } })
        }
        compose.onNodeWithTag("logo").performTouchInput { click() }
        compose.waitForIdle()
        assertEquals(0, opened)
        // The touch is felt at once, the rise not yet.
        assertEquals(listOf(Haptic.Click), felt)
        felt.clear()

        // Let go before the peak: the window does not open.
        compose.onNodeWithTag("logo").performTouchInput { longClick(durationMillis = 500) }
        compose.waitForIdle()
        assertEquals(0, opened)
        felt.clear()

        compose.onNodeWithTag("logo").performTouchInput { longClick(durationMillis = LOGO_HOLD_MS + 300) }
        compose.waitForIdle()
        assertEquals(1, opened)
        assertEquals(Haptic.Click, felt.first())
        assertTrue("charge felt: $felt", felt.size >= 7 && felt.drop(1).all { it == Haptic.Charge })
    }

    /** The rise: pauses shorter and shorter, each step stronger, full at the peak, within the hold. */
    @Test fun chargeRises() {
        val steps = logoCharge(LOGO_HOLD_MS - 120)
        assertTrue(steps.zipWithNext().all { (a, b) -> b.first <= a.first && b.second > a.second })
        assertEquals(1f, steps.last().second, 0.001f)
        assertTrue(steps.sumOf { it.first } <= LOGO_HOLD_MS - 120)
    }
}

/** Scrolling a list is felt as a light patter; a list at rest is still. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ScrollTicksTest {
    @get:Rule val compose = createComposeRule()

    @Test fun rowsGoingByAreFelt() {
        val felt = mutableListOf<Haptic>()
        val haptics = AppHaptics(null, { felt += it }) { true }
        // The clock is moved by hand: a list in a fling never lets the test wait for idle.
        compose.mainClock.autoAdvance = false
        compose.setContent {
            androidx.compose.runtime.CompositionLocalProvider(com.wdtt.client.ui.motion.LocalAppHaptics provides haptics) {
                val state = androidx.compose.foundation.lazy.rememberLazyListState()
                com.wdtt.client.ui.motion.ScrollTicks(state)
                androidx.compose.foundation.lazy.LazyColumn(Modifier.size(300.dp).testTag("list"), state = state) {
                    items(200) { androidx.compose.material3.Text("Row $it", Modifier.size(300.dp, 48.dp)) }
                }
            }
        }
        compose.mainClock.advanceTimeBy(500)
        assertTrue(felt.isEmpty())
        compose.onNodeWithTag("list").performTouchInput { swipeUp(durationMillis = 1500) }
        compose.mainClock.advanceTimeBy(3000)
        assertTrue("$felt", felt.isNotEmpty() && felt.all { it == Haptic.Scroll })
    }
}

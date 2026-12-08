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
        assertTrue("a tap felt $felt", felt.isEmpty())

        compose.onNodeWithTag("logo").performTouchInput { longClick(durationMillis = 900) }
        compose.waitForIdle()
        assertEquals(1, opened)
        assertTrue("charge felt: $felt", felt.count { it == Haptic.Charge } >= 3)
        assertEquals(Haptic.Secret, felt.last())
    }
}

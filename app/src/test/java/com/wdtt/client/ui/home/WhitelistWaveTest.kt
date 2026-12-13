package com.wdtt.client.ui.home

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WhitelistWaveTest {
    @Test fun fastCheckStillPlaysTwoCycles() {
        assertTrue(continueWhitelistWave(1, checking = false))
        assertFalse(continueWhitelistWave(2, checking = false))
    }

    @Test fun longCheckStopsAtFirstBoundaryAfterCompletion() {
        for (completed in 2 until MAX_WAVES) {
            assertTrue(continueWhitelistWave(completed, checking = true))
        }
        assertFalse(continueWhitelistWave(3, checking = false))
        // A stuck check does not keep the waves going.
        assertFalse(continueWhitelistWave(MAX_WAVES, checking = true))
    }
}

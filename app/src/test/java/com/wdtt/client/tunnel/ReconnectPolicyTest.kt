package com.wdtt.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectPolicyTest {
    @Test fun attemptsAreCountedUpToTheLimit() {
        val c = ReconnectPolicy.Counter()
        for (k in 1..10) {
            val s = c.attempt()
            assertEquals(k, s.attempt)
            assertFalse(s.stop)
        }
        assertTrue(c.attempt().stop)
        assertEquals(10, c.failures)
    }

    @Test fun liveWorkersStartTheCountOver() {
        val c = ReconnectPolicy.Counter()
        c.attempt(); c.attempt()
        c.reset()
        assertEquals(1, c.attempt().attempt)
    }

    @Test fun noNetworkPauseOrVkWaitIsNotAnAttempt() {
        assertFalse(ReconnectPolicy.counts(networkWait = true, trustedPause = false, vkWait = false))
        assertFalse(ReconnectPolicy.counts(networkWait = false, trustedPause = true, vkWait = false))
        assertFalse(ReconnectPolicy.counts(networkWait = false, trustedPause = false, vkWait = true))
        assertTrue(ReconnectPolicy.counts(false, false, false))
        val c = ReconnectPolicy.Counter()
        repeat(10) { assertFalse(c.attempt(counts = false).stop) }
        assertEquals(0, c.failures)
    }

    @Test fun streamsAliveForAMomentDoNotStartTheCountOver() {
        assertFalse(ReconnectPolicy.recovered(5_000L))
        assertFalse(ReconnectPolicy.recovered(59_999L))
        assertTrue(ReconnectPolicy.recovered(60_000L))
    }
}

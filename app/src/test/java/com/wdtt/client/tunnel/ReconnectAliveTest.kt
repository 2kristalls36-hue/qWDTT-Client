package com.wdtt.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectAliveTest {
    @Test fun freshStatsStartAndKeepTheRun() {
        assertEquals(1_000L, ReconnectPolicy.aliveSince(0L, 1_000L, 900L))
        assertEquals(1_000L, ReconnectPolicy.aliveSince(1_000L, 20_000L, 19_000L))
    }

    @Test fun staleStatsBreakTheRun() {
        assertEquals(0L, ReconnectPolicy.aliveSince(1_000L, 70_000L, 50_000L))
        assertEquals(0L, ReconnectPolicy.aliveSince(1_000L, 70_000L, 0L))
    }

    @Test fun statsFromTheFutureDoNotCount() {
        // The clock was set back: the stats look newer than now.
        assertEquals(0L, ReconnectPolicy.aliveSince(1_000L, 5_000L, 9_000L))
    }

    /** A hung connection (streams reported, stats stale until the 90 s check) is no success. */
    @Test fun hungConnectionNeverResetsTheCount() {
        var since = 0L
        val lastStats = 10_000L
        var reset = false
        for (now in 10_000L..100_000L step 1_000L) {
            since = ReconnectPolicy.aliveSince(since, now, lastStats)
            if (since > 0L && ReconnectPolicy.recovered(now - since)) reset = true
        }
        assertFalse(reset)
    }

    @Test fun aMinuteOfFreshStatsResetsTheCount() {
        var since = 0L
        var reset = false
        for (now in 10_000L..71_000L step 1_000L) {
            since = ReconnectPolicy.aliveSince(since, now, now - 500L)
            if (since > 0L && ReconnectPolicy.recovered(now - since)) reset = true
        }
        assertTrue(reset)
    }
}

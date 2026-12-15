package com.wdtt.client

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpectedNoiseTest {
    private val none = TransitionSnapshot(
        retiring = false,
        netChangedUntilMs = 0L,
        recoveringUntilMs = 0L,
    )
    private val retiring = TransitionSnapshot(
        retiring = true,
        netChangedUntilMs = 0L,
        recoveringUntilMs = 0L,
    )
    private val netChanged = TransitionSnapshot(
        retiring = false,
        netChangedUntilMs = 3_000L,
        recoveringUntilMs = 0L,
    )
    private val recovering = TransitionSnapshot(
        retiring = false,
        netChangedUntilMs = 0L,
        recoveringUntilMs = 30_000L,
    )
    private val closed = "[ВОРКЕР #1] read: use of closed network connection"

    @Test fun closureOutsideWindowsIsNotExpected() {
        assertFalse(isExpected(closed, none, 1_000L))
    }

    @Test fun closureIsExpectedInEachTransitionWindow() {
        assertTrue(isExpected(closed, retiring, 1_000L))
        assertTrue(isExpected(closed, netChanged, 2_999L))
        assertTrue(isExpected(closed, recovering, 29_999L))
    }

    @Test fun eofAndResetAreExpectedOnlyWhileRetiring() {
        listOf(
            "[ВОРКЕР #1] read: unexpected EOF",
            "[ВОРКЕР #1] read: EOF",
            "[ВОРКЕР #1] write: broken pipe",
            "[ВОРКЕР #1] read: connection reset by peer",
        ).forEach { line ->
            assertTrue(line, isExpected(line, retiring, 1_000L))
            assertFalse(line, isExpected(line, none, 1_000L))
            assertFalse(line, isExpected(line, netChanged, 1_000L))
            assertFalse(line, isExpected(line, recovering, 1_000L))
        }
    }

    @Test fun neverDemoteLinesStayVisible() {
        listOf(
            "[ВОРКЕР #2] context canceled: dtls handshake timeout",
            "worker: auth failed",
            "reconnect failed: EOF",
        ).forEach { line ->
            assertFalse(line, isExpected(line, retiring, 1_000L))
        }
    }

    @Test fun nonIoContextCanceledIsNotExpected() {
        assertFalse(isExpected("VK auth: context canceled", retiring, 1_000L))
        assertFalse(isExpected("background task: context canceled", retiring, 1_000L))
    }

    @Test fun netChangedWindowExpires() {
        assertTrue(isExpected(closed, netChanged, 2_999L))
        assertFalse(isExpected(closed, netChanged, 3_000L))
        assertFalse(isExpected(closed, netChanged, 3_001L))
    }
}

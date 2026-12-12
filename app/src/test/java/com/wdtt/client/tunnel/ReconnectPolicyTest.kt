package com.wdtt.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReconnectPolicyTest {
    private val H = 3_600_000L
    private val MIN = 60_000L

    @Test fun attemptsAreCountedUpToTheLimit() {
        val c = ReconnectPolicy.Counter()
        for (k in 1..3) {
            val s = c.attempt(3)
            assertEquals(k, s.attempt)
            assertFalse(s.stop)
        }
        assertTrue(c.attempt(3).stop)
        assertEquals(3, c.failures)
    }

    @Test fun liveWorkersStartTheCountOver() {
        val c = ReconnectPolicy.Counter()
        c.attempt(3); c.attempt(3)
        c.reset()
        assertEquals(1, c.attempt(3).attempt)
    }

    @Test fun noNetworkPauseOrVkWaitIsNotAnAttempt() {
        assertFalse(ReconnectPolicy.counts(networkWait = true, trustedPause = false, vkWait = false))
        assertFalse(ReconnectPolicy.counts(networkWait = false, trustedPause = true, vkWait = false))
        assertFalse(ReconnectPolicy.counts(networkWait = false, trustedPause = false, vkWait = true))
        assertTrue(ReconnectPolicy.counts(false, false, false))
        val c = ReconnectPolicy.Counter()
        repeat(10) { assertFalse(c.attempt(3, counts = false).stop) }
        assertEquals(0, c.failures)
    }

    @Test fun noLimitNeverStops() {
        for (limit in listOf(0, null, -1)) {
            val c = ReconnectPolicy.Counter()
            repeat(100) { assertFalse(c.attempt(limit).stop) }
        }
    }

    @Test fun journalLines() {
        assertEquals("[Восстановление] попытка 2 из 5 (зомби-процесс)", ReconnectPolicy.attemptLine(2, 5, "зомби-процесс"))
        assertEquals("[Восстановление] попытка 7 (процесс упал)", ReconnectPolicy.attemptLine(7, 0, "процесс упал"))
        assertEquals("Подключение остановлено после 5 неудачных попыток восстановления.", ReconnectPolicy.stopNotice(5))
        assertEquals("[Переподключение] по расписанию: прошло 6 ч", ReconnectPolicy.scheduleLine(6))
    }

    @Test fun scheduleNotBeforeTheTerm() {
        assertEquals(ReconnectPolicy.Schedule.None, ReconnectPolicy.schedule(true, 6, 6 * H - 1, 10 * MIN))
    }

    @Test fun scheduleWaitsForAQuietMoment() {
        assertEquals(ReconnectPolicy.Schedule.Wait, ReconnectPolicy.schedule(true, 6, 6 * H + MIN, 29_999L))
        assertEquals(ReconnectPolicy.Schedule.Reconnect, ReconnectPolicy.schedule(true, 6, 6 * H + MIN, 30_000L))
    }

    @Test fun scheduleReconnectsAnywayAfterFifteenMinutes() {
        assertEquals(ReconnectPolicy.Schedule.Wait, ReconnectPolicy.schedule(true, 1, H + 15 * MIN - 1, 0L))
        assertEquals(ReconnectPolicy.Schedule.Reconnect, ReconnectPolicy.schedule(true, 1, H + 15 * MIN, 0L))
    }

    @Test fun scheduleOffIsNever() {
        assertEquals(ReconnectPolicy.Schedule.None, ReconnectPolicy.schedule(false, 6, 100 * H, 100 * H))
        assertEquals(ReconnectPolicy.Schedule.None, ReconnectPolicy.schedule(true, 0, 100 * H, 100 * H))
    }

    @Test fun streamsAliveForAMomentDoNotStartTheCountOver() {
        assertFalse(ReconnectPolicy.recovered(5_000L))
        assertFalse(ReconnectPolicy.recovered(59_999L))
        assertTrue(ReconnectPolicy.recovered(60_000L))
    }
}

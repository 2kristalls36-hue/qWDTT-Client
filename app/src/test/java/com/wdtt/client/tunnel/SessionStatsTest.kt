package com.wdtt.client

import org.junit.Assert.*
import org.junit.Test

class SessionStatsTest {
    private fun sample(seconds: Int, down: Double, ping: Long = 0) =
        Sample(seconds * 1000L, down, 0.0, ping)

    @Test fun smoothingWeightsPartialIntervals() {
        val samples = listOf(sample(0, 0.0), sample(8, 8.0), sample(12, 20.0))
        assertEquals(1.8, speed(samples, 2, Sample::downMb), .00001)
    }

    @Test fun counterResetStartsNewBaseline() {
        val samples = listOf(sample(0, 20.0), sample(3, 1.0), sample(5, 5.0))
        assertEquals(0.0, speed(samples, 1, Sample::downMb), .00001)
        assertEquals(2.0, speed(samples, 2, Sample::downMb), .00001)
    }

    @Test fun onlyCompletedBreaksInSameSessionCount() {
        val stats = SessionStats()
        stats.connected(false, 100)
        stats.connected(false, 200)
        stats.connected(true, 600)
        stats.connected(false, 700)
        assertEquals(1, stats.snapshot.value.breaks)
        stats.connected(true, 900)
        assertEquals(Snapshot(emptyList(), 2, 700), stats.snapshot.value)
        stats.connected(false, 950)
        stats.reset()
        stats.connected(true, 1000)
        assertEquals(Snapshot(), stats.snapshot.value)
    }

    @Test fun positivePingsOnly() {
        val samples = listOf(0L, 12L, 45L, 33L).map { sample(0, 0.0, it) }
        assertEquals(PingRange(12, 30, 45), pingRange(samples))
        assertNull(pingRange(samples.take(1)))
    }

    @Test fun snapshotsPreserveIdleSamplesAndExpireOldHistory() {
        val stats = SessionStats()
        for (t in listOf(0, 3)) stats.record(sample(t, 0.0))
        val before = stats.snapshot.value
        stats.record(sample(361, 0.0))
        assertEquals(0L, before.samples.first().time)
        assertEquals(3000L, stats.snapshot.value.samples.first().time)
    }
}

class SessionCounterTest {
    @Test fun keepsGrowingAcrossAnEngineRestart() {
        val c = SessionCounter()
        assertEquals(10.0, c.add(10.0), 1e-9)
        assertEquals(600.0, c.add(600.0), 1e-9)
        c.engineRestarted()
        assertEquals(600.0, c.add(0.0), 1e-9)
        assertEquals(605.0, c.add(5.0), 1e-9)
    }

    @Test fun aDropWithoutTheMarkIsARestartToo() {
        val c = SessionCounter()
        c.add(0.05)
        assertEquals(0.08, c.add(0.03), 1e-9)
    }

    @Test fun theMarkAndTheDropOfOneRestartCountOnce() {
        val c = SessionCounter()
        c.add(300.0)
        c.engineRestarted()
        assertEquals(301.0, c.add(1.0), 1e-9)
        assertEquals(302.0, c.add(2.0), 1e-9)
    }

    @Test fun resetStartsANewSession() {
        val c = SessionCounter()
        c.add(300.0); c.engineRestarted(); c.reset()
        assertEquals(4.0, c.add(4.0), 1e-9)
    }
}

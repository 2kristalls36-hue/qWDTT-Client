package com.wdtt.client.ui

import com.wdtt.client.ui.home.SignalHistory
import org.junit.Assert.assertEquals
import org.junit.Test

class SignalHistoryTest {
    private fun p(at: Long, level: Int) = SignalHistory.Point(at, level)

    @Test fun bucketsKeepTheLowestLevelOfEachStep() {
        val end = 1_000_000L
        val b = SignalHistory.buckets(listOf(p(end - 5_000, 4), p(end - 3_000, 1), p(end - 15_000, 3)), end)
        assertEquals(30, b.size)
        assertEquals(1, b[29])
        assertEquals(3, b[28])
        assertEquals(-1, b[0])
    }

    @Test fun pointsOutsideTheWindowAreLeftOut() {
        val end = 1_000_000L
        val b = SignalHistory.buckets(listOf(p(end - 400_000, 2), p(end + 1, 2)), end)
        assertEquals(true, b.all { it == -1 })
    }

    @Test fun words() {
        assertEquals(listOf("Нет сигнала", "Слабый", "Средний", "Хороший", "Отличный"), (0..4).map(SignalHistory::word))
    }

    @Test fun slotsKeepTheLowestPowerAndSkipMissingOnes() {
        val end = 10 * 30_000L + 29_000L
        val pts = listOf(
            SignalHistory.Point(end - 1_000, 3, -95),
            SignalHistory.Point(end - 2_000, 4, -88),
            SignalHistory.Point(end - 31_000, 2, null),
        )
        val slots = com.wdtt.client.ui.home.signalBuckets(pts, end)
        assertEquals(3, slots.level[9])
        assertEquals(-95, slots.dbm[9])
        assertEquals(2, slots.level[8])
        assertEquals(null, slots.dbm[8])
    }

    @Test fun implausiblePowerIsDropped() {
        SignalHistory.clear()
        SignalHistory.add(1_000L, 3, Int.MAX_VALUE)
        assertEquals(null, SignalHistory.snapshot().single().dbm)
        SignalHistory.clear()
    }

    @Test fun dbmText() = assertEquals("\u221287 дБм", SignalHistory.dbmText(-87))
}

package com.wdtt.client.ui

import com.wdtt.client.ui.motion.FrameStats
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FrameStatsTest {
    private fun gaps(vararg runs: Pair<Int, Double>): LongArray =
        runs.flatMap { (count, ms) -> List(count) { (ms * 1_000_000).toLong() } }.toLongArray()

    @Test fun smoothScrollMissesNothing() {
        val g = gaps(120 to 1000.0 / 60)
        val s = FrameStats.of(g, g.sum(), 60f)!!
        assertEquals(60, s.hz)
        assertEquals(60, s.fps)
        assertEquals(0, s.missed)
        assertEquals(16, s.worstMs)
    }

    @Test fun longFramesCountAsMissed() {
        // 120 Hz: 100 frames on time, 10 shown twice, one stalled for 5 periods.
        val g = gaps(100 to 1000.0 / 120, 10 to 2000.0 / 120, 1 to 5000.0 / 120)
        val s = FrameStats.of(g, g.sum(), 120f)!!
        assertEquals(120, s.hz)
        assertEquals(10 + 4, s.missed)
        assertEquals(41, s.worstMs)
        assertEquals((111 * 1e9 / g.sum()).toInt(), s.fps)
    }

    @Test fun unknownScreenRateIsTheMostCommonGap() {
        val g = gaps(50 to 1000.0 / 90, 5 to 2000.0 / 90)
        val s = FrameStats.of(g, g.sum())!!
        assertEquals(90, s.hz)
        assertEquals(5, s.missed)
    }

    @Test fun aTouchIsNotAScroll() {
        assertNull(FrameStats.of(gaps(5 to 16.7), 80_000_000L, 60f))
    }

    @Test fun journalLine() {
        val s = FrameStats(frames = 118, seconds = 2.04f, hz = 120, fps = 58, missed = 121, worstMs = 48)
        assertEquals("2.0 с, 58 к/с при 120 Гц, пропущено кадров 121, самый долгий 48 мс", s.line())
    }
}

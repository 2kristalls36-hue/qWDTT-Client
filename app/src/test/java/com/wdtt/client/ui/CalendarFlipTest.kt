package com.wdtt.client.ui

import com.wdtt.client.ui.profiles.CalendarFlip
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarFlipTest {
    private val today = LocalDate.of(2026, 12, 8)

    @Test fun noDaysAheadNothingTurns() {
        assertTrue(CalendarFlip.schedule(today, today).isEmpty())
        assertTrue(CalendarFlip.schedule(today, today.minusDays(3)).isEmpty())
    }

    @Test fun shortSpansTurnThroughEveryDay() {
        assertEquals(listOf(today.plusDays(1)), CalendarFlip.schedule(today, today.plusDays(1)).map { it.date })
        assertEquals(
            listOf(today.plusDays(1), today.plusDays(2), today.plusDays(3)),
            CalendarFlip.schedule(today, today.plusDays(3)).map { it.date },
        )
    }

    @Test fun longSpanHasAFewEvenLeavesEndingOnTheEndDate() {
        val end = today.plusDays(350)
        val steps = CalendarFlip.schedule(today, end)
        assertEquals(CalendarFlip.MAX_BETWEEN + 1, steps.size)
        assertTrue(steps.size - 1 in 5..8)
        assertEquals(end, steps.last().date)
        // Strictly ahead, evenly spaced (to the day).
        val days = steps.map { java.time.temporal.ChronoUnit.DAYS.between(today, it.date) }
        assertTrue(days.zipWithNext().all { (a, b) -> b > a })
        val gaps = days.zipWithNext { a, b -> b - a }
        assertTrue(gaps.max() - gaps.min() <= 1)
    }

    @Test fun timingStartsQuickSlowsDownAndEndsTogether() {
        val steps = CalendarFlip.schedule(today, today.plusDays(100))
        assertEquals(0, steps.first().startMs)
        val gaps = steps.zipWithNext { a, b -> b.startMs - a.startMs }
        assertTrue(gaps.zipWithNext().all { (a, b) -> b >= a })
        assertTrue(gaps.first() < gaps.last())
        // Every turn ends before the next begins; the last ends at the total, 625 ms.
        steps.zipWithNext().forEach { (a, b) -> assertTrue(a.startMs + a.flipMs <= b.startMs) }
        val last = steps.last()
        assertEquals(CalendarFlip.TOTAL_MS, last.startMs + last.flipMs)
        assertEquals(625, CalendarFlip.TOTAL_MS)
        assertEquals(95, CalendarFlip.FLIP_MS)
    }

    @Test fun singleDayTurnsOnce() {
        val steps = CalendarFlip.schedule(today, today.plusDays(1))
        assertEquals(1, steps.size)
        assertEquals(0, steps[0].startMs)
    }

    @Test fun theCountFollowsTheLeafAndStopsWithIt() {
        val today = java.time.LocalDate.of(2026, 12, 12)
        val end = today.plusDays(30)
        val steps = CalendarFlip.schedule(today, end)
        // Before the first leaf turns, nothing is counted.
        org.junit.Assert.assertEquals(0, CalendarFlip.countAt(today, null, today, 1f))
        // Halfway through a turn the count is halfway between the two leaves.
        val a = steps[2].date; val b = steps[3].date
        val mid = CalendarFlip.countAt(today, a, b, 0.5f)
        org.junit.Assert.assertTrue(mid > java.time.temporal.ChronoUnit.DAYS.between(today, a))
        org.junit.Assert.assertTrue(mid < java.time.temporal.ChronoUnit.DAYS.between(today, b))
        // The last leaf lands and the figure lands with it, not before.
        val prev = steps[steps.size - 2].date
        org.junit.Assert.assertTrue(CalendarFlip.countAt(today, prev, end, 0.5f) < 30)
        org.junit.Assert.assertEquals(30, CalendarFlip.countAt(today, prev, end, 1f))
    }
}

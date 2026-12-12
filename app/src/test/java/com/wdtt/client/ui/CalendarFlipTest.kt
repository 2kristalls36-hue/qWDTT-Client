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
        // Every turn ends before the next begins; the last ends at the total, 1.1 to 1.4 s.
        steps.zipWithNext().forEach { (a, b) -> assertTrue(a.startMs + a.flipMs <= b.startMs) }
        val last = steps.last()
        assertEquals(CalendarFlip.TOTAL_MS, last.startMs + last.flipMs)
        assertTrue(CalendarFlip.TOTAL_MS in 1100..1400)
    }

    @Test fun singleDayTurnsOnce() {
        val steps = CalendarFlip.schedule(today, today.plusDays(1))
        assertEquals(1, steps.size)
        assertEquals(0, steps[0].startMs)
    }
}

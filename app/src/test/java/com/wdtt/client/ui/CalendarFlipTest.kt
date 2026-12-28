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
        assertEquals(13, steps.size)
        assertEquals(end, steps.last().date)
        // Strictly ahead, evenly spaced (to the day).
        val days = steps.map { java.time.temporal.ChronoUnit.DAYS.between(today, it.date) }
        assertTrue(days.zipWithNext().all { (a, b) -> b > a })
        val gaps = days.zipWithNext { a, b -> b - a }
        assertTrue(gaps.max() - gaps.min() <= 1)
    }

    @Test fun timingStartsQuickSlowsDownAndEndsTogether() {
        for (days in 1..13) {
            val steps = CalendarFlip.schedule(today, today.plusDays(days.toLong()))
            assertEquals(days, steps.size)
            assertEquals(0, steps.first().startMs)
            assertEquals(1125, steps.sumOf { it.flipMs })
            steps.zipWithNext().forEach { (a, b) ->
                assertEquals(a.startMs + a.flipMs, b.startMs)
                assertTrue(a.flipMs <= b.flipMs)
            }
            steps.forEach { assertEquals(it.flipMs >= 35, it.shouldTick) }
            if (days == 13) {
                assertTrue(steps.first().shouldTick)
                assertTrue(steps.last().flipMs > 3 * steps.first().flipMs)
                assertTrue(steps.takeLast(3).zipWithNext().all { (a, b) -> b.flipMs > a.flipMs })
            }
        }
    }

    @Test fun tickStartsAt35ms() {
        assertTrue(!CalendarFlip.Step(today, 0, 34).shouldTick)
        assertTrue(CalendarFlip.Step(today, 0, 35).shouldTick)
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
        var previous = today
        var count = 0
        for (step in steps) {
            assertEquals(count, CalendarFlip.countAt(today, previous, step.date, 0f))
            count = CalendarFlip.countAt(today, previous, step.date, 1f)
            assertEquals(step.date, today.plusDays(count.toLong()))
            previous = step.date
        }
        assertEquals(30, count)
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

    /** Without an end: each leaf further and never slower than the one before, the last one «∞». */
    @Test fun foreverRunsAwayFaster() {
        val steps = CalendarFlip.forever(today)
        assertEquals(CalendarFlip.FOREVER, steps.last().date)
        steps.zipWithNext().forEach { (a, b) ->
            assertTrue(b.date > a.date)
            assertEquals(a.startMs + a.flipMs, b.startMs)
        }
        val turns = steps.dropLast(1)
        turns.zipWithNext().forEach { (a, b) -> assertTrue(b.flipMs <= a.flipMs) }
        turns.zipWithNext().zipWithNext().forEach { (x, y) ->
            val first = java.time.temporal.ChronoUnit.DAYS.between(x.first.date, x.second.date)
            assertTrue(java.time.temporal.ChronoUnit.DAYS.between(y.first.date, y.second.date) >= first)
        }
        assertTrue("four digits of a year fit the leaf", turns.last().date.year < 10000)
        assertTrue(steps.last().startMs + steps.last().flipMs in 1000..1800)
        assertTrue(steps.last().shouldTick)
    }
}

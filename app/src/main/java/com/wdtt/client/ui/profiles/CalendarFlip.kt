package com.wdtt.client.ui.profiles

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * The calendar leaf of the subscription turning from today to the end date when the
 * profile card opens: not every day, a handful of leaves spread evenly between the two
 * dates, the first ones quick, the later ones slower, the last one on the end date.
 */
internal object CalendarFlip {
    /** Leaves between today and the end date (fewer when there are fewer days). */
    const val MAX_BETWEEN = 12
    /** The whole turning and counting, from the first leaf to the last one stopping. */
    const val TOTAL_MS = 1125
    private const val MIN_TICK_MS = 35

    /** A leaf showing [date], its turn beginning [startMs] after the start and lasting [flipMs]. */
    data class Step(val date: LocalDate, val startMs: Int, val flipMs: Int) {
        val shouldTick get() = flipMs >= MIN_TICK_MS
    }

    /**
     * The days counted while a leaf turns from [before] to [shown] ([progress] 0 to 1): the count
     * follows the calendar, so both stop on the same frame. Without a turning leaf, [shown] alone.
     */
    fun countAt(today: LocalDate, before: LocalDate?, shown: LocalDate, progress: Float): Int {
        val to = ChronoUnit.DAYS.between(today, shown).toFloat()
        val from = before?.let { ChronoUnit.DAYS.between(today, it).toFloat() } ?: to
        return (from + (to - from) * progress.coerceIn(0f, 1f)).roundToInt()
    }

    /** Empty when there is nothing to turn through (no days ahead). */
    fun schedule(today: LocalDate, end: LocalDate): List<Step> {
        val days = ChronoUnit.DAYS.between(today, end).toInt()
        if (days <= 0) return emptyList()
        val between = (days - 1).coerceAtMost(MAX_BETWEEN)
        val dates = (1..between).map { i -> today.plusDays((days.toLong() * i / (between + 1.0)).roundToInt().toLong()) } + end
        // Round cumulative boundaries to keep the total exact. The linear term
        // gives quick leaves enough time on screen, the cubic term stretches the final turns.
        fun boundary(i: Int): Int {
            val x = i.toDouble() / dates.size
            return (TOTAL_MS * (x + x * x * x) / 2).roundToInt()
        }
        return dates.mapIndexed { i, date ->
            val start = boundary(i)
            Step(date, start, boundary(i + 1) - start)
        }
    }
}

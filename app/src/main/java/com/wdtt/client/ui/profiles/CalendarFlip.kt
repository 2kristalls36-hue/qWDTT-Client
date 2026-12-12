package com.wdtt.client.ui.profiles

import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The calendar leaf of the subscription turning from today to the end date when the
 * profile card opens: not every day, a handful of leaves spread evenly between the two
 * dates, the first ones quick, the later ones slower, the last one on the end date.
 */
internal object CalendarFlip {
    /** Leaves between today and the end date (fewer when there are fewer days). */
    const val MAX_BETWEEN = 6
    /** The whole turning and counting, from the first leaf to the last one stopping. */
    const val TOTAL_MS = 1250
    /** The longest turn of one leaf (the last one); earlier ones are shorter. */
    const val FLIP_MS = 190
    /** How much later each next leaf comes than the one before. */
    private const val SLOWING = 1.7f

    /** A leaf showing [date], its turn beginning [startMs] after the start and lasting [flipMs]. */
    data class Step(val date: LocalDate, val startMs: Int, val flipMs: Int)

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
        if (dates.size == 1) return listOf(Step(end, 0, FLIP_MS))
        val last = dates.size - 1
        val span = TOTAL_MS - FLIP_MS
        val starts = dates.indices.map { i -> (span * (i.toFloat() / last).pow(SLOWING)).roundToInt() }
        return dates.mapIndexed { i, d ->
            val flip = if (i == last) FLIP_MS else (starts[i + 1] - starts[i]).coerceIn(1, FLIP_MS)
            Step(d, starts[i], flip)
        }
    }
}

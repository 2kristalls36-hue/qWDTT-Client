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

    /** The leaf of a subscription without an end: «∞» in place of a date. */
    val FOREVER: LocalDate = LocalDate.MAX

    /** Days from today to the leaves on the way to [FOREVER]: days, then months, then ages. */
    private val FAR = intArrayOf(1, 2, 4, 9, 17, 32, 61, 128, 245, 420, 800, 1500, 2900, 5600, 11000, 21500, 42000, 90000)
    private const val FAR_FIRST_MS = 190
    private const val FAR_LEAST_MS = 32
    /** The last leaf turning, slow enough to see «∞» come. */
    private const val FAR_LAST_MS = 260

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

    /**
     * To «∞»: the dates run away faster and faster, each leaf quicker than the one before and
     * further from it, and the last one uncovers the sign.
     */
    fun forever(today: LocalDate): List<Step> {
        var start = 0
        var ms = FAR_FIRST_MS.toFloat()
        val steps = FAR.map { days ->
            val flip = ms.roundToInt()
            ms = (ms * 0.85f).coerceAtLeast(FAR_LEAST_MS.toFloat())
            Step(today.plusDays(days.toLong()), start, flip).also { start += flip }
        }
        return steps + Step(FOREVER, start, FAR_LAST_MS)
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

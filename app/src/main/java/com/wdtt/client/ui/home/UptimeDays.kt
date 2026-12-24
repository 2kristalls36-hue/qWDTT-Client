package com.wdtt.client.ui.home

import com.wdtt.client.lite.Uptime
import com.wdtt.client.lite.UptimeMark
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToLong

/** A stretch of one state, wall clock. */
internal data class UptimeRun(val from: Long, val to: Long, val state: Uptime) { val ms get() = to - from }

/** One day of the history; [start]..[end] is the whole day (23 or 25 hours when the clocks change). */
internal data class UptimeDay(val date: LocalDate, val start: Long, val end: Long, val runs: List<UptimeRun>) {
    private val sums = LongArray(Uptime.entries.size).also { s -> runs.forEach { s[it.state.ordinal] += it.ms } }
    fun ms(state: Uptime) = sums[state.ordinal]
    /** Switched on, whatever it was doing. */
    val total: Long get() = sums.sum()
    /** The runs as they are drawn: see [calm]. */
    val drawn: List<UptimeRun> by lazy { calm(runs) }
}

internal const val UPTIME_DAYS = 30

/** The last [count] days, today first. */
internal fun uptimeDays(marks: List<UptimeMark>, now: Long, zone: ZoneId, count: Int = UPTIME_DAYS): List<UptimeDay> {
    val runs = marks.mapIndexedNotNull { i, m ->
        val to = minOf(marks.getOrNull(i + 1)?.time ?: now, now)
        if (m.state == Uptime.Off || to <= m.time) null else UptimeRun(m.time, to, m.state)
    }
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    return List(count) { i ->
        val date = today.minusDays(i.toLong())
        val start = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val end = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        UptimeDay(date, start, end, runs.mapNotNull { r ->
            if (r.to <= start || r.from >= end) null else r.copy(from = maxOf(r.from, start), to = minOf(r.to, end))
        })
    }
}

/** Shorter than this a state is not told apart on the ribbon: a connection coming up is not a fault. */
private const val CALM_MS = 30_000L

/** Runs shorter than [CALM_MS] go to the neighbour they touch, and equal neighbours become one. */
internal fun calm(runs: List<UptimeRun>): List<UptimeRun> {
    val out = ArrayList<UptimeRun>()
    runs.forEachIndexed { i, r ->
        val last = out.lastOrNull()?.takeIf { it.to == r.from }
        val next = runs.getOrNull(i + 1)?.takeIf { it.from == r.to }
        when {
            last != null && (last.state == r.state || r.ms < CALM_MS) -> out[out.lastIndex] = last.copy(to = r.to)
            // What comes up first of all: takes the state it came up to.
            last == null && r.ms < CALM_MS && next != null -> out += r.copy(state = next.state)
            else -> out += r
        }
    }
    return out
}

/** The share of the time it worked, of the time it had to; null when there was none. */
internal fun flawless(days: List<UptimeDay>): Double? {
    val bad = days.sumOf { it.ms(Uptime.Down) }
    val good = days.sumOf { it.ms(Uptime.Works) + it.ms(Uptime.Lists) }
    return if (bad + good <= 0) null else good * 100.0 / (good + bad)
}

/** Rounded down: with a fault, however short, it is never «100 %». */
internal fun flawlessText(percent: Double?): String = when {
    percent == null -> "—"
    percent >= 100.0 -> "100 %"
    percent >= 99.0 -> "%.1f %%".format(Locale.ROOT, floor(percent * 10) / 10).replace('.', ',')
    else -> "${percent.toInt()} %"
}

/** «42 мин», «9 ч 12 мин»; from a hundred hours on only «312 ч». */
internal fun span(ms: Long): String {
    val minutes = ms.coerceAtLeast(0) / 60_000
    val h = minutes / 60
    return when {
        ms <= 0 -> "0 мин"
        minutes < 1 -> "меньше минуты"
        h == 0L -> "$minutes мин"
        h >= 100 -> "${(minutes / 60.0).roundToLong()} ч"
        minutes % 60 == 0L -> "$h ч"
        else -> "$h ч ${minutes % 60} мин"
    }
}

private val ru = Locale("ru")
private val dayMonth = DateTimeFormatter.ofPattern("d MMMM", ru)
private val weekday = DateTimeFormatter.ofPattern("EE, d MMMM", ru)
private val shortDay = DateTimeFormatter.ofPattern("d MMM", ru)
private val clock = DateTimeFormatter.ofPattern("HH:mm", ru)

internal fun dayTitle(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Сегодня, ${dayMonth.format(date)}"
    today.minusDays(1) -> "Вчера, ${dayMonth.format(date)}"
    else -> weekday.format(date).replaceFirstChar { it.titlecase(ru) }
}

internal fun dayShort(date: LocalDate): String = shortDay.format(date).trimEnd('.')

/** «16:36–17:03»; the end of the day is 24:00. */
internal fun runTimes(run: UptimeRun, day: UptimeDay, zone: ZoneId): String {
    fun at(t: Long) = clock.format(Instant.ofEpochMilli(t).atZone(zone))
    return "${at(run.from)}–${if (run.to >= day.end) "24:00" else at(run.to)}"
}

internal fun stateText(state: Uptime) = when (state) {
    Uptime.Works -> "Работало"
    Uptime.Lists -> "Белые списки"
    Uptime.Down -> "Не работало"
    Uptime.Paused -> "Пауза"
    Uptime.Off -> "Отключено"
}

/** The run at the finger [t], or the shortest one within [reach]: a short fault is hard to hit. */
internal fun runAt(runs: List<UptimeRun>, t: Long, reach: Long): UptimeRun? =
    runs.filter { it.from - reach <= t && t <= it.to + reach }.minByOrNull { it.ms }

/** What TalkBack says of a day. */
internal fun daySummary(day: UptimeDay): String = if (day.total <= 0) "Не подключалось" else buildList {
    add("Включено ${span(day.total)}")
    for (s in listOf(Uptime.Lists, Uptime.Down, Uptime.Paused)) if (day.ms(s) > 0) add("${stateText(s).lowercase(ru)} ${span(day.ms(s))}")
}.joinToString(", ")

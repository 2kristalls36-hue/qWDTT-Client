package com.wdtt.client

/**
 * Limit of automatic recovery attempts and the scheduled reconnect; kept apart from
 * TunnelManager so they can be tested without Android.
 */
internal object ReconnectPolicy {
    /** Settings value for «Без ограничения». */
    const val UNLIMITED = 0

    /** No traffic for this long counts as a quiet moment for the scheduled reconnect. */
    const val QUIET_MS = 30_000L
    /** After the due time the reconnect is made even without a quiet moment. */
    const val QUIET_WAIT_MAX_MS = 15 * 60_000L
    private const val HOUR_MS = 3_600_000L
    /**
     * Live streams this long in a row make a recovery a success and the count start over:
     * streams that come up for a moment and drop again do not.
     */
    const val STABLE_MS = 60_000L

    /** The count of failed recoveries starts over: the streams have been alive [aliveForMs]. */
    fun recovered(aliveForMs: Long): Boolean = aliveForMs >= STABLE_MS

    /** A limit of 0 or less (or none) means no limit. */
    fun normalizedLimit(limit: Int?): Int = if (limit == null || limit <= 0) UNLIMITED else limit

    /** A recovery attempt counts only while the connection could have worked. */
    fun counts(networkWait: Boolean, trustedPause: Boolean, vkWait: Boolean): Boolean =
        !networkWait && !trustedPause && !vkWait

    /** The next recovery: [attempt] is its number, [stop] — the limit is reached, no attempt is made. */
    data class Step(val attempt: Int, val stop: Boolean)

    /** [failures]: failed recoveries in a row so far. */
    fun next(failures: Int, limit: Int?): Step {
        val max = normalizedLimit(limit)
        return Step(failures + 1, max != UNLIMITED && failures >= max)
    }

    /** Counter of failed recoveries in a row. */
    class Counter {
        var failures = 0
            private set

        fun reset() { failures = 0 }

        /** A recovery is needed: the step to take; counted when it is an attempt. */
        fun attempt(limit: Int?, counts: Boolean = true): Step {
            val step = next(failures, limit)
            if (counts && !step.stop) failures = step.attempt
            return step
        }
    }

    enum class Schedule { None, Wait, Reconnect }

    /**
     * Scheduled reconnect. [sinceMs]: time since the last successful (re)connection,
     * [quietForMs]: time without noticeable traffic.
     */
    fun schedule(enabled: Boolean, hours: Int, sinceMs: Long, quietForMs: Long): Schedule {
        if (!enabled || hours <= 0) return Schedule.None
        val due = hours * HOUR_MS
        if (sinceMs < due) return Schedule.None
        return if (quietForMs >= QUIET_MS || sinceMs >= due + QUIET_WAIT_MAX_MS) Schedule.Reconnect else Schedule.Wait
    }

    /** «попытка K из N» / «попытка K» for the journal. */
    fun attemptLine(attempt: Int, limit: Int?, reason: String): String {
        val max = normalizedLimit(limit)
        return if (max == UNLIMITED) "[Восстановление] попытка $attempt ($reason)"
        else "[Восстановление] попытка $attempt из $max ($reason)"
    }

    const val LIMIT_LINE = "[Восстановление] предел попыток: подключение остановлено"

    fun stopNotice(limit: Int): String = "Подключение остановлено после $limit неудачных попыток восстановления."

    fun scheduleLine(hours: Int): String = "[Переподключение] по расписанию: прошло $hours ч"
}

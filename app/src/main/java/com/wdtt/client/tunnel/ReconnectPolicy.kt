package com.wdtt.client

internal object ReconnectPolicy {
    const val LIMIT = 10
    const val STOP_NOTICE = "Подключение остановлено после $LIMIT неудачных попыток восстановления."
    const val LIMIT_LINE = "[Восстановление] предел попыток: подключение остановлено"

    /**
     * Live streams this long in a row make a recovery a success and the count start over:
     * streams that come up for a moment and drop again do not.
     */
    const val STABLE_MS = 60_000L

    /** The count of failed recoveries starts over: the streams have been alive [aliveForMs]. */
    fun recovered(aliveForMs: Long): Boolean = aliveForMs >= STABLE_MS

    /** A recovery attempt counts only while the connection could have worked. */
    fun counts(networkWait: Boolean, trustedPause: Boolean, vkWait: Boolean): Boolean =
        !networkWait && !trustedPause && !vkWait

    /** The next recovery: [attempt] is its number, [stop] — the limit is reached, no attempt is made. */
    data class Step(val attempt: Int, val stop: Boolean)

    /** Counter of failed recoveries in a row. */
    class Counter {
        var failures = 0
            private set

        fun reset() { failures = 0 }

        /** A recovery is needed: the step to take; counted when it is an attempt. */
        fun attempt(counts: Boolean = true): Step {
            val step = Step(failures + 1, failures >= LIMIT)
            if (counts && !step.stop) failures = step.attempt
            return step
        }
    }

    fun attemptLine(attempt: Int, reason: String) =
        "[Восстановление] попытка $attempt из $LIMIT ($reason)"
}

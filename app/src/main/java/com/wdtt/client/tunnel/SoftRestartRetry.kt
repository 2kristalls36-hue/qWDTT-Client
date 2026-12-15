package com.wdtt.client

/**
 * Retry of a transport restart that failed before the engine started (VPN kept).
 * Typical case: right after a phone call the mobile data is not back yet and the DNS
 * check fails. Without a retry the tunnel stayed "connected" with no engine and no
 * watchdog until the user reconnected by hand.
 *
 * Not a recovery attempt (ReconnectPolicy): the engine did not run, nothing failed in it.
 * While a phone call goes on, the retry waits for its end.
 */
internal object SoftRestartRetry {
    private val DELAYS_MS = longArrayOf(3_000L, 5_000L, 10_000L, 20_000L, 30_000L)

    /** Pause before retry number [step] (0 — the first): 3, 5, 10, 20, then every 30 s. */
    fun delayMs(step: Int): Long = DELAYS_MS[step.coerceIn(0, DELAYS_MS.size - 1)]

    /** Polling of the call state while waiting for the call to end. */
    const val CALL_POLL_MS = 3_000L

    const val REASON = "повтор после неудачного перезапуска"

    fun failLine(reason: String, delayMs: Long) =
        "[Восстановление] перезапуск не удался ($reason): повтор через ${delayMs / 1000} с"

    const val CALL_LINE = "[Восстановление] идёт телефонный звонок: повтор после его окончания"
}

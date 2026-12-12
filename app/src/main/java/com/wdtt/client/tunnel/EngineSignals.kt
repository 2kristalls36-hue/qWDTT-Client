package com.wdtt.client

/**
 * Signals of the Go engine read from its output, and the watchdog's pacing; kept apart
 * from TunnelManager so they can be tested.
 */
internal object EngineSignals {
    private const val VK_WAIT_PREFIX = "VK_WAIT|"
    private const val RECOVERY_PREFIX = "RECOVERY|"

    /**
     * `VK_WAIT|<seconds>`: the engine waits out a VK limit (flood control, a pause after
     * a captcha) and retries by itself; 0 — the wait is over. Null — not this signal.
     */
    fun vkWaitSeconds(line: String): Int? {
        if (!line.startsWith(VK_WAIT_PREFIX)) return null
        return line.substring(VK_WAIT_PREFIX.length).trim().toIntOrNull()?.coerceAtLeast(0)
    }

    /** State of the engine's recovery coordinator (`RECOVERY|<epoch>|<state>`). */
    enum class RecoveryState(val wire: String) {
        Healthy("healthy"), Suspect("suspect"), Recovering("recovering"), Restart("restart");

        companion object {
            fun parse(text: String): RecoveryState? = entries.firstOrNull { it.wire == text }
        }
    }

    fun restartCurrent(request: Long, epoch: Long, state: RecoveryState?): Boolean =
        request == epoch && state == RecoveryState.Recovering

    data class RecoverySignal(val epoch: Long, val state: RecoveryState)

    /** `RECOVERY|<epoch>|healthy|suspect|recovering|restart`. Null — not this signal. */
    fun recovery(line: String): RecoverySignal? {
        if (!line.startsWith(RECOVERY_PREFIX)) return null
        val parts = line.substring(RECOVERY_PREFIX.length).trim().split('|')
        if (parts.size != 2) return null
        val epoch = parts[0].trim().toLongOrNull() ?: return null
        val state = RecoveryState.parse(parts[1].trim()) ?: return null
        return RecoverySignal(epoch, state)
    }

    /** `NET_CHANGED|<epoch>|address` or `|caps`: the command to the engine. */
    fun netChangedCommand(epoch: Long, kind: String): String = "NET_CHANGED|$epoch|$kind"

    /** The recovery episode counts as active this long after the engine reported `recovering`. */
    const val RECOVERY_EPISODE_MS = 60_000L

    /**
     * The «zombie» watchdog (no live streams) waits while the engine reports an active
     * episode: the last state is `recovering` and it began less than a minute ago.
     */
    fun zombieSuppressed(state: RecoveryState?, sinceMs: Long, nowMs: Long): Boolean =
        state == RecoveryState.Recovering && sinceMs > 0L && nowMs - sinceMs < RECOVERY_EPISODE_MS

    /**
     * How long the engine may run with no live streams before the watchdog restarts it:
     * 90 s, then twice as long after each restart in a row, at most 10 min. Every restart
     * joins the call anew; restarting every 90 s on a broken network only invites VK limits.
     */
    fun zombieRestartDelayMs(restartsInARow: Int): Long =
        (90_000L shl restartsInARow.coerceIn(0, 3)).coerceAtMost(600_000L)
}

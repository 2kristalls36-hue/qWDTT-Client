package com.wdtt.client

/**
 * Observe only the system default outside the VPN. Mobile data can be interrupted
 * without a new Network or IP. Signal strength updates alone are not handovers.
 */
internal class HandoverWatch<N : Any> {
    enum class Reason(val description: String) {
        Switch("сменилась основная сеть"),
        Resume("передача данных возобновилась"),
        Revalidated("интернет снова подтверждён"),
        Interface("сменился сетевой интерфейс"),
    }

    private var current: N? = null
    private var mobile = false
    private var usable = false
    private var validated = false
    private var interfaceName: String? = null
    private var pending: Reason? = null

    @Synchronized
    fun update(network: N, cellular: Boolean, available: Boolean, confirmed: Boolean): Reason? {
        val changed = current != network || cellular != mobile
        if (changed) {
            pending = if (current != null && (mobile || cellular)) Reason.Switch else null
            interfaceName = null
        } else if (mobile && !usable && available) {
            pending = pending ?: Reason.Resume
        } else if (mobile && usable && !validated && confirmed) {
            pending = pending ?: Reason.Revalidated
        }
        current = network
        mobile = cellular
        validated = confirmed
        // Android's internet check may be blocked by the operator. A mobile path
        // can still reach our server. Don't probe an unvalidated Wi-Fi portal.
        usable = available && (cellular || confirmed)
        if (!usable) return null
        return pending.also { pending = null }
    }

    @Synchronized
    fun link(network: N, name: String?): Reason? {
        if (network != current || !mobile || name.isNullOrBlank()) return null
        val previous = interfaceName
        interfaceName = name
        return Reason.Interface.takeIf { usable && previous != null && previous != name }
    }

    @Synchronized
    fun lost(network: N) {
        if (current != network) return
        usable = false
        interfaceName = null
        if (mobile) pending = Reason.Resume
    }

    @Synchronized
    fun observing() = current != null

    @Synchronized
    fun ready(network: N): Boolean = current == network && usable

    companion object {
        const val SETTLE_MS = 500L
        const val MOBILE_RETURN_MS = 1_000L
        const val NORMAL_RETURN_MS = 5_000L

        /** On a full loss the engine was stopped. Only resume on a usable path. */
        fun canResume(elapsedMs: Long, mobile: Boolean, available: Boolean, validated: Boolean, hasAddress: Boolean): Boolean {
            if (!available) return false
            if (!mobile) return validated && elapsedMs >= NORMAL_RETURN_MS
            if (validated) return elapsedMs >= MOBILE_RETURN_MS
            return elapsedMs >= NORMAL_RETURN_MS && hasAddress
        }
    }
}

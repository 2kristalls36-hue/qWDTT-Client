package com.wdtt.client

/**
 * Which network is the default one for the app (the real network: the app is left out of
 * its own VPN), and what a report of the system about it means. The first report after
 * registering only says where we are; a different network after that is a switch, which
 * restarts the transport at once; a network after the default one was lost is a return,
 * handled by the recovery after a network loss.
 *
 * A switch used to be read from the fingerprint of the primary network at the moments the
 * other callback fired. Moving to Wi‑Fi, Android reports the Wi‑Fi as ready a moment
 * before it makes it the default, so the fingerprint at that moment was still the mobile
 * one, and no later report came: the switch went unnoticed and every stream waited 15 s
 * of silence before reconnecting on its own.
 */
internal class DefaultNetworkWatch<N : Any> {
    sealed interface Event<out N> {
        data object First : Event<Nothing>
        data object Same : Event<Nothing>
        data class Switched<N>(val from: N, val to: N) : Event<N>
        data class Returned<N>(val to: N) : Event<N>
        data object Lost : Event<Nothing>
    }

    private var current: N? = null
    private var seen = false

    @Synchronized fun available(network: N): Event<N> {
        val was = current
        current = network
        return when {
            !seen -> { seen = true; Event.First }
            was == null -> Event.Returned(network)
            was == network -> Event.Same
            else -> Event.Switched(was, network)
        }
    }

    /** The default network now, or null after it was lost. */
    @Synchronized fun current(): N? = current

    /** Null when the lost network is not the default one (nothing changes). */
    @Synchronized fun lost(network: N): Event<N>? {
        if (network != current) return null
        current = null
        return Event.Lost
    }
}

package com.wdtt.client

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

/**
 * Pure rules for the fast recovery after a change of the cell tower (1.5.0, stage 1):
 * which changes of a network's addresses matter, and how often the transport may be
 * restarted because of the network. The thresholds are temporary, until the journal of a trip.
 */
internal object NetworkRecovery {
    fun isMobile(cellular: Boolean, wifi: Boolean, vpn: Boolean): Boolean =
        cellular && !wifi && !vpn

    fun mobileFor(
        cellular: Boolean,
        wifi: Boolean,
        vpn: Boolean,
        isUnderlying: Boolean,
        previous: Boolean,
    ): Boolean = when {
        vpn || !isUnderlying -> previous
        else -> isMobile(cellular, wifi, vpn)
    }

    /** Link properties of a network arrive in bursts; the address set is read after this quiet. */
    const val ADDRESS_DEBOUNCE_MS = 2_000L

    /**
     * What the engine needs to know about a network's addresses: IPv4 addresses and the /64
     * prefixes of IPv6 ones. Link-local, loopback and multicast addresses are left out.
     * Privacy (temporary) IPv6 addresses live inside the same /64 as the stable one, so the
     * prefix hides them: `LinkAddress.getFlags()` is not public API, flags are not needed.
     * Nothing here is written to the journal: the values are addresses.
     */
    fun addressFingerprint(addresses: List<InetAddress>): Set<String> {
        val out = linkedSetOf<String>()
        for (a in addresses) {
            if (a.isLinkLocalAddress || a.isLoopbackAddress || a.isMulticastAddress || a.isAnyLocalAddress) continue
            when (a) {
                is Inet4Address -> out.add("4:" + a.hostAddress)
                is Inet6Address -> {
                    val raw = a.address
                    if (raw.size >= 8) out.add("6:" + raw.copyOf(8).joinToString("") { "%02x".format(it) })
                }
            }
        }
        return out
    }

    enum class AddressChange { None, Lost, Added }

    /**
     * Lost: an address (or prefix) is gone, the streams bound to it are dead, whatever was
     * added next to it. Added: only new ones, the old streams keep working (journal only).
     */
    fun addressChange(old: Set<String>, new: Set<String>): AddressChange = when {
        (old - new).isNotEmpty() -> AddressChange.Lost
        (new - old).isNotEmpty() -> AddressChange.Added
        else -> AddressChange.None
    }

    /**
     * The primary-network fingerprint is `<network>:<capabilities>` (TunnelService): the same
     * network with other capabilities is a change of capabilities only.
     */
    fun mobileSwitch(prev: String, next: String): Boolean =
        prev.isNotEmpty() && next.isNotEmpty() && prev.substringBefore(':') != next.substringBefore(':') &&
            (prev.substringAfter(':').startsWith("cell|") || next.substringAfter(':').startsWith("cell|"))

    fun capsOnlyChange(prev: String, next: String): Boolean {
        if (prev.isEmpty() || next.isEmpty() || prev == next) return false
        return prev.substringBefore(':') == next.substringBefore(':')
    }
}

/**
 * Limit on restarts of the engine process caused by the network: not more often than once in
 * [minGapMs] and not more than [maxInWindow] in [windowMs]. [tryAcquire] returns 0 and counts
 * the restart when it is allowed, otherwise the milliseconds to wait. Not thread-safe.
 */
internal class NetworkRestartLimiter(
    private val minGapMs: Long = 20_000L,
    private val maxInWindow: Int = 5,
    private val windowMs: Long = 300_000L,
    private val clock: () -> Long = android.os.SystemClock::elapsedRealtime,
) {
    private val times = ArrayDeque<Long>()

    fun tryAcquire(): Long {
        val now = clock()
        while (times.isNotEmpty() && now - times.first() >= windowMs) times.removeFirst()
        var wait = 0L
        times.lastOrNull()?.let { wait = maxOf(wait, minGapMs - (now - it)) }
        if (times.size >= maxInWindow) wait = maxOf(wait, windowMs - (now - times.first()))
        if (wait > 0L) return wait
        times.addLast(now)
        return 0L
    }
}

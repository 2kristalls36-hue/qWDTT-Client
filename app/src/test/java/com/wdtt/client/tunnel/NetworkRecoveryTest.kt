package com.wdtt.client

import java.net.InetAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkRecoveryTest {
    @Test fun onlyCellularWithoutWifiOrVpnIsMobile() {
        assertTrue(NetworkRecovery.isMobile(cellular = true, wifi = false, vpn = false))
        assertFalse(NetworkRecovery.isMobile(cellular = false, wifi = false, vpn = false))
        assertFalse(NetworkRecovery.isMobile(cellular = false, wifi = true, vpn = false))
        assertFalse(NetworkRecovery.isMobile(cellular = true, wifi = true, vpn = false))
        assertFalse(NetworkRecovery.isMobile(cellular = true, wifi = false, vpn = true))
    }

    @Test fun mobileForIgnoresVpnCallback() {
        assertTrue(NetworkRecovery.mobileFor(cellular = true, wifi = false, vpn = true, isUnderlying = true, previous = true))
        assertFalse(NetworkRecovery.mobileFor(cellular = true, wifi = false, vpn = true, isUnderlying = true, previous = false))
    }

    @Test fun mobileForKeepsPreviousForNonUnderlyingLost() {
        assertTrue(NetworkRecovery.mobileFor(cellular = false, wifi = false, vpn = false, isUnderlying = false, previous = true))
        assertFalse(NetworkRecovery.mobileFor(cellular = true, wifi = false, vpn = false, isUnderlying = false, previous = false))
    }

    @Test fun mobileForFollowsUnderlyingTransportCapabilities() {
        assertTrue(NetworkRecovery.mobileFor(cellular = true, wifi = false, vpn = false, isUnderlying = true, previous = false))
        assertFalse(NetworkRecovery.mobileFor(cellular = false, wifi = true, vpn = false, isUnderlying = true, previous = true))
        assertFalse(NetworkRecovery.mobileFor(cellular = false, wifi = false, vpn = false, isUnderlying = true, previous = true))
    }

    private fun v4(s: String) = InetAddress.getByAddress(s.split('.').map { it.toInt().toByte() }.toByteArray())
    private fun v6(s: String) = InetAddress.getByName(s)

    private fun fp(vararg a: InetAddress) = NetworkRecovery.addressFingerprint(a.toList())

    @Test fun linkLocalAndLoopbackAreIgnored() {
        val set = fp(v4("10.1.2.3"), v6("fe80::1"), v4("169.254.1.1"), v6("::1"))
        assertEquals(1, set.size)
    }

    @Test fun privacyAddressesInTheSamePrefixAreNotChange() {
        val a = fp(v4("10.1.2.3"), v6("2a00:1450:4010:c05::1"))
        val b = fp(v4("10.1.2.3"), v6("2a00:1450:4010:c05::1"), v6("2a00:1450:4010:c05:aaaa:bbbb:cccc:dddd"))
        assertEquals(a, b)
        assertEquals(NetworkRecovery.AddressChange.None, NetworkRecovery.addressChange(a, b))
        val c = fp(v4("10.1.2.3"), v6("2a00:1450:4010:c05:1111:2222:3333:4444"))
        assertEquals(NetworkRecovery.AddressChange.None, NetworkRecovery.addressChange(a, c))
    }

    @Test fun lostAddressIsAChange() {
        val old = fp(v4("10.1.2.3"), v6("2a00:1450:4010:c05::1"))
        assertEquals(NetworkRecovery.AddressChange.Lost, NetworkRecovery.addressChange(old, fp(v6("2a00:1450:4010:c05::1"))))
        assertEquals(NetworkRecovery.AddressChange.Lost, NetworkRecovery.addressChange(old, fp(v4("10.9.9.9"), v6("2a00:1450:4010:c05::1"))))
        assertEquals(NetworkRecovery.AddressChange.Lost, NetworkRecovery.addressChange(old, fp(v4("10.1.2.3"), v6("2a00:1450:4010:c06::1"))))
        assertEquals(NetworkRecovery.AddressChange.Lost, NetworkRecovery.addressChange(old, emptySet()))
    }

    @Test fun addedAddressWithoutLossIsOnlyAdded() {
        val old = fp(v4("10.1.2.3"))
        assertEquals(NetworkRecovery.AddressChange.Added, NetworkRecovery.addressChange(old, fp(v4("10.1.2.3"), v6("2a00:1450:4010:c05::1"))))
        assertEquals(NetworkRecovery.AddressChange.None, NetworkRecovery.addressChange(old, old))
    }

    @Test fun capsOnlyChangeKeepsTheNetwork() {
        assertTrue(NetworkRecovery.capsOnlyChange("100:cell|validated=true|internet=true", "100:cell|validated=false|internet=true"))
        assertFalse(NetworkRecovery.capsOnlyChange("100:cell|validated=true|internet=true", "101:cell|validated=true|internet=true"))
        assertFalse(NetworkRecovery.capsOnlyChange("100:a", "100:a"))
        assertFalse(NetworkRecovery.capsOnlyChange("", "100:a"))
    }

    @Test fun limiterAllowsOncePer20SecondsAndFivePer5Minutes() {
        var now = 0L
        val l = NetworkRestartLimiter(clock = { now })
        assertEquals(0L, l.tryAcquire())
        now = 5_000
        assertEquals(15_000L, l.tryAcquire())
        now = 20_000
        assertEquals(0L, l.tryAcquire())
        now = 40_000; assertEquals(0L, l.tryAcquire())
        now = 60_000; assertEquals(0L, l.tryAcquire())
        now = 80_000; assertEquals(0L, l.tryAcquire())
        now = 100_000
        // the sixth within 5 minutes waits until the first leaves the window
        assertEquals(200_000L, l.tryAcquire())
        now = 299_999
        assertEquals(1L, l.tryAcquire())
        now = 300_000
        assertEquals(0L, l.tryAcquire())
    }
}

package com.wdtt.client.lite

import com.wdtt.client.PeerAddress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

/** A server address with and without a port, IPv6 included. */
class PeerAddressTest {
    @Test fun ports() {
        assertEquals(56010, PeerAddress.port("203.0.113.1:56010"))
        assertEquals(56010, PeerAddress.port("[2001:db8::1]:56010"))
        for (bare in listOf("203.0.113.1", "vpn.example", "[2001:db8::1]", "2001:db8::1", "::1")) {
            assertFalse(bare, PeerAddress.hasExplicitPort(bare))
            assertNull(bare, PeerAddress.port(bare))
        }
    }

    @Test fun hosts() {
        assertEquals("203.0.113.1", PeerAddress.host("203.0.113.1:56010"))
        for (v6 in listOf("2001:db8::1", "[2001:db8::1]", "[2001:db8::1]:56010")) assertEquals("2001:db8::1", PeerAddress.host(v6))
    }

    @Test fun aPortIsAddedOnce() {
        assertEquals("203.0.113.1:56000", PeerAddress.ensurePort(" 203.0.113.1 ", 56000))
        assertEquals("203.0.113.1:56010", PeerAddress.ensurePort("203.0.113.1:56010", 56000))
        for (v6 in listOf("2001:db8::1", "[2001:db8::1]")) assertEquals("[2001:db8::1]:56000", PeerAddress.ensurePort(v6, 56000))
        assertEquals("[2001:db8::1]:56003", PeerAddress.withPort("[2001:db8::1]:56000", 56003))
        assertEquals("[2001:db8::1]:56000", PeerAddress.httpEndpoint("2001:db8::1", 56000))
    }

    @Test fun theMainPortIsTheOneOfTheProfile() {
        assertEquals("dtls=56010,direct=56002,raw=56003", PeerAddress.diagPorts("203.0.113.1:56010"))
        // The other ports of the server are not the main one.
        for (peer in listOf("203.0.113.1", "203.0.113.1:56003", "203.0.113.1:56002", "[2001:db8::1]")) {
            assertEquals(peer, "dtls=56000,direct=56002,raw=56003", PeerAddress.diagPorts(peer))
        }
    }
}

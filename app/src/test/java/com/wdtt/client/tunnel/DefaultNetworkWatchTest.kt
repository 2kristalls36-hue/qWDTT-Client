package com.wdtt.client.tunnel

import com.wdtt.client.DefaultNetworkWatch
import com.wdtt.client.DefaultNetworkWatch.Event
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** A switch of the default network is told apart from the first report and from a return. */
class DefaultNetworkWatchTest {
    @Test fun firstReportOnlySaysWhereWeAre() {
        val w = DefaultNetworkWatch<String>()
        assertEquals(Event.First, w.available("mobile"))
        assertEquals(Event.Same, w.available("mobile"))
    }

    @Test fun wifiAfterMobileIsASwitch() {
        val w = DefaultNetworkWatch<String>()
        w.available("mobile")
        assertEquals(Event.Switched("mobile", "wifi"), w.available("wifi"))
        // The mobile network going away later changes nothing: Wi‑Fi is the default.
        assertNull(w.lost("mobile"))
        assertEquals(Event.Switched("wifi", "mobile"), w.available("mobile"))
    }

    @Test fun aNetworkAfterALossIsAReturnNotASwitch() {
        val w = DefaultNetworkWatch<String>()
        w.available("wifi")
        assertEquals(Event.Lost, w.lost("wifi"))
        assertNull(w.current())
        assertEquals(Event.Returned("mobile"), w.available("mobile"))
        assertEquals("mobile", w.current())
        assertEquals(Event.Switched("mobile", "wifi"), w.available("wifi"))
    }
}

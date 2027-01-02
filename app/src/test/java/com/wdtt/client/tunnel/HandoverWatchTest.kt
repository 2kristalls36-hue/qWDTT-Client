package com.wdtt.client

import com.wdtt.client.HandoverWatch.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HandoverWatchTest {
    private val watch = HandoverWatch<String>()

    private fun mobile(id: String = "lte", available: Boolean = true, validated: Boolean = true) =
        watch.update(id, cellular = true, available = available, confirmed = validated)

    private fun wifi(validated: Boolean = true) =
        watch.update("wifi", cellular = false, available = true, confirmed = validated)

    @Test fun returningFromWeakWifiChecksMobileWithoutWaitingForWifiLoss() {
        assertNull(mobile())
        assertNull(wifi(validated = false))
        assertFalse(watch.ready("wifi"))
        assertEquals(Reason.Switch, mobile())
        assertTrue(watch.ready("lte"))
        watch.lost("wifi")
        assertTrue(watch.ready("lte"))
        assertNull(mobile())
    }

    @Test fun delayedWifiValidationAndRapidReturnInvalidateTheOldCheck() {
        assertNull(mobile())
        assertNull(wifi(validated = false))
        assertEquals(Reason.Switch, wifi())
        assertNull(wifi())
        assertTrue(watch.ready("wifi"))
        assertEquals(Reason.Switch, mobile())
        assertFalse(watch.ready("wifi"))
        watch.lost("lte")
        assertFalse(watch.ready("lte"))
        assertEquals(Reason.Resume, mobile())
    }

    @Test fun aChangedTowerCanKeepTheNetworkAndAddress() {
        assertNull(mobile())
        repeat(60) { assertNull(mobile()) } // signal strength callbacks
        assertNull(mobile(available = false))
        assertFalse(watch.ready("lte"))
        assertNull(mobile(available = false))
        assertEquals(Reason.Resume, mobile())
        assertNull(mobile())
        assertNull(mobile(validated = false))
        assertEquals(Reason.Revalidated, mobile())
        assertNull(mobile())
    }

    @Test fun networkIdOrInterfaceCanChangeWithoutALostEvent() {
        assertNull(mobile())
        assertNull(watch.link("lte", "data0"))
        assertNull(watch.link("lte", null))
        assertNull(watch.link("lte", "data0"))
        assertNull(watch.link("standby", "data1"))
        assertEquals(Reason.Interface, watch.link("lte", "data1"))
        assertEquals(Reason.Switch, mobile("lte2"))
        assertNull(watch.link("lte2", "data2"))
        watch.lost("lte")
        assertTrue(watch.ready("lte2"))
    }

    @Test fun aSuspendedNewDefaultIsNotProbedUntilDataReturns() {
        assertNull(wifi())
        assertNull(mobile(available = false, validated = false))
        assertFalse(watch.ready("lte"))
        assertEquals(Reason.Switch, mobile(validated = false))
        assertTrue(watch.ready("lte"))
    }

    @Test fun onlyChangesInvolvingMobileReplaceTheDelayedRestart() {
        val wifi = "3:wifi|validated=true|internet=true"
        val mobile = "1:cell|validated=true|internet=true"
        assertTrue(NetworkRecovery.mobileSwitch(wifi, mobile))
        assertTrue(NetworkRecovery.mobileSwitch(mobile, wifi))
        assertTrue(NetworkRecovery.mobileSwitch(mobile, "2:cell|validated=true|internet=true"))
        assertFalse(NetworkRecovery.mobileSwitch(mobile, mobile))
        assertFalse(NetworkRecovery.mobileSwitch("", mobile))
        assertFalse(NetworkRecovery.mobileSwitch(wifi, "4:wifi|validated=true|internet=true"))
    }

    @Test fun afterTotalLossWaitForDataAndKeepPortalChecks() {
        fun resume(ms: Long, mobile: Boolean = true, available: Boolean = true,
                   validated: Boolean = true, address: Boolean = true) =
            HandoverWatch.canResume(ms, mobile, available, validated, address)
        assertFalse(resume(999))
        assertTrue(resume(1000))
        assertFalse(resume(60_000, available = false))
        assertFalse(resume(4999, validated = false))
        assertFalse(resume(60_000, validated = false, address = false))
        assertTrue(resume(5000, validated = false))
        assertFalse(resume(4999, mobile = false))
        assertTrue(resume(5000, mobile = false))
        assertFalse(resume(60_000, mobile = false, validated = false))
    }
}

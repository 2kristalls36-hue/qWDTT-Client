package com.wdtt.client.ui

import com.wdtt.client.ProfilesStore
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceTrafficTest {
    @Test fun beforeTheFirstCountTheProfilesAreSummed() =
        assertEquals(350.0, ProfilesStore.deviceTraffic(null, listOf(100.0, 250.0)), 0.0)

    @Test fun storedTotalKeepsDeletedProfiles() =
        assertEquals(900.0, ProfilesStore.deviceTraffic(900.0, listOf(100.0)), 0.0)
}

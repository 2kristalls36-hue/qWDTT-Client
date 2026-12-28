package com.wdtt.client.tunnel

import com.wdtt.client.deviceModel
import org.junit.Assert.assertEquals
import org.junit.Test

class DeviceModelTest {
    @Test fun theManufacturerIsNotRepeated() {
        assertEquals("OnePlus CPH2747", deviceModel("OnePlus", "CPH2747"))
        assertEquals("HUAWEI P30", deviceModel("Huawei", "HUAWEI P30"))
        assertEquals("samsung SM-S918B", deviceModel(" samsung ", " SM-S918B "))
    }

    @Test fun anUnknownModelIsNotTold() {
        listOf(null, "", "  ", "unknown", "Unknown").forEach { assertEquals("", deviceModel("OnePlus", it)) }
        assertEquals("CPH2747", deviceModel("unknown", "CPH2747"))
        assertEquals("CPH2747", deviceModel(null, "CPH2747"))
    }
}

package com.wdtt.client.ui

import com.wdtt.client.ui.components.layout.Volumetric
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The plate turns more pressed at its ends and is pushed in more pressed in the middle. */
class VolumetricBarTest {
    @Test fun pressAlongThePlate() {
        assertEquals(-1f, Volumetric.along(0f, 400f), 1e-6f)
        assertEquals(0f, Volumetric.along(200f, 400f), 1e-6f)
        assertEquals(1f, Volumetric.along(400f, 400f), 1e-6f)
        assertEquals(1f, Volumetric.along(900f, 400f), 1e-6f)
    }

    @Test fun endsTurnMiddlePushes() {
        assertEquals(0f, Volumetric.pressTurn(0f), 1e-6f)
        assertEquals(Volumetric.PRESS_TILT_DEG, Volumetric.pressTurn(1f), 1e-6f)
        assertEquals(-Volumetric.PRESS_TILT_DEG, Volumetric.pressTurn(-1f), 1e-6f)
        val middle = Volumetric.pressScale(0f, 1f)
        val end = Volumetric.pressScale(1f, 1f)
        assertTrue(middle < end)
        assertEquals(1f, end, 1e-6f)
        assertEquals(1f, Volumetric.pressScale(0f, 0f), 1e-6f)
    }
}

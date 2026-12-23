package com.wdtt.client.ui

import com.wdtt.client.ui.components.surface.GlassShader
import com.wdtt.client.ui.components.surface.lensingStrength
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LensingTest {
    @Test fun followsLiftAndClampsSpringOvershoot() {
        for (lift in listOf(-0.1f, 0f, 0.5f, 1f, 1.1f)) {
            assertEquals(lift.coerceIn(0f, 1f), lensingStrength(lift, false, true, false, true), 0f)
        }
    }

    @Test fun disabledEvenAtFullLift() {
        assertEquals(0f, lensingStrength(1f, true, true, false, true), 0f)
        assertEquals(0f, lensingStrength(1f, false, false, false, true), 0f)
        assertEquals(0f, lensingStrength(1f, false, true, true, true), 0f)
        assertEquals(0f, lensingStrength(1f, false, true, false, false), 0f)
    }

    @Test fun zeroLensingKeepsOriginalSampling() {
        val source = GlassShader.SRC
        assertTrue("uniform float lensing;" in source)
        val guard = "if (lensing > 0.0) {"
        assertTrue(guard in source)
        val base = source.substringBefore(guard).trimEnd()
        assertTrue(base.endsWith("float disp = 0.32 * bend * dispK * (1.0 - 0.8 * rimMix);"))
        assertTrue("float2 off = -n * float2(hBend, vBend) * bend * depthPx - p * (zoom + 0.04 * x) * calm;" in base)
        assertTrue(source.substringAfter(guard).substringAfter("}").trimStart()
            .startsWith("half4 cg = content.eval(coord + off);"))
    }
}

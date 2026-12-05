package com.wdtt.client.ui

import com.wdtt.client.ui.components.control.fitStep
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A label too wide for its place goes straight to the size that fits: hidden for a frame,
 * not for a frame per 5% step (the labels looked empty for a moment at start).
 */
class FitTextTest {
    @Test fun oneLineGoesStraightToTheFit() {
        // 150 px of text in 100 px: about two thirds at once.
        val next = fitStep(shown = 1f, minScale = 0.3f, maxLines = 1, room = 100f, natural = 150f)
        assertEquals(100f / 150f * 0.98f, next, 1e-4f)
    }

    @Test fun neverBelowTheLeastScale() {
        assertEquals(0.55f, fitStep(1f, 0.55f, 1, room = 10f, natural = 150f), 1e-6f)
    }

    @Test fun twoLinesStepDown() {
        assertEquals(0.95f, fitStep(1f, 0.55f, 2, room = 100f, natural = 150f), 1e-6f)
    }

    @Test fun alwaysSmallerThanBefore() {
        // Rounding put it just past the room: still a step down, so it never loops.
        assertTrue(fitStep(0.8f, 0.5f, 1, room = 100f, natural = 99.5f) < 0.8f)
    }
}

package com.wdtt.client.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

import com.wdtt.client.ui.components.control.choiceClicks

class SettingsChoicesTest {
    @Test fun clicksAtCentersInBothDirections() {
        assertEquals(0, choiceClicks(0.4f, 0.6f, 3))
        assertEquals(1, choiceClicks(0.9f, 1f, 3))
        assertEquals(0, choiceClicks(1f, 1.1f, 3))
        assertEquals(1, choiceClicks(1.1f, 0.9f, 3))
        assertEquals(2, choiceClicks(0f, 2f, 3))
    }
}

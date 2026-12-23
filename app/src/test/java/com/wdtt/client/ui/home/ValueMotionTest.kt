package com.wdtt.client.ui.home

import com.wdtt.client.ui.components.control.*
import org.junit.Assert.assertEquals
import org.junit.Test

class ValueMotionTest {
    @Test fun digitsFromRight() {
        assertEquals(listOf(4 to 4), changedDigits("12:34", "12:35"))
        assertEquals(listOf(0 to 1), changedDigits("9 МБ", "10 МБ"))
        assertEquals(emptyList<Pair<Int, Int>>(), changedDigits("12 МБ", "12 ГБ"))
    }

    @Test fun segmentLabel() {
        assertEquals("Ошибки", ArdttChoice(true, "Ошибки", count = 0).fullLabel)
        assertEquals("Ошибки\u00A012", ArdttChoice(true, "Ошибки", count = 12).fullLabel)
    }

    @Test fun serviceOrder() {
        assertEquals(listOf(0, 60), (0..1).map(::serviceDelay))
    }
}

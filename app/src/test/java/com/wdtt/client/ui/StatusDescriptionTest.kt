package com.wdtt.client.ui

import com.wdtt.client.ui.home.statusDescription
import org.junit.Assert.assertEquals
import org.junit.Test

class StatusDescriptionTest {
    @Test fun counterOnlyDuringProgress() {
        assertEquals("Подключение, 4 из 6", statusDescription("Подключение", "4 из 6"))
        assertEquals("Подключено", statusDescription("Подключено", null))
    }
}

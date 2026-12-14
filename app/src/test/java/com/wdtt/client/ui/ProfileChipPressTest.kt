package com.wdtt.client.ui

import com.wdtt.client.ui.home.ProfileChipPress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProfileChipPressTest {
    @Test fun touchTargetHasNoIndication() {
        assertNull(ProfileChipPress.indication)
    }

    @Test fun chipShrinksOnlyWithMotionEnabled() {
        assertEquals(1f, ProfileChipPress.scale(0f, 1f), 0f)
        assertEquals(0.96f, ProfileChipPress.scale(1f, 1f), 0.0001f)
        assertEquals(1f, ProfileChipPress.scale(1f, 0f), 0f)
    }
}

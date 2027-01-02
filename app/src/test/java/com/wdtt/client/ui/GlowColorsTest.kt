package com.wdtt.client.ui

import androidx.compose.ui.graphics.Color
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.components.layout.GlowColors
import com.wdtt.client.ui.components.layout.glowColors
import org.junit.Assert.assertEquals
import org.junit.Test

class GlowColorsTest {
    @Test fun paletteByLevel() {
        fun check(level: PowerLevel, top: Long, bottom: Long, middle: Long) {
            assertEquals(GlowColors(Color(top), Color(bottom), Color(middle)), glowColors(level))
        }
        check(PowerLevel.Stable, 0xFF2465D4, 0xFF2476AA, 0xFF129AAE)
        check(PowerLevel.Balanced, 0xFF14834E, 0xFF167565, 0xFF35A977)
        check(PowerLevel.Maximum, 0xFF6D6BFF, 0xFF12B5B0, 0xFF25C274)
    }

    /** The New Year decoration keeps the wallpaper it had (the owner's choice). */
    @Test fun newYearKeepsItsOwn() {
        assertEquals(GlowColors(Color(0xFFB026FF), Color(0xFF3D5AFE), Color(0xFFFF2BD6)), glowColors(PowerLevel.Maximum, festive = true))
        for (level in listOf(PowerLevel.Stable, PowerLevel.Balanced)) assertEquals(glowColors(level), glowColors(level, festive = true))
    }
}

package com.wdtt.client.ui.motion

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The layers behind the screen slide downhill; those in front, the other way. */
class ParallaxTest {
    @Test fun behindGoesDownhill() {
        // Left edge lowered: downhill is to the left.
        assertTrue(Parallax.shift(Offset(1f, 0f), 10f).x < 0f)
        // Top edge lowered: downhill is up.
        assertTrue(Parallax.shift(Offset(0f, -1f), 10f).y < 0f)
        assertEquals(0f, Parallax.shift(Offset.Zero, 10f).getDistance(), 0f)
    }

    @Test fun inFrontGoesTheOtherWay() {
        val t = Offset(0.6f, -0.4f)
        val back = Parallax.shift(t, Parallax.BACK_GLOW_DP)
        val screens = Parallax.shift(t, Parallax.SCREEN_DP)
        assertTrue(back.x * screens.x < 0f)
        assertTrue(back.y * screens.y < 0f)
        // The deeper, the farther.
        assertTrue(kotlin.math.abs(back.x) > kotlin.math.abs(Parallax.shift(t, Parallax.BACK_GRID_DP).x))
    }
}

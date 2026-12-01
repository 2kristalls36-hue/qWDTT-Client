package com.wdtt.client.ui.motion

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The layers slide downhill; the nearer, the more and the quicker: background, screens, the tab bar on top. */
class ParallaxTest {
    @Test fun behindGoesDownhill() {
        // Left edge lowered: downhill is to the left.
        assertTrue(Parallax.shift(Offset(1f, 0f), 10f).x < 0f)
        // Top edge lowered: downhill is up.
        assertTrue(Parallax.shift(Offset(0f, -1f), 10f).y < 0f)
        assertEquals(0f, Parallax.shift(Offset.Zero, 10f).getDistance(), 0f)
    }

    @Test fun nearerMovesMoreAndQuicker() {
        val layers = listOf(Parallax.BACK, Parallax.MID, Parallax.FRONT)
        val t = Offset(0.6f, -0.4f)
        val moves = layers.map { abs(Parallax.shift(t, it.depthDp).x) }
        assertTrue("farther moves less: $moves", moves[0] < moves[1] && moves[1] < moves[2])
        val stiff = layers.map { it.stiffness }
        assertTrue("farther follows slower: $stiff", stiff[0] < stiff[1] && stiff[1] < stiff[2])
        // The background does not swing; the top layer, a little.
        assertEquals(1f, Parallax.BACK.damping, 0f)
        assertTrue(Parallax.FRONT.damping < 1f)
    }
}

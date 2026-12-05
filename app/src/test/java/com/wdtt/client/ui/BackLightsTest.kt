package com.wdtt.client.ui

import com.wdtt.client.ui.components.layout.BackLights
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

/** The two lights under the wallpaper drift smoothly, wander over the whole screen and stay near it. */
class BackLightsTest {
    private val seed = 123.4f

    @Test fun staysNearTheScreen() {
        for (i in 0..1) for (s in 0 until 6000) {
            val p = BackLights.position(i, s * 0.5f, seed)
            assertTrue("$i at $s: $p", p.x in -0.1f..1.1f && p.y in -0.1f..1.1f)
        }
    }

    @Test fun movesSmoothly() {
        // 0.1 s apart: never a jump, at most a few dp on a 400 dp wide screen.
        for (i in 0..1) for (s in 0 until 3000) {
            val a = BackLights.position(i, s * 0.1f, seed)
            val b = BackLights.position(i, s * 0.1f + 0.1f, seed)
            assertTrue(hypot(b.x - a.x, b.y - a.y) < 0.012f)
        }
    }

    @Test fun wandersEverywhere() {
        // Within five minutes each light visits every corner quarter of the screen.
        for (i in 0..1) {
            val seen = BooleanArray(4)
            for (s in 0 until 600) {
                val p = BackLights.position(i, s * 0.5f, seed)
                seen[(if (p.x < 0.5f) 0 else 1) + (if (p.y < 0.5f) 0 else 2)] = true
            }
            assertTrue("light $i: ${seen.toList()}", seen.all { it })
        }
    }

    @Test fun twoLightsGoTheirOwnWays() {
        val apart = (0 until 600).count {
            val a = BackLights.position(0, it * 0.5f, seed)
            val b = BackLights.position(1, it * 0.5f, seed)
            hypot(a.x - b.x, a.y - b.y) > 0.25f
        }
        assertTrue("apart $apart of 600", apart > 400)
    }
}

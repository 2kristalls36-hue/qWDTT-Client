package com.wdtt.client.ui

import com.wdtt.client.ui.components.layout.DotField
import org.junit.Assert.assertTrue
import org.junit.Test

/** The dots of the background fade on the passing waves, never vanish, and come back. */
class DotFieldTest {
    private fun sample(t: Float) = buildList {
        var x = 0f
        while (x < 420f) {
            var y = 0f
            while (y < 900f) { add(DotField.visibility(x, y, t)); y += 22f }
            x += 22f
        }
    }

    @Test fun fadesButNeverVanishes() {
        val all = (0 until 40).flatMap { sample(it * 0.5f) }
        assertTrue(all.all { it >= DotField.LEAST - 1e-4f && it <= 1f + 1e-4f })
        // Some dots do fade, deep enough to be seen; most stay as they are.
        assertTrue(all.any { it < 0.6f })
        assertTrue(all.count { it > 0.98f } > all.size / 2)
    }

    @Test fun theWavesMove() {
        // A dot on a crest now is back later: the pattern travels.
        val now = sample(0f)
        val later = sample(3f)
        val changed = now.indices.count { kotlin.math.abs(now[it] - later[it]) > 0.1f }
        assertTrue("changed: $changed of ${now.size}", changed > now.size / 20)
    }
}

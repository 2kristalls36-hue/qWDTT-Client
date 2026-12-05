package com.wdtt.client.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The two screens of a jump over several tabs slide as neighbours, by the droplet's travel. */
class TabJumpTest {
    @Test fun theTwoScreensStaySideBySide() {
        val j = TabJump(from = 0, to = 3, start = 0f)
        for (step in 0..30) {
            val droplet = step / 10f
            // The one left goes off to the left by as much as the chosen one comes in.
            val left = 0 + j.shift(0, droplet)
            val chosen = 3 + j.shift(3, droplet)
            assertEquals(1f, chosen - left, 1e-4f)
            assertEquals(droplet / 3f, -j.shift(0, droplet), 1e-4f)
        }
        assertEquals(0f, j.shift(0, 0f), 1e-4f)
        assertEquals(0f, 3 + j.shift(3, 3f), 1e-4f)
        // The screens in between are not moved (they stay out of view).
        assertEquals(0f, j.shift(1, 1.5f), 0f)
    }

    @Test fun backwardsToo() {
        val j = TabJump(from = 3, to = 1, start = 3f)
        // On the screen: a page's place in the strip held on «from», plus its shift.
        fun at(page: Int, droplet: Float) = (page - 3) + j.shift(page, droplet)
        assertEquals(1f, at(3, 2f) - at(1, 2f), 1e-4f)
        assertEquals(0.5f, at(3, 2f), 1e-4f)
        assertEquals(0f, at(1, 1f), 1e-4f)
    }

    @Test fun aNewTargetStartsFromTheScreenShownMost() {
        val held = TabJump(0, 3, 0f)
        assertEquals(0, TabJump.toward(2, 0.9f, held, kept = 3)!!.from)
        assertEquals(3, TabJump.toward(1, 2.1f, held, kept = 3)!!.from)
        // Back to the screen shown most: nothing to slide.
        assertNull(TabJump.toward(0, 0.9f, held, kept = 3))
    }

    @Test fun aScreenNotMadeYetIsGoneToAtOnce() {
        assertNull(TabJump.toward(3, 0f, null, kept = 1))
        assertEquals(TabJump(0, 2, 0f), TabJump.toward(2, 0f, null, kept = 2))
    }
}

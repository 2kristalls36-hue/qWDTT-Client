package com.wdtt.client.ui.motion

import androidx.compose.ui.geometry.Offset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The bar leans with a change of the phone's tilt, then settles flat at the new angle. */
class TiltFilterTest {
    @Test fun heldStillIsFlatWhateverTheAngle() {
        val f = TiltFilter()
        // Held at 45° towards the eyes and 10° to the side: flat from the first reading.
        val t = f.update(10f, 45f, 0f)
        assertEquals(0f, t.x, 1e-6f)
        assertEquals(0f, t.y, 1e-6f)
    }

    @Test fun aQuickTurnLeansThenSettles() {
        val f = TiltFilter()
        f.update(0f, 30f, 0f)
        // 6° to the side at once: half of the whole lean.
        val now = f.update(6f, 30f, 0.02f)
        assertTrue("${now.x}", now.x in 0.45f..0.5f)
        // Kept there for twenty seconds: back to flat, for the new angle.
        var t = now
        repeat(1000) { t = f.update(6f, 30f, 0.02f) }
        assertTrue("settled: ${t.x}", abs(t.x) < 0.05f)
    }

    @Test fun leanIsCappedAndCrossesTheRollSeamWithoutAJump() {
        val f = TiltFilter()
        f.update(0f, 0f, 0f)
        assertEquals(-1f, f.update(0f, -60f, 0.02f).y, 1e-6f)
        val g = TiltFilter()
        g.update(179f, 0f, 0f)
        // 179° → −179° is 2° on, not 358° back.
        val t = g.update(-179f, 0f, 0.02f)
        assertTrue("small: ${t.x}", t.x in 0.1f..0.2f)
    }

    @Test fun anglesFromGravity() {
        // Flat on the table: no roll, no pitch.
        val (r0, p0) = TiltFilter.angles(0f, 0f, 9.81f)
        assertEquals(0f, r0, 1e-4f)
        assertEquals(0f, p0, 1e-4f)
        // Stood up facing the eyes: pitch 90°.
        assertEquals(90f, TiltFilter.angles(0f, 9.81f, 0f).second, 1e-3f)
    }

    @Test fun onlyVisibleChangesGoOut() {
        val shown = Offset(0.2f, -0.1f)
        // A tremble under a step: nothing to redraw.
        assertTrue(!TiltFilter.worthShowing(shown, Offset(0.205f, -0.104f)))
        assertTrue(TiltFilter.worthShowing(shown, Offset(0.212f, -0.1f)))
        // Dying out: once under a step it goes to zero, once.
        assertTrue(TiltFilter.worthShowing(Offset(0.012f, 0f), Offset(0.004f, 0f)))
        assertTrue(!TiltFilter.worthShowing(Offset.Zero, Offset(0.004f, -0.003f)))
    }
}

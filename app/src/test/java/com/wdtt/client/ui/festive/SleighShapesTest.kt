package com.wdtt.client.ui.festive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The shapes of the New Year train and of what stands by the way are all there. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35])
class SleighShapesTest {
    @Test fun treesStandWholeOnTheGround() {
        for ((name, tree, tall) in listOf(Triple("fir", FirShape, 100f), Triple("bush", BushShape, 84f), Triple("bare tree", BareShape, 101f))) {
            val b = tree.body.getBounds()
            assertEquals("$name: how tall", tall, -b.top, 3f)
            assertTrue("$name: down to the ground (${b.bottom})", b.bottom > -10f && b.bottom < 5f)
            assertFalse("$name: no snow on it", tree.snow.isEmpty)
            assertFalse("$name: no shaded side", tree.dark.isEmpty)
        }
    }

    @Test fun everyPartHasItsShapes() {
        SleighTrain.prepare()
        for ((f, figure) in (SleighTrain.figures + SleighTrain.bird + SleighTrain.owl).withIndex()) {
            for ((k, p) in figure.parts.withIndex()) {
                assertFalse("figure $f part $k is empty", p.path.isEmpty)
                // A ring, or a dark edge, goes under the whole of the part and out beyond it.
                for (round in listOfNotNull(p.ringShape, p.edgeShapeRound)) {
                    val left = ((p.lineShape ?: p.path) - round).getBounds()
                    assertTrue("figure $f part $k sticks out of its ring: $left", left.width < 0.05f || left.height < 0.05f)
                    assertFalse("figure $f part $k: nothing of its ring shows", (round - (p.lineShape ?: p.path)).isEmpty)
                }
            }
        }
    }
}

package com.wdtt.client.ui.home

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.math.abs

/** The light round the connect button: no cut edges at any point of the way, colours in place. */
@RunWith(RobolectricTestRunner::class)
class EclipseLightTest {
    private val green = Color(0xFF1B9E45)
    private val neon = listOf(Color(0xFFB026FF), Color(0xFF00E5FF), Color(0xFFFF2BD6), Color(0xFF3D5AFE))
    private val n = EclipseLight.STEPS

    private fun light(
        off: Float = 0f, run: Float = 0f, on: Float = 0f, done: Float = 0f, k: Float = 0f, t: Float = 0f,
        start: Float = EclipseLight.START, depth: Float = LightWander.EDGE, bad: Float = 0f,
    ) = EclipseLight().apply { update(t, off, run, on, done, green, neon, k, start, depth, bad, Color.Red) }

    private fun steepest(a: FloatArray) = (0 until n).maxOf { abs(a[it] - a[it + 1]) }

    @Test fun theLightHasNoCutEdge() {
        for (stage in 0..12) for (t in 0..20) {
            val l = light(run = 1f, done = stage / 12f, start = t * 0.4f, t = t * 0.13f)
            assertTrue("near at $stage, $t: ${steepest(l.near)}", steepest(l.near) < 0.12f)
            assertTrue("far at $stage, $t: ${steepest(l.far)}", steepest(l.far) < 0.12f)
            // The circle closes on itself.
            assertEquals(l.near[0], l.near[n], 0.02f)
            assertEquals(l.far[0], l.far[n], 0.02f)
        }
    }

    /** The strength near the disc a share [way] of the turn on from the source. */
    private fun EclipseLight.nearAt(way: Float) = near[(EclipseLight.turns(EclipseLight.START + way * EclipseLight.TAU) * n).toInt()]

    /** Connecting begins with the very light there was before it: no jump on the tap. */
    @Test fun connectingSetsOutFromTheCrescent() {
        val off = light(off = 1f); val run = light(run = 1f)
        for (i in 0..n) {
            assertEquals("near $i", off.near[i], run.near[i], 0.01f)
            assertEquals("far $i", off.far[i], run.far[i], 0.01f)
        }
    }

    /** With every stage the light opposite the source grows, and the source still stands out. */
    @Test fun theCoronaComesUpWithTheStages() {
        var last = 0f
        for (stage in 0..6) {
            val l = light(run = 1f, done = stage / 6f)
            assertTrue("stage $stage: ${l.nearAt(0.5f)} after $last", l.nearAt(0.5f) > last + 0.03f)
            assertTrue("stage $stage: ${l.nearAt(0f)}", l.nearAt(0f) > l.nearAt(0.5f) + 0.2f)
            last = l.nearAt(0.5f)
        }
    }

    private fun source(at: Float, depth: Float) =
        EclipseLight().apply { update(0f, 1f, 0f, 0f, 0f, green, neon, 0f, start = at, depth = depth) }

    /** Wherever the source is behind the disc, its light has no seam and closes on itself. */
    @Test fun theCrescentHasNoSeam() {
        for (depth in 0..9) for (place in 0..24) {
            val l = source(place * 0.5f - 6f, depth / 10f)
            assertTrue("near at $place, $depth: ${steepest(l.near)}", steepest(l.near) < 0.12f)
            assertEquals(l.near[0], l.near[n], 0.02f)
            assertEquals(l.far[0], l.far[n], 0.02f)
        }
    }

    /** Near the edge — a bright crescent on its side only; in the middle — a faint even rim. */
    @Test fun theLightShowsWhereTheSourceIs() {
        val edge = source(EclipseLight.START, LightWander.EDGE)
        assertTrue("${edge.nearAt(0f)}", edge.nearAt(0f) > 0.85f)
        assertTrue("${edge.nearAt(0.5f)}", edge.nearAt(0.5f) < 0.1f)
        val middle = source(EclipseLight.START, 0f)
        assertTrue("${middle.near.min()} ${middle.near.max()}", middle.near.min() > 0.1f && middle.near.max() < 0.35f)
        assertEquals(middle.near.min(), middle.near.max(), 0.001f)
        // The nearer to the edge, the brighter.
        for (d in 1..8) assertTrue(source(0f, d / 10f).near.max() > source(0f, (d - 1) / 10f).near.max())
    }

    @Test fun connectedTheLightIsAllRound() {
        for (t in 0..60) {
            val l = light(on = 1f, t = t * 0.7f)
            assertTrue("${l.near.min()} at $t", l.near.min() > 0.8f && l.far.min() > 0.3f)
        }
    }

    @Test fun afterAFailedStageTheLightIsRed() {
        assertEquals(setOf(0xFFFF0000.toInt()), light(run = 1f, bad = 1f, k = 1f).hue.toSet())
        assertEquals(setOf(0xFF1B9E45.toInt()), light(run = 1f).hue.toSet())
    }

    @Test fun theNeonComesWithTheMaximumLevelOnly() {
        assertEquals(1, light(on = 1f).hue.toSet().size)
        assertTrue(light(on = 1f, k = 1f).hue.toSet().size > 30)
    }
}

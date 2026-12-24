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
        off: Float = 0f, run: Float = 0f, on: Float = 0f, travel: Float = 0f, next: Float = travel,
        k: Float = 0f, t: Float = 0f, from: Float = -1f, to: Float = -1f,
    ) = EclipseLight().apply { update(t, off, run, on, travel, next, green, neon, k, from, to, Color.Red) }

    private fun steepest(a: FloatArray) = (0 until n).maxOf { abs(a[it] - a[it + 1]) }

    @Test fun theLightHasNoCutEdge() {
        for (stage in 0..12) for (t in 0..20) {
            val at = stage / 12f
            val l = light(run = 1f, travel = at, next = (at + 1 / 6f).coerceAtMost(1f), t = t * 0.13f)
            assertTrue("near at $at, $t: ${steepest(l.near)}", steepest(l.near) < 0.40f)
            assertTrue("far at $at, $t: ${steepest(l.far)}", steepest(l.far) < 0.12f)
            // The circle closes on itself.
            assertEquals(l.near[0], l.near[n], 0.02f)
            assertEquals(l.far[0], l.far[n], 0.02f)
        }
    }

    /** The strength near the disc a share [way] of the turn on from where the round begins. */
    private fun EclipseLight.nearAt(way: Float) = near[(EclipseLight.turns(EclipseLight.START + way * EclipseLight.TAU) * n).toInt()]

    @Test fun theLightGoesRoundWithTheStages() {
        val l = light(run = 1f, travel = 4 / 6f)
        for (way in listOf(0.05f, 0.3f, 0.6f)) assertTrue("done at $way: ${l.nearAt(way)}", l.nearAt(way) > 0.85f)
        for (way in listOf(0.8f, 0.87f)) assertTrue("ahead at $way: ${l.nearAt(way)}", l.nearAt(way) < 0.25f)
    }

    private fun source(at: Float, depth: Float) =
        EclipseLight().apply { update(0f, 1f, 0f, 0f, 0f, 0f, green, neon, 0f, start = at, depth = depth) }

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

    @Test fun aFailedStageIsRedInItsPlaceOnly() {
        val l = light(run = 0.6f, travel = 0.5f, from = 0.5f, to = 4 / 6f)
        fun at(way: Float) = l.hue[(EclipseLight.turns(EclipseLight.START + way * EclipseLight.TAU) * n).toInt()]
        assertEquals(0xFFFF0000.toInt(), at(0.58f))
        assertEquals(0xFF1B9E45.toInt(), at(0.25f))
        assertEquals(0xFF1B9E45.toInt(), at(0.85f))
    }

    @Test fun theNeonComesWithTheMaximumLevelOnly() {
        assertEquals(1, light(on = 1f).hue.toSet().size)
        assertTrue(light(on = 1f, k = 1f).hue.toSet().size > 30)
    }

    /** The circle goes dark behind the light: from full to what a new round starts with, no cut edge on the way. */
    @Test fun theFullCircleGoesDarkFromItsStart() {
        fun at(tail: Float) = EclipseLight().apply { update(0f, 0f, 1f, 0f, 1f, 1f, green, neon, 0f, tail = tail) }
        for (step in 0..40) {
            val l = at(step / 40f)
            assertTrue("near at $step: ${steepest(l.near)}", steepest(l.near) < 0.40f)
            assertTrue("far at $step: ${steepest(l.far)}", steepest(l.far) < 0.12f)
            assertEquals(l.near[0], l.near[n], 0.02f)
        }
        val half = at(0.5f)
        for (way in listOf(0.2f, 0.35f)) assertTrue("dark at $way: ${half.nearAt(way)}", half.nearAt(way) < 0.25f)
        for (way in listOf(0.7f, 0.9f)) assertTrue("lit at $way: ${half.nearAt(way)}", half.nearAt(way) > 0.85f)
        // The rounds join: full before the tail sets out, and gone it is as at the start.
        val full = light(run = 1f, travel = 1f); val begin = light(run = 1f, travel = 0f)
        for (i in 0..n) {
            assertEquals("full $i", full.near[i], at(0.0001f).near[i], 0.05f)
            assertEquals("begin $i", begin.near[i], at(1f).near[i], 0.05f)
        }
    }
}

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

    @Test fun thePointGoesRoundWithTheStages() {
        assertEquals(EclipseLight.START, light(run = 1f).point, 0.001f)
        assertEquals(EclipseLight.START + EclipseLight.TAU / 2, light(run = 1f, travel = 0.5f).point, 0.001f)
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
}

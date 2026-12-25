package com.wdtt.client.ui.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** The source of light behind the connect button: lively, never jerky, never out from behind it. */
class LightWanderTest {
    private val frame = 1f / 60f
    private fun LightWander.x() = depth * cos(angle)
    private fun LightWander.y() = depth * sin(angle)

    @Test fun itStaysBehindTheDiscAndNeverJerks() {
        for (seed in 0..19) {
            val w = LightWander(Random(seed))
            var x = w.x(); var y = w.y(); var vx = 0f; var vy = 0f
            repeat(60 * 120) {
                w.step(frame, awake = true)
                assertTrue("depth ${w.depth}", w.depth <= LightWander.LIMIT)
                val nx = (w.x() - x) / frame; val ny = (w.y() - y) / frame
                // Radii a second, and how much that changes in one frame.
                assertTrue("speed ${hypot(nx, ny)}", hypot(nx, ny) < 2.1f)
                assertTrue("jerk ${hypot(nx - vx, ny - vy)} at $it, seed $seed", hypot(nx - vx, ny - vy) < 0.12f)
                x = w.x(); y = w.y(); vx = nx; vy = ny
            }
        }
    }

    @Test fun itDoesEverythingItCan() {
        for (seed in 0..4) {
            val w = LightWander(Random(seed))
            val moods = mutableSetOf<LightWander.Mood>()
            var there = 0; var back = 0; var dim = 0; var still = 0
            val n = 60 * 360
            var angle = w.angle
            repeat(n) {
                w.step(frame, awake = true)
                moods += w.mood
                val by = (EclipseLight.turns(w.angle - angle + EclipseLight.TAU / 2f) - 0.5f) * EclipseLight.TAU / frame
                if (w.depth > 0.5f && by > 0.3f) there++
                if (w.depth > 0.5f && by < -0.3f) back++
                if (w.depth < 0.3f) dim++
                if (w.pace < 0.05f) still++
                angle = w.angle
            }
            assertEquals(LightWander.Mood.entries.toSet(), moods)
            assertTrue("seed $seed: there $there, back $back", there > n / 20 && back > n / 20)
            assertTrue("seed $seed: still $still", still > n / 50)
            // Nearly out now and then, not for long.
            assertTrue("seed $seed: dim ${dim * 100f / n} %", dim > n / 50 && dim < n / 4)
        }
    }

    @Test fun everyOpeningItSetsOutFromTheMiddleAnotherWay() {
        val w = LightWander(Random(1))
        val ways = mutableSetOf<Int>()
        repeat(60) {
            repeat(60 * 8) { w.step(frame, awake = true) }
            w.open()
            assertEquals(0f, w.depth, 0f)
            assertEquals(0f, w.pace, 0f)
            var steps = 0
            while (w.depth < 0.25f) { w.step(frame, awake = true); steps++ }
            assertTrue("$steps frames in the middle", steps < 60 * 6)
            ways += (EclipseLight.turns(w.angle) * 8).toInt()
        }
        assertEquals("every eighth of the way round", 8, ways.size)
    }

    /** Not every way ends at the edge: at times it turns round half way. */
    @Test fun atTimesItTurnsRoundEarly() {
        var early = 0; var whole = 0
        for (seed in 0..4) {
            val w = LightWander(Random(seed))
            var before = 0f; var last = 0f
            repeat(60 * 360) {
                w.step(frame, awake = true)
                if (last > before && last > w.depth) if (last < 0.62f) early++ else whole++
                before = last; last = w.depth
            }
        }
        assertTrue("early $early, whole $whole", early > 25 && whole > 50 && early < whole)
    }

    @Test fun asleepItStopsNearTheEdge() {
        for (seed in 0..19) {
            val w = LightWander(Random(seed))
            repeat(60 * (5 + seed)) { w.step(frame, awake = true) }
            repeat(60 * 3) { w.step(frame, awake = false) }
            assertEquals(0f, w.pace, 0.02f)
            assertEquals(LightWander.EDGE, w.depth, 0.02f)
        }
    }

    /** Tapped at any moment, the round of the stages begins on the side where the light was. */
    @Test fun fallingAsleepItDoesNotGoOver() {
        for (seed in 0..199) {
            val w = LightWander(Random(seed))
            repeat(60 * 6 + seed * 13) { w.step(frame, awake = true) }
            var angle = w.angle
            repeat(90) {
                w.step(frame, awake = false)
                assertTrue("seed $seed: over to the other side", apart(angle, w.angle) < 0.09f)
                angle = w.angle
            }
        }
    }

    private fun apart(a: Float, b: Float): Float {
        val d = EclipseLight.turns(a - b)
        return minOf(d, 1f - d) * EclipseLight.TAU
    }

    /** Fewer steps while it is slow (battery) must not change the way it goes. */
    @Test fun theStepDoesNotMatter() {
        val fine = LightWander(Random(5)); val rough = LightWander(Random(5))
        repeat(120) { fine.step(1f / 120f, true) }
        repeat(20) { rough.step(0.05f, true) }
        assertTrue(hypot(fine.x() - rough.x(), fine.y() - rough.y()) < 0.15f)
    }

    /** Connecting: it goes round clockwise without a stop, near the edge, and gathers without a jerk. */
    @Test fun whileConnectingItGoesRound() {
        for (seed in 0..40) {
            val w = LightWander(kotlin.random.Random(seed))
            w.open()
            repeat(60 * (seed % 12)) { w.step(1 / 60f, true) }
            var before = w.angle
            var speed = Float.NaN
            var gone = 0f
            repeat(60 * 12) { i ->
                w.step(1 / 60f, false, orbit = true)
                var by = w.angle - before
                before = w.angle
                if (by > 3.2f) by -= EclipseLight.TAU else if (by < -3.2f) by += EclipseLight.TAU
                if (!speed.isNaN()) assertTrue("seed $seed, $i: a jerk", kotlin.math.abs(by * 60 - speed) < 0.25f)
                speed = by * 60
                if (i > 180) {
                    gone += by
                    assertTrue("seed $seed, $i: stopped, $speed", speed > 1.7f)
                    assertTrue("seed $seed, $i: depth ${w.depth}", w.depth > 0.7f && w.depth <= LightWander.LIMIT)
                }
            }
            assertEquals(9f / LightWander.ORBIT, gone / EclipseLight.TAU, 0.12f)
        }
    }
}

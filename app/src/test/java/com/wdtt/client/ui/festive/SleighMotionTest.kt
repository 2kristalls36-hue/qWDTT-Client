package com.wdtt.client.ui.festive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Under Robolectric: the hooves are found through the figures' paths. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SleighMotionTest {
    private val dt = 1f / 60f

    /** Runs [seconds] as the app does: frame by frame while busy, asleep otherwise. */
    private fun run(m: SleighMotion, seconds: Float, travel: Boolean, lens: Float = 0f, each: () -> Unit = {}): Int {
        var frames = 0
        var left = seconds
        while (left > 0f) {
            if (m.busy || travel != m.travellingNow || m.tabUnder(lens) != m.lensTabNow) {
                m.advance(dt, travel, lens)
                left -= dt
                frames++
                each()
            } else {
                val s = minOf(left, maxOf(dt, m.secondsToNext()))
                m.advance(s, travel, lens)
                left -= s
            }
        }
        return frames
    }

    @Test fun standingOnlyTheFigureUnderTheDropletStirs() {
        val m = SleighMotion(seed = 5)
        var deerMoved = false
        var santaMoved = false
        val frames = run(m, 120f, travel = false, lens = 1f) {
            if (m.pose.joints[2].withIndex().any { (k, v) -> v != (if (k % 5 >= 3) 1f else 0f) }) deerMoved = true
            if (m.pose.joints[1].withIndex().any { (k, v) -> v != (if (k % 5 >= 3) 1f else 0f) }) santaMoved = true
        }
        val share = frames / (120f * 60f)
        println("standing, droplet on Santa: frames drawn ${(share * 100).toInt()}% of the time")
        assertEquals(0f, m.speed, 0f)
        assertEquals("all in the silhouette", 0f, m.pose.colour, 0f)
        assertTrue("Santa stirs", santaMoved)
        assertFalse("the reindeer away from the droplet keep still", deerMoved)
        assertTrue("mostly at rest: $share", share < 0.3f)
    }

    @Test fun itSetsOffASecondAfterTheConnectionStartsAndTakesOnItsColours() {
        val m = SleighMotion(seed = 2)
        run(m, 3f, travel = false)
        run(m, 0.95f, travel = true)
        assertEquals("waits a second", 0f, m.speed, 0f)
        assertTrue("the bird still sits", m.perched)
        run(m, 1.5f, travel = true)
        assertTrue("off they go: ${m.speed}", m.speed > 0f)
        assertTrue("colours coming: ${m.pose.colour}", m.pose.colour in 0.001f..0.9f)
        assertFalse("the bird took off", m.perched)
        run(m, 5f, travel = true)
        assertTrue("full speed: ${m.speed}", m.speed > 0.99f)
        assertEquals("all in colour", 1f, m.pose.colour, 0.001f)
        assertTrue("the bird is gone", m.birdAway)
        assertTrue("the trees go by", m.pose.distance > 3f)
    }

    @Test fun snowFliesFromTheHoovesWhereTheyStrike() {
        val m = SleighMotion(seed = 7)
        var atHoof = 0
        var elsewhere = 0
        val hoof = FloatArray(2)
        val legs = listOf(
            Triple(J.FETLOCK_FORE_NEAR, true, false), Triple(J.FETLOCK_FORE_FAR, true, true),
            Triple(J.FETLOCK_HIND_NEAR, false, false), Triple(J.FETLOCK_HIND_FAR, false, true),
        )
        run(m, 10f, travel = true) {
            for (k in 0 until TrainPose.MAX_DUST) {
                val f = m.pose.dustFigure[k]
                // Just made, by a reindeer: next to one of its hooves.
                if (f < 2 || m.pose.dustAge[k] != 0f) continue
                val near = legs.any { (j, fore, far) ->
                    hoofAt(SleighTrain.figures[f], m.pose.joints[f], j, fore, far, hoof)
                    Math.hypot((hoof[0] - m.pose.dustX[k]).toDouble(), (hoof[1] - m.pose.dustY[k]).toDouble()) < 0.9
                }
                if (near) atHoof++ else elsewhere++
            }
        }
        println("hoof snow: $atHoof at a hoof, $elsewhere elsewhere")
        assertTrue("snow from the hooves: $atHoof", atHoof > 20)
        assertEquals("none anywhere else", 0, elsewhere)
    }

    @Test fun aHoofOnTheSnowGoesBackWithTheGroundAndNeverSlidesForward() {
        val m = SleighMotion(seed = 9)
        run(m, 8f, travel = true)
        val hoof = FloatArray(2)
        val legs = listOf(
            Triple(J.FETLOCK_FORE_NEAR, true, false), Triple(J.FETLOCK_FORE_FAR, true, true),
            Triple(J.FETLOCK_HIND_NEAR, false, false), Triple(J.FETLOCK_HIND_FAR, false, true),
        )
        val last = FloatArray(8) { Float.NaN }
        var planted = 0
        var slid = 0
        var down = 0
        repeat(120) {
            m.advance(dt, true, 0f)
            var k = 0
            for (f in 2..3) for ((j, fore, far) in legs) {
                hoofAt(SleighTrain.figures[f], m.pose.joints[f], j, fore, far, hoof)
                // Down on the snow.
                val onSnow = hoof[1] > SleighTrain.GROUND - 0.15f
                if (onSnow && !last[k].isNaN()) {
                    planted++
                    if (hoof[0] - last[k] > 0.05f) slid++
                }
                if (onSnow) down++
                last[k] = if (onSnow) hoof[0] else Float.NaN
                k++
            }
        }
        println("hooves on the snow: $planted frames, slid forward in $slid; down share ${down / (120f * 8)}")
        assertTrue("the hooves come down: $planted", planted > 120)
        assertTrue("a planted hoof does not slide forward: $slid of $planted", slid <= planted / 20)
    }

    @Test fun aPlantedHoofKeepsUpWithTheSnowAtEverySpeed() {
        val m = SleighMotion(seed = 5)
        val hoof = FloatArray(2)
        val legs = listOf(
            Triple(J.FETLOCK_FORE_NEAR, true, false), Triple(J.FETLOCK_FORE_FAR, true, true),
            Triple(J.FETLOCK_HIND_NEAR, false, false), Triple(J.FETLOCK_HIND_FAR, false, true),
        )
        val last = FloatArray(8) { Float.NaN }
        var gone = 0f
        var slid = 0f
        // Setting off, the gallop, stopping. The snow goes by at 42 grid units a tab.
        repeat(60 * 16) { frame ->
            val before = m.pose.distance
            m.advance(dt, frame < 60 * 10, 0f)
            val snow = (m.pose.distance - before) * 42f
            var k = 0
            for (f in 2..3) for ((j, fore, far) in legs) {
                hoofAt(SleighTrain.figures[f], m.pose.joints[f], j, fore, far, hoof)
                val onSnow = m.speed > 0.05f && hoof[1] > SleighTrain.GROUND - 0.05f
                if (onSnow && !last[k].isNaN()) {
                    gone += snow
                    slid += Math.abs(last[k] - hoof[0] - snow)
                }
                last[k] = if (onSnow) hoof[0] else Float.NaN
                k++
            }
        }
        println("planted hooves slide by ${slid / gone * 100f} % of the way of the snow")
        assertTrue("hooves were down: $gone", gone > 500f)
        assertTrue("slid ${slid / gone}", slid / gone < 0.12f)
    }

    @Test fun itStopsTheColoursFadeAndTheBirdComesBack() {
        val m = SleighMotion(seed = 3)
        run(m, 12f, travel = true)
        run(m, 3f, travel = false)
        assertEquals("stopped", 0f, m.speed, 0f)
        assertEquals("a silhouette again", 0f, m.pose.colour, 0f)
        assertTrue("the bird is not back yet", m.birdAway)
        run(m, 5f, travel = false)
        assertTrue("the bird is back", m.perched)
    }

    @Test fun theReindeerWagsItsTailAtTheDroplet() {
        val m = SleighMotion(seed = 8)
        run(m, 2f, travel = false, lens = 0f)
        var wag = 0f
        run(m, 1.5f, travel = false, lens = 2f) { wag = maxOf(wag, kotlin.math.abs(m.pose.joints[2][J.TAIL * 5])) }
        println("tail wag up to $wag°")
        assertTrue("it wags: $wag", wag > 20f)
    }

    @Test fun santaTakesOutHisClockAndPutsItBack() {
        val m = SleighMotion(seed = 5)
        var out = 0
        var put = 0
        var was = false
        run(m, 300f, travel = false, lens = 1f) {
            val now = m.pose.clock > 0f
            if (now && !was) out++
            if (!now && was) put++
            was = now
        }
        println("Santa's clock: out $out times, put back $put")
        assertTrue("the clock comes out: $out", out >= 1)
        assertTrue("and goes back: $put", put >= out - 1)
    }

    @Test fun theBirdFliesUpALittleAndComesDownTurned() {
        val m = SleighMotion(seed = 5)
        var high = 0f
        val facing = mutableSetOf<Float>()
        run(m, 300f, travel = false, lens = 0f) {
            high = minOf(high, m.pose.joints[TrainPose.BIRD][J.ROOT * 5 + 2])
            facing += m.pose.birdFacing
        }
        println("bird: up to ${-high}, facing $facing")
        assertTrue("it flies up: $high", high < -2f)
        assertTrue("not high: $high", high > -3f)
        assertEquals("and turns round", setOf(1f, -1f), facing)
    }

    @Test fun aBlipOfConnectionDoesNotStartIt() {
        val m = SleighMotion(seed = 4)
        run(m, 2f, travel = false)
        run(m, 0.5f, travel = true)
        run(m, 3f, travel = false)
        assertEquals(0f, m.speed, 0f)
        assertTrue(m.perched)
    }

    @Test fun startedAgainWhileSlowingItGoesOnWithoutWaiting() {
        val m = SleighMotion(seed = 6)
        run(m, 8f, travel = true)
        run(m, 1f, travel = false)
        val slowing = m.speed
        run(m, 0.3f, travel = true)
        assertTrue("picks up again at once: $slowing -> ${m.speed}", m.speed > slowing)
    }

    /** A cord, not a stick: the hand moves first, the middle after it, the far end holds; then it hangs still again. */
    @Test fun theReinsFollowTheHandAndComeToRest() {
        val r = Reins()
        val y = FloatArray(TrainPose.REIN_NODES)
        val rest = FloatArray(TrainPose.REIN_NODES).also { Reins.hang(1f, it) }
        r.advance(dt, 0f, 0f, 1f, y)
        assertTrue("hangs as at rest", y.contentEquals(rest))
        // The hand jerked up by three units: at first the cord is still where it was (below the line to the raised hand).
        r.advance(dt, -3f, 0f, 1f, y)
        val near = y[1] - rest[1]
        val mid = y[7] - rest[7]
        assertTrue("it stays behind the hand: $near $mid", near > 1f && mid > 1f)
        assertEquals("made fast at the hand", 0f, y.first(), 0f)
        assertEquals("and at the ring", 0f, y.last(), 0f)
        var steps = 0
        var most = 0f
        while (r.swinging && steps < 600) {
            r.advance(dt, -3f, 0f, 1f, y)
            most = maxOf(most, y.maxOf { kotlin.math.abs(it) })
            steps++
        }
        println("the reins at rest after ${steps * dt} s, up to $most units off the line")
        assertTrue("it comes to rest: $steps", steps in 20..180)
        assertTrue("it does not fly about: $most", most < 6f)
        assertTrue("and hangs as before", y.contentEquals(rest))
        // Drawn in, it is nearly straight.
        repeat(180) { r.advance(dt, -3f, 0f, 0f, y) }
        assertTrue("taut: ${y[7]}", y[7] < 0.35f * rest[7])
    }

    /** On the way Santa gives slack and draws in, his hands moving; the reins go with them. */
    @Test fun santaWorksTheReinsOnTheWay() {
        val m = SleighMotion(seed = 11)
        run(m, 6f, travel = true)
        var loose = 0f
        var taut = 1f
        var up = 0f
        var down = 0f
        var deep = 0f
        var shallow = 9f
        run(m, 30f, travel = true) {
            loose = maxOf(loose, m.pose.reinSlack)
            taut = minOf(taut, m.pose.reinSlack)
            val arm = m.pose.joints[1][J.ARM * 5]
            up = minOf(up, arm)
            down = maxOf(down, arm)
            deep = maxOf(deep, m.pose.rein.max())
            shallow = minOf(shallow, m.pose.rein.max())
        }
        println("reins: slack $taut..$loose, hand $up..$down degrees, hanging $shallow..$deep")
        assertTrue("he lets them go slack: $loose", loose > 0.6f)
        assertTrue("and draws them in: $taut", taut < 0.1f)
        assertTrue("his hand goes up and down: $up $down", up < -15f && down > 4f)
        assertTrue("the reins hang and straighten: $shallow $deep", deep > 1.6f && shallow < 0.7f)
    }

    /** Alive, not a machine: the back bends, no two strides are the same, the two reindeer differ. */
    @Test fun theReindeerRunLikeLivingOnes() {
        val m = SleighMotion(seed = 11)
        run(m, 6f, travel = true)
        val tuck = Array(4) { ArrayList<Float>() }
        val rise = Array(4) { ArrayList<Float>() }
        run(m, 12f, travel = true) {
            for (f in 2..3) {
                tuck[f] += m.pose.tuck[f]
                rise[f] += m.pose.joints[f][J.ROOT * 5 + 2]
            }
        }
        for (f in 2..3) {
            assertTrue("reindeer $f rounds its back: ${tuck[f].max()}", tuck[f].max() > 0.5f)
            assertTrue("and stretches: ${tuck[f].min()}", tuck[f].min() < -0.35f)
            // The height of each leap.
            val leaps = (1 until rise[f].size - 1).filter { rise[f][it] < -0.5f && rise[f][it] <= rise[f][it - 1] && rise[f][it] < rise[f][it + 1] }.map { -rise[f][it] }
            println("reindeer $f: ${leaps.size} strides, leaps ${leaps.min()}..${leaps.max()}")
            assertTrue("strides: ${leaps.size}", leaps.size in 18..30)
            assertTrue("no two the same: $leaps", leaps.max() - leaps.min() > 0.15f)
        }
        val apart = rise[2].indices.map { kotlin.math.abs(rise[2][it] - rise[3][it]) }.average()
        assertTrue("not in step: $apart", apart > 0.2)
    }

    /** Setting off, on the way, stopping: nothing jumps from one frame to the next. */
    @Test fun nothingJumps() {
        val m = SleighMotion(seed = 11)
        var worst = 0f
        var what = ""
        val was = Array(4) { FloatArray(J.COUNT * 5) }
        val rein = FloatArray(TrainPose.REIN_NODES)
        val slow = intArrayOf(J.ROOT, J.NECK, J.DEER_HEAD, J.TAIL)
        run(m, 1f, travel = false, lens = 0f)
        for (f in 1..3) m.pose.joints[f].copyInto(was[f])
        m.pose.rein.copyInto(rein)
        repeat(60 * 26) { frame ->
            m.advance(dt, frame < 60 * 18, 0f)
            for (f in 2..3) for (j in slow) {
                val d = kotlin.math.abs(m.pose.joints[f][j * 5] - was[f][j * 5])
                if (d > worst) { worst = d; what = "joint $j of $f at ${frame * dt}" }
            }
            for (k in rein.indices) assertTrue("the reins jump at ${frame * dt}", kotlin.math.abs(m.pose.rein[k] - rein[k]) < 1f)
            for (f in 1..3) m.pose.joints[f].copyInto(was[f])
            m.pose.rein.copyInto(rein)
        }
        println("fastest turn in a frame: $worst degrees, $what")
        assertTrue("$what turned by $worst degrees in a frame", worst < 9f)
        assertEquals("standing again", 0f, m.speed, 0f)
        assertEquals(0f, m.pose.tuck[2], 0f)
        assertEquals("the neck is straight", 0f, m.pose.joints[2][J.NECK * 5], 0f)
    }
}

package com.wdtt.client.ui.festive

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * What Santa's train does, second by second (see [SleighTrain]); [pose] is where everything
 * is now.
 *
 * Standing (no connection) the train is a silhouette, in its colours only under the droplet,
 * and only the figure under the droplet comes alive now and then, quietly: the bullfinch on
 * the lantern looks round, flicks its tail, hops round, pecks, fluffs up; Santa sets his cap
 * straight, stretches, chuckles, looks back at the presents; a reindeer shifts a stiff leg,
 * flicks an ear or the tail, lowers its head; the one without the red nose wags its tail
 * at the droplet coming over it, and the lead one looks down at its own red nose, which
 * glows brighter. It blinks. In between nothing moves, and nothing needs drawing
 * ([busy], [secondsToNext]).
 *
 * When the connection starts the train sets off a second later: Santa gives the word with
 * a flick of the reins, the bullfinch flies off, the reindeer pick up speed into a gallop,
 * snow flying where their hooves strike and from under the runners, trees and the wind going
 * by; as it picks up speed every figure takes on its colours. When it stops they slow down
 * and stand, the colours fade back, and the bullfinch comes back to its place.
 */
class SleighMotion(seed: Int = 1) {
    val pose = TrainPose()

    /** Bumped for a tab whenever what it shows changes (read while drawing). */
    val frames = Array(SleighTrain.count) { mutableIntStateOf(0) }

    /** Seconds since it began. */
    var time = 0f
        private set

    private var travelling = false
    private var onFor = 0f
    private var stoppedFor = 0f
    /** This trip set off from standing: it waits, then Santa gives the word. */
    private var departing = false
    /** How far it is on its way to full speed, 0..1 (the speed is eased from it). */
    private var drive = 0f
    /** Time since Santa gave the word, or negative. */
    private var commanded = -1f
    /** The gallop's phase, in strides: the train's, and each reindeer's own (out of step). */
    private var stride = 0f
    private val strides = floatArrayOf(0f, 0f, 0f, -0.13f)
    /** How much quicker or slower than the train's stride each reindeer's is just now. */
    private val pace = floatArrayOf(1f, 1f, 1f, 1f)
    private var distance = 0f
    /** The tab under the droplet, or -1. */
    private var lensTab = -1

    private var bird = PERCHED
    private var birdT = 0f
    private var birdFacing = 1f

    // The idle stirs, one slot per actor: the bird, Santa, the reindeer, the lead reindeer
    // (each on the tab of the same number).
    private val kind = IntArray(ACTORS) { -1 }
    private val start = FloatArray(ACTORS)
    private val length = FloatArray(ACTORS)
    private val variant = IntArray(ACTORS)
    private val next = FloatArray(ACTORS)
    private val blinkAt = FloatArray(ACTORS)
    private val blinkFrom = FloatArray(ACTORS) { -10f }

    // Snow thrown up: when each particle was made, how long it lasts, its speed.
    private val dustLife = FloatArray(TrainPose.MAX_DUST)
    private val dustVx = FloatArray(TrainPose.MAX_DUST)
    private val dustVy = FloatArray(TrainPose.MAX_DUST)
    private var dustNext = 0
    private val lastU = FloatArray(8) { -1f }
    private var runnerDust = 0f
    private val hoof = FloatArray(2)

    private val last = Array(TrainPose.FIGURES) { FloatArray(J.COUNT * 5) }
    private var lastBird = FloatArray(5)
    private var lastExtra = FloatArray(7)

    private var noise = seed * 7919 + 13

    private fun rnd(): Float {
        noise = noise * 1103515245 + 12345
        return ((noise ushr 8) and 0xFFFF) / 65535f
    }

    init {
        for (a in 0 until ACTORS) {
            next[a] = 1.5f + rnd() * 3f
            blinkAt[a] = 1f + rnd() * 4f
        }
        compose()
    }

    /** 0 standing, 1 at full speed. */
    val speed: Float get() = ease(drive)

    /** Whether it was last told the connection is on. */
    val travellingNow: Boolean get() = travelling

    /** The tab it was last told the droplet is over, or -1. */
    val lensTabNow: Int get() = lensTab

    /** The bullfinch sits in its place on the trailer. */
    val perched: Boolean get() = bird == PERCHED

    /** The bullfinch has flown off and is not to be seen. */
    val birdAway: Boolean get() = bird == AWAY

    private val idle: Boolean get() = !travelling && drive == 0f && commanded < 0f

    /** Something is moving now: frames are needed. */
    val busy: Boolean
        get() = travelling || drive > 0f || commanded >= 0f || bird == LEAVING || bird == RETURNING ||
            kind.any { it >= 0 } || (0 until ACTORS).any { time - blinkFrom[it] < BLINK } ||
            pose.dustFigure.any { it >= 0 }

    /** When not [busy]: seconds until something is due to start (a stir, a blink, the bird). */
    fun secondsToNext(): Float {
        var s = Float.MAX_VALUE
        for (a in 0 until ACTORS) {
            if (!awake(a)) continue
            s = min(s, next[a] - time)
            s = min(s, blinkAt[a] - time)
        }
        if (bird == AWAY && !travelling) s = min(s, BIRD_BACK - stoppedFor)
        return max(0f, s)
    }

    /** Actor [a] may stir and blink: the train goes, or it is under the droplet. */
    private fun awake(a: Int) = !idle || a == lensTab

    /** The tab the droplet at [lens] (in tabs) is over. */
    fun tabUnder(lens: Float): Int = if (lens.isNaN()) -1 else lens.roundToInt().coerceIn(0, ACTORS - 1)

    /**
     * Moves on by [dt] seconds; [travel] is whether the connection is on (or being made),
     * [lens] where the droplet is, in tabs. Returns whether anything moved.
     */
    fun advance(dt: Float, travel: Boolean, lens: Float = Float.NaN): Boolean {
        // Long pauses (nothing was moving, or the app was away) only move the clock on.
        val wasBusy = busy
        val h = if (wasBusy) dt.coerceIn(0f, 0.05f) else dt.coerceAtLeast(0f)
        time += h
        val tab = tabUnder(lens)
        if (tab != lensTab) {
            lensTab = tab
            if (tab == 2 && kind[2] < 0 && idle) {
                // The reindeer wags its tail at the droplet coming over it.
                kind[2] = DEER_WAG
                start[2] = time
                length[2] = LENGTHS[DEER_WAG]
            } else if (tab >= 0 && kind[tab] < 0) {
                // Just come under the droplet: it stirs before long.
                next[tab] = min(next[tab], time + 0.7f + rnd() * 1.2f)
            }
        }
        if (travel != travelling) {
            travelling = travel
            if (travel) {
                onFor = 0f
                departing = drive <= 0.001f
            } else {
                stoppedFor = 0f
            }
        }
        val step = min(h, 0.05f)
        if (travelling) {
            onFor += h
            if (departing) {
                if (onFor >= DELAY && commanded < 0f && drive == 0f) {
                    commanded = 0f
                    if (bird == PERCHED || bird == RETURNING) takeOff()
                }
                if (onFor >= DELAY + PULL_AFTER) drive = min(1f, drive + step / ACCEL)
            } else {
                drive = min(1f, drive + step / ACCEL)
            }
        } else {
            drive = max(0f, drive - step / DECEL)
            if (drive == 0f) stoppedFor += h
        }
        if (commanded >= 0f) {
            commanded += step
            if (commanded > COMMAND) commanded = -1f
        }
        val sp = speed
        if (sp > 0f) {
            // Each reindeer at its own pace, wandering a little: now in step, now not.
            val base = paceOf(sp) * step
            pace[2] = 1f + 0.035f * sin(time * 0.71f)
            pace[3] = 1.045f + 0.035f * sin(time * 0.53f + 2f)
            stride += base
            for (f in 2..3) strides[f] += base * pace[f]
        }
        if (stride > 1000f) stride -= 1000f
        for (f in 2..3) if (strides[f] > 1000f) strides[f] -= 1000f
        distance += sp * CRUISE * step
        moveBird(step)
        stir()
        compose()
        dust(step)
        return mark()
    }

    // ------------------------------------------------------------------ the bullfinch

    private fun takeOff() {
        // Taking off on its way back: from where it is on the same path.
        birdT = if (bird == RETURNING) (1f - birdT / RETURN).coerceIn(0f, 1f) * LEAVE * 0.9f else 0f
        bird = LEAVING
        kind[0] = -1
    }

    private fun moveBird(h: Float) {
        when (bird) {
            LEAVING -> {
                birdT += h
                if (birdT >= LEAVE) bird = AWAY
            }
            AWAY -> if (!travelling && drive == 0f && stoppedFor >= BIRD_BACK) {
                bird = RETURNING
                birdT = 0f
            }
            RETURNING -> {
                birdT += h
                if (birdT >= RETURN) {
                    bird = PERCHED
                    birdFacing = 1f
                    next[0] = time + 2f + rnd() * 3f
                }
            }
        }
    }

    // ------------------------------------------------------------------ idle stirs

    private fun stir() {
        for (a in 0 until ACTORS) {
            if (kind[a] >= 0 && time - start[a] >= length[a]) {
                // A hop ends facing the other way.
                if (a == 0 && kind[a] == BIRD_HOP) birdFacing = -birdFacing
                kind[a] = -1
                // A longer stir is followed by a longer rest: mostly they keep still.
                next[a] = time + 5f + rnd() * 6f + length[a]
            }
            if (time >= blinkAt[a]) {
                if (awake(a)) blinkFrom[a] = time
                blinkAt[a] = time + 3f + rnd() * 4f
            }
            if (kind[a] >= 0 || time < next[a]) continue
            // Only standing, only under the droplet, and the bird only in its place.
            if (!idle || a != lensTab || (a == 0 && bird != PERCHED)) {
                next[a] = time + 1f + rnd() * 2f
                continue
            }
            val r = rnd()
            kind[a] = when (a) {
                0 -> when {
                    r < 0.25f -> BIRD_LOOK
                    r < 0.45f -> BIRD_TAIL
                    r < 0.7f -> BIRD_HOP
                    r < 0.85f -> BIRD_PECK
                    else -> BIRD_FLUFF
                }
                1 -> when {
                    r < 0.35f -> SANTA_CLOCK
                    r < 0.55f -> SANTA_STRETCH
                    r < 0.75f -> SANTA_CHUCKLE
                    else -> SANTA_LOOK
                }
                else -> when {
                    a == 3 && r < 0.35f -> DEER_NOSE
                    a == 2 && r < 0.2f -> DEER_WAG
                    r < 0.6f -> DEER_LEG
                    r < 0.75f -> DEER_EAR
                    r < 0.87f -> DEER_TAIL
                    else -> DEER_HEAD
                }
            }
            variant[a] = (rnd() * 4f).toInt().coerceIn(0, 3)
            start[a] = time
            length[a] = LENGTHS[kind[a]]
        }
    }

    // ------------------------------------------------------------------ the pose

    private fun compose() {
        val p = pose
        for (f in 0 until TrainPose.FIGURES) for (j in 0 until J.COUNT) p.set(f, j)
        val a = speed
        p.speed = a
        p.colour = ease(min(1f, drive * 1.3f))
        p.distance = distance
        p.time = time
        p.reinSlack = 1f - 0.9f * a
        p.reinFlick = 0f
        p.noseGlow = 0f
        p.clock = 0f
        p.reinsLaid = 0f
        val t = time

        // Going: the reindeer gallop, the sleighs bump along, the wind blows things back.
        if (a > 0f) {
            // Each in its own stride.
            for (f in 2..3) gallop(f, strides[f])
            p.set(3, J.SCARF, turn = -12f * a + 7f * a * sin(t * 15f), sx = 1f + 0.2f * a)
            p.set(1, J.ROOT, dy = 0.14f * a * sin(stride * 4f * PI.toFloat() + 1f))
            p.set(1, J.SANTA, turn = 3f * a)
            p.set(1, J.HAT_TIP, turn = -14f * a + 5f * a * sin(t * 13f))
            p.set(1, J.ARM, turn = -6f * a)
            p.set(0, J.ROOT, dy = 0.14f * a * sin(stride * 4f * PI.toFloat() + 2.4f))
            p.set(0, J.LANTERN, turn = 16f * a + 4f * a * sin(t * 6.3f))
        }

        // Santa gives the word: arm up, a flick of the reins; the reindeer lift their heads.
        if (commanded >= 0f) {
            val c = (commanded / COMMAND).coerceIn(0f, 1f)
            val arm = when {
                c < 0.3f -> -38f * ease(c / 0.3f)
                c < 0.45f -> -38f + 46f * ease((c - 0.3f) / 0.15f)
                else -> 8f * (1f - ease((c - 0.45f) / 0.55f))
            }
            p.add(1, J.ARM, turn = arm)
            p.add(1, J.SANTA, turn = 4f * sin(PI.toFloat() * c))
            p.add(1, J.HEAD, turn = 3f * sin(PI.toFloat() * c))
            p.reinFlick = 0.9f * sin(PI.toFloat() * c) * min(1f, c / 0.3f)
            p.reinPhase = commanded * 22f
            for (f in 2..3) {
                p.add(f, J.NECK, turn = -7f * sin(PI.toFloat() * c))
                p.add(f, J.DEER_HEAD, turn = -4f * sin(PI.toFloat() * c))
                p.add(f, J.EAR, turn = 10f * sin(PI.toFloat() * c))
            }
        }

        // Slowing down: Santa leans back and draws the reins in.
        if (!travelling && drive > 0f) {
            val pull = sin(PI.toFloat() * (1f - drive))
            p.add(1, J.SANTA, turn = -4f * pull)
            p.add(1, J.ARM, turn = -14f * pull)
        }

        // The idle stirs.
        for (actor in 0 until ACTORS) {
            val k = kind[actor]
            if (k < 0) continue
            val q = ((t - start[actor]) / length[actor]).coerceIn(0f, 1f)
            when (k) {
                BIRD_LOOK -> p.add(TrainPose.BIRD, J.BIRD_HEAD, turn = (if (variant[actor] % 2 == 0) -20f else 14f) * hold(q, 0.2f, 0.25f))
                BIRD_TAIL -> p.add(TrainPose.BIRD, J.BIRD_TAIL, turn = -28f * (bump(q, 0f, 0.35f) + bump(q, 0.4f, 0.75f)))
                BIRD_HOP -> {
                    // Up off the perch for a second, not high, with quick wing beats; it turns
                    // round at the top and comes down on the same place facing the other way.
                    val crouch = bump(q, 0f, 0.14f)
                    val air = ((q - 0.12f) / 0.74f).coerceIn(0f, 1f)
                    val lift = sin(PI.toFloat() * air)
                    p.add(TrainPose.BIRD, J.ROOT, dx = 0.35f * sin(2f * PI.toFloat() * air), dy = -2.3f * lift + 0.2f * bump(q, 0.86f, 1f))
                    p.set(TrainPose.BIRD, J.BIRD_LEGS, sy = if (air in 0.01f..0.99f) 0.35f else 1f - 0.35f * crouch)
                    if (air in 0.01f..0.99f) {
                        p.set(TrainPose.BIRD, J.BIRD_WING, turn = -35f + 48f * sin(t * 2f * PI.toFloat() * 9f))
                        p.set(TrainPose.BIRD, J.BIRD_TAIL, turn = -8f)
                    }
                }
                BIRD_PECK -> p.add(TrainPose.BIRD, J.BIRD_HEAD, turn = 35f * (bump(q, 0f, 0.4f) + bump(q, 0.45f, 0.85f)))
                BIRD_FLUFF -> {
                    val b = bell(q)
                    p.set(TrainPose.BIRD, J.ROOT, sx = 1f + 0.12f * b, sy = 1f + 0.1f * b)
                    p.add(TrainPose.BIRD, J.BIRD_WING, turn = -12f * b)
                }
                SANTA_CLOCK -> {
                    // The reins laid down on the side of the sleigh; down into the sleigh and
                    // up with a big round clock held by its side, turned to him; a look at it
                    // (five to midnight), two nods; back down with it, and the reins taken up
                    // again. The clock comes out and goes in below the side of the sleigh.
                    var key = 0
                    while (key < CLOCK_AT.size - 2 && q >= CLOCK_AT[key + 1]) key++
                    val e = ease(((q - CLOCK_AT[key]) / (CLOCK_AT[key + 1] - CLOCK_AT[key])).coerceIn(0f, 1f))
                    val arm = CLOCK_TURN[key] + (CLOCK_TURN[key + 1] - CLOCK_TURN[key]) * e
                    val reach = CLOCK_REACH[key] + (CLOCK_REACH[key + 1] - CLOCK_REACH[key]) * e
                    p.add(1, J.ARM, turn = arm)
                    // The sleeve reaches; the mitten keeps its size.
                    p.joints[1][J.ARM * 5 + 3] = reach
                    p.set(1, J.HAND, sx = 1f / reach)
                    // Let go of on the side of the sleigh, taken up there again.
                    // Hung on the side of the sleigh while the hand rests there, taken up there.
                    if (q >= 0.13f && q < 0.88f) p.reinsLaid = 1f
                    if (q in 0.245f..0.775f) {
                        p.clock = 1f
                        // Upright whatever the arm does, tipped a little to him as he reads it.
                        val read = hold(((q - 0.4f) / 0.24f).coerceIn(0f, 1f), 0.25f, 0.25f)
                        p.set(1, J.CLOCK, turn = -arm - 6f * read)
                    }
                    val look = hold(((q - 0.36f) / 0.32f).coerceIn(0f, 1f), 0.15f, 0.2f)
                    p.add(1, J.HEAD, turn = 3f * look + 4f * (bump(q, 0.5f, 0.56f) + bump(q, 0.57f, 0.63f)))
                    p.add(1, J.SANTA, turn = 2f * look)
                    p.set(1, J.SANTA_EYE, sy = 1f - 0.45f * hold(((q - 0.42f) / 0.1f).coerceIn(0f, 1f), 0.3f, 0.3f))
                }
                SANTA_STRETCH -> {
                    val b = bell(q)
                    p.add(1, J.ARM, turn = -30f * b + 3f * b * sin(q * 6f * PI.toFloat()))
                    p.add(1, J.SANTA, turn = -3f * b)
                }
                SANTA_CHUCKLE -> {
                    val b = abs(sin(q * 3f * PI.toFloat())) * bell(q)
                    p.add(1, J.SANTA, dy = -0.2f * b)
                    p.add(1, J.HEAD, turn = 5f * sin(q * 3f * PI.toFloat()) * bell(q))
                    p.set(1, J.SANTA_EYE, sy = 1f - 0.7f * hold(q, 0.15f, 0.15f))
                }
                SANTA_LOOK -> {
                    p.add(1, J.HEAD, turn = -9f * hold(q, 0.25f, 0.25f))
                    p.add(1, J.SANTA, turn = -3f * hold(q, 0.25f, 0.25f))
                }
                DEER_LEG -> {
                    // A stiff leg lifted, bent and put down again.
                    val f = actor
                    val b = bell(q)
                    when (variant[actor]) {
                        0 -> { p.add(f, J.HIND_NEAR, turn = -5f * b); p.add(f, J.HOCK_NEAR, turn = -40f * b); p.add(f, J.FETLOCK_HIND_NEAR, turn = 35f * b) }
                        1 -> { p.add(f, J.FORE_NEAR, turn = -10f * b); p.add(f, J.KNEE_NEAR, turn = 60f * b); p.add(f, J.FETLOCK_FORE_NEAR, turn = 40f * b) }
                        2 -> { p.add(f, J.HIND_FAR, turn = -5f * b); p.add(f, J.HOCK_FAR, turn = -40f * b); p.add(f, J.FETLOCK_HIND_FAR, turn = 35f * b) }
                        else -> { p.add(f, J.FORE_FAR, turn = -10f * b); p.add(f, J.KNEE_FAR, turn = 60f * b); p.add(f, J.FETLOCK_FORE_FAR, turn = 40f * b) }
                    }
                    p.add(f, J.ROOT, dy = -0.12f * b)
                }
                DEER_EAR -> p.add(actor, J.EAR, turn = -22f * (bump(q, 0f, 0.4f) + bump(q, 0.5f, 0.9f)))
                DEER_TAIL -> p.add(actor, J.TAIL, turn = -30f * bell(q))
                DEER_WAG -> {
                    // A happy wag: the tail up, flicking quickly, the rump wiggling a little.
                    val on = hold(q, 0.12f, 0.25f)
                    p.add(actor, J.TAIL, turn = (-20f - 22f * sin(q * 9f * PI.toFloat())) * on)
                    p.add(actor, J.ROOT, turn = 0.6f * sin(q * 9f * PI.toFloat()) * on)
                    p.add(actor, J.EAR, turn = 8f * on)
                }
                DEER_HEAD -> {
                    p.add(actor, J.NECK, turn = 9f * hold(q, 0.25f, 0.3f))
                    p.add(actor, J.DEER_HEAD, turn = 5f * hold(q, 0.3f, 0.3f))
                    p.add(actor, J.PUPIL, dy = 0.06f * hold(q, 0.25f, 0.3f))
                }
                DEER_NOSE -> {
                    // It looks down at its own nose, cross-eyed; the nose glows brighter and
                    // brighter; a happy little shake of the head.
                    val look = hold(q, 0.15f, 0.2f)
                    p.add(actor, J.NECK, turn = 8f * look + 4f * sin((q - 0.8f) * 10f * PI.toFloat()) * bump(q, 0.8f, 1f))
                    p.add(actor, J.DEER_HEAD, turn = 7f * look)
                    p.add(actor, J.PUPIL, dx = 0.14f * look, dy = 0.13f * look)
                    p.noseGlow = look * (0.65f + 0.35f * sin(q * 8f * PI.toFloat()))
                    if (q in 0.72f..0.8f) p.set(actor, J.EYE, sy = 0.15f)
                }
            }
        }

        // Blinks.
        blink(TrainPose.BIRD, J.BIRD_EYE, 0)
        blink(1, J.SANTA_EYE, 1)
        blink(2, J.EYE, 2)
        blink(3, J.EYE, 3)

        // The bullfinch: in its place, or on the wing.
        when (bird) {
            PERCHED -> {
                p.birdX = SleighTrain.PERCH.x
                p.birdY = SleighTrain.PERCH.y
                p.birdScale = 1f
                p.birdAlpha = 1f
                // A hop turns it round halfway.
                p.birdFacing = if (kind[0] == BIRD_HOP && (t - start[0]) / length[0] > 0.5f) -birdFacing else birdFacing
            }
            LEAVING -> {
                val q = birdT / LEAVE
                val crouch = q < 0.12f
                val f = if (crouch) 0f else ease((q - 0.12f) / 0.88f)
                flight(f, flapping = !crouch)
                if (crouch) p.set(TrainPose.BIRD, J.ROOT, sy = 1f - 0.12f * sin(q / 0.12f * PI.toFloat()))
                p.birdFacing = -1f
            }
            AWAY -> p.birdAlpha = 0f
            RETURNING -> {
                val q = birdT / RETURN
                val f = 1f - ease(min(1f, q / 0.92f))
                flight(f, flapping = q < 0.78f)
                if (q >= 0.78f) {
                    // Gliding in, then the wings folded, a little bob on landing.
                    val fold = ((q - 0.78f) / 0.17f).coerceIn(0f, 1f)
                    p.set(TrainPose.BIRD, J.BIRD_WING, turn = -45f * (1f - fold))
                    p.set(TrainPose.BIRD, J.BIRD_LEGS, sy = 0.3f + 0.7f * fold)
                    if (q > 0.92f) p.add(TrainPose.BIRD, J.ROOT, dy = 0.25f * sin((q - 0.92f) / 0.08f * PI.toFloat()))
                }
                p.birdFacing = 1f
            }
        }
    }

    /**
     * Reindeer [f] going at stride [u0], the train at [speed]: setting off (and coming to a
     * stop) it trots, the legs in diagonal pairs, and passes into the gallop as it picks up
     * speed, as a horse gallops (after Muybridge): four beats, a hind, the other hind, a fore,
     * the leading fore; then a flight with the legs gathered under the body.
     *
     * Each hoof, while it is down, goes back exactly with the snow (how far depends on the
     * train's speed and this reindeer's own pace); it comes down toe up, leaves heel first,
     * trails on a little, is folded up and carried forward, reaches out and is already going
     * back as it lands, so nothing in the leg stops dead. The legs bend to reach where their
     * fetlocks are (two-bone reach), the shoulder and the haunch sliding along with them. The
     * body rocks fore and aft, sinking onto the legs, rising in the flight, stretching as the
     * hind legs push and gathering in the air; the neck swings against it, the head steadier.
     */
    private fun gallop(f: Int, u0: Float) {
        val p = pose
        val sp = speed
        val u = frac(u0)
        val fig = SleighTrain.figures[f]
        val g = gait(sp)
        val t0 = 1f - g
        val down = duty(sp)
        // Half of how far a hoof goes back with the snow while it is down.
        val reach = GROUND_SPEED * sp * down / (2f * paceOf(sp) * pace[f])
        val amp = ease(min(1f, sp * 3.5f))
        val w = min(1f, reach / 3f)
        val beat = 4f * PI.toFloat()
        val dy = g * key(BODY_DY, u) + t0 * amp * (0.32f + 0.34f * cos(beat * (u - down / 2f)))
        val pitch = g * key(BODY_TURN, u) + t0 * amp * 0.6f * sin(beat * u)
        val stretch = 0.03f * g * key(BODY_STRETCH, u)
        val sx = 1f + stretch
        val sy = 1f - 0.8f * stretch
        val nod = t0 * amp * sin(beat * (u - 0.1f))
        p.set(f, J.ROOT, turn = pitch, dy = dy, sx = sx, sy = sy)
        p.set(f, J.NECK, turn = g * key(NECK, u) + 1.6f * nod)
        p.set(f, J.DEER_HEAD, turn = g * key(HEAD, u) - 1.2f * nod)
        p.set(f, J.EAR, turn = amp * (-16f + 9f * sin(2f * PI.toFloat() * (u + 0.18f))))
        p.set(f, J.TAIL, turn = amp * (g * key(TAIL, u) + t0 * (-14f + 5f * sin(beat * u))))
        val px = fig.pivotX[J.ROOT]
        val py = fig.pivotY[J.ROOT]
        val co = cos(pitch * DEG)
        val si = sin(pitch * DEG)
        for (leg in LEGS) {
            val hx = fig.pivotX[leg.hip]
            val hy = fig.pivotY[leg.hip]
            val kx = fig.pivotX[leg.knee]
            val ky = fig.pivotY[leg.knee]
            val fx = fig.pivotX[leg.fetlock]
            val fy = fig.pivotY[leg.fetlock]
            val rest = SleighTrain.hoofRest(leg.fore, leg.far)
            // From the fetlock to the bottom of the hoof, standing.
            val ox = rest.x - fx
            val oy = rest.y - fy
            val tips = if (leg.fore) FORE_TIP else HIND_TIP
            // Where the fetlock is to be on the screen, and how the hoof is tipped (heel up is more).
            val ph = frac(u - leg.strike(g))
            val tip: Float
            val wx: Float
            val wy: Float
            if (ph < down) {
                val t = ph / down
                tip = w * (tips.last() * (1f - ease(t / 0.25f)) + tips.first() * ease((t - 0.55f) / 0.45f))
                val c = cos(tip * DEG)
                val s = sin(tip * DEG)
                wx = rest.x + reach * (1f - 2f * t) - (c * ox - s * oy)
                wy = SleighTrain.GROUND - (s * ox + c * oy)
            } else {
                val t = (ph - down) / (1f - down)
                tip = w * along(tips, t)
                val c0 = cos(w * tips.first() * DEG)
                val s0 = sin(w * tips.first() * DEG)
                val c1 = cos(w * tips.last() * DEG)
                val s1 = sin(w * tips.last() * DEG)
                val x0 = rest.x - reach - (c0 * ox - s0 * oy)
                val y0 = SleighTrain.GROUND - (s0 * ox + c0 * oy)
                val x1 = rest.x + reach - (c1 * ox - s1 * oy)
                val y1 = SleighTrain.GROUND - (s1 * ox + c1 * oy)
                // Leaving the snow and coming down it goes back with it, as fast as it nearly did.
                val back = -2f * reach * (1f - down) / down
                val m0 = back * TRAIL_ON
                val m1 = back * (if (leg.fore) FORE_REACH_OUT else TRAIL_ON)
                val t2 = t * t
                val t3 = t2 * t
                wx = (2f * t3 - 3f * t2 + 1f) * x0 + (t3 - 2f * t2 + t) * m0 + (3f * t2 - 2f * t3) * x1 + (t3 - t2) * m1
                // Folded up quickly, let down slowly.
                val q = t.pow(if (leg.fore) 0.72f else 0.8f)
                wy = y0 + (y1 - y0) * ease(t) - (if (leg.fore) FORE_LIFT else HIND_LIFT) * (0.7f + 0.3f * g) * w * sin(PI.toFloat() * q).coerceAtLeast(0f).pow(1.25f)
            }
            // The same place in the body's own frame (it rises, sinks, tips and stretches).
            val qx = wx - px
            val qy = wy - py - dy
            val tx = px + (qx * co + qy * si) / sx
            val ty = py + (-qx * si + qy * co) / sy
            // The shoulder blade and the haunch slide along with the leg.
            val slide = (if (leg.fore) FORE_SLIDE else HIND_SLIDE) * ((wx - fx) / 4.2f).coerceIn(-1.15f, 1.15f)
            // Two-bone reach from the hip to the fetlock; the knee forward, the hock back.
            val a = hypot(kx - hx, ky - hy)
            val b = hypot(fx - kx, fy - ky)
            val dx = tx - hx - slide
            val dyy = ty - hy
            val d = softly(hypot(dx, dyy), a + b, 0.16f * w, abs(a - b) + 0.4f)
            val base = atan2(dyy, dx)
            val bend = acos(((a * a + d * d - b * b) / (2f * a * d)).coerceIn(-1f, 1f))
            val upper = if (leg.fore) base - bend else base + bend
            val lower = atan2(d * sin(base) - a * sin(upper), d * cos(base) - a * cos(upper))
            val hipTurn = wrap(upper - atan2(ky - hy, kx - hx)) / DEG
            val lowerTurn = wrap(lower - atan2(fy - ky, fx - kx)) / DEG
            p.set(f, leg.hip, turn = hipTurn, dx = slide)
            p.set(f, leg.knee, turn = lowerTurn - hipTurn)
            p.set(f, leg.fetlock, turn = tip - pitch - lowerTurn)
        }
    }

    /** The bullfinch on its way: [f] 0 in its place, 1 far off over the top left. */
    private fun flight(f: Float, flapping: Boolean) {
        val p = pose
        p.birdX = SleighTrain.PERCH.x - 30f * f
        p.birdY = SleighTrain.PERCH.y - 15f * (1f - (1f - f) * (1f - f))
        p.birdScale = 1f - 0.55f * f
        p.birdAlpha = if (f < 0.55f) 1f else (1f - (f - 0.55f) / 0.45f).coerceIn(0f, 1f)
        if (flapping) p.set(TrainPose.BIRD, J.BIRD_WING, turn = -35f + 48f * sin(time * 2f * PI.toFloat() * 9f))
        p.set(TrainPose.BIRD, J.BIRD_LEGS, sy = 0.3f)
        p.set(TrainPose.BIRD, J.BIRD_TAIL, turn = -8f)
    }

    private fun blink(figure: Int, eye: Int, actor: Int) {
        val q = (time - blinkFrom[actor]) / BLINK
        if (q !in 0f..1f) return
        val k = eye * 5 + 4
        pose.joints[figure][k] = min(pose.joints[figure][k], 1f - 0.9f * sin(PI.toFloat() * q))
    }

    // ------------------------------------------------------------------ snow thrown up

    private fun dust(h: Float) {
        val p = pose
        // The old snow drifts back, settles and fades.
        for (k in 0 until TrainPose.MAX_DUST) {
            if (p.dustFigure[k] < 0) continue
            p.dustAge[k] += h / dustLife[k]
            if (p.dustAge[k] >= 1f) {
                p.dustFigure[k] = -1
                continue
            }
            p.dustX[k] += dustVx[k] * h
            p.dustY[k] = min(SleighTrain.GROUND, p.dustY[k] + dustVy[k] * h)
            dustVx[k] *= exp(-1.8f * h)
            dustVy[k] += 3f * h
        }
        val a = speed
        if (a <= 0.02f) {
            lastU.fill(-1f)
            return
        }
        // Each hoof as it strikes the ground and as it pushes off.
        var k = 0
        val g = gait(a)
        val down = duty(a)
        for (f in 2..3) {
            for (leg in LEGS) {
                val u = frac(strides[f] - leg.strike(g))
                val was = lastU[k]
                lastU[k] = u
                k++
                if (was < 0f) continue
                val n = (a * 2.5f).roundToInt()
                if (n <= 0) continue
                if (crossed(was, u, 0f)) puff(f, leg.fetlock, leg.fore, leg.far, n, kick = false)
                if (crossed(was, u, down)) puff(f, leg.fetlock, leg.fore, leg.far, n, kick = true)
            }
        }
        // Under the runners of the two sleighs, steadily.
        runnerDust += h * 16f * a
        while (runnerDust >= 1f) {
            runnerDust -= 1f
            for (f in 0..1) spawn(f, 1.4f + rnd() * 1.2f, SleighTrain.GROUND - 0.2f, -(3f + 5f * rnd()) * (0.5f + 0.5f * a), -(0.6f + 1.4f * rnd()), 0.3f + 0.25f * rnd(), 0.4f + 0.3f * rnd())
        }
    }

    private fun puff(f: Int, fetlock: Int, fore: Boolean, far: Boolean, n: Int, kick: Boolean) {
        hoofAt(SleighTrain.figures[f], pose.joints[f], fetlock, fore, far, hoof)
        // Only a hoof that is down on the snow throws it.
        if (hoof[1] < SleighTrain.GROUND - 1.2f) return
        repeat(n) {
            val back = if (kick) 5f + 6f * rnd() else 2f + 4f * rnd()
            spawn(f, hoof[0] + (rnd() - 0.5f) * 0.8f, min(hoof[1], SleighTrain.GROUND) - 0.15f, -back, -(1f + 2f * rnd()) * (if (kick) 1.3f else 0.8f), 0.28f + 0.22f * rnd(), 0.35f + 0.3f * rnd())
        }
    }

    private fun spawn(f: Int, x: Float, y: Float, vx: Float, vy: Float, size: Float, life: Float) {
        val k = dustNext
        dustNext = (dustNext + 1) % TrainPose.MAX_DUST
        pose.dustFigure[k] = f
        pose.dustX[k] = x
        pose.dustY[k] = y
        pose.dustSize[k] = size
        pose.dustAge[k] = 0f
        dustVx[k] = vx
        dustVy[k] = vy
        dustLife[k] = life
    }

    /** Which tabs changed since the last frame; their frames are bumped. */
    private fun mark(): Boolean {
        val p = pose
        val dirty = BooleanArray(SleighTrain.count)
        for (f in 0 until SleighTrain.count) {
            val now = p.joints[f]
            val was = last[f]
            var changed = false
            var rootChanged = false
            var handChanged = false
            for (k in now.indices) if (now[k] != was[k]) {
                changed = true
                if (k < 5) rootChanged = true
                if (f == 1 && (k / 5 == J.SANTA || k / 5 == J.ARM || k / 5 == J.HAND)) handChanged = true
            }
            if (changed) {
                dirty[f] = true
                // The ropes to the neighbours hang on its root.
                if (rootChanged) {
                    if (f > 0) dirty[f - 1] = true
                    if (f < SleighTrain.count - 1) dirty[f + 1] = true
                }
                // The reins go from Santa's hand on into the first reindeer's tab: both halves
                // are drawn together, or they do not meet at the side of the tab.
                if (handChanged) dirty[2] = true
                now.copyInto(was)
            }
        }
        val b = floatArrayOf(p.birdX, p.birdY, p.birdScale, p.birdFacing, p.birdAlpha)
        val birdJoints = p.joints[TrainPose.BIRD]
        val birdChanged = !b.contentEquals(lastBird) || !birdJoints.contentEquals(last[TrainPose.BIRD])
        if (birdChanged) {
            if (bird == PERCHED) dirty[0] = true else dirty.fill(true)
            lastBird = b
            birdJoints.copyInto(last[TrainPose.BIRD])
        }
        val e = floatArrayOf(p.reinSlack, p.reinFlick, p.noseGlow, p.speed, p.colour, p.reinsLaid, p.reinPhase)
        if (!e.contentEquals(lastExtra)) {
            if (e[0] != lastExtra[0] || e[1] != lastExtra[1] || e[5] != lastExtra[5] || (e[1] != 0f && e[6] != lastExtra[6])) { dirty[1] = true; dirty[2] = true }
            if (e[2] != lastExtra[2]) dirty[3] = true
            if (e[4] != lastExtra[4]) dirty.fill(true)
            lastExtra = e
        }
        if (p.speed > 0f || p.dustFigure.any { it >= 0 }) dirty.fill(true)
        var any = false
        for (i in dirty.indices) if (dirty[i]) {
            frames[i].intValue++
            any = true
        }
        return any
    }

    private companion object {
        const val ACTORS = 4
        const val PERCHED = 0
        const val LEAVING = 1
        const val AWAY = 2
        const val RETURNING = 3

        /** From the connection starting to Santa's word, seconds. */
        const val DELAY = 1f
        /** How long his word takes; the reindeer start pulling this long into it. */
        const val COMMAND = 0.9f
        const val PULL_AFTER = 0.45f
        /** Seconds to full speed, and to a stop. */
        const val ACCEL = 3.5f
        const val DECEL = 2.6f
        /** Full speed, tab widths a second (the trees go by at this). */
        const val CRUISE = 1.7f
        /** The bullfinch's flight off and back, and how long after the stop it comes. */
        const val LEAVE = 1.6f
        const val RETURN = 2.6f
        const val BIRD_BACK = 1.4f
        const val BLINK = 0.16f

        /**
         * The gait: when in a stride each hoof strikes the snow, in the trot (the legs in
         * diagonal pairs) and in the gallop (four beats: a hind, the other hind, a fore, the
         * leading fore).
         */
        private class Leg(val hip: Int, val knee: Int, val fetlock: Int, val fore: Boolean, val far: Boolean, val trot: Float, val gallop: Float) {
            /** When it strikes, [g] of the way from the trot to the gallop. */
            fun strike(g: Float) = trot + (gallop - trot) * g
        }
        private val LEGS = listOf(
            Leg(J.HIND_NEAR, J.HOCK_NEAR, J.FETLOCK_HIND_NEAR, fore = false, far = false, trot = 0f, gallop = 0f),
            Leg(J.HIND_FAR, J.HOCK_FAR, J.FETLOCK_HIND_FAR, fore = false, far = true, trot = 0.5f, gallop = 0.11f),
            Leg(J.FORE_NEAR, J.KNEE_NEAR, J.FETLOCK_FORE_NEAR, fore = true, far = false, trot = 0.5f, gallop = 0.33f),
            Leg(J.FORE_FAR, J.KNEE_FAR, J.FETLOCK_FORE_FAR, fore = true, far = true, trot = 0f, gallop = 0.46f),
        )

        /** Strides a second at speed [sp]. */
        fun paceOf(sp: Float) = 1.25f + 1.05f * sp
        /** What share of a stride a hoof is down at speed [sp]: the faster, the less. */
        fun duty(sp: Float) = 0.25f + 0.37f * exp(-3.2f * sp)
        /** 0 trotting, 1 galloping. */
        fun gait(sp: Float) = ease((sp - 0.2f) / 0.45f)

        /** The snow going by at full speed, grid units a second (a tab is about 42 of them). */
        const val GROUND_SPEED = CRUISE * 42f
        /** How high the fetlock is lifted, how far the shoulder and the haunch slide (grid units). */
        const val FORE_LIFT = 3.9f
        const val HIND_LIFT = 3f
        const val FORE_SLIDE = 1.25f
        const val HIND_SLIDE = 0.9f
        /** How much of the snow's speed a hoof keeps as it leaves it and has as it lands. */
        const val TRAIL_ON = 0.62f
        const val FORE_REACH_OUT = 0.75f
        /** How the hoof is tipped from leaving the snow to landing, degrees: heel up, folded back, toe up. */
        val FORE_TIP = floatArrayOf(46f, 96f, 112f, 64f, 8f, -16f)
        val HIND_TIP = floatArrayOf(44f, 84f, 72f, 30f, 0f, -14f)
        /**
         * The body over a stride of the gallop, keyed at its eighths from the first hind
         * strike: its sinking (down is more: it sinks as the legs take it and rises in the
         * flight), its tip (nose down is more: up over the hind legs, down over the forelegs),
         * its stretch, the neck swinging against it, the head steadier, the tail.
         */
        val BODY_DY = floatArrayOf(0f, 0.5f, 0.75f, 0.6f, 0.35f, 0.2f, -0.45f, -0.8f)
        val BODY_TURN = floatArrayOf(-4.2f, -4.6f, -2.4f, 1.2f, 3.6f, 3.8f, 1.6f, -1.8f)
        val BODY_STRETCH = floatArrayOf(-0.2f, 0.6f, 1f, 0.8f, 0.3f, -0.4f, -1f, -0.9f)
        val NECK = floatArrayOf(-1f, -4.5f, -5f, -1f, 4.5f, 7f, 5f, 2f)
        val HEAD = floatArrayOf(2.5f, 5f, 4f, 0f, -4f, -6f, -4f, 0f)
        val TAIL = floatArrayOf(-26f, -18f, -14f, -20f, -30f, -38f, -40f, -34f)
        const val DEG = (PI / 180.0).toFloat()

        fun wrap(r: Float): Float {
            var x = r
            while (x > PI.toFloat()) x -= 2f * PI.toFloat()
            while (x < -PI.toFloat()) x += 2f * PI.toFloat()
            return x
        }

        const val BIRD_LOOK = 0
        const val BIRD_TAIL = 1
        const val BIRD_HOP = 2
        const val BIRD_PECK = 3
        const val BIRD_FLUFF = 4
        const val SANTA_CLOCK = 5
        /**
         * Santa's clock, keyed: when (share of the stir), the arm's turn and how far the
         * sleeve reaches; the hand stops at each key. Over the side of the sleigh, down onto
         * it (the reins hung there), a moment, down into the sleigh, up with the clock, held,
         * down again, onto the side (the reins taken up), a moment, back.
         */
        val CLOCK_AT = floatArrayOf(0f, 0.07f, 0.12f, 0.15f, 0.25f, 0.4f, 0.64f, 0.78f, 0.86f, 0.9f, 1f)
        val CLOCK_TURN = floatArrayOf(0f, 9f, 15f, 15f, 52f, -45f, -45f, 52f, 15f, 15f, 0f)
        val CLOCK_REACH = floatArrayOf(1f, 1.12f, 1.23f, 1.23f, 1.48f, 1.14f, 1.14f, 1.48f, 1.23f, 1.23f, 1f)
        const val SANTA_STRETCH = 6
        const val SANTA_CHUCKLE = 7
        const val SANTA_LOOK = 8
        const val DEER_LEG = 9
        const val DEER_EAR = 10
        const val DEER_TAIL = 11
        const val DEER_HEAD = 12
        const val DEER_NOSE = 13
        const val DEER_WAG = 14
        val LENGTHS = floatArrayOf(1.6f, 0.8f, 1f, 0.9f, 0.9f, 5f, 1.3f, 1.1f, 1.8f, 1.1f, 0.6f, 0.6f, 1.6f, 2.8f, 1.5f)

        fun frac(x: Float) = x - floor(x)

        /** Whether going from [was] to [now] (stride fractions, forwards) passed [at]. */
        fun crossed(was: Float, now: Float, at: Float): Boolean =
            if (now >= was) at > was && at <= now else at > was || at <= now

        /** A smooth closed curve through [k] (equally spaced over a stride) at [u]. */
        fun key(k: FloatArray, u: Float): Float {
            val n = k.size
            val x = frac(u) * n
            val i = floor(x).toInt()
            val t = x - i
            val p0 = k[(i - 1 + n) % n]
            val p1 = k[i % n]
            val p2 = k[(i + 1) % n]
            val p3 = k[(i + 2) % n]
            return 0.5f * (2f * p1 + (-p0 + p2) * t + (2f * p0 - 5f * p1 + 4f * p2 - p3) * t * t + (-p0 + 3f * p1 - 3f * p2 + p3) * t * t * t)
        }

        /** A smooth curve through [k] (equally spaced from 0 to 1) at [t]. */
        fun along(k: FloatArray, t: Float): Float {
            val n = k.size - 1
            val x = t.coerceIn(0f, 1f) * n
            val i = min(n - 1, x.toInt())
            val s = x - i
            val p1 = k[i]
            val p2 = k[i + 1]
            val p0 = if (i > 0) k[i - 1] else 2f * p1 - p2
            val p3 = if (i + 2 <= n) k[i + 2] else 2f * p2 - p1
            return 0.5f * (2f * p1 + (-p0 + p2) * s + (2f * p0 - 5f * p1 + 4f * p2 - p3) * s * s + (-p0 + 3f * p1 - 3f * p2 + p3) * s * s * s)
        }

        /**
         * How long a leg [full] long is made to reach [d]: never quite straight, coming to
         * it over the last [soft] (a knee that snaps straight is seen as a jerk).
         */
        fun softly(d: Float, full: Float, soft: Float, least: Float): Float {
            if (soft < 1e-3f) return d.coerceIn(least, full - 0.001f)
            val from = full - soft
            return max(least, if (d < from) d else from + soft * (1f - exp(-(d - from) / soft)))
        }

        fun ease(x: Float): Float {
            val c = x.coerceIn(0f, 1f)
            return c * c * (3f - 2f * c)
        }

        /** 0 → 1 → 0 over the whole stir, smoothly. */
        fun bell(q: Float): Float {
            val s = sin(PI.toFloat() * q.coerceIn(0f, 1f))
            return s * s
        }

        /** Up over [rise], held, down over the last [fall]. */
        fun hold(q: Float, rise: Float, fall: Float): Float = when {
            q < rise -> ease(q / rise)
            q > 1f - fall -> ease((1f - q) / fall)
            else -> 1f
        }

        /** A bell from [a] to [b], 0 elsewhere. */
        fun bump(q: Float, a: Float, b: Float): Float = if (q <= a || q >= b) 0f else bell((q - a) / (b - a))
    }
}

/**
 * Santa's train for the tab bar, moving on with the frames while anything moves and asleep
 * otherwise (until a stir is due, the connection changes or the droplet goes to another
 * tab); [lens] is where the droplet is, in tabs. With animations off it stands.
 */
@Composable
fun rememberSleighMotion(festive: FestiveState, lens: () -> Float): SleighMotion {
    val motion = remember { SleighMotion() }
    val moving = festive.moving
    val travel = festive.travelling
    LaunchedEffect(motion, moving) {
        if (!moving) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) {
            if (motion.busy || travel() != motion.travellingNow || motion.tabUnder(lens()) != motion.lensTabNow) {
                val now = withFrameNanos { it }
                // About 60 frames a second at most: on a 120 Hz screen every other one.
                if (now - last < MIN_FRAME_NS) continue
                motion.advance((now - last) / 1e9f, travel(), lens())
                last = now
            } else {
                // Nothing moves: sleep until something is due, the connection changes or the
                // droplet goes to another tab.
                val wait = (motion.secondsToNext() * 1000f).toLong().coerceAtLeast(16L)
                val before = System.nanoTime()
                withTimeoutOrNull(wait) {
                    snapshotFlow { travel() to motion.tabUnder(lens()) }
                        .first { it != (motion.travellingNow to motion.lensTabNow) }
                }
                motion.advance((System.nanoTime() - before) / 1e9f, travel(), lens())
                last = withFrameNanos { it }
            }
        }
    }
    return motion
}

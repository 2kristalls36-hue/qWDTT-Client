package com.wdtt.client.ui.home

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * The source of light behind the connect button (the owner's idea, 1.6.0). It moves about as if
 * it were alive and never comes out from behind the disc; what is seen of it is the light past
 * the edge. Near the edge that is a bright crescent, in the middle — a faint even rim, and when
 * it goes right across, the light goes out on one side and comes up on another.
 *
 * Whenever the screen opens it sets out from the middle, each time another way. It runs along
 * the edge, strolls, drifts, stands, turns back, crosses over and hides, and does not always go
 * all the way: at times it turns round half way — in no order one could learn. Only what it would like to do is chosen by chance; its speed and its
 * depth follow on springs, so it gathers and brakes and never jerks.
 *
 * While connecting it goes round behind the disc, clockwise, without a stop («Орбита», the owner's
 * choice): from where it was and at the speed it had, so the wait runs on into the work.
 */
internal class LightWander(private val random: Random = chance) {
    /**
     * Along the edge at [slow] to [fast] radians a second, for [short] to [long] seconds, at
     * [near] to [far] of the radius; [grip] — how briskly it gets to that speed.
     */
    enum class Mood(
        val slow: Float, val fast: Float, val short: Float, val long: Float,
        val near: Float, val far: Float, val grip: Float, val weight: Int,
    ) {
        Rest(0f, 0f, 1.4f, 3.2f, 0.72f, EDGE, 1.8f, 3),
        Drift(0.09f, 0.22f, 3.2f, 6.4f, 0.62f, EDGE, 1.3f, 4),
        Stroll(0.35f, 0.65f, 2.8f, 5.6f, 0.72f, EDGE, 1.6f, 5),
        Dash(1.3f, 2.1f, 1.4f, 2.8f, 0.82f, EDGE, 3f, 4),
        /** Right across, to the other side. */
        Cross(0f, 0.4f, 3f, 4.6f, 0.76f, EDGE, 1.3f, 4),
        /** Into the middle, where next to nothing is seen of it. */
        Hide(0f, 0.25f, 2.6f, 4.4f, 0f, 0.12f, 1.3f, 2),
    }

    /** Radians, clockwise from three o'clock; [along] — radians a second. */
    private var turn = EclipseLight.START
    private var along = 0f
    private var alongPull = 0f
    private var alongGoal = 0f
    private var side = 1f
    /** From the middle, in radii; below zero — on the other side of it. [across] — radii a second. */
    private var reach = 0f
    private var across = 0f
    private var reachGoal = 0f
    private var left = SET_OUT
    /** The way under way ends half way: the next one leads away from where it was heading. */
    private var turnsBack = false
    /** Going round, it comes a little nearer to the edge and back. */
    private var swell = 0f

    var mood = Mood.Hide
        private set

    /** Where the source is seen from the middle, radians, and how far from it, 0..1 of the radius. */
    val angle: Float get() = if (reach < 0f) turn + PI.toFloat() else turn
    val depth: Float get() = abs(reach)

    /** How fast it moves, radii a second: the slower, the fewer steps a second it needs. */
    val pace: Float get() = abs(along) * depth + abs(across)

    /** The screen opens: from the middle, and from there anywhere. */
    fun open() {
        turn = random.nextFloat() * EclipseLight.TAU
        along = 0f; alongPull = 0f; alongGoal = 0f
        reach = 0f; across = 0f; reachGoal = 0f
        left = SET_OUT
        turnsBack = false
        mood = Mood.Hide
    }

    /**
     * [dt] seconds on; not [awake] — it brakes near the edge and waits: the light has other work;
     * [orbit] — it goes round.
     */
    fun step(dt: Float, awake: Boolean, orbit: Boolean = false) {
        // Coming back after a long while it goes on from where it was.
        var rest = min(dt, 0.1f)
        if (awake) {
            left -= rest
            if (left <= 0f) next()
        } else {
            mood = Mood.Rest
            alongGoal = if (orbit) EclipseLight.TAU / ORBIT else 0f
            swell = if (orbit) (swell + rest * 1.7f) % EclipseLight.TAU else 0f
            reachGoal = (EDGE + 0.05f * sin(swell)) * (if (reach < 0f) -1f else 1f)
            left = 0.4f
        }
        val grip = if (awake) mood.grip else if (orbit) 3f else 9f
        val sway = if (awake) SWAY else 2f * SWAY
        while (rest > 0f) {
            val d = min(rest, 1f / 120f)
            alongPull += ((alongGoal - along) * grip * grip - 2f * grip * alongPull) * d
            along += alongPull * d
            turn += along * d
            across += ((reachGoal - reach) * sway * sway - 2f * sway * across) * d
            val was = reach
            reach += across * d
            // Going to its place while the stages begin where it is: not over to the other side.
            if (!awake && was * reach < 0f) { reach = was; across = 0f }
            // The spring may carry it a little past; out from behind the disc it never comes.
            if (abs(reach) > LIMIT) { reach = reach.coerceIn(-LIMIT, LIMIT); across = 0f }
            rest -= d
        }
        if (turn > EclipseLight.TAU) turn -= EclipseLight.TAU
        if (turn < -EclipseLight.TAU) turn += EclipseLight.TAU
    }

    private fun next() {
        val was = mood
        // Not the same twice in a row: a dash is followed by braking, a stand by a move.
        val others = Mood.entries.filter { it != was }
        var ticket = random.nextInt(others.sumOf { it.weight })
        mood = others.first { ticket -= it.weight; ticket < 0 }
        if (random.nextFloat() < 0.45f) side = -side
        alongGoal = side * between(mood.slow, mood.fast)
        left = between(mood.short, mood.long)
        val here = if (reach < 0f) -1f else 1f
        val to = when {
            mood == Mood.Cross -> -here
            // Out of the middle it comes anywhere; having turned round, mostly on the other side.
            was == Mood.Hide -> if (random.nextBoolean()) here else -here
            turnsBack -> if (random.nextFloat() < 0.6f) -here else here
            else -> here
        }
        // Every third way or so ends early: the crescent only begins to show, or to go out.
        turnsBack = mood != Mood.Hide && mood != Mood.Rest && random.nextFloat() < 0.35f
        if (turnsBack) left = between(1.2f, 2.2f)
        reachGoal = when {
            !turnsBack -> to * between(mood.near, mood.far)
            // Meant to cross, but thought better of it before the middle.
            mood == Mood.Cross && random.nextBoolean() -> here * between(0.15f, 0.35f)
            else -> to * between(0.3f, 0.55f)
        }
    }

    private fun between(a: Float, b: Float) = a + (b - a) * random.nextFloat()

    companion object {
        /** As near to the edge as it goes by itself, and the farthest its swing may carry it. */
        const val EDGE = 0.86f
        const val LIMIT = 0.92f
        /** Seconds in the middle before it sets out: the screen has come up by then. */
        private const val SET_OUT = 0.3f
        /** How briskly it moves to and from the middle: right across takes about three seconds. */
        private const val SWAY = 1.35f
        /** Seconds for the way round while connecting. */
        const val ORBIT = 3.2f

        /** Tests and pictures put their own here, so the light goes the same way every time. */
        var chance: Random = Random.Default
    }
}

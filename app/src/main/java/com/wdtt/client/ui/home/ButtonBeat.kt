package com.wdtt.client.ui.home

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import com.wdtt.client.ui.motion.AppHaptics
import com.wdtt.client.ui.motion.Haptic
import com.wdtt.client.ui.motion.Motor
import com.wdtt.client.ui.motion.beatTimes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * The size of the connect button goes with its vibration (1.6.0, the owner's wish): each beat
 * of the pulse while connecting swells it a little, connected it grows with the rise and locks
 * on the two clicks, disconnected it goes down by the steps. The moments are those of the
 * vibration on this very motor ([beatTimes]), by the real clock: the system's animation speed
 * does not change the vibration either. Between the beats the button stands still.
 */
class ButtonBeat(private val scope: CoroutineScope) {
    /** Read while drawing. */
    var scale by mutableFloatStateOf(1f)
        private set
    private var job: Job? = null

    /** Vibrates and moves together. A beat always comes to rest by itself, also when what it was about is over. */
    fun play(haptics: AppHaptics, kind: Haptic, move: Boolean) {
        haptics.perform(kind)
        job?.cancel()
        if (!move) { scale = 1f; return }
        val way = way(kind, haptics.motor, haptics.slowRise)
        val from = scale
        job = scope.launch {
            var start = 0L
            while (true) {
                val ms = withFrameNanos { t -> if (start == 0L) start = t; (t - start) / 1_000_000f }
                scale = at(way, ms, from)
                if (ms >= way.last().first + REST_MS) break
            }
        }
    }

    companion object {
        const val REST_MS = 340
        /** How long after a beat begins it shows in full: less than this is not seen as a move. */
        private const val SHOW_MS = 40

        /** The size at [ms]: from [from] through [way] and back to 1. */
        fun at(way: List<Pair<Int, Float>>, ms: Float, from: Float = 1f): Float {
            var t0 = 0
            var v0 = from
            for ((t1, v1) in way + (way.last().first + REST_MS to 1f)) {
                if (ms < t1) return v0 + (v1 - v0) * FastOutSlowInEasing.transform(((ms - t0) / (t1 - t0)).coerceIn(0f, 1f))
                t0 = t1
                v0 = v1
            }
            return 1f
        }

        /** Where the button is at which moment (ms), from the first beat to the last. */
        fun way(kind: Haptic, motor: Motor, slowRise: Boolean = true): List<Pair<Int, Float>> {
            val beats = beatTimes(kind, motor, slowRise)
            return when (kind) {
                Haptic.Pulse -> buildList {
                    beats.forEachIndexed { i, b ->
                        if (i > 0) add(b.at to 1.008f)
                        add(b.at + SHOW_MS to 1f + 0.07f * b.scale)
                    }
                }
                Haptic.Connected -> {
                    val (rise, first, second) = beats
                    listOf(rise.at + rise.ms to 1.05f, first.at + SHOW_MS to 1.03f, second.at + SHOW_MS to 1.065f)
                }
                Haptic.Disconnected -> buildList {
                    beats.forEachIndexed { i, b ->
                        // Stands on the step until the next one.
                        if (i > 0) add(b.at to 1f - 0.02f * i)
                        add(b.at + SHOW_MS to 1f - 0.02f * (i + 1))
                    }
                }
                else -> listOf(0 to 1f)
            }
        }
    }
}

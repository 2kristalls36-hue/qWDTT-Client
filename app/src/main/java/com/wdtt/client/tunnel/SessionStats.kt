package com.wdtt.client

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToLong

internal data class Sample(val time: Long, val downMb: Double, val upMb: Double, val pingMs: Long)
internal data class Snapshot(val samples: List<Sample> = emptyList(), val breaks: Int = 0, val breakMs: Long = 0)

internal class SessionStats {
    private val thinned = ArrayDeque<Sample>()
    private val recent = ArrayDeque<Sample>()
    private val state = MutableStateFlow(Snapshot())
    val snapshot = state.asStateFlow()
    private var left: Long? = null

    @Synchronized fun reset() {
        thinned.clear()
        recent.clear()
        left = null
        state.value = Snapshot()
    }

    @Synchronized fun record(sample: Sample) {
        recent.addLast(sample)
        val freshFrom = sample.time - RECENT_MS
        while (recent.isNotEmpty() && recent.first().time < freshFrom) thin(recent.removeFirst())
        val cutoff = sample.time - HISTORY_MS
        while (thinned.isNotEmpty() && thinned.first().time < cutoff) thinned.removeFirst()
        val samples = ArrayList<Sample>(thinned.size + recent.size)
        samples.addAll(thinned)
        samples.addAll(recent)
        state.value = state.value.copy(samples = java.util.Collections.unmodifiableList(samples))
    }

    private fun thin(sample: Sample) {
        val last = thinned.lastOrNull()
        if (last != null && last.time / SLOT_MS == sample.time / SLOT_MS) {
            thinned.removeLast()
            thinned.addLast(sample.copy(pingMs = maxOf(0L, maxOf(last.pingMs, sample.pingMs))))
        } else {
            thinned.addLast(sample.copy(pingMs = maxOf(0L, sample.pingMs)))
        }
    }

    @Synchronized fun connected(on: Boolean, now: Long) {
        if (!on) {
            if (left == null) left = now
            return
        }
        val start = left ?: return
        left = null
        val old = state.value
        state.value = old.copy(breaks = old.breaks + 1, breakMs = old.breakMs + (now - start))
    }

    private companion object {
        const val HISTORY_MS = 10_800_000L
        const val RECENT_MS = 360_000L
        const val SLOT_MS = 10_000L
    }
}

// Weight the oldest overlapping interval by its fraction inside the window.
internal fun speed(samples: List<Sample>, index: Int, counter: (Sample) -> Double): Double {
    val end = samples[index].time
    var elapsed = 0L
    var total = 0.0
    for (i in index downTo 1) {
        val a = samples[i - 1]
        val b = samples[i]
        val delta = counter(b) - counter(a)
        if (delta < 0 || b.time <= end - 10_000) break
        val dt = b.time - a.time
        if (dt <= 0) continue
        val overlap = b.time - maxOf(a.time, end - 10_000)
        total += delta * overlap / dt
        elapsed += overlap
    }
    return if (elapsed == 0L) 0.0 else total * 1000 / elapsed
}

internal data class PingRange(val min: Long, val avg: Long, val max: Long)
internal fun pingRange(samples: List<Sample>): PingRange? {
    val values = samples.map { it.pingMs }.filter { it > 0 }
    if (values.isEmpty()) return null
    return PingRange(values.minOrNull()!!, values.average().roundToLong(), values.maxOrNull()!!)
}

/**
 * A session counter over the engine's own counter, which starts from zero again whenever the
 * engine process restarts (network change, recovery). The value keeps growing across restarts.
 */
internal class SessionCounter {
    private var base = 0.0
    private var last = 0.0
    private var restarted = false

    /** The engine process was started again: its next value counts from zero. */
    @Synchronized fun engineRestarted() { restarted = true }

    /** The session value for the engine's [raw] value. A drop also means a restart. */
    @Synchronized fun add(raw: Double): Double {
        if (restarted || raw < last) base += last
        restarted = false
        last = raw
        return base + raw
    }

    @Synchronized fun reset() { base = 0.0; last = 0.0; restarted = false }
}

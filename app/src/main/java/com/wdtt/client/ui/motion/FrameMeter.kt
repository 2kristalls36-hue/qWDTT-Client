package com.wdtt.client.ui.motion

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import com.wdtt.client.BuildConfig
import com.wdtt.client.lite.RawLog
import kotlinx.coroutines.flow.collectLatest
import java.util.Locale

/**
 * Test builds only: after each scroll of [state], the journal gets how smooth it was (frames,
 * frames per second, frames missed, the longest one), so a phone that feels slow can be
 * measured, not guessed. [name] — the screen. Nothing in published builds.
 */
@Composable
fun FrameMeter(state: ScrollableState, name: String) {
    if (!BuildConfig.BETA) return
    val view = androidx.compose.ui.platform.LocalView.current
    LaunchedEffect(state) {
        snapshotFlow { state.isScrollInProgress }.collectLatest { scrolling ->
            if (!scrolling) return@collectLatest
            val gaps = LongArray(4096)
            var n = 0
            var first = 0L
            var last = 0L
            try {
                while (true) withFrameNanos { now ->
                    if (last != 0L && n < gaps.size) gaps[n++] = now - last else if (last == 0L) first = now
                    last = now
                }
            } finally {
                val hz = view.display?.refreshRate ?: 0f
                FrameStats.of(gaps.copyOf(n), last - first, hz)?.let { RawLog.add("[Кадры] $name: ${it.line()}") }
            }
        }
    }
}

/** How smooth a run of frames was: [gaps] between them, ns, over [spanNs]. */
internal data class FrameStats(val frames: Int, val seconds: Float, val hz: Int, val fps: Int, val missed: Int, val worstMs: Int) {
    fun line(): String = String.format(
        Locale.US, "%.1f с, %d к/с при %d Гц, пропущено кадров %d, самый долгий %d мс",
        seconds, fps, hz, missed, worstMs,
    )

    companion object {
        /**
         * [screenHz] — the screen's refresh rate; 0 if not known, then the most common gap
         * (the median) is taken for its period. Null for a scroll too short to tell anything.
         */
        fun of(gaps: LongArray, spanNs: Long, screenHz: Float = 0f): FrameStats? {
            if (gaps.size < 10 || spanNs <= 0) return null
            val period = if (screenHz >= 20f) (1e9 / screenHz).toLong()
                else gaps.sorted()[gaps.size / 2].coerceAtLeast(1L)
            // A gap of k periods is k - 1 frames the screen showed twice.
            val missed = gaps.sumOf { g -> ((g + period / 2) / period - 1).coerceAtLeast(0L) }.toInt()
            return FrameStats(
                frames = gaps.size,
                seconds = spanNs / 1e9f,
                hz = Math.round(1e9 / period).toInt(),
                fps = (gaps.size * 1e9 / spanNs).toInt(),
                missed = missed,
                worstMs = ((gaps.maxOrNull() ?: 0L) / 1_000_000L).toInt(),
            )
        }
    }
}

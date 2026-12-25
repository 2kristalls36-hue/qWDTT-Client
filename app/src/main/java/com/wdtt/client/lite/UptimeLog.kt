package com.wdtt.client.lite

import android.content.Context
import com.wdtt.client.TunnelManager
import java.io.File
import java.util.concurrent.Executors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** What the connection was doing: the colours of the time card. */
enum class Uptime(internal val code: Char) {
    /** Not switched on. */
    Off('x'),
    Works('u'),
    /** Works over the mobile network while it lets only the whitelisted services through. */
    Lists('w'),
    /** Switched on and does not work: connecting, recovering, no network. */
    Down('d'),
    /** Paused on a trusted Wi‑Fi network. */
    Paused('p');

    companion object {
        /** The state from the facts of the tunnel. */
        fun of(running: Boolean, connecting: Boolean, reconnecting: Boolean, paused: Boolean, workers: Int, lists: Boolean) = when {
            !running && !connecting && !reconnecting -> Off
            paused -> Paused
            !running || connecting || reconnecting || workers == 0 -> Down
            lists -> Lists
            else -> Works
        }
    }
}

/** From [time] (wall clock) on the connection was in [state]. */
data class UptimeMark(val time: Long, val state: Uptime)

/** The marks as pure data: reading, adding, pruning. */
internal object UptimeMarks {
    /** 30 days are shown; one more, so that the first of them is whole. */
    const val KEEP_MS = 31 * 24 * 60 * 60_000L

    fun add(marks: List<UptimeMark>, state: Uptime, at: Long): List<UptimeMark> {
        // The clock was set back: what is written ahead of it did not happen yet.
        val kept = if (marks.isNotEmpty() && marks.last().time > at) marks.filter { it.time < at } else marks
        val last = kept.lastOrNull()?.state ?: Uptime.Off
        return if (last == state) kept else kept + UptimeMark(at, state)
    }

    /** Without the marks older than [KEEP_MS]; the state that went on into them is kept. */
    fun prune(marks: List<UptimeMark>, now: Long): List<UptimeMark> {
        val from = now - KEEP_MS
        val first = marks.indexOfLast { it.time <= from }
        if (first < 0) return marks
        val rest = marks.drop(first + 1)
        return if (marks[first].state == Uptime.Off) rest else listOf(UptimeMark(from, marks[first].state)) + rest
    }

    fun line(mark: UptimeMark) = "${mark.time} ${mark.state.code}\n"

    /** Lines that cannot be read are passed over: a file cut short loses one mark, not the history. */
    fun read(text: String): List<UptimeMark> {
        var out = emptyList<UptimeMark>()
        val list = ArrayList<UptimeMark>()
        for (line in text.lineSequence()) {
            val parts = line.trim().split(' ')
            if (parts.size != 2 || parts[1].length != 1) continue
            val time = parts[0].toLongOrNull() ?: continue
            val state = Uptime.entries.find { it.code == parts[1][0] } ?: continue
            if (list.isNotEmpty() && list.last().time > time) continue
            list += UptimeMark(time, state)
        }
        out = list
        return out
    }
}

/**
 * The history of the connection for 30 days, on this device only: a line for every change of
 * state. The tunnel service writes it; the time card shows it.
 */
object UptimeLog {
    private const val FILE = "uptime.log"
    /** The last moment the open state is known to have lasted to: the app may be killed at any time. */
    private const val ALIVE = "uptime.now"
    private const val ALIVE_MS = 60_000L
    /** How often the whitelists are looked for on the mobile network while the tunnel is on. */
    internal const val LISTS_MS = 15 * 60_000L
    /** A network just come up is given this long before the check. */
    private const val LISTS_SETTLE_MS = 3_000L
    /** No live streams for less than this is not a fault: the engine reports them every few seconds. */
    private const val IDLE_MS = 5_000L

    private val io = Executors.newSingleThreadExecutor { Thread(it, "uptime").apply { isDaemon = true } }.asCoroutineDispatcher()
    private val state = MutableStateFlow<List<UptimeMark>>(emptyList())
    val marks: StateFlow<List<UptimeMark>> = state
    private var loaded = false
    private var follower: Job? = null

    /** Reads the history once; blocking. */
    @Synchronized
    fun load(context: Context, now: Long = System.currentTimeMillis()) {
        if (loaded) return
        loaded = true
        runCatching {
            val file = File(context.filesDir, FILE)
            if (!file.exists()) return
            var marks = UptimeMarks.read(file.readText())
            val last = marks.lastOrNull()
            // The app was killed with the connection on: it lasted to the last sign of life.
            if (last != null && last.state != Uptime.Off) {
                val alive = runCatching { File(context.filesDir, ALIVE).readText().trim().toLong() }.getOrNull() ?: last.time
                marks = marks + UptimeMark(alive.coerceIn(last.time, maxOf(last.time, now)), Uptime.Off)
            }
            marks = UptimeMarks.prune(marks, now)
            state.value = marks
            write(context, marks)
        }
    }

    @Synchronized
    internal fun mark(context: Context, to: Uptime, at: Long = System.currentTimeMillis()) {
        load(context, at)
        val before = state.value
        val after = UptimeMarks.add(before, to, at)
        if (after == before) return
        runCatching {
            if (after.size == before.size + 1) {
                File(context.filesDir, ALIVE).writeText(at.toString())
                File(context.filesDir, FILE).appendText(UptimeMarks.line(after.last()))
                state.value = after
            } else {
                state.value = after
                write(context, after)
            }
        }
    }

    private fun write(context: Context, marks: List<UptimeMark>) {
        val next = File(context.filesDir, "$FILE.new")
        next.writeText(marks.joinToString("") { UptimeMarks.line(it) })
        next.renameTo(File(context.filesDir, FILE))
    }

    @Synchronized
    private fun alive(context: Context) {
        if ((state.value.lastOrNull()?.state ?: Uptime.Off) == Uptime.Off) return
        runCatching { File(context.filesDir, ALIVE).writeText(System.currentTimeMillis().toString()) }
    }

    private data class Facts(val now: Uptime, val idle: Boolean)

    /** Follows the tunnel until [release]; the service calls it. */
    fun follow(context: Context, scope: CoroutineScope) {
        val app = context.applicationContext
        follower?.cancel()
        follower = scope.launch(io) {
            load(app)
            launch {
                while (true) { delay(ALIVE_MS); alive(app) }
            }
            launch { watchLists(app) }
            val tunnel = combine(
                TunnelManager.running, TunnelManager.isConnecting, TunnelManager.isReconnecting,
                TunnelManager.trustedPause, TunnelManager.activeWorkers.map { it > 0 }.distinctUntilChanged(),
            ) { running, connecting, reconnecting, pause, live ->
                { lists: Boolean ->
                    val now = Uptime.of(running, connecting, reconnecting, pause != null, if (live) 1 else 0, lists)
                    Facts(now, idle = now == Uptime.Down && running && !connecting && !reconnecting)
                }
            }
            combine(tunnel, DefaultNetwork.info, Whitelists.foundOn) { facts, info, lists ->
                facts(info.cellular && lists != null && lists == info.network)
            }.distinctUntilChanged().collectLatest { (now, idle) ->
                val at = System.currentTimeMillis()
                if (idle) delay(IDLE_MS)
                mark(app, now, at)
            }
        }
    }

    /** The service is gone: the connection is off. */
    fun release(context: Context, scope: CoroutineScope) {
        val app = context.applicationContext
        val at = System.currentTimeMillis()
        follower?.cancel()
        follower = null
        scope.launch(io) { if (follower == null) mark(app, Uptime.Off, at) }
    }

    /**
     * While the tunnel is on over the mobile network, looks for whitelists: at once on a new
     * network or when the system starts or stops seeing the internet on it, then every
     * [LISTS_MS]. The open main screen checks more often; a fresh result is not asked for again.
     */
    private suspend fun watchLists(app: Context) {
        combine(DefaultNetwork.info, TunnelManager.running, TunnelManager.trustedPause) { info, on, pause ->
            info.copy(suspended = false).takeIf { on && pause == null && it.cellular && it.network != null }
        }.distinctUntilChanged().collectLatest { info ->
            if (info == null) return@collectLatest
            delay(LISTS_SETTLE_MS)
            while (true) {
                Whitelists.request(app)
                delay(LISTS_MS)
            }
        }
    }

    @androidx.annotation.VisibleForTesting
    @Synchronized
    internal fun reset() {
        follower?.cancel(); follower = null
        loaded = false
        state.value = emptyList()
    }
}

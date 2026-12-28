package com.wdtt.client.report

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.wdtt.client.lite.RawLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * «Запись работы приложения»: from its start to its end every line of the journal, every
 * screen, tap and hang go into one file on the device, in the order they happened. The file
 * outlives the process: a recording goes on after the system has closed the app. Finished
 * recordings wait in a list ([saved]) until the user sends or deletes them; they are cleaned
 * ([ReportRedactor]) when a report is made of one.
 */
object ReportRecorder {
    sealed interface State {
        data object Idle : State
        data class On(val since: Long) : State
    }

    /** A finished recording: from when to when. */
    data class Saved(val since: Long, val until: Long) {
        internal val name get() = "$since-$until.txt"
        internal val words get() = "$since-$until.words"

        internal companion object {
            private val NAME = Regex("""(\d+)-(\d+)\.txt""")
            fun of(name: String): Saved? = NAME.matchEntire(name)?.destructured?.let { (from, to) ->
                Saved(from.toLongOrNull() ?: return null, to.toLongOrNull() ?: return null)
            }
        }
    }

    /** A recording forgotten switched on ends by itself. */
    const val LIMIT_MS = 30 * 60_000L
    /** Nothing is deleted without the user: with the list full a new recording does not start. */
    const val MAX_SAVED = 10
    private const val MAX_BYTES = 6L * 1024 * 1024
    private const val RUNNING = "report.on"
    private const val DIR = "reports"

    private val _state = MutableStateFlow<State>(State.Idle)
    val state: StateFlow<State> = _state
    private val _saved = MutableStateFlow<List<Saved>>(emptyList())
    /** Newest first. */
    val saved: StateFlow<List<Saved>> = _saved

    private val _words = MutableStateFlow<Map<Saved, String>>(emptyMap())
    /** What the user has written about a recording; kept with it until it is sent or deleted. */
    val words: StateFlow<Map<Saved, String>> = _words

    private val io = Executors.newSingleThreadExecutor { Thread(it, "report").apply { isDaemon = true } }
    @Volatile private var file: File? = null
    private var hangs: HangWatch? = null
    /** The tab on screen, for the taps. */
    @Volatile var screen: String = ""
        private set

    /** At the start of the app: what the last run left. */
    fun load(context: Context, now: Long = System.currentTimeMillis()) {
        _words.value = emptyMap()
        list(context)
        val on = File(context.filesDir, RUNNING)
        if (!on.exists()) return
        val since = runCatching { on.useLines { it.first() }.toLong() }.getOrDefault(0L)
        begin(context, on, since, now)
        event("Приложение запущено заново")
        check(context, now)
    }

    /** False when it did not start: one is going on already or the list is full. */
    fun start(context: Context, now: Long = System.currentTimeMillis()): Boolean {
        if (_state.value is State.On || _saved.value.size >= MAX_SAVED) return false
        val on = File(context.filesDir, RUNNING)
        // What the journal already holds comes first: the failure is often behind.
        val before = RawLog.snapshot()
        on.writeText(buildString {
            append(now).append('\n')
            before.forEach { append(it).append('\n') }
        })
        begin(context, on, now, now)
        event("Запись начата")
        if (screen.isNotEmpty()) event("Экран «$screen»")
        return true
    }

    fun stop(context: Context, now: Long = System.currentTimeMillis()): Saved? {
        val since = (_state.value as? State.On)?.since ?: return null
        event("Запись остановлена")
        end(context)
        val done = Saved(since, now.coerceIn(since, since + LIMIT_MS))
        onDisk { File(context.filesDir, RUNNING).renameTo(File(dir(context), done.name)) }
        _state.value = State.Idle
        list(context)
        return done
    }

    /** Sent or not needed any more. */
    fun delete(context: Context, saved: Saved) {
        onDisk { File(dir(context), saved.name).delete(); File(dir(context), saved.words).delete() }
        list(context)
    }

    fun saveWords(context: Context, saved: Saved, text: String) {
        if (saved !in _saved.value) return
        _words.value = if (text.isBlank()) _words.value - saved else _words.value + (saved to text)
        val to = File(dir(context), saved.words)
        io.execute { runCatching { if (text.isBlank()) to.delete() else to.writeText(text) } }
    }

    /** Ends what is going on and deletes everything. */
    internal fun clear(context: Context) {
        end(context)
        onDisk {
            File(context.filesDir, RUNNING).delete()
            dir(context).deleteRecursively()
        }
        _state.value = State.Idle
        list(context)
    }

    /** The lines of a finished recording. */
    fun read(context: Context, saved: Saved): List<String> =
        File(dir(context), saved.name).takeIf { it.exists() }?.readLines()?.drop(1).orEmpty()

    /** Ends a recording that has run its time or has grown too long. */
    fun check(context: Context, now: Long = System.currentTimeMillis()) {
        val on = _state.value as? State.On ?: return
        // A clock set back counts as run out too: the recording must not go on for days.
        if (now - on.since !in 0 until LIMIT_MS || (file?.length() ?: 0L) > MAX_BYTES) stop(context, now)
    }

    fun screen(name: String) {
        if (screen == name) return
        screen = name
        event("Экран «$name»")
    }

    /** What the user or the app did; nothing outside a recording. */
    fun event(text: String) = write("[ЗАПИСЬ] $text")

    private fun begin(context: Context, on: File, since: Long, now: Long) {
        file = on
        _state.value = State.On(since)
        RawLog.tap = ::write
        hangs?.stop()
        hangs = HangWatch { event(it) }.also { it.start() }
        val app = context.applicationContext
        main.removeCallbacksAndMessages(null)
        // The app may be in the background when the time is up: nothing on screen looks then.
        main.postDelayed({ check(app) }, (since + LIMIT_MS - now).coerceIn(0, LIMIT_MS) + 500)
        RecordingNotice.show(app, since)
    }

    private fun end(context: Context) {
        RawLog.tap = null
        file = null
        hangs?.stop()
        hangs = null
        main.removeCallbacksAndMessages(null)
        RecordingNotice.hide(context.applicationContext)
    }

    private val main = Handler(Looper.getMainLooper())

    private fun dir(context: Context) = File(context.filesDir, DIR).apply { mkdirs() }

    private fun list(context: Context) {
        _saved.value = File(context.filesDir, DIR).list().orEmpty().mapNotNull { Saved.of(it) }.sortedByDescending { it.since }
        val known = _words.value
        _words.value = _saved.value.mapNotNull { one ->
            (known[one] ?: runCatching { File(File(context.filesDir, DIR), one.words).readText() }.getOrNull())?.let { one to it }
        }.toMap()
    }

    /** After the lines still being written. */
    private fun onDisk(work: () -> Unit) { runCatching { io.submit(work).get(3, TimeUnit.SECONDS) } }

    private fun write(line: String) {
        val to = file ?: return
        val at = System.currentTimeMillis()
        io.execute {
            runCatching { if (to.exists() && to.length() <= MAX_BYTES) to.appendText("${stamp(at)} $line\n") }
        }
    }

    // Only on the writing thread.
    private val time = SimpleDateFormat("HH:mm:ss.SSS", Locale.US)
    private fun stamp(at: Long) = time.format(Date(at))

    internal fun flush() { io.submit {}.get(5, TimeUnit.SECONDS) }
}

/** While a recording goes on: tells when the interface does not answer and what it is busy with. */
internal class HangWatch(
    private val limitMs: Long = 1500, private val stepMs: Long = 500,
    private val tell: (String) -> Unit,
) {
    @Volatile private var on = true
    private val handler = Handler(Looper.getMainLooper())
    private val thread = Thread(::run, "report-hangs").apply { isDaemon = true }

    fun start() = thread.start()
    fun stop() { on = false; thread.interrupt() }

    private fun run() {
        try {
            while (on) {
                val answered = java.util.concurrent.CountDownLatch(1)
                val asked = System.nanoTime()
                handler.post { answered.countDown() }
                // Twice: a process the system had frozen wakes with the first wait already over.
                if (!answered.await(limitMs, TimeUnit.MILLISECONDS) && !answered.await(200, TimeUnit.MILLISECONDS)) {
                    val stack = Looper.getMainLooper().thread.stackTrace.take(12)
                    tell("Интерфейс не отвечает" + stack.joinToString("") { "\n    at $it" })
                    answered.await()
                    tell("Интерфейс снова отвечает через ${(System.nanoTime() - asked) / 1_000_000} мс")
                }
                Thread.sleep(stepMs)
            }
        } catch (_: InterruptedException) {
        }
    }
}

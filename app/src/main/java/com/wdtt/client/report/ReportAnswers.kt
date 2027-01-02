package com.wdtt.client.report

import android.content.Context
import com.wdtt.client.lite.AppUpdate
import com.wdtt.client.lite.RawLog
import com.wdtt.client.lite.NoticeHistory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * What the developer answered to the reports of [SentReports]: the cards «Отчёт №N: …» among the
 * issues of the public repository, and the status feed in the reports repository. Always read in bulk
 * and without the numbers of this device: which of them are its own is found out here.
 *
 * An open card is «Взят в работу», a closed one with a milestone is «Исправлено в версии …» (the
 * milestone is named after the version), any other closed one is «Рассмотрен».
 */
object ReportAnswers {
    enum class State { Working, Fixed, Reviewed }

    /**
     * [version] — for [State.Fixed] only; [about] — how the card names the problem; [taken] and
     * [done] — when the card was opened and closed, 0 when not known.
     */
    data class Answer(val state: State, val version: String, val url: String, val about: String = "", val taken: Long = 0, val done: Long = 0, val comment: String = "") {
        internal val news get() = "$state $version $about $comment"
    }

    private val OWNER = AppUpdate.REPO.substringBefore('/')
    private val PAGE = "https://github.com/${AppUpdate.REPO}/issues/"
    private const val FILE = "reports_answers.txt"

    private const val AFTER_OK_MS = 30 * 60_000L
    private const val AFTER_FAIL_MS = 5 * 60_000L

    private val _of = MutableStateFlow<Map<Int, Answer>>(emptyMap())
    /** By the number of the report. */
    val of: StateFlow<Map<Int, Answer>> = _of

    private val _fresh = MutableStateFlow<Set<Int>>(emptySet())
    /** The reports whose answer has come or changed and has not been looked at. */
    val fresh: StateFlow<Set<Int>> = _fresh

    private val lock = Mutex()
    private var askedAt = 0L
    private var askedOk = false
    /** For which reports it was asked: a new one does not wait for the time to pass. */
    private var askedFor = emptySet<Int>()

    /** The last known answers at once, then the present ones, unless they were asked for lately. */
    suspend fun refresh(
        context: Context, numbers: Set<Int>, now: Long = System.currentTimeMillis(),
        fetch: (() -> String)? = null,
    ) = withContext(Dispatchers.IO) {
        lock.withLock {
            val (known, unseen) = read(context)
            val kept = known.filterKeys { it in numbers }
            _of.value = kept
            _fresh.value = unseen.filter { it in kept }.toSet()
            if (numbers.isEmpty() || !due(now, numbers)) return@withLock
            val fresh = try { if (fetch != null) parse(fetch()) else ReportFeed.load(kept) } catch (e: Exception) {
                RawLog.add("[ОТЧЁТ] ответы не получены: ${e.javaClass.simpleName}")
                null
            }
            askedAt = now; askedOk = fresh != null; askedFor = numbers
            if (fresh == null) return@withLock
            // A card older than the list reaches keeps what was known of it.
            val next = kept + fresh.filterKeys { it in numbers }
            val changed = next.filter { (n, a) -> a.news != kept[n]?.news }
            _of.value = next
            _fresh.value = next.keys.filter { it in _fresh.value || it in changed }.toSet()
            save(context)
            if (fetch == null && changed.isNotEmpty()) {
                changed.forEach { (n, answer) ->
                    NoticeHistory.record(context, NoticeHistory.Kind.Report, n.toString(), answer.state.name)
                }
                ReportNoticeWorker.show(context, changed)
            }
        }
    }

    /** Looked at: no longer new. */
    suspend fun seen(context: Context, numbers: Set<Int>) = withContext(Dispatchers.IO) {
        lock.withLock {
            if (_fresh.value.none { it in numbers }) return@withLock
            _fresh.value = _fresh.value - numbers
            NoticeHistory.readReport(context, numbers)
            numbers.forEach { ReportNoticeWorker.cancel(context, it) }
            save(context)
        }
    }

    private fun save(context: Context) { runCatching { File(context.filesDir, FILE).writeText(line(_of.value, _fresh.value)) } }

    suspend fun clear(context: Context) = withContext(Dispatchers.IO) {
        lock.withLock {
            NoticeHistory.forgetReports(context)
            read(context).first.keys.forEach { ReportNoticeWorker.cancel(context, it) }
            File(context.filesDir, FILE).delete(); _of.value = emptyMap(); _fresh.value = emptySet(); askedAt = 0; askedOk = false; askedFor = emptySet()
        }
    }

    private fun due(now: Long, numbers: Set<Int>) =
        askedAt == 0L || now < askedAt || !askedFor.containsAll(numbers) || now - askedAt >= if (askedOk) AFTER_OK_MS else AFTER_FAIL_MS

    /** The part of the title before the colon: «Отчёт №5», «Отчёт №5, №7». */
    private val HEAD = Regex("Отч[её]ты?\\s+№\\s*\\d+(?:(?:,| и)\\s*№\\s*\\d+)*")
    private val NUMBER = Regex("№\\s*(\\d{1,9})")
    private val VERSION = Regex("v?(\\d+(?:\\.\\d+)+)")

    /** Only the owner's own cards count: anybody may open an issue with such a title. Newest first. */
    internal fun parse(json: String): Map<Int, Answer> {
        val all = JSONArray(json)
        val found = LinkedHashMap<Int, Answer>()
        for (i in 0 until all.length()) {
            val card = all.optJSONObject(i) ?: continue
            if (card.has("pull_request")) continue
            if (!card.optJSONObject("user")?.optString("login").equals(OWNER, ignoreCase = true)) continue
            val url = card.optString("html_url")
            if (!url.startsWith(PAGE) || url.removePrefix(PAGE).toIntOrNull() == null) continue
            val numbers = card.optString("title").substringBefore(':', "").trim().takeIf(HEAD::matches) ?: continue
            val answer = answer(card, url)
            NUMBER.findAll(numbers).forEach { found.putIfAbsent(it.groupValues[1].toInt(), answer) }
        }
        return found
    }

    private fun answer(card: JSONObject, url: String): Answer {
        val about = card.optString("title").substringAfter(':').trim().takeIf { !it.equals(TAKEN, ignoreCase = true) }.orEmpty().replaceFirstChar(Char::uppercase)
        val taken = time(card, "created_at")
        if (card.optString("state") != "closed") return Answer(State.Working, "", url, about, taken)
        val done = time(card, "closed_at")
        val version = card.optJSONObject("milestone")?.optString("title")?.trim()?.let { VERSION.matchEntire(it)?.groupValues?.get(1) }
        return if (version != null && card.optString("state_reason") != "not_planned") Answer(State.Fixed, version, url, about, taken, done)
        else Answer(State.Reviewed, "", url, about, taken, done)
    }

    /** A card opened at once with the report names no problem yet. */
    private const val TAKEN = "взят в работу"

    private fun time(card: JSONObject, key: String) = runCatching { java.time.Instant.parse(card.optString(key)).toEpochMilli() }.getOrDefault(0L)

    private fun line(all: Map<Int, Answer>, fresh: Set<Int>): String = JSONArray().apply {
        all.forEach { (n, a) ->
            put(
                JSONObject().put("n", n).put("state", a.state.name).put("version", a.version).put("url", a.url)
                    .put("comment", a.comment).put("about", a.about).put("taken", a.taken).put("done", a.done).put("new", n in fresh),
            )
        }
    }.toString()

    /** The answers and which of them have not been looked at. */
    private fun read(context: Context): Pair<Map<Int, Answer>, Set<Int>> = runCatching {
        val all = JSONArray(File(context.filesDir, FILE).readText())
        val lines = (0 until all.length()).map(all::getJSONObject)
        lines.associate { o ->
            o.getInt("n") to Answer(State.valueOf(o.getString("state")), o.optString("version"), o.getString("url"), o.optString("about"), o.optLong("taken"), o.optLong("done"), o.optString("comment"))
        } to lines.filter { it.optBoolean("new") }.map { it.getInt("n") }.toSet()
    }.getOrDefault(emptyMap<Int, Answer>() to emptySet())
}

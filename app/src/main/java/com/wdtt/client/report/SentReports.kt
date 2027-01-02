package com.wdtt.client.report

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * What has been sent to the developer: the number, the day and the user's own words, so that a
 * report can be referred to later. The text of the report is not kept. On this device only.
 */
object SentReports {
    enum class Kind { Recording, Journal, Crash }

    /** [length] — of the recording, ms; 0 for the other kinds. */
    data class Entry(val number: Int, val at: Long, val kind: Kind, val length: Long, val words: String, val previous: Int? = null)

    const val MAX = 50
    private const val FILE = "reports_sent.txt"

    private val _list = MutableStateFlow<List<Entry>>(emptyList())
    /** Newest first. */
    val list: StateFlow<List<Entry>> = _list

    suspend fun load(context: Context) = withContext(Dispatchers.IO) { reload(context) }

    suspend fun add(context: Context, entry: Entry) = change(context) { listOf(entry) + it }

    suspend fun clear(context: Context) = change(context) { emptyList() }

    private suspend fun change(context: Context, by: (List<Entry>) -> List<Entry>) = withContext(Dispatchers.IO) {
        synchronized(this@SentReports) {
            val next = by(read(context)).take(MAX)
            // Without room on the disk the report is sent all the same: only its line is lost.
            runCatching {
                val part = File(context.filesDir, "$FILE.part")
                part.writeText(next.joinToString("\n", transform = ::line))
                check(part.renameTo(File(context.filesDir, FILE)))
            }
            _list.value = next
        }
    }

    private fun reload(context: Context) = synchronized(this) { _list.value = read(context) }

    private fun read(context: Context): List<Entry> =
        runCatching { File(context.filesDir, FILE).readLines() }.getOrDefault(emptyList()).mapNotNull(::entry)

    private fun line(e: Entry): String = JSONObject()
        .put("n", e.number).put("at", e.at).put("kind", e.kind.name).put("length", e.length).put("words", e.words).put("previous", e.previous).toString()

    /** A line that cannot be read is left out, the others stay. */
    private fun entry(line: String): Entry? = runCatching {
        val o = JSONObject(line)
        Entry(o.getInt("n"), o.getLong("at"), Kind.valueOf(o.getString("kind")), o.optLong("length"), o.optString("words"), o.optInt("previous").takeIf { it > 0 })
    }.getOrNull()
}

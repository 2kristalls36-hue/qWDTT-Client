package com.wdtt.client.lite

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

private val Context.noticeStore by preferencesDataStore("notice_history")

/** On-device event references only. Never copy names, replies, network details or logs. */
internal object NoticeHistory {
    enum class Kind { Report, Update, Expiry, Recovered }
    data class Event(val kind: Kind, val ref: String, val detail: String, val at: Long, val unread: Boolean = true)
    private val key = stringPreferencesKey("events")
    private const val LIMIT = 50

    private fun decode(text: String?): List<Event> = runCatching {
        val items = JSONArray(text ?: "[]")
        (0 until items.length()).mapNotNull { i ->
            val o = items.optJSONObject(i) ?: return@mapNotNull null
            val kind = Kind.entries.find { it.name == o.optString("kind") } ?: return@mapNotNull null
            Event(kind, o.optString("ref"), o.optString("detail"), o.optLong("at"), o.optBoolean("new"))
        }
    }.getOrDefault(emptyList())

    fun observe(context: Context) = context.applicationContext.noticeStore.data.map { decode(it[key]) }
        .catch { if (it is IOException) emit(emptyList()) else throw it }

    private suspend fun change(context: Context, update: (List<Event>) -> List<Event>) {
        try {
            context.applicationContext.noticeStore.edit { prefs ->
                val before = decode(prefs[key])
                val after = update(before).take(LIMIT)
                if (before == after) return@edit
                prefs[key] = JSONArray().apply {
                    after.forEach { e -> put(JSONObject().put("kind", e.kind.name).put("ref", e.ref)
                        .put("detail", e.detail).put("at", e.at).put("new", e.unread)) }
                }.toString()
            }
        } catch (_: IOException) {
            // An unavailable history must not stop the tunnel or its worker.
        }
    }

    suspend fun record(context: Context, kind: Kind, ref: String = "", detail: String = "", now: Long = System.currentTimeMillis()) =
        change(context) { list ->
            val same = list.firstOrNull { it.kind == kind && it.ref == ref }
            if (kind != Kind.Report && kind != Kind.Recovered && same?.detail == detail) list
            else listOf(Event(kind, ref, detail, now)) + list
        }

    suspend fun seen(context: Context, shown: List<Event>) = change(context) { list ->
        list.map { if (it in shown) it.copy(unread = false) else it }
    }
    suspend fun readReport(context: Context, numbers: Set<Int>) = change(context) { list ->
        list.map { if (it.kind == Kind.Report && it.ref.toIntOrNull() in numbers) it.copy(unread = false) else it }
    }
    suspend fun forgetReports(context: Context) = change(context) { list -> list.filterNot { it.kind == Kind.Report } }
    suspend fun clear(context: Context) = change(context) { emptyList() }
}

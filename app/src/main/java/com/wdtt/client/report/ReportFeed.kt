package com.wdtt.client.report

import com.wdtt.client.BuildConfig
import com.wdtt.client.lite.AppUpdate
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

/** Repository-wide feeds only. No query contains this device's report numbers. */
internal object ReportFeed {
    private const val API = "https://api.github.com/repos/"
    private const val PRIVATE = "$API${ReportSender.REPO}/issues"
    private const val COMMENTS = "/comments?sort=updated&direction=desc&per_page=100"
    private const val PREFIX = "qwdtt-status-v1\n"
    private val release = Regex("""\d+\.\d+\.\d+(?:b №\d+)?""")
    private val link = Regex("""\[([^\]]+)]\(https?://[^)]+\)""")

    /** Only comments written by the owner on the owner's own public cards. */
    fun replies(json: String): Map<String, String> = buildMap {
        val items = JSONArray(json)
        for (i in 0 until items.length()) {
            val c = items.optJSONObject(i) ?: continue
            if (!c.optJSONObject("user")?.optString("login").equals(AppUpdate.REPO.substringBefore('/'), true)) continue
            val url = c.optString("issue_url").replaceFirst(API, "https://github.com/")
            val text = c.optString("body").take(4096).substringBefore("\n---")
                .replace(link, "$1").replace("**", "").trim().take(900)
            if (text.isNotEmpty()) putIfAbsent(url, text)
        }
    }

    /** Receipt issues are never evidence of a fix. Only our Actions bot can publish a status. */
    fun statuses(json: String): Map<Int, ReportAnswers.Answer> = buildMap {
        val items = JSONArray(json)
        for (i in 0 until items.length()) {
            val c = items.optJSONObject(i) ?: continue
            val user = c.optJSONObject("user") ?: continue
            if (user.optLong("id") != 41898282L || user.optString("login") != "github-actions[bot]") continue
            val body = c.optString("body")
            if (body.length > 2048 || !body.startsWith(PREFIX)) continue
            val data = runCatching { JSONObject(body.removePrefix(PREFIX)) }.getOrNull() ?: continue
            val n = data.optInt("number")
            if (n <= 0 || c.optString("issue_url") != "$PRIVATE/$n") continue
            val state = when (data.optString("state")) {
                "working" -> ReportAnswers.State.Working
                "reviewed" -> ReportAnswers.State.Reviewed
                "fixed" -> ReportAnswers.State.Fixed
                else -> continue
            }
            val version = data.optString("version")
            if (state == ReportAnswers.State.Fixed && !release.matches(version)) continue
            val text = data.optString("comment").trim().take(900)
            if (text.isEmpty()) continue
            fun time(key: String) = runCatching { Instant.parse(c.optString(key)).toEpochMilli() }.getOrDefault(0L)
            val done = if (state == ReportAnswers.State.Working) 0L else time("updated_at")
            putIfAbsent(n, ReportAnswers.Answer(state, version, "", "", time("created_at"), done, text))
        }
    }

    fun load(known: Map<Int, ReportAnswers.Answer>): Map<Int, ReportAnswers.Answer>? {
        val bot = runCatching { statuses(readStatuses()) }.getOrNull()
        val issues = "$API${AppUpdate.REPO}/issues"
        val owner = AppUpdate.REPO.substringBefore('/')
        val public = runCatching { ReportAnswers.parse(AppUpdate.get("$issues?state=all&per_page=100&creator=$owner")) }.getOrNull()
        if (bot == null && public == null) return null
        val replies = if (public.isNullOrEmpty()) emptyMap() else
            runCatching { replies(AppUpdate.get(issues + COMMENTS)) }.getOrDefault(emptyMap())
        // Keep the last owner response across outages and partial pages.
        val result = bot.orEmpty().filterKeys { known[it]?.url.isNullOrEmpty() }.toMutableMap()
        public?.forEach { (n, a) ->
            val previous = known[n]?.takeIf { it.url == a.url && it.state == a.state }
            result[n] = a.copy(comment = replies[a.url] ?: previous?.comment.orEmpty())
        }
        return result
    }

    private fun readStatuses(): String {
        check(System.getProperty(AppUpdate.NO_AUTO_CHECK) != "true" && BuildConfig.REPORTS_TOKEN.isNotEmpty())
        for (route in AppUpdate.routes()) {
            val conn = URL(PRIVATE + COMMENTS).openConnection(route) as HttpURLConnection
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = 10_000
                conn.readTimeout = 15_000
                conn.setRequestProperty("Authorization", "Bearer ${BuildConfig.REPORTS_TOKEN}")
                conn.setRequestProperty("User-Agent", "qWDTT-Client")
                if (conn.responseCode != 200) break
                return conn.inputStream.bufferedReader().use { it.readText() }
            } catch (_: java.io.IOException) {
                // Try the remaining route.
            } finally {
                conn.disconnect()
            }
        }
        error("No status feed")
    }
}

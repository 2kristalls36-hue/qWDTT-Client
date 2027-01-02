package com.wdtt.client.report

import com.wdtt.client.BuildConfig
import com.wdtt.client.lite.AppUpdate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.Proxy
import java.net.URL

/** Sends a sealed report as an issue of the private repository of the reports. */
object ReportSender {
    internal const val REPO = "2kristalls36-hue/qWDTT-Client-Reports"

    /** Without the key of the build (local builds) nothing of the reports is shown. */
    @Volatile
    var available: Boolean = BuildConfig.REPORTS_TOKEN.isNotEmpty()
        internal set

    sealed interface Result {
        data class Sent(val number: Int) : Result
        /** The reports are not taken: the key was withdrawn, GitHub limits the sending. */
        data object Refused : Result
        data object NoConnection : Result
    }

    /** Through the running tunnel first; directly only when it does not answer, or without a connection. */
    suspend fun send(
        text: String,
        url: String = "https://api.github.com/repos/$REPO/issues",
        routes: List<Proxy> = AppUpdate.routes(),
    ): Result = withContext(Dispatchers.IO) {
        val sealed = try { ReportSeal.seal(text) } catch (e: java.security.GeneralSecurityException) {
            com.wdtt.client.lite.RawLog.add("[ОТЧЁТ] не зашифрован: $e")
            return@withContext Result.Refused
        }
        val body = JSONObject().put("title", "Отчёт").put("body", sealed).toString().toByteArray(Charsets.UTF_8)
        for (route in routes) {
            val conn = URL(url).openConnection(route) as HttpURLConnection
            try {
                conn.connectTimeout = 10_000
                conn.readTimeout = 25_000
                conn.requestMethod = "POST"
                conn.doOutput = true
                conn.instanceFollowRedirects = false
                // A fixed length also keeps the system from repeating the request by itself.
                conn.setFixedLengthStreamingMode(body.size)
                conn.setRequestProperty("Authorization", "Bearer ${BuildConfig.REPORTS_TOKEN}")
                conn.setRequestProperty("Accept", "application/vnd.github+json")
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.setRequestProperty("User-Agent", "qWDTT-Client")
                conn.connect()
            } catch (_: Exception) {
                conn.disconnect()
                continue // nothing has gone yet: the next route may be tried
            }
            // From here on the report may have arrived: no second try by another route.
            return@withContext try {
                conn.outputStream.use { it.write(body) }
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_CREATED) {
                    val answer = conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
                    Result.Sent(JSONObject(answer).getInt("number"))
                } else if (code >= 500) Result.NoConnection else Result.Refused
            } catch (_: Exception) {
                Result.NoConnection
            } finally {
                conn.disconnect()
            }
        }
        Result.NoConnection
    }
}

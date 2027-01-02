package com.wdtt.client

import com.wdtt.client.lite.ParsedImport
import com.wdtt.client.lite.ProfileImport
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A subscription as its address gave it, before anything is saved. */
class LoadedSubscription(val name: String, val url: String, val content: ParsedImport)

object SubscriptionImport {
    private const val TIMEOUT_MS = 20_000

    /** The profiles at [url]; throws [SubscriptionError] with words for the user. */
    suspend fun fetch(url: String, timeoutMs: Int = TIMEOUT_MS): ParsedImport = withContext(Dispatchers.IO) {
        if (ProfileImport.isCallLink(url)) throw SubscriptionError(ProfileImport.CALL_LINK)
        if (!ProfileImport.looksLikeSubscriptionUrl(url)) {
            throw SubscriptionError("Адрес подписки должен начинаться с http:// или https://.")
        }
        val body = try {
            load(url, timeoutMs)
        } catch (_: IOException) {
            null
        } ?: throw SubscriptionError("Не удалось загрузить подписку.")
        ProfileImport.parse(body) ?: throw SubscriptionError("По этому адресу нет профилей.")
    }

    private fun load(url: String, timeoutMs: Int): String? {
        val conn = URL(url).openConnection() as HttpURLConnection
        return try {
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.setRequestProperty("Accept", "application/json, text/plain, */*")
            conn.setRequestProperty("User-Agent", "qWDTT-Subscription/1.0")
            if (conn.responseCode in 200..299) conn.inputStream.use(ProfileImport::readText) else null
        } finally {
            conn.disconnect()
        }
    }
}

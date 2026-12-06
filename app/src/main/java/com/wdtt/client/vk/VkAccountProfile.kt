package com.wdtt.client

import android.content.Context
import com.wdtt.client.lite.RawLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Which VK account is signed in: its ID, first and last name, shown in the settings so
 * the user sees the account the calls are made in. Asked with users.get and the session's
 * web token ([VkCallLiveness.token], no windows). Kept on the device only, never written
 * to the journal.
 */
object VkAccountProfile {
    data class Profile(val id: Long, val firstName: String, val lastName: String) {
        val name: String get() = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ")
        val initials: String get() = listOf(firstName, lastName)
            .mapNotNull { it.trim().firstOrNull()?.uppercaseChar() }
            .joinToString("")
    }

    private const val API_VERSION = "5.199"

    private val client by lazy {
        OkHttpClient.Builder()
            .dns(AppDnsResolver.okHttpDns)
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .build()
    }

    /** How the profile is asked; replaced in tests. Null — not known (no token, no network). */
    @Volatile internal var fetcher: suspend (Context) -> Profile? = { context -> ask(context) }

    suspend fun fetch(context: Context): Profile? = fetcher(context.applicationContext)

    private suspend fun ask(context: Context): Profile? = withContext(Dispatchers.IO) {
        val token = VkCallLiveness.token(context) ?: return@withContext null
        val url = HttpUrl.Builder()
            .scheme("https")
            .host("api.vk.ru")
            .addPathSegments("method/users.get")
            .addQueryParameter("access_token", token)
            .addQueryParameter("v", API_VERSION)
            .build()
        val body = runCatching {
            client.newCall(Request.Builder().url(url).get().build()).execute().use { it.body?.string().orEmpty() }
        }.getOrNull() ?: return@withContext null
        val profile = parse(body)
        RawLog.add("[VK] аккаунт: ${if (profile != null) "определён" else "не определён"}")
        profile
    }

    /** The users.get answer: the signed-in user, or null for an error or anything else. */
    internal fun parse(body: String): Profile? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val user = json.optJSONArray("response")?.optJSONObject(0) ?: return null
        val id = user.optLong("id")
        if (id <= 0) return null
        return Profile(id, user.optString("first_name").trim(), user.optString("last_name").trim())
    }
}

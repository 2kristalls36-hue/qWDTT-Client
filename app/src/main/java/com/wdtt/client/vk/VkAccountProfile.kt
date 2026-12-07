package com.wdtt.client

import android.content.Context
import com.wdtt.client.lite.RawLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Which VK account is signed in: its ID, first and last name and photo, shown in the
 * settings so the user sees the account the calls are made in. Asked with users.get and
 * the session's web token ([VkCallLiveness.token], no windows). Kept on the device only,
 * never written to the journal; the photo itself is kept by [VkAvatar].
 */
object VkAccountProfile {
    /** [photo]: the address of the account's photo, blank for none (VK's stub is none). */
    data class Profile(val id: Long, val firstName: String, val lastName: String, val photo: String = "") {
        val name: String get() = listOf(firstName, lastName).filter { it.isNotBlank() }.joinToString(" ")
        val initials: String get() = listOf(firstName, lastName)
            .mapNotNull { it.trim().firstOrNull()?.uppercaseChar() }
            .joinToString("")
    }

    private const val API_VERSION = "5.199"

    internal val client by lazy {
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
            .addQueryParameter("fields", "photo_200,has_photo")
            .addQueryParameter("v", API_VERSION)
            .build()
        val body = runCatching {
            client.newCall(Request.Builder().url(url).get().build()).execute().use { it.body?.string().orEmpty() }
        }.getOrNull() ?: return@withContext null
        val profile = parse(body)
        RawLog.add(
            "[VK] аккаунт: " + when {
                profile == null -> "не определён"
                profile.photo.isBlank() -> "определён, фото нет"
                else -> "определён, фото есть"
            },
        )
        profile
    }

    /** The users.get answer: the signed-in user, or null for an error or anything else. */
    internal fun parse(body: String): Profile? {
        val json = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val user = json.optJSONArray("response")?.optJSONObject(0) ?: return null
        val id = user.optLong("id")
        if (id <= 0) return null
        return Profile(id, user.optString("first_name").trim(), user.optString("last_name").trim(), photo(user))
    }

    /**
     * The photo's address: https only. An account with no photo (or a deleted, blocked
     * one) gets a stub from VK's own images (a camera on grey): none, the initials stay.
     */
    private fun photo(user: JSONObject): String {
        if (user.optInt("has_photo", 1) == 0) return ""
        val url = user.optString("photo_200").trim().toHttpUrlOrNull() ?: return ""
        if (!url.isHttps || url.encodedPath.startsWith("/images/")) return ""
        return url.toString()
    }
}

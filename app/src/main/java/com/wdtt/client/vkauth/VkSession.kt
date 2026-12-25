package com.wdtt.client.vkauth

import android.webkit.CookieManager
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/** Cookie helpers for VK login WebView → calls.start. */
object VkSession {

    fun hasSessionCookie(): Boolean = remixSid().length >= 8

    fun remixSid(): String {
        val cm = CookieManager.getInstance()
        val raw = listOf(
            cm.getCookie("https://vk.com"),
            cm.getCookie("https://vk.ru"),
            cm.getCookie("https://m.vk.com"),
            cm.getCookie("https://m.vk.ru"),
            cm.getCookie("https://id.vk.com"),
            cm.getCookie("https://id.vk.ru"),
        ).filterNotNull().joinToString(";")
        return raw.split(";")
            .map { it.trim() }
            .firstOrNull { it.startsWith("remixsid=") }
            ?.removePrefix("remixsid=")
            ?.trim()
            .orEmpty()
    }

    fun cookieHeader(): String {
        val cm = CookieManager.getInstance()
        val domains = listOf(
            "https://vk.com",
            "https://vk.ru",
            "https://m.vk.com",
            "https://m.vk.ru",
            "https://login.vk.com",
            "https://oauth.vk.com",
            "https://id.vk.com",
            "https://id.vk.ru",
        )
        return domains.flatMap { domain ->
            cm.getCookie(domain)?.split(";")?.map { it.trim() }?.filter { it.isNotEmpty() }
                ?: emptyList()
        }.distinct().joinToString("; ")
    }

    /**
     * Drops WebView cookies and waits until [CookieManager] reports completion so
     * [hasSessionCookie] is trustworthy before the next UI read.
     */
    suspend fun clear() {
        // The VK API token belongs to the account signed out of.
        com.wdtt.client.VkCallLiveness.forgetToken()
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                val cm = CookieManager.getInstance()
                cm.removeAllCookies {
                    cm.flush()
                    if (cont.isActive) cont.resume(Unit)
                }
            }
        }
    }

    fun loginStartUrl(attempt: Int): String = when (attempt) {
        // Login sequence: mobile vk.ru → home → desktop login.
        0 -> "https://m.vk.ru/login"
        1 -> "https://m.vk.ru/"
        else -> "https://vk.ru/login"
    }

    fun looksLikeLoginUrl(url: String): Boolean {
        val u = url.lowercase()
        return u.contains("/login") ||
            u.contains("id.vk.") ||
            u.contains("/oauth") ||
            u.contains("act=auth") ||
            u.contains("act=login") ||
            u.contains("authorize")
    }
}

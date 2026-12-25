package com.wdtt.client

import org.json.JSONObject

/**
 * The engine's own check of the connection through VK (go_client/netdiag.go), made when
 * nothing comes up. Its events come as `DIAG|{json}` lines; the app needs one of them: the
 * verdict that the server itself refused the password, so trying on is useless.
 */
internal object ConnectionDiagnostics {
    const val LINE_PREFIX = "DIAG|"
    private val FATAL_CODES = setOf("password_unknown", "password_expired", "password_deactivated", "device_limit")

    /** What the server said, in words for the user; null — any other event. */
    fun fatalVerdict(line: String): String? {
        val json = runCatching { JSONObject(line.substringAfter(LINE_PREFIX)) }.getOrNull() ?: return null
        if (json.optString("ev") != "verdict" || json.optString("code") !in FATAL_CODES) return null
        return json.optString("title").ifBlank { null }
    }
}

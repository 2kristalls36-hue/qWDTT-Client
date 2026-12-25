package com.wdtt.client

import org.json.JSONObject

/**
 * The engine's own check of the connection through VK (go_client/netdiag.go), made when
 * nothing comes up. Its events come as `DIAG|{json}` lines; the app needs one of them: the
 * verdict that trying on is useless. The server refused the password, or takes no RAW connections.
 */
internal object ConnectionDiagnostics {
    const val LINE_PREFIX = "DIAG|"
    private val FATAL_CODES = setOf("password_unknown", "password_expired", "password_deactivated", "device_limit")

    private const val RAW_OFF = "raw_off"

    /**
     * What the server said, in words for the user; null — any other event. A server the session
     * [hasWorked] with takes RAW connections: whatever it says now will pass.
     */
    fun fatalVerdict(line: String, hasWorked: Boolean): String? {
        val json = runCatching { JSONObject(line.substringAfter(LINE_PREFIX)) }.getOrNull() ?: return null
        val code = json.optString("code")
        if (json.optString("ev") != "verdict" || (code !in FATAL_CODES && (code != RAW_OFF || hasWorked))) return null
        return json.optString("title").ifBlank { null }
    }
}

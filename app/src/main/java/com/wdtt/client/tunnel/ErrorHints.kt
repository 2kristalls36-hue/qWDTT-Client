package com.wdtt.client

internal object ErrorHints {
    private val QUOTA_486 = Regex("\\b486\\b")
    private val RATE_LIMIT_29 = Regex("error 29\\b")

    fun isBenignSocksIpv6Noise(line: String): Boolean {
        val lower = line.lowercase()
        if (!lower.contains("socks")) return false
        if (lower.contains("blocked by rules")) return true
        if (lower.contains("ipv6 skipped") || lower.contains("ipv6")) return true
        // Connect to [2001:…] / :: … no route
        val looksIpv6 = line.contains("::") || (line.contains('[') && line.contains(']') && line.contains(':'))
        return looksIpv6 && (
            lower.contains("no route") ||
                lower.contains("failed to handle") ||
                lower.contains("connect to")
            )
    }

    fun hint(line: String, restrictedNetwork: Boolean = false): String? {
        if (isBenignSocksIpv6Noise(line)) return null
        val lower = line.lowercase()
        if (lower.contains("context canceled")) return null
        return when {
            lower.contains("lookup") || lower.contains("no such host") ->
                "Не удалось определить адрес сервера."
            lower.contains("fatal_auth") || lower.contains("неверный пароль") ->
                "Данные подключения недействительны."
            lower.contains("rtp aead") || lower.contains("auth failed") || lower.contains("tag mismatch") ->
                "Не удалось подтвердить подключение."
            lower.contains("turn квота") || lower.contains("quota") || QUOTA_486.containsMatchIn(lower) ->
                "Временно исчерпан лимит подключений."
            lower.contains("rate limit") || lower.contains("flood") || RATE_LIMIT_29.containsMatchIn(lower) ->
                "VK временно ограничил запросы."
            lower.contains("turn allocate") || lower.contains("cannot create socket") ->
                "Не удалось установить соединение."
            lower.contains("connection refused") ->
                "Сервер временно недоступен."
            lower.contains("connection reset") ->
                "Соединение прервано."
            lower.contains("no route") || lower.contains("network is unreachable") ->
                "Не удалось связаться с сервером."
            lower.contains("wrap_auth_timeout") || lower.contains("dtls timeout") ||
                lower.contains("timeout") || lower.contains("deadline") ->
                if (restrictedNetwork) {
                    "Сервер не отвечает.\nВ этой сети возможны ограничения доступа."
                } else {
                    "Сервер не отвечает."
                }
            else -> null
        }
    }
}

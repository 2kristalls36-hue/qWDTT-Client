package com.wdtt.client

internal object ErrorHints {
    private val QUOTA_486 = Regex("\\b486\\b")
    private val RATE_LIMIT_29 = Regex("error 29\\b")

    fun hint(line: String, restrictedNetwork: Boolean = false): String? {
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

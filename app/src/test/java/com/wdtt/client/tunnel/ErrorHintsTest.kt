package com.wdtt.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ErrorHintsTest {
    private val samples = listOf(
        "socks5 blocked by rules" to null,
        "SOCKS: ipv6 skipped" to null,
        "socks connect to [2001:db8::1]:443: no route" to null,
        "context canceled" to null,
        "context canceled: i/o timeout" to null,
        "context canceled: fatal_auth" to null,
        "lookup login.vk.ru: i/o timeout" to "Не удалось определить адрес сервера.",
        "dial tcp: no such host" to "Не удалось определить адрес сервера.",
        "FATAL_AUTH rejected" to "Данные подключения недействительны.",
        "неверный пароль" to "Данные подключения недействительны.",
        "rtp aead failed" to "Не удалось подтвердить подключение.",
        "auth failed" to "Не удалось подтвердить подключение.",
        "tag mismatch" to "Не удалось подтвердить подключение.",
        "turn квота exhausted" to "Временно исчерпан лимит подключений.",
        "quota exceeded" to "Временно исчерпан лимит подключений.",
        "error 486" to "Временно исчерпан лимит подключений.",
        "rate limit exceeded" to "VK временно ограничил запросы.",
        "flood control" to "VK временно ограничил запросы.",
        "ERROR 29" to "VK временно ограничил запросы.",
        "turn allocate failed" to "Не удалось установить соединение.",
        "cannot create socket" to "Не удалось установить соединение.",
        "connection refused" to "Сервер временно недоступен.",
        "connection reset by peer" to "Соединение прервано.",
        "no route to host" to "Не удалось связаться с сервером.",
        "network is unreachable" to "Не удалось связаться с сервером.",
        "WRAP_AUTH_TIMEOUT" to "Сервер не отвечает.",
        "dtls timeout" to "Сервер не отвечает.",
        "write tcp: i/o timeout" to "Сервер не отвечает.",
        "context deadline exceeded" to "Сервер не отвечает.",
        "some unrelated error" to null,
        "error 290" to null,
    )

    @Test fun tableOfErrorLines() {
        for ((line, expected) in samples) {
            assertEquals(line, expected, ErrorHints.hint(line))
        }
    }

    @Test fun restrictedNetworkAddsSecondLineToTimeoutHint() {
        val secondLine = "Сервер не отвечает.\nВ этой сети возможны ограничения доступа."
        assertEquals(secondLine, ErrorHints.hint("i/o timeout", restrictedNetwork = true))
        assertEquals(secondLine, ErrorHints.hint("dtls timeout", restrictedNetwork = true))
        assertEquals("Сервер не отвечает.", ErrorHints.hint("i/o timeout", restrictedNetwork = false))
        assertEquals("Соединение прервано.", ErrorHints.hint("connection reset", restrictedNetwork = true))
    }

    @Test fun hintsContainNoUnsupportedAdvice() {
        val forbidden = listOf(
            "VPS", "IP/порт", "WRAP", "DTLS", "TURN", "UDP", "хеш", "wdtt-server", "пароль", "DNS", "⚙️",
        )
        for ((line, _) in samples) {
            for (restricted in listOf(false, true)) {
                val hint = ErrorHints.hint(line, restricted) ?: continue
                for (term in forbidden) {
                    assertFalse("$term in hint for '$line': $hint", hint.contains(term, ignoreCase = true))
                }
            }
        }
    }
}

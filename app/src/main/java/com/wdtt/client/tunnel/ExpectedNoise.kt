package com.wdtt.client

import java.util.Locale

const val TRANSITION_PREFIX = "[ПЕРЕКЛЮЧЕНИЕ] "

data class TransitionSnapshot(
    val retiring: Boolean,
    val netChangedUntilMs: Long,
    val recoveringUntilMs: Long,
)

private val NEVER_DEMOTE = listOf(
    "timeout",
    "deadline",
    "lookup",
    "no such host",
    "refused",
    "unreachable",
    "no route",
    "auth",
    "creds",
    "кредов",
    "fatal",
    "panic",
    "quota",
    "486",
    "turn allocate",
    "handshake",
    "dtls",
    "wrap_auth",
    "неверный пароль",
    "captcha",
    "капч",
    "не удалось",
    "лимит",
    "fail",
)

private val IO_HINTS = listOf(
    "[воркер",
    "worker",
    "reader",
    "writer",
    "read ",
    "write ",
    "socks",
    "relay",
    "conn",
    "tun",
)

private val CLOSURE_SIGNATURES = listOf(
    "use of closed network connection",
    "context canceled",
    "operation canceled",
    "closed pipe",
)

private val RETIRING_SIGNATURES = listOf(
    "unexpected eof",
    "broken pipe",
    "connection reset",
)

private val EOF_TOKEN = Regex("\\beof\\b")

fun isExpected(line: String, s: TransitionSnapshot, nowMs: Long): Boolean {
    val lower = line.lowercase(Locale.ROOT)
    if (NEVER_DEMOTE.any { it in lower }) return false
    if (IO_HINTS.none { it in lower }) return false
    if (RETIRING_SIGNATURES.any { it in lower } || EOF_TOKEN.containsMatchIn(lower)) {
        return s.retiring
    }
    if (CLOSURE_SIGNATURES.any { it in lower }) {
        return s.retiring || nowMs < s.netChangedUntilMs || nowMs < s.recoveringUntilMs
    }
    return false
}

const val WORKER_ECHO_MS = 3000L

private val WORKER_ID = Regex("\\[ВОРКЕР #(\\d+)\\]")

private val WORKER_TRIGGERS = listOf(
    "сервер не отвечает",
    "поток пересоздаётся",
    "ошибка reader",
    "ошибка writer",
)

class WorkerEchoes {
    private val activeUntilMs = mutableMapOf<Int, Long>()

    fun isEcho(line: String, nowMs: Long): Boolean {
        val workerId = parseWorkerId(line) ?: return false
        val untilMs = activeUntilMs[workerId] ?: return false
        if (nowMs >= untilMs) return false
        val lower = line.lowercase(Locale.ROOT)
        if (NEVER_DEMOTE.any { it in lower }) return false
        if (RETIRING_SIGNATURES.any { it in lower } || EOF_TOKEN.containsMatchIn(lower)) return false
        return CLOSURE_SIGNATURES.any { it in lower }
    }

    fun observe(line: String, expected: Boolean, nowMs: Long) {
        if (expected) return
        val workerId = parseWorkerId(line) ?: return
        val lower = line.lowercase(Locale.ROOT)
        if (WORKER_TRIGGERS.any { it in lower }) {
            activeUntilMs[workerId] = nowMs + WORKER_ECHO_MS
        }
    }

    private fun parseWorkerId(line: String): Int? =
        WORKER_ID.find(line)?.groupValues?.get(1)?.toIntOrNull()
}

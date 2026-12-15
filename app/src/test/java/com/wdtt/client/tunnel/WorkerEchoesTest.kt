package com.wdtt.client

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkerEchoesTest {
    private val deadAnnounce =
        "[ВОРКЕР #3] Сервер не отвечает 30 с — поток мёртв, переподключаем"
    private val recreate =
        "[ВОРКЕР #3] Поток пересоздаётся: эпизод восстановления сети"
    private val readerReset =
        "[ВОРКЕР #3] Ошибка Reader: read udp 10.0.0.2:443: connection reset by peer"
    private val writerClosed =
        "[ВОРКЕР #3] Ошибка Writer: write udp 10.0.0.2:443: use of closed network connection"

    private fun observe(echoes: WorkerEchoes, line: String, nowMs: Long): Boolean {
        val expected = echoes.isEcho(line, nowMs)
        echoes.observe(line, expected, nowMs)
        return expected
    }

    @Test fun deadAnnounceQuietsClosureOfSameWorker() {
        val echoes = WorkerEchoes()
        assertFalse(observe(echoes, deadAnnounce, 1_000L))
        assertTrue(echoes.isEcho(writerClosed, 1_500L))
    }

    @Test fun recreateLineQuietsClosureOfSameWorker() {
        val echoes = WorkerEchoes()
        assertFalse(observe(echoes, recreate, 1_000L))
        assertTrue(echoes.isEcho(writerClosed, 1_500L))
    }

    @Test fun otherWorkerIsNotAffected() {
        val echoes = WorkerEchoes()
        observe(echoes, deadAnnounce, 1_000L)
        val other =
            "[ВОРКЕР #4] Ошибка Writer: write udp 10.0.0.2:443: use of closed network connection"
        assertFalse(echoes.isEcho(other, 1_500L))
    }

    @Test fun windowExpiresAfterThreeSeconds() {
        val echoes = WorkerEchoes()
        observe(echoes, deadAnnounce, 1_000L)
        assertTrue(echoes.isEcho(writerClosed, 3_999L))
        assertFalse(echoes.isEcho(writerClosed, 4_001L))
    }

    @Test fun firstReaderResetStaysVisibleThenQuietsWriterClosure() {
        val echoes = WorkerEchoes()
        assertFalse(observe(echoes, readerReset, 1_000L))
        assertTrue(echoes.isEcho(writerClosed, 1_200L))
    }

    @Test fun echoDoesNotOpenOrExtendWindow() {
        val echoes = WorkerEchoes()
        echoes.observe(writerClosed, expected = true, nowMs = 1_000L)
        assertFalse(echoes.isEcho(writerClosed, 1_100L))

        observe(echoes, deadAnnounce, 1_000L)
        assertTrue(observe(echoes, writerClosed, 3_500L))
        assertFalse(echoes.isEcho(writerClosed, 4_001L))
    }

    @Test fun closureLineWithTimeoutOrFailStaysVisible() {
        val echoes = WorkerEchoes()
        observe(echoes, deadAnnounce, 1_000L)
        assertFalse(
            echoes.isEcho(
                "[ВОРКЕР #3] Ошибка Writer: use of closed network connection: i/o timeout",
                1_500L,
            )
        )
        assertFalse(
            echoes.isEcho(
                "[ВОРКЕР #3] Ошибка Writer: write failed: use of closed network connection",
                1_500L,
            )
        )
    }

    @Test fun eofAfterTriggerStaysVisible() {
        val echoes = WorkerEchoes()
        observe(echoes, deadAnnounce, 1_000L)
        assertFalse(echoes.isEcho("[ВОРКЕР #3] Ошибка Reader: unexpected EOF", 1_500L))
        assertFalse(echoes.isEcho("[ВОРКЕР #3] Ошибка Reader: read: EOF", 1_500L))
    }

    @Test fun timePrefixDoesNotBreakWorkerDetection() {
        val echoes = WorkerEchoes()
        observe(
            echoes,
            "2026/12/15 10:00:00.123456 [ВОРКЕР #3] Поток пересоздаётся: эпизод восстановления сети",
            1_000L,
        )
        assertTrue(
            echoes.isEcho(
                "2026/12/15 10:00:01.000000 [ВОРКЕР #3] Ошибка Writer: write udp 10.0.0.2:443: use of closed network connection",
                1_500L,
            )
        )
    }
}

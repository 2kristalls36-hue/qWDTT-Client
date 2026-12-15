package com.wdtt.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SoftRestartRetryTest {
    @Test
    fun pauses_grow_then_stay_at_thirty_seconds() {
        assertEquals(listOf(3_000L, 5_000L, 10_000L, 20_000L, 30_000L, 30_000L, 30_000L),
            (0..6).map { SoftRestartRetry.delayMs(it) })
    }

    @Test
    fun negative_step_is_the_first_pause() {
        assertEquals(3_000L, SoftRestartRetry.delayMs(-1))
    }

    @Test
    fun journal_line_names_reason_and_pause_without_addresses() {
        val line = SoftRestartRetry.failLine("DNS недоступен", 10_000L)
        assertEquals("[Восстановление] перезапуск не удался (DNS недоступен): повтор через 10 с", line)
        assertFalse(Regex("""\d+\.\d+\.\d+\.\d+""").containsMatchIn(line))
    }
}

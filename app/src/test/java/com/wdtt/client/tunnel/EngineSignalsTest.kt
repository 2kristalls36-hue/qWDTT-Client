package com.wdtt.client

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineSignalsTest {
    @Test
    fun deferredRestartRequiresSameRecoveringEpisode() {
        assertTrue(EngineSignals.restartCurrent(1L, 1L, EngineSignals.RecoveryState.Recovering))
        assertFalse(EngineSignals.restartCurrent(1L, 2L, EngineSignals.RecoveryState.Recovering))
        assertFalse(EngineSignals.restartCurrent(1L, 1L, EngineSignals.RecoveryState.Healthy))
    }

    @Test
    fun vkWaitLine() {
        assertEquals(60, EngineSignals.vkWaitSeconds("VK_WAIT|60"))
        assertEquals(0, EngineSignals.vkWaitSeconds("VK_WAIT|0"))
        assertEquals(0, EngineSignals.vkWaitSeconds("VK_WAIT|-3"))
        assertNull(EngineSignals.vkWaitSeconds("VK_WAIT|abc"))
        assertNull(EngineSignals.vkWaitSeconds("[ГРУППА #1] VK ограничил запросы — повтор через 1m0s"))
        assertNull(EngineSignals.vkWaitSeconds("VK_AUTH_REQUIRED|hash"))
    }

    @Test
    fun zombieRestartsSlowDown() {
        assertEquals(90_000L, EngineSignals.zombieRestartDelayMs(0))
        assertEquals(180_000L, EngineSignals.zombieRestartDelayMs(1))
        assertEquals(360_000L, EngineSignals.zombieRestartDelayMs(2))
        assertEquals(600_000L, EngineSignals.zombieRestartDelayMs(3))
        assertEquals(600_000L, EngineSignals.zombieRestartDelayMs(10))
        assertEquals(90_000L, EngineSignals.zombieRestartDelayMs(-1))
    }

    @Test
    fun recoveryLine() {
        assertEquals(
            EngineSignals.RecoverySignal(3, EngineSignals.RecoveryState.Recovering),
            EngineSignals.recovery("RECOVERY|3|recovering"),
        )
        assertEquals(EngineSignals.RecoveryState.Restart, EngineSignals.recovery("RECOVERY|7|restart")?.state)
        assertEquals(EngineSignals.RecoveryState.Healthy, EngineSignals.recovery("RECOVERY|0|healthy")?.state)
        assertEquals(EngineSignals.RecoveryState.Suspect, EngineSignals.recovery("RECOVERY|1|suspect")?.state)
        assertNull(EngineSignals.recovery("RECOVERY|x|healthy"))
        assertNull(EngineSignals.recovery("RECOVERY|1|bogus"))
        assertNull(EngineSignals.recovery("RECOVERY|1"))
        assertNull(EngineSignals.recovery("VK_WAIT|5"))
        assertEquals("NET_CHANGED|4|address", EngineSignals.netChangedCommand(4, "address"))
    }

    @Test
    fun zombieIsHeldOnlyDuringAnActiveEpisode() {
        val r = EngineSignals.RecoveryState.Recovering
        assertTrue(EngineSignals.zombieSuppressed(r, 1_000, 1_000 + 59_999))
        assertFalse(EngineSignals.zombieSuppressed(r, 1_000, 1_000 + 60_000))
        assertFalse(EngineSignals.zombieSuppressed(EngineSignals.RecoveryState.Suspect, 1_000, 2_000))
        assertFalse(EngineSignals.zombieSuppressed(EngineSignals.RecoveryState.Healthy, 1_000, 2_000))
        assertFalse(EngineSignals.zombieSuppressed(null, 0, 2_000))
        assertFalse(EngineSignals.zombieSuppressed(r, 0, 2_000))
    }
}

package com.wdtt.client

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CallRecoveryTest {
    private val busy = MutableStateFlow(false)
    private var generation: Long? = 41L
    private var ready = true
    private val checks = mutableListOf<Long>()

    private suspend fun watch() = recoverAfterCalls(busy, { generation }, { ready }, { checks += it })

    @Test fun initialIdleDoesNothingAndASecondCallCancelsThePendingCheck() = runTest {
        backgroundScope.launch { watch() }
        advanceTimeBy(10_000)
        assertTrue(checks.isEmpty())
        busy.value = true
        runCurrent()
        busy.value = false
        advanceTimeBy(2_999)
        busy.value = true
        advanceTimeBy(9_000)
        assertTrue(checks.isEmpty())
        busy.value = false
        advanceTimeBy(2_999)
        assertTrue(checks.isEmpty())
        advanceTimeBy(10_000)
        assertEquals(listOf(41L), checks)
    }

    @Test fun waitsForDataEvenWhenTheNetworkIsStillTheSame() = runTest {
        ready = false
        busy.value = true
        backgroundScope.launch { watch() }
        runCurrent()
        busy.value = false
        advanceTimeBy(11_000)
        assertTrue(checks.isEmpty())
        ready = true
        advanceTimeBy(5_000)
        assertEquals(listOf(41L), checks)
    }

    @Test fun aStoppedOrReplacedConnectionIsLeftAlone() = runTest {
        backgroundScope.launch { watch() }
        for (new in listOf(null, 42L)) {
            generation = 41L
            busy.value = true
            runCurrent()
            busy.value = false
            advanceTimeBy(1_000)
            generation = new
            advanceTimeBy(40_000)
        }
        assertTrue(checks.isEmpty())
    }

    @Test fun neverStartsAConnectionAndDoesNotWaitForever() = runTest {
        generation = null
        busy.value = true
        backgroundScope.launch { watch() }
        runCurrent()
        generation = 41L
        busy.value = false
        advanceTimeBy(5_000)
        ready = false
        busy.value = true
        runCurrent()
        busy.value = false
        advanceTimeBy(60_000)
        ready = true
        advanceTimeBy(10_000)
        assertTrue(checks.isEmpty())
    }
}

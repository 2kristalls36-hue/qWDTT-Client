package com.wdtt.client

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NetworkRestartGateTest {
    @Test fun restartIsDroppedWhileWaitingForNetworkAndAllowedAfterReturn() {
        val gate = NetworkRestartGate()
        assertTrue(gate.mayRestart(running = true))

        gate.pause()
        assertFalse(gate.mayRestart(running = true))

        // resumeAfterNetworkReturn() clears the wait before restarting.
        gate.clear()
        assertTrue(gate.mayRestart(running = true))

        // A second loss after the return drops the restart again.
        gate.pause()
        assertFalse(gate.mayRestart(running = true))

        // networkConfirmed() clears only while the tunnel is running.
        gate.networkConfirmed(running = false)
        assertFalse(gate.mayRestart(running = true))
        gate.networkConfirmed(running = true)
        assertTrue(gate.mayRestart(running = true))
    }
}

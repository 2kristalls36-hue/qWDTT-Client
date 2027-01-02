package com.wdtt.client

import android.os.Looper
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NetworkLossGraceTest {
    private val grace = NetworkLossGrace()
    private var pauses = 0
    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    @Test fun shortGapKeepsTheEngine() {
        grace.start { pauses++ }
        advance(950)
        grace.cancel()
        advance(5_000)
        assertEquals(0, pauses)
    }

    @Test fun sustainedOutagePausesOnceAndOldTimersNeverFire() {
        grace.start { pauses++ }
        advance(200)
        grace.cancel()
        grace.start { pauses++ }
        advance(999)
        assertEquals(0, pauses)
        advance(1)
        assertEquals(1, pauses)
        advance(3_000)
        assertEquals(1, pauses)
    }
}

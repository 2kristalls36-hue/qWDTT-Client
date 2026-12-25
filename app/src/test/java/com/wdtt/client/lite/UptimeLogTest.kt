package com.wdtt.client.lite

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The connection history for 30 days: what is written, and what is left of it after a kill. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UptimeLogTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val t0 = 1_800_000_000_000L
    private val min = 60_000L

    @Before fun clean() { UptimeLog.reset(); context.filesDir.listFiles()?.filter { it.name.startsWith("uptime") }?.forEach { it.delete() } }
    @After fun after() = UptimeLog.reset()

    private fun marks() = UptimeLog.marks.value.map { (it.time - t0) / min to it.state }

    @Test fun statesFromTheTunnel() {
        fun of(running: Boolean = true, connecting: Boolean = false, reconnecting: Boolean = false, paused: Boolean = false, workers: Int = 8, lists: Boolean = false) =
            Uptime.of(running, connecting, reconnecting, paused, workers, lists)
        assertEquals(Uptime.Works, of())
        assertEquals(Uptime.Lists, of(lists = true))
        assertEquals(Uptime.Down, of(lists = true, workers = 0))
        assertEquals(Uptime.Down, of(reconnecting = true))
        assertEquals(Uptime.Down, of(running = false, connecting = true))
        assertEquals(Uptime.Paused, of(paused = true, workers = 0))
        assertEquals(Uptime.Off, of(running = false, lists = true))
    }

    @Test fun onlyChangesAreWritten() {
        UptimeLog.mark(context, Uptime.Off, t0)
        UptimeLog.mark(context, Uptime.Down, t0 + min)
        UptimeLog.mark(context, Uptime.Works, t0 + 2 * min)
        UptimeLog.mark(context, Uptime.Works, t0 + 3 * min)
        UptimeLog.mark(context, Uptime.Off, t0 + 4 * min)
        val expected = listOf(1L to Uptime.Down, 2L to Uptime.Works, 4L to Uptime.Off)
        assertEquals(expected, marks())
        UptimeLog.reset()
        UptimeLog.load(context, t0 + 10 * min)
        assertEquals(expected, marks())
    }

    @Test fun aKilledAppEndsAtTheLastSignOfLife() {
        UptimeLog.mark(context, Uptime.Works, t0)
        File(context.filesDir, "uptime.now").writeText("${t0 + 30 * min}")
        UptimeLog.reset()
        UptimeLog.load(context, t0 + 600 * min)
        assertEquals(listOf(0L to Uptime.Works, 30L to Uptime.Off), marks())
        // Read again: nothing more is added.
        UptimeLog.reset()
        UptimeLog.load(context, t0 + 700 * min)
        assertEquals(listOf(0L to Uptime.Works, 30L to Uptime.Off), marks())
    }

    @Test fun oldMarksGoAndTheStateThatWentOnStays() {
        val day = 24 * 60 * min
        val now = t0 + 100 * day
        val kept = UptimeMarks.prune(listOf(UptimeMark(t0, Uptime.Works), UptimeMark(now - day, Uptime.Off)), now)
        assertEquals(listOf(UptimeMark(now - UptimeMarks.KEEP_MS, Uptime.Works), UptimeMark(now - day, Uptime.Off)), kept)
        assertEquals(listOf(UptimeMark(now - day, Uptime.Down)),
            UptimeMarks.prune(listOf(UptimeMark(t0, Uptime.Off), UptimeMark(now - day, Uptime.Down)), now))
    }

    @Test fun aClockSetBackDoesNotStopTheHistory() {
        val set = UptimeMarks.add(listOf(UptimeMark(t0, Uptime.Works), UptimeMark(t0 + 60 * min, Uptime.Down)), Uptime.Off, t0 + 5 * min)
        assertEquals(listOf(UptimeMark(t0, Uptime.Works), UptimeMark(t0 + 5 * min, Uptime.Off)), set)
    }

    @Test fun brokenLinesArePassedOver() {
        assertEquals(listOf(UptimeMark(5, Uptime.Works), UptimeMark(9, Uptime.Off)), UptimeMarks.read("5 u\n7 \nxx\n8 q\n3 d\n9 x\n1"))
    }

    @Test fun theFileHoldsNoAddressesOrNames() {
        UptimeLog.mark(context, Uptime.Works, t0)
        assertTrue(File(context.filesDir, "uptime.log").readText().matches(Regex("\\d+ [xuwdp]\n")))
    }

    /** The tunnel's own states, as the service follows them. */
    @Test fun theServiceFollowsTheTunnel() {
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO)
        val tunnel = com.wdtt.client.TunnelManager
        fun last() = UptimeLog.marks.value.lastOrNull()?.state
        fun await(state: Uptime) {
            val until = System.nanoTime() + 20_000_000_000L
            while (last() != state && System.nanoTime() < until) Thread.sleep(20)
            assertEquals(state, last())
        }
        val network = org.robolectric.shadows.ShadowNetwork.newInstance(77)
        try {
            tunnel.isConnecting.value = true
            UptimeLog.follow(context, scope)
            await(Uptime.Down)
            tunnel.activeWorkers.value = 8; tunnel.running.value = true; tunnel.isConnecting.value = false
            await(Uptime.Works)
            // Whitelists count on the mobile network they were found on, and only there.
            DefaultNetwork.override = DefaultNetwork.Info(network, cellular = true)
            Whitelists.pretend(network, detected = true)
            await(Uptime.Lists)
            // The mobile network came up anew (each time another one for the system), the whitelists are still there.
            val again = org.robolectric.shadows.ShadowNetwork.newInstance(79)
            DefaultNetwork.override = DefaultNetwork.Info(again, cellular = true)
            await(Uptime.Works)
            Whitelists.pretend(again, detected = true)
            await(Uptime.Lists)
            DefaultNetwork.override = DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(78), cellular = false)
            await(Uptime.Works)
            tunnel.isReconnecting.value = true
            await(Uptime.Down)
            tunnel.isReconnecting.value = false; tunnel.trustedPause.value = "Home"; tunnel.activeWorkers.value = 0
            await(Uptime.Paused)
            tunnel.trustedPause.value = null; tunnel.activeWorkers.value = 8
            await(Uptime.Works)
            UptimeLog.release(context, scope)
            await(Uptime.Off)
        } finally {
            tunnel.running.value = false; tunnel.isConnecting.value = false; tunnel.isReconnecting.value = false
            tunnel.trustedPause.value = null; tunnel.activeWorkers.value = 0
            DefaultNetwork.override = null
            scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        }
    }
}

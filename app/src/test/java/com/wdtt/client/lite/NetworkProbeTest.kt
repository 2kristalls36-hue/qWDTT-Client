package com.wdtt.client.lite

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.ServerSocket

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NetworkProbeTest {
    private val overCellular = Whitelists.overCellular

    @After fun clean() {
        ServerPing.forget()
        Whitelists.forget()
        Whitelists.overCellular = overCellular
        DefaultNetwork.override = null
    }

    /** On Wi‑Fi the mobile network is checked over itself, and not again for a while. */
    @Test fun onWifiTheMobileNetworkIsChecked() = kotlinx.coroutines.runBlocking<Unit> {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val wifi = DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(7), cellular = false)
        DefaultNetwork.override = wifi
        var asked = 0
        Whitelists.overCellular = { _, _ -> asked++; Whitelists.Verdict.Detected }
        Whitelists.check(context, wifi)
        assertEquals(true, Whitelists.detected.value)
        Whitelists.check(context, wifi)
        assertEquals(1, asked)
        // No mobile network (mobile data off): nothing said.
        Whitelists.forget()
        Whitelists.overCellular = { _, _ -> asked++; null }
        Whitelists.check(context, wifi)
        assertEquals(false, Whitelists.detected.value)
        assertEquals(2, asked)
    }

    /** Allowed services answer, the outside ones do not: whitelists. */
    @Test fun whitelistVerdict() {
        assertEquals(Whitelists.Verdict.Detected, Whitelists.verdict(listOf(true, false), listOf(false, false)))
        // One outside service answering is enough to say the network is open.
        assertEquals(Whitelists.Verdict.None, Whitelists.verdict(listOf(true, true), listOf(false, true)))
        // Nothing answers: no internet, not whitelists.
        assertEquals(Whitelists.Verdict.NoInternet, Whitelists.verdict(listOf(false, false), listOf(false, false)))
    }

    /** Wi‑Fi has no whitelists: nothing is checked and nothing reported. */
    @Test fun notOnWifi() {
        kotlinx.coroutines.runBlocking { Whitelists.check(androidx.test.core.app.ApplicationProvider.getApplicationContext(), DefaultNetwork.Info(network = null, cellular = false)) }
        assertEquals(false, Whitelists.detected.value)
    }

    @Test fun pingOfAServerThatAnswers() {
        ServerSocket(0).use { server ->
            val r = kotlinx.coroutines.runBlocking { ServerPing.measure("127.0.0.1", server.localPort, network = null) }
            assertTrue("got $r", r is ServerPing.Result.Ms)
            assertEquals(r, ServerPing.results.value["127.0.0.1"])
        }
    }

    @Test fun serverThatDoesNotAnswerIsUnreachable() {
        val port = ServerSocket(0).use { it.localPort }
        val r = ServerPing.probe("127.0.0.1", port, network = null)
        assertEquals(ServerPing.Result.Unreachable, r)
    }
}

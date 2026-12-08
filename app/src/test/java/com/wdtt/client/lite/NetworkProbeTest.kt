package com.wdtt.client.lite

import kotlinx.coroutines.flow.first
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
    private val probe = Whitelists.probe

    @After fun clean() {
        ServerPing.forget()
        Whitelists.forget()
        Whitelists.overCellular = overCellular
        Whitelists.probe = probe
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

    /**
     * The last finding for the operator is shown at once, while the new check is still
     * running; the check then has the last word.
     */
    @Test fun rememberedFindingShownAtOnce() = kotlinx.coroutines.runBlocking<Unit> {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        org.robolectric.Shadows.shadowOf(context.getSystemService(android.telephony.TelephonyManager::class.java)).setNetworkOperator("25001")
        val first = DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(11), cellular = true)
        DefaultNetwork.override = first
        Whitelists.probe = { Whitelists.Verdict.Detected }
        Whitelists.check(context, first)
        assertEquals(true, Whitelists.detected.value)

        // The app started again, on the same operator: said before any answer.
        Whitelists.forget()
        val answer = kotlinx.coroutines.CompletableDeferred<Whitelists.Verdict>()
        Whitelists.probe = { answer.await() }
        val next = DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(12), cellular = true)
        DefaultNetwork.override = next
        Whitelists.request(context, next)
        assertEquals(true, Whitelists.detected.value)
        // The whitelists are gone: the check says so.
        answer.complete(Whitelists.Verdict.None)
        kotlinx.coroutines.withTimeout(5_000) { Whitelists.detected.first { !it } }

        // Another operator: nothing remembered, nothing said before the check.
        Whitelists.forget()
        org.robolectric.Shadows.shadowOf(context.getSystemService(android.telephony.TelephonyManager::class.java)).setNetworkOperator("25002")
        Whitelists.probe = { kotlinx.coroutines.awaitCancellation() }
        Whitelists.request(context, DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(13), cellular = true))
        assertEquals(false, Whitelists.detected.value)
    }

    /** A check over Wi‑Fi that was cut short does not hold back the next one. */
    @Test fun cutShortCheckIsRepeated() = kotlinx.coroutines.runBlocking<Unit> {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val wifi = DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(8), cellular = false)
        DefaultNetwork.override = wifi
        Whitelists.overCellular = { _, _ -> kotlinx.coroutines.awaitCancellation() }
        kotlinx.coroutines.withTimeoutOrNull(200) { Whitelists.check(context, wifi) }
        var asked = 0
        Whitelists.overCellular = { _, _ -> asked++; Whitelists.Verdict.Detected }
        Whitelists.check(context, wifi)
        assertEquals(1, asked)
        assertEquals(true, Whitelists.detected.value)
    }

    /** Allowed services answer, the outside ones do not: whitelists. */
    @Test fun whitelistVerdict() {
        assertEquals(Whitelists.Verdict.Detected, Whitelists.verdict(listOf(true, false), listOf(false, false)))
        // One outside service answering is enough to say the network is open.
        assertEquals(Whitelists.Verdict.None, Whitelists.verdict(listOf(true, true), listOf(false, true)))
        // Nothing answers: no internet, not whitelists.
        assertEquals(Whitelists.Verdict.NoInternet, Whitelists.verdict(listOf(false, false), listOf(false, false)))
        // An outside one answered before the allowed ones: open, without waiting for them.
        assertEquals(Whitelists.Verdict.None, Whitelists.verdict(listOf(false, false), listOf(true, false)))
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

    /** The notification shows the finding only for the network it was found on. */
    @org.junit.Test fun notificationShowsTheFindingOnlyOnItsNetwork() {
        val here = org.robolectric.shadows.ShadowNetwork.newInstance(31)
        val other = org.robolectric.shadows.ShadowNetwork.newInstance(32)
        Whitelists.pretend(here, detected = true)
        org.junit.Assert.assertTrue(Whitelists.shownFor(here))
        org.junit.Assert.assertFalse(Whitelists.shownFor(other))
        org.junit.Assert.assertFalse(Whitelists.shownFor(null))
        Whitelists.pretend(here, detected = false)
        org.junit.Assert.assertFalse(Whitelists.shownFor(here))
    }
}

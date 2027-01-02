package com.wdtt.client.lite

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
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
    @Test fun oldWifiCheckDoesNotHoldNewMobileRequest() = kotlinx.coroutines.runBlocking<Unit> {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val wifi = DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(41), cellular = false)
        DefaultNetwork.override = wifi
        Whitelists.busy = { false }
        val entered = kotlinx.coroutines.CompletableDeferred<Unit>()
        Whitelists.overCellular = { _, _ -> entered.complete(Unit); kotlinx.coroutines.awaitCancellation() }
        val old = Whitelists.request(context, wifi)!!
        kotlinx.coroutines.withTimeout(5000) { entered.await() }
        assertTrue(Whitelists.request(context, wifi) === old)
        val mobile = DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(42), cellular = true)
        DefaultNetwork.override = mobile
        Whitelists.probe = { Whitelists.Verdict.None }
        val next = Whitelists.request(context, mobile)!!
        kotlinx.coroutines.withTimeout(5000) { next.join(); old.join() }
        assertTrue(old.isCancelled)
        assertTrue(!next.isCancelled)
    }

    @Test fun newOperatorDoesNotInheritPreviousFinding() = kotlinx.coroutines.runBlocking<Unit> {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val radio = org.robolectric.Shadows.shadowOf(context.getSystemService(android.telephony.TelephonyManager::class.java))
        radio.setNetworkOperator("25001")
        val first = DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(45), cellular = true)
        DefaultNetwork.override = first
        Whitelists.busy = { false }
        Whitelists.probe = { Whitelists.Verdict.Detected }
        Whitelists.request(context, first)!!.join()
        assertTrue(Whitelists.shownFor(first.network))
        radio.setNetworkOperator("25002")
        val second = DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(46), cellular = true)
        DefaultNetwork.override = second
        Whitelists.probe = { kotlinx.coroutines.awaitCancellation() }
        Whitelists.request(context, second)
        assertEquals(false, Whitelists.shownFor(second.network))
    }

    @Test fun badgeByMobileState() {
        assertEquals(null, Whitelists.classify(false, true, Whitelists.Verdict.Detected))
        assertEquals(Whitelists.Badge.Unavailable, Whitelists.classify(true, false, Whitelists.Verdict.None))
        assertEquals(Whitelists.Badge.Unknown, Whitelists.classify(true, true, null))
        assertEquals(Whitelists.Badge.Unknown, Whitelists.classify(true, true, Whitelists.Verdict.NoInternet))
        assertEquals(Whitelists.Badge.Clear, Whitelists.classify(true, true, Whitelists.Verdict.None))
        assertEquals(Whitelists.Badge.Detected, Whitelists.classify(true, true, Whitelists.Verdict.Detected))
    }

    private val overCellular = Whitelists.overCellular
    private val probe = Whitelists.probe
    private val busy = Whitelists.busy

    @After fun clean() {
        ServerPing.forget()
        Whitelists.forget()
        Whitelists.overCellular = overCellular
        Whitelists.probe = probe
        Whitelists.busy = busy
        DefaultNetwork.override = null
    }

    /**
     * During a phone call the mobile network is not checked (data stops, only some
     * services answer, which looks like whitelists): the check waits for the call to end.
     */
    @Test fun notCheckedDuringCall() = kotlinx.coroutines.runBlocking<Unit> {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val mobile = DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(21), cellular = true)
        DefaultNetwork.override = mobile
        var calling = true
        Whitelists.busy = { calling }
        var asked = 0
        Whitelists.probe = { asked++; Whitelists.Verdict.None }
        val job = launch(kotlinx.coroutines.Dispatchers.IO) { Whitelists.check(context, mobile) }
        kotlinx.coroutines.delay(500)
        assertEquals(0, asked)
        calling = false
        kotlinx.coroutines.withTimeout(5_000) { job.join() }
        assertEquals(1, asked)
        assertEquals(false, Whitelists.detected.value)
    }

    /** A call that starts while the services are asked: that answer is dropped and asked again. */
    @Test fun callDuringCheckIsAskedAgain() = kotlinx.coroutines.runBlocking<Unit> {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val mobile = DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(22), cellular = true)
        DefaultNetwork.override = mobile
        var calling = false
        Whitelists.busy = { calling }
        val answers = ArrayDeque(listOf(Whitelists.Verdict.Detected, Whitelists.Verdict.None))
        Whitelists.probe = {
            val v = answers.removeFirst()
            // The call rings while the first answer comes; it is over by the next look.
            calling = v == Whitelists.Verdict.Detected
            v
        }
        val job = launch(kotlinx.coroutines.Dispatchers.IO) { Whitelists.check(context, mobile) }
        kotlinx.coroutines.delay(300)
        calling = false
        kotlinx.coroutines.withTimeout(8_000) { job.join() }
        assertEquals(false, Whitelists.detected.value)
        assertTrue(answers.isEmpty())
    }

    /** Whitelists appearing on a network checked before are confirmed by a second check. */
    @Test fun appearingWhitelistsConfirmed() = kotlinx.coroutines.runBlocking<Unit> {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val mobile = DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(23), cellular = true)
        DefaultNetwork.override = mobile
        Whitelists.busy = { false }
        Whitelists.probe = { Whitelists.Verdict.None }
        Whitelists.check(context, mobile)
        assertEquals(false, Whitelists.detected.value)
        // The system no longer finds the internet: checked again at once, not after a minute.
        val lost = mobile.copy(validated = false)
        DefaultNetwork.override = lost
        // A short drop: whitelists for a moment, then not.
        val drop = ArrayDeque(listOf(Whitelists.Verdict.Detected, Whitelists.Verdict.None))
        Whitelists.probe = { drop.removeFirst() }
        Whitelists.check(context, lost)
        assertEquals(false, Whitelists.detected.value)
        assertTrue(drop.isEmpty())
        // Real whitelists: both checks say so.
        val back = lost.copy(validated = true)
        DefaultNetwork.override = back
        Whitelists.probe = { Whitelists.Verdict.Detected }
        Whitelists.check(context, back)
        assertEquals(true, Whitelists.detected.value)
    }

    /**
     * Report 5: all requests failed at once for a moment on a working network, and the badge
     * stood grey for a minute. Now asked again; only a lasting silence is «no internet».
     */
    @Test fun momentOfSilenceDoesNotTurnTheBadgeGrey() = kotlinx.coroutines.runBlocking<Unit> {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        org.robolectric.Shadows.shadowOf(context.packageManager)
            .setSystemFeature(android.content.pm.PackageManager.FEATURE_TELEPHONY, true)
        org.robolectric.Shadows.shadowOf(context.getSystemService(android.telephony.TelephonyManager::class.java))
            .setSimState(android.telephony.TelephonyManager.SIM_STATE_READY)
        org.robolectric.Shadows.shadowOf(context.getSystemService(android.telephony.TelephonyManager::class.java))
            .setDataEnabled(true)
        val mobile = DefaultNetwork.Info(org.robolectric.shadows.ShadowNetwork.newInstance(24), cellular = true)
        DefaultNetwork.override = mobile
        Whitelists.busy = { false }
        val answers = ArrayDeque(listOf(Whitelists.Verdict.NoInternet, Whitelists.Verdict.None))
        Whitelists.probe = { answers.removeFirst() }
        Whitelists.check(context, mobile)
        assertTrue(answers.isEmpty())
        assertEquals(Whitelists.Badge.Clear, Whitelists.notice.value?.badge)

        // A lasting silence: said after the repeats.
        val lost = mobile.copy(validated = false)
        DefaultNetwork.override = lost
        var asked = 0
        Whitelists.probe = { asked++; Whitelists.Verdict.NoInternet }
        Whitelists.check(context, lost)
        assertEquals(1 + Whitelists.EMPTY_RETRIES, asked)
        assertEquals(Whitelists.Badge.Unknown, Whitelists.notice.value?.badge)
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

    @Test fun switchingPortsDoesNotReuseTheOldPing() = kotlinx.coroutines.runBlocking<Unit> {
        val host = "127.0.0.1"
        ServerSocket(0).use { server ->
            val closedPort = ServerSocket(0).use { it.localPort }
            assertTrue(ServerPing.measure(host, server.localPort, network = null) is ServerPing.Result.Ms)
            assertEquals(ServerPing.Result.Unreachable, ServerPing.measure(host, closedPort, network = null))
            assertEquals(ServerPing.Result.Unreachable, ServerPing.results.value[host])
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
        // Found in the mobile network while the device is on Wi‑Fi: not of the network in use.
        Whitelists.pretend(here, detected = true, overWifi = true)
        org.junit.Assert.assertFalse(Whitelists.shownFor(here))
        Whitelists.pretend(here, detected = false)
        org.junit.Assert.assertFalse(Whitelists.shownFor(here))
    }
}

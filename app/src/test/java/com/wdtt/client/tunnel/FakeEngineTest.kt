package com.wdtt.client.tunnel

import android.app.Application
import android.os.Looper
import android.webkit.CookieManager
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.GoDnsProbe
import com.wdtt.client.ProfilesStore
import com.wdtt.client.RawTunEngine
import com.wdtt.client.SettingsStore
import com.wdtt.client.TunnelManager
import com.wdtt.client.TunnelParams
import com.wdtt.client.VkTurnCreds
import com.wdtt.client.lite.AccountCalls
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * [TunnelManager] with an engine that is a shell script: it reports streams and traffic, and
 * dies or refuses when the test says so. The VPN interface is taken as raised at once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class FakeEngineTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private lateinit var dir: File
    private lateinit var dns: DatagramSocket
    @Volatile private var dnsAnswers = true

    /** Whether the connection was ever seen as given up: the service stops itself on that. */
    private var gaveUp = false

    /** The addresses the VPN interface was raised with. */
    private val raised = java.util.concurrent.CopyOnWriteArrayList<String>()

    private val script = """
        #!/bin/bash
        dir="${'$'}(dirname "${'$'}0")"
        n=${'$'}((${'$'}(cat "${'$'}dir/count" 2>/dev/null || echo 0) + 1)); echo ${'$'}n > "${'$'}dir/count"
        printf '%s\n' "${'$'}*" > "${'$'}dir/args.${'$'}n"
        if ! { [ -f "${'$'}dir/refuse" ] && grep -q -- '-vk-auth teams' "${'$'}dir/args.${'$'}n"; }; then
          printf '%s\n' "╔══════ RAW Конфиг ══════╗" "║ IP = 10.67.0.2 ║" "║ DNS = 1.1.1.1 ║" "║ MTU = 1280 ║" "╚════════════════════════╝"
        fi
        mb=0
        while true; do
          if [ -f "${'$'}dir/refuse" ] && grep -q -- '-vk-auth teams' "${'$'}dir/args.${'$'}n"; then
            echo "VK_TEAMS_UNAVAILABLE|нет доступа"
          else
            mb=${'$'}((mb + 2))
            echo "[СТАТИСТИКА] Активных: 8 | Трафик: ${'$'}mb.00 МБ | ↓${'$'}((mb / 2)).00 МБ / ↑${'$'}((mb / 2)).00 МБ | Пинг: 40 мс"
          fi
          if [ -f "${'$'}dir/die.${'$'}n" ]; then exit 3; fi
          read -r -t 0.2 line; code=${'$'}?
          if [ "${'$'}line" = STOP ] || [ ${'$'}code = 1 ]; then exit 0; fi
        done
    """.trimIndent() + "\n"

    @Before fun setUp() {
        com.wdtt.client.testing.FakeAndroidKeyStore.install()
        dir = File(app.cacheDir, "engine").apply { deleteRecursively(); mkdirs() }
        File(dir, "libclient.so").apply { writeText(script); setExecutable(true) }
        app.applicationInfo.nativeLibraryDir = dir.path
        dns = DatagramSocket(0, InetAddress.getByName("127.0.0.1"))
        GoDnsProbe.dnsPort = dns.localPort
        thread(isDaemon = true) {
            val buf = ByteArray(512)
            while (!dns.isClosed) runCatching {
                val p = DatagramPacket(buf, buf.size)
                dns.receive(p)
                if (dnsAnswers) {
                    buf[2] = 0x81.toByte(); buf[3] = 0x80.toByte()
                    dns.send(DatagramPacket(buf, p.length, p.socketAddress))
                }
            }
        }
        raised.clear()
        TunnelManager.startVpnInterface = { _, ip, dns, mtu, _ -> raised += "$ip $dns $mtu"; RawTunEngine.running = true }
        gaveUp = false
    }

    @After fun tearDown() {
        TunnelManager.stop(force = true)
        await(5_000) { !TunnelManager.running.value }
        Thread.sleep(600)
        dns.close()
        TunnelManager.startVpnInterface = RawTunEngine::start
        GoDnsProbe.dnsPort = 53
        TunnelManager.accountSignIn = { context, calls -> com.wdtt.client.VkAuthWebViewManager.authenticateAll(context, calls) }
        CookieManager.getInstance().removeAllCookies(null)
    }

    private fun params(auth: String = SettingsStore.VK_AUTH_TEAMS) = TunnelParams(
        peer = "203.0.113.5:56003", vkHashes = "call0000000000000000", workersPerHash = 8,
        port = DatagramSocket(0).use { it.localPort }, connectionPassword = "secret", vkAuthMode = auth,
        goDnsArg = "custom:127.0.0.1",
    )

    private val runs get() = runCatching { File(dir, "count").readText().trim().toInt() }.getOrDefault(0)
    private fun args(n: Int) = File(dir, "args.$n").readText()
    private val alive get() = TunnelManager.running.value || TunnelManager.isConnecting.value || TunnelManager.isReconnecting.value

    private fun await(ms: Long, done: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            shadowOf(Looper.getMainLooper()).idle()
            if (!alive) gaveUp = true
            if (done()) return true
            Thread.sleep(20)
        }
        return false
    }

    private fun connect(auth: String = SettingsStore.VK_AUTH_TEAMS) {
        TunnelManager.start(app, params(auth))
        assertTrue("connected", await(15_000) { TunnelManager.activeWorkers.value == 8 && (TunnelManager.trafficDownMb.value ?: 0.0) >= 3.0 })
        gaveUp = false
    }

    /** RAW only, with the address of the server and the model of the phone; the proxy is gone. */
    @Test fun theEngineIsAskedForTheVpnAndToldTheModel() {
        connect()
        assertEquals(listOf("10.67.0.2 1.1.1.1 1280"), raised)
        assertTrue(args(1).contains("-mode rawtun"))
        val model = com.wdtt.client.deviceModel(android.os.Build.MANUFACTURER, android.os.Build.MODEL)
        assertEquals(model.isNotEmpty(), args(1).contains("-device-model $model"))
        assertFalse(args(1).contains("socks"))
    }

    /** The engine process dies by itself: it is started again and the session goes on. */
    @Test fun aCrashOfTheEngineIsRecovered() {
        connect()
        val since = TunnelManager.connectedSinceMs.value
        File(dir, "die.1").createNewFile()
        assertTrue("started again", await(30_000) { runs == 2 && TunnelManager.activeWorkers.value == 8 && !TunnelManager.isReconnecting.value })
        assertFalse("given up in between", gaveUp)
        assertEquals("the same session", since, TunnelManager.connectedSinceMs.value)
    }

    /** A restart for the network keeps the time and the traffic of the session. */
    @Test fun aRestartKeepsTheSession() {
        connect()
        val since = TunnelManager.connectedSinceMs.value
        val before = TunnelManager.trafficDownMb.value ?: 0.0
        TunnelManager.restartTransport("проверка")
        assertTrue("started again", await(20_000) { runs == 2 && TunnelManager.activeWorkers.value == 8 && !TunnelManager.isReconnecting.value })
        assertFalse("given up in between", gaveUp)
        assertEquals("the same session", since, TunnelManager.connectedSinceMs.value)
        assertTrue("traffic goes on", await(5_000) { (TunnelManager.trafficDownMb.value ?: 0.0) > before })
    }

    /** VK Teams gives no access, the account is signed in: the same connection goes on with it. */
    @Test fun withoutVkTeamsTheConnectionGoesOnThroughTheAccount() {
        CookieManager.getInstance().setCookie("https://vk.com", "remixsid=0123456789abcdef")
        AccountCalls.isEnded = { _, _ -> false }
        AccountCalls.create = { _, n -> Thread.sleep(3_000); Result.success(List(n) { "account-call-000000$it" }) }
        TunnelManager.accountSignIn = { _, calls ->
            Thread.sleep(500)
            calls.associateWith { VkTurnCreds("user", "pass", listOf("turn:198.51.100.7:3478")) }
        }
        val store = ProfilesStore(app)
        val id = runBlocking {
            store.saveProfile(com.wdtt.client.ConnectionProfile(id = "p1", name = "P", peer = "203.0.113.5:56003", vkHashes = "", workersPerHash = 8, listenPort = 9000, password = "secret"))
            SettingsStore(app).saveCurrentProfile("p1", "P")
            "p1"
        }
        File(dir, "refuse").createNewFile()
        TunnelManager.start(app, params())
        assertTrue("the engine started", await(15_000) { runs == 1 })
        gaveUp = false
        assertTrue("through the account", await(30_000) { runs == 2 && TunnelManager.activeWorkers.value == 8 })
        assertFalse("given up in between", gaveUp)
        assertTrue(args(2).contains("-vk-auth account"))
        // The next restart of the transport keeps to the account.
        TunnelManager.restartTransport("проверка")
        assertTrue("restarted", await(20_000) { runs == 3 && TunnelManager.activeWorkers.value == 8 && !TunnelManager.isReconnecting.value })
        assertTrue(args(3).contains("-vk-auth account"))
        // And the traffic is counted to the profile: every few seconds and, in full, at the end.
        fun saved() = runBlocking { store.profiles.first().first { it.id == id }.trafficMb }
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofSeconds(6))
        assertTrue("saved on the way", await(10_000) { saved() >= 2.0 })
        await(1_500) { false }
        val shown = (TunnelManager.trafficDownMb.value ?: 0.0) + (TunnelManager.trafficUpMb.value ?: 0.0)
        TunnelManager.stop(force = true)
        assertTrue("saved at the end: ${saved()} of $shown", await(10_000) { saved() >= shown - 0.01 })
    }

    /** A recovery that cannot start the engine (no DNS yet) does not switch the connection off. */
    @Test fun aRecoveryWithoutTheNetworkKeepsTrying() {
        connect()
        dnsAnswers = false
        File(dir, "die.1").createNewFile()
        await(32_000) { false }
        assertFalse("given up", gaveUp)
        dnsAnswers = true
        assertTrue("started again", await(45_000) { runs == 2 && TunnelManager.activeWorkers.value == 8 })
        assertFalse("given up in between", gaveUp)
    }
}

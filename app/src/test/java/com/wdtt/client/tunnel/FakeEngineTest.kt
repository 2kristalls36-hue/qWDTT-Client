package com.wdtt.client.tunnel

import android.app.Application
import android.content.Intent
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.wdtt.client.lite.AutoConnect
import com.wdtt.client.lite.LiteSettings
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Looper
import android.webkit.CookieManager
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.GoDnsProbe
import com.wdtt.client.ProfilesStore
import com.wdtt.client.RawTunEngine
import com.wdtt.client.SettingsStore
import com.wdtt.client.TunnelManager
import com.wdtt.client.TunnelParams
import com.wdtt.client.TunnelService
import com.wdtt.client.VkTurnCreds
import com.wdtt.client.lite.AccountCalls
import java.io.File
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.time.Duration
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
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowNetworkCapabilities
import org.robolectric.shadows.ShadowNetworkInfo
import org.robolectric.shadows.ShadowSystemClock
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
          if [[ "${'$'}line" == NET_CHANGED* ]]; then
            echo "${'$'}line" >> "${'$'}dir/probes"
            epoch=${'$'}(echo "${'$'}line" | cut -d'|' -f2)
            echo "RECOVERY|${'$'}epoch|suspect"
            if [ -f "${'$'}dir/unanswered" ]; then
              echo "RECOVERY|${'$'}epoch|recovering"
              echo "RECOVERY|${'$'}epoch|restart"
            else
              echo "RECOVERY|${'$'}epoch|healthy"
            fi
          fi
          if [ "${'$'}line" = STOP ] || [ ${'$'}code = 1 ]; then exit 0; fi
        done
    """.trimIndent() + "\n"

    private companion object {
        // Robolectric resets elapsedRealtime between tests, while TunnelManager retains
        // its five-minute restart window. Give independent sessions separate windows.
        var sessionStart = Duration.ZERO
    }

    @Before fun setUp() {
        sessionStart = sessionStart.plusMinutes(6)
        ShadowSystemClock.advanceBy(sessionStart)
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
        // The simulated ACC sleep can be longer than the interval between fixtures.
        sessionStart = Duration.ofMillis(android.os.SystemClock.elapsedRealtime())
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

    /** The engine and the VPN were killed in standby. No fresh boot and no user tap. */
    @Suppress("DEPRECATION")
    @Test fun accWakeRestoresTheActiveProfileWhenMobileDataIsLate() {
        val manager = shadowOf(app.getSystemService(ConnectivityManager::class.java))
        val lite = LiteSettings(app)
        val settings = SettingsStore(app)
        val profiles = ProfilesStore(app)
        // Direct the real DNS check to the fixture's loopback socket.
        val prefs = org.robolectric.util.ReflectionHelpers.getField<androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>>(settings, "dataStore")
        val preset = stringPreferencesKey("go_dns_preset")
        val custom = stringPreferencesKey("go_dns_custom")
        val profile = runBlocking {
            SettingsStore.awaitMigrations(app)
            lite.saveConnectOnBoot(true)
            lite.saveConnectMethod(com.wdtt.client.lite.ConnectMethod.Teams)
            val profile = profiles.createProfile("Машина", "203.0.113.7", "", 8, params().port, "test")
            settings.saveCurrentProfile(profile.id, profile.name)
            prefs.edit { it[preset] = "custom"; it[custom] = "127.0.0.1" }
            profile
        }
        org.robolectric.shadows.ShadowVpnService.setPrepareResult(null)
        manager.setActiveNetworkInfo(null)
        connect()
        assertTrue("the working session was not remembered", await(5_000) { AutoConnect.session(app) != 0L })
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
        shadowOf(Looper.getMainLooper()).idle()
        TunnelManager.stop(force = true) // unexpected loss of the service, without a STOP command
        shadowOf(Looper.getMainLooper()).idle()
        ShadowSystemClock.advanceBy(Duration.ofMinutes(10))
        app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
        var start: Intent? = null
        assertTrue("no automatic start after sleep", await(5_000) {
            start = shadowOf(app).nextStartedService
            start?.action == AutoConnect.RESTORE
        })
        val controller = Robolectric.buildService(TunnelService::class.java, start).create().startCommand(0, 1)
        try {
            val main = shadowOf(Looper.getMainLooper())
            main.idleFor(Duration.ofSeconds(8))
            assertEquals(1, runs)
            assertTrue(TunnelManager.isConnecting.value)
            val cm = controller.get().getSystemService(ConnectivityManager::class.java)
            val info = ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED,
                ConnectivityManager.TYPE_MOBILE, 0, true, true)
            manager.setActiveNetworkInfo(info)
            val caps = ShadowNetworkCapabilities.newInstance()
            shadowOf(caps).apply {
                addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
                addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
                addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            }
            manager.setNetworkCapabilities(checkNotNull(cm.activeNetwork), caps)
            controller.get().onStartCommand(start, 0, 2) // repeated ACC event during the wait
            val ready = await(10_000) {
                main.idleFor(Duration.ofMillis(200))
                runs == 2 && TunnelManager.activeWorkers.value == 8 && !TunnelManager.isConnecting.value
            }
            assertTrue("active profile did not recover: " + com.wdtt.client.lite.RawLog.snapshot().takeLast(6), ready)
            assertTrue(args(2).contains("203.0.113.7"))
            assertEquals(2, raised.size)
            controller.get().onStartCommand(Intent("STOP"), 0, 3)
            main.idle()
            assertEquals(0L, AutoConnect.session(app))
        } finally {
            controller.destroy()
            runBlocking {
                lite.saveConnectOnBoot(false)
                profiles.deleteProfile(profile.id)
                settings.saveCurrentProfile("", "")
                prefs.edit { it.remove(preset); it.remove(custom) }
            }
        }
    }

    /** The foreground service survives ACC, but Android detached the local VPN interface. */
    @Suppress("DEPRECATION")
    @Test fun wakeReplacesAMissingVpnInterfaceWithoutEndingTheSession() {
        val lite = LiteSettings(app)
        runBlocking { lite.saveConnectOnBoot(true) }
        val cm = app.getSystemService(ConnectivityManager::class.java)
        val manager = shadowOf(cm)
        manager.setActiveNetworkInfo(ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED,
            ConnectivityManager.TYPE_MOBILE, 0, true, true))
        val caps = ShadowNetworkCapabilities.newInstance()
        shadowOf(caps).apply {
            addTransportType(NetworkCapabilities.TRANSPORT_CELLULAR)
            addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
            addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
        }
        manager.setNetworkCapabilities(checkNotNull(cm.activeNetwork), caps)
        org.robolectric.shadows.ShadowVpnService.setPrepareResult(null)
        val service = Robolectric.buildService(TunnelService::class.java).create()
        try {
            connect()
            val since = TunnelManager.connectedSinceMs.value
            app.sendBroadcast(Intent(Intent.ACTION_SCREEN_OFF))
            shadowOf(Looper.getMainLooper()).idle()
            ShadowSystemClock.advanceBy(Duration.ofMinutes(10))
            // The fixture has a running engine but no live VpnService descriptor.
            app.sendBroadcast(Intent(Intent.ACTION_SCREEN_ON))
            assertTrue("the missing VPN was not rebuilt", await(10_000) {
                runs == 2 && TunnelManager.activeWorkers.value == 8 && !TunnelManager.isReconnecting.value
            })
            assertEquals(since, TunnelManager.connectedSinceMs.value)
            assertEquals(2, raised.size)
            assertFalse(gaveUp)
        } finally {
            service.destroy()
            runBlocking { lite.saveConnectOnBoot(false) }
            AutoConnect.forget(app)
            TunnelManager.setNetMobile(false)
        }
    }

    /** Two Android default paths without a Wi-Fi onLost, then a data outage on the same mobile network. */
    @Suppress("DEPRECATION")
    @Test fun weakWifiAndCellHandoverProbeBeforeReplacingTheTransport() {
        val service = Robolectric.buildService(TunnelService::class.java).create()
        val cm = service.get().getSystemService(ConnectivityManager::class.java)
        val manager = shadowOf(cm)
        val callbacks = manager.networkCallbacks.toList()
        manager.setNetworkCallbacksEnabled(false)
        fun path(cellular: Boolean, suspended: Boolean = false, announce: Boolean = true) {
            val type = if (cellular) ConnectivityManager.TYPE_MOBILE else ConnectivityManager.TYPE_WIFI
            val info = ShadowNetworkInfo.newInstance(android.net.NetworkInfo.DetailedState.CONNECTED, type, 0, true, true)
            manager.setActiveNetworkInfo(info)
            val network = checkNotNull(cm.activeNetwork)
            val caps = ShadowNetworkCapabilities.newInstance()
            val state = shadowOf(caps)
            state.addTransportType(if (cellular) NetworkCapabilities.TRANSPORT_CELLULAR else NetworkCapabilities.TRANSPORT_WIFI)
            state.addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            state.addCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
            if (suspended) state.removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
            else state.addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
            manager.setNetworkCapabilities(network, caps)
            if (announce) callbacks.forEach { it.onAvailable(network) }
            callbacks.forEach { it.onCapabilitiesChanged(network, caps) }
        }
        try {
            path(cellular = false)
            connect()
            val since = TunnelManager.connectedSinceMs.value
            val probes = File(dir, "probes")
            path(cellular = true)
            repeat(6) { path(cellular = true, announce = false) }
            assertTrue("mobile default was not checked", await(3_000) { probes.exists() && probes.length() > 0 })
            // The old four-second fallback must not restart a responsive engine.
            assertFalse("unconditional restart", await(4_300) { runs > 1 })
            assertEquals(1, probes.readLines().size)
            path(cellular = true, suspended = true, announce = false)
            File(dir, "unanswered").createNewFile()
            path(cellular = true, announce = false)
            val replaced = await(15_000) {
                runs == 2 && TunnelManager.activeWorkers.value == 8 && !TunnelManager.isReconnecting.value
            }
            assertTrue("stalled mobile transport not replaced: runs=$runs, " +
                com.wdtt.client.lite.RawLog.snapshot().filter { "[Восстановление]" in it }.takeLast(8), replaced)
            assertEquals(2, probes.readLines().size)
            assertEquals(since, TunnelManager.connectedSinceMs.value)
            assertFalse(gaveUp)
        } finally {
            manager.setNetworkCallbacksEnabled(true)
            service.destroy()
            TunnelManager.setNetMobile(false)
        }
    }

    @Test fun afterACallOnlyUnansweredChecksReplaceTheTransport() {
        connect()
        val since = TunnelManager.connectedSinceMs.value
        val probes = File(dir, "probes")
        TunnelManager.setNetMobile(true)
        try {
            val generation = checkNotNull(TunnelManager.connectedMobileGeneration())
            runBlocking {
                TunnelManager.checkMobileTunnel(generation + 1) { true }
                TunnelManager.checkMobileTunnel(generation) { false }
                TunnelManager.setNetMobile(false)
                TunnelManager.checkMobileTunnel(generation) { true }
                TunnelManager.setNetMobile(true)
                TunnelManager.checkMobileTunnel(generation) { true }
            }
            assertTrue(await(5_000) {
                probes.exists() && probes.length() > 0L &&
                    com.wdtt.client.lite.RawLog.snapshot().any { "состояние healthy (epoch" in it }
            })
            assertEquals(1, runs)
            assertEquals(1, raised.size)
            assertTrue(probes.readLines().single().matches(Regex("""NET_CHANGED[|][0-9]+[|]caps""")))
            File(dir, "unanswered").createNewFile()
            runBlocking { TunnelManager.checkMobileTunnel(generation) { true } }
            assertTrue(await(20_000) {
                runs == 2 && TunnelManager.activeWorkers.value == 8 && !TunnelManager.isReconnecting.value
            })
            assertEquals(2, probes.readLines().size)
            assertEquals(since, TunnelManager.connectedSinceMs.value)
            // Each process needs the TUN descriptor, even when RawTunEngine reuses it.
            assertEquals(2, raised.size)
            assertEquals(raised.first(), raised.last())
            assertFalse(gaveUp)
        } finally {
            TunnelManager.setNetMobile(false)
        }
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
        ShadowSystemClock.advanceBy(Duration.ofSeconds(6))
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

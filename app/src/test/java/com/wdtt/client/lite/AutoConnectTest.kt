package com.wdtt.client.lite

import android.app.AlarmManager
import android.app.Application
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.TunnelManager
import com.wdtt.client.TunnelService
import com.wdtt.client.ui.home.AutoConnectText
import com.wdtt.client.ui.home.settingsIndex
import java.time.Duration
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowVpnService

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28, 35])
class AutoConnectTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val lite = LiteSettings(app)
    private val main = shadowOf(Looper.getMainLooper())
    private val manager = shadowOf(app.getSystemService(ConnectivityManager::class.java))

    @Before fun before() {
        ShadowVpnService.setPrepareResult(null)
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 7)
        shadowOf(app.getSystemService(PowerManager::class.java)).setIsInteractive(true)
        runBlocking { lite.saveConnectOnBoot(true) }
        main.idle()
        AutoConnect.forget(app)
    }

    @After fun after() {
        TunnelManager.trustedPause.value = null
        TunnelManager.stop(force = true)
        AutoConnect.forget(app)
        runBlocking { lite.saveConnectOnBoot(false) }
        ShadowVpnService.setPrepareResult(null)
        main.idle()
    }

    private fun request(action: String) = runBlocking { AutoConnect.request(app, action) }

    private fun savedStart(): Intent? = shadowOf(app).nextStartedService

    @Test fun fullBootAndAccAreDifferent() {
        request(AutoConnect.QUICK_BOOT)
        request(Intent.ACTION_BOOT_COMPLETED)
        assertNull(savedStart())
        Settings.Global.putInt(app.contentResolver, Settings.Global.BOOT_COUNT, 8)
        request(Intent.ACTION_BOOT_COMPLETED)
        val start = checkNotNull(savedStart())
        assertEquals(AutoConnect.RESTORE, start.action)
        assertNotEquals(0L, start.getLongExtra(AutoConnect.EXTRA_SESSION, 0L))
        AutoConnect.forget(app)
        request(AutoConnect.QUICK_BOOT)
        request(AutoConnect.NETWORK)
        request(Intent.ACTION_BOOT_COMPLETED)
        assertNull(savedStart())
    }

    @Test fun suspendedOrRevokedSessionsNeverLaunchAnotherVpn() {
        AutoConnect.remember(app)
        TunnelManager.trustedPause.value = "home"
        request(AutoConnect.CHECK)
        TunnelManager.trustedPause.value = null
        TunnelManager.beginConnecting()
        request(AutoConnect.NETWORK)
        TunnelManager.cancelConnectingIfNeeded()
        ShadowVpnService.setPrepareResult(Intent("consent"))
        request(AutoConnect.QUICK_BOOT)
        assertEquals(0L, AutoConnect.session(app))
        assertNull(savedStart())
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test fun enabledSessionSurvivesServiceLossAndStopCancelsBothSignals() {
        val id = AutoConnect.remember(app)
        assertEquals(id, AutoConnect.remember(app))
        assertEquals(1, manager.networkCallbackPendingIntents.size)
        val power = shadowOf(app.getSystemService(PowerManager::class.java))
        power.setIsInteractive(false)
        AutoConnect.scheduleCheck(app)
        val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
        assertTrue(alarms.scheduledAlarms.any { it.type == AlarmManager.ELAPSED_REALTIME })
        request(AutoConnect.CHECK)
        assertNull(savedStart())
        power.setIsInteractive(true)
        request(AutoConnect.CHECK)
        val command = checkNotNull(savedStart())
        assertEquals(id, command.getLongExtra(AutoConnect.EXTRA_SESSION, 0L))
        AutoConnect.forget(app)
        assertTrue(manager.networkCallbackPendingIntents.isEmpty())
        assertFalse(alarms.scheduledAlarms.any { it.type == AlarmManager.ELAPSED_REALTIME })
        // The intent was posted before STOP but arrived after it.
        val service = Robolectric.buildService(TunnelService::class.java, command).create().startCommand(0, 1)
        main.idle()
        assertFalse(TunnelManager.sessionActive())
        service.destroy()
    }

    @Test fun slowModemDoesNotConsumeTheSessionAndUserCanCancel() {
        manager.setActiveNetworkInfo(null)
        AutoConnect.remember(app)
        request(AutoConnect.QUICK_BOOT)
        val command = checkNotNull(savedStart())
        val service = Robolectric.buildService(TunnelService::class.java, command).create().startCommand(0, 1)
        try {
            main.idle()
            assertTrue(TunnelManager.isConnecting.value)
            main.idleFor(Duration.ofSeconds(91))
            // A DataStore continuation can arrive from its IO dispatcher after the clock advanced.
            repeat(20) {
                if (TunnelManager.sessionActive()) {
                    Thread.sleep(10)
                    main.idleFor(Duration.ofSeconds(1))
                }
            }
            assertFalse(TunnelManager.sessionActive())
            assertTrue(AutoConnect.session(app) != 0L)
            request(AutoConnect.NETWORK)
            val next = checkNotNull(savedStart())
            service.get().onStartCommand(next, 0, 2)
            main.idle()
            assertTrue(TunnelManager.isConnecting.value)
            service.get().onStartCommand(Intent("STOP"), 0, 3)
            main.idleFor(Duration.ofSeconds(5))
            assertFalse(TunnelManager.sessionActive())
            request(AutoConnect.CHECK)
            assertNull(savedStart())
        } finally {
            service.destroy()
        }
    }

    @Test fun disabledSettingAndManualStopSurviveWake() {
        AutoConnect.remember(app)
        runBlocking { lite.saveConnectOnBoot(false) }
        request(AutoConnect.NETWORK)
        request(AutoConnect.QUICK_BOOT)
        assertNull(savedStart())
    }

    @Test fun searchByOldNameAndByWake() {
        val entry = settingsIndex(false, false, false).single { it.title == AutoConnectText.TITLE }
        for (q in listOf("Подключаться при включении устройства", "после сна", "магнитола", "ACC", "восстанавливать туннель"))
            assertTrue(q, entry.matches(q))
    }
}

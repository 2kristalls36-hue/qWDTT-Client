package com.wdtt.client.lite

import android.Manifest
import android.app.Application
import android.content.Context
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.wifi.SupplicantState
import android.net.wifi.WifiManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowWifiInfo

/**
 * The current Wi‑Fi when the system leaves it out of the list of networks (seen with a VPN
 * up and right after waking): the connection is taken from WifiManager.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TrustedWifiReadTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    @Before fun setUp() {
        shadowOf(app).grantPermissions(Manifest.permission.ACCESS_FINE_LOCATION, "android.permission.ACCESS_BACKGROUND_LOCATION")
        shadowOf(app.getSystemService(LocationManager::class.java)).setLocationEnabled(true)
        shadowOf(app.getSystemService(ConnectivityManager::class.java)).clearAllNetworks()
        @Suppress("DEPRECATION") app.getSystemService(WifiManager::class.java).setWifiEnabled(true)
    }

    private fun associate(state: SupplicantState, ssid: String = "Home") {
        val info = ShadowWifiInfo.newInstance()
        shadowOf(info).setSSID(ssid)
        shadowOf(info).setSupplicantState(state)
        shadowOf(app.getSystemService(WifiManager::class.java)).setConnectionInfo(info)
    }

    @Test fun connectedWithoutTheNetworkInTheList() {
        associate(SupplicantState.COMPLETED)
        val wifi = TrustedWifi.read(app as Context, requireBackground = false)
        assertTrue(wifi.connected)
        assertTrue(wifi.ssidKnown)
        assertEquals("Home", wifi.ssid)
    }

    @Test fun notConnectedWhileNotAssociated() {
        associate(SupplicantState.SCANNING)
        assertFalse(TrustedWifi.read(app as Context, requireBackground = false).connected)
        @Suppress("DEPRECATION") app.getSystemService(WifiManager::class.java).setWifiEnabled(false)
        associate(SupplicantState.COMPLETED)
        assertFalse(TrustedWifi.read(app as Context, requireBackground = false).connected)
    }
}

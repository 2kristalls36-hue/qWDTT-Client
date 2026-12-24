package com.wdtt.client.lite

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.ProfilesStore
import com.wdtt.client.SettingsStore
import com.wdtt.client.TunnelManager
import com.wdtt.client.testing.FakeAndroidKeyStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class UseProfileTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private fun current() = runBlocking { SettingsStore(app).currentProfileId.first() }

    private fun until(what: String, ok: () -> Boolean) {
        val end = System.nanoTime() + 4_000_000_000
        while (!ok()) {
            check(System.nanoTime() < end) { what }
            Thread.sleep(20)
            ShadowLooper.idleMainLooper()
        }
    }

    @Before fun profiles() {
        FakeAndroidKeyStore.install()
        runBlocking {
            val store = ProfilesStore(app)
            for (id in listOf("a", "b", "c")) store.saveProfile(
                ConnectionProfile(id = id, name = id, peer = "203.0.113.1:56000", vkHashes = "", workersPerHash = 8, listenPort = 9000, password = "x"),
            )
            store.applyProfile(app, "a")
        }
        while (shadowOf(app).nextStartedService != null) Unit
    }

    @After fun reset() { TunnelManager.running.value = false }

    @Test fun withoutAConnectionNothingIsStarted() {
        TunnelActions.useProfile(app, null, "b") {}
        until("applied") { current() == "b" }
        assertNull(shadowOf(app).nextStartedService)
    }

    @Test fun aConnectionIsStoppedBeforeTheProfileChanges() {
        TunnelManager.running.value = true
        TunnelActions.useProfile(app, null, "b") {}
        var action: String? = null
        until("stop asked for") { action = action ?: shadowOf(app).nextStartedService?.action; action != null }
        assertEquals("STOP", action)
        Thread.sleep(200)
        assertEquals("the old server still works", "a", current())
        TunnelManager.running.value = false
        until("applied") { current() == "b" }
    }

    @Test fun theLastTapWins() {
        TunnelActions.useProfile(app, null, "b") {}
        TunnelActions.useProfile(app, null, "c") {}
        until("applied") { current() == "c" }
    }
}

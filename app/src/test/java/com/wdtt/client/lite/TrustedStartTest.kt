package com.wdtt.client.lite

import android.content.Context
import android.os.Looper
import android.webkit.CookieManager
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.ProfilesStore
import com.wdtt.client.SettingsStore
import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * A start on a trusted Wi‑Fi network goes straight to the pause: only what is on the device
 * is prepared, VK is asked nothing (no account calls, no call link). The full preparation,
 * when the pause ends, asks as before.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class TrustedStartTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val lite = LiteSettings(context)
    private val create = AccountCalls.create
    private val isEnded = AccountCalls.isEnded
    private var asked = 0
    private lateinit var profileId: String
    private var globalLink = ""

    @Before fun setUp() {
        com.wdtt.client.testing.FakeAndroidKeyStore.install()
        AccountCalls.create = { _, _ -> asked++; Result.failure(IllegalStateException("offline")) }
        AccountCalls.isEnded = { _, _ -> asked++; false }
        runBlocking {
            // No call link anywhere: not in the profile, not the default one in the settings.
            globalLink = SettingsStore(context).globalVkHashes.first()
            SettingsStore(context).saveGlobalVkHashes("")
            // A profile without a call link.
            val profile = ProfilesStore(context).createProfile("Сервер", "203.0.113.7", "", 9, 9000, "test-password")
            profileId = profile.id
            SettingsStore(context).saveCurrentProfile(profile.id, profile.name)
        }
    }

    @After fun tearDown() {
        AccountCalls.create = create
        AccountCalls.isEnded = isEnded
        CookieManager.getInstance().removeAllCookies(null)
        runBlocking {
            lite.saveConnectMethod(ConnectMethod.Default)
            ProfilesStore(context).deleteProfile(profileId)
            SettingsStore(context).saveGlobalVkHashes(globalLink)
        }
    }

    /** The VK session is read on the main thread: wait for the work while that thread runs. */
    @OptIn(DelicateCoroutinesApi::class)
    private fun <T> work(block: suspend () -> T): T {
        val job = GlobalScope.async(Dispatchers.IO) { block() }
        while (!job.isCompleted) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(5)
        }
        return runBlocking { job.await() }
    }

    private fun signIn() = CookieManager.getInstance().setCookie("https://vk.com", "remixsid=0123456789abcdef")

    @Test fun accountOfflineAsksVkNothing() {
        runBlocking { lite.saveConnectMethod(ConnectMethod.Account) }
        // Without the VK account it is said at once, as before.
        assertEquals(TunnelActions.Problem.NoVkAccount, work { TunnelActions.prepareActive(context, offline = true) })
        signIn()
        assertNull(work { TunnelActions.prepareActive(context, offline = true) })
        assertEquals(0, asked)
        // When the pause ends: the account's calls are asked for.
        assertEquals(TunnelActions.Problem.NoAccountCalls, work { TunnelActions.prepareActive(context) })
        assertTrue(asked > 0)
    }

    @Test fun callLinkOfflineCreatesNoLink() {
        runBlocking { lite.saveConnectMethod(ConnectMethod.CallLink) }
        assertEquals(TunnelActions.Problem.NoCallLink, work { TunnelActions.prepareActive(context, offline = true) })
        signIn()
        // The link is made when the pause ends, not now.
        assertNull(work { TunnelActions.prepareActive(context, offline = true) })
        assertEquals("", runBlocking { SettingsStore(context).vkHashes.first() })
    }

    @Test fun teamsIsTheSameOffline() {
        runBlocking { lite.saveConnectMethod(ConnectMethod.Teams) }
        assertNull(work { TunnelActions.prepareActive(context, offline = true) })
        assertEquals(SettingsStore.VK_AUTH_TEAMS, runBlocking { SettingsStore(context).vkAuthMode.first() })
    }
}

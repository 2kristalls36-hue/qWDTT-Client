package com.wdtt.client.lite

import android.content.Context
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.ProfilesStore
import com.wdtt.client.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The way of connecting: VK Teams by default, and what it sets up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConnectMethodTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val lite = LiteSettings(context)
    private val methodKey = stringPreferencesKey("connect_method")

    @After fun reset() { runBlocking { lite.saveConnectMethod(ConnectMethod.Default) } }

    @Test fun aCallLinkFromBefore16BecomesTeams() {
        assertEquals(ConnectMethod.Teams, LiteSettings.connectMethodOf(mutablePreferencesOf()))
        assertEquals(ConnectMethod.Teams, LiteSettings.connectMethodOf(mutablePreferencesOf(methodKey to "call_link")))
        assertEquals(ConnectMethod.Account, LiteSettings.connectMethodOf(mutablePreferencesOf(methodKey to "account")))
        assertEquals(ConnectMethod.Teams, LiteSettings.connectMethodOf(mutablePreferencesOf(methodKey to "unknown")))
    }

    @Test fun aProfileWithACallLinkConnectsWithoutIt() { runBlocking {
        com.wdtt.client.testing.FakeAndroidKeyStore.install()
        val store = ProfilesStore(context)
        val profile = store.createProfile("Сервер", "203.0.113.7", "ownhash1234567890", 9, 9000, "test-password")
        val settings = SettingsStore(context)
        settings.saveCurrentProfile(profile.id, profile.name)
        assertNull(TunnelActions.prepareActive(context))
        assertEquals(SettingsStore.VK_AUTH_TEAMS, settings.vkAuthMode.first())
        assertEquals("", settings.vkHashes.first())
        // The profile itself keeps it: a move to qWDTT loses nothing.
        assertEquals("ownhash1234567890", store.getProfileOnce(profile.id)!!.vkHashes)
        store.deleteProfile(profile.id)
    } }

    @Test fun teamsNeedsNeitherTheAccountNorACallLink() { runBlocking {
        com.wdtt.client.testing.FakeAndroidKeyStore.install()
        // A profile without a call link.
        val profile = ProfilesStore(context).createProfile("Сервер", "203.0.113.7", "", 9, 9000, "test-password")
        SettingsStore(context).saveCurrentProfile(profile.id, profile.name)
        lite.saveConnectMethod(ConnectMethod.Teams)
        lite.savePowerLevel(PowerLevel.Maximum)

        assertNull(TunnelActions.prepareActive(context))
        val settings = SettingsStore(context)
        assertEquals(SettingsStore.VK_AUTH_TEAMS, settings.vkAuthMode.first())
        assertEquals(PowerLevel.Maximum.workers, settings.workersPerHash.first())
        ProfilesStore(context).deleteProfile(profile.id)
    } }

    @Test fun theEngineModeIsKeptAsGiven() {
        assertEquals("teams", SettingsStore.normalizeVkAuthMode("Teams"))
        assertEquals("teams", SettingsStore.normalizeVkAuthMode("anonymous"))
        assertEquals("account", SettingsStore.normalizeVkAuthMode("account"))
        assertEquals("teams", SettingsStore.normalizeVkAuthMode(null))
    }
}

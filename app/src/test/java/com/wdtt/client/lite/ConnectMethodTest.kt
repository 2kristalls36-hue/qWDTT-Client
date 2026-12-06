package com.wdtt.client.lite

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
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

/** The way of connecting: VK Teams by default, kept from before 1.4, and what it sets up. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ConnectMethodTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val lite = LiteSettings(context)
    private val oldSwitch = booleanPreferencesKey("call_link_mode")
    private val methodKey = stringPreferencesKey("connect_method")

    @After fun reset() { runBlocking { lite.saveConnectMethod(ConnectMethod.Default) } }

    @Test fun anInstallFromBefore14KeepsTheCallLinkAndMovesTheAccountToTeams() {
        assertEquals(ConnectMethod.Teams, LiteSettings.connectMethodOf(mutablePreferencesOf()))
        assertEquals(ConnectMethod.Teams, LiteSettings.connectMethodOf(mutablePreferencesOf(oldSwitch to false)))
        assertEquals(ConnectMethod.CallLink, LiteSettings.connectMethodOf(mutablePreferencesOf(oldSwitch to true)))
        // A method chosen in 1.4 wins over the old switch.
        assertEquals(
            ConnectMethod.Account,
            LiteSettings.connectMethodOf(mutablePreferencesOf(oldSwitch to true, methodKey to "account")),
        )
        assertEquals(ConnectMethod.Teams, LiteSettings.connectMethodOf(mutablePreferencesOf(methodKey to "unknown")))
    }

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
        // Three calls of 8 streams, as with the account.
        assertEquals(PowerLevel.Maximum.accountWorkers, settings.workersPerHash.first())
        ProfilesStore(context).deleteProfile(profile.id)
    } }

    @Test fun theEngineModeIsKeptAsGiven() {
        assertEquals("teams", SettingsStore.normalizeVkAuthMode("Teams"))
        assertEquals("anonymous", SettingsStore.normalizeVkAuthMode("anonymous"))
        assertEquals("account", SettingsStore.normalizeVkAuthMode("account"))
        assertEquals("account", SettingsStore.normalizeVkAuthMode(null))
    }
}

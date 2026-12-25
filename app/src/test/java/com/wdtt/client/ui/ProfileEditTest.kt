package com.wdtt.client.ui

import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.PeerAddress
import com.wdtt.client.ProfilesStore
import com.wdtt.client.testing.FakeAndroidKeyStore
import com.wdtt.client.ui.profiles.ProfileEditSheet
import com.wdtt.client.ui.theme.ArdttTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A profile's name and server address can be changed by hand; a wrong address is not saved. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ProfileEditTest {
    @get:Rule val compose = createComposeRule()

    private fun open(): Pair<ProfilesStore, String> {
        FakeAndroidKeyStore.install()
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = ProfilesStore(ctx)
        val p = runBlocking { store.createProfile("Сервер", "203.0.113.10", "", 9, 9000, "x") }
        var open = true
        compose.setContent {
            ArdttTheme {
                if (open) ProfileEditSheet(profile = p, onDismiss = { open = false })
            }
        }
        compose.waitForIdle()
        return store to p.id
    }

    private fun field(label: String) = compose.onNode(hasSetTextAction() and hasText(label))

    private fun settle() = repeat(5) {
        Thread.sleep(100)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        compose.waitForIdle()
    }

    @Test fun newAddressIsSaved() {
        val (store, id) = open()
        field("Адрес сервера").performTextReplacement("203.0.113.20:56000")
        field("Название").performTextReplacement("Новый сервер")
        compose.onNode(hasText("Сохранить") and hasClickAction()).performClick()
        settle()
        val saved = runBlocking { store.getProfileOnce(id) }!!
        assertEquals("203.0.113.20:56000", saved.peer)
        assertEquals("Новый сервер", saved.name)
        assertEquals("the password changed", "x", saved.password)
    }

    @Test fun wrongAddressIsNotSaved() {
        val (store, id) = open()
        field("Адрес сервера").performTextReplacement("203.0.113")
        compose.onNode(hasText("Сохранить") and hasClickAction()).performClick()
        settle()
        compose.onNode(hasText("Адрес не распознан.")).assertExists()
        assertEquals("203.0.113.10", runBlocking { store.getProfileOnce(id) }!!.peer)
    }

    @Test fun addressForms() {
        for (ok in listOf("203.0.113.10", "203.0.113.10:56000", "vpn.example.com", "vpn.example.com:443", "[2001:db8::1]:56000")) {
            assertTrue(ok, PeerAddress.isValidInput(ok))
        }
        for (bad in listOf("", "203.0.113", "203.0.113.300", "203.0.113.10:0", "203.0.113.10:70000", "example", "http://example.com", "a b.com", "[2001:db8::1]",
            // Without brackets the last group may be meant as a port: written with brackets.
            "2001:db8::1")) {
            assertFalse(bad, PeerAddress.isValidInput(bad))
        }
    }
}

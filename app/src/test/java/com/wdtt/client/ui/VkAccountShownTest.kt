package com.wdtt.client.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.MainActivity
import com.wdtt.client.VkAccountProfile
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.testing.tab
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Аккаунт VK» in the settings shows which account is signed in, and forgets it without a session. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xxhdpi")
class VkAccountShownTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val fetcher = VkAccountProfile.fetcher
    private var asked = 0

    private fun step(ms: Long) = compose.mainClock.advanceTimeBy(ms)

    private fun settle() {
        repeat(6) {
            Thread.sleep(100)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            step(100)
        }
    }

    private fun shown(text: String) =
        compose.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Before fun fake() {
        VkAccountProfile.fetcher = { asked++; VkAccountProfile.Profile(123456789, "Иван", "Петров") }
    }

    @After fun reset() {
        VkAccountProfile.fetcher = fetcher
        android.webkit.CookieManager.getInstance().removeAllCookies(null)
        runBlocking { LiteSettings(compose.activity).saveVkProfile(null) }
    }

    private fun openSettings() {
        compose.mainClock.autoAdvance = false
        step(800)
        compose.tab("Настройки").performClick()
        step(1500)
        settle()
        // The profile is asked, saved and read back on other threads.
        settle()
        compose.waitForIdle()
    }

    @Test fun signedInShowsNameAndId() {
        android.webkit.CookieManager.getInstance().setCookie("https://vk.com", "remixsid=0123456789abcdef")
        openSettings()
        assert(shown("Иван Петров")) { "no account name" }
        assert(shown("ID 123456789")) { "no account ID" }
        assert(asked >= 1)
        assertEquals(123456789L, runBlocking { LiteSettings(compose.activity).vkProfile.first() }?.id)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/vk_account_shown.png")
    }

    @Test fun signedOutForgetsTheAccount() {
        runBlocking { LiteSettings(compose.activity).saveVkProfile(VkAccountProfile.Profile(5, "Old", "Account")) }
        openSettings()
        assert(!shown("Old Account")) { "an account shown without a session" }
        assertEquals(0, asked)
        assertNull(runBlocking { LiteSettings(compose.activity).vkProfile.first() })
    }
}

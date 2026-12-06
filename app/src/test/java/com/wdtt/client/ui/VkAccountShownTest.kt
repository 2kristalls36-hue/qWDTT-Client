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
    private val downloader = com.wdtt.client.VkAvatar.downloader
    private var asked = 0

    private fun step(ms: Long) = compose.mainClock.advanceTimeBy(ms)

    private fun settle() {
        repeat(6) {
            Thread.sleep(100)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            step(100)
        }
    }

    /** Until [ok] holds (the profile is asked, saved and read back on other threads), at most ~6 s. */
    private fun waitFor(ok: () -> Boolean): Boolean {
        repeat(30) {
            compose.waitForIdle()
            if (ok()) return true
            Thread.sleep(100)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            step(100)
        }
        return ok()
    }

    private fun shown(text: String) =
        compose.onAllNodesWithText(text, substring = true, useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()

    @Before fun fake() {
        VkAccountProfile.fetcher = { asked++; VkAccountProfile.Profile(123456789, "Иван", "Петров") }
    }

    @After fun reset() {
        VkAccountProfile.fetcher = fetcher
        com.wdtt.client.VkAvatar.downloader = downloader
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
        assert(waitFor { shown("Иван Петров") }) { "no account name" }
        assert(shown("ID 123456789")) { "no account ID" }
        assert(asked >= 1)
        assertEquals(123456789L, runBlocking { LiteSettings(compose.activity).vkProfile.first() }?.id)
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/vk_account_shown.png")
    }

    @Test fun signedInShowsThePhoto() {
        val photo = "https://sun1-2.userapi.com/s/v1/ig2/photo.jpg"
        VkAccountProfile.fetcher = { asked++; VkAccountProfile.Profile(123456789, "Иван", "Петров", photo) }
        com.wdtt.client.VkAvatar.downloader = { url ->
            assertEquals(photo, url)
            val b = android.graphics.Bitmap.createBitmap(200, 200, android.graphics.Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(b).apply {
                drawColor(ORANGE)
                drawCircle(100f, 80f, 40f, android.graphics.Paint().apply { color = android.graphics.Color.WHITE; isAntiAlias = true })
            }
            java.io.ByteArrayOutputStream().also { b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        }
        android.webkit.CookieManager.getInstance().setCookie("https://vk.com", "remixsid=0123456789abcdef")
        openSettings()
        assert(waitFor { shown("Иван Петров") && runBlocking { LiteSettings(compose.activity).vkProfile.first() }?.photo == photo }) { "no photo saved" }
        assert(com.wdtt.client.VkAvatar.file(compose.activity).exists())
        settle()
        // The photo covers the initials' circle: its colour, not the neon, near the bottom of the circle.
        val initials = compose.onAllNodesWithText("ИП", useUnmergedTree = true).fetchSemanticsNodes().single().boundsInRoot
        val file = "build/outputs/roborazzi/vk_account_photo.png"
        compose.onRoot().captureRoboImage(file)
        val shot = android.graphics.BitmapFactory.decodeFile(file)
        val px = shot.getPixel(initials.center.x.toInt(), (initials.center.y + initials.height * 0.9f).toInt())
        assert(android.graphics.Color.red(px) > 200 && android.graphics.Color.green(px) in 100..170 && android.graphics.Color.blue(px) < 60) {
            "no photo in the circle: #%08x".format(px)
        }
    }

    @Test fun unknownAccountIsSaidPlainly() {
        VkAccountProfile.fetcher = { asked++; null }
        android.webkit.CookieManager.getInstance().setCookie("https://vk.com", "remixsid=0123456789abcdef")
        openSettings()
        assert(asked >= 1)
        assert(waitFor { shown("Аккаунт не определён.") }) { "no word on the unknown account" }
        assert(!shown("ID ")) { "an ID shown for an unknown account" }
    }

    @Test fun lastKnownAccountStaysWhenVkDoesNotAnswer() {
        runBlocking { LiteSettings(compose.activity).saveVkProfile(VkAccountProfile.Profile(42, "Анна", "Смирнова")) }
        VkAccountProfile.fetcher = { asked++; null }
        android.webkit.CookieManager.getInstance().setCookie("https://vk.com", "remixsid=0123456789abcdef")
        openSettings()
        assert(waitFor { shown("Анна Смирнова") && asked >= 1 }) { "the last known account is gone" }
        settle()
        assert(!shown("Аккаунт не определён.")) { "«не определён» shown with a known account" }
    }

    @Test fun signedOutForgetsTheAccount() {
        runBlocking { LiteSettings(compose.activity).saveVkProfile(VkAccountProfile.Profile(5, "Old", "Account", "https://sun1-2.userapi.com/old.jpg")) }
        com.wdtt.client.VkAvatar.file(compose.activity).writeBytes(byteArrayOf(1, 2, 3))
        openSettings()
        assert(!shown("Old Account")) { "an account shown without a session" }
        assertEquals(0, asked)
        assertNull(runBlocking { LiteSettings(compose.activity).vkProfile.first() })
        assert(!com.wdtt.client.VkAvatar.file(compose.activity).exists()) { "the photo stays after sign-out" }
    }

    private companion object {
        val ORANGE = android.graphics.Color.rgb(255, 136, 0)
    }
}

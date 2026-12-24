package com.wdtt.client.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.MainActivity
import com.wdtt.client.lite.ConnectMethod
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.testing.tab
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** «Способ подключения» in the settings: VK Teams by default, or the VK account. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xxhdpi")
class ConnectMethodSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun step(ms: Long) = compose.mainClock.advanceTimeBy(ms)

    private fun settle() {
        // DataStore writes and reads come back on other threads.
        repeat(6) {
            Thread.sleep(100)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            step(100)
        }
    }

    private fun shown(text: String) =
        compose.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty()

    @After fun reset() { runBlocking { LiteSettings(compose.activity).saveConnectMethod(ConnectMethod.Default) } }

    @Test fun settingsInBothModes() {
        val settings = LiteSettings(compose.activity)
        val original = runBlocking { settings.simpleMode.first() }
        compose.mainClock.autoAdvance = false
        try {
            step(800)
            compose.tab("Настройки").performClick()
            step(1500)
            for ((simple, name) in listOf(false to "glass", true to "simple")) {
                runBlocking { settings.saveSimpleMode(simple) }
                settle()
                step(1500)
                compose.onRoot().captureRoboImage("build/outputs/roborazzi/settings_$name.png")
            }
        } finally {
            runBlocking { settings.saveSimpleMode(original) }
        }
    }

    @Test fun teamsByDefaultAndTheAccountAsksToSignIn() {
        compose.mainClock.autoAdvance = false
        runBlocking { LiteSettings(compose.activity).saveConnectMethod(ConnectMethod.Default) }
        step(800)
        compose.tab("Настройки").performClick()
        step(1500)
        settle()

        assert(shown("СПОСОБ ПОДКЛЮЧЕНИЯ")) { "no «Способ подключения» section" }
        ConnectMethod.entries.forEach { assert(shown(it.title)) { "no choice «${it.title}»" } }
        assert(shown("без аккаунта VK")) { "the VK Teams hint is not shown" }
        assert(shown("Для подключения через VK Teams вход не требуется.")) { "the account line does not follow VK Teams" }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/connect_method_teams.png")

        compose.onAllNodesWithText("Аккаунт VK").onFirst().performClick()
        settle()
        step(600)
        assertEquals(ConnectMethod.Account, runBlocking { LiteSettings(compose.activity).connectMethod.first() })
        assert(shown("Войти через VK")) { "no way to sign in" }
        assert(!shown("Ссылка")) { "the call link is still offered" }
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/connect_method_account.png")
    }
}

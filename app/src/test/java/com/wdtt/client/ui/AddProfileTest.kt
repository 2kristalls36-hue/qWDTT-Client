package com.wdtt.client.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.ProfilesStore
import com.wdtt.client.SettingsStore
import com.wdtt.client.testing.FakeAndroidKeyStore
import com.wdtt.client.ui.profiles.ProfilesScreen
import com.wdtt.client.ui.theme.ArdttTheme
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The ways to a new profile on the screen «Профили». */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class AddProfileTest {
    /** The queued dispatcher: work after the storage comes back to the main thread, as in the app. */
    @get:Rule val compose = createAndroidComposeRule<androidx.activity.ComponentActivity>(StandardTestDispatcher())
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val store = ProfilesStore(app)

    @Before fun setUp() {
        FakeAndroidKeyStore.install()
        runBlocking { store.profiles.first().forEach { store.deleteProfile(it.id) } }
        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme(themeMode = "light") { ProfilesScreen(SettingsStore(app)) } }
        settle()
    }

    private fun settle(rounds: Int = 6) = repeat(rounds) { compose.mainClock.advanceTimeBy(300); ShadowLooper.idleMainLooper(); Thread.sleep(20) }

    private fun until(what: String, ok: () -> Boolean) {
        val end = System.nanoTime() + 8_000_000_000
        while (!ok()) { check(System.nanoTime() < end) { what }; settle(1) }
    }

    private fun shown(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

    private fun press(text: String) {
        until("«$text»") { shown(text) }
        compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick)
        settle()
    }

    private fun paste(text: String) {
        (app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("", text))
        press("Добавить профиль")
        press("Вставить из буфера обмена")
    }

    private fun subscribe(address: String) {
        press("Добавить профиль")
        press("Добавить подписку по ссылке")
        until("the field") { compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText)).performTextInput(address)
        settle(2)
        press("Загрузить")
    }

    private val callLink = "Это ссылка на звонок VK. Подключение по ней не поддерживается."

    @Test fun aCallLinkFromTheClipboard() {
        paste("https://vk.com/call/join/AbC")
        until("said") { shown(callLink) && shown("Добавьте профиль сервера.") }
        captureScreenRoboImage("build/outputs/roborazzi/add_call_link.png")
        press("Закрыть")
        until("closed") { !shown(callLink) }
        assertTrue(runBlocking { store.profiles.first() }.isEmpty())
    }

    @Test fun aCallLinkAsASubscription() {
        subscribe("vk.ru/call/join/AbC")
        until("said") { shown(callLink) }
    }

    @Test fun aProfileWithACallInsideIsOffered() {
        paste("qwdtt://config?name=Home&peer=127.0.0.1:1&hashes=https%3A%2F%2Fvk.com%2Fcall%2Fjoin%2FAbC&pass=p")
        until("the card") { shown("Новый профиль") && shown("Home") }
        press("Добавить")
        until("added") { runBlocking { store.profiles.first() }.map { it.name } == listOf("Home") }
    }

    /** A subscription is shown with the check of its servers before it is added, as a link is. */
    @Test fun aSubscriptionIsCheckedFirst() {
        val body = """{"subscriptionName":"Net","profiles":[{"name":"One","peer":"127.0.0.1:1","password":"1"},{"name":"Two","peer":"127.0.0.1:2","password":"2"}]}""".toByteArray()
        ServerSocket(0, 5, InetAddress.getByName("127.0.0.1")).use { server ->
            thread(isDaemon = true) {
                runCatching {
                    while (true) server.accept().use { s ->
                        val input = s.getInputStream().bufferedReader()
                        while (input.readLine().orEmpty().isNotEmpty()) Unit
                        s.getOutputStream().run {
                            write("HTTP/1.1 200 OK\r\nContent-Length: ${body.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(body); flush()
                        }
                    }
                }
            }
            subscribe("http://127.0.0.1:${server.localPort}/sub")
            until("the card") { shown("Новые профили: 2") && shown("One") && shown("Two") }
            assertTrue("nothing is added yet", runBlocking { store.profiles.first() }.isEmpty())
            press("Добавить все")
            until("added") { runBlocking { store.profiles.first() }.size == 2 }
            assertEquals("Net", runBlocking { store.subscriptions.first() }.single().name)
        }
    }
}

package com.wdtt.client.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.lite.ParsedImport
import com.wdtt.client.lite.ProfileImport
import com.wdtt.client.lite.ProfileStatusClient
import com.wdtt.client.ui.profiles.ImportPreviewSheet
import com.wdtt.client.ui.theme.ArdttTheme
import java.net.InetAddress
import java.net.ServerSocket
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xhdpi")
class ImportPreviewTest {
    @get:Rule val compose = createComposeRule()

    /** A link without call links, with a host name and the port of the server. */
    private val link = "qwdtt://config?name=%D0%94%D0%BE%D0%BC&peer=vpn.example.com%3A56000&hashes=&workers=54&port=9000&pass=secret"

    private fun open(added: MutableList<Int> = mutableListOf(), check: suspend () -> ProfileStatusClient.Check): MutableList<Int> {
        val parsed: ParsedImport = ProfileImport.parse(link)!!
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(themeMode = "light") {
                ImportPreviewSheet(parsed, onAdd = { added += it.size }, onDismiss = {}, check = { _, _: ConnectionProfile -> check() })
            }
        }
        repeat(6) { compose.mainClock.advanceTimeBy(300); ShadowLooper.idleMainLooper() }
        return added
    }

    @Test fun theLinkIsRead() {
        val p = ProfileImport.parse(link)!!.profiles.single()
        assertEquals(listOf("Дом", "vpn.example.com:56000", "", "secret"), listOf(p.name, p.peer, p.vkHashes, p.password))
    }

    @Test fun canBeAddedBeforeTheAnswer() {
        val added = open { awaitCancellation() }
        compose.onNodeWithText("Добавить").assertIsEnabled().performClick()
        assertEquals(listOf(0), added)
    }

    @Test fun noAnswerIsNotADeadServer() {
        open { ProfileStatusClient.Check.Unreachable }
        compose.onNodeWithText("Не удалось получить сведения о профиле", substring = true).assertIsDisplayed()
        captureScreenRoboImage("build/outputs/roborazzi/import_unreachable.png")
    }

    @Test fun unknownToTheServer() {
        open { ProfileStatusClient.Check.Rejected }
        compose.onNodeWithText("Сервер не предоставил сведения", substring = true).assertIsDisplayed()
        captureScreenRoboImage("build/outputs/roborazzi/import_rejected.png")
    }

    @Test fun aSilentServerIsNotWaitedFor() {
        // Accepts and says nothing.
        ServerSocket(ProfileStatusClient.API_PORT, 5, InetAddress.getByName("127.0.0.1")).use {
            val start = System.nanoTime()
            val r = runBlocking {
                ProfileStatusClient.check(ApplicationProvider.getApplicationContext(), "127.0.0.1:1", "secret", limitMs = 700)
            }
            val ms = (System.nanoTime() - start) / 1_000_000
            assertEquals(ProfileStatusClient.Check.Unreachable, r)
            assertTrue("$ms ms", ms in 600..2500)
        }
    }
}

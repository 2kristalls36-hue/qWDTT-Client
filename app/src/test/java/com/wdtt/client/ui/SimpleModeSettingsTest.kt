package com.wdtt.client.ui

import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.testing.FakeAndroidKeyStore
import com.wdtt.client.ui.home.SettingsScreen
import com.wdtt.client.ui.home.SimpleModeText
import com.wdtt.client.ui.theme.ArdttTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h900dp-xxhdpi")
class SimpleModeSettingsTest {
    @get:Rule val compose = createComposeRule()

    private fun show(simple: Boolean) {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        runBlocking {
            FakeAndroidKeyStore.install()
            LiteSettings(ctx).saveSimpleMode(simple)
        }
        compose.setContent { ArdttTheme(themeMode = "dark") { SettingsScreen() } }
    }

    private fun scrollTo(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
    }

    @Test fun textsForEveryState() {
        assertEquals("Упрощённый режим", SimpleModeText.TITLE)
        assertEquals("Панель вкладок отображается в виде стекла и парит над экраном.", SimpleModeText.hint(false, true, true))
        assertEquals(
            "Панель вкладок отображается в виде стекла и парит над экраном.\nНа этом устройстве стекло отображается в упрощённом виде.",
            SimpleModeText.hint(false, true, false),
        )
        assertEquals(
            "Панель вкладок отображается у края экрана без эффекта стекла, вкладки переключаются без анимации.",
            SimpleModeText.hint(true, true, true),
        )
        assertEquals("Эффект стекла доступен на Android 13 и новее.", SimpleModeText.hint(false, false, false))
        assertEquals("Эффект стекла доступен на Android 13 и новее.", SimpleModeText.hint(true, false, true))
    }

    @Test fun glassOnShowsTransparency() {
        show(simple = false)
        scrollTo(SimpleModeText.TITLE)
        compose.onNodeWithText(SimpleModeText.TITLE).assertExists()
        compose.onNodeWithText("Прозрачность").assertExists()
        compose.onNodeWithText(SimpleModeText.GLASS).assertExists()
    }

    @Test fun interfaceOrder() {
        show(simple = false)
        scrollTo("Тема")
        val positions = listOf("Тема", SimpleModeText.TITLE, "Прозрачность", "Вибрация").map {
            compose.onNodeWithText(it, useUnmergedTree = true).fetchSemanticsNode().positionInRoot.y
        }
        org.junit.Assert.assertTrue(positions.zipWithNext().all { (a, b) -> a < b })
    }

    @Test fun cupIsLeftOfText() {
        // The steam never stops: with the clock running on its own the test never sees an idle UI.
        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme("dark") { com.wdtt.client.ui.home.SupportCard() } }
        compose.mainClock.advanceTimeBy(500)
        val cup = compose.onNodeWithTag("coffeeCup", useUnmergedTree = true).fetchSemanticsNode()
        val body = compose.onNodeWithText(com.wdtt.client.ui.home.SupportText.BODY).fetchSemanticsNode()
        org.junit.Assert.assertTrue(cup.boundsInRoot.right < body.boundsInRoot.left)
    }

    @Test fun simpleModeHidesTransparency() {
        show(simple = true)
        scrollTo(SimpleModeText.TITLE)
        compose.onNodeWithText(SimpleModeText.SIMPLE).assertExists()
        compose.onAllNodesWithText("Прозрачность").assertCountEquals(0)
    }

    @Test fun noMagnetOrBetaSection() {
        show(simple = false)
        scrollTo(SimpleModeText.TITLE)
        compose.onAllNodesWithText("Бета-функции", ignoreCase = true).assertCountEquals(0)
        compose.onAllNodesWithText("Магнит").assertCountEquals(0)
        compose.onAllNodesWithText("Жидкое стекло").assertCountEquals(0)
        compose.onAllNodesWithText("Парящая панель").assertCountEquals(0)
        compose.onAllNodesWithText("Функции в разработке. Их вид и поведение могут измениться.").assertCountEquals(0)
    }
}

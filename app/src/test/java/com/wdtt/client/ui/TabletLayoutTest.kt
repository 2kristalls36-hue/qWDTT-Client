package com.wdtt.client.ui

import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.wdtt.client.MainActivity
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.testing.FakeAndroidKeyStore
import com.wdtt.client.testing.tab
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

/**
 * Tablets (Adaptive): the screens and the tab bar stand in one column in the middle, the main
 * screen held across puts the button and the power card side by side, and the app turns with
 * the device. Phones keep the phone layout and stay upright.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TabletLayoutTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun settle(rounds: Int = 10) = repeat(rounds) {
        Thread.sleep(100); ShadowLooper.idleMainLooper(); compose.mainClock.advanceTimeBy(160)
    }

    private fun launch(): ActivityScenario<MainActivity> {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        runBlocking {
            FakeAndroidKeyStore.install()
            LiteSettings(ctx).savePowerLevel(PowerLevel.Balanced)
            LiteSettings(ctx).saveSimpleMode(false)
        }
        compose.mainClock.autoAdvance = false
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        settle()
        return scenario
    }

    private val density get() = ApplicationProvider.getApplicationContext<android.content.Context>().resources.displayMetrics.density
    private fun rootWidth() = compose.onRoot().fetchSemanticsNode().size.width

    @Test @Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-hdpi")
    fun acrossSideBySideAndInTheMiddle() {
        val scenario = launch()
        scenario.onActivity { assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER, it.requestedOrientation) }
        val width = rootWidth()
        // The button left of the power card, at about the same height.
        val button = compose.onAllNodesWithText("Подключиться")[0].fetchSemanticsNode().boundsInRoot
        val card = compose.onAllNodes(androidx.compose.ui.test.hasTestTag(com.wdtt.client.ui.home.POWER_CARD_TAG))[0].fetchSemanticsNode().boundsInRoot
        assertTrue("button $button, card $card", button.right < card.left)
        // The tab bar in the middle, no wider than the column.
        val home = compose.tab("Главная").fetchSemanticsNode().boundsInRoot
        val settings = compose.tab("Настройки").fetchSemanticsNode().boundsInRoot
        assertTrue(settings.right - home.left <= 600 * density)
        assertEquals(width / 2f, (home.left + settings.right) / 2f, 24 * density)
        // A list screen: its content in the column too.
        compose.tab("Профили").performClick()
        settle()
        val add = compose.onAllNodesWithText("Добавить профиль")[0].fetchSemanticsNode().boundsInRoot
        assertTrue("add $add", add.left >= (width - 600 * density) / 2f - 1)
    }

    /** A head unit in a car: lower than a tablet, always on its side. The tab bar used to cover «Режим». */
    private fun headUnit() {
        // Robolectric turns a phone for «land»; here the screen is made that way.
        org.robolectric.Shadows.shadowOf(org.robolectric.shadows.ShadowDisplay.getDefaultDisplay()).setRotation(android.view.Surface.ROTATION_0)
        val scenario = launch()
        scenario.onActivity { assertEquals(android.content.pm.ActivityInfo.SCREEN_ORIENTATION_NOSENSOR, it.requestedOrientation) }
        val button = compose.onAllNodesWithText("Подключиться")[0].fetchSemanticsNode().boundsInRoot
        val card = compose.onAllNodes(androidx.compose.ui.test.hasTestTag(com.wdtt.client.ui.home.POWER_CARD_TAG))[0].fetchSemanticsNode()
        val bar = compose.tab("Главная").fetchSemanticsNode().boundsInRoot
        assertTrue("button $button, card ${card.boundsInRoot}", button.right < card.boundsInRoot.left)
        assertTrue("card ${card.positionInRoot} ${card.size}, window ${rootWidth()}", card.positionInRoot.x + card.size.width <= rootWidth() - 15 * density)
        assertTrue("card ${card.positionInRoot} ${card.size}, bar $bar", card.positionInRoot.y + card.size.height <= bar.top)
        assertTrue("button $button, bar $bar", button.bottom <= bar.top)
        // The badge of the whitelists (43 dp) hangs 6 dp under the header, over the card's right edge.
        val chip = compose.onAllNodesWithText("Нет профиля")[0].fetchSemanticsNode().boundsInRoot
        assertTrue("card ${card.positionInRoot}, profile $chip", card.positionInRoot.y >= chip.bottom + 49 * density)
    }
    @Test @Config(sdk = [35], qualifiers = "w853dp-h480dp-land-hdpi") fun headUnitLow() = headUnit()
    @Test @Config(sdk = [35], qualifiers = "w1024dp-h552dp-land-mdpi") fun headUnitUsual() = headUnit()
    @Test @Config(sdk = [28], qualifiers = "w800dp-h480dp-land-mdpi") fun headUnitOldAndroid() = headUnit()

    @Test fun whichScreensLieByTheirMake() {
        val a = com.wdtt.client.ui.components.layout.Adaptive
        assertTrue(a.lyingByMake(android.view.Surface.ROTATION_0, 1280, 720))
        assertTrue(a.lyingByMake(android.view.Surface.ROTATION_90, 720, 1280))
        assertTrue(!a.lyingByMake(android.view.Surface.ROTATION_0, 1080, 2354))
        assertTrue(!a.lyingByMake(android.view.Surface.ROTATION_270, 2354, 1080))
        // Half of a phone's screen is still a phone.
        assertTrue(!a.wide(424, 400) && a.wide(853, 480) && a.wide(800, 1280))
    }

    @Test @Config(sdk = [35], qualifiers = "w800dp-h1280dp-hdpi")
    fun uprightInTheMiddle() {
        launch()
        val button = compose.onAllNodesWithText("Подключиться")[0].fetchSemanticsNode().boundsInRoot
        val card = compose.onAllNodes(androidx.compose.ui.test.hasTestTag(com.wdtt.client.ui.home.POWER_CARD_TAG))[0].fetchSemanticsNode().boundsInRoot
        // One above the other, the button no longer at the top of the window.
        assertTrue(button.bottom < card.top)
        assertTrue("button $button", button.top > 200 * density)
    }

    @Test @Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
    fun phoneStaysUpright() {
        val scenario = launch()
        scenario.onActivity { assertTrue(it.requestedOrientation != android.content.pm.ActivityInfo.SCREEN_ORIENTATION_FULL_USER) }
        // The tab bar runs across the phone, as before.
        val home = compose.tab("Главная").fetchSemanticsNode().boundsInRoot
        assertTrue(home.left < 40 * density)
    }
}

package com.wdtt.client.ui

import android.content.Context
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.MainActivity
import com.wdtt.client.ProfilesStore
import com.wdtt.client.SettingsStore
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.SubscriptionInfo
import com.wdtt.client.testing.FakeAndroidKeyStore
import com.wdtt.client.testing.tab
import com.wdtt.client.ui.festive.festiveDateOverride
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** The list of profiles on the home screen, and profiles changing places. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xhdpi")
class ProfileOrderTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val menuLine = SemanticsMatcher.expectValue(SemanticsProperties.Role, androidx.compose.ui.semantics.Role.RadioButton)
    private fun order() = runBlocking { ProfilesStore(ctx).profiles.first().map { it.name } }
    private fun active() = runBlocking { SettingsStore(ctx).currentProfileId.first() }

    private fun settle(n: Int = 10) = repeat(n) {
        Thread.sleep(40); ShadowLooper.idleMainLooper(); compose.mainClock.advanceTimeBy(120)
    }

    @Before fun profiles() {
        festiveDateOverride = LocalDate.of(2026, 9, 16)
        FakeAndroidKeyStore.install()
        runBlocking {
            // Other classes of the same process leave their profiles behind.
            ProfilesStore(ctx).run { profiles.first().forEach { deleteProfile(it.id) } }
            val lite = LiteSettings(ctx)
            lite.saveSimpleMode(false)
            listOf("Дом", "Работа", "Дача", "Гараж").forEachIndexed { i, name ->
                ProfilesStore(ctx).saveProfile(ConnectionProfile("p$i", name, "", "", 18, 9000, ""))
                lite.saveSubscription("p$i", SubscriptionInfo(
                    expiresAt = if (i == 2) 0 else System.currentTimeMillis() / 1000 + listOf(40, 9, 0, 60)[i] * 86_400L,
                    maxDevices = 3, boundDevices = 1, checkedAt = System.currentTimeMillis(),
                ))
            }
            // The store outlives a test, and with it the order the last one left.
            ProfilesStore(ctx).reorderProfiles(listOf("p0", "p1", "p2", "p3"))
            SettingsStore(ctx).apply { saveThemeMode("light"); saveCurrentProfile("p0", "Дом") }
        }
        compose.mainClock.autoAdvance = false
    }

    @After fun reset() { festiveDateOverride = null }

    @Test fun chosenOnTheHomeScreen() {
        ActivityScenario.launch(MainActivity::class.java).use {
            settle()
            compose.onNodeWithContentDescription("Выбрать профиль").performClick()
            settle()
            captureScreenRoboImage("build/outputs/roborazzi/profile_menu.png")
            // The first three, and nothing else.
            compose.onAllNodes(menuLine and (hasText("Дом") or hasText("Работа") or hasText("Дача"))).assertCountEquals(3)
            compose.onAllNodes(menuLine and hasText("Гараж")).assertCountEquals(0)
            compose.onNode(hasText("Работа") and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected)).performSemanticsAction(SemanticsActions.OnClick)
            settle()
            assertEquals("p1", active())
            compose.onAllNodes(SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected) and hasText("Дача")).assertCountEquals(0)
        }
    }

    /** One movement: the arrow is held, the finger goes over the list and is lifted on the needed row. */
    @Test fun chosenInOneMovement() {
        ActivityScenario.launch(MainActivity::class.java).use {
            settle()
            val arrow = compose.onNodeWithContentDescription("Выбрать профиль")
            fun row(name: String) = compose.onNode(menuLine and hasText(name))
            fun rows(count: Int) = compose.onAllNodes(menuLine and (hasText("Дом") or hasText("Работа") or hasText("Дача"))).assertCountEquals(count)
            // The list is another window: where its row is for the finger that belongs to this one.
            fun place(name: String): Offset {
                val at = row(name).fetchSemanticsNode(); val from = arrow.fetchSemanticsNode()
                return at.positionOnScreen + Offset(at.size.width / 2f, at.size.height / 2f) - from.positionOnScreen
            }
            fun hold() { arrow.performTouchInput { down(center) }; compose.mainClock.advanceTimeBy(400); settle(5) }

            hold(); rows(3)
            // Over one row to another: it goes by where the finger is lifted.
            arrow.performTouchInput { moveTo(place("Дача")) }; settle(2)
            captureScreenRoboImage("build/outputs/roborazzi/profile_menu_led.png")
            arrow.performTouchInput { moveTo(place("Работа")) }; settle(2)
            assertEquals("p0", active())
            arrow.performTouchInput { up() }; settle()
            assertEquals("p1", active()); rows(0)

            // Beside the list: closed, and nothing is chosen.
            hold(); rows(3)
            arrow.performTouchInput { moveTo(place("Дача") + Offset(0f, 600f)); up() }; settle()
            rows(0); assertEquals("p1", active())

            // Lifted where it was put: open as after a tap, and the next tap chooses.
            hold(); arrow.performTouchInput { up() }; settle()
            rows(3)
            row("Дом").performSemanticsAction(SemanticsActions.OnClick); settle()
            assertEquals("p0", active()); rows(0)

            // Led away at once, without waiting: opens too.
            arrow.performTouchInput { down(center); moveBy(Offset(0f, 60f)) }; settle(5)
            rows(3)
            arrow.performTouchInput { moveTo(place("Работа")); up() }; settle()
            assertEquals("p1", active())
        }
    }

    /** A long name makes the chip wider than the list, which then stood under its left edge. */
    @Test fun theListEndsWithTheChip() {
        for (name in listOf("Дом", "Очень длинное имя профиля")) {
            runBlocking { ProfilesStore(ctx).saveProfile(ConnectionProfile("p0", name, "", "", 18, 9000, "")); SettingsStore(ctx).saveCurrentProfile("p0", name) }
            ActivityScenario.launch(MainActivity::class.java).use {
                settle()
                val arrow = compose.onNodeWithContentDescription("Выбрать профиль")
                val chip = arrow.fetchSemanticsNode().boundsInRoot
                arrow.performClick()
                settle()
                val picture = java.io.File("build/outputs/roborazzi/profile_menu_${name.length}.png")
                captureScreenRoboImage(picture.path)
                // The menu is a window without a place on the screen here: its edge is found in the picture.
                val shot = android.graphics.BitmapFactory.decodeFile(picture.path)
                val dp = ctx.resources.displayMetrics.density
                val y = (chip.bottom + 118 * dp).toInt()
                val from = (chip.right - 12 * dp).toInt()
                val right = (from until shot.width).first { shot.getPixel(it, y) != shot.getPixel(from, y) }
                assertEquals(name, chip.right, right.toFloat(), 2f)
            }
        }
    }

    /** The chip beside its arrow opens the card of the profile, not the list. */
    @Test fun theChipOpensTheCard() {
        ActivityScenario.launch(MainActivity::class.java).use {
            settle()
            compose.onAllNodes(hasText("Дом") and hasClickAction() and !hasText("Активный")).onFirst().performClick()
            settle()
            captureScreenRoboImage("build/outputs/roborazzi/profile_card_from_home.png")
            compose.onAllNodes(menuLine and hasText("Работа")).assertCountEquals(0)
            compose.onNodeWithContentDescription("Действия с профилем").assertExists()
        }
    }

    @Test fun heldRowGoesDown() {
        ActivityScenario.launch(MainActivity::class.java).use {
            settle()
            compose.tab("Профили").performClick()
            settle()
            val row = compose.onNode(hasText("Дом") and hasText("Активный"))
            val height = row.fetchSemanticsNode().size.height
            row.performTouchInput { down(Offset(center.x, center.y)) }
            settle(6)
            // From here the finger is followed on the screen: the row moves with it.
            repeat(12) { compose.onNode(hasText("Дом") and hasText("Активный")).performTouchInput { moveBy(Offset(0f, height * 0.11f)) }; compose.mainClock.advanceTimeByFrame() }
            settle(4)
            captureScreenRoboImage("build/outputs/roborazzi/profile_lifted.png")
            compose.onNode(hasText("Дом") and hasText("Активный")).performTouchInput { up() }
            settle()
            assertEquals(listOf("Работа", "Дом", "Дача", "Гараж"), order())
            // A hold is not a tap: its card did not open.
            compose.onNodeWithContentDescription("Действия с профилем").assertDoesNotExist()
        }
    }

    /** Two rows leave most of the screen empty: the lifted one was cut off at the end of the short list (report 4). */
    @Test fun aLiftedRowIsWholeInTheMiddleOfTheScreen() {
        runBlocking { ProfilesStore(ctx).apply { deleteProfile("p2"); deleteProfile("p3") } }
        com.wdtt.client.report.ReportRecorder.clear(ctx)
        com.wdtt.client.report.ReportRecorder.start(ctx)
        ActivityScenario.launch(MainActivity::class.java).use {
            settle()
            compose.tab("Профили").performClick()
            settle()
            fun row() = compose.onNode(hasText("Дом") and hasText("Активный"))
            val whole = row().fetchSemanticsNode().boundsInRoot
            row().performTouchInput { down(center) }
            settle(6)
            repeat(10) { row().performTouchInput { moveBy(Offset(0f, whole.height * 0.35f)) }; compose.mainClock.advanceTimeByFrame() }
            settle(4)
            captureScreenRoboImage("build/outputs/roborazzi/profile_lifted_middle.png")
            val now = row().fetchSemanticsNode().boundsInRoot
            org.junit.Assert.assertTrue("$whole → $now", now.height >= whole.height && now.top > whole.bottom + whole.height)
            // Far past the edge of the screen: half of it stays in sight above the bar.
            repeat(12) { row().performTouchInput { moveBy(Offset(0f, whole.height * 0.8f)) }; compose.mainClock.advanceTimeByFrame() }
            settle(4)
            captureScreenRoboImage("build/outputs/roborazzi/profile_lifted_bottom.png")
            row().performTouchInput { up() }
            settle()
            assertEquals(listOf("Работа", "Дом"), order())
        }
        val told = com.wdtt.client.report.ReportRecorder.run { read(ctx, stop(ctx)!!) }.joinToString("\n")
        com.wdtt.client.report.ReportRecorder.clear(ctx)
        org.junit.Assert.assertTrue(told, Regex("Перетаскивание: .+ → \\(.+\\), \\d+ мс").containsMatchIn(told) && "место 1 → 2" in told)
    }

    @Test fun aHoldWithoutMovingChangesNothing() {
        ActivityScenario.launch(MainActivity::class.java).use {
            settle()
            compose.tab("Профили").performClick()
            settle()
            compose.onNode(hasText("Дача")).performTouchInput { down(center) }
            settle(6)
            compose.onNode(hasText("Дача")).performTouchInput { up() }
            settle()
            assertEquals(listOf("Дом", "Работа", "Дача", "Гараж"), order())
            compose.onNodeWithContentDescription("Действия с профилем").assertDoesNotExist()
        }
    }
}

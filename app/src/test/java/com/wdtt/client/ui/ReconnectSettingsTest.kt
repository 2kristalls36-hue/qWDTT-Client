package com.wdtt.client.ui

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onFirst
import com.wdtt.client.MainActivity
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

/** «Попытки восстановления» and «Переподключение по расписанию» in the settings. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h2000dp-xxhdpi")
class ReconnectSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun step(ms: Long) = compose.mainClock.advanceTimeBy(ms)

    private fun settle() {
        repeat(6) {
            Thread.sleep(100)
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            step(100)
        }
    }

    private fun shown(text: String) =
        compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    @After fun reset() {
        runBlocking {
            val lite = LiteSettings(compose.activity)
            lite.saveReconnectLimit(LiteSettings.DEFAULT_RECONNECT_LIMIT)
            lite.saveScheduledReconnect(false)
            lite.saveScheduledReconnectHours(LiteSettings.DEFAULT_RECONNECT_HOURS)
        }
    }

    @Test fun textsAndChips() {
        compose.mainClock.autoAdvance = false
        step(800)
        compose.tab("Настройки").performClick()
        step(1500)
        settle()

        assert(shown("Попытки восстановления"))
        listOf("3", "5", "10").forEach { assert(shown(it)) { "no chip «$it»" } }
        assert(compose.onAllNodesWithContentDescription("Без ограничения").fetchSemanticsNodes().isNotEmpty())
        assert(shown("После 10 неудачных попыток подряд приложение остановит подключение."))
        compose.onAllNodesWithContentDescription("Без ограничения").onFirst().performClick()
        settle(); step(600)
        assertEquals(0, runBlocking { LiteSettings(compose.activity).reconnectLimit.first() })
        assert(shown("Приложение восстанавливает подключение без ограничения числа попыток."))

        assert(shown("Переподключение по расписанию"))
        assert(shown("Приложение не переподключается по расписанию."))
        listOf("1 ч", "3 ч", "6 ч", "12 ч").forEach { assert(!shown(it)) { "chip «$it» shown with the switch off" } }

        runBlocking { LiteSettings(compose.activity).saveScheduledReconnect(true) }
        settle(); step(600)
        listOf("1 ч", "3 ч", "6 ч", "12 ч").forEach { assert(shown(it)) { "no chip «$it»" } }
        assert(shown("Приложение переподключается каждые 6 часов, когда нет активной передачи данных."))
        step(500)
        compose.onAllNodesWithText("1 ч").onFirst().performClick()
        settle(); step(600); settle()
        assertEquals(1, runBlocking { LiteSettings(compose.activity).scheduledReconnectHours.first() })
        assert(shown("Приложение переподключается каждый час, когда нет активной передачи данных."))
    }
}

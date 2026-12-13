package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.ui.apps.AppItem
import com.wdtt.client.ui.apps.AppsMessage
import com.wdtt.client.ui.components.control.ArdttSearchBar
import com.wdtt.client.ui.home.JournalRowText
import com.wdtt.client.ui.home.journalRows
import com.wdtt.client.ui.theme.ArdttColors
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

class JournalRowsTest {
    @Test fun onlyAdjacentIdenticalLinesAreGrouped() {
        val start = "===== 12:00:00.000 запуск клиента: режим test, потоков 4 ====="
        val lines = listOf(start, "error", "error", "error", "ok", "error")
        val rows = journalRows(lines, false)
        assertEquals(listOf(1, 3, 1, 1), rows.map { it.count })
        assertEquals(listOf(false, true, false, true), rows.map { it.error })
        assertEquals(lines, rows.flatMap { row -> List(row.count) { row.text } })
        assertEquals("Запуск подключения", journalRows(lines, true).first().text)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h800dp-xxhdpi")
class AppsAndJournalTest {
    @get:Rule val compose = createComposeRule()

    @Test fun appMessagesAndDisabledSearch() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme {
                Column {
                    AppsMessage(null, false)
                    AppsMessage(Result.success(emptyList()), false)
                    AppsMessage(Result.success(listOf(AppItem("org.maps", "Maps", false))), true)
                    AppsMessage(Result.failure(SecurityException()), false)
                    ArdttSearchBar("", {}, false, enabled = false)
                }
            }
        }
        compose.mainClock.advanceTimeBy(800)
        compose.onNodeWithText("Загрузка приложений").assertExists()
        compose.onNodeWithText("Нет доступных приложений.").assertExists()
        compose.onNodeWithText("Приложения не найдены.").assertExists()
        compose.onNodeWithText("Приложение не получило список установленных приложений.").assertExists()
        compose.onNodeWithContentDescription("Поиск", useUnmergedTree = true).assertIsNotEnabled()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/apps_messages.png")
    }

    @Test fun repeatedErrors() {
        val start = "===== 12:00:00.000 запуск клиента: режим test, потоков 4 ====="
        compose.setContent {
            ArdttTheme {
                Column(Modifier.background(ArdttColors.TerminalBgDark)) {
                    journalRows(listOf(start, "error", "error", "error"), true).forEach { JournalRowText(it) }
                }
            }
        }
        compose.onNodeWithText(start).assertDoesNotExist()
        compose.onNodeWithText("Запуск подключения").assertExists()
        compose.onNodeWithText("error").assertExists()
        compose.onNodeWithText("×3").assertExists()
        compose.onRoot().captureRoboImage("build/outputs/roborazzi/journal_repeats.png")
    }
}

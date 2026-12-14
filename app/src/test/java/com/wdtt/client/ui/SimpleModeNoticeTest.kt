package com.wdtt.client.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.wdtt.client.ui.home.SimpleModeNotice
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SimpleModeNoticeTest {
    @get:Rule val compose = createComposeRule()

    @Test fun showsActionsAndCloses() {
        val visible = mutableStateOf(true)
        compose.setContent {
            if (visible.value) SimpleModeNotice(onClose = { visible.value = false }, onSettings = {})
        }
        val message = compose.onNodeWithText("Упрощённый режим включён для плавной работы на этом устройстве.\nВыключить его можно в разделе «Настройки» → «Интерфейс».")
        message.assertIsDisplayed()
        compose.onNodeWithText("Открыть настройки").assertHasClickAction()
        compose.onNodeWithContentDescription("Закрыть").performClick()
        message.assertDoesNotExist()
    }
}

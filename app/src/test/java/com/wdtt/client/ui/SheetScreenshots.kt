package com.wdtt.client.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.ui.test.junit4.createComposeRule
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.lite.RawLog
import com.wdtt.client.ui.home.LogsSheet
import com.wdtt.client.ui.home.WhatsNewSheet
import com.wdtt.client.lite.ReleaseNotes
import com.wdtt.client.ui.profiles.ProfileSheet
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Profile and log sheets rendered for visual review. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1100dp-xxhdpi")
class SheetScreenshots {
    @get:Rule val compose = createComposeRule()

    private val profile = ConnectionProfile(
        id = "p1", name = "111", peer = "203.0.113.10:56000",
        vkHashes = "abcDEF123", workersPerHash = 18, listenPort = 9000, password = "secret-pass",
    )

    @Test fun profileSheetDark() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("dark") {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    ProfileSheet(profile = profile, isActive = true, ping = 0L, onDismiss = {}, onOtherProfiles = {})
                }
            }
        }
        compose.mainClock.advanceTimeBy(2000)
        captureScreenRoboImage("build/outputs/roborazzi/sheet_profile.png")
    }

    /**
     * The subscription block in each state, light and dark, at the sheet's width, for review.
     * At hdpi: at xxhdpi the picture (2400 × 4500 px) ran the CI runner out of memory.
     */
    @Test @Config(sdk = [35], qualifiers = "w800dp-h1500dp-hdpi")
    fun subscriptionFaces() {
        val zone = java.time.ZoneId.of("Europe/Moscow")
        val now = java.time.LocalDateTime.of(2026, 12, 8, 10, 0).atZone(zone).toInstant().toEpochMilli()
        fun end(days: Long) = java.time.LocalDateTime.of(2026, 12, 8, 12, 0).plusDays(days).atZone(zone).toEpochSecond()
        fun view(expires: Long?) = com.wdtt.client.lite.SubscriptionText.view(
            expires?.let { com.wdtt.client.lite.SubscriptionInfo(it, 2, 2, now) }, 3, now, zone,
        )
        val views = listOf(view(end(349)), view(end(3)), view(end(1)), view(end(268)), view(1L), view(0L), view(null))
        compose.setContent {
            androidx.compose.foundation.layout.Row(Modifier.fillMaxSize()) {
                listOf("light", "dark").forEach { theme ->
                    ArdttTheme(theme) {
                        androidx.compose.foundation.layout.Column(
                            Modifier.weight(1f).fillMaxSize().background(MaterialTheme.colorScheme.background).padding(10.dp),
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
                        ) {
                            views.forEach { v ->
                                androidx.compose.foundation.layout.Column(
                                    Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(20.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp),
                                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                                ) { com.wdtt.client.ui.profiles.SubscriptionFace(v, animate = false) }
                            }
                        }
                    }
                }
            }
        }
        compose.waitForIdle()
        // The date is read out whole by a screen reader.
        org.junit.Assert.assertEquals(2, compose.onAllNodes(androidx.compose.ui.test.hasContentDescription("до 22 ноября 2027")).fetchSemanticsNodes().size)
        captureScreenRoboImage("build/outputs/roborazzi/subscription_faces.png")
    }

    /** The dates running away to «∞», frame by frame, for review. */
    @Test @Config(sdk = [35], qualifiers = "w360dp-h200dp-xhdpi")
    fun endlessCalendar() {
        val v = com.wdtt.client.lite.SubscriptionText.view(com.wdtt.client.lite.SubscriptionInfo(0L, 2, 2, 0L), 3)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("light") {
                androidx.compose.foundation.layout.Column(
                    Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceVariant).padding(16.dp),
                    verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp),
                ) { com.wdtt.client.ui.profiles.SubscriptionFace(v) }
            }
        }
        for (i in 0..55) {
            captureScreenRoboImage("build/outputs/roborazzi/endless/%02d.png".format(i))
            compose.mainClock.advanceTimeBy(32)
        }
        compose.onNode(androidx.compose.ui.test.hasText("Бессрочно")).assertExists()
    }

    @Test fun logsSheetDark() {
        RawLog.clear()
        RawLog.marker("запуск клиента: режим rawtun, потоков 18")
        listOf(
            "2026/11/20 23:35:01.118 [Основной] Хешей=1, Потоков=18",
            "2026/11/20 23:35:01.120 [СЕТЬ] Режим: VPN (raw-IP)",
            "2026/11/20 23:35:01.402 [СЕТЬ] DNS доступен: Яндекс DNS [OK: 77.88.8.8, 77.88.8.1]",
            "2026/11/20 23:35:01.403 [СЕТЬ] Маскировка: Аудиозвонок (OPUS)",
            "2026/11/20 23:35:01.404 [СЕТЬ] TURN: TCP",
            "2026/11/20 23:35:01.405 [КЛИЕНТ] Режим VK: vkcalls",
            "2026/11/20 23:35:01.406 [WRAP] Ключ выведен из пароля, режим RTP AEAD активен",
            "2026/11/20 23:35:02.911 [ВК] Учетные данные проверены ✓",
            "2026/11/20 23:35:03.507 [ВОРКЕР #1] Ошибка: FATAL_AUTH: неверный пароль подключения",
        ).forEach { RawLog.add(it) }
        RawLog.marker("приложение остановило туннель: Неверный пароль подключения. Воркеры остановлены.")
        RawLog.marker("клиент завершился, код 0")
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme("dark") {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    LogsSheet(onDismiss = {})
                }
            }
        }
        compose.mainClock.advanceTimeBy(2000)
        captureScreenRoboImage("build/outputs/roborazzi/sheet_logs.png")
    }

    /** «Что нового» with the description of 1.2.0. */
    private fun whatsNew(theme: String) {
        val dir = generateSequence(java.io.File("").absoluteFile) { it.parentFile }
            .map { java.io.File(it, "docs/releases") }.first { it.isDirectory }
        val sections = ReleaseNotes.sections(java.io.File(dir, "v1.2.0.md").readText())
        compose.mainClock.autoAdvance = false
        compose.setContent {
            ArdttTheme(theme) {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    WhatsNewSheet("1.2.0", sections, onDismiss = {})
                }
            }
        }
        compose.mainClock.advanceTimeBy(2000)
        captureScreenRoboImage("build/outputs/roborazzi/sheet_whats_new_$theme.png")
    }

    @Test fun whatsNewLight() = whatsNew("light")

    @Test fun whatsNewDark() = whatsNew("dark")
}

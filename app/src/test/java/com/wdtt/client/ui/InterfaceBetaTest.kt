package com.wdtt.client.ui

import android.content.Context
import android.os.SystemClock
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.github.takahirom.roborazzi.captureRoboImage
import com.wdtt.client.*
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.NoticeHistory
import com.wdtt.client.lite.NoticeHistory.Kind
import com.wdtt.client.testing.FakeAndroidKeyStore
import com.wdtt.client.testing.shownList
import com.wdtt.client.testing.tab
import com.wdtt.client.ui.festive.festiveDateOverride
import com.wdtt.client.ui.home.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper
import java.time.LocalDate

class QualityMathTest {
    @Test fun settingsSynonymsAndOptionalSections() {
        val all = settingsIndex(true, true, true)
        assertEquals("Работа в фоне", all.single { it.matches("БАТАРЕЯ") }.title)
        assertEquals("Обратная связь", all.single { it.matches("отчеты") }.title)
        assertEquals(bypassTarget, all.single { it.matches("обход") })
        assertEquals(2, all.count { it.matches("уведомления") })
        assertEquals(AutoConnectText.TITLE, all.single { it.matches("магнитола") }.title)
        assertEquals(4, settingsIndex(false, false, false).last().item)
    }

    @Test fun permissionSummaryOnlyCountsFullGrantsAndSupportedOptions() {
        val summary = permissionCount(AccessState.entries + AccessState.Allowed)
        assertEquals("Разрешено 2 из 6", summary.label)
        assertEquals("2 из 6", summary.short)
    }

    @Test fun permissionStatusRequiresEvidenceForRefusal() {
        assertEquals(AccessState.Pending, accessState(false, false, false))
        assertEquals(AccessState.Denied, accessState(false, true, true))
        assertEquals(AccessState.Blocked, accessState(false, true, false))
        assertEquals(AccessState.Allowed, accessState(true, true, false))
        assertEquals(permissionsTarget, settingsIndex(true, true, true).single { it.matches("геолокация") })
    }

    @Test fun diagnosisNeverAssumesSuccess() {
        val d = Diagnosis(ConnectionPipelineState(failed = ConnectionStep.WORKERS, completed = setOf(ConnectionStep.DNS)), "")
        assertEquals("Выполнено", d.state(ConnectionStep.DNS))
        assertEquals("Ошибка", d.state(ConnectionStep.WORKERS))
        assertEquals("Нет данных", d.state(ConnectionStep.RAW))
    }
}

/** Capture the guide on its own so other open sheets cannot obscure it in Robolectric. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SettingsGuideTest {
    @get:Rule val compose = createComposeRule()

    private fun checkGuide(guide: AccessGuide, name: String, theme: String) {
        compose.setContent {
            com.wdtt.client.ui.theme.ArdttTheme(theme) { SettingsGuide(guide, {}, {}) }
        }
        compose.onNodeWithText(guide.path).assertIsDisplayed()
        compose.onNodeWithText("Открыть настройки").assertIsDisplayed()
        compose.onNodeWithText("Не сейчас").assertIsDisplayed()
        compose.onNode(isDialog()).captureRoboImage("build/outputs/roborazzi/beta_guide_$name.png")
    }

    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
    fun smallPhone() = checkGuide(AccessGuide.Phone, "phone", "light")

    @Test @Config(sdk = [28], qualifiers = "w800dp-h480dp-land-mdpi")
    fun headUnit() = checkGuide(AccessGuide.Install, "car", "dark")
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h850dp-xhdpi")
class InterfaceBetaTest {
    @get:Rule val compose = createEmptyComposeRule()
    private val ctx = ApplicationProvider.getApplicationContext<Context>()
    private val store = ProfilesStore(ctx)
    private val lite = LiteSettings(ctx)

    @Before fun setup() {
        FakeAndroidKeyStore.install()
        festiveDateOverride = LocalDate.of(2026, 10, 20)
        runBlocking {
            NoticeHistory.clear(ctx)
            store.profiles.first().forEach { store.deleteProfile(it.id) }
            lite.saveSimpleMode(false)
            store.saveProfile(ConnectionProfile("a", "Работа", "", "", 8, 9000, ""))
            store.saveProfile(ConnectionProfile("b", "Дом", "", "", 8, 9000, ""))
            store.personalize("a", 2, 2, false)
            store.personalize("b", 1, 0, true)
            SettingsStore(ctx).run { saveCurrentProfile("b", "Дом"); saveThemeMode("dark") }
        }
        compose.mainClock.autoAdvance = false
    }

    @After fun reset() {
        TunnelManager.running.value = false
        TunnelManager.connectedSinceMs.value = 0L
        TunnelManager.connectionPipeline.value = ConnectionPipelineState()
        TunnelManager.resetLiveStats()
        festiveDateOverride = null
        runBlocking {
            NoticeHistory.clear(ctx)
            store.profiles.first().forEach { store.deleteProfile(it.id) }
            SettingsStore(ctx).saveCurrentProfile("", "")
        }
    }

    private fun settle() = repeat(9) {
        Thread.sleep(40)
        ShadowLooper.idleMainLooper()
        compose.mainClock.advanceTimeBy(130)
    }

    private fun show(block: () -> Unit) {
        ActivityScenario.launch(MainActivity::class.java).use { settle(); block() }
    }

    @OptIn(com.github.takahirom.roborazzi.ExperimentalRoborazziApi::class)
    private fun shot(name: String) = captureScreenRoboImage("build/outputs/roborazzi/beta_$name.png")

    private fun connected(uneven: Boolean = false) {
        val session = TunnelManager::class.java.getDeclaredField("history").apply { isAccessible = true }.get(TunnelManager) as SessionStats
        val end = SystemClock.elapsedRealtime()
        val values = if (uneven) listOf(42L, 58, 50, 45, 71, 58, 178, 70, 190, 147)
            else listOf(50L, 64, 58, 95, 51, 38, 49, 42, 48, 43)
        var total = 40.0
        values.forEachIndexed { i, p ->
            total += if (i % 3 == 1) 2.0 else .4
            session.record(Sample(end - (9 - i) * 3000L, total, 3.0, p))
        }
        with(TunnelManager) {
            connectedSinceMs.value = System.currentTimeMillis() - 1820000
            pingMs.value = values.last()
            trafficDownMb.value = total
            trafficUpMb.value = 3.0
            running.value = true
        }
        settle()
    }

    private fun checkTileHeights() {
        val heights = listOf("Пинг", "Время", "Трафик").map {
            compose.onNodeWithText(it).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.height
        }
        assertEquals("all three tiles should have the same height", 1, heights.distinct().size)
    }

    @Test fun trafficDetailsOpenFromCompactTile() = show {
        connected(uneven = true)
        checkTileHeights()
        compose.onNodeWithText("147 мс").assertIsDisplayed()
        compose.onNodeWithText("Трафик").performClick()
        settle()
        compose.onNodeWithText("Трафик за сеанс").assertIsDisplayed()
        shot("traffic-details")
    }

    @Test fun normalHome() = show {
        connected()
        compose.onNodeWithText("43 мс").assertIsDisplayed()
        shot("home")
        compose.onNodeWithText("Пинг").performClick()
        settle()
        compose.onNodeWithText("Задержка").assertIsDisplayed()
    }

    @Test @Config(sdk = [28], qualifiers = "w800dp-h480dp-land-mdpi")
    fun simpleHeadUnitDefersBypassAndRetainsVisitedScreens() {
        val apps = com.wdtt.client.ui.apps.InstalledApps
        apps.forget()
        runBlocking {
            lite.saveSimpleMode(true)
            store.personalize("b", 30, 0, true, newName = "Алексей Борисов")
        }
        subscriptionDays(20)
        show {
            compose.mainClock.advanceTimeBy(KEEP_PAGES_AFTER_MS + 4 * KEEP_PAGES_STEP_MS)
            settle()
            val add = hasText("Добавить профиль") and hasClickAction()
            compose.onNode(add).assertDoesNotExist()
            assertNull(apps.list.value)
            connected()
            compose.onNodeWithText("43 мс").assertIsDisplayed()
            checkTileHeights()
            assertBellBesideProfile()
            shot("simple-car-home")
            compose.tab("Настройки").performClick()
            settle()
            compose.tab("Настройки").assertIsSelected()
            assertNull(apps.list.value)
            compose.tab("Профили").performClick()
            settle()
            compose.onNode(add).assertExists()
            compose.tab("Обход").performClick()
            settle()
            assertTrue(apps.list.value?.isSuccess == true)
            compose.onNode(add).assertExists()
            compose.tab("Главная").performClick()
            settle()
            compose.onNodeWithText("Пинг").performClick()
            settle()
            compose.onNodeWithText("Задержка").assertIsDisplayed()
        }
    }

    @Test fun resetAllAppearanceIsADraftUntilSaved() {
        runBlocking {
            store.personalize("b", 3, 0xFF3377AA.toInt(), true, mapOf(3 to "Машина", 1 to "Дача"), "Моё имя")
            store.incrementProfileTraffic("b", 11.0)
            SettingsStore(ctx).renameIfCurrent("b", "Моё имя")
        }
        val before = runBlocking { store.getProfileOnce("b")!! }
        show {
            compose.tab("Профили").performClick()
            settle()
            compose.onNode(hasText("Моё имя") and hasText("Активный")).performClick()
            settle()
            profileAction("Оформление")
            settle()
            compose.onNodeWithText("Сбросить по умолчанию").performScrollTo().performClick()
            settle()
            compose.onNode(hasSetTextAction() and hasText("Дом")).assertExists()
            compose.onNodeWithContentDescription("Без значка").assertIsSelected()
            assertEquals(before, runBlocking { store.getProfileOnce("b") })
            shot("defaults")
            compose.onNodeWithText("Сохранить").performScrollTo().performClick()
            settle()
            assertEquals(before.copy(symbol = 0, tint = 0, pinned = false, name = "Дом", iconNames = emptyMap()),
                runBlocking { store.getProfileOnce("b") })
            assertEquals("Дом", runBlocking { SettingsStore(ctx).currentProfileName.first() })
        }
    }

    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
    fun narrow() = show {
        connected()
        shot("small")
        compose.onNodeWithContentDescription("Уведомления").assertIsDisplayed()
        compose.onNodeWithContentDescription("Выбрать профиль").assertIsDisplayed()
        compose.onNode(hasContentDescription("Дом") and hasClickAction() and !hasText("Активный")).assertIsDisplayed()
        compose.onNode(hasText("Дом") and !hasText("Активный")).assertIsDisplayed()
    }

    private fun subscriptionDays(days: Long) {
        val now = System.currentTimeMillis()
        runBlocking { lite.saveSubscription("b", com.wdtt.client.lite.SubscriptionInfo(
            now / 1000 + days * 86_400, 2, 1, now,
        )) }
    }

    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
    fun nameAndTermBesideTheArrow() {
        subscriptionDays(23)
        show {
            val icon = compose.onNode(hasContentDescription("Дом") and hasClickAction() and !hasText("Активный"))
            val term = compose.onNode(hasText("23 дня") and hasContentDescription("Выбрать профиль"))
            icon.assertIsDisplayed()
            val textLayouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            compose.onNode(hasText("Дом") and !hasText("Активный")).assertIsDisplayed()
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(textLayouts) }
            assertFalse(textLayouts.single().isLineEllipsized(0))
            term.assertIsDisplayed()
            assertTrue(icon.fetchSemanticsNode().boundsInRoot.right <= term.fetchSemanticsNode().boundsInRoot.left)
            shot("term-icon")
            term.performClick()
            settle()
            compose.onNode(hasText("Работа") and hasAnyAncestor(isPopup())).assertIsDisplayed()
        }
    }

    private fun assertOneLine(title: String, term: String) {
        fun bounds(text: String): androidx.compose.ui.geometry.Rect {
            val matches = compose.onAllNodesWithText(text, useUnmergedTree = true)
            val visible = matches.fetchSemanticsNodes().indices.first { matches[it].isDisplayed() }
            return matches[visible].fetchSemanticsNode().boundsInRoot
        }
        val name = bounds(title)
        val days = bounds(term)
        assertEquals(name.center.y, days.center.y, 2f)
        assertTrue(name.right <= days.left)
        assertTrue(days.right <= compose.onNodeWithContentDescription("Выбрать профиль", useUnmergedTree = true)
            .fetchSemanticsNode().boundsInRoot.left)
    }

    private fun assertBellBesideProfile() {
        val arrow = compose.onNodeWithContentDescription("Выбрать профиль").fetchSemanticsNode().boundsInRoot
        val bell = compose.onNodeWithContentDescription("Уведомления").fetchSemanticsNode().boundsInRoot
        // Material's 40 dp icon button is inset 4 dp on each side of its 48 dp touch target.
        assertEquals(4f * ctx.resources.displayMetrics.density, bell.left - arrow.right, 1f)
        assertEquals(bell.center.y, arrow.center.y, 1f)
    }

    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
    fun longProfileNameUsesAvailableWidthAndKeepsTerm() {
        val name = "Домашний сервер в Санкт-Петербурге"
        subscriptionDays(20)
        runBlocking { store.personalize("b", 21, 0, false, newName = name) }
        show {
            assertBellBesideProfile()
            val layouts = mutableListOf<androidx.compose.ui.text.TextLayoutResult>()
            compose.onNode(hasText(name) and hasContentDescription("Сервер") and !hasText("Активный"))
                .assertIsDisplayed()
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.GetTextLayoutResult) { it(layouts) }
            val line = layouts.single { it.layoutInput.text.text == name }
            assertEquals(1, line.lineCount)
            assertTrue(line.isLineEllipsized(0))
            shot("long-profile-name")
            assertTrue(line.getLineEnd(0, visibleEnd = true) >= 3)
            compose.onNode(hasText("20 дней") and !hasText("Активный")).assertIsDisplayed()
            assertOneLine(name, "20 дней")
            compose.onNodeWithContentDescription("Выбрать профиль").performClick()
            settle()
            compose.onNode(hasText(name) and hasAnyAncestor(isPopup())).assertIsDisplayed()
        }
    }

    @Test fun networkProfileWithNameAndTerm() {
        subscriptionDays(20)
        runBlocking { store.personalize("b", 21, 0, false, newName = "Анна Борисова") }
        show {
            connected()
            assertBellBesideProfile()
            compose.onNode(hasText("Анна Борисова") and hasContentDescription("Сервер") and !hasText("Активный")).assertIsDisplayed()
            compose.onNodeWithText("А. Б.").assertDoesNotExist()
            compose.onNode(hasText("20 дней") and hasContentDescription("Выбрать профиль")).assertIsDisplayed()
            assertOneLine("Анна Борисова", "20 дней")
            shot("profile-name")
            compose.onNodeWithContentDescription("Выбрать профиль").performClick()
            settle()
            compose.onNode(hasText("Анна Борисова") and hasAnyAncestor(isPopup())).assertIsDisplayed()
            shot("menu")
        }
    }

    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
    fun endlessWordWithCaption() {
        runBlocking {
            store.personalize("b", 4, 2, false, mapOf(4 to "Приватный VPN"))
            lite.saveSubscription("b", com.wdtt.client.lite.SubscriptionInfo(0L, 2, 1, System.currentTimeMillis()))
        }
        show {
            assertBellBesideProfile()
            assertOneLine("Приватный VPN", "бессрочно")
            shot("endless")
        }
    }

    @Test fun captionAndTermAreBothVisible() {
        subscriptionDays(2)
        runBlocking { store.personalize("b", 4, 2, true, mapOf(4 to "В пути")) }
        show {
            compose.onNodeWithText("В пути").assertIsDisplayed()
            compose.onNode(hasText("2 дня") and hasContentDescription("Выбрать профиль")).assertIsDisplayed()
            shot("term-caption")
        }
    }

    @Test @Config(sdk = [28], qualifiers = "w800dp-h480dp-land-mdpi")
    fun singleProfileShowsTermInTheSameButton() {
        subscriptionDays(7)
        runBlocking {
            lite.saveSimpleMode(true)
            store.deleteProfile("a")
        }
        show {
            compose.onNodeWithContentDescription("Выбрать профиль").assertDoesNotExist()
            val button = compose.onNode(hasContentDescription("Дом") and hasText("7 дней", substring = true) and hasClickAction())
            button.assertIsDisplayed()
            shot("term-single")
            button.performClick()
            settle()
            compose.onNodeWithText("Активный").assertIsDisplayed()
            compose.onNodeWithContentDescription("Действия с профилем").assertExists()
        }
    }

    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
    fun longTermKeepsTheFullValueForAccessibility() {
        subscriptionDays(365)
        runBlocking { store.personalize("b", 18, 2, true, mapOf(18 to "В дороге")) }
        show {
            assertOneLine("В дороге", "365 дней")
            compose.onNodeWithContentDescription("Выбрать профиль", useUnmergedTree = true).assertIsDisplayed()
            shot("term-long")
        }
    }

    @Test fun renamedIconInLightTheme() {
        runBlocking {
            store.personalize("b", 3, 2, true, mapOf(3 to "В пути"), "Дача")
            SettingsStore(ctx).saveThemeMode("light")
        }
        show {
            connected()
            compose.onNode(hasText("В пути") and hasContentDescription("В пути")).assertIsDisplayed()
            compose.onNode(hasText("Дача") and !hasText("Активный")).assertDoesNotExist()
            shot("light")
        }
    }

    @Test fun expandedPaletteAndHomeCaption() = show {
        compose.onNode(hasContentDescription("Дом") and hasClickAction() and !hasText("Активный")).performClick()
        settle()
        profileAction("Оформление")
        settle()
        compose.onNodeWithContentDescription("Терминал").assertDoesNotExist()
        compose.onNodeWithContentDescription("Ракета").assertDoesNotExist()
        compose.onNodeWithContentDescription("Роутер").assertIsDisplayed()
        compose.onNodeWithContentDescription("Сервер").assertIsDisplayed()
        shot("network-icons")
        compose.onNodeWithContentDescription("Ещё значки").performScrollTo().performClick()
        settle()
        compose.onNodeWithContentDescription("Терминал").performScrollTo().assertIsDisplayed()
        shot("extra-icons")
        compose.onNodeWithContentDescription("Терминал").performClick()
        settle()
        compose.onNodeWithContentDescription("Сетевой узел").assertDoesNotExist()
        // An explicitly typed caption may match the picker label.
        compose.onAllNodes(hasSetTextAction())[1].performTextReplacement("Терминал")
        compose.onNodeWithText("Сохранить").performScrollTo().performClick()
        settle()
        val saved = runBlocking { store.getProfileOnce("b")!! }
        assertEquals(43, saved.symbol)
        assertEquals("Терминал", saved.iconNames[saved.symbol])
        assertEquals("Дом", saved.name)
        compose.onNodeWithContentDescription("Действия с профилем").assertExists()
    }

    @Test fun customColorSurvivesBackAndAppliesOnlyOnSave() = show {
        compose.onNode(hasContentDescription("Дом") and hasClickAction() and !hasText("Активный")).performClick()
        settle()
        profileAction("Оформление")
        settle()
        compose.onAllNodes(hasSetTextAction())[1].performTextReplacement("Домой")
        val palette = compose.onNodeWithContentDescription("Палитра цветов")
        palette.performScrollTo().performClick()
        settle()
        val wheel = compose.onNodeWithContentDescription("Цветовой круг")
        wheel.performTouchInput {
            down(center)
            moveTo(androidx.compose.ui.geometry.Offset(center.x * .5f, center.y))
            up()
        }
        compose.onNodeWithContentDescription("Яркость цвета")
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetProgress) { it(.8f) }
        settle()
        shot("palette")
        compose.onNodeWithText("Выбрать цвет").performScrollTo().performClick()
        settle()
        palette.performScrollTo().assertIsSelected().performClick()
        settle()
        wheel.performTouchInput { click(androidx.compose.ui.geometry.Offset(center.x * 1.7f, center.y)) }
        compose.onNodeWithContentDescription("Назад").performClick()
        settle()
        assertEquals(0, runBlocking { store.getProfileOnce("b")!!.tint })
        compose.onNodeWithText("Сохранить").performScrollTo().performClick()
        settle()
        val saved = runBlocking { store.getProfileOnce("b")!! }
        val color = com.wdtt.client.ui.profiles.profileColor(saved.tint)
        assertEquals(255, saved.tint ushr 24)
        assertEquals(.8f, color.green, .02f)
        assertEquals(color.green, color.blue, .02f)
        assertTrue(color.red < .48f)
        assertEquals("Домой", saved.iconNames[1])
        for (bg in listOf(androidx.compose.ui.graphics.Color.White, androidx.compose.ui.graphics.Color.Black)) {
            val ink = com.wdtt.client.ui.profiles.profileInk(saved, bg)
            assertTrue(com.wdtt.client.ui.theme.ArdttSurface.contrastRatio(ink, bg) >= 4.5f)
        }
    }

    @Test fun noIconShowsNameEvenForAFavorite() {
        runBlocking { store.personalize("b", 0, 2, true, mapOf(1 to "Квартира"), "Подписка") }
        show {
            compose.onNode(hasText("Подписка") and !hasText("Активный")).assertIsDisplayed()
            compose.onNodeWithText("Квартира").assertDoesNotExist()
        }
    }

    @Test fun failedConnection() = show {
        TunnelManager.connectionPipeline.value = ConnectionPipelineState(current = ConnectionStep.WORKERS,
            failed = ConnectionStep.WORKERS, completed = ConnectionStep.entries.take(4).toSet(), visible = true)
        settle()
        shot("failure")
        compose.onNodeWithText("Нет ответа от сервера", substring = true).performClick()
        settle()
        compose.onNodeWithText("Диагностика").assertIsDisplayed()
        compose.onNodeWithText("Повторить").assertIsDisplayed()
        shot("diagnosis")
        if (com.wdtt.client.report.ReportSender.available) {
            compose.onNodeWithText("Отправить отчёт").performClick()
            settle()
            compose.onNodeWithText("Что будет отправлено").assertExists()
            ReportWindows.open.value = null
        }
    }

    @Test fun notifications() = show {
        runBlocking {
            NoticeHistory.record(ctx, Kind.Recovered)
            NoticeHistory.record(ctx, Kind.Update, "1.6.2")
            NoticeHistory.record(ctx, Kind.Update, "1.6.2")
            NoticeHistory.record(ctx, Kind.Expiry, "b", "1799960000")
            NoticeHistory.record(ctx, Kind.Report, "8", "Working")
            assertEquals(4, NoticeHistory.observe(ctx).first().size)
        }
        settle()
        compose.onNodeWithContentDescription("Уведомления, новых 4").performClick()
        settle()
        shot("notices")
        compose.onNodeWithContentDescription("Очистить уведомления").performClick()
        settle()
        compose.onNodeWithText("Отмена").performClick()
        settle()
        assertEquals(4, runBlocking { NoticeHistory.observe(ctx).first().size })
        compose.onNodeWithText("Соединение восстановлено").performClick()
        settle()
        compose.onNodeWithText("Время подключения").assertExists()
        assertTrue(runBlocking { NoticeHistory.observe(ctx).first().none { it.unread } })
    }

    @Test fun expiryOpensTheRightProfileWithoutSwitching() = show {
        runBlocking { NoticeHistory.record(ctx, Kind.Expiry, "a", "1799960000") }
        settle()
        compose.onNodeWithContentDescription("Уведомления, новых 1").performClick()
        settle()
        compose.onNodeWithText("Подписка до", substring = true).performClick()
        settle()
        compose.onNodeWithText("Другие профили").assertExists()
        val labels = compose.onAllNodesWithText("Работа", useUnmergedTree = true)
        assertTrue(labels.fetchSemanticsNodes().indices.any { labels[it].isDisplayed() })
        assertEquals("b", runBlocking { SettingsStore(ctx).currentProfileId.first() })
    }

    private fun openActions() {
        compose.onNodeWithContentDescription("Действия с профилем").assertIsDisplayed().performClick()
        settle()
    }

    private fun profileAction(title: String) {
        openActions()
        compose.onNode(hasText(title) and hasAnyAncestor(isPopup())).assertIsDisplayed().performClick()
    }

    private fun openWorkCard() {
        compose.tab("Профили").performClick()
        settle()
        compose.onNode(hasText("Работа") and hasClickAction()).performClick()
        settle()
    }

    @Test fun compactProfileCardKeepsOnlyActivationAndConfirmsDeletion() {
        runBlocking {
            store.saveProfile(ConnectionProfile("a", "Швейцария", "example.org:443", "", 8, 9000, ""))
            SettingsStore(ctx).saveThemeMode("light")
        }
        show {
            compose.tab("Профили").performClick()
            settle()
            compose.onNode(hasText("Швейцария") and hasClickAction()).performClick()
            settle()
            compose.onNodeWithText("Сделать активным").assertIsDisplayed()
            val actions = listOf("Оформление", "Изменить", "Перенести", "Удалить")
            actions.forEach { compose.onNodeWithText(it).assertDoesNotExist() }
            shot("profile-card")
            openActions()
            actions.forEach { compose.onNode(hasText(it) and hasAnyAncestor(isPopup())).assertIsDisplayed() }
            shot("profile-actions")
            compose.onNode(hasText("Удалить") and hasAnyAncestor(isPopup())).performClick()
            settle()
            compose.onNodeWithText("Удалить профиль?").assertIsDisplayed()
            compose.onNodeWithText("Отмена").performClick()
            settle()
            assertNotNull(runBlocking { store.getProfileOnce("a") })
        }
    }

    @Test fun activeProfileFromHomeOffersTransferWithoutDeletion() = show {
        compose.onNode(hasContentDescription("Дом") and hasClickAction() and !hasText("Активный")).performClick()
        settle()
        compose.onNodeWithText("Сделать активным").assertDoesNotExist()
        compose.onNodeWithText("Другие профили").assertExists()
        shot("active-profile-card")
        openActions()
        compose.onNode(hasText("Удалить") and hasAnyAncestor(isPopup())).assertDoesNotExist()
        compose.onNode(hasText("Перенести") and hasAnyAncestor(isPopup())).performClick()
        settle()
        compose.onNodeWithText("Перенос на другое устройство").assertIsDisplayed()
    }

    @Test fun editOpensFromProfileMenu() = show {
        openWorkCard()
        profileAction("Изменить")
        settle()
        compose.onNodeWithText("Изменение профиля").assertIsDisplayed()
    }

    @Test fun activationStaysOneTapAway() = show {
        openWorkCard()
        compose.onNodeWithText("Сделать активным").performClick()
        settle()
        assertEquals("a", runBlocking { SettingsStore(ctx).currentProfileId.first() })
        compose.onNodeWithContentDescription("Действия с профилем").assertDoesNotExist()
    }

    @Test fun personalizeAndKeepAcrossEdit() = show {
        runBlocking {
            store.connected("b", System.currentTimeMillis())
            store.saveProfile(store.getProfileOnce("b")!!.copy(name = "Домашний"))
        }
        settle()
        compose.tab("Профили").performClick()
        settle()
        val home = compose.onNode(hasText("Домашний") and hasText("Активный"))
        assertTrue(home.fetchSemanticsNode().boundsInRoot.top < compose.onNodeWithText("Работа").fetchSemanticsNode().boundsInRoot.top)
        home.performClick()
        settle()
        profileAction("Оформление")
        settle()
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTextReplacement("Дача")
        fields[1].performTextReplacement("За городом")
        settle()
        compose.onNodeWithContentDescription("Сервер").performScrollTo().performClick()
        settle()
        fields[1].performTextReplacement("В пути")
        compose.onNodeWithContentDescription("Лиловый").performScrollTo().performClick()
        settle()
        shot("profile")
        compose.onNodeWithText("Сохранить").performScrollTo().performClick()
        settle()
        val p = runBlocking { store.getProfileOnce("b")!! }
        assertTrue(p.pinned && p.lastConnected > 0 && p.symbol == 21 && p.tint == 2)
        assertEquals(mapOf(1 to "За городом", 21 to "В пути"), p.iconNames)
        assertEquals("Дача", p.name)
        assertEquals(p.name, runBlocking { SettingsStore(ctx).currentProfileName.first() })
        assertTrue(runBlocking { store.getProfileOnce("a")!!.iconNames.isEmpty() })
    }

    @Test fun compactConnectionAndWifiSheet() = show {
        compose.tab("Настройки").performClick()
        settle()
        compose.shownList().performScrollToIndex(1)
        settle()
        compose.onNodeWithText(AutoConnectText.TITLE).assertIsDisplayed()
        compose.onNodeWithText(permissionsTarget.title).assertIsDisplayed()
        compose.onNode(hasText(permissionsTarget.title) and hasText("Разрешено ", substring = true)).assertIsDisplayed()
        compose.onNodeWithText(TunnelNotificationText.TITLE).assertDoesNotExist()
        compose.onNodeWithText(BackgroundWorkText.TITLE).assertDoesNotExist()
        compose.onNodeWithText(wifiTarget.title).assertDoesNotExist()
        shot("connection-settings")
        compose.onNodeWithText(TRUSTED_NETWORKS).performClick()
        settle()
        compose.onNodeWithText(wifiTarget.title).assertIsDisplayed()
        shot("wifi-settings")
    }

    @Test @Config(sdk = [28], qualifiers = "w800dp-h480dp-land-mdpi")
    fun installHintFitsOnHeadUnit() = show {
        compose.tab("Настройки").performClick()
        settle()
        compose.shownList().performScrollToIndex(1)
        settle()
        compose.onNodeWithText(permissionsTarget.title)
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        settle()
        compose.onNodeWithText("Установка обновлений")
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        settle()
        compose.onNodeWithText(AccessGuide.Install.path).assertIsDisplayed()
        compose.onNodeWithText("Открыть настройки").assertIsDisplayed()
        compose.onNodeWithText("Не сейчас").assertIsDisplayed()
        compose.onNodeWithText("Не сейчас").performClick()
        settle()
        compose.onNodeWithText(AccessGuide.Install.path).assertDoesNotExist()
        compose.onNodeWithText("Установка обновлений").assertExists()
    }

    @Test fun permissionsOnPhone() = show {
        compose.tab("Настройки").performClick()
        settle()
        compose.shownList().performScrollToNode(hasText("Разрешения"))
        settle()
        compose.onNodeWithText("Разрешения").performClick()
        settle()
        compose.onNodeWithText("VPN").assertIsDisplayed()
        compose.onNodeWithText("Геолокация в фоне").assertExists()
        compose.onNodeWithText("Установка обновлений").assertExists()
        compose.onNodeWithText("Системные разрешения").assertExists()
        shot("permissions")
    }

    @Test @Config(sdk = [28], qualifiers = "w800dp-h480dp-land-mdpi")
    fun permissionsOnHeadUnitViaSearch() = show {
        compose.tab("Настройки").performClick()
        settle()
        compose.onNodeWithContentDescription("Поиск в настройках").performClick()
        settle()
        compose.onNode(hasSetTextAction()).performTextInput("геолокация")
        settle()
        compose.onAllNodesWithText("Разрешения").onLast().performClick()
        settle()
        compose.onNodeWithText("VPN").assertIsDisplayed()
        compose.onNodeWithText("Геолокация в фоне").assertDoesNotExist()
        shot("permissions-car")
    }

    @Test fun searchOpensBypass() = show {
        compose.tab("Настройки").performClick()
        settle()
        compose.onNodeWithContentDescription("Поиск в настройках").performClick()
        settle()
        compose.onNode(hasSetTextAction()).performTextInput("обход")
        settle()
        compose.onNodeWithText(bypassTarget.title).performClick()
        settle()
        compose.tab("Обход").assertIsSelected()
    }

    @Test fun searchFindsBatterySetting() = show {
        compose.tab("Настройки").performClick()
        settle()
        compose.onNodeWithContentDescription("Поиск в настройках").performClick()
        settle()
        compose.onNode(hasSetTextAction()).performTextInput("батарея")
        settle()
        shot("search")
        compose.onNode(hasText(BackgroundWorkText.TITLE) and !isToggleable()).performClick()
        settle()
        compose.onNodeWithText(BackgroundWorkText.TITLE).assertIsDisplayed()
    }

    @Test @Config(sdk = [28], qualifiers = "w800dp-h480dp-land-mdpi")
    fun headUnit() {
        org.robolectric.Shadows.shadowOf(org.robolectric.shadows.ShadowDisplay.getDefaultDisplay()).setRotation(android.view.Surface.ROTATION_0)
        show {
            connected()
            compose.onNodeWithContentDescription("Отключиться").assertIsDisplayed()
            compose.onNodeWithTag(POWER_CARD_TAG, useUnmergedTree = true).assertIsDisplayed()
            compose.onNodeWithText("43 мс").assertIsDisplayed()
            shot("car")
            compose.onNode(hasContentDescription("Дом") and hasClickAction() and !hasText("Активный")).performClick()
            settle()
            profileAction("Оформление")
            settle()
            compose.onNodeWithContentDescription("Палитра цветов")
                .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
            settle()
            compose.onNodeWithContentDescription("Цветовой круг").assertIsDisplayed()
            compose.onNodeWithContentDescription("Яркость цвета").assertIsDisplayed()
            compose.onNodeWithText("Выбрать цвет").assertIsDisplayed()
            shot("car-palette")
        }
    }
}

package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.performScrollTo
import com.wdtt.client.report.RecordingAgreement
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureScreenRoboImage
import com.wdtt.client.SettingsStore
import com.wdtt.client.lite.CrashLog
import com.wdtt.client.lite.RawLog
import com.wdtt.client.report.Report
import com.wdtt.client.report.ReportBuilder
import com.wdtt.client.report.ReportRecorder
import com.wdtt.client.report.ReportRedactor
import com.wdtt.client.report.ReportSender
import com.wdtt.client.ui.home.LogsSheet
import com.wdtt.client.ui.home.ReportSource
import com.wdtt.client.ui.home.ReportSheet
import com.wdtt.client.ui.home.ReportText
import com.wdtt.client.ui.home.ReportTopic
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.After
import com.wdtt.client.ui.motion.AppHaptics
import com.wdtt.client.ui.motion.Haptic
import com.wdtt.client.ui.motion.LocalAppHaptics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The recording for the developer: its windows, and that taps get into it. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class ReportScreenshots {
    @get:Rule val compose = createComposeRule()
    private val felt = mutableListOf<Haptic>()
    private val feedback = AppHaptics(null, { felt += it }) { true }
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before fun on() {
        ReportSender.available = true
        // The settings outlive a test.
        kotlinx.coroutines.runBlocking { com.wdtt.client.lite.LiteSettings(context).run { saveReportConsent(false); saveRecordingGuideHidden(false) } }
    }
    @After fun off() { ReportSender.available = false; com.wdtt.client.ui.home.ReportWindows.run { open.value = null; crash.value = false }; com.wdtt.client.ui.home.cutoutOverride = null; ReportRecorder.clear(context); CrashLog.clear(context); RawLog.clear(); kotlinx.coroutines.runBlocking { com.wdtt.client.report.SentReports.clear(context); com.wdtt.client.report.ReportAnswers.clear(context) } }

    private fun shot(name: String) = captureScreenRoboImage("build/outputs/roborazzi/report_$name.png")

    private fun report() = ReportBuilder.compose(
        listOf(
            "qWDTT Client 1.6.0b (3667000)", "Android 16 (SDK 36), Google Pixel 9, arm64-v8a", "Собран: 2026-12-24 18:20:11 +0300", "",
            "=== Настройки", "Способ подключения: Teams, режим: Balanced",
        ),
        "Запись",
        List(30) { "18:19:${10 + it}.120 [СЕТЬ] dial udp 203.0.113.${it % 3 + 1}:56000: i/o timeout" }, ReportRedactor(),
    )

    private fun sheet(theme: String, source: ReportSource = ReportSource.Recording(ReportRecorder.Saved(0, 135_000)), send: suspend (String) -> ReportSender.Result = { ReportSender.Result.NoConnection }) = compose.setContent {
        ArdttTheme(theme) {
            Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                androidx.compose.runtime.CompositionLocalProvider(LocalAppHaptics provides feedback) {
                    ReportSheet(source, onDismiss = {}, load = { report() }, send = send)
                }
            }
        }
    }

    private fun journal(theme: String = "dark") = compose.setContent {
        ArdttTheme(theme) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { LogsSheet(onDismiss = {}) } }
    }

    private fun agree() = kotlinx.coroutines.runBlocking { com.wdtt.client.lite.LiteSettings(context).saveReportConsent() }

    private val click = androidx.compose.ui.semantics.SemanticsActions.OnClick
    private fun waitFor(what: androidx.compose.ui.test.SemanticsMatcher) = compose.waitUntil(5000) { compose.onAllNodes(what).fetchSemanticsNodes().isNotEmpty() }
    private fun press(text: String) { compose.onNode(hasText(text) and hasClickAction()).performSemanticsAction(click); settle() }
    private fun named(name: String) = compose.onNodeWithContentDescription(name)
    private fun back() { named(ReportText.BACK).performSemanticsAction(click); settle() }

    @Test fun oneWindowAndTheConsentFirst() {
        journal()
        settle()
        shot("feedback_empty")
        press(ReportTopic.Screen.title)
        waitFor(hasText(ReportText.START) and isEnabled())
        shot("feedback_topic")
        press(ReportText.START)
        // The agreement first; without the tick it cannot be accepted.
        assertEquals(ReportRecorder.State.Idle, ReportRecorder.state.value)
        compose.onNodeWithText(ReportText.AGREE).assertIsNotEnabled().performClick()
        settle()
        assertEquals(ReportRecorder.State.Idle, ReportRecorder.state.value)
        toTheEnd()
        compose.onNodeWithText(RecordingAgreement.READ).performClick()
        settle()
        compose.onNodeWithText(ReportText.AGREE).performClick()
        // Then how it works; «Больше не показывать» is on already.
        val never = hasText(com.wdtt.client.ui.home.GuideText.NEVER)
        compose.mainClock.autoAdvance = false
        repeat(40) { if (compose.onAllNodes(never).fetchSemanticsNodes().isEmpty()) { compose.mainClock.advanceTimeBy(100); org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(20) } }
        assertEquals(ReportRecorder.State.Idle, ReportRecorder.state.value)
        compose.onAllNodes(hasText(ReportText.START)).let { all -> all[all.fetchSemanticsNodes().size - 1] }.performSemanticsAction(click)
        compose.waitUntil(5000) { ReportRecorder.state.value is ReportRecorder.State.On }
    }

    /** Seen once with the mark on: the next recording starts at once and says what it is about; from its row the film can be seen again. */
    @Test fun theGuideIsNotShownAgain() {
        agree()
        kotlinx.coroutines.runBlocking { com.wdtt.client.lite.LiteSettings(context).saveRecordingGuideHidden(true) }
        journal("light")
        settle()
        press(ReportTopic.Other.title)
        waitFor(hasText(ReportText.START) and isEnabled())
        compose.onNodeWithText(com.wdtt.client.ui.home.GuideText.TITLE).assertIsDisplayed()
        press(ReportText.START)
        compose.waitUntil(5000) { ReportRecorder.state.value is ReportRecorder.State.On }
        compose.onNodeWithText(com.wdtt.client.ui.home.GuideText.NEVER).assertDoesNotExist()
        ReportRecorder.stop(context)
        assertTrue("Что произошло: Другое" in ReportRecorder.read(context, ReportRecorder.saved.value.single()).joinToString("\n"))
    }

    /** What each tile needs: the journal, the crash if there is one, a recording. */
    @Test fun eachTopicOpensWhatItNeeds() {
        val open = com.wdtt.client.ui.home.ReportWindows.open
        journal()
        settle()
        press(ReportTopic.Connection.title)
        assertEquals(ReportSource.Journal(ReportTopic.Connection), open.value)
        press(ReportTopic.Crash.title)
        compose.onNodeWithText(ReportText.NO_CRASH).assertIsDisplayed()
        press(ReportText.NO_RECORDING)
        assertEquals(ReportSource.Journal(ReportTopic.Crash), open.value)
        java.io.File(context.filesDir, "last_crash.txt").writeText("2026-12-28 21:24:13\nВерсия: 1.6.1b\n\nboom")
        press(ReportTopic.Crash.title)
        assertEquals(ReportSource.Crash, open.value)
    }

    @Test fun theJournalIsInTheMenu() {
        RawLog.add("[СЕТЬ] dial udp 203.0.113.1:56000: i/o timeout")
        journal()
        settle()
        named(ReportText.MORE).performSemanticsAction(click)
        settle()
        press(ReportText.JOURNAL_TITLE)
        shot("journal")
        press(ReportText.JOURNAL)
        assertEquals(ReportSource.Journal(ReportTopic.Connection), com.wdtt.client.ui.home.ReportWindows.open.value)
    }

    /** «Назад» of the phone: a step back, and only from the first page out of the window. */
    @Test fun backGoesOneStepBack() {
        var closed = false
        compose.setContent { ArdttTheme("dark") { LogsSheet(onDismiss = { closed = true }) } }
        settle()
        press(ReportTopic.Screen.title)
        fun key() { androidx.test.espresso.Espresso.pressBackUnconditionally(); settle() }
        key()
        compose.onNodeWithText(ReportText.ENTRY).assertIsDisplayed()
        assertTrue(!closed)
        key()
        assertTrue(closed)
    }

    private fun agreement(theme: String, name: String, accepted: Boolean = false) {
        compose.setContent {
            ArdttTheme(theme) { com.wdtt.client.ui.home.RecordingAgreementSheet(accepted, onAccept = {}, onRevoke = {}, onDismiss = {}) }
        }
        settle()
        shot(name)
        compose.onNodeWithText(if (accepted) ReportText.REVOKE else ReportText.AGREE).assertIsDisplayed()
    }

    @Test fun agreementDark() {
        agreement("dark", "agreement")
        // Not read to the end: the tick does nothing.
        compose.onNodeWithText(ReportText.SCROLL).assertIsDisplayed()
        compose.onNodeWithText(RecordingAgreement.READ).assertIsNotEnabled().performClick()
        settle()
        compose.onNodeWithText(ReportText.AGREE).assertIsNotEnabled()
        toTheEnd()
        compose.onNodeWithText(ReportText.SCROLL).assertDoesNotExist()
        shot("agreement_end")
        // Back to the beginning: the tick stays allowed.
        compose.onNodeWithText(RecordingAgreement.sections.first().title).performScrollTo()
        settle()
        compose.onNodeWithText(RecordingAgreement.READ).performClick()
        settle()
        compose.onNodeWithText(ReportText.AGREE).assertIsEnabled()
    }

    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
    fun agreementOnANarrowPhone() = agreement("light", "agreement_narrow")

    @Test fun agreementAccepted() = agreement("light", "agreement_accepted", accepted = true)

    /** The last lines, not only the last heading, have to be on screen. */
    private fun toTheEnd() {
        compose.onNode(androidx.compose.ui.test.hasScrollAction() and androidx.compose.ui.test.hasAnyDescendant(hasText(RecordingAgreement.sections.last().title)))
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.ScrollBy) { it(0f, 100_000f) }
        settle()
    }

    /** A window over a window opens in several rounds. */
    private fun settle() = repeat(6) {
        compose.mainClock.advanceTimeBy(200)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        compose.waitForIdle()
    }

    private fun three() {
        agree()
        val at = 1_798_130_000_000L
        repeat(3) { i -> ReportRecorder.start(context, at + i * 7_000_000L); ReportRecorder.stop(context, at + i * 7_000_000L + 135_000 * (i + 1)) }
    }

    @Test fun recordingsAreAListToOpen() {
        three()
        journal()
        settle()
        shot("records")
        val newest = ReportRecorder.saved.value.first()
        named("Запись, ${ReportText.day(newest.since)}").performScrollTo().performSemanticsAction(click)
        assertEquals(ReportSource.Recording(newest), com.wdtt.client.ui.home.ReportWindows.open.value)
    }

    /** A recording is deleted from its report, away from «Отправить», and only after a question. */
    @Test fun aRecordingIsDeletedFromItsReport() {
        three()
        val one = ReportRecorder.saved.value.first()
        sheet("dark", ReportSource.Recording(one))
        settle()
        named(ReportText.REMOVE).performSemanticsAction(click)
        settle()
        assertEquals(3, ReportRecorder.saved.value.size)
        compose.onNodeWithText(ReportText.REMOVE_BODY).assertIsDisplayed()
        press(ReportText.DELETE)
        assertEquals(2, ReportRecorder.saved.value.size)
        assertTrue(one !in ReportRecorder.saved.value)
    }

    /** What is written in the report stays with the recording, sent or not. */
    @Test fun aCommentStaysWithTheRecording() {
        three()
        val one = ReportRecorder.saved.value.first()
        sheet("light", ReportSource.Recording(one))
        settle()
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetText) { it(androidx.compose.ui.text.AnnotatedString("Панель вкладок не отвечает")) }
        settle()
        assertEquals("Панель вкладок не отвечает", ReportRecorder.words.value[one])
    }

    /** While it is being recorded the other topics wait. */
    @Test fun aRecordingGoesOn() {
        ReportRecorder.start(context)
        compose.mainClock.autoAdvance = false
        journal()
        repeat(6) { compose.mainClock.advanceTimeBy(300); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
        shot("feedback_recording")
        compose.onNodeWithText(ReportTopic.Screen.title).assertIsNotEnabled()
        compose.onNodeWithContentDescription(ReportText.STOP).performSemanticsAction(click)
        assertTrue(com.wdtt.client.ui.home.ReportWindows.open.value is ReportSource.Recording)
    }

    @Test fun theReportOpensWithTheCommentOfTheList() {
        three()
        val one = ReportRecorder.saved.value.first()
        ReportRecorder.saveWords(context, one, "Панель пропала")
        sheet("light", ReportSource.Recording(one))
        compose.waitForIdle()
        compose.onNodeWithText("Панель пропала").assertIsDisplayed()
    }

    /** What cannot be prepared is not sent, and the app stays open. */
    @Test fun aReportThatFailsDoesNotCloseTheApp() {
        compose.setContent {
            ArdttTheme("light") { ReportSheet(ReportSource.Journal(ReportTopic.Connection), onDismiss = {}, load = { throw ExceptionInInitializerError(IllegalStateException("x")) }) }
        }
        compose.waitUntil(5000) { compose.onAllNodes(hasText(ReportText.NOT_READY)).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(ReportText.SEND).assertIsNotEnabled()
    }

    /** Sent from the list: the number is shown and the recording leaves the list. */
    @Test fun aSentRecordingLeavesTheList() {
        three()
        val gone = ReportRecorder.saved.value.first()
        sheet("light", ReportSource.Recording(gone), send = { ReportSender.Result.Sent(12) })
        compose.waitUntil(5000) { compose.onAllNodes(hasText(ReportText.SEND)).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        compose.onNodeWithText(ReportText.SEND).performClick()
        compose.waitUntil(5000) { compose.onAllNodes(hasText(ReportText.sent(12))).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(2, ReportRecorder.saved.value.size)
        assertTrue(gone !in ReportRecorder.saved.value)
        val line = com.wdtt.client.report.SentReports.list.value.single()
        assertEquals(12, line.number)
        assertEquals(gone.until - gone.since, line.length)
    }

    @Test fun noticeOpensCachedReplyOffline() {
        val reports = com.wdtt.client.report.SentReports
        val answers = com.wdtt.client.report.ReportAnswers
        val message = "Исправили сбой при открытии настроек. Проверьте экран после обновления."
        kotlinx.coroutines.runBlocking {
            reports.add(context, com.wdtt.client.report.SentReports.Entry(12, 1798530880000L,
                com.wdtt.client.report.SentReports.Kind.Journal, 0L, "Не открываются настройки"))
            val item = org.json.JSONObject().put("n", 12).put("state", "Fixed").put("url", "")
                .put("version", "1.6.2b №38").put("comment", message).put("new", true)
                .put("taken", 1798534480000L).put("done", 1798620880000L)
            java.io.File(context.filesDir, "reports_answers.txt").writeText(org.json.JSONArray().put(item).toString())
            answers.refresh(context, setOf(12)) { "[]" }
        }
        com.wdtt.client.MainActivity.pendingReport.value = 12
        compose.setContent {
            ArdttTheme("dark") { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { LogsSheet(onDismiss = {}) } }
        }
        waitFor(hasText(message, substring = true))
        settle()
        shot("reply")
        assertTrue(answers.fresh.value.isEmpty())
        compose.onNode(hasText(ReportText.ANSWER_OPEN)).assertDoesNotExist()
        press("Проблема осталась")
        assertEquals(ReportSource.Journal(ReportTopic.Other, 12), com.wdtt.client.ui.home.ReportWindows.open.value)
    }

    @Test fun answersDark() = answers("dark", "answers")

    @Test fun answersLight() = answers("light", "answers_light")

    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
    fun answersOnANarrowPhone() = answers("light", "answers_narrow")

    @Test fun answersInTheSimpleMode() = answers("dark", "answers_simple", simple = true)

    @Test fun answersInTheSimpleModeLight() = answers("light", "answers_simple_light", simple = true)

    /** The newest answer on top, the report with its way, the whole history. */
    private fun answers(theme: String, name: String, simple: Boolean = false) {
        val at = 1_798_530_880_000L
        fun card(title: String, more: String) = """{"title":"$title","user":{"login":"2kristalls36-hue"},"html_url":"https://github.com/2kristalls36-hue/qWDTT-Client/issues/9",$more}"""
        kotlinx.coroutines.runBlocking {
            com.wdtt.client.report.SentReports.run {
                val recording = com.wdtt.client.report.SentReports.Kind.Recording
                add(context, com.wdtt.client.report.SentReports.Entry(6, at - 260_000_000, com.wdtt.client.report.SentReports.Kind.Journal, 0, ""))
                add(context, com.wdtt.client.report.SentReports.Entry(7, at - 170_000_000, recording, 48_000, "Панель вкладок не отвечает после поворота экрана"))
                add(context, com.wdtt.client.report.SentReports.Entry(8, at - 80_000_000, recording, 135_000, "Подключение пропадает в метро"))
                add(context, com.wdtt.client.report.SentReports.Entry(9, at, com.wdtt.client.report.SentReports.Kind.Journal, 0, ""))
            }
            com.wdtt.client.report.ReportAnswers.refresh(context, setOf(6, 7, 8, 9)) {
                "[" + card("Отчёт №8: взят в работу", "\"state\":\"open\"") + "," +
                    card("Отчёт №7: панель вкладок", "\"state\":\"closed\",\"milestone\":{\"title\":\"1.6.2\"}") + "," +
                    card("Отчёт №6: вопрос", "\"state\":\"closed\"") + "]"
            }
        }
        compose.setContent {
            ArdttTheme(theme) { androidx.compose.runtime.CompositionLocalProvider(LocalSimpleMode provides simple) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { LogsSheet(onDismiss = {}) } } }
        }
        waitFor(hasText(ReportText.FRESH))
        settle()
        shot(name)
        // The newest answer is on top; seen, it gives way to the next one.
        named("${ReportText.FRESH}. Отчёт №8").performSemanticsAction(click)
        settle()
        compose.onNodeWithText("Отчёт взят в работу.").assertIsDisplayed()
        back()
        assertEquals(setOf(6, 7), com.wdtt.client.report.ReportAnswers.fresh.value)
        named("${ReportText.FRESH}. Отчёт №7").performSemanticsAction(click)
        settle()
        shot("${name}_card")
        compose.onNodeWithText("Панель вкладок.\nИсправлено в версии 1.6.2.").assertIsDisplayed()
        press(ReportText.ANSWER_OPEN)
        val app = org.robolectric.Shadows.shadowOf(ApplicationProvider.getApplicationContext<android.app.Application>())
        assertEquals("https://github.com/2kristalls36-hue/qWDTT-Client/issues/9", app.nextStartedActivity?.dataString)
        back()
        // The list shows a status but not the reply. Only opening the report marks it read.
        named(ReportText.HISTORY_OPEN).performSemanticsAction(click)
        settle()
        shot("${name}_all")
        assertEquals(setOf(6), com.wdtt.client.report.ReportAnswers.fresh.value)
        named("Отчёт №6").performScrollTo().assert(androidx.compose.ui.test.hasStateDescription("Журнал, рассмотрен"))
        named("Отчёт №6").performSemanticsAction(click)
        settle()
        press("Проблема осталась")
        assertEquals(ReportSource.Journal(ReportTopic.Other, 6), com.wdtt.client.ui.home.ReportWindows.open.value)
    }

    @Test fun historyDark() = history("dark", "history")

    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
    fun historyOnANarrowPhone() = history("light", "history_narrow")

    private fun history(theme: String, name: String) {
        val at = 1_798_130_880_000L
        kotlinx.coroutines.runBlocking {
            com.wdtt.client.report.SentReports.run {
                add(context, com.wdtt.client.report.SentReports.Entry(2, at, com.wdtt.client.report.SentReports.Kind.Recording, 9_000, "Панель вкладок не отвечает после поворота экрана"))
                add(context, com.wdtt.client.report.SentReports.Entry(3, at + 8_700_000, com.wdtt.client.report.SentReports.Kind.Journal, 0, ""))
            }
        }
        three()
        journal(theme)
        settle()
        named(ReportText.HISTORY_OPEN).performSemanticsAction(click)
        settle()
        shot(name)
        named(ReportText.HISTORY_TITLE).performSemanticsAction(click)
        settle()
        compose.onNodeWithText(ReportText.HISTORY_BODY).assertIsDisplayed()
        compose.onNodeWithText(ReportText.HISTORY_CLEAR).performClick()
        compose.waitUntil(5000) { com.wdtt.client.report.SentReports.list.value.isEmpty() }
    }

    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
    fun recordsOnANarrowPhone() = recordsLight("records_narrow")

    @Test fun recordsOnALightTheme() = recordsLight("records_light")

    private fun recordsLight(name: String) {
        three()
        journal("light")
        settle()
        shot(name)
    }

    @Test fun previewLight() { sheet("light"); compose.waitForIdle(); shot("sheet_light")
        named(ReportText.FULL_TEXT).performClick()
        compose.waitForIdle()
        shot("full_text")
        compose.onNodeWithText("Способ подключения", substring = true).assertIsDisplayed()
        named(ReportText.BACK).performClick()
        compose.onNodeWithText(ReportText.SEND).assertIsDisplayed()
    }

    @Test fun notSentStaysOnTheDevice() {
        sheet("dark")
        compose.onNodeWithText(ReportText.SEND).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(ReportText.NO_CONNECTION + ReportText.KEPT).assertIsDisplayed()
        assertEquals(listOf(Haptic.Reject), felt)
        shot("no_connection")
    }

    @Test fun sentTellsTheNumber() {
        var text = ""
        sheet("dark", send = { text = it; ReportSender.Result.Sent(12) })
        compose.onNodeWithText(ReportText.SEND).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Отчёт №12 отправлен").assertIsDisplayed()
        assertEquals(listOf(Haptic.Confirm), felt)
        // What was shown is what went.
        assertEquals((listOf("Что произошло: —") + report().lines).joinToString("\n"), text)
        shot("sent")
    }

    @Test fun refusedReportHasOneFailureSignal() {
        sheet("dark", send = { ReportSender.Result.Refused })
        compose.onNodeWithText(ReportText.SEND).performClick()
        compose.waitForIdle()
        assertEquals(listOf(Haptic.Reject), felt)
    }

    @Test fun tapsAreRecordedAndTheIslandEndsTheRecording() {
        ReportRecorder.start(context)
        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme("dark") { AppRoot(SettingsStore(context)) } }
        compose.mainClock.advanceTimeBy(1500)
        shot("mark_home")
        compose.onNode((hasText("Настройки") or hasContentDescription("Настройки")) and hasClickAction()).performTouchInput { click() }
        compose.mainClock.advanceTimeBy(2500)
        shot("mark_settings")
        ReportRecorder.flush()
        compose.onNodeWithContentDescription(ReportText.STOP).performTouchInput { click() }
        compose.mainClock.advanceTimeBy(500)
        val lines = ReportRecorder.read(context, ReportRecorder.saved.value.single()).joinToString("\n")
        assertEquals(ReportRecorder.State.Idle, ReportRecorder.state.value)
        assertTrue(lines, "Экран «Главная»" in lines && "Нажатие: «Настройки»" in lines && "Экран «Настройки»" in lines)
    }

    /** The camera in the middle of the top edge and at its side: the words are never behind it. */
    @Test fun theIslandGrowsFromTheCamera() {
        com.wdtt.client.ui.home.cutoutOverride = android.graphics.Rect(368, 22, 432, 86)
        com.wdtt.client.ui.components.layout.screenShapeOverride = com.wdtt.client.ui.components.layout.ScreenShape(44.dp, true)
        try {
            ReportRecorder.start(context)
            compose.mainClock.autoAdvance = false
            compose.setContent { ArdttTheme("light") { AppRoot(SettingsStore(context)) } }
            compose.mainClock.advanceTimeBy(1500)
            shot("island_camera")
            compose.onNode((hasText("Профили") or hasContentDescription("Профили")) and hasClickAction()).performTouchInput { click() }
            compose.mainClock.advanceTimeBy(2500)
            shot("island_profiles")
            val island = compose.onNodeWithContentDescription(ReportText.STOP).fetchSemanticsNode().boundsInRoot
            assertTrue("$island", island.top >= 86f && island.height >= 96f)
        } finally { com.wdtt.client.ui.components.layout.screenShapeOverride = null }
    }

    /** The red line is the topmost thing on the screen, over a sheet and a dialog too. */
    @Test fun theEdgeIsOverEveryWindow() {
        three()
        ReportRecorder.start(context)
        journal()
        compose.waitForIdle()
        shot("edge_sheet")
        edgeIsRed("edge_sheet")
    }

    @Test fun theEdgeIsOverADialog() {
        ReportRecorder.start(context)
        compose.setContent {
            ArdttTheme("light") {
                com.wdtt.client.ui.components.surface.ArdttDialog(title = ReportText.REMOVE, onDismissRequest = {}) { androidx.compose.material3.Text(ReportText.REMOVE_BODY) }
            }
        }
        settle()
        shot("edge_dialog")
        edgeIsRed("edge_dialog")
    }

    private fun edgeIsRed(name: String) {
        val p = android.graphics.BitmapFactory.decodeFile("build/outputs/roborazzi/report_$name.png")
        for ((x, y) in listOf(1 to p.height / 4, 1 to p.height * 9 / 10, p.width - 2 to p.height * 9 / 10, p.width / 2 to p.height - 2, p.width / 2 to 1)) {
            val c = p.getPixel(x, y)
            assertTrue("$name $x,$y ${Integer.toHexString(c)}", android.graphics.Color.red(c) > 240 && android.graphics.Color.green(c) in 50..95)
        }
    }

    @Test fun whereTheIslandHangs() {
        fun place(vararg cut: android.graphics.Rect) = com.wdtt.client.ui.home.IslandPlace.of(1080, 100f, 6f, cut.toList())
        val middle = android.graphics.Rect(500, 30, 580, 110)
        assertEquals(com.wdtt.client.ui.home.IslandPlace(540f, 116f, middle), place(middle))
        // A strip from the edge, not the lens (OnePlus): the words go under it, without a black strip.
        assertEquals(com.wdtt.client.ui.home.IslandPlace(540f, 116f, null), place(android.graphics.Rect(500, 0, 580, 110)))
        // In a corner: the island keeps to the middle, below the bar.
        assertEquals(com.wdtt.client.ui.home.IslandPlace(540f, 106f, null), place(android.graphics.Rect(40, 30, 120, 110)))
        assertEquals(com.wdtt.client.ui.home.IslandPlace(540f, 106f, null), place())
    }

    /** The crash of this very build is not put down to the one before. */
    @Test fun whenTheCrashWas() {
        val now = CrashLog.version("1.6.1b", 200)
        assertEquals("Сбой произошёл 3 января в 9:05.", CrashLog.told("2027-01-03 09:05:00\n$now\n\nboom", now))
        assertEquals("Сбой произошёл 3 января в 9:05, до обновления приложения.", CrashLog.told("2027-01-03 09:05:00\n${CrashLog.version("1.6.1b", 199)}\n", now))
        assertEquals(null, CrashLog.told("boom", now))
    }

    @Test fun theLastCrashIsOffered() {
        java.io.File(context.filesDir, "last_crash.txt").writeText("2026-12-28 21:24:13\nВерсия: 1.6.1b\n\njava.lang.IllegalStateException: boom")
        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme("dark") { AppRoot(SettingsStore(context)) } }
        // The window comes up on a clock of its own: some frames after the app's first ones.
        repeat(6) { compose.mainClock.advanceTimeBy(500); org.robolectric.shadows.ShadowLooper.idleMainLooper() }
        shot("crash")
        compose.onNodeWithText(ReportText.CRASH).assertIsDisplayed()
        compose.onNodeWithText("Сбой произошёл 28 декабря в 21:24, до обновления приложения.\n" + ReportText.CRASH_BODY).assertIsDisplayed()
        compose.onNodeWithText(ReportText.CRASH_NO).performClick()
        compose.mainClock.advanceTimeBy(1000)
        assertEquals(null, CrashLog.read(context))
    }
}

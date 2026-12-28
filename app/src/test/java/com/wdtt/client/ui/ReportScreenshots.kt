package com.wdtt.client.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.isEnabled
import androidx.compose.ui.test.performScrollTo
import com.wdtt.client.report.RecordingAgreement
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.hasClickAction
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
import com.wdtt.client.ui.theme.ArdttTheme
import org.junit.After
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
    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before fun on() {
        ReportSender.available = true
        // The settings outlive a test.
        kotlinx.coroutines.runBlocking { com.wdtt.client.lite.LiteSettings(context).run { saveReportConsent(false); saveRecordingGuideHidden(false) } }
    }
    @After fun off() { ReportSender.available = false; com.wdtt.client.ui.home.ReportWindows.run { open.value = null; crash.value = false }; com.wdtt.client.ui.home.cutoutOverride = null; ReportRecorder.clear(context); CrashLog.clear(context); RawLog.clear(); kotlinx.coroutines.runBlocking { com.wdtt.client.report.SentReports.clear(context) } }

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
                ReportSheet(source, onDismiss = {}, load = { report() }, send = send)
            }
        }
    }

    private fun journal(theme: String = "dark") = compose.setContent {
        ArdttTheme(theme) { Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { LogsSheet(onDismiss = {}) } }
    }

    private fun agree() = kotlinx.coroutines.runBlocking { com.wdtt.client.lite.LiteSettings(context).saveReportConsent() }

    @Test fun oneEntryWithTwoTabsAndTheConsentFirst() {
        RawLog.add("[СЕТЬ] dial udp 203.0.113.1:56000: i/o timeout")
        journal()
        compose.waitForIdle()
        shot("journal")
        compose.onNodeWithText(ReportText.TAB_RECORDS).performClick()
        compose.waitUntil(5000) { compose.onAllNodes(hasText(ReportText.START) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        shot("records_empty")
        compose.onNodeWithText(ReportText.START).performClick()
        settle()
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
        compose.onAllNodes(hasText(ReportText.START)).let { all -> all[all.fetchSemanticsNodes().size - 1] }
            .performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        compose.waitUntil(5000) { ReportRecorder.state.value is ReportRecorder.State.On }
    }

    /** Seen once with the mark on: the next recording starts at once; from its row it can be seen again. */
    @Test fun theGuideIsNotShownAgain() {
        agree()
        kotlinx.coroutines.runBlocking { com.wdtt.client.lite.LiteSettings(context).saveRecordingGuideHidden(true) }
        journal("light")
        compose.onNodeWithText(ReportText.TAB_RECORDS).performClick()
        compose.waitUntil(5000) { compose.onAllNodes(hasText(ReportText.START) and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText(com.wdtt.client.ui.home.GuideText.TITLE).assertIsDisplayed()
        compose.onNodeWithText(ReportText.START).performClick()
        compose.waitUntil(5000) { ReportRecorder.state.value is ReportRecorder.State.On }
        compose.onNodeWithText(com.wdtt.client.ui.home.GuideText.NEVER).assertDoesNotExist()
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

    @Test fun recordingsAreAListToOpenAndDelete() {
        three()
        journal()
        compose.onNodeWithText(ReportText.TAB_RECORDS, substring = true).performClick()
        compose.waitUntil(5000) { compose.onAllNodes(hasText(ReportText.START)).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        shot("records")
        val newest = ReportRecorder.saved.value.first()
        compose.onNodeWithContentDescription(ReportText.REMOVE + " " + ReportText.day(newest.since)).performClick()
        compose.waitForIdle()
        // Not sent: asked first.
        assertEquals(3, ReportRecorder.saved.value.size)
        settle()
        // The pictures put the older window on top; on a device the one added last is over the others.
        fun has(v: android.view.View, text: String): Boolean = (v as? androidx.compose.ui.node.RootForTest)?.semanticsOwner
            ?.let { o -> fun walk(n: androidx.compose.ui.semantics.SemanticsNode): Boolean =
                n.config.getOrNull(androidx.compose.ui.semantics.SemanticsProperties.Text).orEmpty().any { it.text == text } || n.children.any(::walk)
                walk(o.unmergedRootSemanticsNode) } == true ||
            (v as? android.view.ViewGroup)?.let { g -> (0 until g.childCount).any { has(g.getChildAt(it), text) } } == true
        val windows = android.view.inspector.WindowInspector.getGlobalWindowViews()
        assertEquals(windows.size - 1, windows.indexOfFirst { has(it, ReportText.REMOVE_BODY) })
        assertTrue(windows.indexOfFirst { has(it, ReportText.ENTRY) } < windows.size - 1)
        shot("remove")
        compose.onNodeWithText(ReportText.DELETE).performClick()
        compose.waitForIdle()
        assertEquals(2, ReportRecorder.saved.value.size)
        compose.onNodeWithContentDescription("${ReportText.SEND} ${ReportText.day(ReportRecorder.saved.value.first().since)}").performClick()
        assertEquals(ReportSource.Recording(ReportRecorder.saved.value.first()), com.wdtt.client.ui.home.ReportWindows.open.value)
    }

    /** Pressed, written and seen in the same place; the report takes it from there. */
    @Test fun aCommentIsWrittenInTheList() {
        three()
        journal()
        val top = { compose.onNodeWithText(ReportText.ENTRY).fetchSemanticsNode().positionInRoot.y }
        compose.waitForIdle()
        val journalTop = top()
        compose.onNodeWithText(ReportText.TAB_RECORDS, substring = true).performClick()
        compose.waitUntil(5000) { compose.onAllNodes(hasText(ReportText.START)).fetchSemanticsNodes().isNotEmpty() }
        settle()
        assertEquals("one height for both tabs", journalTop, top(), 1f)
        val one = ReportRecorder.saved.value.first()
        val field = "${ReportText.COMMENT_TITLE} ${ReportText.day(one.since)}"
        compose.onNodeWithContentDescription(field).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        settle()
        compose.onNode(androidx.compose.ui.test.hasSetTextAction()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.SetText) { it(androidx.compose.ui.text.AnnotatedString("После поворота экрана панель вкладок не отвечает")) }
        settle()
        compose.onNodeWithText(ReportText.SAVE).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        settle()
        assertEquals("После поворота экрана панель вкладок не отвечает", ReportRecorder.words.value[one])
        shot("records_comment")
    }

    /** Alone: the pictures put the older window over the newer one. */
    @Test @Config(sdk = [35], qualifiers = "w320dp-h640dp-xhdpi")
    fun theWindowOfTheComment() {
        var saved: String? = null
        compose.setContent {
            ArdttTheme("light") { com.wdtt.client.ui.home.CommentDialog("После поворота экрана панель вкладок не отвечает", onSave = { saved = it }, onCancel = {}) }
        }
        settle()
        shot("comment_dialog")
        compose.onNodeWithText(ReportText.SAVE).performClick()
        assertEquals("После поворота экрана панель вкладок не отвечает", saved)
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
            ArdttTheme("light") { ReportSheet(ReportSource.Journal, onDismiss = {}, load = { throw ExceptionInInitializerError(IllegalStateException("x")) }) }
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
        journal(theme)
        compose.onNodeWithText(ReportText.TAB_RECORDS, substring = true).performClick()
        compose.waitUntil(5000) { compose.onAllNodes(hasText("Отчёт №3", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        shot(name)
        compose.onNodeWithContentDescription(ReportText.HISTORY_TITLE).performScrollTo().performClick()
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
        compose.onNodeWithText(ReportText.TAB_RECORDS, substring = true).performClick()
        compose.waitUntil(5000) { compose.onAllNodes(hasText(ReportText.START)).fetchSemanticsNodes().isNotEmpty() }
        compose.waitForIdle()
        shot(name)
    }

    @Test fun previewLight() { sheet("light"); compose.waitForIdle(); shot("sheet_light")
        compose.onNodeWithText(ReportText.FULL_TEXT).performClick()
        compose.waitForIdle()
        shot("full_text")
        compose.onNodeWithText("Способ подключения", substring = true).assertIsDisplayed()
        compose.onNodeWithText(ReportText.BACK).performClick()
        compose.onNodeWithText(ReportText.SEND).assertIsDisplayed()
    }

    @Test fun notSentStaysOnTheDevice() {
        sheet("dark")
        compose.onNodeWithText(ReportText.SEND).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(ReportText.NO_CONNECTION + ReportText.KEPT).assertIsDisplayed()
        shot("no_connection")
    }

    @Test fun sentTellsTheNumber() {
        var text = ""
        sheet("dark", send = { text = it; ReportSender.Result.Sent(12) })
        compose.onNodeWithText(ReportText.SEND).performClick()
        compose.waitForIdle()
        compose.onNodeWithText("Отчёт №12 отправлен").assertIsDisplayed()
        // What was shown is what went.
        assertEquals((listOf("Что произошло: —") + report().lines).joinToString("\n"), text)
        shot("sent")
    }

    @Test fun tapsAreRecordedAndTheIslandEndsTheRecording() {
        ReportRecorder.start(context)
        compose.mainClock.autoAdvance = false
        compose.setContent { ArdttTheme("dark") { AppRoot(SettingsStore(context)) } }
        compose.mainClock.advanceTimeBy(1500)
        shot("mark_home")
        compose.onNode(hasText("Настройки") and hasClickAction()).performTouchInput { click() }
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
            compose.onNode(hasText("Профили") and hasClickAction()).performTouchInput { click() }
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

package com.wdtt.client.report

import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpServer
import com.wdtt.client.lite.CrashLog
import com.wdtt.client.lite.RawLog
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.net.InetSocketAddress
import java.net.Proxy

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ReportFlowTest {
    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Before @After fun clean() { ReportRecorder.clear(context); CrashLog.clear(context); RawLog.clear() }

    @Test fun aRecordingHoldsWhatWasBeforeAndDuringIt() {
        RawLog.add("до записи")
        ReportRecorder.event("вне записи")
        ReportRecorder.start(context)
        RawLog.add("[СЕТЬ] во время")
        ReportRecorder.event("Нажатие: «Подключить»")
        val done = ReportRecorder.stop(context)!!
        RawLog.add("после")
        val lines = ReportRecorder.read(context, done).joinToString("\n")
        assertTrue(lines, lines.startsWith("до записи\n"))
        assertTrue("[СЕТЬ] во время" in lines && "Нажатие: «Подключить»" in lines)
        assertTrue("после" !in lines && "вне записи" !in lines)
        assertEquals(listOf(done), ReportRecorder.saved.value)
    }

    @Test fun aRecordingOutlivesTheProcess() {
        val now = System.currentTimeMillis()
        ReportRecorder.start(context, now)
        ReportRecorder.flush()
        ReportRecorder.load(context, now + 1000)
        assertEquals(ReportRecorder.State.On(now), ReportRecorder.state.value)
        // Run out while the app was closed.
        ReportRecorder.load(context, now + ReportRecorder.LIMIT_MS)
        assertEquals(ReportRecorder.State.Idle, ReportRecorder.state.value)
        assertEquals(ReportRecorder.Saved(now, now + ReportRecorder.LIMIT_MS), ReportRecorder.saved.value.single())
        assertTrue(ReportRecorder.read(context, ReportRecorder.saved.value.single()).any { "запущено заново" in it })
    }

    @Test fun recordingsWaitInAListAndNothingIsDeletedByItself() {
        val now = 1_800_000_000_000L
        repeat(ReportRecorder.MAX_SAVED) { i ->
            RawLog.clear(); RawLog.add("запись $i")
            assertTrue(ReportRecorder.start(context, now + i * 60_000L))
            ReportRecorder.stop(context, now + i * 60_000L + 5000)
        }
        assertEquals(ReportRecorder.MAX_SAVED, ReportRecorder.saved.value.size)
        assertTrue(!ReportRecorder.start(context, now + 9_000_000))
        val (newest, next) = ReportRecorder.saved.value
        assertTrue(ReportRecorder.read(context, newest).any { "запись 9" in it })
        ReportRecorder.delete(context, newest)
        assertEquals(emptyList<String>(), ReportRecorder.read(context, newest))
        ReportRecorder.delete(context, next)
        // The list is the files: the same after the app has been closed.
        ReportRecorder.load(context)
        assertEquals(ReportRecorder.MAX_SAVED - 2, ReportRecorder.saved.value.size)
        assertTrue(ReportRecorder.start(context, now + 9_000_000))
    }

    @Test fun theCommentIsKeptWithItsRecording() {
        ReportRecorder.start(context, 1_800_000_000_000L)
        val one = ReportRecorder.stop(context, 1_800_000_009_000L)!!
        ReportRecorder.saveWords(context, one, "Панель пропала\nпосле поворота")
        ReportRecorder.flush()
        // After the app has been closed.
        ReportRecorder.load(context)
        assertEquals(mapOf(one to "Панель пропала\nпосле поворота"), ReportRecorder.words.value)
        assertEquals(listOf(one), ReportRecorder.saved.value)
        ReportRecorder.delete(context, one)
        assertEquals(emptyMap<ReportRecorder.Saved, String>(), ReportRecorder.words.value)
        // Not brought back by a late word.
        ReportRecorder.saveWords(context, one, "поздно")
        ReportRecorder.flush()
        assertEquals(0, java.io.File(context.filesDir, "reports").list().orEmpty().size)
    }

    @Test fun aHungInterfaceIsToldWithWhatItIsBusyWith() {
        val told = java.util.concurrent.LinkedBlockingQueue<String>()
        val watch = HangWatch(limitMs = 100, stepMs = 20) { told.add(it) }
        // Robolectric's main looper is this thread: while it waits here, the interface does not answer.
        watch.start()
        val hung = told.poll(5, java.util.concurrent.TimeUnit.SECONDS)!!
        assertTrue(hung, "Интерфейс не отвечает" in hung && "aHungInterface" in hung)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertTrue("снова отвечает" in told.poll(5, java.util.concurrent.TimeUnit.SECONDS)!!)
        watch.stop()
    }

    @Test fun theSystemIslandIsAskedForOnlyOutsideTheApp() {
        fun asked(n: android.app.Notification) = n.extras.getBoolean("android.requestPromotedOngoing")
        val now = System.currentTimeMillis()
        assertTrue(asked(RecordingNotice.build(context, now, island = true)))
        assertTrue(!asked(RecordingNotice.build(context, now, island = false)))
        val n = RecordingNotice.build(context, now, island = true)
        assertTrue(n.flags and android.app.Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals("Остановить", n.actions.single().title)
        ReportRecorder.start(context)
        RecordingStopReceiver().onReceive(context, android.content.Intent())
        assertEquals(1, ReportRecorder.saved.value.size)
        assertTrue(com.wdtt.client.ui.home.ReportWindows.open.value is com.wdtt.client.ui.home.ReportSource.Recording)
        com.wdtt.client.ui.home.ReportWindows.open.value = null
    }

    @Test fun theReportOfACrashHoldsItsTraceAndTheJournalBefore() = runBlocking {
        java.io.File(context.filesDir, "last_crash.txt").writeText("java.lang.IllegalStateException: boom 203.0.113.9")
        java.io.File(context.filesDir, "last_crash_journal.txt").writeText("строка перед сбоем")
        val text = ReportBuilder.build(context, com.wdtt.client.ui.home.ReportSource.Crash).text("")
        assertTrue(text, "=== Сбой\njava.lang.IllegalStateException: boom ‹адрес 1›" in text)
        assertTrue("строка перед сбоем" in text && "=== Настройки" in text)
    }

    @Test fun theHistoryOutlivesTheAppAndABrokenLine() = runBlocking {
        SentReports.clear(context)
        val first = SentReports.Entry(2, 1000, SentReports.Kind.Recording, 9000, "две\nстроки «и кавычки»")
        SentReports.add(context, first)
        SentReports.add(context, SentReports.Entry(3, 2000, SentReports.Kind.Journal, 0, ""))
        val file = java.io.File(context.filesDir, "reports_sent.txt")
        file.writeText(file.readText() + "\nне разобрать")
        SentReports.load(context)
        assertEquals(listOf(3, 2), SentReports.list.value.map { it.number })
        assertEquals(first, SentReports.list.value.last())
        repeat(SentReports.MAX + 5) { SentReports.add(context, first.copy(number = 10 + it)) }
        assertEquals(SentReports.MAX, SentReports.list.value.size)
        SentReports.clear(context)
        SentReports.load(context)
        assertEquals(0, SentReports.list.value.size)
    }

    private fun card(title: String, state: String = "open", login: String = "2kristalls36-hue", more: String = "") =
        """{"title":"$title","state":"$state","user":{"login":"$login"},"html_url":"https://github.com/2kristalls36-hue/qWDTT-Client/issues/9"$more}"""

    @Test fun onlyTheCardsOfTheOwnerAnswerReports() {
        val done = ""","state_reason":"completed","milestone":{"title":"1.6.2"}"""
        val all = ReportAnswers.parse("[" + listOf(
            card("Отчёт №2: взят в работу"),
            card("Отчёт №3, №4: панель вкладок", "closed", more = done),
            card("Отчёт №5: вопрос", "closed", more = ""","state_reason":"not_planned","milestone":{"title":"1.6.2"}"""),
            card("Отчёт №6: без версии", "closed", more = ""","state_reason":"completed","milestone":null"""),
            card("Отчёт №7: исправлено", "closed", login = "stranger", more = done),
            card("Краш, как в отчёте №8: опять"),
            card("Отчёт №10: запрос", more = ""","pull_request":{}"""),
            card("Отчёт №11: чужая ссылка").replace("https://github.com/2kristalls36-hue", "https://example.com"),
            card("Отчёт №2: старая карточка", "closed", more = done),
        ).joinToString(",") + "]")
        assertEquals(setOf(2, 3, 4, 5, 6), all.keys)
        assertEquals(ReportAnswers.State.Working, all[2]!!.state)
        assertEquals("1.6.2", all[3]!!.version)
        assertEquals(all[3], all[4])
        assertEquals(ReportAnswers.State.Reviewed, all[5]!!.state)
        assertEquals(ReportAnswers.State.Reviewed, all[6]!!.state)
    }

    @Test fun onlyStatusCommentsFromTheBotOnThatReportAreAccepted() {
        fun comment(id: Long, n: Int, version: String) = org.json.JSONObject()
            .put("user", org.json.JSONObject().put("login", "github-actions[bot]").put("id", id))
            .put("issue_url", "https://api.github.com/repos/${ReportSender.REPO}/issues/8")
            .put("created_at", "2026-12-30T10:00:00Z").put("updated_at", "2026-12-31T10:00:00Z")
            .put("body", "qwdtt-status-v1\n" + org.json.JSONObject().put("number", n).put("state", "fixed")
                .put("comment", "Проверено.").put("version", version))
        val data = org.json.JSONArray().put(comment(111L, 8, "9.9.9")).put(comment(41898282L, 9, "9.9.9"))
            .put(comment(41898282L, 8, "")).put(comment(41898282L, 8, "1.6.2b №37"))
        val answers = ReportFeed.statuses(data.toString())
        assertEquals(setOf(8), answers.keys)
        val a = answers.getValue(8)
        assertEquals("1.6.2b №37", a.version)
        assertEquals("Проверено.", a.comment)
        assertEquals("", a.url)
        assertTrue(a.done > a.taken && a.taken > 0)
        assertTrue(a.news != a.copy(comment = "Новый ответ.").news)
    }

    @Test fun noticeOpensOnlyItsReportWithoutExposingTheReply() {
        shadowOf(context as android.app.Application).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        val nm = context.getSystemService(android.app.NotificationManager::class.java)
        shadowOf(nm).setNotificationsEnabled(true)
        val a = ReportAnswers.Answer(ReportAnswers.State.Working, "", "", comment = "Не показывать")
        ReportNoticeWorker.show(context, mapOf(8 to a))
        ReportNoticeWorker.show(context, mapOf(8 to a.copy(state = ReportAnswers.State.Fixed, version = "1.6.2")))
        val shown = shadowOf(nm).allNotifications.single()
        assertEquals("Отчёт №8 · Исправлено в версии 1.6.2", shown.extras.getCharSequence(android.app.Notification.EXTRA_TITLE))
        assertTrue("Не показывать" !in shown.extras.getCharSequence(android.app.Notification.EXTRA_TEXT).toString())
        val tap = shadowOf(shown.contentIntent).savedIntent
        assertEquals(com.wdtt.client.MainActivity.ACTION_OPEN_REPORT, tap.action)
        assertEquals(8, tap.getIntExtra("number", 0))
        ReportNoticeWorker.cancel(context, 8)
        assertTrue(shadowOf(nm).allNotifications.isEmpty())
    }

    @Test fun ownerCommentsAreDisplayedAsText() {
        val url = "https://api.github.com/repos/2kristalls36-hue/qWDTT-Client/issues/2"
        val feed = """[{"issue_url":"$url","user":{"login":"stranger"},"body":"Спам"},
            {"issue_url":"$url","user":{"login":"2kristalls36-hue"},"body":"Исправлено в [1.6.1](https://example.com).\n---\nПодпись"}]"""
        assertEquals(listOf("Исправлено в 1.6.1."), ReportFeed.replies(feed).values.toList())
    }

    @Test fun followUpIsVisibleBeforeSendingAndKeptInHistory() = runBlocking {
        val source = com.wdtt.client.ui.home.ReportSource.Journal(com.wdtt.client.ui.home.ReportTopic.Other, 8)
        val report = ReportBuilder.build(context, source)
        assertTrue(report.lines.contains("Повторный отчёт к №8"))
        assertTrue(report.text("").contains("Повторный отчёт к №8"))
        SentReports.add(context, SentReports.Entry(10, 1000, SentReports.Kind.Journal, 0, "", 8))
        SentReports.load(context)
        assertEquals(8, SentReports.list.value.first().previous)
        SentReports.clear(context)
    }

    @Test fun answersAreKeptAndAskedForSeldom() = runBlocking {
        ReportAnswers.clear(context)
        var asked = 0
        val t = 1_800_000_000_000L
        val min = 60_000L
        suspend fun ask(at: Long, vararg n: Int, reply: () -> String) = ReportAnswers.refresh(context, n.toSet(), at) { asked++; reply() }
        val two = { "[" + card("Отчёт №2: взят в работу") + "," + card("Отчёт №30: чужой") + "]" }
        ask(t, reply = two)
        assertEquals("nothing sent, nothing asked", 0, asked)
        ask(t, 2, reply = two)
        assertEquals(setOf(2), ReportAnswers.of.value.keys)
        ask(t + 29 * min, 2, reply = two)
        assertEquals(1, asked)
        // A report sent since does not wait; a failure keeps what is known and is tried again sooner.
        ask(t + 29 * min, 2, 3) { throw java.io.IOException("offline") }
        assertEquals(2, asked)
        assertEquals(setOf(2), ReportAnswers.of.value.keys)
        ask(t + 33 * min, 2, 3, reply = two)
        assertEquals(2, asked)
        ask(t + 34 * min, 2, 3) { "[]" }
        assertEquals(3, asked)
        assertEquals("a card beyond the list stays", setOf(2), ReportAnswers.of.value.keys)
        // New until looked at, and new again when its state changes.
        assertEquals(setOf(2), ReportAnswers.fresh.value)
        ReportAnswers.seen(context, setOf(2))
        ask(t + 70 * min, 2, 3, reply = two)
        assertEquals(emptySet<Int>(), ReportAnswers.fresh.value)
        val dates = ""","created_at":"2026-12-28T20:17:01Z","closed_at":"2026-12-29T09:18:04Z","milestone":{"title":"1.6.2"}"""
        ask(t + 140 * min, 2, 3) { "[" + card("Отчёт №2: панель вкладок", "closed", more = dates) + "]" }
        assertEquals(setOf(2), ReportAnswers.fresh.value)
        val known = ReportAnswers.of.value[2]!!
        assertEquals("Панель вкладок", known.about)
        assertTrue(known.taken in 1 until known.done)
        // From the file, without asking.
        ask(t + 141 * min, 2, 3) { "[]" }
        assertEquals(known, ReportAnswers.of.value[2])
        assertEquals(setOf(2), ReportAnswers.fresh.value)
        ReportAnswers.clear(context)
        assertEquals(0, ReportAnswers.of.value.size)
    }

    @Test fun theSignalIsToldInSecondsBeforeTheReport() = runBlocking {
        com.wdtt.client.ui.home.SignalHistory.clear()
        com.wdtt.client.ui.home.SignalHistory.add(android.os.SystemClock.elapsedRealtime(), 3, -88)
        val text = ReportBuilder.build(context, com.wdtt.client.ui.home.ReportSource.Journal(com.wdtt.client.ui.home.ReportTopic.Connection)).text("")
        com.wdtt.client.ui.home.SignalHistory.clear()
        assertTrue("Вид проблемы: Нет подключения" in text)
        assertTrue(text, Regex("−[0-5] с: -88 дБм").containsMatchIn(text))
    }

    private fun answering(code: Int, answer: String, block: suspend (String, () -> Int) -> Unit) {
        var asked = 0
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { x ->
            asked++
            x.requestBody.readBytes()
            val bytes = answer.toByteArray()
            x.sendResponseHeaders(code, bytes.size.toLong())
            x.responseBody.use { it.write(bytes) }
        }
        server.start()
        try { runBlocking { block("http://127.0.0.1:${server.address.port}/issues") { asked } } } finally { server.stop(0) }
    }

    private val dead = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", 1))

    @Test fun theNumberComesBackAndTheReportGoesOnce() = answering(201, "{\"number\": 12}") { url, asked ->
        // The tunnel's proxy does not answer: the report goes by the next route.
        assertEquals(ReportSender.Result.Sent(12), ReportSender.send("текст", url, listOf(dead, Proxy.NO_PROXY, Proxy.NO_PROXY)))
        assertEquals(1, asked())
    }

    @Test fun refusalAndFailureAreToldApart() {
        answering(403, "{}") { url, _ -> assertEquals(ReportSender.Result.Refused, ReportSender.send("т", url, listOf(Proxy.NO_PROXY))) }
        answering(502, "") { url, asked ->
            assertEquals(ReportSender.Result.NoConnection, ReportSender.send("т", url, listOf(Proxy.NO_PROXY, Proxy.NO_PROXY)))
            assertEquals(1, asked())
        }
        runBlocking { assertEquals(ReportSender.Result.NoConnection, ReportSender.send("т", "http://127.0.0.1:1/", listOf(Proxy.NO_PROXY))) }
    }
}

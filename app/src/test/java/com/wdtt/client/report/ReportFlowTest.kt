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

    @Test fun theSignalIsToldInSecondsBeforeTheReport() = runBlocking {
        com.wdtt.client.ui.home.SignalHistory.clear()
        com.wdtt.client.ui.home.SignalHistory.add(android.os.SystemClock.elapsedRealtime(), 3, -88)
        val text = ReportBuilder.build(context, com.wdtt.client.ui.home.ReportSource.Journal).text("")
        com.wdtt.client.ui.home.SignalHistory.clear()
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

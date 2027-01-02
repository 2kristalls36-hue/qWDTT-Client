package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.lite.CrashLog
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.report.Report
import com.wdtt.client.report.ReportAnswers
import com.wdtt.client.report.ReportBuilder
import com.wdtt.client.report.ReportRecorder
import com.wdtt.client.report.ReportSender
import com.wdtt.client.report.SentReports
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.control.ArdttButtonVariant
import com.wdtt.client.ui.components.control.ArdttTextField
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.motion.hapticClick
import com.wdtt.client.ui.motion.Haptic
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal object ReportText {
    /** The button in the settings and the window behind it. */
    const val ENTRY = "Обратная связь"
    const val MORE = "Ещё"
    const val JOURNAL_TITLE = "Журнал подключения"
    /** Over the journal itself: three buttons stand beside it. */
    const val JOURNAL_SHORT = "Журнал"
    const val JOURNAL = "Отправить разработчику"

    const val TITLE = "Запись работы приложения"
    const val HINT = "Приложение записывает открытые экраны, нажатия и ошибки, пока проблема повторяется."
    val STEPS = listOf("Начните запись", "Повторите проблему", "Остановите запись и отправьте отчёт")
    const val NO_CRASH = "Сведений о сбое нет.\nПосле сбоя приложение предложит отправить отчёт при следующем запуске."
    const val AGREE = "Принимаю"
    const val REVOKE = "Отозвать согласие"
    const val START = "Начать запись"
    const val NO_RECORDING = "Описать без записи"
    const val STOP = "Остановить запись"
    const val ISLAND_STOP = "Остановить"
    const val RULES = "Соглашение"
    const val SCROLL = "Отметка доступна после прокрутки соглашения до конца."
    const val HISTORY = "История"
    const val HISTORY_ALL = "Все"
    const val HISTORY_OPEN = "Вся история"
    const val HISTORY_CLEAR = "Очистить"
    const val HISTORY_TITLE = "Очистить историю"
    const val HISTORY_BODY = "Приложение удалит список отправленных отчётов с этого устройства. На сами отчёты и на неотправленные записи это не влияет."
    const val BACK = "Назад"
    const val ON = "Идёт запись"
    const val ON_HINT = "Не более 30 минут"
    const val NONE = "Отчётов пока нет.\nЗдесь отображаются записи, отправленные отчёты и ответы разработчика."
    const val FULL = "Сохранено 10 записей.\nНовая запись доступна после отправки или удаления одной из них."
    const val REMOVE = "Удалить запись"
    const val REMOVE_BODY = "Запись не отправлена. Восстановить её после удаления нельзя."
    const val CANCEL = "Отмена"
    const val COMMENT = "Комментарий"

    const val SHEET = "Отчёт разработчику"
    const val WORDS = "Что произошло"
    const val CONTENTS = "Что будет отправлено"
    const val LOOK = "Посмотреть"
    const val DEVICE = "Устройство и приложение"
    const val DEVICE_BODY = "Модель, версии, настройки, сигнал сети и история подключения за 3 дня."
    const val CHECK = "Личные данные удалены.\nИзображение экрана в отчёт не входит."
    const val FULL_TEXT = "Полный текст отчёта"
    const val SEND = "Отправить"
    const val DELETE = "Удалить"
    const val CLOSE = "Закрыть"
    const val NO_CONNECTION = "Отчёт не отправлен: нет связи с сервером отчётов."
    const val NOT_READY = "Не удалось подготовить отчёт."
    const val REFUSED = "Отчёт не отправлен: приём отчётов недоступен."
    const val KEPT = "\nЗапись хранится на устройстве."
    const val NUMBER_HINT = "Ответ разработчика появится в разделе «Обратная связь»."
    fun sent(number: Int) = "Отчёт №$number отправлен"

    const val ANSWER = "Ответ разработчика"
    const val NO_ANSWER = "Ответа пока нет."
    const val FRESH = "Новый ответ"
    const val ANSWER_OPEN = "Открыть на GitHub"
    /** The state in words, with what the developer has called the problem. */
    fun told(a: ReportAnswers.Answer): String {
        val about = a.about.trim().trimEnd('.').ifEmpty { null }?.let { "$it.\n" }.orEmpty()
        val status = when (a.state) {
            ReportAnswers.State.Working -> "Отчёт взят в работу."
            ReportAnswers.State.Fixed -> "Исправлено в версии ${a.version}."
            ReportAnswers.State.Reviewed -> "Отчёт рассмотрен."
        }
        return about + status + if (a.comment.isBlank()) "" else "\n\n${a.comment}"
    }

    const val CRASH = "Приложение было закрыто из-за ошибки"
    const val CRASH_BODY = "Отчёт об ошибке можно отправить разработчику.\nПеред отправкой приложение покажет его полный текст."
    const val CRASH_NO = "Не отправлять"
    const val CRASH_OPEN = "Посмотреть отчёт"

    /** How long a finished recording is: «6 мин 45 с». */
    fun length(ms: Long): String = (ms.coerceAtLeast(0) / 1000).let { if (it < 60) "$it с" else "${it / 60} мин" + if (it % 60 > 0) " ${it % 60} с" else "" }
    fun clock(ms: Long): String = (ms.coerceAtLeast(0) / 1000).let { "%d:%02d".format(java.util.Locale.US, it / 60, it % 60) }
    private fun date(pattern: String, at: Long) = java.text.SimpleDateFormat(pattern, java.util.Locale.forLanguageTag("ru")).format(java.util.Date(at))
    /** For TalkBack: which recording a button is about. */
    fun day(at: Long): String = date("d MMMM, HH:mm", at)
    fun date(at: Long): String = date("d MMMM", at)
    /** In a line of the history: the time today, before that the day. */
    fun moment(at: Long, now: Long = System.currentTimeMillis()): String = if (date(at) == date(now)) date("HH:mm", at) else date(at)
    fun kind(e: SentReports.Entry): String = when (e.kind) {
        SentReports.Kind.Recording -> "Запись, ${length(e.length)}"
        SentReports.Kind.Journal -> "Журнал"
        SentReports.Kind.Crash -> "Сбой"
    }
}

/** What a report is made of. */
sealed interface ReportSource {
    /** The journal alone, without a recording: of what the user has chosen. */
    data class Journal(val topic: ReportTopic, val previous: Int? = null) : ReportSource
    data object Crash : ReportSource
    data class Recording(val saved: ReportRecorder.Saved) : ReportSource
}

/** The windows of the reports, open from the journal, the island of the recording and after a crash. */
internal object ReportWindows {
    val open = MutableStateFlow<ReportSource?>(null)
    /** The crash of the last run is being offered for sending. */
    val crash = MutableStateFlow(false)
}

/** One height for «Обратная связь» and the report over it (the owner's decision for its pages); on a tablet the window is not the whole screen. */
@Composable
internal fun reportSheetHeight(): androidx.compose.ui.unit.Dp = minOf(androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp * 0.92f, 820f).dp

/**
 * The agreement in a window of its own (as in ARDTT): the whole text, scrolled to its end, a tick
 * that it has been read and only then «Принимаю». Accepted already, it can be read again or taken back.
 */
@Composable
internal fun RecordingAgreementSheet(accepted: Boolean, onAccept: () -> Unit, onRevoke: () -> Unit, onDismiss: () -> Unit) {
    var read by rememberSaveable { mutableStateOf(false) }
    // The end of the text has been on screen once: scrolling back up takes nothing away.
    var seen by rememberSaveable { mutableStateOf(false) }
    val scroll = rememberScrollState()
    LaunchedEffect(scroll) {
        // Not measured yet, the scroll has no end.
        snapshotFlow { scroll.maxValue != Int.MAX_VALUE && scroll.viewportSize > 0 && scroll.value >= scroll.maxValue - 4 }.first { it }
        seen = true
    }
    ArdttBottomSheet(onDismissRequest = onDismiss, scrollable = false, maxHeightFraction = 0.94f, modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(com.wdtt.client.report.RecordingAgreement.TITLE, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
        Column(Modifier.weight(1f, fill = false).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            com.wdtt.client.report.RecordingAgreement.sections.forEach { part ->
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(part.title, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                    Text(part.body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (accepted) {
            ArdttButton(text = ReportText.CLOSE, onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            ArdttButton(text = ReportText.REVOKE, variant = ArdttButtonVariant.Outlined, onClick = onRevoke, modifier = Modifier.fillMaxWidth())
        } else {
            if (!seen) Muted(ReportText.SCROLL)
            com.wdtt.client.ui.components.control.ArdttCheckboxRow(
                label = com.wdtt.client.report.RecordingAgreement.READ, checked = read, enabled = seen, onCheckedChange = { read = it },
            )
            ArdttButton(text = ReportText.AGREE, enabled = seen && read, onClick = hapticClick(onAccept), modifier = Modifier.fillMaxWidth())
        }
    }
}

/**
 * A report before it goes anywhere: a summary, the whole text behind «Полный текст отчёта».
 * Closed without sending, a recording stays in the list.
 */
@Composable
internal fun ReportSheet(
    source: ReportSource,
    onDismiss: () -> Unit,
    load: suspend (android.content.Context) -> Report = { ReportBuilder.build(it, source) },
    send: suspend (String) -> ReportSender.Result = { ReportSender.send(it) },
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    val recording = (source as? ReportSource.Recording)?.saved
    // Written in the list already, or here: the same words.
    var words by rememberSaveable { mutableStateOf(recording?.let { ReportRecorder.words.value[it] }.orEmpty()) }
    var report by remember { mutableStateOf<Report?>(null) }
    var sending by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var number by rememberSaveable { mutableStateOf<Int?>(null) }
    LaunchedEffect(Unit) {
        // A report that cannot be cleaned is not shown and not sent, and must not close the app.
        if (number == null) try { report = load(context) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) {
            com.wdtt.client.lite.RawLog.add("[ОТЧЁТ] не подготовлен: ${generateSequence(e) { it.cause }.last()}")
            problem = ReportText.NOT_READY + if (source is ReportSource.Recording) ReportText.KEPT else ""
        }
    }
    var whole by rememberSaveable { mutableStateOf(false) }
    var removing by rememberSaveable { mutableStateOf(false) }
    val topic = when (source) { is ReportSource.Journal -> source.topic; ReportSource.Crash -> ReportTopic.Crash; is ReportSource.Recording -> null }

    ArdttBottomSheet(
        // While it is being sent the window stays: its number would be lost.
        onDismissRequest = { if (!sending) onDismiss() },
        onBack = { if (whole) { whole = false; true } else sending },
        scrollable = false, modifier = Modifier.padding(horizontal = 20.dp).height(reportSheetHeight()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        number?.let { n ->
            Column(
                Modifier.weight(1f).fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            ) {
                StateRing(ReportTone.Going, RingSign.Sent, 1, 88.dp)
                Text(ReportText.sent(n), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Text(ReportText.NUMBER_HINT, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            ArdttButton(text = ReportText.CLOSE, onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            return@ArdttBottomSheet
        }
        val ready = report
        if (whole) {
            PageHeader(ReportText.FULL_TEXT, onBack = { whole = false })
            val paper = if (com.wdtt.client.ui.LocalSimpleMode.current || com.wdtt.client.ui.theme.isDarkSurface()) JournalColors.Night else JournalColors.Day
            LazyColumn(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(paper.ground).padding(10.dp)) {
                if (ready == null) item { ReportLine("Подготовка отчёта…", paper) }
                else {
                    item { ReportLine(ready.comment(words), paper) }
                    items(ready.lines) { ReportLine(it, paper) }
                }
            }
            return@ArdttBottomSheet
        }
        val previous = (source as? ReportSource.Journal)?.previous
        PageHeader(previous?.let { "К отчёту №$it" } ?: topic?.title ?: ReportText.SHEET, onBack = { if (!sending) onDismiss() }) {
            // Away from «Отправить» (the owner's decision), and asked about.
            if (recording != null) RoundAction(androidx.compose.material.icons.Icons.Outlined.Delete, ReportText.REMOVE, enabled = !sending, onClick = hapticClick { removing = true })
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ArdttTextField(
                value = words, onValueChange = { words = it.take(Report.MAX_COMMENT); recording?.let { one -> ReportRecorder.saveWords(context, one, words) } },
                label = ReportText.COMMENT, placeholder = topic?.hint ?: ReportText.WORDS,
                singleLine = false, minLines = 4, maxLines = 6, enabled = !sending,
            )
            PartTitle(ReportText.CONTENTS)
            val (what, about) = remember(source) { contents(context, source) }
            Row(
                Modifier.plate().clickable(role = Role.Button, onClick = hapticClick { whole = true }).padding(horizontal = 14.dp, vertical = 12.dp).semantics { contentDescription = ReportText.FULL_TEXT },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Content(what, about, Modifier.weight(1f))
                Text(ReportText.LOOK, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = com.wdtt.client.ui.theme.mainColor())
            }
            Content(ReportText.DEVICE, ReportText.DEVICE_BODY, Modifier.plate().padding(horizontal = 14.dp, vertical = 12.dp))
            Muted(ReportText.CHECK)
        }
        problem?.let {
            Text(
                it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        ArdttButton(
            text = ReportText.SEND, enabled = ready != null, busy = sending, modifier = Modifier.fillMaxWidth(),
            onClick = {
                val text = ready?.text(words) ?: return@ArdttButton
                sending = true
                problem = null
                scope.launch {
                    val r = send(text)
                    when (r) {
                        is ReportSender.Result.Sent -> {
                            number = r.number
                            when (source) {
                                is ReportSource.Recording -> ReportRecorder.delete(context, source.saved)
                                ReportSource.Crash -> CrashLog.clear(context)
                                is ReportSource.Journal -> Unit
                            }
                            SentReports.add(
                                context,
                                SentReports.Entry(
                                    r.number, System.currentTimeMillis(),
                                    when (source) {
                                        is ReportSource.Recording -> SentReports.Kind.Recording
                                        ReportSource.Crash -> SentReports.Kind.Crash
                                        is ReportSource.Journal -> SentReports.Kind.Journal
                                    },
                                    recording?.let { it.until - it.since } ?: 0,
                                    // Without a comment the line of the history says what was chosen.
                                    words.trim().ifEmpty { (source as? ReportSource.Journal)?.topic?.takeIf { it != ReportTopic.Other }?.title.orEmpty() },
                                    previous,
                                ),
                            )
                        }
                        ReportSender.Result.NoConnection -> problem = ReportText.NO_CONNECTION + if (recording != null) ReportText.KEPT else ""
                        ReportSender.Result.Refused -> problem = ReportText.REFUSED + if (recording != null) ReportText.KEPT else ""
                    }
                    haptics.perform(if (r is ReportSender.Result.Sent) Haptic.Confirm else Haptic.Reject)
                    sending = false
                }
            },
        )
        if (source == ReportSource.Crash) ArdttButton(
            text = ReportText.CRASH_NO, variant = ArdttButtonVariant.Tonal, enabled = !sending, modifier = Modifier.fillMaxWidth(),
            onClick = { CrashLog.clear(context); onDismiss() },
        )
    }
    if (removing && recording != null) com.wdtt.client.ui.components.surface.ArdttDialog(
        title = ReportText.REMOVE,
        onDismissRequest = { removing = false },
        confirmAction = com.wdtt.client.ui.components.surface.ArdttDialogAction(ReportText.DELETE, onClick = { removing = false; ReportRecorder.delete(context, recording); onDismiss() }),
        dismissAction = com.wdtt.client.ui.components.surface.ArdttDialogAction(ReportText.CANCEL, onClick = { removing = false }),
    ) { Text(ReportText.REMOVE_BODY, style = MaterialTheme.typography.bodyMedium) }
}

@Composable
private fun Content(title: String, about: String, modifier: Modifier) = Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
    Text(title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
    Muted(about)
}

/** What the report is about, in two lines. */
private fun contents(context: android.content.Context, source: ReportSource): Pair<String, String> = when (source) {
    is ReportSource.Recording -> "Запись, ${ReportText.length(source.saved.until - source.saved.since)}" to ReportText.day(source.saved.since)
    ReportSource.Crash -> "Сведения о сбое" to (CrashLog.read(context)?.let { CrashLog.told(it) } ?: "Последний сбой приложения.")
    is ReportSource.Journal -> ReportText.JOURNAL_TITLE to com.wdtt.client.lite.RawLog.snapshot().let { all ->
        val errors = all.count(com.wdtt.client.lite.LogErrors::isError)
        if (all.isEmpty()) "Журнал пуст: подключение ещё не запускалось." else if (errors > 0) "Ошибок: $errors." else "Ошибок не обнаружено."
    }
}

@Composable
private fun ReportLine(text: String, colors: JournalColors) =
    Text(text, color = colors.text, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)

/** The windows and the island over all the tabs. [screen] is the name of the tab on screen. */
@Composable
internal fun ReportLayer(screen: String) {
    if (!ReportSender.available) return
    val context = LocalContext.current
    LaunchedEffect(screen) { ReportRecorder.screen(screen) }
    val state by ReportRecorder.state.collectAsStateWithLifecycle()
    (state as? ReportRecorder.State.On)?.let { on ->
        RecordingIsland(on.since) { ReportRecorder.stop(context)?.let { ReportWindows.open.value = ReportSource.Recording(it) } }
    }
    // The system's island only while the app is not on screen.
    androidx.lifecycle.compose.LifecycleStartEffect(Unit) {
        com.wdtt.client.report.RecordingNotice.visible(context, true)
        onStopOrDispose { com.wdtt.client.report.RecordingNotice.visible(context, false) }
    }
    // The crash of the last run: offered at each start of the app until it is sent or declined.
    var looked by rememberSaveable { mutableStateOf(false) }
    val crashed by ReportWindows.crash.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) {
        if (!looked) ReportWindows.crash.value = CrashLog.read(context) != null
        looked = true
    }
    if (crashed) {
        com.wdtt.client.ui.components.surface.ArdttDialog(
            title = ReportText.CRASH,
            onDismissRequest = { ReportWindows.crash.value = false },
            confirmAction = com.wdtt.client.ui.components.surface.ArdttDialogAction(ReportText.CRASH_OPEN, onClick = {
                ReportWindows.crash.value = false
                ReportWindows.open.value = ReportSource.Crash
            }),
            dismissAction = com.wdtt.client.ui.components.surface.ArdttDialogAction(ReportText.CRASH_NO, onClick = {
                ReportWindows.crash.value = false
                CrashLog.clear(context)
            }),
        ) {
            val told = remember { CrashLog.read(context)?.let { CrashLog.told(it) } }
            Text((told?.let { it + "\n" } ?: "") + ReportText.CRASH_BODY, style = MaterialTheme.typography.bodyMedium)
        }
    }
    val open by ReportWindows.open.collectAsStateWithLifecycle()
    open?.let { source -> androidx.compose.runtime.key(source) { ReportSheet(source, onDismiss = { ReportWindows.open.value = null }) } }
}

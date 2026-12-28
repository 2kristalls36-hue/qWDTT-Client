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
import com.wdtt.client.report.ReportBuilder
import com.wdtt.client.report.ReportRecorder
import com.wdtt.client.report.ReportSender
import com.wdtt.client.report.SentReports
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.control.ArdttButtonVariant
import com.wdtt.client.ui.components.control.ArdttTextField
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

internal object ReportText {
    /** The button in the settings and the window behind it. */
    const val ENTRY = "Журнал и запись"
    const val TAB_JOURNAL = "Журнал"
    const val TAB_RECORDS = "Запись"
    const val JOURNAL = "Отправить разработчику"
    const val JOURNAL_HINT = "В отчёт входит только журнал: он показывает проблемы с подключением.\nДля остальных проблем предназначена запись."

    const val TITLE = "Запись работы приложения"
    const val HINT = "Для любых проблем: сбои, зависания, неверная работа экранов и кнопок, подключение."
    const val AGREE = "Принимаю"
    const val REVOKE = "Отозвать согласие"
    const val START = "Начать запись"
    const val STOP = "Остановить запись"
    const val ISLAND_STOP = "Остановить"
    const val RULES = "Соглашение"
    const val SCROLL = "Отметка доступна после прокрутки соглашения до конца."
    const val HISTORY = "Отправленные отчёты"
    const val HISTORY_CLEAR = "Очистить"
    const val HISTORY_TITLE = "Очистить историю"
    const val HISTORY_BODY = "Приложение удалит список отправленных отчётов с этого устройства. На сами отчёты это не влияет."
    const val BACK = "Назад"
    const val ON = "Идёт запись"
    const val ON_HINT = "Приложением можно пользоваться как обычно. Запись завершится автоматически через 30 минут."
    const val NONE = "Сохранённых записей нет."
    const val FULL = "Сохранено 10 записей.\nНовая запись доступна после отправки или удаления одной из них."
    const val REMOVE = "Удалить запись"
    const val REMOVE_BODY = "Запись не отправлена. Восстановить её после удаления нельзя."
    const val CANCEL = "Отмена"
    const val COMMENT = "Комментарий"
    const val COMMENT_TITLE = "Комментарий к записи"
    const val COMMENT_BODY = "Комментарий хранится вместе с записью и входит в отчёт."
    const val SAVE = "Сохранить"

    const val SHEET = "Отчёт разработчику"
    const val WORDS = "Что произошло"
    const val NO_PICTURE = "Изображение экрана в отчёт не входит. Неверное отображение можно описать словами."
    const val CHECK = "Личные данные удалены."
    const val FULL_TEXT = "Полный текст отчёта"
    const val SEND = "Отправить"
    const val DELETE = "Удалить"
    const val CLOSE = "Закрыть"
    const val NO_CONNECTION = "Отчёт не отправлен: нет связи с сервером отчётов."
    const val NOT_READY = "Не удалось подготовить отчёт."
    const val REFUSED = "Отчёт не отправлен: приём отчётов недоступен."
    const val KEPT = "\nЗапись хранится на устройстве."
    const val NUMBER_HINT = "По этому номеру разработчик найдёт отчёт."
    fun sent(number: Int) = "Отчёт №$number отправлен"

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
    fun hour(at: Long): String = date("HH:mm", at)
    fun kind(e: SentReports.Entry): String = when (e.kind) {
        SentReports.Kind.Recording -> "Запись, ${length(e.length)}"
        SentReports.Kind.Journal -> "Журнал"
        SentReports.Kind.Crash -> "Сбой"
    }
}

/** What a report is made of. */
sealed interface ReportSource {
    /** The journal alone, without a recording. */
    data object Journal : ReportSource
    data object Crash : ReportSource
    data class Recording(val saved: ReportRecorder.Saved) : ReportSource
}

/** The windows of the reports, open from the journal, the island of the recording and after a crash. */
internal object ReportWindows {
    val open = MutableStateFlow<ReportSource?>(null)
    /** The crash of the last run is being offered for sending. */
    val crash = MutableStateFlow(false)
}

/**
 * The tab «Запись»: the recordings kept on the device and a new one. The first one asks for
 * the agreement ([RecordingAgreementSheet]).
 */
@Composable
internal fun ColumnScope.RecordsPane(onLeave: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lite = remember { LiteSettings(context) }
    val state by ReportRecorder.state.collectAsStateWithLifecycle()
    val saved by ReportRecorder.saved.collectAsStateWithLifecycle()
    val agreed by lite.reportConsent.collectAsState(null)
    val guideHidden by lite.recordingGuideHidden.collectAsState(null)
    /** «Как работает запись» is open: before a recording or just to be looked at. */
    var guide by rememberSaveable { mutableStateOf(false) }
    var guideStarts by rememberSaveable { mutableStateOf(false) }
    var rules by rememberSaveable { mutableStateOf(false) }
    var begin by rememberSaveable { mutableStateOf(false) }
    var removing by remember { mutableStateOf<ReportRecorder.Saved?>(null) }
    var commenting by remember { mutableStateOf<ReportRecorder.Saved?>(null) }
    val words by ReportRecorder.words.collectAsStateWithLifecycle()
    var clearing by rememberSaveable { mutableStateOf(false) }
    val sent by SentReports.list.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { SentReports.load(context) }
    val on = state as? ReportRecorder.State.On

    fun open(it: ReportRecorder.Saved) { onLeave(); ReportWindows.open.value = ReportSource.Recording(it) }
    // The window gives way: what is being recorded is behind it.
    fun record() { if (ReportRecorder.start(context)) onLeave() }
    fun start() { if (guideHidden == true) record() else { guideStarts = true; guide = true } }

    // All the height the buttons leave: the window is as tall as with the journal.
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Muted(if (on != null) ReportText.ON_HINT else ReportText.HINT)
        if (on != null) RunningRow(on.since)
        else RowPlate(Modifier.clickable(role = Role.Button) { guideStarts = false; guide = true }.padding(horizontal = 14.dp)) {
            Text(GuideText.TITLE, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
            androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        saved.forEach { SavedRow(it, words[it].orEmpty(), onComment = { commenting = it }, onOpen = { open(it) }, onRemove = { removing = it }) }
        if (saved.isEmpty() && on == null) Muted(ReportText.NONE)
        if (saved.size >= ReportRecorder.MAX_SAVED && on == null) Muted(ReportText.FULL)
        if (sent.isNotEmpty()) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    ReportText.HISTORY, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    modifier = Modifier.weight(1f).semantics { heading() },
                )
                Box(
                    Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button) { clearing = true }.heightIn(min = 48.dp).padding(horizontal = 10.dp)
                        .semantics { contentDescription = ReportText.HISTORY_TITLE },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        ReportText.HISTORY_CLEAR, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = com.wdtt.client.ui.theme.mainColor(), modifier = Modifier.clearAndSetSemantics {},
                    )
                }
            }
            sent.forEach { SentRow(it) }
        }
    }
    if (on != null) {
        ArdttButton(text = ReportText.STOP, onClick = { ReportRecorder.stop(context)?.let(::open) }, modifier = Modifier.fillMaxWidth())
    } else {
        ArdttButton(
            text = ReportText.START, enabled = agreed != null && guideHidden != null && saved.size < ReportRecorder.MAX_SAVED, modifier = Modifier.fillMaxWidth(),
            onClick = { if (agreed == true) start() else { begin = true; rules = true } },
        )
    }
    ArdttButton(text = ReportText.RULES, variant = ArdttButtonVariant.Outlined, enabled = agreed != null, onClick = { begin = false; rules = true }, modifier = Modifier.fillMaxWidth())
    if (rules) RecordingAgreementSheet(
        accepted = agreed == true,
        // Asked for by «Начать запись», it starts at once; opened by its own button, it starts nothing.
        onAccept = { scope.launch { lite.saveReportConsent(); rules = false; if (begin) start() } },
        onRevoke = { scope.launch { lite.saveReportConsent(false); rules = false } },
        onDismiss = { rules = false },
    )
    if (guide) RecordingGuideSheet(
        onStart = if (guideStarts) ({ never -> scope.launch { lite.saveRecordingGuideHidden(never); guide = false; record() } }) else null,
        onDismiss = { guide = false },
    )
    if (clearing) com.wdtt.client.ui.components.surface.ArdttDialog(
        title = ReportText.HISTORY_TITLE,
        onDismissRequest = { clearing = false },
        confirmAction = com.wdtt.client.ui.components.surface.ArdttDialogAction(ReportText.HISTORY_CLEAR, onClick = { clearing = false; scope.launch { SentReports.clear(context) } }),
        dismissAction = com.wdtt.client.ui.components.surface.ArdttDialogAction(ReportText.CANCEL, onClick = { clearing = false }),
    ) { Text(ReportText.HISTORY_BODY, style = MaterialTheme.typography.bodyMedium) }
    commenting?.let { one -> CommentDialog(words[one].orEmpty(), onSave = { ReportRecorder.saveWords(context, one, it); commenting = null }, onCancel = { commenting = null }) }
    removing?.let { gone ->
        com.wdtt.client.ui.components.surface.ArdttDialog(
            title = ReportText.REMOVE,
            onDismissRequest = { removing = null },
            confirmAction = com.wdtt.client.ui.components.surface.ArdttDialogAction(ReportText.DELETE, onClick = { ReportRecorder.delete(context, gone); removing = null }),
            dismissAction = com.wdtt.client.ui.components.surface.ArdttDialogAction(ReportText.CANCEL, onClick = { removing = null }),
        ) { Text(ReportText.REMOVE_BODY, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)

@Composable
private fun RowPlate(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)).then(modifier).heightIn(min = 60.dp),
    verticalAlignment = Alignment.CenterVertically, content = content,
)

@Composable
private fun RunningRow(since: Long) {
    var time by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) { while (true) { time = System.currentTimeMillis(); delay(1000) } }
    RowPlate(Modifier.padding(horizontal = 14.dp)) {
        Box(Modifier.size(10.dp).background(Color(0xFFFF453A), CircleShape))
        Text(ReportText.ON, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f).padding(start = 12.dp))
        Text(ReportText.clock(time - since), style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"))
    }
}

/** A recording with the user's comment under it. The row and «Отправить» both open the report: it goes out only from there. */
@Composable
private fun SavedRow(
    saved: ReportRecorder.Saved, words: String, onComment: () -> Unit, onOpen: () -> Unit, onRemove: () -> Unit,
) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))) {
    val day = ReportText.day(saved.since)
    Row(verticalAlignment = Alignment.CenterVertically) { SavedLine(saved, day, onOpen) }
    // Deleting is kept away from «Отправить»: on the line of the comment.
    Row(Modifier.padding(start = 10.dp, end = 4.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        CommentField(words, day, onComment, Modifier.weight(1f))
        androidx.compose.material3.IconButton(onClick = onRemove, modifier = Modifier.size(48.dp)) {
            androidx.compose.material3.Icon(
                androidx.compose.material.icons.Icons.Outlined.Delete, contentDescription = ReportText.REMOVE + " " + day,
                tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(22.dp),
            )
        }
    }
}

/** Looks like a field and shows what has been written; a press opens it for writing (as in ARDTT). */
@Composable
private fun CommentField(words: String, day: String, onOpen: () -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier.clip(shape)
            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.6f))
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), shape)
            .clickable(role = Role.Button, onClick = onOpen).heightIn(min = 48.dp).padding(horizontal = 12.dp, vertical = 8.dp)
            // The words are the state: a recording going on writes down the name of what is pressed.
            .semantics { contentDescription = "${ReportText.COMMENT_TITLE} $day"; if (words.isNotBlank()) stateDescription = words },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text(
            words.trim().ifEmpty { ReportText.COMMENT }, style = MaterialTheme.typography.bodySmall,
            color = if (words.isBlank()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** A press beside the window keeps what has been typed; only «Отмена» gives it up. */
@Composable
internal fun CommentDialog(before: String, onSave: (String) -> Unit, onCancel: () -> Unit) {
    var text by rememberSaveable { mutableStateOf(before) }
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    com.wdtt.client.ui.components.surface.ArdttDialog(
        title = ReportText.COMMENT_TITLE,
        onDismissRequest = { onSave(text) },
        confirmAction = com.wdtt.client.ui.components.surface.ArdttDialogAction(ReportText.SAVE, onClick = { onSave(text) }),
        dismissAction = com.wdtt.client.ui.components.surface.ArdttDialogAction(ReportText.CANCEL, onClick = onCancel),
    ) {
        Text(ReportText.COMMENT_BODY, style = MaterialTheme.typography.bodyMedium)
        ArdttTextField(
            value = text, onValueChange = { text = it.take(Report.MAX_COMMENT) }, label = ReportText.WORDS,
            singleLine = false, minLines = 3, maxLines = 6, modifier = Modifier.focusRequester(focus),
        )
    }
}

@Composable
private fun RowScope.SavedLine(saved: ReportRecorder.Saved, day: String, onOpen: () -> Unit) {
    Column(
        Modifier.weight(1f)
            .clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 60.dp).padding(start = 14.dp, top = 8.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
    ) {
        Text(ReportText.date(saved.since), style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
        Muted("в ${ReportText.hour(saved.since)} · ${ReportText.length(saved.until - saved.since)}")
    }
    Box(
        Modifier.heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onOpen).padding(start = 10.dp, end = 14.dp)
            .semantics { contentDescription = "${ReportText.SEND} $day" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            ReportText.SEND, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = com.wdtt.client.ui.theme.mainColor(), maxLines = 1, modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** A report that has gone: its number, when, of what and the user's own words. Nothing to press. */
@Composable
private fun SentRow(e: SentReports.Entry) = RowPlate(Modifier.padding(horizontal = 14.dp, vertical = 8.dp).semantics(mergeDescendants = true) {}) {
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Отчёт №${e.number}", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
        Muted("${ReportText.day(e.at)} · ${ReportText.kind(e)}")
        if (e.words.isNotBlank()) Text(
            e.words, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
        )
    }
}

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
            ArdttButton(text = ReportText.AGREE, enabled = seen && read, onClick = onAccept, modifier = Modifier.fillMaxWidth())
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

    ArdttBottomSheet(
        // While it is being sent the window stays: its number would be lost.
        onDismissRequest = { if (!sending) onDismiss() },
        scrollable = false, maxHeightFraction = 0.92f, modifier = Modifier.padding(horizontal = 20.dp),
    ) {
        number?.let { n ->
            Column(
                Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(ReportText.sent(n), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
                Text(ReportText.NUMBER_HINT, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            ArdttButton(text = ReportText.CLOSE, onClick = onDismiss, modifier = Modifier.fillMaxWidth())
            return@ArdttBottomSheet
        }
        val ready = report
        if (whole) {
            Text(ReportText.FULL_TEXT, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
            val paper = if (com.wdtt.client.ui.LocalSimpleMode.current || com.wdtt.client.ui.theme.isDarkSurface()) JournalColors.Night else JournalColors.Day
            LazyColumn(
                Modifier.weight(1f, fill = false).fillMaxWidth().height(520.dp).clip(RoundedCornerShape(16.dp)).background(paper.ground).padding(10.dp),
            ) {
                if (ready == null) item { ReportLine("Подготовка отчёта…", paper) }
                else {
                    item { ReportLine(ready.comment(words), paper) }
                    items(ready.lines) { ReportLine(it, paper) }
                }
            }
            ArdttButton(text = ReportText.BACK, variant = ArdttButtonVariant.Tonal, onClick = { whole = false }, modifier = Modifier.fillMaxWidth())
            return@ArdttBottomSheet
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(ReportText.SHEET, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold))
            Text(
                (recording?.let { "${ReportText.TITLE}, ${ReportText.length(it.until - it.since)}.\n" } ?: "") + ReportText.CHECK,
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ArdttTextField(
                value = words, onValueChange = { words = it.take(Report.MAX_COMMENT); recording?.let { one -> ReportRecorder.saveWords(context, one, words) } }, label = ReportText.WORDS,
                singleLine = false, minLines = 3, maxLines = 5, enabled = !sending,
            )
            Muted(if (source == ReportSource.Journal) ReportText.JOURNAL_HINT else ReportText.NO_PICTURE)
            RowPlate(Modifier.clickable(role = Role.Button) { whole = true }.padding(horizontal = 14.dp)) {
                Text(ReportText.FULL_TEXT, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
                androidx.compose.material3.Icon(androidx.compose.material.icons.Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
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
                    when (val r = send(text)) {
                        is ReportSender.Result.Sent -> {
                            number = r.number
                            when (source) {
                                is ReportSource.Recording -> ReportRecorder.delete(context, source.saved)
                                ReportSource.Crash -> CrashLog.clear(context)
                                ReportSource.Journal -> Unit
                            }
                            SentReports.add(
                                context,
                                SentReports.Entry(
                                    r.number, System.currentTimeMillis(),
                                    when (source) {
                                        is ReportSource.Recording -> SentReports.Kind.Recording
                                        ReportSource.Crash -> SentReports.Kind.Crash
                                        ReportSource.Journal -> SentReports.Kind.Journal
                                    },
                                    recording?.let { it.until - it.since } ?: 0, words.trim(),
                                ),
                            )
                            haptics.perform(com.wdtt.client.ui.motion.Haptic.Confirm)
                        }
                        ReportSender.Result.NoConnection -> problem = ReportText.NO_CONNECTION + if (recording != null) ReportText.KEPT else ""
                        ReportSender.Result.Refused -> problem = ReportText.REFUSED + if (recording != null) ReportText.KEPT else ""
                    }
                    sending = false
                }
            },
        )
        ArdttButton(
            text = if (recording != null) ReportText.CLOSE else ReportText.CRASH_NO, variant = ArdttButtonVariant.Outlined, enabled = !sending, modifier = Modifier.fillMaxWidth(),
            // A recording is deleted from the list, where it is asked about.
            onClick = { if (source == ReportSource.Crash) CrashLog.clear(context); onDismiss() },
        )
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

package com.wdtt.client.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.PhonelinkErase
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material.icons.outlined.WifiOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.lite.CrashLog
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.report.ReportAnswers
import com.wdtt.client.report.ReportRecorder
import com.wdtt.client.report.SentReports
import com.wdtt.client.ui.LocalSimpleMode
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.control.ArdttButtonVariant
import com.wdtt.client.ui.components.control.ArdttOverflowMenu
import com.wdtt.client.ui.components.control.ArdttOverflowMenuItem
import com.wdtt.client.ui.components.surface.ArdttDialog
import com.wdtt.client.ui.components.surface.ArdttDialogAction
import com.wdtt.client.ui.motion.hapticClick
import com.wdtt.client.ui.theme.isDarkSurface
import com.wdtt.client.ui.theme.mainColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * What has happened: the first question of «Обратная связь». The user names the problem, the app
 * knows what a report of it needs: the journal, a recording or the crash (variant G, the owner's decision).
 */
enum class ReportTopic(val title: String, val hint: String) {
    Connection("Нет подключения", "Когда началось и в какой сети. Необязательно."),
    Screen("Неверно работает экран", "Какой экран и что работает неверно. Необязательно."),
    Crash("Приложение закрылось", "Что происходило перед сбоем. Необязательно."),
    Other("Другое", "Описание проблемы."),
}

/** The colours tell the states apart, so they do not follow the level: at «Сбалансированный» two of them would be green. */
internal enum class ReportTone(private val night: Long, private val day: Long) {
    Waiting(0xFFFFB950, 0xFF8F5300), Going(0xFFA6CEFF, 0xFF1560BD), Done(0xFF4CD471, 0xFF166B32), Red(0xFFFF6B5E, 0xFFC62828), Quiet(0, 0);

    @Composable
    fun color(): Color = if (this == Quiet) MaterialTheme.colorScheme.onSurfaceVariant else Color(if (isDarkSurface()) night else day)
}

internal enum class RingSign { Send, Sent, Working, Done, Recording }

/** One line of the history: a recording that waits or a report that has gone. */
internal class ReportFace(val title: String, val about: String, val state: String, val tone: ReportTone, val sign: RingSign, val parts: Int) {
    companion object {
        fun of(e: SentReports.Entry, a: ReportAnswers.Answer?): ReportFace {
            val title = e.words.trim().ifEmpty { ReportText.kind(e) }
            return when (a?.state) {
                null -> ReportFace(title, "№${e.number}", "отправлен", ReportTone.Going, RingSign.Sent, 1)
                ReportAnswers.State.Working -> ReportFace(title, "№${e.number}", "взят в работу", ReportTone.Going, RingSign.Working, 2)
                ReportAnswers.State.Fixed -> ReportFace(title, "№${e.number}", "исправлено в версии ${a.version}", ReportTone.Done, RingSign.Done, 3)
                ReportAnswers.State.Reviewed -> ReportFace(title, "№${e.number}", "рассмотрен", ReportTone.Quiet, RingSign.Done, 3)
            }
        }

        fun of(saved: ReportRecorder.Saved, words: String) = ReportFace(
            words.trim().ifEmpty { "Запись, ${ReportText.length(saved.until - saved.since)}" }, ReportText.moment(saved.since), "не отправлена", ReportTone.Waiting, RingSign.Send, 0,
        )
    }
}

/** The pages of the window, one over another: «main/history/report:8». */
internal object FeedbackPage {
    const val MAIN = "main"
    const val JOURNAL = "journal"
    const val HISTORY = "history"
    const val TOPIC = "topic:"
    const val REPORT = "report:"
    fun back(path: String): String? = path.substringBeforeLast('/', "").ifEmpty { null }
}

@Composable
internal fun ColumnScope.FeedbackPages(path: String, onPath: (String) -> Unit, onLeave: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { followAnswers(context) }
    val still = reducedMotion() || com.wdtt.client.ui.motion.powerSaveOn() || LocalSimpleMode.current
    AnimatedContent(
        path, Modifier.weight(1f).fillMaxWidth(),
        transitionSpec = {
            if (still) EnterTransition.None togetherWith ExitTransition.None
            else {
                val way = if (targetState.length > initialState.length) 1 else -1
                (slideInHorizontally(tween(240)) { way * it / 8 } + fadeIn(tween(200))) togetherWith (slideOutHorizontally(tween(240)) { -way * it / 8 } + fadeOut(tween(120)))
            }
        },
        label = "feedback",
    ) { at ->
        val back = { FeedbackPage.back(at)?.let(onPath); Unit }
        val page = at.substringAfterLast('/')
        // The report opens over this window: closed, it leaves the user here.
        fun open(source: ReportSource) { onPath(FeedbackPage.MAIN); ReportWindows.open.value = source }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            when {
                page == FeedbackPage.JOURNAL -> JournalPane(back) { open(ReportSource.Journal(ReportTopic.Connection)) }
                page == FeedbackPage.HISTORY -> HistoryPage(back) { onPath("$at/$it") }
                page.startsWith(FeedbackPage.TOPIC) -> TopicPage(ReportTopic.valueOf(page.removePrefix(FeedbackPage.TOPIC)), back, ::open, onLeave)
                page.startsWith(FeedbackPage.REPORT) -> SentPage(page.removePrefix(FeedbackPage.REPORT).toInt(), back, ::open)
                else -> MainPage(::open) { onPath("$at/$it") }
            }
        }
    }
}

/** Asks for the answers now and after each report sent. */
private suspend fun followAnswers(context: android.content.Context) {
    SentReports.load(context)
    SentReports.list.collect { list -> ReportAnswers.refresh(context, list.map { it.number }.toSet()) }
}

/** The button at the end of the settings; a dot on it — an answer that has not been seen. */
@Composable
internal fun FeedbackEntry(onClick: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { followAnswers(context) }
    val fresh by ReportAnswers.fresh.collectAsStateWithLifecycle()
    Box {
        ArdttButton(
            text = ReportText.ENTRY, variant = ArdttButtonVariant.Tonal, onClick = hapticClick(onClick),
            modifier = Modifier.fillMaxWidth().then(if (fresh.isEmpty()) Modifier else Modifier.semantics { stateDescription = ReportText.FRESH }),
        )
        if (fresh.isNotEmpty()) Box(Modifier.align(Alignment.CenterEnd).padding(end = 18.dp).size(9.dp).background(ReportTone.Done.color(), CircleShape))
    }
}

@Composable
private fun ColumnScope.MainPage(open: (ReportSource) -> Unit, go: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lite = remember { LiteSettings(context) }
    val state by ReportRecorder.state.collectAsStateWithLifecycle()
    val saved by ReportRecorder.saved.collectAsStateWithLifecycle()
    val words by ReportRecorder.words.collectAsStateWithLifecycle()
    val sent by SentReports.list.collectAsStateWithLifecycle()
    val answers by ReportAnswers.of.collectAsStateWithLifecycle()
    val fresh by ReportAnswers.fresh.collectAsStateWithLifecycle()
    val agreed by lite.reportConsent.collectAsState(null)
    var menu by remember { mutableStateOf(false) }
    var rules by rememberSaveable { mutableStateOf(false) }
    var guide by rememberSaveable { mutableStateOf(false) }
    val on = state as? ReportRecorder.State.On

    PageHeader(ReportText.ENTRY) {
        Box {
            RoundAction(Icons.Rounded.MoreVert, ReportText.MORE, onClick = hapticClick { menu = true })
            ArdttOverflowMenu(menu, { menu = false }) {
                ArdttOverflowMenuItem(ReportText.JOURNAL_TITLE, { menu = false; go(FeedbackPage.JOURNAL) })
                ArdttOverflowMenuItem(GuideText.TITLE, { menu = false; guide = true })
                ArdttOverflowMenuItem(ReportText.RULES, { menu = false; rules = true }, enabled = agreed != null)
            }
        }
    }
    // The newest one: seen, it gives way to the next.
    val answer = sent.firstOrNull { it.number in fresh }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (on != null) RecordingHero(on.since) { ReportRecorder.stop(context)?.let { open(ReportSource.Recording(it)) } }
        else if (answer != null) AnswerHero(answer, answers[answer.number]) { go(FeedbackPage.REPORT + answer.number) }
        PartTitle(ReportText.WORDS)
        val choose = { topic: ReportTopic ->
            if (topic == ReportTopic.Connection) open(ReportSource.Journal(topic))
            else if (topic == ReportTopic.Crash && CrashLog.read(context) != null) open(ReportSource.Crash)
            else go(FeedbackPage.TOPIC + topic.name)
        }
        // One problem at a time: while it is being recorded the others wait.
        Column(Modifier.alpha(if (on != null) 0.42f else 1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (pair in ReportTopic.entries.chunked(2)) Row(Modifier.fillMaxWidth().height(IntrinsicSize.Max), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                pair.forEach { TopicTile(it, enabled = on == null) { choose(it) } }
            }
        }
        val all = saved.size + sent.size
        val rows = saved.take(SHOWN).map { one -> @Composable { SavedRow(one, words[one].orEmpty()) { open(ReportSource.Recording(one)) } } } +
            sent.filter { it !== answer || on != null }.take(SHOWN).map { e -> @Composable { SentRow(e, answers[e.number]) { go(FeedbackPage.REPORT + e.number) } } }
        PartTitle(ReportText.HISTORY) { if (all > SHOWN) TextAction("${ReportText.HISTORY_ALL} $all", ReportText.HISTORY_OPEN) { go(FeedbackPage.HISTORY) } }
        if (rows.isEmpty()) Muted(ReportText.NONE)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { rows.take(SHOWN).forEach { it() } }
    }
    if (guide) RecordingGuideSheet(onStart = null, onDismiss = { guide = false })
    if (rules) RecordingAgreementSheet(
        accepted = agreed == true,
        onAccept = { scope.launch { lite.saveReportConsent(); rules = false } },
        onRevoke = { scope.launch { lite.saveReportConsent(false); rules = false } },
        onDismiss = { rules = false },
    )
}

/** So many lines of the history stand on the main page. */
private const val SHOWN = 3

@Composable
private fun ColumnScope.HistoryPage(back: () -> Unit, go: (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved by ReportRecorder.saved.collectAsStateWithLifecycle()
    val words by ReportRecorder.words.collectAsStateWithLifecycle()
    val sent by SentReports.list.collectAsStateWithLifecycle()
    val answers by ReportAnswers.of.collectAsStateWithLifecycle()
    var clearing by rememberSaveable { mutableStateOf(false) }
    PageHeader(ReportText.HISTORY, back) { if (sent.isNotEmpty()) TextAction(ReportText.HISTORY_CLEAR, ReportText.HISTORY_TITLE) { clearing = true } }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (saved.isEmpty() && sent.isEmpty()) Muted(ReportText.NONE)
        saved.forEach { one -> SavedRow(one, words[one].orEmpty()) { ReportWindows.open.value = ReportSource.Recording(one) } }
        sent.forEach { e -> SentRow(e, answers[e.number]) { go(FeedbackPage.REPORT + e.number) } }
    }
    if (clearing) ArdttDialog(
        title = ReportText.HISTORY_TITLE,
        onDismissRequest = { clearing = false },
        confirmAction = ArdttDialogAction(ReportText.HISTORY_CLEAR, onClick = { clearing = false; scope.launch { SentReports.clear(context); ReportAnswers.clear(context) } }),
        dismissAction = ArdttDialogAction(ReportText.CANCEL, onClick = { clearing = false }),
    ) { Text(ReportText.HISTORY_BODY, style = MaterialTheme.typography.bodyMedium) }
}

/** Before a recording: what to do, and a way without one, for what cannot be shown again. */
@Composable
private fun ColumnScope.TopicPage(topic: ReportTopic, back: () -> Unit, open: (ReportSource) -> Unit, onLeave: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val lite = remember { LiteSettings(context) }
    val saved by ReportRecorder.saved.collectAsStateWithLifecycle()
    val agreed by lite.reportConsent.collectAsState(null)
    val guideHidden by lite.recordingGuideHidden.collectAsState(null)
    var rules by rememberSaveable { mutableStateOf(false) }
    /** The film: before the recording, or just to be looked at. */
    var guide by rememberSaveable { mutableStateOf(false) }
    var guideStarts by rememberSaveable { mutableStateOf(false) }
    val full = saved.size >= ReportRecorder.MAX_SAVED
    // The window gives way: what is being recorded is behind it.
    fun record() { if (ReportRecorder.start(context)) { ReportRecorder.event("${ReportText.WORDS}: ${topic.title}"); onLeave() } }
    fun start() { if (guideHidden == true) record() else { guideStarts = true; guide = true } }

    PageHeader(topic.title, back)
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (topic == ReportTopic.Crash) Text(ReportText.NO_CRASH, style = MaterialTheme.typography.bodyMedium)
        Text(ReportText.HINT, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.plate().padding(horizontal = 14.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ReportText.STEPS.forEachIndexed { i, step ->
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.semantics(mergeDescendants = true) {}) {
                    Box(Modifier.size(26.dp).background(mainColor().copy(alpha = 0.16f), CircleShape), Alignment.Center) {
                        Text("${i + 1}", color = mainColor(), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
                    }
                    Text(step, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        OpenRow(GuideText.TITLE) { guideStarts = false; guide = true }
        if (full) Muted(ReportText.FULL)
    }
    ArdttButton(
        text = ReportText.START, enabled = agreed != null && guideHidden != null && !full, modifier = Modifier.fillMaxWidth(),
        onClick = hapticClick { if (agreed == true) start() else rules = true },
    )
    ArdttButton(text = ReportText.NO_RECORDING, variant = ArdttButtonVariant.Tonal, onClick = hapticClick { open(ReportSource.Journal(topic)) }, modifier = Modifier.fillMaxWidth())
    if (rules) RecordingAgreementSheet(
        accepted = false,
        onAccept = { scope.launch { lite.saveReportConsent(); rules = false; start() } },
        onRevoke = {},
        onDismiss = { rules = false },
    )
    if (guide) RecordingGuideSheet(
        onStart = if (guideStarts) ({ never -> scope.launch { lite.saveRecordingGuideHidden(never); guide = false; record() } }) else null,
        onDismiss = { guide = false },
    )
}

/** A report that has gone: how far it is and what the developer has answered. */
@Composable
private fun ColumnScope.SentPage(number: Int, back: () -> Unit, open: (ReportSource) -> Unit) {
    val context = LocalContext.current
    val uri = LocalUriHandler.current
    val sent by SentReports.list.collectAsStateWithLifecycle()
    val answers by ReportAnswers.of.collectAsStateWithLifecycle()
    val answer = answers[number]
    LaunchedEffect(answer) { if (answer != null) ReportAnswers.seen(context, setOf(number)) }
    PageHeader("Отчёт №$number", back)
    val e = sent.firstOrNull { it.number == number }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (e == null) {
            Muted("Этого отчёта больше нет в истории на устройстве.")
            return@Column
        }
        Column(Modifier.plate().padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val words = e.words.trim()
            if (words.isNotEmpty()) Text(words, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
            Muted("${ReportText.kind(e)} · ${ReportText.day(e.at)}")
            e.previous?.let { Muted("К отчёту №$it") }
            ReportWay(e, answer)
        }
        PartTitle(ReportText.ANSWER)
        Box(Modifier.plate().padding(14.dp)) {
            Text(
                answer?.let(ReportText::told) ?: ReportText.NO_ANSWER, style = MaterialTheme.typography.bodyMedium,
                color = if (answer == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
        }
        if (answer != null && answer.state != ReportAnswers.State.Working) {
            ArdttButton(
                text = "Проблема осталась", variant = ArdttButtonVariant.Tonal, modifier = Modifier.fillMaxWidth(),
                onClick = hapticClick { open(ReportSource.Journal(ReportTopic.Other, number)) },
            )
        }
    }
    if (answer != null && answer.url.isNotEmpty()) ArdttButton(text = ReportText.ANSWER_OPEN, variant = ArdttButtonVariant.Tonal, onClick = hapticClick { runCatching { uri.openUri(answer.url) } }, modifier = Modifier.fillMaxWidth())
}

/** «Отправлен», «В работе», «Исправлен» on one line, as far as the report has got. */
@Composable
private fun ReportWay(e: SentReports.Entry, a: ReportAnswers.Answer?) {
    val face = ReportFace.of(e, a)
    val color = face.tone.color()
    val rest = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
    val ink = if (isDarkSurface()) Color(0xFF10233A) else Color.White
    val stops = listOf(
        "Отправлен" to e.at,
        "В работе" to (a?.taken ?: 0L),
        (if (a?.state == ReportAnswers.State.Reviewed) "Рассмотрен" else "Исправлен") to (a?.done ?: 0L),
    )
    Column(Modifier.padding(top = 12.dp).clearAndSetSemantics { contentDescription = "Состояние: ${face.state}" }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Canvas(Modifier.fillMaxWidth().height(26.dp)) {
            val step = size.width / 3
            fun x(i: Int) = step * (i + 0.5f)
            val y = size.height / 2
            for (i in 0..1) drawLine(if (i + 1 < face.parts) color else rest, Offset(x(i), y), Offset(x(i + 1), y), 3.dp.toPx())
            for (i in 0..2) {
                val c = Offset(x(i), y)
                if (i >= face.parts) { drawCircle(rest, 12.dp.toPx(), c); continue }
                drawCircle(color, 12.dp.toPx(), c)
                check(c, 6.dp.toPx(), 1f, ink, 2.4f.dp.toPx())
            }
        }
        Row {
            stops.forEachIndexed { i, (name, at) ->
                val passed = i < face.parts
                Text(
                    if (passed && at > 0) "$name\n${ReportText.date(at)}" else name, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelMedium, color = if (passed) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.check(c: Offset, r: Float, shown: Float, color: Color, pen: Float) {
    val a = c + Offset(-r * 0.85f, r * 0.08f); val b = c + Offset(-r * 0.22f, r * 0.68f); val d = c + Offset(r * 0.9f, -r * 0.6f)
    if (shown > 0f) drawLine(color, a, a + (b - a) * (shown / 0.4f).coerceAtMost(1f), pen, StrokeCap.Round)
    if (shown > 0.4f) drawLine(color, b, b + (d - b) * ((shown - 0.4f) / 0.6f), pen, StrokeCap.Round)
}

/**
 * How far a report has got, as a ring of three parts: sent, taken up, done. A part that has just
 * come is drawn while it is looked at.
 */
@Composable
internal fun StateRing(tone: ReportTone, sign: RingSign, parts: Int, size: Dp = 40.dp, film: (() -> Float)? = null) {
    val still = reducedMotion() || com.wdtt.client.ui.motion.powerSaveOn()
    val shown = remember { Animatable(if (still) parts.toFloat() else 0f) }
    LaunchedEffect(parts) { if (still) shown.snapTo(parts.toFloat()) else shown.animateTo(parts.toFloat(), tween(180 + 160 * parts)) }
    val color = tone.color()
    val rest = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f)
    Canvas(Modifier.size(size)) {
        // In the film by its time, elsewhere by its own.
        val drawn = film?.invoke() ?: shown.value
        val pen = this.size.width * 0.085f
        val box = Size(this.size.width - pen, this.size.height - pen)
        val round = Stroke(pen, cap = StrokeCap.Round)
        // The rounded ends reach into the gap.
        val gap = 28f
        val sweep = 120f - gap
        for (i in 0..2) {
            val from = -90f + i * 120f + gap / 2
            drawArc(rest, from, sweep, false, Offset(pen / 2, pen / 2), box, style = round)
            val part = (drawn - i).coerceIn(0f, 1f)
            if (part > 0f) drawArc(color, from, sweep * part, false, Offset(pen / 2, pen / 2), box, style = round)
        }
        val r = this.size.width * 0.17f
        val line = this.size.width * 0.052f
        when (sign) {
            RingSign.Sent -> drawCircle(color, line)
            RingSign.Working -> for (i in -1..1) drawCircle(color, line * 0.8f, center + Offset(i * r * 0.8f, 0f))
            RingSign.Done -> check(center, r, (drawn - 2f).coerceIn(0f, 1f), color, line)
            RingSign.Recording -> drawCircle(color, r * 0.85f)
            RingSign.Send -> {
                drawLine(color, center + Offset(0f, r), center + Offset(0f, -r), line, StrokeCap.Round)
                drawLine(color, center + Offset(0f, -r), center + Offset(-r * 0.75f, -r * 0.25f), line, StrokeCap.Round)
                drawLine(color, center + Offset(0f, -r), center + Offset(r * 0.75f, -r * 0.25f), line, StrokeCap.Round)
            }
        }
    }
}

/** The one thing that matters now: over everything else, in its own colour. In the simple mode a flat plate. */
@Composable
private fun Hero(tone: ReportTone, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val color = tone.color()
    val shape = RoundedCornerShape(20.dp)
    val look = if (LocalSimpleMode.current) Modifier.background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
    else Modifier.background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.30f), color.copy(alpha = 0.06f)))).border(1.dp, color.copy(alpha = 0.32f), shape)
    Row(
        Modifier.fillMaxWidth().clip(shape).then(look).then(modifier).padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp), content = content,
    )
}

@Composable
private fun AnswerHero(e: SentReports.Entry, a: ReportAnswers.Answer?, onOpen: () -> Unit) {
    val face = ReportFace.of(e, a)
    Hero(face.tone, Modifier.clickable(role = Role.Button, onClick = hapticClick(onOpen)).semantics { contentDescription = "${ReportText.FRESH}. Отчёт №${e.number}"; stateDescription = "${face.title}, ${face.state}" }) {
        StateRing(face.tone, face.sign, face.parts, 56.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(ReportText.FRESH, color = face.tone.color(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
            Text(face.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
            Muted(face.state.replaceFirstChar(Char::uppercase))
        }
        Arrow()
    }
}

@Composable
private fun RecordingHero(since: Long, onStop: () -> Unit) {
    var time by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(since) { while (true) { time = System.currentTimeMillis(); delay(1000) } }
    Hero(ReportTone.Red) {
        StateRing(ReportTone.Red, RingSign.Recording, 0, 56.dp)
        Column(Modifier.weight(1f)) {
            Text(ReportText.ON, color = ReportTone.Red.color(), style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
            Text(ReportText.clock(time - since), style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, fontFeatureSettings = "tnum"))
            Muted(ReportText.ON_HINT)
        }
        Box(
            Modifier.clip(CircleShape).background(ReportTone.Red.color()).clickable(role = Role.Button, onClick = hapticClick(onStop)).heightIn(min = 48.dp).padding(horizontal = 16.dp)
                .semantics { contentDescription = ReportText.STOP },
            Alignment.Center,
        ) {
            Text(
                ReportText.ISLAND_STOP, color = if (isDarkSurface()) Color(0xFF2B0805) else Color.White, maxLines = 1,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.clearAndSetSemantics {},
            )
        }
    }
}

/** The icon of a topic and its colour; grey in the simple mode. */
@Composable
internal fun ReportTopic.look(): Pair<ImageVector, Color> {
    val (icon, tint) = when (this) {
        ReportTopic.Connection -> Icons.Outlined.WifiOff to ReportTone.Going.color()
        ReportTopic.Screen -> Icons.Outlined.PhonelinkErase to if (isDarkSurface()) Color(0xFFCBA6FF) else Color(0xFF7A3FC4)
        ReportTopic.Crash -> Icons.Outlined.WarningAmber to ReportTone.Red.color()
        ReportTopic.Other -> Icons.Outlined.MoreHoriz to ReportTone.Waiting.color()
    }
    return icon to if (LocalSimpleMode.current) MaterialTheme.colorScheme.onSurfaceVariant else tint
}

@Composable
private fun RowScope.TopicTile(topic: ReportTopic, enabled: Boolean, onClick: () -> Unit) {
    val (icon, tint) = topic.look()
    val touches = remember { MutableInteractionSource() }
    val press = rememberPress(touches, topic.name)
    Column(
        Modifier.weight(1f).fillMaxHeight().shrinkWhilePressed(press).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)).tintWhilePressed(press)
            .clickable(touches, PressMotion.indication, enabled = enabled, role = Role.Button, onClick = hapticClick(onClick)).heightIn(min = 88.dp).padding(12.dp),
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Icon(icon, null, tint = tint, modifier = Modifier.size(24.dp))
        Text(topic.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.padding(top = 8.dp))
    }
}

/** A recording that has not been sent. «Отправить» only opens the report: it goes out from there. */
@Composable
private fun SavedRow(saved: ReportRecorder.Saved, words: String, onOpen: () -> Unit) =
    HistoryRow(ReportFace.of(saved, words), "Запись, ${ReportText.day(saved.since)}", onOpen) {
        Box(Modifier.background(com.wdtt.client.ui.theme.levelLook()?.button ?: MaterialTheme.colorScheme.primary, CircleShape).heightIn(min = 36.dp).padding(horizontal = 14.dp), Alignment.Center) {
            Text(
                ReportText.SEND, maxLines = 1, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = com.wdtt.client.ui.theme.levelLook()?.onButton ?: MaterialTheme.colorScheme.onPrimary,
            )
        }
    }

@Composable
private fun SentRow(e: SentReports.Entry, answer: ReportAnswers.Answer?, onOpen: () -> Unit) = HistoryRow(ReportFace.of(e, answer), "Отчёт №${e.number}", onOpen) { Arrow() }

/** The whole line is one button. The user's words are its state: a recording writes down only the name of what is pressed. */
@Composable
private fun HistoryRow(face: ReportFace, name: String, onOpen: () -> Unit, end: @Composable () -> Unit) = Row(
    Modifier.plate().clickable(role = Role.Button, onClick = hapticClick(onOpen)).semantics { contentDescription = name; stateDescription = "${face.title}, ${face.state}" }
        .heightIn(min = 64.dp).padding(horizontal = 14.dp, vertical = 10.dp),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    StateRing(face.tone, face.sign, face.parts)
    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Text(face.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(
            // On a narrow screen the button «Отправить» says it.
            if (face.sign == RingSign.Send && LocalConfiguration.current.run { screenWidthDp < 360 || fontScale > 1.15f }) androidx.compose.ui.text.AnnotatedString(face.about)
            else buildAnnotatedString { append(face.about + " · "); withStyle(SpanStyle(face.tone.color(), fontWeight = FontWeight.Medium)) { append(face.state) } },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    end()
}

@Composable
private fun Arrow() = Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
internal fun Modifier.plate(): Modifier = fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))

@Composable
internal fun OpenRow(text: String, detail: String? = null, onClick: () -> Unit) = Row(
    Modifier.plate().clickable(role = Role.Button, onClick = hapticClick(onClick)).heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
) {
    Text(text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
    if (detail != null) Text(detail, Modifier.padding(horizontal = 4.dp),
        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1)
    Arrow()
}

@Composable
internal fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)

/** The title of a page; [onBack] — one step back inside the window. */
@Composable
internal fun PageHeader(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
) {
    if (onBack != null) RoundAction(Icons.AutoMirrored.Filled.ArrowBack, ReportText.BACK, onClick = hapticClick(onBack))
    Text(title, style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f).semantics { heading() })
    actions()
}

@Composable
internal fun RoundAction(icon: ImageVector, name: String, enabled: Boolean = true, onClick: () -> Unit) = Box(
    Modifier.size(48.dp).padding(2.dp).clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)).clickable(enabled = enabled, role = Role.Button, onClick = onClick),
    Alignment.Center,
) { Icon(icon, name, tint = mainColor().copy(alpha = if (enabled) 1f else 0.38f), modifier = Modifier.size(22.dp)) }

@Composable
internal fun PartTitle(text: String, action: @Composable () -> Unit = {}) = Row(Modifier.fillMaxWidth().heightIn(min = 28.dp), verticalAlignment = Alignment.CenterVertically) {
    Text(text, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f).semantics { heading() })
    action()
}

@Composable
private fun TextAction(text: String, name: String, onClick: () -> Unit) = Box(
    Modifier.clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = hapticClick(onClick)).heightIn(min = 32.dp).padding(horizontal = 10.dp).semantics { contentDescription = name },
    Alignment.Center,
) { Text(text, style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = mainColor(), modifier = Modifier.clearAndSetSemantics {}) }

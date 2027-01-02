package com.wdtt.client.ui.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.motion.hapticClick
import com.wdtt.client.ui.motion.Haptic
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.lite.LogErrors
import com.wdtt.client.lite.RawLog
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.theme.ArdttColors

/**
 * «Обратная связь» of the settings ([FeedbackPages]). A build without the key of the reports has
 * nothing to send: only the journal.
 */
@Composable
fun LogsSheet(onDismiss: () -> Unit) {
    val reports = com.wdtt.client.report.ReportSender.available
    var path by rememberSaveable { mutableStateOf(FeedbackPage.MAIN) }
    val report by com.wdtt.client.MainActivity.pendingReport
    androidx.compose.runtime.LaunchedEffect(report) {
        report?.let {
            path = "${FeedbackPage.MAIN}/${FeedbackPage.REPORT}$it"
            com.wdtt.client.MainActivity.pendingReport.value = null
        }
    }
    ArdttBottomSheet(
        onDismissRequest = onDismiss, scrollable = false, modifier = Modifier.padding(horizontal = 20.dp).height(reportSheetHeight()),
        onBack = { FeedbackPage.back(path)?.let { path = it } != null }, verticalArrangement = Arrangement.spacedBy(12.dp),
    ) { if (reports) FeedbackPages(path, { path = it }, onLeave = onDismiss) else JournalPane(null, null) }
}

/**
 * Raw connection log: every line of the tunnel client exactly as printed, plus start, stop and
 * exit markers. Newest at the bottom. Opens on «Ошибки»: the error lines only, with the markers of
 * the runs they belong to; «Все события» shows everything, with a red error indicator. Sharing
 * always includes the full log.
 */
@Composable
internal fun ColumnScope.JournalPane(onBack: (() -> Unit)?, onSend: (() -> Unit)?) {
    val context = LocalContext.current
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val version by RawLog.version.collectAsStateWithLifecycle()
    val all = remember(version) { RawLog.snapshot() }
    // Errors first: that is what the journal is opened for.
    var errorsOnly by rememberSaveable { mutableStateOf(true) }
    val errors = remember(all) { LogErrors.only(all) }
    val errorCount = remember(errors) { errors.count(LogErrors::isError) }
    val lines = if (errorsOnly) errors else all
    val rows = remember(lines, errorsOnly) { journalRows(lines, errorsOnly) }
    val listState = rememberLazyListState()
    // Opens at the newest line and follows it. Scrolled up, the journal stays where it is being
    // read: a new line used to throw it back to the end.
    var follow by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        androidx.compose.runtime.snapshotFlow { listState.isScrollInProgress to listState.canScrollForward }
            .collect { (moving, below) -> if (moving || !below) follow = !below }
    }
    LaunchedEffect(errorsOnly) { follow = true; if (rows.isNotEmpty()) listState.scrollToItem(rows.lastIndex) }
    LaunchedEffect(version) { if (follow && rows.isNotEmpty()) listState.scrollToItem(rows.lastIndex) }

    val journal = if (com.wdtt.client.ui.LocalSimpleMode.current || com.wdtt.client.ui.theme.isDarkSurface()) JournalColors.Night else JournalColors.Day
    var menu by remember { mutableStateOf(false) }
    PageHeader(ReportText.JOURNAL_SHORT, onBack) {
        RoundAction(Icons.Outlined.ContentCopy, "Скопировать", enabled = lines.isNotEmpty()) {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("Журнал qWDTT Client", lines.joinToString("\n")))
            haptics.perform(Haptic.Confirm)
            Toast.makeText(context, if (errorsOnly) "Строки с ошибками скопированы." else "Журнал скопирован.", Toast.LENGTH_SHORT).show()
        }
        RoundAction(Icons.Outlined.Share, "Поделиться", enabled = all.isNotEmpty()) {
            haptics.perform(Haptic.Click)
            scope.launch {
                // The file goes to other people: without the server, the password and the names.
                runCatching { com.wdtt.client.lite.JournalShare.share(context, com.wdtt.client.report.ReportBuilder.cleanJournal(context, all)) }
                    .onFailure {
                        haptics.perform(Haptic.Reject)
                        Toast.makeText(context, "Не удалось подготовить файл журнала.", Toast.LENGTH_SHORT).show()
                    }
            }
        }
        Box {
            RoundAction(Icons.Rounded.MoreVert, ReportText.MORE, onClick = hapticClick { menu = true })
            com.wdtt.client.ui.components.control.ArdttOverflowMenu(menu, { menu = false }) {
                // Always the whole journal.
                com.wdtt.client.ui.components.control.ArdttOverflowMenuItem("Очистить журнал", { menu = false; RawLog.clear() }, enabled = all.isNotEmpty())
            }
        }
    }
    com.wdtt.client.ui.components.control.SettingsChoices(
        choices = listOf(
            com.wdtt.client.ui.components.control.ArdttChoice(true, "Ошибки", count = errorCount),
            com.wdtt.client.ui.components.control.ArdttChoice(false, "Все события"),
        ),
        selected = errorsOnly,
        onSelect = { errorsOnly = it },
    )
    Text(
        when {
            all.isEmpty() -> "Журнал пуст: туннель ещё не запускался."
            errorsOnly -> "Строки с ошибками и отметки запуска и остановки клиента."
            else -> "Строк: ${all.size}. Вывод клиента без обработки."
        },
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    // The weight on a box of its own: SelectionContainer does not hand it to the column, and
    // on a screen below 800 dp the lower buttons went off the sheet.
    Box(Modifier.weight(1f)) { SelectionContainer {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .clip(RoundedCornerShape(16.dp))
                .background(journal.ground)
                .padding(10.dp),
        ) {
            if (errorsOnly && lines.isEmpty() && all.isNotEmpty()) {
                item {
                    Text(
                        "Ошибок не обнаружено.",
                        color = journal.text.copy(alpha = 0.7f),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                    )
                }
            }
            itemsIndexed(rows) { _, row -> JournalRowText(row, journal) }
        }
    } }
    if (onSend != null) {
        ArdttButton(
            text = ReportText.JOURNAL,
            enabled = all.isNotEmpty(),
            onClick = hapticClick(onSend),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** The window of the journal: dark, on the light theme of the normal mode light (1.6.0). */
internal data class JournalColors(
    val ground: androidx.compose.ui.graphics.Color, val text: androidx.compose.ui.graphics.Color, val error: androidx.compose.ui.graphics.Color,
) {
    companion object {
        val Night = JournalColors(ArdttColors.TerminalBgDark, ArdttColors.TerminalText, ArdttColors.TerminalRed)
        val Day = JournalColors(
            androidx.compose.ui.graphics.Color(0xFFE6EDF7), androidx.compose.ui.graphics.Color(0xFF26323F), androidx.compose.ui.graphics.Color(0xFFC62828),
        )
    }
}

internal data class JournalRow(val text: String, val error: Boolean, val count: Int)

internal fun journalRows(lines: List<String>, errorsOnly: Boolean): List<JournalRow> = buildList {
    var start = 0
    while (start < lines.size) {
        val line = lines[start]
        var end = start + 1
        while (end < lines.size && lines[end] == line) end++
        val launch = errorsOnly && LogErrors.isMarker(line) && " запуск клиента:" in line
        add(JournalRow(if (launch) "Запуск подключения" else line, LogErrors.isError(line), end - start))
        start = end
    }
}

@Composable
internal fun JournalRowText(row: JournalRow, colors: JournalColors = JournalColors.Night) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        if (row.error) Text("●", color = colors.error, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
        Text(
            row.text,
            modifier = Modifier.weight(1f),
            color = colors.text,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            lineHeight = 13.sp,
        )
        if (row.count > 1) Text("×${row.count}", color = colors.text, fontFamily = FontFamily.Monospace, fontSize = 10.sp, lineHeight = 13.sp)
    }
}

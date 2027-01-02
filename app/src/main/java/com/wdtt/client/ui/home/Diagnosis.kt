package com.wdtt.client.ui.home

import com.wdtt.client.ui.motion.hapticClick
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.ConnectionPipelineState
import com.wdtt.client.ConnectionStep
import com.wdtt.client.lite.ConnectionStages
import com.wdtt.client.report.ReportRecorder
import com.wdtt.client.report.ReportSender
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.control.ArdttButtonVariant
import com.wdtt.client.ui.components.surface.ArdttBottomSheet

internal data class Diagnosis(val pipeline: ConnectionPipelineState, val reason: String) {
    fun state(step: ConnectionStep) = when {
        step == pipeline.failed -> "Ошибка"
        step in pipeline.completed -> "Выполнено"
        else -> "Нет данных"
    }
}

/** Snapshot of the failed attempt. An unreported stage must never look successful. */
@Composable
internal fun DiagnosisSheet(issue: Diagnosis, onClose: () -> Unit, onRetry: () -> Unit) {
    ArdttBottomSheet(onDismissRequest = onClose, modifier = Modifier.padding(horizontal = 20.dp),
        maxHeightFraction = .92f, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader("Диагностика")
        Text(issue.reason, style = MaterialTheme.typography.bodyLarge)
        if (issue.pipeline.failed != null || issue.pipeline.completed.isNotEmpty()) {
            Column(Modifier.plate().padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                issue.pipeline.stepsToShow().forEach { step ->
                    val failed = issue.pipeline.failed == step
                    val done = step in issue.pipeline.completed
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(when {
                            failed -> Icons.Rounded.Error
                            done -> Icons.Rounded.CheckCircle
                            else -> Icons.Rounded.RadioButtonUnchecked
                        }, issue.state(step), Modifier.size(20.dp), tint = when {
                            failed -> MaterialTheme.colorScheme.error
                            done -> ReportTone.Done.color()
                            else -> MaterialTheme.colorScheme.outline
                        })
                        Text(ConnectionStages.title(step), style = MaterialTheme.typography.bodyMedium,
                            color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
        }
        ArdttButton("Повторить", onClick = { onClose(); onRetry() }, modifier = Modifier.fillMaxWidth())
        if (ReportSender.available && ReportRecorder.state.collectAsStateWithLifecycle().value !is ReportRecorder.State.On) {
            ArdttButton("Отправить отчёт", onClick = hapticClick {
                onClose()
                ReportWindows.open.value = ReportSource.Journal(ReportTopic.Connection)
            }, modifier = Modifier.fillMaxWidth(), variant = ArdttButtonVariant.Tonal)
            Muted("Перед отправкой можно посмотреть журнал и добавить комментарий.")
        }
    }
}

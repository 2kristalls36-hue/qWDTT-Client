package com.wdtt.client.ui.home

import com.wdtt.client.ui.motion.hapticClick
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wdtt.client.hasCallPermission
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.control.ArdttButtonVariant
import com.wdtt.client.ui.components.surface.ArdttBottomSheet

internal object TrainingText {
    const val TITLE = "Обучение"
}

/** The list and its interactive lesson have their own keys alongside the films. */
private const val LIST = "list"
private const val CALLS = "call_recovery"

/**
 * «Обучение»: one button in the settings; the films are in a list in the window of the training. A film
 * closed goes back to the list. [recording]: this build can record the work of the application.
 */
@Composable
internal fun TrainingEntry(modifier: Modifier = Modifier, recording: Boolean = com.wdtt.client.report.ReportSender.available) {
    // The list or the key of the open film: a name survives the rotation of a tablet.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    ArdttButton(text = TrainingText.TITLE, variant = ArdttButtonVariant.Tonal, onClick = hapticClick { open = LIST }, modifier = modifier.fillMaxWidth())
    if (open == LIST) TrainingSheet(recording, onOpen = { open = it }, onDismiss = { open = null })
    else if (open == CALLS) {
        val app = LocalContext.current.applicationContext
        CallRecoveryGuide(remember(app) { LiteSettings(app) }) { open = LIST }
    } else GuideByKey(open) { open = LIST }
}

@Composable
private fun TrainingSheet(recording: Boolean, onOpen: (String) -> Unit, onDismiss: () -> Unit) = ArdttBottomSheet(
    onDismissRequest = onDismiss, compact = true, verticalArrangement = Arrangement.spacedBy(12.dp), ground = trainingGround(),
) {
    GuideHeader(null, onDismiss)
    Column(Modifier.padding(horizontal = WordsSide), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Simple mode is still and flat: the film is not for it. It plays over the application, not in a window.
        if (!com.wdtt.client.ui.LocalSimpleMode.current) TrainingRow(com.wdtt.client.ui.welcome.WelcomeShow.TITLE) { onDismiss(); com.wdtt.client.ui.welcome.WelcomeShow.start() }
        UserGuide.entries.forEach { guide -> TrainingRow(guide.film.title) { onOpen(guide.key) } }
        if (hasPhoneCalls()) TrainingRow(CallRecoveryText.GUIDE) { onOpen(CALLS) }
        if (recording) TrainingRow(GuideText.TITLE) { onOpen(RECORDING_GUIDE) }
    }
}

@Composable
private fun TrainingRow(title: String, onOpen: () -> Unit) {
    val ink = guideInk()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(ink.copy(alpha = if (com.wdtt.client.ui.LocalSimpleMode.current) 0.06f else 0.12f))
            .clickable(role = Role.Button, onClick = hapticClick(onOpen))
            .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = ink, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = ink)
    }
}

/** An interactive lesson. On replay the existing choice stays in force unless the user opts in. */
@Composable
internal fun CallRecoveryGuide(lite: LiteSettings, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val precise by lite.preciseCallDetection.collectAsStateWithLifecycle(null)
    val granted = hasCallPermission(context)
    val enabled = precise == true && granted
    val request = rememberEnablePreciseCalls(lite) { onDismiss() }
    if (precise == null) return

    ArdttBottomSheet(
        onDismissRequest = onDismiss, compact = true, ground = trainingGround(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        GuideHeader(CallRecoveryText.GUIDE, onDismiss)
        val ink = guideInk()
        Column(Modifier.padding(horizontal = WordsSide), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(CallRecoveryText.WHY_CALLS, color = ink, style = MaterialTheme.typography.bodyLarge)
            Text(
                CallRecoveryText.PRIVACY,
                modifier = Modifier.fillMaxWidth().background(ink.copy(alpha = .09f), RoundedCornerShape(16.dp)).padding(14.dp),
                color = ink, style = MaterialTheme.typography.bodyMedium,
            )
            if (enabled) {
                Text("Точное определение звонков включено. Изменить выбор можно в разделе «Подключение» → «Разрешения».", color = ink)
                GuideAction("Понятно", onDismiss)
            } else {
                Text(CallRecoveryText.FALLBACK, color = ink, style = MaterialTheme.typography.bodyMedium)
                GuideAction(if (granted) "Включить точное определение" else CallRecoveryText.REQUEST, request)
                ArdttButton(
                    text = if (granted) "Оставить как есть" else CallRecoveryText.SKIP,
                    modifier = Modifier.fillMaxWidth(), variant = ArdttButtonVariant.Tonal,
                    containerColor = ink.copy(alpha = .12f), contentColor = ink, onClick = onDismiss,
                )
            }
        }
    }
}

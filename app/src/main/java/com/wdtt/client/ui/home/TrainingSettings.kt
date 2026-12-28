package com.wdtt.client.ui.home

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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.control.ArdttButtonVariant
import com.wdtt.client.ui.components.surface.ArdttBottomSheet

internal object TrainingText {
    const val TITLE = "Обучение"
}

/** The key of the list itself, among the keys of the films. */
private const val LIST = "list"

/**
 * «Обучение»: one button in the settings; the films are in a list in the window of the training. A film
 * closed goes back to the list. [recording]: this build can record the work of the application.
 */
@Composable
internal fun TrainingEntry(modifier: Modifier = Modifier, recording: Boolean = com.wdtt.client.report.ReportSender.available) {
    // The list or the key of the open film: a name survives the rotation of a tablet.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    ArdttButton(text = TrainingText.TITLE, variant = ArdttButtonVariant.Tonal, onClick = { open = LIST }, modifier = modifier.fillMaxWidth())
    if (open == LIST) TrainingSheet(recording, onOpen = { open = it }, onDismiss = { open = null })
    else GuideByKey(open) { open = LIST }
}

@Composable
private fun TrainingSheet(recording: Boolean, onOpen: (String) -> Unit, onDismiss: () -> Unit) = ArdttBottomSheet(
    onDismissRequest = onDismiss, compact = true, verticalArrangement = Arrangement.spacedBy(12.dp), ground = trainingGround(),
) {
    GuideHeader(null, onDismiss)
    Column(Modifier.padding(horizontal = WordsSide), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // Simple mode is still and flat: the film is not for it. It plays over the application, not in a window.
        if (!com.wdtt.client.ui.LocalSimpleMode.current) FilmRow(com.wdtt.client.ui.welcome.WelcomeShow.TITLE) { onDismiss(); com.wdtt.client.ui.welcome.WelcomeShow.start() }
        UserGuide.entries.forEach { guide -> FilmRow(guide.film.title) { onOpen(guide.key) } }
        if (recording) FilmRow(GuideText.TITLE) { onOpen(RECORDING_GUIDE) }
    }
}

@Composable
private fun FilmRow(title: String, onOpen: () -> Unit) {
    val ink = guideInk()
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
            .background(ink.copy(alpha = if (com.wdtt.client.ui.LocalSimpleMode.current) 0.06f else 0.12f))
            .clickable(role = Role.Button, onClick = onOpen)
            .heightIn(min = 52.dp).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.Medium), color = ink, modifier = Modifier.weight(1f))
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = ink)
    }
}

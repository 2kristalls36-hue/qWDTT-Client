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

internal object TrainingText {
    const val TITLE = "Обучение"
}

/** «Обучение»: every film of the application in one list; a tap opens the film at once. [recording]: this build can record the work of the application. */
@Composable
internal fun TrainingSection(recording: Boolean = com.wdtt.client.report.ReportSender.available) {
    // The key of the open film: a name survives the rotation of a tablet.
    var open by rememberSaveable { mutableStateOf<String?>(null) }
    Section(TrainingText.TITLE) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            // Simple mode is still and flat: the film is not for it.
            if (!com.wdtt.client.ui.LocalSimpleMode.current) FilmRow(com.wdtt.client.ui.welcome.WelcomeShow.TITLE) { com.wdtt.client.ui.welcome.WelcomeShow.start() }
            UserGuide.entries.forEach { guide -> FilmRow(guide.film.title) { open = guide.key } }
            if (recording) FilmRow(GuideText.TITLE) { open = RECORDING_GUIDE }
        }
    }
    GuideByKey(open) { open = null }
}

@Composable
private fun FilmRow(title: String, onOpen: () -> Unit) = Row(
    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
        .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
        .clickable(role = Role.Button, onClick = onOpen)
        .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(title, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium), color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

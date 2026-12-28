package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.wdtt.client.lite.ReleaseNotes
import com.wdtt.client.ui.components.surface.ArdttBottomSheet

/**
 * «Что нового в версии X»: the parts of the description of the installed version
 * («Новое», «Улучшения», «Исправления») with their items. Comes once after an update
 * (with [guide], after one update only, how the recording works) and from «О приложении»; goes with a swipe or a tap beside it.
 */
@Composable
fun WhatsNewSheet(version: String, sections: List<ReleaseNotes.Section>, guide: Boolean = false, onDismiss: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    ArdttBottomSheet(onDismissRequest = onDismiss, maxHeightFraction = 0.92f, modifier = Modifier.padding(horizontal = 20.dp)) {
        Text(
            "Что нового в версии $version",
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.semantics { heading() },
        )
        if (guide) {
            Text(
                GuideText.TITLE, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = com.wdtt.client.ui.theme.mainColor(), modifier = Modifier.semantics { heading() },
            )
            GuidePlayer(RecordingFilm)
        }
        sections.forEach { section ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(scheme.surfaceVariant)
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    section.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = com.wdtt.client.ui.theme.mainColor(),
                    modifier = Modifier.semantics { heading() },
                )
                section.items.forEach { item ->
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        // The dot sits on the first line of the item.
                        Box(Modifier.padding(top = 8.dp).size(6.dp).clip(CircleShape).background(com.wdtt.client.ui.theme.mainColor().copy(alpha = 0.7f)))
                        Text(item, style = MaterialTheme.typography.bodyMedium, color = scheme.onSurface, modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    }
}

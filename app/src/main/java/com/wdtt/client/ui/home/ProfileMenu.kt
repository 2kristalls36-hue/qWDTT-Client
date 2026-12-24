package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.lite.LiteSettings
import com.wdtt.client.lite.SubscriptionText
import com.wdtt.client.ui.theme.mainColor

/** How many profiles the list under the chip shows. */
internal const val MENU_PROFILES = 3

/**
 * The list of profiles under the chip (variant C, the owner's decision): one tap makes a profile
 * the active one, a connection that is on goes over to it. Only the first ones: which they are the
 * user decides by moving them on «Профили» (the owner's decision).
 */
@Composable
internal fun ProfileMenu(
    open: Boolean,
    profiles: List<ConnectionProfile>,
    activeId: String,
    onDismiss: () -> Unit,
    onUse: (String) -> Unit,
) {
    DropdownMenu(
        expanded = open,
        onDismissRequest = onDismiss,
        offset = DpOffset(0.dp, 4.dp),
        shape = RoundedCornerShape(24.dp),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
        shadowElevation = 8.dp,
        modifier = Modifier.width(264.dp).padding(horizontal = 8.dp),
    ) {
        profiles.take(MENU_PROFILES).forEach { p ->
            ProfileLine(p, active = p.id == activeId) { onDismiss(); if (p.id != activeId) onUse(p.id) }
        }
    }
}

@Composable
private fun ProfileLine(profile: ConnectionProfile, active: Boolean, onClick: () -> Unit) {
    val context = LocalContext.current
    val lite = remember { LiteSettings(context) }
    val sub by remember(profile.id) { lite.subscription(profile.id) }.collectAsState(null)
    val view = SubscriptionText.view(sub, LiteSettings.WARN_DAYS)
    val scheme = MaterialTheme.colorScheme
    val main = mainColor()
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) main.copy(alpha = 0.12f) else Color.Transparent)
            .selectable(selected = active, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(Modifier.size(8.dp).background(TermColors.of(view.tone, view.daysLeft) ?: scheme.outline.copy(alpha = 0.5f), CircleShape))
        Text(
            profile.name.ifBlank { "Профиль" },
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyLarge.copy(fontWeight = FontWeight.SemiBold),
            color = scheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (sub != null) Text(view.short, style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
        Box(Modifier.size(18.dp)) { if (active) Icon(Icons.Rounded.Check, null, tint = main) }
    }
}

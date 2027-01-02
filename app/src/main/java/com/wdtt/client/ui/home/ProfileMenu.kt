package com.wdtt.client.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.selection.selectable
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

/** Compact, as the owner asked: a name of a dozen letters and the term fit in. */
internal val MenuWidth = 212.dp

/**
 * The list of profiles under the chip (variant C, the owner's decision): one tap makes a profile
 * the active one, a connection that is on goes over to it. Only the first ones: which they are the
 * user decides by moving them on «Профили» (the owner's decision). Its right edge stands under the
 * right edge of the chip whatever the length of the name (the owner's decision).
 */
@Composable
internal fun BoxScope.ProfileMenu(
    open: Boolean,
    profiles: List<ConnectionProfile>,
    activeId: String,
    /** The finger that opened the list and has not been lifted yet. */
    drag: MenuDrag? = null,
    onDismiss: () -> Unit,
    onUse: (String) -> Unit,
) {
    // A menu begins where its anchor does: the anchor is as wide as the menu and ends with the chip.
    Box(Modifier.matchParentSize().wrapContentWidth(Alignment.End, unbounded = true).width(MenuWidth)) {
        DropdownMenu(
            expanded = open,
            onDismissRequest = onDismiss,
            offset = DpOffset(0.dp, 4.dp),
            shape = RoundedCornerShape(20.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
            shadowElevation = 8.dp,
            modifier = Modifier.width(MenuWidth).padding(horizontal = 6.dp),
        ) {
            profiles.sortedByDescending { it.pinned }.take(MENU_PROFILES).forEach { p ->
                ProfileLine(p, active = p.id == activeId, drag) { onDismiss(); if (p.id != activeId) onUse(p.id) }
            }
        }
    }
}

@Composable
private fun ProfileLine(profile: ConnectionProfile, active: Boolean, drag: MenuDrag?, onClick: () -> Unit) {
    val context = LocalContext.current
    val lite = remember { LiteSettings(context) }
    val sub by remember(profile.id) { lite.subscription(profile.id) }.collectAsState(null)
    val view = SubscriptionText.view(sub, LiteSettings.WARN_DAYS)
    ProfileLine(profile.name, view.short.takeIf { sub != null }, TermColors.of(view.tone, view.daysLeft), active, drag?.row(profile.id) ?: Modifier, under = drag?.over == profile.id, profile = profile, onClick = onClick)
}

@Composable
internal fun ProfileLine(name: String, term: String?, termColor: Color?, active: Boolean, modifier: Modifier = Modifier, under: Boolean = false, profile: ConnectionProfile? = null, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val main = mainColor()
    Row(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (active) main.copy(alpha = 0.12f) else Color.Transparent)
            .background(if (under) scheme.onSurface.copy(alpha = 0.1f) else Color.Transparent)
            .selectable(selected = active, role = Role.RadioButton, onClick = onClick)
            .heightIn(min = 40.dp)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        val marked = profile != null && (profile.symbol != 0 || profile.pinned)
        val ink = if (marked) com.wdtt.client.ui.profiles.profileInk(profile, scheme.surfaceContainerLowest) else scheme.onSurface
        if (marked) com.wdtt.client.ui.profiles.ProfileMark(profile, compact = true, tint = ink)
        Text(
            name.ifBlank { "Профиль" },
            Modifier.weight(1f),
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (term != null) Text(TermColors.label(term, termColor, scheme.surfaceContainerLowest),
            style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant, maxLines = 1)
        Box(Modifier.size(16.dp)) { if (active) Icon(Icons.Rounded.Check, null, tint = main) }
    }
}

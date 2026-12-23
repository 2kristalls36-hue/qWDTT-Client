package com.wdtt.client.ui.components.control

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.components.layout.ArdttBottomChrome
import com.wdtt.client.ui.components.layout.LocalBarDocked
import com.wdtt.client.ui.components.layout.fitRadius
import com.wdtt.client.ui.components.surface.ArdttFloatingShell
import com.wdtt.client.ui.components.surface.lightUnder
import com.wdtt.client.ui.components.surface.LiquidGlass
import com.wdtt.client.ui.components.surface.LiquidGlassPanel
import com.wdtt.client.ui.components.surface.LocalGlassBackdrop
import com.wdtt.client.ui.theme.ArdttAlpha
import com.wdtt.client.ui.theme.ArdttElevation
import com.wdtt.client.ui.theme.ArdttRadius
import com.wdtt.client.ui.theme.ArdttSize
import com.wdtt.client.ui.theme.isDarkSurface
import com.wdtt.client.ui.theme.selectedControlContainer

/**
 * A wide button where other screens have their search field, right above the tab bar:
 * the same height, width and backing as [ArdttSearchBar], so switching tabs does not
 * move the bottom edge of the screen, and drawn as a selected choice chip
 * («Мимо туннеля», «Только выбранные») on that backing, so it reads as a button.
 */
@Composable
fun ArdttBarButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
) {
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    val backdrop = LocalGlassBackdrop.current
    val docked = LocalBarDocked.current
    val radius = fitRadius(ArdttRadius.Control, inset = ArdttBottomChrome.barSideGap())
    val shape = RoundedCornerShape(radius)
    val look = com.wdtt.client.ui.theme.levelLook()
    if (look != null) {
        // The main button of its screen, with light under it as the others.
        Box(
            modifier.fillMaxWidth().height(ArdttBottomChrome.fieldHeight())
                .lightUnder(radius, look)
                .clip(shape)
                .background(Brush.verticalGradient(0.35f to look.button, 1f to look.buttonLow))
                .clickable(role = Role.Button, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (icon != null) Icon(icon, contentDescription = null, tint = look.onButton, modifier = Modifier.size(ArdttSize.Icon))
                Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = look.onButton, maxLines = 1)
            }
        }
        return
    }
    val face = Modifier
        .fillMaxSize()
        .clip(shape)
        .background(selectedControlContainer(darkAlpha = ArdttAlpha.Outline))
        .border(ArdttSize.Border, colors.primary.copy(alpha = if (dark) 0.35f else 0.25f), shape)
        .clickable(role = Role.Button, onClick = onClick)
    val label: @Composable () -> Unit = {
        Box(face, contentAlignment = Alignment.Center) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (icon != null) Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(ArdttSize.Icon))
                Text(text, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold), color = colors.primary, maxLines = 1)
            }
        }
    }
    val m = modifier.fillMaxWidth().height(ArdttBottomChrome.fieldHeight())
    // Docked, the panel at the bottom already backs it: the chip alone.
    if (docked) {
        Box(m) { label() }
        return
    }
    if (backdrop != null && LiquidGlass.supported) {
        LiquidGlassPanel(
            backdrop = backdrop,
            cornerRadius = radius,
            tint = colors.surface.copy(alpha = backdrop.veil(dark)),
            dark = dark,
            blur = backdrop.frost(),
            modifier = m,
        ) { label() }
        return
    }
    Surface(
        modifier = m,
        shape = shape,
        color = ArdttFloatingShell.shellColor(),
        shadowElevation = ArdttElevation.None,
        tonalElevation = ArdttElevation.None,
    ) { label() }
}

package com.wdtt.client.ui.components.control

import com.wdtt.client.ui.festive.snowCap
import com.wdtt.client.ui.festive.frost
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.wdtt.client.ui.theme.isDarkSurface
import com.wdtt.client.ui.theme.ArdttRadius
import com.wdtt.client.ui.components.surface.LiquidGlassPanel
import com.wdtt.client.ui.components.surface.LiquidGlass
import com.wdtt.client.ui.components.surface.LocalGlassBackdrop
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import com.wdtt.client.ui.components.layout.ArdttBottomChrome
import com.wdtt.client.ui.components.surface.ArdttFloatingShell
import com.wdtt.client.ui.theme.ArdttAlpha
import com.wdtt.client.ui.theme.ArdttElevation
import com.wdtt.client.ui.theme.ArdttShapes
import com.wdtt.client.ui.theme.ArdttSize
import com.wdtt.client.ui.theme.ArdttSpacing

/**
 * Floating search field that sits above the tab pill: translucent shell
 * while idle, solid surface while the keyboard is open.
 */
@Composable
fun ArdttSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    keyboardVisible: Boolean,
    modifier: Modifier = Modifier,
    placeholder: String = "Поиск",
    /** Entry field instead of search: no magnifier, the keyboard action submits. */
    onSubmit: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    val colors = MaterialTheme.colorScheme
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val backdrop = LocalGlassBackdrop.current
    val tap = Modifier
        .fillMaxWidth()
        .height(ArdttBottomChrome.fieldHeight())
        .semantics { contentDescription = "Поиск" }
        .clickable(enabled = enabled, interactionSource = remember { MutableInteractionSource() }, indication = null) {
            focusRequester.requestFocus()
            keyboard?.show()
        }
    val fieldRow: @Composable () -> Unit = {
        Row(
            Modifier.fillMaxSize().padding(horizontal = ArdttSpacing.Large),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onSubmit == null) {
                Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(ArdttSize.Icon), tint = colors.onSurfaceVariant)
                Spacer(Modifier.width(ArdttSpacing.Medium))
            }
            val style = MaterialTheme.typography.titleMedium.copy(color = colors.onSurface, fontWeight = FontWeight.SemiBold)
            BasicTextField(
                enabled = enabled,
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = style,
                cursorBrush = SolidColor(com.wdtt.client.ui.theme.mainColor()),
                keyboardOptions = KeyboardOptions(
                    imeAction = if (onSubmit != null) ImeAction.Done else ImeAction.Search,
                    autoCorrectEnabled = onSubmit == null,
                    keyboardType = if (onSubmit != null) androidx.compose.ui.text.input.KeyboardType.Uri else androidx.compose.ui.text.input.KeyboardType.Text,
                ),
                keyboardActions = KeyboardActions(
                    onSearch = { keyboard?.hide() },
                    onDone = { onSubmit?.invoke() ?: keyboard?.hide() },
                ),
                modifier = Modifier.weight(1f).background(Color.Transparent).focusRequester(focusRequester),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.isEmpty()) {
                            Text(
                                placeholder,
                                style = style.copy(color = colors.onSurfaceVariant.copy(alpha = ArdttAlpha.Subtle)),
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                        }
                        inner()
                    }
                },
            )
            if (enabled && value.isNotEmpty()) {
                ArdttButton(
                    onClick = { onValueChange("") },
                    variant = ArdttButtonVariant.Icon,
                    icon = Icons.Filled.Close,
                    contentDescription = "Очистить",
                    contentColor = colors.onSurfaceVariant,
                )
            }
        }
    }
    if (com.wdtt.client.ui.components.layout.LocalBarDocked.current) {
        // Docked: a recessed field in the strip that lies on the tab bar (the strip is the backing).
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(ArdttRadius.Control)
        Box(
            modifier.then(tap)
                .background(if (keyboardVisible) colors.surface else com.wdtt.client.ui.theme.liteInsetColor(), shape),
        ) { fieldRow() }
        return
    }
    if (backdrop != null && LiquidGlass.supported) {
        // Same node with the keyboard open (only the veil thickens), so the field keeps focus.
        val dark = isDarkSurface()
        val veil by androidx.compose.animation.core.animateFloatAsState(
            if (keyboardVisible) 0.92f else backdrop.veil(dark), label = "veil",
        )
        LiquidGlassPanel(
            backdrop = backdrop,
            cornerRadius = com.wdtt.client.ui.components.layout.fitRadius(ArdttRadius.Control, inset = com.wdtt.client.ui.components.layout.ArdttBottomChrome.barSideGap()),
            tint = colors.surface.copy(alpha = veil),
            dark = dark,
            // Confine magnification to the rim so rows stay straight through the centre.
            bezel = 11.dp,
            depth = 5.25.dp,
            zoom = 0f,
            dispersion = 0f,
            blur = backdrop.frost(),
            modifier = modifier.snowCap(com.wdtt.client.ui.components.layout.fitRadius(ArdttRadius.Control, inset = com.wdtt.client.ui.components.layout.ArdttBottomChrome.barSideGap()), seed = 4, depth = 4.dp).then(tap),
        ) {
            // New Year: frost inside the glass (the snow globe is only in the tab bar).
            androidx.compose.foundation.layout.Box(Modifier.frost(seed = 4, strength = 0.6f)) { fieldRow() }
        }
        return
    }
    Surface(
        modifier = modifier.snowCap(com.wdtt.client.ui.components.layout.fitRadius(ArdttRadius.Control, inset = com.wdtt.client.ui.components.layout.ArdttBottomChrome.barSideGap()), seed = 4, depth = 4.dp).then(tap),
        shape = com.wdtt.client.ui.components.layout.fitShape(ArdttRadius.Control, inset = com.wdtt.client.ui.components.layout.ArdttBottomChrome.barSideGap()),
        color = if (keyboardVisible) colors.surface else ArdttFloatingShell.shellColor(),
        border = ArdttFloatingShell.shellBorder(),
        shadowElevation = ArdttElevation.None,
        tonalElevation = ArdttElevation.None,
    ) { fieldRow() }
}

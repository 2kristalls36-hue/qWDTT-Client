package com.wdtt.client.ui.components.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.wdtt.client.ui.components.surface.ArdttFloatingShell
import com.wdtt.client.ui.components.surface.GlassBackdrop
import com.wdtt.client.ui.components.surface.LiquidGlass
import com.wdtt.client.ui.components.surface.LiquidGlassPanel
import com.wdtt.client.ui.components.surface.LocalGlassBackdrop
import com.wdtt.client.ui.theme.isDarkSurface

/**
 * «Парящая панель» off: the tab bar lies flat along the bottom edge of the screen instead of
 * floating as a capsule, the search field (or wide button) above it joins it as a strip, and
 * the header plate of a scrolled page spans the top edge, status bar included.
 */
val LocalBarDocked = staticCompositionLocalOf { false }

/** Which side of a docked bar faces the content: the hairline is drawn there. */
enum class DockedEdge { Top, Bottom }

/**
 * Backing of the docked chrome: flat, edge to edge, frosted glass without the lens rim when
 * glass is on, the shell colour otherwise; a hairline on the side facing the content.
 */
@Composable
fun DockedBacking(
    edge: DockedEdge,
    modifier: Modifier = Modifier,
    backdrop: GlassBackdrop? = LocalGlassBackdrop.current,
    /** Thicker veil (the header, over scrolling text). */
    extraVeil: Float = 0f,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    val hairline = Modifier.dockedHairline(edge)
    if (backdrop != null && LiquidGlass.supported) {
        LiquidGlassPanel(
            backdrop = backdrop,
            cornerRadius = 0.dp,
            tint = colors.surface.copy(alpha = (backdrop.veil(dark) + extraVeil).coerceAtMost(0.94f)),
            dark = dark,
            blur = backdrop.frost(),
            // Flat glass: frost and veil, no bending rim along the screen edges.
            bezel = 0.dp,
            depth = 0.dp,
            fringe = 0f,
            dispersion = 0f,
            modifier = modifier.then(hairline),
            content = content,
        )
    } else {
        Box(
            modifier
                .background(if (extraVeil > 0f) colors.surface.copy(alpha = 0.96f) else ArdttFloatingShell.shellColor())
                .then(hairline),
            content = content,
        )
    }
}

/**
 * What sits right above the tab bar on a screen (search field, wide button): floating, it
 * keeps the bar's side gap and floats above it (and above the keyboard, [imeBottom]);
 * docked, it lies in a strip of its own backing right on the bar, edge to edge.
 */
@Composable
fun BoxScope.ArdttBottomAccessory(
    modifier: Modifier = Modifier,
    imeBottom: Dp = 0.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val docked = LocalBarDocked.current
    // Above the keyboard while it is open (floating, with a little air).
    val overKeyboard = if (imeBottom <= 0.dp) 0.dp else if (docked) imeBottom else imeBottom + 8.dp
    val bottom = maxOf(ArdttBottomChrome.stickyBottomPadding(), overKeyboard)
    if (!docked) {
        Box(
            modifier
                .align(Alignment.BottomCenter)
                .zIndex(2f)
                .padding(horizontal = ArdttBottomChrome.barSideGap())
                .padding(bottom = bottom),
            content = content,
        )
        return
    }
    DockedBacking(
        edge = DockedEdge.Top,
        modifier = modifier
            .align(Alignment.BottomCenter)
            .zIndex(2f)
            .padding(bottom = bottom)
            .fillMaxWidth(),
    ) {
        Box(Modifier.fillMaxWidth().padding(ArdttBottomChrome.DockedStripPadding), content = content)
    }
}

/** The fine line along the side of a docked bar that faces the content. */
@Composable
fun Modifier.dockedHairline(edge: DockedEdge): Modifier {
    val colors = MaterialTheme.colorScheme
    val line = if (isDarkSurface()) colors.outlineVariant.copy(alpha = 0.55f) else colors.outline.copy(alpha = 0.22f)
    return drawWithContent {
        drawContent()
        val w = 1.dp.toPx()
        val y = if (edge == DockedEdge.Top) w / 2f else size.height - w / 2f
        drawLine(line, Offset(0f, y), Offset(size.width, y), strokeWidth = w)
    }
}

/** A docked header plate fading in: [alpha] 0..1. */
@Composable
internal fun BoxScope.DockedHeaderPlate(backdrop: GlassBackdrop?, alpha: Float) {
    DockedBacking(
        edge = DockedEdge.Bottom,
        backdrop = backdrop,
        extraVeil = 0.25f,
        modifier = Modifier
            .matchParentSize()
            .graphicsLayer { this.alpha = alpha },
    )
}

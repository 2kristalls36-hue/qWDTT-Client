package com.wdtt.client.ui.components.layout

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.components.surface.ArdttFloatingShell
import com.wdtt.client.ui.components.surface.GlassBackdrop
import com.wdtt.client.ui.components.surface.LiquidGlass
import com.wdtt.client.ui.components.surface.LiquidGlassPanel
import com.wdtt.client.ui.components.surface.glassBackdropSource
import com.wdtt.client.ui.theme.ArdttShapes
import com.wdtt.client.ui.theme.isDarkSurface

/**
 * Tab page whose content scrolls under a floating header. While nothing is under it the
 * header is just the title; once content passes beneath, a plate fades in behind the
 * title: liquid glass refracting the content when glass is on, the translucent shell otherwise.
 *
 * [content] gets the top padding to start below the header; [scrolled] says whether
 * content is currently under the header.
 */
@Composable
fun GlassHeaderPage(
    title: String,
    scrolled: Boolean,
    backdrop: GlassBackdrop?,
    actions: (@Composable RowScope.() -> Unit)? = null,
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable (top: Dp) -> Unit,
) {
    var headerPx by remember { mutableStateOf(0) }
    val top = with(LocalDensity.current) { headerPx.toDp() }
    val plate by animateFloatAsState(if (scrolled) 1f else 0f, tween(260), label = "plate")
    val statusTop = WindowInsets.statusBars.getTop(LocalDensity.current).toFloat()
    val bottom = ArdttBottomChrome.navigationReserve()
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .fadeEdges(statusTop, bottom)
                .glassBackdropSource(backdrop, fill = MaterialTheme.colorScheme.background),
        ) { content(top) }

        val docked = LocalBarDocked.current
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                // Whole height, status bar included: the content starts below it.
                .onSizeChanged { headerPx = it.height }
                // With the plate up the header is a solid bar: a touch on it does not reach
                // the rows passing beneath (its own buttons still work).
                .then(if (scrolled) Modifier.blockTouches() else Modifier)
        ) {
            // Docked chrome: the plate is a flat bar across the top edge, status bar included.
            if (docked && plate > 0.01f) DockedHeaderPlate(backdrop, plate)
            Box(
                Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            ) {
                if (!docked && plate > 0.01f) HeaderPlate(backdrop, plate)
                ArdttPageHeader(title = title, actions = actions)
            }
        }
        overlay()
    }
}

@Composable
private fun BoxScope.HeaderPlate(backdrop: GlassBackdrop?, alpha: Float) {
    val colors = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    // Slides down a little as it appears.
    val m = Modifier
        .matchParentSize()
        .graphicsLayer {
            this.alpha = alpha
            translationY = (1f - alpha) * -8.dp.toPx()
        }
    if (backdrop != null && LiquidGlass.supported) {
        LiquidGlassPanel(
            backdrop = backdrop,
            cornerRadius = 24.dp,
            // Thicker veil than the tab bar: the title sits right over scrolling text.
            tint = colors.surface.copy(alpha = (backdrop.veil(dark) + 0.25f).coerceAtMost(0.92f)),
            dark = dark,
            blur = backdrop.frost(),
            modifier = m,
        ) {}
    } else {
        // Without glass the plate is nearly opaque: the translucent shell let the list
        // text show through the title.
        Box(
            m.clip(fitShape(com.wdtt.client.ui.theme.ArdttRadius.Section, inset = 10.dp))
                .background(colors.surface.copy(alpha = 0.96f))
                .border(ArdttFloatingShell.shellBorder(), fitShape(com.wdtt.client.ui.theme.ArdttRadius.Section, inset = 10.dp)),
        )
    }
}

/** Mask the page after recording the unmasked backdrop for the glass. */
private fun Modifier.fadeEdges(statusTop: Float, bottom: Dp): Modifier =
    graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        .drawWithContent {
            drawContent()
            val clear = androidx.compose.ui.graphics.Color.Transparent
            val solid = androidx.compose.ui.graphics.Color.Black
            val band = 24.dp.toPx()
            val end = (statusTop + 14.dp.toPx()).coerceAtMost(size.height / 2)
            val start = (size.height - bottom.toPx()).coerceAtLeast(size.height / 2)
            if (end <= 0f) return@drawWithContent
            drawRect(
                Brush.verticalGradient(listOf(clear, solid), startY = statusTop.coerceAtMost(end - 1f), endY = end),
                size = androidx.compose.ui.geometry.Size(size.width, end),
                blendMode = BlendMode.DstIn,
            )
            drawRect(
                Brush.verticalGradient(listOf(solid, clear), startY = start, endY = start + band),
                topLeft = androidx.compose.ui.geometry.Offset(0f, start),
                size = androidx.compose.ui.geometry.Size(size.width, size.height - start),
                blendMode = BlendMode.DstIn,
            )
        }

/** Takes every touch that lands here, so nothing drawn beneath gets it. */
internal fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false).consume()
        do {
            val event = awaitPointerEvent()
            event.changes.forEach { it.consume() }
        } while (event.changes.any { it.pressed })
    }
}

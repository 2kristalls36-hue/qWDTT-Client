package com.wdtt.client.ui.components.layout

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.components.surface.GlassBackdrop
import com.wdtt.client.ui.components.surface.LiquidGlass
import com.wdtt.client.ui.components.surface.LiquidGlassPanel
import com.wdtt.client.ui.components.surface.glassBackdropSource
import com.wdtt.client.ui.theme.ArdttPageTitleStyle
import com.wdtt.client.ui.theme.ArdttWallpaperTextShadow
import com.wdtt.client.ui.theme.backdropTitleColor
import com.wdtt.client.ui.theme.levelHeading
import com.wdtt.client.ui.theme.illustratedBackdropActive
import com.wdtt.client.ui.theme.isDarkSurface
import kotlin.math.roundToInt

internal fun headerAlpha(offsetPx: Int, heightPx: Int): Float =
    if (heightPx <= 0) 1f else 1f - (offsetPx.toFloat() / heightPx).coerceIn(0f, 1f)

// Item zero remains visible in the top padding even after firstVisibleItemIndex advances.
private fun LazyListState.headerOffset(heightPx: Int): Int {
    val first = layoutInfo.visibleItemsInfo.firstOrNull() ?: return 0
    return if (first.index == 0) -first.offset else heightPx
}

// Compatibility for callers that only report whether the list is at the start.
@Composable
fun GlassHeaderPage(
    title: String,
    scrolled: Boolean,
    backdrop: GlassBackdrop?,
    content: @Composable (top: Dp) -> Unit,
) {
    var distance by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(0f) }
    androidx.compose.runtime.SideEffect { if (!scrolled) distance = 0f }
    val connection = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                distance = (distance - consumed.y).coerceAtLeast(0f)
                return Offset.Zero
            }
        }
    }
    Box(Modifier.nestedScroll(connection)) {
        GlassHeaderPage(title, null, backdrop, scrollOffset = { if (scrolled && distance == 0f) it else distance.roundToInt() }, content = content)
    }
}

@Composable
fun GlassHeaderPage(
    title: String,
    listState: LazyListState?,
    backdrop: GlassBackdrop?,
    actions: (@Composable RowScope.() -> Unit)? = null,
    scrollOffset: (Int) -> Int = { listState?.headerOffset(it) ?: 0 },
    overlay: @Composable BoxScope.() -> Unit = {},
    content: @Composable (top: Dp) -> Unit,
) {
    var headerPx by remember { mutableStateOf(0) }
    val top = with(LocalDensity.current) { headerPx.toDp() }
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .glassBackdropSource(backdrop, fill = MaterialTheme.colorScheme.background),
        ) { content(top) }

        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .onSizeChanged { headerPx = it.height }
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = com.wdtt.client.ui.home.LocalIslandRoom.current)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .padding(
                    start = ArdttHeaderDefaults.HorizontalPadding,
                    end = ArdttHeaderDefaults.HorizontalPadding,
                    top = ArdttHeaderDefaults.TopPaddingAfterStatusBar,
                    bottom = ArdttHeaderDefaults.BottomPaddingBelowTitle,
                )
                .heightIn(min = ArdttHeaderDefaults.TitleRowHeight),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val look = com.wdtt.client.ui.theme.levelLook()
            // Only actions participate in hit testing. The list receives gestures over the title.
            Text(
                title,
                modifier = Modifier.weight(1f).graphicsLayer {
                    alpha = headerAlpha(scrollOffset(headerPx), headerPx)
                },
                style = ArdttPageTitleStyle.copy(
                    shadow = if (illustratedBackdropActive()) ArdttWallpaperTextShadow else null,
                ).levelHeading(look),
                color = if (look?.heading != null) androidx.compose.ui.graphics.Color.Unspecified else backdropTitleColor(),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (actions != null) HeaderAction(backdrop, actions)
        }
        overlay()
    }
}

@Composable
private fun HeaderAction(backdrop: GlassBackdrop?, actions: @Composable RowScope.() -> Unit) {
    val surface = MaterialTheme.colorScheme.surface
    Box(Modifier.clip(CircleShape)) {
        if (!LocalBarDocked.current && backdrop != null && LiquidGlass.supported) {
            val dark = isDarkSurface()
            LiquidGlassPanel(
                backdrop = backdrop,
                cornerRadius = 24.dp,
                tint = surface.copy(alpha = backdrop.veil(dark)),
                dark = dark,
                blur = backdrop.frost(),
                modifier = Modifier.matchParentSize(),
            ) {}
        } else {
            Box(Modifier.matchParentSize().background(surface))
        }
        Row(content = actions)
    }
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

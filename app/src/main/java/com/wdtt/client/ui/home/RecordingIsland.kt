package com.wdtt.client.ui.home

import android.graphics.Rect
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.toArgb
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wdtt.client.report.ReportRecorder
import com.wdtt.client.ui.LocalSimpleMode
import com.wdtt.client.ui.components.layout.rememberScreenShape
import com.wdtt.client.ui.motion.hapticClick
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

private val RecordingRed = Color(0xFFFF453A)
private val IslandHeight = 30.dp
private val IslandGap = 3.dp

/** What the pages leave free under the status bar while the island hangs there; 0 — no recording. */
internal val LocalIslandRoom = staticCompositionLocalOf { 0.dp }

/** For the tests: a camera cutout instead of the device's. */
internal var cutoutOverride: Rect? = null

/**
 * Where the island is, in pixels. The words are always under the status bar and under the
 * camera: nothing is lost behind it, and a tap reaches the app (the bar itself takes the taps
 * that fall on it). [neck] is the camera the island grows from; null when there is none in the
 * middle or its real outline is not known: many phones name a strip from the edge of the screen
 * instead of the lens, and a black strip down from the edge is not what the island grows from.
 */
internal data class IslandPlace(val centerX: Float, val top: Float, val neck: Rect?) {
    companion object {
        fun of(width: Int, statusBottom: Float, gap: Float, cutouts: List<Rect>): IslandPlace {
            val middle = cutouts.filter { it.top < statusBottom + it.height() && abs(it.exactCenterX() - width / 2f) < width / 8f }
                .maxByOrNull { it.width() }
            val under = middle?.bottom?.toFloat() ?: 0f
            return IslandPlace(
                centerX = middle?.exactCenterX() ?: (width / 2f),
                top = maxOf(statusBottom, under) + gap,
                neck = middle?.takeIf { it.top > 0 },
            )
        }
    }
}

@Composable
private fun rememberCutouts(): List<Rect> {
    cutoutOverride?.let { return listOf(it) }
    if (Build.VERSION.SDK_INT < 28) return emptyList()
    val view = LocalView.current
    var found by remember { mutableStateOf(emptyList<Rect>()) }
    DisposableEffect(view) {
        fun refresh() {
            val cut = view.rootWindowInsets?.displayCutout
            // Only what is cut into the top edge.
            val strips = cut?.boundingRects.orEmpty().filter { it.top < cut!!.safeInsetTop }.map { Rect(it) }
            // The outline is the lens itself, where the maker gives one.
            val lens = if (Build.VERSION.SDK_INT >= 31) cut?.cutoutPath?.let { path ->
                val b = android.graphics.RectF()
                @Suppress("DEPRECATION") path.computeBounds(b, true)
                Rect().also { b.roundOut(it) }.takeIf { !it.isEmpty }
            } else null
            val next = strips.map { s -> if (lens != null && Rect.intersects(s, lens) && lens.width() <= s.width() + 2) lens else s }
            if (next != found) found = next
        }
        refresh()
        val listener = android.view.ViewTreeObserver.OnGlobalLayoutListener { refresh() }
        view.viewTreeObserver.addOnGlobalLayoutListener(listener)
        onDispose { view.viewTreeObserver.removeOnGlobalLayoutListener(listener) }
    }
    return found
}

@Composable
private fun rememberIslandPlace(): IslandPlace {
    val density = LocalDensity.current
    val status = with(density) { WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx() }
    val gap = with(density) { IslandGap.toPx() }
    val cutouts = rememberCutouts()
    val screenPx = with(density) { androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp.roundToPx() }
    val width = LocalView.current.width.takeIf { it > 0 } ?: screenPx
    return remember(width, status, gap, cutouts) { IslandPlace.of(width, status, gap, cutouts) }
}

/** [LocalIslandRoom] for a recording that goes on. */
@Composable
internal fun islandRoom(recording: Boolean): Dp {
    if (!recording) return 0.dp
    val place = rememberIslandPlace()
    val status = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    return with(LocalDensity.current) { place.top.toDp() } - status + IslandHeight
}

/**
 * While the recording goes on: a red line along the edge of the screen and the island at the
 * top with the time and «Остановить». The line is always there, whatever the system shows.
 */
@Composable
internal fun RecordingIsland(since: Long, now: () -> Long = System::currentTimeMillis, onStop: () -> Unit) {
    val context = LocalContext.current
    var time by remember { mutableLongStateOf(now()) }
    LaunchedEffect(since) {
        while (true) {
            time = now()
            ReportRecorder.check(context, time)
            delay(1000)
        }
    }
    RecordingEdge()
    val place = rememberIslandPlace()
    Box(Modifier.fillMaxSize()) {
        place.neck?.let { Neck(it, place.top) }
        Box(
            Modifier
                // In the middle of the camera; never over the side edge.
                .layout { measurable, constraints ->
                    val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                    layout(constraints.maxWidth, constraints.maxHeight) {
                        val x = (place.centerX - p.width / 2f).roundToInt().coerceIn(0, (constraints.maxWidth - p.width).coerceAtLeast(0))
                        p.place(x, place.top.roundToInt())
                    }
                }
                .heightIn(min = 48.dp)
                .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClick = hapticClick(onStop))
                .clearAndSetSemantics {
                    contentDescription = ReportText.STOP
                    role = Role.Button
                    onClick { onStop(); true }
                },
            contentAlignment = Alignment.TopCenter,
        ) {
            com.wdtt.client.ui.components.control.CappedFont(1.3f) {
                Row(
                    Modifier.height(IslandHeight).background(Color.Black, CircleShape).padding(horizontal = 13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                ) {
                    val style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum")
                    Box(Modifier.size(8.dp).background(RecordingRed, CircleShape))
                    Text(ReportText.clock(time - since), style = style, color = Color.White, maxLines = 1)
                    Spacer(Modifier.size(1.dp, 14.dp).background(Color.White.copy(alpha = 0.3f)))
                    Text(ReportText.ISLAND_STOP, style = style, color = Color.White, maxLines = 1)
                }
            }
        }
    }
}

/** The camera inside the black of the island: down to the words, with soft inner corners. */
@Composable
private fun Neck(camera: Rect, top: Float) {
    Canvas(Modifier.fillMaxSize()) {
        val air = 5.dp.toPx()
        val soft = 9.dp.toPx()
        val l = camera.left - air
        val r = camera.right + air
        val t = (camera.top - air).coerceAtLeast(0f)
        val round = (r - l) / 2f
        val into = top + 2.dp.toPx()
        drawPath(
            Path().apply {
                moveTo(l - soft, into)
                quadraticTo(l, into, l, into - soft)
                lineTo(l, t + round)
                arcTo(androidx.compose.ui.geometry.Rect(l, t, r, t + 2 * round), 180f, 180f, false)
                lineTo(r, into - soft)
                quadraticTo(r, into, r + soft, into)
                close()
            },
            Color.Black,
        )
    }
}

/**
 * The red line along the edge of the screen, with the screen's own corners. It is the topmost
 * layer of its window: over the pages, the tab bar and the snow, and, since the sheets and
 * dialogs are windows of their own, each of them draws it as well (called from their content).
 * Takes no touches; still, so it costs nothing.
 */
@Composable
internal fun RecordingEdge() {
    if (!com.wdtt.client.report.ReportSender.available) return
    val state by ReportRecorder.state.collectAsStateWithLifecycle()
    if (state !is ReportRecorder.State.On) return
    val radius = with(LocalDensity.current) { rememberScreenShape().bottomCorner.toPx() }
    val dp = LocalDensity.current.density
    val glow = !LocalSimpleMode.current
    val view = LocalView.current
    DisposableEffect(view, radius, dp, glow) {
        val root = view.rootView
        val edge = EdgeDrawable(radius, dp, glow)
        fun fit() = edge.setBounds(0, 0, root.width, root.height)
        val moved = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fit() }
        fit()
        root.addOnLayoutChangeListener(moved)
        root.overlay.add(edge)
        onDispose {
            root.removeOnLayoutChangeListener(moved)
            root.overlay.remove(edge)
        }
    }
}

/** For a window smaller than the screen: it does not cover the line, but its dimming would put it out. */
@Composable
internal fun KeepEdgeBright() {
    val state by ReportRecorder.state.collectAsStateWithLifecycle()
    val window = (LocalView.current.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window ?: return
    if (state is ReportRecorder.State.On) androidx.compose.runtime.SideEffect { window.setDimAmount(0f) }
}

internal class EdgeDrawable(private val radius: Float, private val dp: Float, private val glow: Boolean) : android.graphics.drawable.Drawable() {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { style = android.graphics.Paint.Style.STROKE }

    override fun draw(canvas: android.graphics.Canvas) {
        val line = 2.5f * dp
        fun ring(inset: Float, width: Float, alpha: Float) {
            paint.color = RecordingRed.copy(alpha = alpha).toArgb()
            paint.strokeWidth = width
            val r = (radius - inset).coerceAtLeast(0f)
            canvas.drawRoundRect(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset, r, r, paint)
        }
        // The light inwards: thin rings side by side, weaker and weaker.
        if (glow) for (i in 0 until STEPS) {
            val k = 1f - i / STEPS.toFloat()
            ring(line + dp * (i + 0.5f), dp * 1.05f, 0.42f * k * k)
        }
        ring(line / 2, line, 1f)
    }

    override fun setAlpha(alpha: Int) = Unit
    override fun setColorFilter(filter: android.graphics.ColorFilter?) = Unit
    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = android.graphics.PixelFormat.TRANSLUCENT

    private companion object { const val STEPS = 14 }
}

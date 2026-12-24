package com.wdtt.client.report

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsConfiguration
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import androidx.lifecycle.compose.collectAsStateWithLifecycle

/**
 * Taps on what is inside, for the recording: which button, tab or switch, as a screen reader
 * names it. Only looks at the touches, takes none of them; nothing outside a recording.
 */
@Composable
fun Modifier.recordTaps(window: Boolean = false): Modifier {
    val state by ReportRecorder.state.collectAsStateWithLifecycle()
    if (state !is ReportRecorder.State.On) return this
    val view = LocalView.current
    val place = remember { arrayOfNulls<LayoutCoordinates>(1) }
    return this.onGloballyPositioned { place[0] = it }.pointerInput(view) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            var last = down
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                last = change
                if (!change.pressed) break
            }
            if (last.pressed) return@awaitEachGesture
            val at = (place[0]?.takeIf { it.isAttached }?.positionInRoot() ?: Offset.Zero) + down.position
            val what = when {
                (last.position - down.position).getDistance() > viewConfiguration.touchSlop -> "Жест"
                last.uptimeMillis - down.uptimeMillis >= viewConfiguration.longPressTimeoutMillis -> "Удержание"
                else -> "Нажатие"
            }
            val x = (100 * at.x / view.width.coerceAtLeast(1)).toInt()
            val y = (100 * at.y / view.height.coerceAtLeast(1)).toInt()
            val label = (view as? RootForTest)?.let { root ->
                root.semanticsOwner.getAllSemanticsNodes(mergingEnabled = true)
                    .filter { it.boundsInRoot.contains(at) && it.config.touchable() }
                    .minByOrNull { it.boundsInRoot.run { width * height } }
                    ?.config?.let { TapLabel.of(it, ReportRecorder.screen) }
            }
            ReportRecorder.event("$what${if (window) " в окне" else ""}: ${label ?: "—"} ($x %, $y %)")
        }
    }
}

private fun SemanticsConfiguration.touchable() =
    contains(SemanticsActions.OnClick) || contains(SemanticsProperties.ToggleableState) || contains(SemanticsActions.SetText) || contains(SemanticsActions.SetProgress)

internal object TapLabel {
    private const val MAX = 60

    /** «Обход» names the installed apps and the sites: there only the tabs and the choices are named. */
    fun of(config: SemanticsConfiguration, screen: String): String {
        if (config.contains(SemanticsActions.SetText)) return "поле ввода"
        val role = config.getOrNull(SemanticsProperties.Role)
        val named = if (screen == BYPASS) role == Role.Tab || role == Role.RadioButton else role != null
        if (!named) return "элемент списка"
        val name = config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString(" ")?.takeIf { it.isNotBlank() }
            ?: config.getOrNull(SemanticsProperties.Text)?.joinToString(" ") { it.text }.orEmpty()
        return "«" + name.replace('\n', ' ').take(MAX) + "»"
    }

    const val BYPASS = "Обход"
}

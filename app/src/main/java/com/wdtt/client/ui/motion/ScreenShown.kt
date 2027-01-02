package com.wdtt.client.ui.motion

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.repeatOnLifecycle

/**
 * Whether the screen this is on is in view. The four screens of the tab strip stay composed
 * once they are made, so a tab opens as it was left, at once, instead of being made again
 * and passing from default values to the saved ones in front of the user. A screen out of
 * view keeps its state but stops its endless animations and what it does «on opening».
 */
val LocalScreenShown = compositionLocalOf { true }

/**
 * An endless animation from [from] to [to] (as `rememberInfiniteTransition().animateFloat`)
 * that runs only while its screen is in view and it is [active] (something on screen shows
 * it). Decorative loops rest at [from] in simple mode. Read the value while drawing, not in
 * composition: read there, it composes its reader again in every frame.
 */
@Composable
fun loopWhileShown(
    periodMs: Int,
    label: String,
    from: Float = 0f,
    to: Float = 1f,
    easing: Easing = LinearEasing,
    repeat: RepeatMode = RepeatMode.Restart,
    active: Boolean = true,
): State<Float> =
    if (active && LocalScreenShown.current && !com.wdtt.client.ui.LocalSimpleMode.current) {
        rememberInfiniteTransition(label).animateFloat(from, to, infiniteRepeatable(tween(periodMs, easing = easing), repeat), label)
    } else {
        remember(from) { mutableFloatStateOf(from) }
    }

/**
 * A clock of the interface: calls [tick] every [periodMs] while the app is on screen. A plain
 * `delay` loop goes on after the user leaves the app: with the tunnel up the process lives for
 * days, and every such loop would keep waking it.
 */
suspend fun androidx.lifecycle.Lifecycle.everyWhileVisible(periodMs: () -> Long, tick: suspend () -> Unit) {
    repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
        while (true) {
            tick()
            kotlinx.coroutines.delay(periodMs())
        }
    }
}

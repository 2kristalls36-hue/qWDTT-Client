package com.wdtt.client.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.spring
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.flow.collectLatest

/**
 * «Параллакс» (beta): the background in layers at different depths that move against each
 * other as the phone tilts, as a scene seen through a moving window: the farther, the
 * less and the slower; the nearer, the more and the quicker (see [Parallax.Layer]). The
 * interface itself stays put, so text never swims; the layers move under its frosted
 * cards. The tilt is the change from the way the phone is held (see TiltFilter): held
 * still at any angle, everything comes back to its place.
 *
 * The phone's tilt while the parallax is on; null while it is off (also with the system's
 * animations off and in battery saver).
 */
val LocalParallax = staticCompositionLocalOf<State<Offset>?> { null }

object Parallax {
    /**
     * One layer: how far it moves at the whole tilt ([depthDp]) and how it follows the
     * tilt (a spring: [stiffness] — how quickly, [damping] — 1 settles without swinging,
     * less swings a little past and back, as something light).
     */
    class Layer(val depthDp: Float, val stiffness: Float, val damping: Float)

    /** Far: the wide glows. Little and slow, it catches up with the hand last. */
    val FAR = Layer(depthDp = 6f, stiffness = 28f, damping = 1f)
    /** Middle: the grid of dots. */
    val MID = Layer(depthDp = 14f, stiffness = 110f, damping = 0.9f)
    /** Near: the large soft lights out of focus. Much and quick, with a light swing. */
    val NEAR = Layer(depthDp = 30f, stiffness = 380f, damping = 0.72f)

    /**
     * Where a layer [depth] dp behind the screen moves for [tilt]: downhill. With the left
     * edge lowered (tilt.x > 0) downhill is to the left; with the top edge lowered
     * (tilt.y < 0), up.
     */
    fun shift(tilt: Offset, depth: Float): Offset = Offset(-tilt.x * depth, tilt.y * depth)
}

/**
 * Where [layer] is now, in dp, following the phone's [tilt] on its own spring (zero, and
 * back there smoothly, while the parallax is off).
 */
@Composable
fun rememberParallaxShift(tilt: State<Offset>?, layer: Parallax.Layer): State<Offset> {
    val shift = remember(layer) { Animatable(Offset.Zero, Offset.VectorConverter) }
    val spec = remember(layer) { spring<Offset>(dampingRatio = layer.damping, stiffness = layer.stiffness) }
    LaunchedEffect(tilt, layer) {
        if (tilt == null) {
            shift.animateTo(Offset.Zero, spec)
            return@LaunchedEffect
        }
        // Each new reading retargets the spring from where it is, keeping its speed.
        snapshotFlow { tilt.value }.collectLatest { t -> shift.animateTo(Parallax.shift(t, layer.depthDp), spec) }
    }
    return shift.asState()
}

/** Moves this layer by [shift] (dp; see [rememberParallaxShift]). */
fun Modifier.parallaxShift(shift: State<Offset>): Modifier = graphicsLayer {
    val s = shift.value
    translationX = s.x * density
    translationY = s.y * density
}

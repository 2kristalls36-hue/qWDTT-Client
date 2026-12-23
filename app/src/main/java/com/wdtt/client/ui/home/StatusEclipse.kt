package com.wdtt.client.ui.home

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.wdtt.client.lite.StageView
import com.wdtt.client.ui.motion.powerSaveOn
import com.wdtt.client.ui.theme.LevelLook
import com.wdtt.client.ui.theme.isDarkSurface

/**
 * How much of the ring by the status is lit, 0..1: as many parts as the counter says («4 из 7»),
 * all of it once connected, paused or waiting ([notice]: a limit of VK). A stage that failed keeps
 * the light where it stopped. Off — nothing: only a thin crescent, as at the button.
 */
internal fun statusReach(state: TunnelUiState, stage: StageView?, notice: Boolean = false): Float = when {
    stage != null -> ((stage.index + 1f) / stage.total.coerceAtLeast(1)).coerceIn(0f, 1f)
    state == TunnelUiState.Off -> 0f
    // The first stage has not been reported yet.
    state == TunnelUiState.Connecting && !notice -> 0.1f
    else -> 1f
}

/**
 * The connect button in small by the words of the status, in the normal look (1.6.0, the owner's
 * choice): a disc with light from behind it. Off — a thin crescent; connecting — the light goes
 * round by the stages; connected — all round, on a light ground the disc is filled; weak in a
 * pause, red where a stage failed. It moves only when the state changes.
 */
@Composable
internal fun StatusEclipse(look: LevelLook, state: TunnelUiState, stage: StageView?, notice: Boolean, modifier: Modifier) {
    val scheme = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    val failed = stage?.failed == true
    val instant = reducedMotion() || powerSaveOn()
    fun <T> move(ms: Int): AnimationSpec<T> = if (instant) snap() else tween(ms)

    val target = statusReach(state, stage, notice)
    val reach = animateFloatAsState(target, move(if (target == 0f) 350 else 600), label = "statusReach")
    val crescent = animateFloatAsState(if (target == 0f) 1f else 0f, move(350), label = "statusCrescent")
    // Weak where nothing goes through: a pause, waiting out a limit of VK.
    val waiting = state == TunnelUiState.Paused || (notice && stage == null)
    val strength = animateFloatAsState(if (waiting) 0.5f else 1f, move(300), label = "statusStrength")
    val full = animateFloatAsState(if (state == TunnelUiState.On && !dark) 1f else 0f, move(400), label = "statusDisc")
    val left = animateColorAsState(if (failed) PingColors.Bad else look.left, move(300), label = "statusLeft")
    val near = animateColorAsState(if (failed) PingColors.Bad else look.near, move(300), label = "statusNear")
    val right = animateColorAsState(if (failed) PingColors.Bad else look.right, move(300), label = "statusRight")
    val faint = scheme.outline
    val disc = scheme.surface
    val core = if (look.left == look.right) look.near else look.button
    Canvas(modifier) {
        eclipse(
            // The same colour at both ends: no seam where the circle closes.
            Brush.sweepGradient(listOf(right.value, near.value, left.value, near.value, right.value), center),
            reach.value, crescent.value, strength.value, faint, lerp(disc, core, full.value),
        )
    }
}

private fun DrawScope.eclipse(light: Brush, reach: Float, crescent: Float, strength: Float, faint: Color, disc: Color) {
    val r = 5.dp.toPx()
    val at = Offset(center.x - r, center.y - r)
    val box = Size(r * 2, r * 2)
    fun arc(from: Float, sweep: Float, width: Float, alpha: Float) =
        drawArc(light, from, sweep, false, at, box, alpha, Stroke(width.dp.toPx(), cap = if (sweep < 359f) StrokeCap.Round else StrokeCap.Butt))
    if (reach > 0.001f) for ((width, alpha) in HALO) arc(-90f, 360f * reach, width, alpha * strength)
    if (crescent > 0f) for ((width, alpha) in HALO) arc(-80f, 100f, width, alpha * 0.5f * crescent)
    // The disc hides the light behind it.
    drawCircle(disc, r)
    if (reach < 1f) drawCircle(faint.copy(alpha = 0.35f), r, style = Stroke(1.dp.toPx()))
    if (crescent > 0f) arc(-80f, 100f, 1.6f, 0.8f * crescent)
    if (reach > 0.001f) arc(-90f, 360f * reach, 2f, strength)
}

/**
 * The light round the disc: width in dp and strength of each layer, the widest first. Together
 * they fall off smoothly to nothing 7 dp from the edge; fewer layers were seen as rings.
 */
private val HALO: List<Pair<Float, Float>> = run {
    fun light(from: Float) = 0.42f * (1f - from / 7f).let { it * it }
    (13 downTo 1).map { val half = it / 2f; half * 2f to light(half - 0.25f) - light(half + 0.25f) }
}

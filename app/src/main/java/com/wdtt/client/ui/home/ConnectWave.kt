package com.wdtt.client.ui.home

import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.theme.levelLook

/** The wave of light a connection made sends from the button over the wallpaper. */
internal object ConnectWave {
    /** The middle of the connect button in the window; null while it is not there. */
    var center by mutableStateOf<Offset?>(null)
    /** Radius of its disc as drawn, px: it is not the same on every screen. */
    var disc by mutableFloatStateOf(0f)
    /** Grows with every connection made in front of the user. */
    var count by mutableIntStateOf(0)
        private set

    fun run() { count++ }

    const val MS = 1500
    /** Where the wave is born, of the disc's radius: just behind its edge. */
    private const val FROM = 0.8f
    private val To = 600.dp
    private const val STEPS = 16

    /** Strength at [p] of the way: whole at the button, gone as it leaves the screen. */
    fun strength(p: Float): Float = (1f - p.coerceIn(0f, 1f)) * 0.46f

    /** One ring, [p] 0..1 on its way out from [at]; brightest near its outer edge. */
    fun DrawScope.ring(at: Offset, color: Color, p: Float) {
        val a = strength(p)
        if (a <= 0.004f) return
        val from = disc * FROM
        val r = from + (To.toPx() - from) * p
        val colors = IntArray(STEPS + 1)
        val stops = FloatArray(STEPS + 1)
        for (i in 0..STEPS) {
            val x = i / STEPS.toFloat()
            stops[i] = INNER + (1f - INNER) * x
            // Up to the crest and down again, both eased.
            val s = if (x < CREST) x / CREST else (1f - x) / (1f - CREST)
            colors[i] = color.copy(alpha = a * s * s * (3f - 2f * s)).toArgb()
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isDither = true
            shader = RadialGradient(at.x, at.y, r, colors, stops, Shader.TileMode.CLAMP)
        }
        drawIntoCanvas { it.nativeCanvas.drawCircle(at.x, at.y, r, paint) }
    }

    private const val INNER = 0.3f
    private const val CREST = 0.66f
}

/** The wave over the wallpaper, under everything else. Nothing is drawn between the waves. */
@Composable
internal fun ConnectWaveLayer(modifier: Modifier = Modifier) {
    val look = levelLook() ?: return
    val p = remember { Animatable(1f) }
    // Only a new one: a layer made again (another theme) does not repeat the last.
    val before = remember { ConnectWave.count }
    LaunchedEffect(ConnectWave.count) {
        if (ConnectWave.count == before) return@LaunchedEffect
        p.snapTo(0f)
        p.animateTo(1f, tween(ConnectWave.MS, easing = CubicBezierEasing(0.2f, 0.6f, 0.4f, 1f)))
    }
    val going by remember { derivedStateOf { p.value < 1f } }
    if (going) Canvas(modifier) {
        val at = ConnectWave.center ?: return@Canvas
        with(ConnectWave) { ring(at, look.near, p.value) }
    }
}

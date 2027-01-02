package com.wdtt.client.ui.profiles

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.wdtt.client.ConnectionProfile
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.components.surface.ArdttBottomSheet
import com.wdtt.client.ui.home.PageHeader
import com.wdtt.client.ui.motion.Haptic
import com.wdtt.client.ui.motion.LocalAppHaptics
import com.wdtt.client.ui.motion.hapticClick
import kotlin.math.*

private val spectrum = Brush.sweepGradient(
    listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
)

/** The rainbow is always visible. The centre shows the last custom choice. */
@Composable
internal fun PaletteButtonFace(selected: Color?) {
    Box(Modifier.size(30.dp).background(spectrum, CircleShape), contentAlignment = Alignment.Center) {
        Box(Modifier.size(20.dp).background(MaterialTheme.colorScheme.surface, CircleShape),
            contentAlignment = Alignment.Center) {
            if (selected != null) Box(Modifier.size(16.dp).background(selected, CircleShape))
        }
    }
}

@Composable
internal fun ProfileColorSheet(profile: ConnectionProfile, onBack: () -> Unit, onChoose: (Int) -> Unit) {
    val haptics = LocalAppHaptics.current
    val initial = remember(profile.tint) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(profileColor(profile.tint).toArgb(), it) }
    }
    var hue by rememberSaveable { mutableFloatStateOf(initial[0]) }
    var saturation by rememberSaveable { mutableFloatStateOf(initial[1]) }
    var brightness by rememberSaveable { mutableFloatStateOf(initial[2]) }
    val color = Color.hsv(hue, saturation, brightness)
    val draft = profile.copy(tint = color.toArgb())
    val ink = profileInk(draft, MaterialTheme.colorScheme.surface)
    val controls: @Composable () -> Unit = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ProfileMark(draft, showPin = false, tint = ink)
                Text(draft.homeTitle(), Modifier.weight(1f), color = ink, style = MaterialTheme.typography.titleMedium)
                Box(Modifier.size(30.dp).background(color, CircleShape))
            }
            Text("Яркость", style = MaterialTheme.typography.titleSmall)
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(10.dp)
                    .background(Brush.horizontalGradient(listOf(Color.Black, Color.hsv(hue, saturation, 1f))), CircleShape))
                Slider(value = brightness, onValueChange = {
                    if ((brightness * 10).roundToInt() != (it * 10).roundToInt()) haptics.perform(Haptic.Detent, .45f)
                    brightness = it
                },
                    modifier = Modifier.semantics { contentDescription = "Яркость цвета" },
                    colors = SliderDefaults.colors(thumbColor = ink, activeTrackColor = Color.Transparent,
                        inactiveTrackColor = Color.Transparent))
            }
            ArdttButton(text = "Выбрать цвет", onClick = hapticClick { onChoose(color.toArgb()) }, modifier = Modifier.fillMaxWidth())
        }
    }
    ArdttBottomSheet(onDismissRequest = onBack, modifier = Modifier.padding(horizontal = 20.dp),
        maxHeightFraction = .94f, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        PageHeader("Свой цвет", onBack)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val wide = maxWidth >= 440.dp
            val wheel: @Composable () -> Unit = {
                ColorWheel(hue, saturation, brightness, Modifier.size(if (wide) 196.dp else 232.dp)) { h, s ->
                    if (colorStop(hue, saturation) != colorStop(h, s)) haptics.perform(Haptic.Detent, .45f)
                    hue = h
                    saturation = s
                }
            }
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
                wheel()
                Box(Modifier.weight(1f)) { controls() }
            } else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                wheel()
                controls()
            }
        }
    }
}

/** Twelve hue stops. Near the white centre a tiny move can cross many hues. */
internal fun colorStop(hue: Float, saturation: Float): Int =
    if (saturation < .15f) -1 else (hue / 30f).roundToInt() % 12

@Composable
private fun ColorWheel(hue: Float, saturation: Float, brightness: Float, modifier: Modifier,
                       choose: (Float, Float) -> Unit) {
    val pick by rememberUpdatedState(choose)
    val currentHue by rememberUpdatedState(hue)
    Canvas(modifier.semantics {
        contentDescription = "Цветовой круг"
        stateDescription = "Оттенок ${hue.roundToInt()}°, насыщенность ${(saturation * 100).roundToInt()} %"
        customActions = listOf(
            CustomAccessibilityAction("Следующий оттенок") { choose((hue + 15f) % 360f, saturation); true },
            CustomAccessibilityAction("Предыдущий оттенок") { choose((hue + 345f) % 360f, saturation); true },
            CustomAccessibilityAction("Увеличить насыщенность") { choose(hue, (saturation + .1f).coerceAtMost(1f)); true },
            CustomAccessibilityAction("Уменьшить насыщенность") { choose(hue, (saturation - .1f).coerceAtLeast(0f)); true },
        )
    }.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown()
            val center = Offset(size.width * .5f, size.height * .5f)
            val radius = min(center.x, center.y) - 12.dp.toPx()
            if ((down.position - center).getDistance() > radius + 12.dp.toPx()) return@awaitEachGesture
            fun update(position: Offset) {
                val delta = position - center
                val distance = delta.getDistance()
                val angle = if (distance < 1f) currentHue else
                    (atan2(delta.y, delta.x) * (180f / PI.toFloat()) + 360f) % 360f
                pick(angle, (distance / radius).coerceIn(0f, 1f))
            }
            down.consume()
            update(down.position)
            drag(down.id) { it.consume(); update(it.position) }
        }
    }) {
        val radius = size.minDimension * .5f - 12.dp.toPx()
        drawCircle(spectrum, radius)
        drawCircle(Brush.radialGradient(listOf(Color.White, Color.White.copy(alpha = 0f)), center, radius), radius)
        drawCircle(Color.Black, radius, alpha = 1f - brightness)
        val angle = hue * PI.toFloat() / 180f
        val handle = center + Offset(cos(angle), sin(angle)) * (saturation * radius)
        drawCircle(Color.Black.copy(alpha = .65f), 10.dp.toPx(), handle, style = Stroke(3.dp.toPx()))
        drawCircle(Color.White, 9.dp.toPx(), handle, style = Stroke(2.dp.toPx()))
        drawCircle(Color.hsv(hue, saturation, brightness), 8.dp.toPx(), handle)
    }
}

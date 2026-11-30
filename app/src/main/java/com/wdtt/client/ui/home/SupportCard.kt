package com.wdtt.client.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LocalCafe
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import com.wdtt.client.ui.components.control.ArdttButton
import com.wdtt.client.ui.theme.isDarkSurface

/**
 * The words of the voluntary support, the same in the settings and in «О приложении».
 * Warmer than the rest of the app by the owner's choice (CLAUDE.md), and still without
 * pressure: an invitation, nothing more.
 */
internal object SupportText {
    const val TITLE = "Кофе для автора"
    // «чашкой кофе» kept on one line: next to the cup the text wraps, and «кофе.» alone looked lost.
    const val BODY = "qWDTT Client бесплатный и делается по вечерам за чашкой\u00A0кофе.\n" +
        "Если приложение пригодилось, можно налить автору ещё одну."
    const val ACTION = "Угостить кофе"
}

/** Coffee colours of the support card: cream and caramel by day, roast by night. */
internal object SupportColors {
    data class Set(
        val container: Color, val label: Color, val body: Color, val button: Color, val onButton: Color,
        /** The cup's inside. */
        val cup: Color,
    )

    val Day = Set(
        container = Color(0xFFFCE6BD),
        label = Color(0xFF8A5A12),
        body = Color(0xFF5E4120),
        button = Color(0xFFA86410),
        onButton = Color.White,
        cup = Color(0xFFFFF7E8),
    )
    val Night = Set(
        container = Color(0xFF3D2F1F),
        label = Color(0xFFF2C27B),
        body = Color(0xFFE6D3BA),
        button = Color(0xFFF0B357),
        onButton = Color(0xFF2B1A05),
        cup = Color(0xFF4E3C28),
    )
}

/** One turn of the steam over the cup, ms. */
internal const val STEAM_MS = 3_600

/**
 * The cup of the support card, as on the cover of the support page: a cup on a saucer
 * and three wisps of steam waving slowly. With animations off in the system the steam
 * stands still.
 */
@Composable
internal fun CoffeeCup(colors: SupportColors.Set, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val moving = remember {
        android.provider.Settings.Global.getFloat(
            context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
        ) > 0f
    }
    val phase = if (moving) {
        rememberInfiniteTransition(label = "steam").animateFloat(
            0f, 1f, infiniteRepeatable(tween(STEAM_MS, easing = LinearEasing)), label = "rise",
        )
    } else {
        remember { mutableFloatStateOf(0.35f) }
    }
    // Decoration only: nothing for TalkBack to read.
    Canvas(modifier.clearAndSetSemantics {}) { drawCoffeeCup(colors, phase.value) }
}

/**
 * The cup in a 56 × 62 box (scaled to the canvas), symmetric about x = 26: three equal
 * wisps of steam waving in step and fading upwards, a round bowl, the handle on the right
 * and the saucer under the bowl. [t] — the steam's wave, 0..1 per turn.
 */
internal fun DrawScope.drawCoffeeCup(c: SupportColors.Set, t: Float) {
    val k = size.width / 56f
    val line = c.label
    val width = 2.4f * k
    val stroke = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val cx = 26f
    // Steam: the same wave for the three wisps, 8 apart, fading towards the top.
    val top = 8f
    val bottom = 23f
    val fade = Brush.verticalGradient(
        listOf(line.copy(alpha = 0f), line.copy(alpha = 0.7f)),
        startY = top * k, endY = bottom * k,
    )
    for (dx in floatArrayOf(-8f, 0f, 8f)) {
        val wisp = Path()
        var y = bottom
        while (y >= top - 0.01f) {
            val x = cx + dx + 1.6f * kotlin.math.sin(((bottom - y) / (bottom - top) + t) * 2.0 * Math.PI).toFloat()
            if (y == bottom) wisp.moveTo(x * k, y * k) else wisp.lineTo(x * k, y * k)
            y -= 0.5f
        }
        drawPath(wisp, fade, style = Stroke(width = 2.2f * k, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    // The bowl: straight sides, a round bottom.
    val bowl = Path().apply {
        moveTo((cx - 16f) * k, 28f * k)
        lineTo((cx + 16f) * k, 28f * k)
        lineTo((cx + 16f) * k, 38f * k)
        cubicTo((cx + 16f) * k, 48f * k, (cx + 9f) * k, 54f * k, cx * k, 54f * k)
        cubicTo((cx - 9f) * k, 54f * k, (cx - 16f) * k, 48f * k, (cx - 16f) * k, 38f * k)
        close()
    }
    drawPath(bowl, c.cup)
    drawPath(bowl, line, style = stroke)
    // The handle: a half ring on the right side.
    drawArc(
        color = line,
        startAngle = -90f,
        sweepAngle = 180f,
        useCenter = false,
        topLeft = Offset((cx + 16f - 6f) * k, 31f * k),
        size = androidx.compose.ui.geometry.Size(12f * k, 12f * k),
        style = stroke,
    )
    // The saucer, centred under the bowl.
    drawLine(line, Offset((cx - 20f) * k, 58f * k), Offset((cx + 20f) * k, 58f * k), strokeWidth = width, cap = StrokeCap.Round)
}

/**
 * The support card at the end of the settings: the same section as the others (name in
 * small capitals, two lines, a button across the card), told apart by its coffee colours
 * and the cup beside the text, steam waving over it. «Угостить кофе» opens the support page in the browser; nothing else asks for it.
 */
@Composable
internal fun SupportCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    val c = if (isDarkSurface()) SupportColors.Night else SupportColors.Day
    Section(SupportText.TITLE, modifier, container = c.container, label = c.label) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(SupportText.BODY, style = MaterialTheme.typography.bodySmall, color = c.body, modifier = Modifier.weight(1f))
            CoffeeCup(c, Modifier.size(width = 60.dp, height = 66.dp))
        }
        ArdttButton(
            text = SupportText.ACTION,
            icon = Icons.Outlined.LocalCafe,
            containerColor = c.button,
            contentColor = c.onButton,
            onClick = {
                haptics.perform(com.wdtt.client.ui.motion.Haptic.Click)
                runCatching { uriHandler.openUri(AboutLinks.DONATE) }
                    .onFailure { android.widget.Toast.makeText(context, "Не удалось открыть ссылку.", android.widget.Toast.LENGTH_SHORT).show() }
            },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

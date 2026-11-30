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
        /** The cup's inside, its heart and the steam. */
        val cup: Color, val heart: Color,
    )

    val Day = Set(
        container = Color(0xFFFCE6BD),
        label = Color(0xFF8A5A12),
        body = Color(0xFF5E4120),
        button = Color(0xFFA86410),
        onButton = Color.White,
        cup = Color(0xFFFFF7E8),
        heart = Color(0xFFE0607E),
    )
    val Night = Set(
        container = Color(0xFF3D2F1F),
        label = Color(0xFFF2C27B),
        body = Color(0xFFE6D3BA),
        button = Color(0xFFF0B357),
        onButton = Color(0xFF2B1A05),
        cup = Color(0xFF4E3C28),
        heart = Color(0xFFFF8FAB),
    )
}

/** One turn of the steam over the cup, ms. */
internal const val STEAM_MS = 3_600

/**
 * The cup of the support card, the same as on the cover of the support page: a cup with
 * a heart on a saucer, and three wisps of steam rising slowly and melting away. With
 * animations off in the system the steam stands still.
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

/** The cup in a 56 × 62 box (scaled to the canvas); [t] — the steam, 0..1 per turn. */
internal fun DrawScope.drawCoffeeCup(c: SupportColors.Set, t: Float) {
    val k = size.width / 56f
    val line = c.label
    val stroke = Stroke(width = 2.4f * k, cap = StrokeCap.Round, join = StrokeJoin.Round)
    // Steam: three wisps, each rising by 8 and fading out, a third of a turn apart.
    for (i in 0..2) {
        val p = (t + i / 3f) % 1f
        val alpha = kotlin.math.sin(p * Math.PI).toFloat() * 0.75f
        val x = (19f + i * 9f) * k
        val y = (22f - p * 8f) * k
        val wisp = Path().apply {
            moveTo(x, y)
            cubicTo(x - 4f * k, y - 3f * k, x + 4f * k, y - 7f * k, x, y - 10f * k)
        }
        drawPath(wisp, line.copy(alpha = alpha), style = Stroke(width = 2f * k, cap = StrokeCap.Round))
    }
    // The cup: a rounded bowl with a handle on the right.
    val bowl = Path().apply {
        moveTo(10f * k, 27f * k)
        lineTo(44f * k, 27f * k)
        lineTo(44f * k, 38f * k)
        cubicTo(44f * k, 49f * k, 37f * k, 55f * k, 27f * k, 55f * k)
        cubicTo(17f * k, 55f * k, 10f * k, 49f * k, 10f * k, 38f * k)
        close()
    }
    drawPath(bowl, c.cup)
    drawPath(bowl, line, style = stroke)
    val handle = Path().apply {
        moveTo(44f * k, 31f * k)
        cubicTo(52f * k, 31f * k, 53f * k, 44f * k, 42.5f * k, 45f * k)
    }
    drawPath(handle, line, style = stroke)
    // The saucer.
    drawLine(line, Offset(6f * k, 59f * k), Offset(48f * k, 59f * k), strokeWidth = 2.4f * k, cap = StrokeCap.Round)
    // A heart on the cup.
    val cx = 27f * k
    val cy = 39f * k
    val heart = Path().apply {
        moveTo(cx, cy + 6f * k)
        cubicTo(cx - 8f * k, cy + 1f * k, cx - 6f * k, cy - 6f * k, cx, cy - 2.5f * k)
        cubicTo(cx + 6f * k, cy - 6f * k, cx + 8f * k, cy + 1f * k, cx, cy + 6f * k)
        close()
    }
    drawPath(heart, c.heart)
}

/**
 * The support card at the end of the settings: the same section as the others (name in
 * small capitals, two lines, a button across the card), told apart by its coffee colours
 * and the cup with a heart beside the text, steam rising over it. «Угостить кофе» opens the support page in the browser; nothing else asks for it.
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

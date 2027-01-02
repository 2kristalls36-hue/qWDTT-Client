package com.wdtt.client.ui.home

import androidx.compose.ui.platform.testTag
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
    const val BODY = "qWDTT Client бесплатный и делается по вечерам за чашкой кофе.\n" +
        "Если приложение пригодилось, можно налить автору ещё одну."
    const val ACTION = "Угостить автора кофе"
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
 * and three wisps of steam rising slowly and melting away in turn. With animations off in
 * the system the steam stands still.
 */
@Composable
internal fun CoffeeCup(colors: SupportColors.Set, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val moving = remember {
        android.provider.Settings.Global.getFloat(
            context.contentResolver, android.provider.Settings.Global.ANIMATOR_DURATION_SCALE, 1f,
        ) > 0f
    }
    // The steam rises only while the settings are in view.
    val phase = if (moving && !com.wdtt.client.ui.LocalSimpleMode.current && com.wdtt.client.ui.motion.LocalScreenShown.current) {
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
 * The cup in a 56 × 62 box (scaled to the canvas), symmetric about x = 26: three wisps
 * of steam, a round bowl, the handle on the right and the saucer under the bowl.
 * [t] — the steam, 0..1 per turn.
 */
internal fun DrawScope.drawCoffeeCup(c: SupportColors.Set, t: Float) {
    val k = size.width / 56f
    val line = c.label
    val width = 2.4f * k
    val stroke = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
    val cx = 26f
    // Steam: three wisps over the bowl rising by 8 and fading out, a third of a turn apart.
    for (i in 0..2) {
        val p = (t + i / 3f) % 1f
        val alpha = kotlin.math.sin(p * Math.PI).toFloat() * 0.75f
        val x = (cx - 9f + i * 9f) * k
        val y = (23f - p * 8f) * k
        val wisp = Path().apply {
            moveTo(x, y)
            cubicTo(x - 4f * k, y - 3f * k, x + 4f * k, y - 7f * k, x, y - 10f * k)
        }
        drawPath(wisp, line.copy(alpha = alpha), style = Stroke(width = 2f * k, cap = StrokeCap.Round))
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
 * and the cup beside the text, steam rising over it. «Угостить автора кофе» opens the support page in the browser; nothing else asks for it.
 */
@Composable
internal fun SupportCard(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val haptics = com.wdtt.client.ui.motion.LocalAppHaptics.current
    val c = if (isDarkSurface()) SupportColors.Night else SupportColors.Day
    Section(SupportText.TITLE, modifier, container = c.container, label = c.label, labeled = false) {
        // The text stands where cup and text centred as one group would put it, so no empty strip
        // is left on the right; the cup sits in the middle between the card's left edge (the
        // button's edge) and the text (owner's choice). On a narrow card the text takes the rest.
        androidx.compose.ui.layout.Layout(
            content = {
                CoffeeCup(c, Modifier.testTag("coffeeCup").size(width = 60.dp, height = 66.dp))
                SupportBody(c)
            },
            modifier = Modifier.fillMaxWidth(),
        ) { measurables, constraints ->
            val gap = 16.dp.roundToPx()
            val cup = measurables[0].measure(constraints.copy(minWidth = 0, minHeight = 0))
            val text = measurables[1].measure(
                constraints.copy(minWidth = 0, minHeight = 0, maxWidth = (constraints.maxWidth - cup.width - gap).coerceAtLeast(0)),
            )
            val width = constraints.maxWidth
            val height = maxOf(cup.height, text.height)
            val textX = ((width - cup.width - gap - text.width) / 2 + cup.width + gap)
                .coerceIn(cup.width + gap, (width - text.width).coerceAtLeast(cup.width + gap))
            val cupX = (textX / 2 - cup.width / 2).coerceAtLeast(0)
            layout(width, height) {
                cup.place(cupX, (height - cup.height) / 2)
                text.place(textX, (height - text.height) / 2)
            }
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

@Composable
private fun SupportBody(c: SupportColors.Set) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionLabel(SupportText.TITLE, c.label)
        // Balanced lines: both sentences break into lines of about one length.
        // A paragraph of several lines takes the whole width it is offered, so the
        // text reports the width of its widest line: then the group can be centred.
        var widest by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
        Text(
            SupportText.BODY,
            onTextLayout = { r ->
                widest = (0 until r.lineCount).maxOf { kotlin.math.ceil(r.getLineRight(it) - r.getLineLeft(it)).toInt() }
            },
            modifier = Modifier.layout { measurable, constraints ->
                val p = measurable.measure(constraints)
                val w = if (widest in 1..p.width) widest else p.width
                layout(w, p.height) { p.place(0, 0) }
            },
            style = MaterialTheme.typography.bodySmall.copy(
                lineBreak = androidx.compose.ui.text.style.LineBreak(
                    strategy = androidx.compose.ui.text.style.LineBreak.Strategy.Balanced,
                    strictness = androidx.compose.ui.text.style.LineBreak.Strictness.Normal,
                    wordBreak = androidx.compose.ui.text.style.LineBreak.WordBreak.Default,
                ),
            ),
            color = c.body,
        )
    }
}

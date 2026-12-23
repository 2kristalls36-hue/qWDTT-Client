package com.wdtt.client.ui.theme

import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import com.wdtt.client.ui.components.surface.lightCard
import kotlin.math.pow

/**
 * Single source of truth for "is this surface dark?" and for the fills derived
 * from that answer.
 *
 * Before, four different rules coexisted — `luminance() < 0.22f` on the
 * background, `isSystemInDarkTheme()`, and two inline copies of the card
 * fill lerp — so a forced light theme on a dark system produced mismatched
 * chrome. Everything now routes through [isDark].
 */
object ArdttSurface {
    /** A background below this luminance is treated as dark chrome. */
    const val DarkThreshold = 0.22f

    /** A container above this luminance needs dark content on top. */
    const val LightContainerThreshold = 0.56f

    /** Content color over a light container. */
    val DarkContent = Color(0xFF1C1B1A)

    /** Content color over a dark container. */
    val LightContent = Color(0xFFF6FAFF)

    /** Secondary content over a light container. */
    val MutedDarkContent = Color(0xFF3A4A5F)

    /** Secondary content over a dark container. */
    val MutedLightContent = Color(0xFFD6E2F0)

    /** Secondary content over the illustrated wallpaper. */
    val SoftLightContent = Color(0xFFE5EDF8)

    /** Mix of `surface` into `surfaceVariant` used by every card fill. */
    private const val CardTintDark = 0.10f
    private const val CardTintLight = 0.28f

    /** Mix used by translucent floating chrome. */
    private const val ShellTintLight = 0.48f

    /** Opacity of translucent floating chrome. */
    const val ShellAlphaDark = 0.88f
    const val ShellAlphaLight = 0.96f

    fun isDark(background: Color): Boolean = background.luminance() < DarkThreshold

    /** WCAG relative luminance of an opaque sRGB color. */
    fun relativeLuminance(color: Color): Float {
        fun lin(c: Float): Float {
            val v = c.coerceIn(0f, 1f)
            return if (v <= 0.04045f) v / 12.92f else ((v + 0.055f) / 1.055f).pow(2.4f)
        }
        return 0.2126f * lin(color.red) + 0.7152f * lin(color.green) + 0.0722f * lin(color.blue)
    }

    fun contrastRatio(foreground: Color, background: Color): Float {
        val composed = compositeOver(foreground, background)
        val l1 = relativeLuminance(composed)
        val l2 = relativeLuminance(background.copy(alpha = 1f))
        val lighter = maxOf(l1, l2)
        val darker = minOf(l1, l2)
        return (lighter + 0.05f) / (darker + 0.05f)
    }

    fun compositeOver(source: Color, destination: Color): Color {
        val a = source.alpha
        if (a >= 1f) return source.copy(alpha = 1f)
        val outA = a + destination.alpha * (1f - a)
        if (outA <= 0f) return Color.Transparent
        fun ch(s: Float, d: Float): Float = (s * a + d * destination.alpha * (1f - a)) / outA
        return Color(
            red = ch(source.red, destination.red),
            green = ch(source.green, destination.green),
            blue = ch(source.blue, destination.blue),
            alpha = outA,
        )
    }

    const val TextContrastMin = 4.5f

    /** [color] as text on [background]: moved towards white or black only as far as it takes to be read. */
    fun readable(color: Color, background: Color, min: Float = TextContrastMin): Color {
        val end = if (relativeLuminance(background) < 0.18f) Color.White else Color.Black
        var step = 0
        var out = color
        while (step < 10 && contrastRatio(out, background) < min) {
            step++
            out = androidx.compose.ui.graphics.lerp(color, end, step / 10f)
        }
        return out
    }

    fun contentColorOn(
        container: Color,
        darkContent: Color = DarkContent,
        lightContent: Color = LightContent,
    ): Color {
        val darkRatio = contrastRatio(darkContent, container)
        val lightRatio = contrastRatio(lightContent, container)
        val darkOk = darkRatio >= TextContrastMin
        val lightOk = lightRatio >= TextContrastMin
        return when {
            darkOk && !lightOk -> darkContent
            lightOk && !darkOk -> lightContent
            else -> if (darkRatio >= lightRatio) darkContent else lightContent
        }
    }

    fun mutedContentColorOn(container: Color): Color = contentColorOn(
        container = container,
        darkContent = MutedDarkContent,
        lightContent = MutedLightContent,
    )

    fun cardContainerColor(surface: Color, surfaceVariant: Color, dark: Boolean): Color =
        lerp(surface, surfaceVariant, if (dark) CardTintDark else CardTintLight)

    fun shellContainerColor(surface: Color, surfaceVariant: Color, dark: Boolean): Color =
        if (dark) {
            surface.copy(alpha = ShellAlphaDark)
        } else {
            lerp(surface, surfaceVariant, ShellTintLight).copy(alpha = ShellAlphaLight)
        }

    /** Flat in both themes. The contour border is the card edge. */
    @Suppress("UNUSED_PARAMETER")
    fun cardShadowElevation(dark: Boolean): Dp = ArdttElevation.None

    /** Log surfaces use the same flat card. */
    @Suppress("UNUSED_PARAMETER")
    fun terminalShadowElevation(dark: Boolean): Dp = ArdttElevation.None
}

/** True when the active color scheme renders dark chrome. */
@Composable
@ReadOnlyComposable
fun isDarkSurface(): Boolean = ArdttSurface.isDark(MaterialTheme.colorScheme.background)

/** Default fill of a section / compact card under the active scheme. */
@Composable
@ReadOnlyComposable
fun cardContainerColor(): Color {
    val colors = MaterialTheme.colorScheme
    return ArdttSurface.cardContainerColor(
        surface = colors.surface,
        surfaceVariant = colors.surfaceVariant,
        dark = ArdttSurface.isDark(colors.background),
    )
}

/**
 * Fill of the cards that were white (power card, app and site rows): in the light
 * theme the same card tone as every other card, a shade darker than the page; in the
 * dark theme the surface as before.
 */
@Composable
@ReadOnlyComposable
fun liteCardColor(): Color {
    val c = MaterialTheme.colorScheme
    val dark = isDarkSurface()
    // Dark, the normal look: what its see-through card comes to over the page (the lenses bend an
    // opaque picture). On a light ground the glass keeps its own tint: on a white card it would not show.
    if (dark && !com.wdtt.client.ui.LocalSimpleMode.current) return com.wdtt.client.ui.components.surface.lightCardOver(c.background)
    return if (dark) c.surface else c.surfaceVariant
}

/**
 * A card over the app background, as frosted glass: its fill lets the background's glows
 * show through a little (so the cards take on the colour of the page and, with
 * «Параллакс», the page moves under them), a soft sheen comes down from its top and a
 * fine edge is lit along the top and fades towards the bottom. [glass] 0..1 takes it back
 * to a plain opaque card ([fill] as is, no sheen or edge): a card of its own colour, as
 * the support card, passes 0.
 *
 * Without a [fill] it is the usual card: in the normal mode without contour and grey fill
 * (see lightCard), in the simple one as described above.
 */
@Composable
fun Modifier.liteCard(
    shape: androidx.compose.ui.graphics.Shape,
    fill: Color = Color.Unspecified,
    glass: Float = 1f,
): Modifier {
    if (fill == Color.Unspecified) {
        if (com.wdtt.client.ui.LocalSimpleMode.current) return liteCard(shape, liteCardColor(), glass)
        return clip(shape).lightCard(shape)
    }
    val dark = isDarkSurface()
    val g = glass.coerceIn(0f, 1f)
    val base = fill.copy(alpha = fill.alpha * (1f - g * (if (dark) 0.22f else 0.30f)))
    var m = this.clip(shape).background(base)
    if (g > 0f) {
        m = m
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Color.White.copy(alpha = g * (if (dark) 0.05f else 0.38f)),
                    0.55f to Color.Transparent,
                ),
            )
            .border(
                1.dp,
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(
                        Color.White.copy(alpha = g * (if (dark) 0.15f else 0.95f)),
                        Color.White.copy(alpha = g * (if (dark) 0.03f else 0.30f)),
                    ),
                ),
                shape,
            )
    }
    return m
}

/**
 * [liteCard] of a colour that follows a finger: [fill] and [glass] are read while drawing, so a
 * new shade in every frame does not compose the card and what lies in it again.
 */
@Composable
fun Modifier.liteCard(
    shape: androidx.compose.ui.graphics.Shape,
    fill: () -> Color,
    glass: () -> Float,
): Modifier {
    val dark = isDarkSurface()
    return this.clip(shape).drawBehind {
        val g = glass().coerceIn(0f, 1f)
        val color = fill()
        drawRect(color.copy(alpha = color.alpha * (1f - g * (if (dark) 0.22f else 0.30f))))
        if (g > 0f) drawRect(
            androidx.compose.ui.graphics.Brush.verticalGradient(
                0f to Color.White.copy(alpha = if (dark) 0.05f else 0.38f),
                0.55f to Color.Transparent,
            ),
            alpha = g,
        )
    }.fadingEdge(
        shape,
        androidx.compose.ui.graphics.Brush.verticalGradient(
            listOf(
                Color.White.copy(alpha = if (dark) 0.15f else 0.95f),
                Color.White.copy(alpha = if (dark) 0.03f else 0.30f),
            ),
        ),
        glass,
    )
}

/** An edge 1 dp wide over the content of a card clipped to [shape], its strength read while drawing. */
fun Modifier.fadingEdge(
    shape: androidx.compose.ui.graphics.Shape,
    brush: androidx.compose.ui.graphics.Brush,
    alpha: () -> Float,
): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    // Twice as wide: the outer half falls outside the shape, which the card is clipped to.
    val stroke = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx())
    onDrawWithContent {
        drawContent()
        val a = alpha().coerceIn(0f, 1f)
        if (a > 0f) drawOutline(outline, brush, alpha = a, style = stroke)
    }
}

/** Something recessed inside such a card (slider track, icon placeholder). */
@Composable
@ReadOnlyComposable
fun liteInsetColor(): Color {
    val c = MaterialTheme.colorScheme
    return if (isDarkSurface()) c.surfaceVariant else androidx.compose.ui.graphics.lerp(c.surfaceVariant, c.outline, 0.18f)
}

/** Default shadow of a section / compact card. Cards are flat. */
@Composable
@ReadOnlyComposable
fun cardShadowElevation(): Dp = ArdttSurface.cardShadowElevation(isDarkSurface())

/** Shadow of a terminal/log surface. Same flat card as the rest. */
@Composable
@ReadOnlyComposable
fun terminalShadowElevation(): Dp =
    ArdttSurface.terminalShadowElevation(isDarkSurface())

/** Dialog fill: the same as of the other sheets. */
@Composable
@ReadOnlyComposable
fun dialogContainerColor(): Color = sheetContainerColor()

/** Modal sheet fill under the active Material color scheme. */
@Composable
@ReadOnlyComposable
fun sheetContainerColor(): Color = MaterialTheme.colorScheme.surface

/** Status text/chip accent on the current surface (not the chip fill). */
@Composable
@ReadOnlyComposable
fun connectedStatusColor(): Color = ArdttColors.connectedForeground(isDarkSurface())

/** Warning text/chip accent on the current surface (not the chip fill). */
@Composable
@ReadOnlyComposable
fun warningStatusColor(): Color = ArdttColors.warningForeground(isDarkSurface())

/** Fill of a selected segmented control, shared by the choice chips. */
@Composable
@ReadOnlyComposable
fun selectedControlContainer(darkAlpha: Float = ArdttAlpha.Fill): Color {
    val colors = MaterialTheme.colorScheme
    val look = levelLook()
    return if (isDarkSurface()) {
        mainColor().copy(alpha = darkAlpha)
    } else if (look != null) {
        lerp(colors.surface, look.soft.copy(alpha = 1f), 0.16f).copy(alpha = ArdttAlpha.Strong)
    } else {
        lerp(colors.primaryContainer, colors.surface, ArdttAlpha.Fill)
            .copy(alpha = ArdttAlpha.Strong)
    }
}

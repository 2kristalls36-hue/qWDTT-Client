package com.wdtt.client.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.ui.LocalSimpleMode
import com.wdtt.client.ui.festive.GarlandColors
import com.wdtt.client.ui.festive.garlandAccent
import com.wdtt.client.ui.home.maximumAccent

/**
 * What the normal look takes from the power level (the owner's choice, 1.6.0): one colour for
 * headings, buttons and links, and the light that shows what is on or main. The simple mode
 * has none of it: grey, flat and with the blue of the theme.
 */
@Immutable
internal data class LevelLook(
    /** Light from behind an edge: close to it, and spreading on its left and right. */
    val near: Color,
    val left: Color,
    val right: Color,
    /** Links, icons, labels of soft buttons: reads on a card and on [soft] (4.5:1 and more). */
    val main: Color,
    val onMain: Color,
    /** The heading of a screen when it is not of one colour (the neon of the maximum level). */
    val heading: List<Color>?,
    /** The fill of the main button. */
    val button: Color,
    val onButton: Color,
    /** The fill of a secondary button, over whatever lies under it. */
    val soft: Color,
) {
    companion object {
        private const val SOFT = 0.12f

        private fun flat(light: Color, main: Color, onMain: Color, button: Color, onButton: Color) =
            LevelLook(light, light, light, main, onMain, null, button, onButton, light.copy(alpha = SOFT))

        fun of(level: PowerLevel, dark: Boolean, festive: Boolean): LevelLook = when (level) {
            PowerLevel.Stable -> if (dark) {
                Color(0xFFA8D0FF).let { flat(it, it, Color(0xFF0B355D), it, Color(0xFF0B355D)) }
            } else {
                Color(0xFF1565C0).let { flat(it, it, Color.White, it, Color.White) }
            }
            PowerLevel.Balanced -> if (dark) {
                Color(0xFF4ADE80).let { flat(it, it, Color(0xFF08131F), it, Color(0xFF08131F)) }
            } else {
                // The green of the level is too light for text and under white labels: a deeper one there.
                flat(Color(0xFF1B9E45), Color(0xFF147533), Color.White, Color(0xFF147533), Color.White)
            }
            PowerLevel.Maximum -> if (festive) {
                // New Year: the lights of the garland and its gold.
                val gold = if (dark) garlandAccent(true) else Color(0xFF875900)
                LevelLook(
                    near = garlandAccent(dark), left = GarlandColors[0], right = GarlandColors[2],
                    main = gold, onMain = if (dark) Color(0xFF241A00) else Color.White, heading = null,
                    button = gold,
                    onButton = if (dark) Color(0xFF241A00) else Color.White, soft = gold.copy(alpha = SOFT),
                )
            } else {
                // The northern lights: teal nearest, violet and green at the sides.
                LevelLook(
                    near = if (dark) Color(0xFF1FD6C8) else Color(0xFF12B5B0),
                    left = if (dark) Color(0xFF8F63FF) else Color(0xFF7A4DFF),
                    right = if (dark) Color(0xFF3BE58C) else Color(0xFF25C274),
                    main = if (dark) Color(0xFFB9B4FF) else Color(0xFF4F38DC),
                    onMain = if (dark) Color(0xFF14102A) else Color.White,
                    heading = if (dark) listOf(Color(0xFFA995FF), Color(0xFF4BE0C4)) else listOf(Color(0xFF5B34E0), Color(0xFF0B7A78)),
                    button = Color(0xFF5740E6), onButton = Color.White,
                    soft = maximumAccent(dark, festive = false).copy(alpha = if (dark) 0.20f else SOFT),
                )
            }
        }
    }
}

/** Given by AppRoot for the level chosen; the level does not change while another screen or a sheet is open. */
internal val LocalLevelLook = compositionLocalOf<LevelLook?> { null }

/** The look of the normal mode; null in the simple one. Outside the app — of the calm blue level. */
@Composable
@ReadOnlyComposable
internal fun levelLook(): LevelLook? =
    if (LocalSimpleMode.current) null
    else LocalLevelLook.current ?: LevelLook.of(PowerLevel.Stable, isDarkSurface(), festive = false)

/** Links, icons and small accents: the colour of the level, in the simple mode the blue of the theme. */
@Composable
@ReadOnlyComposable
internal fun mainColor(): Color = levelLook()?.main ?: MaterialTheme.colorScheme.primary

/** A soft plate under [mainColor]. */
@Composable
@ReadOnlyComposable
internal fun mainSoftColor(): Color = levelLook()?.soft ?: MaterialTheme.colorScheme.primaryContainer

/** The heading of a screen: of one colour, or with the neon of the maximum level. */
internal fun TextStyle.levelHeading(look: LevelLook?): TextStyle =
    look?.heading?.let { copy(brush = Brush.linearGradient(it)) } ?: this

/**
 * What Material paints by itself (text fields, indicators, text buttons) in the colour of the
 * level. Only for a sheet: a new scheme composes everything under it again, and the level
 * cannot change while a sheet is open.
 */
@Composable
internal fun LevelTheme(content: @Composable () -> Unit) {
    val look = levelLook()
    if (look == null) content() else MaterialTheme(
        colorScheme = MaterialTheme.colorScheme.copy(primary = look.main, onPrimary = look.onMain),
        content = content,
    )
}

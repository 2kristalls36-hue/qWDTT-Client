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
import com.wdtt.client.ui.home.Neon

/**
 * What the normal look takes from the power level (the owner's choice, 1.5.2): one colour for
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
    /** The main button: from [button] at the top to [buttonLow] at the bottom. */
    val button: Color,
    val buttonLow: Color,
    val onButton: Color,
    /** The fill of a secondary button, over whatever lies under it. */
    val soft: Color,
) {
    companion object {
        private const val SOFT = 0.12f

        private fun flat(light: Color, main: Color, onMain: Color, button: Color, buttonLow: Color, onButton: Color) =
            LevelLook(light, light, light, main, onMain, null, button, buttonLow, onButton, light.copy(alpha = SOFT))

        fun of(level: PowerLevel, dark: Boolean, festive: Boolean): LevelLook = when (level) {
            PowerLevel.Stable -> if (dark) {
                Color(0xFFA8D0FF).let { flat(it, it, Color(0xFF0B355D), it, Color(0xFFBCDBFF), Color(0xFF0B355D)) }
            } else {
                Color(0xFF1565C0).let { flat(it, it, Color.White, it, Color(0xFF1C70CE), Color.White) }
            }
            PowerLevel.Balanced -> if (dark) {
                Color(0xFF4ADE80).let { flat(it, it, Color(0xFF08131F), it, Color(0xFF6BE899), Color(0xFF08131F)) }
            } else {
                // The green of the level is too light for text and under white labels: a deeper one there.
                flat(Color(0xFF1B9E45), Color(0xFF147533), Color.White, Color(0xFF147533), Color(0xFF188239), Color.White)
            }
            PowerLevel.Maximum -> if (festive) {
                // New Year: the lights of the garland and its gold.
                val gold = if (dark) garlandAccent(true) else Color(0xFF875900)
                LevelLook(
                    near = garlandAccent(dark), left = GarlandColors[0], right = GarlandColors[2],
                    main = gold, onMain = if (dark) Color(0xFF241A00) else Color.White, heading = null,
                    button = gold, buttonLow = if (dark) Color(0xFFFFD777) else Color(0xFF936100),
                    onButton = if (dark) Color(0xFF241A00) else Color.White, soft = gold.copy(alpha = SOFT),
                )
            } else {
                val neon = if (dark) Neon.Dark else Neon.Light
                LevelLook(
                    near = if (dark) neon[1] else neon[3], left = neon[0], right = neon[2],
                    main = if (dark) Color(0xFFE8B8FF) else Color(0xFF6A1FD0),
                    onMain = if (dark) Color(0xFF2A0B45) else Color.White,
                    // On a light ground the pink end is too weak for letters: a deeper one.
                    heading = if (dark) listOf(neon[0], neon[2]) else listOf(Color(0xFF7A1FE0), Color(0xFFC3179F)),
                    button = Color(0xFF5B45F5), buttonLow = Color(0xFF7A3CF6), onButton = Color.White,
                    soft = Color(0xFF8A4DFF).copy(alpha = if (dark) 0.20f else SOFT),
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

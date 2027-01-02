package com.wdtt.client.ui.home

import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.lite.SubscriptionTone

/**
 * The colours of the maximum level — «northern lights» since 1.6.2 (the owner's choice): violet,
 * teal and green, flowing in this order. No pink and little blue. The New Year decoration has
 * colours of its own ([com.wdtt.client.ui.festive.GarlandNeon], [Brand], [NeonPanel.Festive]).
 */
internal object Neon {
    /** The light round the button, the fill of the slider: on a light ground and on a dark one. */
    val Light = listOf(Color(0xFF7A4DFF), Color(0xFF10B3B8), Color(0xFF1FC07A), Color(0xFF3CC95F), Color(0xFF14BBA0))
    val Dark = listOf(Color(0xFF8F63FF), Color(0xFF1FC8D6), Color(0xFF2FE096), Color(0xFF5CEB7C), Color(0xFF24DCBE))
    /** Letters and icons: deep ones that read on a light ground, light ones for a dark one. */
    val Deep = listOf(Color(0xFF5F35E8), Color(0xFF0B7F86), Color(0xFF0B8558), Color(0xFF0B7F86))
    val Pale = listOf(Color(0xFF9D7BFF), Color(0xFF2BD0E0), Color(0xFF43E39A), Color(0xFF2BE0CF))
    /** The word on the dark disc while the light behind it is weak. */
    val Letters = Color(0xFFA9F0E4)
    /** The neon of the brand mark (the app icon background): fills of the New Year decoration. */
    val Brand = listOf(Color(0xFFB026FF), Color(0xFF3D5AFE), Color(0xFFFF2BD6))
    val Night = Color(0xFF0C1020)
    val NightRaised = Color(0xFF151A30)
    val NightText = Color(0xFFF4F7FF)
    val NightMuted = Color(0xFFC7D0E6)
    val NightFaint = Color(0xFF8C97B8)
    val NightTrack = Color(0xFF262D4A)
}

/**
 * Colours the maximum level turns the power card and the connect button to: a night panel
 * in the dark theme; in the light theme a light lavender one with dark ink, so the level
 * does not put a black spot on a light screen.
 */
@androidx.compose.runtime.Immutable
internal data class NeonPanel(
    val panel: Color,
    /** Strong text and the progress arc. */
    val ink: Color,
    val muted: Color,
    val faint: Color,
    val track: Color,
    val dark: Boolean,
) {
    companion object {
        val Night = NeonPanel(Neon.Night, Neon.NightText, Neon.NightMuted, Neon.NightFaint, Neon.NightTrack, dark = true)
        val Dawn = NeonPanel(
            panel = Color(0xFFF3F2FF),
            ink = Color(0xFF5B3BE6),
            muted = Color(0xFF4C4468),
            faint = Color(0xFF7E7799),
            track = Color(0xFFDFDDFB),
            dark = false,
        )
        /** [Dawn] of the New Year decoration, as it was before the northern lights. */
        val Festive = Dawn.copy(panel = Color(0xFFF7F2FF), ink = Color(0xFF6A1FD0), track = Color(0xFFE6DCFB))
    }
}

@Composable
internal fun neonPanel(): NeonPanel = when {
    com.wdtt.client.ui.theme.isDarkSurface() -> NeonPanel.Night
    com.wdtt.client.ui.festive.LocalFestive.current.active -> NeonPanel.Festive
    else -> NeonPanel.Dawn
}

@androidx.compose.runtime.Immutable
internal data class LevelColors(
    val accent: Color,
    val onAccent: Color,
    val soft: Color,
    val neon: List<Color>,
    /** The same for letters and icons, which need the contrast. */
    val letters: List<Color> = neon,
)

@Composable
internal fun levelColors(level: PowerLevel): LevelColors {
    // The theme in use, not the system one: a light theme over a dark system took the bright
    // green made for a dark ground.
    val dark = com.wdtt.client.ui.theme.isDarkSurface()
    // New Year: the colours of the garland lights take the place of the neon.
    val festive = com.wdtt.client.ui.festive.LocalFestive.current.active
    val neon = if (festive) com.wdtt.client.ui.festive.GarlandNeon else if (dark) Neon.Dark else Neon.Light
    val letters = if (festive) neon else if (dark) Neon.Pale else Neon.Deep
    return when (level) {
        // Stable is the calm blue of the theme, balanced is green.
        // Not from the scheme in use: a sheet of the normal look has the chosen level's there.
        PowerLevel.Stable -> (if (dark) com.wdtt.client.ui.theme.ArdttDarkColorScheme else com.wdtt.client.ui.theme.ArdttLightColorScheme)
            .let { LevelColors(it.primary, it.onPrimary, it.primaryContainer, neon, letters) }
        PowerLevel.Balanced -> if (dark) {
            LevelColors(Color(0xFF4ADE80), Color(0xFF08131F), Color(0xFF173A26), neon, letters)
        } else {
            LevelColors(Color(0xFF1B9E45), Color.White, Color(0xFFD3F2DD), neon, letters)
        }
        PowerLevel.Maximum -> LevelColors(maximumAccent(dark, festive), Neon.NightText, Neon.Night, neon, letters)
    }
}

/**
 * The maximum level as one colour, for figures, arrows, lines and labels. On a light ground
 * the teal of the neon and the yellow of the garland are too weak to read (1.5:1): violet
 * (the owner's choice for the switches) and a deep gold there.
 */
internal fun maximumAccent(dark: Boolean, festive: Boolean): Color = when {
    festive -> com.wdtt.client.ui.festive.garlandAccent(dark)
    dark -> Neon.Pale[3]
    else -> NeonPanel.Dawn.ink
}

/**
 * Accent of switches and of the label under the settings lens: the level accent.
 * [festive] is passed in: AppRoot computes this before it provides LocalFestive.
 */
@Composable
internal fun switchAccent(level: PowerLevel, festive: Boolean): Color =
    if (level == PowerLevel.Maximum) maximumAccent(com.wdtt.client.ui.theme.isDarkSurface(), festive)
    else levelColors(level).accent

/** Ping quality colors, shared by the home chip, the stats tile and the profile sheet. */
internal object PingColors {
    val Good = Color(0xFF22C55E)
    val Mid = Color(0xFFF59E0B)
    val Bad = Color(0xFFEF4444)
    fun of(ms: Long): Color? = when {
        ms <= 0 -> null
        ms < 100 -> Good
        ms < 200 -> Mid
        else -> Bad
    }
}

/** Use the same remaining-time scale in the home button and the profile menu. */
internal object TermColors {
    private val stops = listOf(
        1f to Color(0xFFEF4444),
        3f to Color(0xFFF97316),
        7f to Color(0xFFF59E0B),
        14f to Color(0xFF84CC16),
        30f to Color(0xFF22C55E),
    )

    /** No end date: blue, a colour the scale of days never has (the owner's choice). */
    val Endless = Color(0xFF3B82F6)

    /** null — nothing is known about the subscription. */
    fun of(tone: SubscriptionTone, daysLeft: Long?): Color? = when {
        tone == SubscriptionTone.Unknown -> null
        tone == SubscriptionTone.Expired || tone == SubscriptionTone.Critical -> stops.first().second
        daysLeft == null -> Endless
        else -> at(daysLeft.toFloat())
    }

    /** Keep the day unit neutral. A term without a day count is a single status word. */
    fun label(text: String, ink: Color?, background: Color): androidx.compose.ui.text.AnnotatedString =
        androidx.compose.ui.text.buildAnnotatedString {
            append(text)
            if (ink != null) {
                val digits = text.takeWhile { it.isDigit() }.length
                val color = com.wdtt.client.ui.theme.ArdttSurface.readable(ink, background)
                addStyle(androidx.compose.ui.text.SpanStyle(color = color), 0, if (digits > 0) digits else text.length)
            }
        }

    private fun at(days: Float): Color {
        val next = stops.indexOfFirst { days <= it.first }
        if (next == 0) return stops.first().second
        if (next < 0) return stops.last().second
        val (from, a) = stops[next - 1]
        val (to, b) = stops[next]
        return androidx.compose.ui.graphics.lerp(a, b, (days - from) / (to - from))
    }
}

/**
 * Speed factor for decorative motion. With the system animation scale at 0
 * («Убрать анимацию») the colors still flow, only slower; one-shot effects are skipped.
 */
@Composable
internal fun rememberMotionScale(): Float {
    val context = LocalContext.current
    return remember {
        val scale = Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
        if (scale == 0f) 0.4f else 1f
    }
}

@Composable
internal fun reducedMotion(): Boolean = rememberMotionScale() < 1f

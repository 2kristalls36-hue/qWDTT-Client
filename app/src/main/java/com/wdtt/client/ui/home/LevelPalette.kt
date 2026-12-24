package com.wdtt.client.ui.home

import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.wdtt.client.lite.PowerLevel
import com.wdtt.client.lite.SubscriptionTone

/** Neon colors of the maximum level, flowing in this order. */
internal object Neon {
    val Light = listOf(Color(0xFFB026FF), Color(0xFF00E5FF), Color(0xFFFF2BD6), Color(0xFF3D5AFE))
    val Dark = listOf(Color(0xFFC04BFF), Color(0xFF00F0FF), Color(0xFFFF3DE0), Color(0xFF5C7CFF))
    val Night = Color(0xFF0C1020)
    val NightRaised = Color(0xFF151A30)
    val NightText = Color(0xFFF4F7FF)
    val NightMuted = Color(0xFFC7D0E6)
    val NightFaint = Color(0xFF8C97B8)
    val NightTrack = Color(0xFF262D4A)
    /** The neon of the brand mark (the app icon background), for fills on a light ground. */
    val Brand = listOf(Color(0xFFB026FF), Color(0xFF3D5AFE), Color(0xFFFF2BD6))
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
            panel = Color(0xFFF7F2FF),
            ink = Color(0xFF6A1FD0),
            muted = Color(0xFF4C4468),
            faint = Color(0xFF7E7799),
            track = Color(0xFFE6DCFB),
            dark = false,
        )
    }
}

@Composable
internal fun neonPanel(): NeonPanel = if (com.wdtt.client.ui.theme.isDarkSurface()) NeonPanel.Night else NeonPanel.Dawn

@androidx.compose.runtime.Immutable
internal data class LevelColors(
    val accent: Color,
    val onAccent: Color,
    val soft: Color,
    val neon: List<Color>,
)

@Composable
internal fun levelColors(level: PowerLevel): LevelColors {
    // The theme in use, not the system one: a light theme over a dark system took the bright
    // green made for a dark ground.
    val dark = com.wdtt.client.ui.theme.isDarkSurface()
    // New Year: the colours of the garland lights take the place of the neon.
    val festive = com.wdtt.client.ui.festive.LocalFestive.current.active
    val neon = if (festive) com.wdtt.client.ui.festive.GarlandNeon else if (dark) Neon.Dark else Neon.Light
    return when (level) {
        // Stable is the calm blue of the theme, balanced is green.
        // Not from the scheme in use: a sheet of the normal look has the chosen level's there.
        PowerLevel.Stable -> (if (dark) com.wdtt.client.ui.theme.ArdttDarkColorScheme else com.wdtt.client.ui.theme.ArdttLightColorScheme)
            .let { LevelColors(it.primary, it.onPrimary, it.primaryContainer, neon) }
        PowerLevel.Balanced -> if (dark) {
            LevelColors(Color(0xFF4ADE80), Color(0xFF08131F), Color(0xFF173A26), neon)
        } else {
            LevelColors(Color(0xFF1B9E45), Color.White, Color(0xFFD3F2DD), neon)
        }
        PowerLevel.Maximum -> LevelColors(maximumAccent(dark, festive), Neon.NightText, Neon.Night, neon)
    }
}

/**
 * The maximum level as one colour, for figures, arrows, lines and labels. On a light ground
 * the cyan of the neon and the yellow of the garland are too weak to read (1.5:1): violet
 * (the owner's choice for the switches) and a deep gold there.
 */
internal fun maximumAccent(dark: Boolean, festive: Boolean): Color = when {
    festive -> com.wdtt.client.ui.festive.garlandAccent(dark)
    dark -> Neon.Dark[1]
    else -> Neon.Light[0]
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

/**
 * The dot of the profile chip: how much of the subscription is left. The colour goes over from
 * green to red without steps, so each day moves it a little.
 */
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

package com.wdtt.client.ui.components.layout

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.wdtt.client.ui.theme.ArdttSize
import com.wdtt.client.ui.theme.ArdttSpacing

/**
 * Bottom-edge geometry shared by the floating tab pill and every sticky CTA.
 * Content scrolls edge-to-edge underneath both. With «Парящая панель» off ([LocalBarDocked])
 * the bar lies flat on the bottom edge and what sits above it joins it as a strip.
 */
object ArdttBottomChrome {
    /** Matches the floating [ArdttNavigationBar] overlay height. */
    val NavZoneHeight: Dp = ArdttSize.NavZone

    /** Air between a sticky CTA and the tab pill. */
    val StickyGap: Dp = ArdttSpacing.TinyPlus

    val ButtonHeight: Dp = ArdttSize.Button

    /**
     * Space the tab pill occupies, system navigation insets included. On a screen the
     * bar is fitted to (gesture navigation, known corners) it sits lower, over the
     * gesture area, and takes only its own height and the gap below it.
     */
    @Composable
    fun navigationReserve(): Dp {
        if (LocalBarDocked.current) return ArdttSize.NavTrack + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        // A wide window: the bar is narrowed to the middle and keeps its usual place (Adaptive).
        val gap = if (Adaptive.wide()) null else LocalScreenShape.current.tabBarGap(ArdttSpacing.SmallPlus, ArdttSize.NavTrack / 2)
        return if (gap != null) {
            ArdttSize.NavTrack + ArdttSpacing.Small + gap
        } else {
            NavZoneHeight + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        }
    }

    /**
     * Side gap of the tab pill. What sits right above the pill (search, sticky buttons)
     * uses the same gap, so both have one width.
     */
    @Composable
    fun barSideGap(): Dp =
        if (LocalBarDocked.current) DockedStripPadding
        else if (Adaptive.wide()) ArdttSpacing.SmallPlus
        else LocalScreenShape.current.tabBarGap(ArdttSpacing.SmallPlus, ArdttSize.NavTrack / 2) ?: ArdttSpacing.SmallPlus

    /** Bottom offset of a sticky CTA sitting above the tab pill (docked: right on the bar). */
    @Composable
    fun stickyBottomPadding(): Dp = navigationReserve() + if (LocalBarDocked.current) 0.dp else StickyGap

    /** Height of what sits above the tab bar: the field or button, docked with its strip. */
    @Composable
    fun accessoryHeight(): Dp =
        if (LocalBarDocked.current) DockedFieldHeight + DockedStripPadding * 2 else ButtonHeight

    /** Height of the search field or wide button itself. */
    @Composable
    fun fieldHeight(): Dp = if (LocalBarDocked.current) DockedFieldHeight else ButtonHeight

    /** Feed padding so the last item can pass under a sticky CTA. */
    @Composable
    fun scrollContentPadding(extra: Dp = ArdttSpacing.Large): Dp =
        stickyBottomPadding() + accessoryHeight() + extra

    /** Docked: the field inside its strip, lower than the floating one. */
    val DockedFieldHeight: Dp = 46.dp

    /** Docked: room around the field inside its strip. */
    val DockedStripPadding: Dp = 8.dp
}

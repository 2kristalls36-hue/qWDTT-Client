package com.wdtt.client.ui.components.control

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density

/** Holds the system font scale at [max] at the most, for what keeps its size: a calendar leaf, tiles of a fixed row. */
@Composable
internal fun CappedFont(max: Float, content: @Composable () -> Unit) {
    val density = LocalDensity.current
    if (density.fontScale <= max) content()
    else CompositionLocalProvider(LocalDensity provides Density(density.density, max), content = content)
}

package com.wdtt.client.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.spring

/** A plain settle to [target]: a soft spring, no pull and no click. */
suspend fun Animatable<Float, AnimationVector1D>.settleTo(target: Float) {
    animateTo(target, spring(dampingRatio = 0.85f, stiffness = 400f))
}

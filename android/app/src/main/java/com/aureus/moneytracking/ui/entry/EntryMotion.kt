package com.aureus.moneytracking.ui.entry

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.aureus.moneytracking.ui.design.motionEnabled

// Reveal only the new content. The keypad and scroll container keep their final measurements.
@Composable
internal fun Modifier.revealPanel(): Modifier {
    if (!motionEnabled()) return this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(progress) { progress.animateTo(1f, tween(150)) }
    return graphicsLayer {
        alpha = .65f + .35f * progress.value
        scaleY = .94f + .06f * progress.value
    }
}

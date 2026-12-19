package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.aureus.moneytracking.ui.design.motionEnabled

@Composable
internal fun Modifier.resizePanel(): Modifier = if (motionEnabled()) animateContentSize(tween(220)) else this

// Keep only the current controls composed, even on rapid month changes or collapse.
@Composable
internal fun Modifier.revealPanel(key: Any): Modifier {
    if (!motionEnabled()) return this
    val progress = remember(key) { Animatable(.35f) }
    LaunchedEffect(progress) { progress.animateTo(1f, tween(190)) }
    return graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 8f * density
    }
}

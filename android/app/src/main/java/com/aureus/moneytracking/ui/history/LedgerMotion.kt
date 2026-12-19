package com.aureus.moneytracking.ui.history

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import com.aureus.moneytracking.ui.design.motionEnabled

@Composable
internal fun Modifier.revealPanel(selection: Any): Modifier {
    if (!motionEnabled()) return this
    val reveal = remember(selection) { Animatable(.35f) }
    LaunchedEffect(reveal) { reveal.animateTo(1f, tween(190)) }
    return graphicsLayer { alpha = reveal.value }
}

@Composable
internal fun Modifier.flipWhen(active: Boolean): Modifier {
    val angle = animateFloatAsState(if (active) 180f else 0f, tween(210), label = "Chevron")
    return graphicsLayer { rotationZ = angle.value }
}

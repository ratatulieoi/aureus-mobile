package com.aureus.moneytracking.ui.entry

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.EaseInOut
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.ui.design.motionEnabled

// Reveal the whole field before nudging it. Translation only affects drawing, not touch targets.
@Composable
internal fun Modifier.promptCategory(attempt: Int): Modifier {
    if (attempt == 0) return this
    val requester = remember { BringIntoViewRequester() }
    val shift = remember { Animatable(0f) }
    val motion = motionEnabled()
    LaunchedEffect(attempt) {
        requester.bringIntoView()
        if (motion) shift.animateTo(0f, keyframes {
            durationMillis = 260
            shift.value at 0 using EaseInOut
            -5f at 55 using EaseInOut
            3.5f at 125 using EaseInOut
            -1.5f at 195 using EaseInOut
        })
    }
    val field = bringIntoViewRequester(requester)
    if (!motion) return field
    return field.drawWithContent {
        translate(left = shift.value.dp.toPx()) { this@drawWithContent.drawContent() }
    }
}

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

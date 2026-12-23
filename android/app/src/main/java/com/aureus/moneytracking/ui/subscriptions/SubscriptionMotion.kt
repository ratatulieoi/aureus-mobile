package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.aureus.moneytracking.ui.design.motionEnabled

private const val ExpandMillis = 420
internal val CardEasing = CubicBezierEasing(.32f, 0f, .24f, 1f)
internal val OpenDetails = expandVertically(tween(ExpandMillis, easing = CardEasing), expandFrom = Alignment.Top) +
    fadeIn(tween(270, easing = CardEasing))
internal val CloseDetails = shrinkVertically(tween(340, easing = CardEasing), shrinkTowards = Alignment.Top) +
    fadeOut(tween(280, easing = CardEasing))

// Unfold from the trailing corner as it becomes visible. Reverse with the parent on a second tap.
@Composable
internal fun Modifier.unfoldActions(scope: AnimatedVisibilityScope): Modifier {
    if (!motionEnabled()) return this
    val corner = TransformOrigin(if (LocalLayoutDirection.current == LayoutDirection.Ltr) 1f else 0f, 1f)
    val enter = tween<Float>(270, delayMillis = 220, easing = CardEasing)
    val exit = tween<Float>(165, easing = CardEasing)
    return with(scope) {
        this@unfoldActions.animateEnterExit(
            enter = scaleIn(enter, initialScale = .25f, transformOrigin = corner) + fadeIn(enter),
            exit = scaleOut(exit, targetScale = .25f, transformOrigin = corner) + fadeOut(exit),
            label = "Subscription actions",
        )
    }
}

internal suspend fun LazyListState.revealSubscription(id: String, index: Int, motion: Boolean) {
    // Wait for the new list and the first layout of the details, including when motion is off.
    withFrameNanos { }
    if (layoutInfo.visibleItemsInfo.none { it.key == id }) {
        // Calendar picks can be many screens away. Seek only for an unmeasured card.
        val middle = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset - layoutInfo.afterContentPadding) / 2
        if (motion) animateScrollToItem(index, -middle) else scrollToItem(index, -middle)
    }
    scroll {
        // Follow the measured height while this card opens and any previous one closes.
        // A drag interrupts this single scroll, with no delayed correction afterwards.
        val spec = if (motion) tween<Float>(ExpandMillis + 160, easing = CardEasing) else snap<Float>()
        var previous = 0f
        animate(0f, 1f, animationSpec = spec) { progress, _ ->
            val info = layoutInfo
            val card = info.visibleItemsInfo.firstOrNull { it.key == id } ?: return@animate
            val top = card.offset - info.viewportStartOffset
            val overflow = card.offset + card.size - (info.viewportEndOffset - info.afterContentPadding)
            // Don't scroll the heading out of reach when the card is taller than the viewport.
            val distance = minOf(top, overflow.coerceAtLeast(0))
            // Apply this frame's share of the remaining distance, not the full overflow.
            if (distance != 0 && previous < 1f) scrollBy(distance * (progress - previous) / (1f - previous))
            previous = progress
        }
    }
}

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

package com.aureus.moneytracking.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationEndReason
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import com.aureus.moneytracking.ui.launch.COIN_TOSS_DURATION_MS
import com.aureus.moneytracking.ui.launch.COIN_TOSS_REVERSE_START_MS
import com.aureus.moneytracking.ui.launch.CoinTossFrame
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun LaunchIntro(splashExit: Deferred<Unit>, contentReady: Boolean, onFinished: () -> Unit) {
    val progress = remember {
        Animatable(0f).apply { updateBounds(upperBound = COIN_TOSS_REVERSE_START_MS.toFloat() / COIN_TOSS_DURATION_MS) }
    }
    val ready = remember { CompletableDeferred<Unit>() }
    // Release the stop before the logo hold ends so the normal tween runs uninterrupted.
    if (contentReady) SideEffect {
        progress.updateBounds(upperBound = null)
        ready.complete(Unit)
    }
    val finish = rememberUpdatedState(onFinished)
    val focus = remember { FocusRequester() }
    LaunchedEffect(splashExit) {
        // Route keys through the root preview handler even before any screen control has focus.
        focus.requestFocus()
        // Some launches have no starting window and never deliver a splash exit callback.
        withTimeoutOrNull(500L) { splashExit.await() }
        val toss = progress.animateTo(1f, tween(COIN_TOSS_DURATION_MS, easing = LinearEasing))
        if (toss.endReason == AnimationEndReason.BoundReached) {
            withTimeoutOrNull(1_000L) { ready.await() }
            progress.updateBounds(upperBound = null)
            val remaining = COIN_TOSS_DURATION_MS - COIN_TOSS_REVERSE_START_MS
            progress.animateTo(1f, tween(remaining, easing = LinearEasing))
        }
        finish.value()
    }
    BackHandler { }
    CoinTossFrame(
        progress = { progress.value },
        modifier = Modifier.focusRequester(focus).focusable().pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) awaitPointerEvent().changes.forEach { it.consume() }
            }
        },
    )
}

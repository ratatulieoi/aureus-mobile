package com.aureus.moneytracking.ui.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.hypot

internal const val SkyRevealMillis = 1_350
internal val LocalSunToggle = compositionLocalOf<((Rect) -> Unit)?> { null }

private class SkyChange(val bounds: Rect, val wasNight: Boolean) {
    val sun = bounds.center
    val recorded = CompletableDeferred<Unit>()
    var previous by mutableStateOf<ImageBitmap?>(null)
    val progress = Animatable(0f)
    var dismissed by mutableStateOf(false)

    fun radius(image: ImageBitmap): Float {
        val x = maxOf(sun.x, image.width - sun.x)
        val y = maxOf(sun.y, image.height - sun.y)
        return hypot(x, y) * 1.01f * progress.value
    }

    // Android can only switch the entire bar at once. Use the midpoint of each, even in landscape.
    fun reachedBar(bottom: Boolean): Boolean {
        val image = previous ?: return false
        val midpoint = Offset(image.width / 2f, if (bottom) image.height.toFloat() else 0f)
        return radius(image) >= (midpoint - sun).getDistance()
    }
}

/** Keep one live composition. Never replay an old frame over another ledger, screen or privacy state. */
@Composable
internal fun SkyTheme(
    night: Boolean,
    homeGeneration: String?,
    hidden: Boolean,
    enabled: Boolean,
    onChange: (night: Boolean) -> Unit,
    content: @Composable (lightStatus: Boolean, lightNavigation: Boolean) -> Unit,
) {
    val motion = motionEnabled()
    var change by remember(homeGeneration, hidden, motion) { mutableStateOf<SkyChange?>(null) }
    val current = change
    val previous = current?.previous
    val revealing = current != null && previous != null && !current.dismissed && current.wasNight != night
    val toggle: ((Rect) -> Unit)? = if (enabled && homeGeneration != null && current == null) { bounds ->
        if (!motion) onChange(!night)
        else if (change == null) change = SkyChange(bounds, night)
    } else null

    // Record only on tap. A layer alone would replay child layers in their new colors.
    val capture = if (current == null) Modifier else {
        val layer = rememberGraphicsLayer()
        LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) { change = null }
        LaunchedEffect(current) {
            val image = current.freeze(layer)
            if (change !== current) return@LaunchedEffect
            current.previous = image
            onChange(!current.wasNight)
            if (image != null) {
                // Give the wave a gentle start and keep it moving through the cards and dock.
                current.progress.animateTo(1f, tween(SkyRevealMillis, easing = CubicBezierEasing(.33f, .10f, .58f, 1f)))
            }
            if (change === current) change = null
        }
        if (current.previous != null) Modifier else Modifier.drawWithContent {
            layer.record { this@drawWithContent.drawContent() }
            drawLayer(layer)
            current.recorded.complete(Unit)
        }
    }
    // Ignore repeat taps on the sun. Other controls can dismiss the old frame without
    // releasing the theme switch before the transition finishes.
    val interrupt = if (current != null && revealing) Modifier.pointerInput(current) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (down.position !in current.bounds) current.dismissed = true
        }
    }.onPreviewKeyEvent { current.dismissed = true; false } else Modifier
    Box(Modifier.fillMaxSize().then(capture).then(interrupt)) {
        val statusReached by remember(current) { derivedStateOf { current?.reachedBar(bottom = false) == true } }
        val navigationReached by remember(current) { derivedStateOf { current?.reachedBar(bottom = true) == true } }
        CompositionLocalProvider(LocalSunToggle provides toggle) {
            AureusTheme(night) {
                val statusNight = if (revealing && !statusReached) !night else night
                val navigationNight = if (revealing && !navigationReached) !night else night
                content(!statusNight, !navigationNight)
            }
        }
        if (current != null && previous != null && revealing) {
            val mask = remember(current) { Path() }
            val light = if (night) Color(0xFF96D7FF) else Color(0xFFFFE5A2)
            Canvas(Modifier.matchParentSize()) {
                if (size.width != previous.width.toFloat() || size.height != previous.height.toFloat()) return@Canvas
                val origin = current.sun
                val fraction = current.progress.value
                val radius = current.radius(previous)
                mask.rewind()
                mask.addOval(Rect(origin, radius))
                clipPath(mask, ClipOp.Difference) { drawImage(previous) }
                val glint = (fraction * 16f).coerceAtMost(1f) * (1f - fraction)
                drawCircle(light, radius, origin, alpha = .10f * glint, style = Stroke(9.dp.toPx()))
                drawCircle(light, radius, origin, alpha = .46f * glint, style = Stroke(1.5.dp.toPx()))
            }
        }
    }
}

// The frame never leaves memory. If capture fails, still apply the preference.
private suspend fun SkyChange.freeze(layer: GraphicsLayer): ImageBitmap? = try {
    withTimeoutOrNull(200L) {
        recorded.await()
        layer.toImageBitmap()
    }
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (_: Exception) {
    null
} catch (_: OutOfMemoryError) {
    null
}

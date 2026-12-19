package com.aureus.moneytracking.ui.launch

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.hypot

private const val FORWARD_MS = 1_500
private const val HOLD_MS = 200
internal const val APPROACH_MS = 1_240
internal const val COIN_TOSS_REVERSE_START_MS = FORWARD_MS + HOLD_MS
internal const val COIN_TOSS_DURATION_MS = COIN_TOSS_REVERSE_START_MS + APPROACH_MS

internal const val LOGO_FRAME = 132f

// Rewind the slices and die, but drive distance and rotation in camera time.
private val rewind = Track(
    Key(0, LOGO_FRAME, -.35f), Key(150, 89f, -.21f), Key(300, 65f, -.105f),
    Key(450, 46f, -.10f), Key(580, 27f, -.095f), Key(800, 14f, -.045f),
    Key(APPROACH_MS, 0f, -.02f),
)

@Composable
internal fun CoinTossFrame(progress: () -> Float, modifier: Modifier = Modifier) {
    val coin = remember { CoinArtwork() }
    Canvas(modifier.fillMaxSize().graphicsLayer()) {
        val elapsed = progress().coerceIn(0f, 1f) * COIN_TOSS_DURATION_MS
        if (elapsed >= COIN_TOSS_DURATION_MS || size.isEmpty()) return@Canvas
        val approach = (elapsed - COIN_TOSS_REVERSE_START_MS).coerceAtLeast(0f)
        val frame = if (elapsed < FORWARD_MS) LOGO_FRAME * elapsed / FORWARD_MS else rewind(approach)
        val stage = size.minDimension / 1080f
        val unit = stage * COIN_UNIT
        val scale = if (approach > 0f) {
            // Grow through both edge passes. Only the late acceleration depends on the diagonal.
            val t = approach / APPROACH_MS
            val t2 = t * t
            val end = (hypot(center.x, center.y) + 2f) / INNER_RADIUS
            unit * (1f + 3f * t2) + (end - 4f * unit) * t2 * t2
        } else unit * CoinMotion.zoom(frame)
        coin.draw(drawContext.canvas, center, frame, stage, scale, approach)
    }
}

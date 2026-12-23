package com.aureus.moneytracking.ui.design

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap

/** The toggle owns semantics and supplies the confirmed state. Undo retraces the same strokes. */
@Composable
internal fun AnimatedCheck(
    checked: Boolean, fill: Color, modifier: Modifier = Modifier,
    idleMark: Color = Color.Transparent, mark: Color = Color.White,
) {
    val target = if (checked) 1f else 0f
    val progress = if (motionEnabled()) animateFloatAsState(target, tween(280, easing = LinearEasing), label = "Tanda") else null
    Canvas(modifier) {
        val fraction = progress?.value ?: target
        val side = size.minDimension
        val start = center + Offset(-.25f, 0f) * side
        val bend = center + Offset(-.075f, .17f) * side
        val end = center + Offset(.26f, -.18f) * side
        fun check(color: Color, length: Float) {
            val width = side * .105f
            drawLine(color, start, lerp(start, bend, (length * 3f).coerceAtMost(1f)), width, StrokeCap.Round)
            if (length > 1f / 3f) drawLine(color, bend, lerp(bend, end, (length * 3f - 1f) / 2f), width, StrokeCap.Round)
        }
        if (idleMark != Color.Transparent && fraction < .5f) check(idleMark, 1f)
        if (fraction > 0f) drawCircle(fill, side * .5f * FastOutSlowInEasing.transform((fraction * 2f).coerceAtMost(1f)))
        if (fraction > .4f) check(mark, (fraction - .4f) / .6f)
    }
}

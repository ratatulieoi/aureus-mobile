package com.aureus.moneytracking.ui.subscriptions

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.ui.design.selectionColor
import java.time.LocalTime
import kotlin.math.abs
import kotlin.math.roundToInt

private const val LAST_MINUTE = 24 * 60 - 1

@Composable
internal fun TimeRuler(time: LocalTime, enabled: Boolean, change: (String) -> Unit) {
    val minute = time.hour * 60 + time.minute
    val focus = LocalFocusManager.current
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val dragging by source.collectIsDraggedAsState()
    val direction = if (LocalLayoutDirection.current == LayoutDirection.Rtl) -1 else 1
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val outline = selectionColor(if (enabled && (dragging || focused)) colors.primary else colors.outlineVariant)
    val ink = if (enabled) colors.onSurfaceVariant else colors.onSurface.copy(alpha = .38f)
    val marker = if (enabled) colors.primary else ink
    val measurer = rememberTextMeasurer()
    val style = MaterialTheme.typography.labelSmall
    val hours = remember(measurer, style) {
        List(24) { measurer.measure(it.toString().padStart(2, '0'), style) }
    }
    val density = LocalDensity.current
    val hourWidth = with(density) { maxOf(56.dp.toPx(), hours.first().size.width + 20.dp.toPx()) }
    val height = with(density) { (hours.first().size.height.toDp() + 38.dp).coerceAtLeast(48.dp) }

    fun select(value: Int) {
        if (enabled) change(LocalTime.of(value / 60, value % 60).toString())
    }

    // Start from the exact minute only after horizontal touch slop. Ticks are guides, not snap points.
    var position by remember { mutableFloatStateOf(0f) }
    val drag = rememberDraggableState { delta ->
        val next = (position - direction * delta * 60 / hourWidth).coerceIn(0f, LAST_MINUTE.toFloat())
        if (next.roundToInt() != position.roundToInt()) select(next.roundToInt())
        position = next
    }
    Canvas(
        Modifier.fillMaxWidth().height(height).clip(shape).background(colors.surfaceVariant).border(1.dp, outline, shape)
            .semantics {
                contentDescription = "Waktu pengingat"
                stateDescription = "Pukul $time"
                progressBarRangeInfo = ProgressBarRangeInfo(minute.toFloat(), 0f..LAST_MINUTE.toFloat(), LAST_MINUTE - 1)
                if (!enabled) disabled() else setProgress { target ->
                    val next = target.roundToInt().coerceIn(0, LAST_MINUTE)
                    if (next != minute) select(next)
                    next != minute
                }
            }
            .onKeyEvent {
                if (!enabled || it.type != KeyEventType.KeyDown) return@onKeyEvent false
                val next = when (it.key) {
                    Key.DirectionLeft -> minute - direction * 15
                    Key.DirectionRight -> minute + direction * 15
                    else -> return@onKeyEvent false
                }.coerceIn(0, LAST_MINUTE)
                if (next != minute) select(next)
                true
            }
            .focusable(enabled, source)
            .draggable(
                drag, Orientation.Horizontal, enabled = enabled, interactionSource = source,
                onDragStarted = { focus.clearFocus(); position = minute.toFloat() },
            ),
    ) {
        val baseline = 27.dp.toPx()
        for (tick in 0 until 24 * 4) {
            val x = center.x + direction * (tick * 15 - minute) * hourWidth / 60
            if (x < -hourWidth / 2 || x > size.width + hourWidth / 2) continue
            val major = tick % 4 == 0
            val length = when {
                major -> 17.dp
                tick % 2 == 0 -> 12.dp
                else -> 7.dp
            }
            val fade = ((center.x - abs(x - center.x)) / 24.dp.toPx()).coerceIn(0f, 1f)
            val color = ink.copy(alpha = ink.alpha * fade)
            drawLine(color, Offset(x, baseline - length.toPx()), Offset(x, baseline),
                if (major) 2.dp.toPx() else 1.dp.toPx(), StrokeCap.Round)
            if (major) {
                val label = hours[tick / 4]
                drawText(label, color, Offset(x - label.size.width / 2f, baseline + 4.dp.toPx()))
            }
        }
        drawLine(marker, Offset(center.x, 6.dp.toPx()), Offset(center.x, baseline), 3.dp.toPx(), StrokeCap.Round)
        drawCircle(marker, 3.dp.toPx(), Offset(center.x, 7.dp.toPx()))
    }
}

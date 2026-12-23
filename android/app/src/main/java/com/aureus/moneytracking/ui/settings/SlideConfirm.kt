package com.aureus.moneytracking.ui.settings

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.ui.design.MotionTextButton
import com.aureus.moneytracking.ui.design.motionEnabled
import kotlin.math.abs
import kotlin.math.roundToInt

private const val Threshold = .82f

@Composable
internal fun SlideConfirm(enabled: Boolean, onConfirmed: () -> Unit) {
    val confirm by rememberUpdatedState(onConfirmed)
    var submitted by remember { mutableStateOf(false) }
    var useButton by remember { mutableStateOf(false) }
    val available = enabled && !submitted
    fun submit() {
        if (!enabled || submitted) return
        submitted = true
        confirm()
    }
    if (useButton) {
        var acknowledged by remember { mutableStateOf(false) }
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(
            acknowledged, enabled = available, role = Role.Checkbox, onValueChange = { acknowledged = it },
        ), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Checkbox(acknowledged, null, enabled = available)
            Text("Saya paham semua data saat ini akan diganti.")
        }
        Button(onClick = ::submit, enabled = available && acknowledged, modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)) {
            Text("Ya, ganti semua data")
        }
    } else {
        RestoreSlider(available, onAlternative = { useButton = true }, onConfirmed = ::submit)
    }
    MotionTextButton(onClick = { useButton = !useButton }, enabled = available, tapSound = true,
        modifier = Modifier.fillMaxWidth()) {
        Text(if (useButton) "Gunakan geseran" else "Gunakan tombol")
    }
}

@Composable
private fun RestoreSlider(enabled: Boolean, onAlternative: () -> Unit, onConfirmed: () -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val submit by rememberUpdatedState(onConfirmed)
    var fraction by remember { mutableFloatStateOf(0f) }
    val moving = motionEnabled()
    val progress by animateFloatAsState(fraction,
        if (fraction > 0f || !moving) snap() else spring(.82f, 420f), label = "Konfirmasi")
    val thumb = 52.dp
    val colors = MaterialTheme.colorScheme
    BoxWithConstraints(Modifier.fillMaxWidth().background(colors.errorContainer, CircleShape).padding(5.dp)
        .clearAndSetSemantics {
            contentDescription = "Geser untuk mengganti semua data"
            stateDescription = if (fraction >= Threshold) "Lepas untuk mengonfirmasi" else "Belum dikonfirmasi"
            onClick("Gunakan tombol") { if (enabled) onAlternative(); enabled }
        }.pointerInput(enabled, rtl) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                val down = awaitFirstDown()
                val travel = size.width - thumb.toPx()
                val start = if (rtl) size.width - down.position.x else down.position.x
                if (travel <= viewConfiguration.touchSlop || start !in 0f..thumb.toPx()) return@awaitEachGesture
                // Only a clean release of the same finger can replace data. Never confirm
                // on a tap, a second pointer, an interrupted drag, or a vertical sheet scroll.
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.singleOrNull() ?: break
                        if (change.id != down.id || change.isConsumed || change.position.y !in 0f..size.height.toFloat()) break
                        val delta = change.position - down.position
                        val distance = if (rtl) -delta.x else delta.x
                        if (fraction == 0f && abs(delta.y) > viewConfiguration.touchSlop && abs(delta.y) > distance) break
                        if (!change.pressed) {
                            if (change.changedToUp() && fraction >= Threshold && distance >= travel * Threshold) submit()
                            break
                        }
                        if (fraction > 0f || distance > viewConfiguration.touchSlop) {
                            change.consume()
                            fraction = (distance / travel).coerceIn(0f, 1f)
                        }
                    }
                } finally { fraction = 0f }
            }
        }, contentAlignment = Alignment.CenterStart) {
        Text("Geser sampai ujung, lalu lepas", Modifier.padding(start = thumb + 10.dp, end = 16.dp, top = 6.dp, bottom = 6.dp)
            .alpha((1f - 2 * progress).coerceIn(0f, 1f)), color = colors.onErrorContainer, style = MaterialTheme.typography.labelLarge)
        val range = (maxWidth - thumb).coerceAtLeast(0.dp)
        Box(Modifier.offset { IntOffset((range.toPx() * progress).roundToInt(), 0) }.size(thumb)
            .background(colors.error, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Icons.AutoMirrored.Outlined.ArrowForward, null, tint = colors.onError)
        }
    }
}

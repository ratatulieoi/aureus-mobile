package com.aureus.moneytracking.ui.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

@Composable
internal fun selectionColor(target: Color): Color =
    if (motionEnabled()) animateColorAsState(target, tween(140), label = "Selection").value else target

// Leave sound off when the action already provides feedback.
@Composable
private fun clickAction(tapSound: Boolean, onClick: () -> Unit): () -> Unit {
    if (!tapSound) return onClick
    val tap = rememberTapSound()
    return { tap(); onClick() }
}

@Composable
internal fun Modifier.motionClick(
    enabled: Boolean = true, role: Role? = Role.Button, onClickLabel: String? = null,
    tapSound: Boolean = false, onClick: () -> Unit,
): Modifier {
    return clickable(null, PressIndication, enabled, onClickLabel, role, clickAction(tapSound, onClick))
}

@Composable
internal fun MotionIconButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    tapSound: Boolean = false, content: @Composable () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    IconButton(onClick = clickAction(tapSound, onClick), modifier = Modifier.pressMotion(source, enabled).then(modifier),
        enabled = enabled, interactionSource = source, content = content)
}

@Composable
internal fun MotionTextButton(
    onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
    shape: Shape = ButtonDefaults.textShape, colors: ButtonColors = ButtonDefaults.textButtonColors(),
    contentPadding: PaddingValues = ButtonDefaults.TextButtonContentPadding,
    tapSound: Boolean = false, content: @Composable RowScope.() -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    TextButton(onClick = clickAction(tapSound, onClick), modifier = modifier.pressMotion(source, enabled), enabled = enabled,
        shape = shape, colors = colors, contentPadding = contentPadding, interactionSource = source, content = content)
}

@Composable
internal fun MotionChoice(
    label: String, active: Boolean, modifier: Modifier = Modifier,
    nightTint: Pair<Color, Color>? = null, onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val fill = when {
        !isNight -> if (active) colors.onSurface else colors.surfaceContainerHigh
        !active -> colors.surfaceContainer
        else -> nightTint?.first ?: colors.primary
    }
    val ink = when {
        !isNight -> if (active) colors.surface else colors.onSurface
        !active -> colors.onSurfaceVariant
        else -> nightTint?.second ?: colors.onPrimary
    }
    val source = remember { MutableInteractionSource() }
    Box(modifier.pressMotion(source).clip(RoundedCornerShape(14.dp))
        .background(selectionColor(fill))
        .semantics { selected = active }.clickable(source, LocalIndication.current, role = Role.Button,
            onClick = clickAction(!active, onClick))
        .heightIn(min = 44.dp).padding(horizontal = 9.dp), contentAlignment = Alignment.Center) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = selectionColor(ink))
    }
}

package com.aureus.moneytracking.ui.design

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

@Composable
internal fun PreferenceSwitch(
    label: String, checked: Boolean, enabled: Boolean, modifier: Modifier = Modifier,
    feedbackOnCommit: Boolean = false, labelStyle: TextStyle = MaterialTheme.typography.labelLarge,
    description: String? = null, change: (Boolean) -> Unit,
) {
    val tick = rememberSwitchSound()
    Row(modifier.fillMaxWidth().heightIn(min = 56.dp)
        .toggleable(checked, null, PressIndication, enabled, Role.Switch) { value ->
            // Permission-backed switches and sound itself play only after a successful change.
            if (!feedbackOnCommit) tick()
            change(value)
        }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Column(Modifier.weight(1f)) {
            Text(label, style = labelStyle)
            if (description != null) Text(description, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        LiquidSwitch(checked, enabled)
    }
}

// The row owns the hit area and semantics. As in Bencho's Liquid Toggle, the
// thumb stretches along its travel and compresses vertically by the same factor.
@Composable
private fun LiquidSwitch(checked: Boolean, enabled: Boolean) {
    val target = if (checked) 1f else 0f
    val position = if (motionEnabled()) animateFloatAsState(
        target, spring(dampingRatio = .82f, stiffness = 260f), label = "Sakelar",
    ) else null
    val off = if (isNight) Color(0xFF586F82) else Color(0xFF8497A2)
    val on = if (isNight) Color(0xFF228063) else Color(0xFF197357)
    Canvas(Modifier.size(46.dp, 27.dp)) {
        val progress = position?.value?.coerceIn(0f, 1f) ?: target
        val travel = if (layoutDirection == LayoutDirection.Rtl) 1f - progress else progress
        val track = lerp(off, on, progress)
        drawRoundRect(track, cornerRadius = CornerRadius(size.height / 2), alpha = if (enabled) 1f else .55f)
        val stretch = 1f + .72f * progress * (1f - progress)
        val diameter = size.height - 6.dp.toPx()
        val thumb = Size(diameter * stretch, diameter / stretch)
        val x = size.height / 2 + (size.width - size.height) * travel
        drawOval(Color.White, Offset(x - thumb.width / 2, center.y - thumb.height / 2), thumb)
    }
}

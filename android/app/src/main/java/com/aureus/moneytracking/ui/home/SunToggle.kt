package com.aureus.moneytracking.ui.home

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.ui.design.LocalSunToggle
import com.aureus.moneytracking.ui.design.PressIndication
import com.aureus.moneytracking.ui.design.SkyRevealMillis
import com.aureus.moneytracking.ui.design.isNight
import com.aureus.moneytracking.ui.design.motionEnabled

@Composable
internal fun SunToggle(unit: Dp) {
    val toggle = LocalSunToggle.current
    val night = isNight
    val target = if (night) 1f else 0f
    val phase = if (motionEnabled()) animateFloatAsState(target,
        tween(SkyRevealMillis * 2 / 3, easing = CubicBezierEasing(.33f, .06f, .45f, 1f)),
        label = "Matahari dan bulan") else null
    // Also guard the icon-only morph when a screen capture isn't available.
    val settled by remember(phase, target) { derivedStateOf { phase == null || phase.value == target } }
    var position by remember { mutableStateOf<LayoutCoordinates?>(null) }
    // Reuse the daytime illustration's local coordinates. The moving cutout shows the real sky.
    val shade = remember { Path().apply {
        arcTo(Rect(Offset.Zero, 18f), 180f, -180f, true)
        quadraticTo(1f, 12f, -18f, 0f)
        close()
    } }
    val cloud = remember { Path().apply {
        moveTo(-31f, 9f)
        quadraticTo(-28f, 4f, -21f, 5f)
        quadraticTo(-16f, -4f, -7f, 3f)
        quadraticTo(-2f, 2f, 2f, 9f)
        close()
    } }
    val eclipse = remember { Path() }
    val glow = remember { Brush.radialGradient(listOf(Color(0x42FFD27B), Color(0x00FFD27B)), Offset.Zero, 48f) }
    Canvas(Modifier.size(48.dp).onGloballyPositioned { position = it }
        .semantics { contentDescription = "Tema gelap" }
        .toggleable(night, null, PressIndication, toggle != null && settled, Role.Switch) {
            val node = position
            if (node != null && node.isAttached) {
                toggle?.invoke(node.boundsInRoot())
            }
        }) {
        val moon = phase?.value ?: target
        val pulse = 4f * moon * (1f - moon)
        translate(center.x, center.y) {
            scale(unit.toPx() * (1f + .12f * pulse), pivot = Offset.Zero) {
                if (moon > 0f) drawCircle(glow, 48f, Offset.Zero, alpha = .55f * moon + .45f * pulse)
                eclipse.rewind()
                eclipse.addOval(Rect(Offset(33f - 23f * moon, -22f + 16f * moon), 18.5f))
                clipPath(eclipse, ClipOp.Difference) {
                    drawCircle(lerp(Color(0xFFFFE18A), Color(0xFFFFE395), moon), 18f, Offset.Zero)
                    drawPath(shade, lerp(Color(0xFFFFC66B), Color(0xFFFFCC70), moon))
                }
                if (moon < 1f) translate(-11f * moon, 4f * moon) {
                    drawPath(cloud, Color(0xFFF5FBFF), alpha = (1f - 1.6f * moon).coerceAtLeast(0f))
                }
            }
        }
    }
}

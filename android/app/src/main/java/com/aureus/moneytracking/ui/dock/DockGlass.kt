package com.aureus.moneytracking.ui.dock

import android.os.Build
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

internal class Backdrop(val screen: GraphicsLayer, val filter: GlassFilter) {
    var screenOrigin by mutableStateOf(Offset.Zero)
}

@Composable
internal fun rememberBackdrop(enabled: Boolean): Backdrop? {
    if (!enabled || Build.VERSION.SDK_INT < 31 || !LocalView.current.isHardwareAccelerated) return null
    val screen = rememberGraphicsLayer()
    val density = LocalDensity.current.density
    return remember(screen, density) { glassFilter(density)?.let { Backdrop(screen, it) } }
}

/** Only the screen is recorded. Its display list is shared by the window and the dock strip. */
internal fun Modifier.captureScreen(backdrop: Backdrop?): Modifier {
    if (backdrop == null) return this
    return onGloballyPositioned { backdrop.screenOrigin = it.positionInRoot() }
        .drawWithContent {
            if (drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                backdrop.screen.record { this@drawWithContent.drawContent() }
                drawLayer(backdrop.screen)
            } else {
                drawContent()
            }
        }
}

@Composable
internal fun Modifier.glass(
    backdrop: Backdrop?,
    lens: State<Rect>,
    colors: ColorScheme,
    rows: Int,
    rim: Dp,
    add: Boolean = false,
): Modifier {
    var originInRoot by remember { mutableStateOf(Offset.Zero) }
    val positioned = if (backdrop == null) this else onGloballyPositioned { originInRoot = it.positionInRoot() }
    return positioned.drawWithCache {
        val strip = if (backdrop != null) obtainGraphicsLayer() else null
        val edge = rim.toPx()
        val radius = if (rows == 1) size.height / 2 else 30.dp.toPx()
        val corners = CornerRadius(radius)
        val inner = Size(size.width - edge * 2, size.height - edge * 2)
        val rimLight = Color.White.copy(alpha = .72f)
        val stroke = Stroke(1.dp.toPx())
        val rimStroke = Stroke(2.dp.toPx())
        val padding = 12.dp.toPx().roundToInt()
        val stripSize = IntSize(size.width.roundToInt() + padding * 2, size.height.roundToInt() + padding * 2)
        onDrawWithContent {
            val box = lens.value
            val pill = Rect(
                Offset(edge + box.left * inner.width, edge + box.top * inner.height),
                Size(box.width * inner.width, box.height * inner.height),
            )
            val pillRadius = CornerRadius(minOf(pill.width, pill.height) / 2f)
            val tint = if (backdrop != null && strip != null && drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                val origin = backdrop.screenOrigin - originInRoot
                // Leave a gutter for blur samples beyond the capsule, not a full-screen bitmap.
                strip.record(stripSize) {
                    translate(origin.x + padding, origin.y + padding) { drawLayer(backdrop.screen) }
                }
                strip.renderEffect = backdrop.filter.effect(size, radius, pill, padding.toFloat())
                translate(-padding.toFloat(), -padding.toFloat()) { drawLayer(strip) }
                if (add) Color(0xA858B3FF) else Color(0x72E4F5FF)
            } else if (add) colors.primaryContainer else Color(0xFFE4F5FF)
            drawRoundRect(tint, cornerRadius = corners)
            drawRoundRect(rimLight, cornerRadius = corners, style = rimStroke)
            if (!add) {
                drawRoundRect(Color(0x9258B7FF), pill.topLeft, pill.size, pillRadius)
                drawRoundRect(rimLight, pill.topLeft, pill.size, pillRadius, style = stroke)
            }
            drawContent()
        }
    }
}

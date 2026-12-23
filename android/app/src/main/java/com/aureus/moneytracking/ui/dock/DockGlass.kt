package com.aureus.moneytracking.ui.dock

import android.os.Build
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.roundToInt

internal class Backdrop(val screen: GraphicsLayer) {
    var screenOrigin by mutableStateOf(Offset.Zero)
}

@Composable
internal fun rememberBackdrop(): Backdrop? {
    if (Build.VERSION.SDK_INT < 31 || !LocalView.current.isHardwareAccelerated) return null
    val screen = rememberGraphicsLayer()
    return remember(screen) { Backdrop(screen) }
}

internal fun Modifier.captureScreen(backdrop: Backdrop?): Modifier {
    if (backdrop == null) return this
    return onGloballyPositioned { backdrop.screenOrigin = it.positionInRoot() }
        .drawWithContent {
            if (drawContext.canvas.nativeCanvas.isHardwareAccelerated) {
                backdrop.screen.record { this@drawWithContent.drawContent() }
                drawLayer(backdrop.screen)
            } else drawContent()
        }
}

/** The page stays frosted. Only the raised lens rim refracts the dock artwork. */
@Composable
internal fun Modifier.glass(
    backdrop: Backdrop?,
    rows: Int = 1,
    selection: (() -> GlassSelection)? = null,
): Modifier {
    var origin by remember { mutableStateOf(Offset.Zero) }
    val positioned = if (backdrop == null) this else onGloballyPositioned { origin = it.positionInRoot() }
    val currentSelection by rememberUpdatedState(selection)
    val button = selection == null
    val drawing = remember(backdrop, rows, button) {
        Modifier.drawGlass(backdrop, rows, button, { origin }, { currentSelection?.invoke() })
    }
    return positioned.then(drawing)
}

private fun Modifier.drawGlass(
    backdrop: Backdrop?, rows: Int, button: Boolean, origin: () -> Offset, selection: () -> GlassSelection?,
): Modifier {
    return drawWithCache {
        val radius = if (rows == 1) size.height / 2 else 30.dp.toPx()
        val bounds = Rect(Offset.Zero, size)
        val shape = Path().apply { addRoundRect(RoundRect(bounds, CornerRadius(radius))) }
        val margin = 16.dp.toPx() * GlassScale
        val scaled = size * GlassScale
        val pixels = IntSize(ceil(scaled.width + margin * 2).toInt(), ceil(scaled.height + margin * 2).toInt())
        val frost = if (backdrop != null && Build.VERSION.SDK_INT >= 31) {
            pageEffect(scaled, radius * GlassScale, density * GlassScale, margin)
        } else null
        val strip = frost?.let { obtainGraphicsLayer().apply { renderEffect = it } }
        val filter = if (!button && strip != null && Build.VERSION.SDK_INT >= 33) SelectionFilter(density) else null
        val bar = filter?.let { obtainGraphicsLayer() }
        val moving = filter?.let { obtainGraphicsLayer() }
        val edge = Path().apply { fillType = PathFillType.EvenOdd }
        var recordedDelta = Offset.Unspecified
        onDrawWithContent {
            val sampled = strip != null && backdrop != null && drawContext.canvas.nativeCanvas.isHardwareAccelerated
            if (sampled) {
                // The strip references the live screen layer. Only its placement changes the recording.
                val delta = backdrop.screenOrigin - origin()
                if (delta != recordedDelta) {
                    strip.record(pixels) {
                        translate(margin, margin) {
                            scale(GlassScale, pivot = Offset.Zero) {
                                translate(delta.x, delta.y) { drawLayer(backdrop.screen) }
                            }
                        }
                    }
                    recordedDelta = delta
                }
            }
            val tint = when {
                sampled && button -> Color(0xA858B3FF)
                sampled -> Color(0x72E4F5FF)
                button -> Color(0xFF80C6FF)
                else -> Color(0xFFEFF8FF)
            }
            val state = selection()
            val pill = state?.bounds
            val lift = if (sampled && filter != null) state?.lift ?: 0f else 0f
            drawRoundRect(Color(0x1A224664), Offset(0f, 2.dp.toPx()), size, CornerRadius(radius))
            fun DrawScope.drawBar() {
                if (sampled) {
                    scale(1f / GlassScale, pivot = Offset.Zero) {
                        translate(-margin, -margin) { drawLayer(strip) }
                    }
                }
                drawRect(tint)
                if (pill != null) {
                    val blue = Color(0x9258B7FF)
                    drawRoundRect(blue.copy(alpha = blue.alpha * (1f - lift)), pill.topLeft, pill.size,
                        CornerRadius(pill.size.minDimension / 2f))
                }
                this@onDrawWithContent.drawContent()
            }
            clipPath(shape) {
                if (pill != null && lift > .01f && filter != null && bar != null && moving != null && Build.VERSION.SDK_INT >= 33) {
                    bar.record { drawBar() }
                    drawLayer(bar)
                    val effect = filter.effect(pill.size, lift)
                    if (effect != null) {
                        // Align the texture to pixels, but keep the clip on the animated glass boundary.
                        val x = pill.left.roundToInt().toFloat()
                        val y = pill.top.roundToInt().toFloat()
                        moving.renderEffect = effect
                        moving.record(IntSize(ceil(pill.width).toInt().coerceAtLeast(1), ceil(pill.height).toInt().coerceAtLeast(1))) {
                            translate(-x, -y) { drawLayer(bar) }
                        }
                        // The center already contains the sharp icon. Never replace it with a resampled copy.
                        val inset = filter.edgeWidth(lift)
                        val corner = pill.size.minDimension / 2f
                        edge.rewind()
                        edge.addRoundRect(RoundRect(pill, CornerRadius(corner)))
                        if (inset < corner) edge.addRoundRect(RoundRect(pill.deflate(inset), CornerRadius(corner - inset)))
                        clipPath(edge) { translate(x, y) { drawLayer(moving) } }
                    }
                } else drawBar()
                if (pill != null) rim(pill, pill.size.minDimension / 2f, selected = true, shine = true)
                rim(bounds, radius, selected = false, shine = button)
            }
        }
    }
}

private fun DrawScope.rim(box: Rect, radius: Float, selected: Boolean, shine: Boolean) {
    val px = 1.dp.toPx()
    val thickness = if (selected) 2 * px else 3 * px
    fun line(color: Color, inset: Float, width: Float) {
        val rect = box.deflate(inset)
        drawRoundRect(color, rect.topLeft, rect.size, CornerRadius((radius - inset).coerceAtLeast(0f)), Stroke(width))
    }
    clipRect(top = box.top, bottom = box.center.y) {
        line(Color(0xE8FFFFFF), thickness / 2f, thickness)
    }
    clipRect(top = box.center.y, bottom = box.bottom) {
        line(if (selected) Color(0x57458AC4) else Color(0x50629CCC), thickness / 2f, thickness)
    }
    line(if (selected) Color(0x752B80BE) else Color(0x775482A4), px / 2f, px)
    if (shine) {
        val inset = if (selected) .13f else .2f
        val start = box.topLeft + Offset(box.width * inset, (if (selected) 6 else 8) * px)
        val dimensions = Size(box.width * (if (selected) .12f else .15f), (if (selected) 3 else 4) * px)
        rotate(if (selected) -32f else -26f, start + dimensions.center) {
            drawOval(Color(0xBBFFFFFF), start, dimensions)
        }
    }
}

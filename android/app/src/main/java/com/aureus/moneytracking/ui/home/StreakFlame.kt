package com.aureus.moneytracking.ui.home

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.ui.design.motionEnabled
import kotlin.math.PI
import kotlin.math.sin

private const val Turn = (2 * PI).toFloat()
private val Outline = Color(0xFF19394D)

@Composable
internal fun StreakFlame(checked: Boolean, recorded: Boolean) {
    val lit = checked || recorded
    val moving = motionEnabled()
    val phase = if (lit && moving) rememberInfiniteTransition(label = "Api").animateFloat(
        0f, Turn, infiniteRepeatable(tween(4200, easing = LinearEasing)), label = "Nyala api",
    ) else null
    // The first composition starts at the committed value. Only a new check-in runs the burst.
    val check = if (moving && !recorded) animateFloatAsState(
        if (checked) 1f else 0f, if (checked) tween(960, easing = LinearEasing) else snap(), label = "Kilau hari ini",
    ) else null
    val drawing = remember { FlameDrawing() }
    Canvas(Modifier.size(21.dp, 23.dp).graphicsLayer()) {
        val progress = if (checked) check?.value ?: 1f else 1f
        // Map the original 28 × 30 artwork to the icon once. Only the contours change over time.
        scale(size.width / 28f, size.height / 30f, Offset.Zero) {
            with(drawing) { drawFlame(phase?.value ?: 0f, lit, progress) }
        }
    }
}

private class FlameDrawing {
    private val outline = Path()
    private val shape = Path()
    private val rim = Stroke(1.7f, join = StrokeJoin.Round)
    private val starRim = Stroke(.19f, join = StrokeJoin.Round)
    private val star = Path().apply {
        moveTo(0f, -1f)
        quadraticTo(.12f, -.12f, .82f, 0f)
        quadraticTo(.12f, .12f, 0f, 1f)
        quadraticTo(-.12f, .12f, -.82f, 0f)
        quadraticTo(-.12f, -.12f, 0f, -1f)
        close()
    }

    fun DrawScope.drawFlame(t: Float, lit: Boolean, check: Float) {
        val heat = if (lit) (check * 6f).coerceAtMost(1f) else 0f
        val flash = sin(PI.toFloat() * (check * 1.65f).coerceAtMost(1f)).coerceAtLeast(0f)
        val energy = .45f + .55f * heat
        // The bend travels from the body to the tip. The two side flames crest at different times.
        val bend = energy * (2.6f * sin(4f * t) + .9f * sin(9f * t))
        val tip = 13f + energy * (3.8f * sin(4f * t - 1.6f) + 1.2f * sin(9f * t - 1f))
        val top = 1f + energy * (2.4f * sin(7f * t) + sin(11f * t)) - 8f * flash
        val left = 11.7f + energy * (3.6f * sin(6f * t) + sin(13f * t)) - 3f * flash
        val right = 10f + energy * (3.5f * sin(5f * t + 1f) + sin(12f * t)) - 4f * flash
        val core = 14f + .42f * bend + 1.4f * energy * sin(6f * t + .6f)
        val gold = 14f + energy * (2.2f * sin(8f * t + .5f) + sin(13f * t)) - 4f * flash

        outline.rewind()
        outline.moveTo(14f, 28f)
        outline.cubicTo(5f, 28f, .5f, 20f, 4.5f + energy * sin(6f * t - 1f), left)
        outline.quadraticTo(5.5f, (left + 19f) / 2f, 7.7f, 16.5f)
        outline.cubicTo(6.5f + bend, 10f, tip + 2f + bend, top + 7f, tip, top)
        outline.cubicTo(tip + 6.5f, top + 5f, 18.5f + bend, 9f, 19.7f, 15.5f)
        outline.quadraticTo(22f, 14.5f, 22f + energy * sin(5f * t - .8f), right)
        outline.cubicTo(28.5f, 18f, 25f, 28f, 14f, 28f)
        outline.close()
        drawPath(outline, lerp(Color(0xFF95ACBF), Color(0xFFFF7838), heat))

        // Hotter layers rise and curl inside the rim with their own timing.
        shape.rewind()
        shape.moveTo(core, gold)
        shape.cubicTo(core + 1f, gold + 4f, 7f, 20f, 9f, 24f)
        shape.cubicTo(11f, 29f, 20f, 28f, 19.5f, 22f)
        shape.cubicTo(19.5f, 19f, core + 2.5f - bend * .4f, gold + 4f, core, gold)
        shape.close()
        drawPath(shape, lerp(Color(0xFFDDEBF5), Color(0xFFFFD453), heat))
        if (lit) {
            shape.rewind()
            shape.moveTo(14f - bend * .35f, gold + 5.2f)
            shape.cubicTo(14f, 22f, 11f, 22f, 12f, 25f)
            shape.cubicTo(16f, 28f, 19f, 23f, 14f - bend * .35f, gold + 5.2f)
            drawPath(shape, Color(0xFFFFF4B4), alpha = heat)
        }
        drawPath(outline, Outline, style = rim)
        if (check < 1f) {
            sparkle(check, .04f, 4f, 13f, -10f, -12f, 5f)
            sparkle(check, .15f, 18f, 5f, 11f, -14f, 4.5f)
            sparkle(check, .28f, 10f, 3f, -6f, -17f, 3.7f)
            sparkle(check, .40f, 22f, 17f, 8f, -10f, 3.1f)
        }
    }

    private fun DrawScope.sparkle(time: Float, start: Float, x: Float, y: Float, dx: Float, dy: Float, radius: Float) {
        val u = (time - start) / .6f
        if (u <= 0f || u >= 1f) return
        val travel = u * (2f - u)
        val r = radius * sin(PI.toFloat() * u)
        translate(x + dx * travel, y + dy * travel) {
            scale(r, r, Offset.Zero) {
                drawPath(star, Color(0xFFFFDE62))
                drawPath(star, Color(0xFFA64F0C), style = starRim)
            }
        }
    }
}

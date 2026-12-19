package com.aureus.moneytracking.ui.launch

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path as ComposePath
import androidx.compose.ui.graphics.nativeCanvas
import androidx.core.graphics.withSave
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin

private const val DIE_STROKE = 15f
internal const val INNER_RADIUS = DIE_RADIUS - DIE_STROKE / 2f
private const val NAVY = 0xFF132D40.toInt()
private const val BLUE = 0xFF8FC9FC.toInt()
private const val AMBER = 0xFFF29831.toInt()
private const val GOLD = 0xFFFFCA41.toInt()
private const val CREAM = 0xFFFFE8A5.toInt()
private const val ICE = 0xFFDAF0FF.toInt()
private const val OCEAN = 0xFF398DCC.toInt()
private const val SHINE = 0xFFFFF5D3.toInt()
private const val CUT_X = 119.5f
private val wedge = acos(CUT_X / COIN_RADIUS)
private val wedgeDegrees = wedge * (180 / PI).toFloat()
private val cutY = COIN_RADIUS * sin(wedge)

private fun sector(start: Float, sweep: Float) = Path().apply {
    moveTo(0f, 0f)
    arcTo(-COIN_RADIUS, -COIN_RADIUS, COIN_RADIUS, COIN_RADIUS, start, sweep, false)
    close()
}

internal class CoinArtwork {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val disc = Path().apply { addCircle(0f, 0f, COIN_RADIUS, Path.Direction.CW) }
    private val blue = sector(180f, wedgeDegrees)
    private val cream = sector(180f + wedgeDegrees, 180f - wedgeDegrees)
    private val gold = sector(0f, 180f)
    private val die = Path().apply {
        addCircle(0f, 0f, DIE_RADIUS, Path.Direction.CW)
        moveTo(-DIE_RADIUS, 0f)
        lineTo(DIE_RADIUS, 0f)
        moveTo(0f, 0f)
        lineTo(-CUT_X * DIE_RADIUS / COIN_RADIUS, -cutY * DIE_RADIUS / COIN_RADIUS)
    }
    private val edge = Path()
    private val aperture = ComposePath()

    fun draw(
        canvas: ComposeCanvas, center: Offset, frame: Float, stage: Float, scale: Float, approach: Float,
    ) = canvas.nativeCanvas.withSave {
        val pitch = if (approach > 0f) CoinMotion.approachPitch(approach) else CoinMotion.pitch(frame)
        val roll = if (approach > 0f) CoinMotion.approachRoll(approach) else CoinMotion.roll(frame)
        val angle = pitch * (PI / 180).toFloat()
        val ratio = cos(angle) / logoDepth
        val tilt = sin(angle)
        val squash = abs(tilt).coerceAtLeast(.0001f)
        val back = tilt < 0f
        val h = 79f * ratio
        val base = CoinMotion.base(frame) * ratio
        val gap = CoinMotion.gap(frame)
        val offset = stage * (1f - smooth(approach / 800f))
        clipRect(0f, 0f, 2f * center.x, 2f * center.y)
        translate(center.x + CoinMotion.x(frame) * offset, center.y + CoinMotion.y(frame) * offset)
        rotate(roll)
        scale(scale, scale)
        translate(0f, -(h + base + gap) / 2f)
        // Clip in the rotating face's coordinates so the opening stays inside the tilted rim.
        if (approach > 850f) {
            val rx = INNER_RADIUS * smooth((approach - 850f) / 260f)
            val ry = rx * squash
            aperture.rewind()
            aperture.addOval(Rect(-rx, -ry, rx, ry))
            canvas.clipPath(aperture, ClipOp.Difference)
        }
        drawColor(NAVY)
        if (back) {
            rim(AMBER, h, -h, squash)
            rim(BLUE, h + base, -base, squash)
            translate(0f, h + base)
        } else {
            rim(BLUE, h + gap, base, squash)
            rim(AMBER, 0f, h, squash)
        }
        if (frame < 65f) {
            scale(1f, squash)
            face(frame, back, approach)
        } else {
            chart(frame, squash, h * smooth((frame - 67f) / 15f))
        }
    }

    // The visible half of the cylinder changes sides as the coin passes edge-on.
    private fun Canvas.rim(color: Int, y: Float, height: Float, squash: Float) {
        if (abs(height) < .001f) return
        val sweep = if (height > 0f) 180f else -180f
        val ry = COIN_RADIUS * squash
        edge.rewind()
        edge.arcTo(-COIN_RADIUS, y - ry, COIN_RADIUS, y + ry, 0f, sweep, true)
        edge.arcTo(-COIN_RADIUS, y + height - ry, COIN_RADIUS, y + height + ry, 180f, -sweep, false)
        edge.close()
        fill(edge, color)
    }

    private fun Canvas.chart(frame: Float, squash: Float, depth: Float) {
        withSave {
            translate(CoinMotion.blueX(frame), CoinMotion.blueY(frame))
            scale(1f, squash)
            fill(blue, BLUE)
        }
        withSave {
            translate(CoinMotion.creamX(frame), CoinMotion.creamY(frame))
            edge.rewind()
            edge.moveTo(0f, depth)
            edge.lineTo(-CUT_X, depth - cutY * squash)
            edge.lineTo(-CUT_X, -cutY * squash)
            edge.lineTo(COIN_RADIUS, 0f)
            edge.lineTo(COIN_RADIUS, depth)
            edge.close()
            fill(edge, AMBER)
            scale(1f, squash)
            fill(cream, CREAM)
        }
        scale(1f, squash)
        fill(gold, GOLD)
    }

    private fun Canvas.face(frame: Float, back: Boolean, approach: Float) {
        val light = if (back) ICE else CREAM
        val glint = if (back) 26f else 4f
        val approachingFace = approach >= 800f
        val x = when {
            approachingFace -> 490f - 980f * smooth((approach - 800f) / 300f)
            back -> CoinMotion.backGlint(frame)
            else -> CoinMotion.frontGlint(frame)
        }
        fill(disc, if (back) BLUE else GOLD)
        clipPath(disc)
        rotate(glint)
        if (approachingFace || back || x > -COIN_RADIUS) withSave {
            if (!approachingFace && !back) clipRect(x - 1000f, -330f, x, 330f)
            rotate(if (back) -glint else CoinMotion.spin(frame) - glint)
            val radius = DIE_RADIUS + 50f * smooth((frame - 43f) / 13f)
            engraving(radius, back, light, 8f)
            engraving(radius, back, if (back) OCEAN else AMBER, 0f)
        }
        // The glint leaves the colored planes behind only during the toss, not on the push-in.
        if (!approachingFace && !back && x < COIN_RADIUS) withSave {
            clipRect(x, -330f, x + 1000f, 330f)
            rotate(CoinMotion.spin(frame) - glint)
            fill(cream, CREAM)
            fill(blue, BLUE)
        }
        paint.color = if (back) light else SHINE
        paint.alpha = 153
        drawRect(x - 82f, -330f, x + 60f, 330f, paint)
        drawRect(x + 92f, -330f, x + 130f, 330f, paint)
    }

    private fun Canvas.engraving(radius: Float, back: Boolean, color: Int, y: Float) = withSave {
        paint.color = color
        paint.alpha = 217
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = DIE_STROKE * DIE_RADIUS / radius
        translate(0f, y)
        scale(radius / DIE_RADIUS, radius / DIE_RADIUS)
        if (back) drawCircle(0f, 0f, DIE_RADIUS, paint) else drawPath(die, paint)
        paint.style = Paint.Style.FILL
    }

    private fun Canvas.fill(path: Path, color: Int) {
        paint.color = color
        drawPath(path, paint)
    }
}

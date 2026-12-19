package com.aureus.moneytracking.ui.launch

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin

internal const val COIN_UNIT = 420f / 1024f
internal const val COIN_RADIUS = 319f
internal const val DIE_RADIUS = 263f
private val logoPitch = acos(189f / COIN_RADIUS)
internal val logoDepth = sin(logoPitch)

internal class Key(val frame: Int, val value: Float, val speed: Float = 0f)

// Cubic Hermite interpolation preserves the through-speeds at release and impact.
internal class Track(private vararg val keys: Key) {
    operator fun invoke(frame: Float): Float {
        if (frame <= keys[0].frame) return keys[0].value
        for (i in 1 until keys.size) {
            val b = keys[i]
            if (frame > b.frame) continue
            val a = keys[i - 1]
            val span = b.frame - a.frame
            val t = (frame - a.frame) / span
            val tangent = (1f - t) * a.speed - t * b.speed
            return a.value + (b.value - a.value) * smooth(t) + t * (1f - t) * span * tangent
        }
        return keys.last().value
    }
}

internal fun smooth(value: Float): Float {
    val t = value.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

// Original 01 frame coordinates. Translation uses the 1080-wide stage; the die uses SVG units.
internal object CoinMotion {
    private val tilt = (12 * PI / 180).toFloat()
    val zoom = Track(
        Key(0, .22f, .052f), Key(7, .54f), Key(12, .454f), Key(26, .81f, .025f),
        Key(39, 1.005f), Key(58, .956f), Key(68, 1.033f), Key(90, .993f), Key(121, 1f),
    )
    val pitch = Track(
        Key(0, 28f, 4f), Key(7, 54f), Key(13, 14f, -12f), Key(21, -96f, -12f),
        Key(28, -192f, -13.5f), Key(36, -257f, -4f), Key(42, -274f, -2.25f),
        Key(56, -318f, -4.2f), Key(64, -337f), Key(79, -319f), Key(97, -325.5f),
        Key(123, -270f - logoPitch * (180 / PI).toFloat()),
    )
    val roll = Track(
        Key(0, -15f), Key(13, 9f), Key(25, -9f, -2.3f), Key(38, -27f),
        Key(64, 3.5f), Key(85, -17.5f), Key(105, -10.8f), Key(132, -12f),
    )
    // Keep turning toward the lens even as the inside of the die passes the viewport corners.
    val approachPitch = Track(
        Key(0, pitch(LOGO_FRAME)), Key(300, -299f, .21f), Key(580, -180f, .68f),
        Key(800, 0f, .6f), Key(940, 53f, .23f), Key(APPROACH_MS, 90f, .08f),
    )
    val approachRoll = Track(
        Key(0, roll(LOGO_FRAME)), Key(420, -25f), Key(800, 9f, .06f), Key(APPROACH_MS, 26f, .04f),
    )
    val x = Track(
        Key(0, -12f), Key(13, -37f), Key(37, -4f, 1.8f), Key(60, 21f),
        Key(88, -3f), Key(105, 3f), Key(128, (-15f + 100.5f * sin(tilt)) * COIN_UNIT),
    )
    val y = Track(
        Key(0, 12f, -3f), Key(7, -8f), Key(13, 34f), Key(17, 10f, -12f),
        Key(40, -166f), Key(59, 21f, 18f), Key(64, 71f), Key(79, 8f), Key(99, 30f),
        Key(128, (-35f + 100.5f * cos(tilt)) * COIN_UNIT),
    )
    val base = Track(Key(60, 22f), Key(73, 87f), Key(88, 79f))
    val gap = Track(Key(63, 0f), Key(77, 75f), Key(95, 36f), Key(119, 43f))
    val spin = Track(Key(7, -12f), Key(24, 51f), Key(44, 0f))
    val backGlint = Track(Key(15, 490f), Key(27, -490f))
    val frontGlint = Track(Key(32, 490f), Key(59, -490f))
    val blueX = Track(Key(65, 0f), Key(79, -57f), Key(96, -16f), Key(119, -22f))
    val blueY = Track(Key(65, 0f), Key(79, -88f), Key(97, -35f), Key(122, -43f))
    val creamX = Track(Key(67, 0f), Key(84, 64f), Key(103, 24f), Key(128, 30f))
    val creamY = Track(Key(67, 0f), Key(85, -211f), Key(104, -108f), Key(132, -122f))
}

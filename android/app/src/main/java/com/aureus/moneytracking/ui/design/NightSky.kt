package com.aureus.moneytracking.ui.design

import androidx.compose.foundation.background
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import com.aureus.moneytracking.R
import kotlin.random.Random

@Composable
internal fun Modifier.skyBackground(): Modifier {
    if (!isNight) return background(Color(0xFF8FC9FC))
    return drawWithCache {
        val sky = Brush.verticalGradient(listOf(Color(0xFF122142), Color(0xFF254F85)))
        val centerX = size.width * .12f..size.width * .88f
        val balanceY = 95.dp.toPx()..210.dp.toPx()
        val stars = Path()
        val dust = Path()
        val random = Random(42)
        // A fixed sky behind the moving clouds. Keep the central balance free of bright stars.
        repeat(55) { index ->
            val x = random.nextFloat() * size.width
            val y = random.nextFloat() * size.height * .81f
            if (y < 28.dp.toPx() || y in balanceY && x in centerX) return@repeat
            val bright = index % 4 == 0
            val r = if (bright) 3.dp.toPx() else 1.dp.toPx()
            with(if (bright) stars else dust) {
                val d = if (bright) r * .15f else r * .7f
                moveTo(x, y - r)
                quadraticTo(x + d, y - d, x + r, y)
                quadraticTo(x + d, y + d, x, y + r)
                quadraticTo(x - d, y + d, x - r, y)
                quadraticTo(x - d, y - d, x, y - r)
                close()
            }
        }
        onDrawBehind {
            drawRect(sky)
            drawPath(dust, Color(0x8BDCEDFF))
            drawPath(stars, Color(0xCEDCEDFF))
        }
    }
}

// Cloud strips and long lists reuse the same few vectors. Parse each resource once per configuration.
internal val LocalNightArt = staticCompositionLocalOf<((Int) -> ImageVector)?> { null }

@Composable
internal fun rememberNightArt(): (Int) -> ImageVector {
    val resources = LocalResources.current
    val theme = LocalContext.current.theme
    return remember(LocalConfiguration.current, theme) {
        val vectors = mutableMapOf<Int, ImageVector>()
        val load: (Int) -> ImageVector = { id ->
            vectors.getOrPut(id) { ImageVector.vectorResource(theme, resources, id).atNight(id) }
        }
        load
    }
}

// Keep the original paths and transforms. A thin light rim separates dark outlines from navy tiles.
private fun ImageVector.atNight(id: Int): ImageVector {
    fun paint(brush: Brush?): Brush? {
        if (brush !is SolidColor) return brush
        val value = when (brush.value) {
            Color(0xFF19394D) -> Color(0xFF0A1B2C)
            Color(0xFFDAEFFF), Color(0xFFD4ECFF) -> Color(0xFF365B86)
            Color(0xFFF1F9FF) -> Color(0xFF284A77)
            Color(0xFFC0E3FF) -> Color(0xFF416899)
            Color(0xFFB4DDFF) -> Color(0xFF355A8A)
            Color(0xFFD6EDFF) -> if (id == R.drawable.awan_bank) Color(0xFF214369) else Color(0xFF2B4D7B)
            Color(0xFFEEF8FF) -> Color(0xFF23416A)
            Color(0xFFAEDAFF) -> Color(0xFF335C89)
            Color(0xFFFDFDF9) -> Color(0xFF101C2B)
            Color(0xFFDEEFFD) -> Color(0xFF233951)
            else -> return brush
        }
        return SolidColor(value)
    }
    val builder = ImageVector.Builder(name, defaultWidth, defaultHeight, viewportWidth, viewportHeight, autoMirror = autoMirror)
    fun append(group: VectorGroup) {
        for (part in group) when (part) {
            is VectorGroup -> {
                builder.addGroup(part.name, part.rotation, part.pivotX, part.pivotY, part.scaleX, part.scaleY,
                    part.translationX, part.translationY, part.clipPathData)
                append(part)
                builder.clearGroup()
            }
            is VectorPath -> {
                if ((part.stroke as? SolidColor)?.value == Color(0xFF19394D)) {
                    builder.addPath(part.pathData, stroke = SolidColor(Color(0x38C1DCF8)),
                        strokeLineWidth = part.strokeLineWidth + 2f, strokeLineCap = part.strokeLineCap,
                        strokeLineJoin = part.strokeLineJoin)
                }
                builder.addPath(part.pathData, part.pathFillType, part.name,
                    paint(part.fill), part.fillAlpha, paint(part.stroke), part.strokeAlpha, part.strokeLineWidth,
                    part.strokeLineCap, part.strokeLineJoin, part.strokeLineMiter, part.trimPathStart, part.trimPathEnd, part.trimPathOffset)
            }
        }
    }
    append(root)
    return builder.build()
}

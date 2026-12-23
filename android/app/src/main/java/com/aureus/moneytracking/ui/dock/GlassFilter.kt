package com.aureus.moneytracking.ui.dock

import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RenderEffect as ComposeEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

// Downsample only the frosted page, never the illustrations or text under the moving lens.
internal const val GlassScale = .33f

@RequiresApi(31)
internal fun pageEffect(size: Size, radius: Float, density: Float, padding: Float): ComposeEffect? = try {
    val color = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(1.5f) })
    val blur = density * 8f
    val frosted = RenderEffect.createBlurEffect(blur, blur, RenderEffect.createColorFilterEffect(color), Shader.TileMode.CLAMP)
    val refraction = if (Build.VERSION.SDK_INT >= 33) {
        lensShader()?.refract(size, radius, padding, 24f * density, 24f * density, depth = true)
    } else null
    (if (refraction == null) frosted else RenderEffect.createChainEffect(refraction, frosted)).asComposeRenderEffect()
} catch (_: RuntimeException) {
    null
}

@RequiresApi(33)
private fun lensShader() = try { RuntimeShader(LensShader) } catch (_: RuntimeException) { null }

@RequiresApi(33)
private fun RuntimeShader.refract(size: Size, radius: Float, padding: Float, height: Float, amount: Float, depth: Boolean): RenderEffect? {
    return try {
        setFloatUniform("size", size.width, size.height)
        setFloatUniform("offset", -padding, -padding)
        setFloatUniform("cornerRadii", radius, radius, radius, radius)
        setFloatUniform("refractionHeight", height)
        setFloatUniform("refractionAmount", -amount)
        setFloatUniform("depthEffect", if (depth) 1f else 0f)
        setFloatUniform("chromaticAberration", 1f)
        RenderEffect.createRuntimeShaderEffect(this, "content")
    } catch (_: RuntimeException) {
        null
    }
}

@RequiresApi(33)
internal class SelectionFilter(private val density: Float) {
    private val shader = lensShader()

    private var lastSize = Size.Unspecified
    private var lastLift = 0f
    private var lastEffect: ComposeEffect? = null

    fun edgeWidth(lift: Float): Float = 12f * density * lift

    fun effect(size: Size, lift: Float): ComposeEffect? {
        // Translation is applied to the layer, not to the shader uniforms.
        if (size == lastSize && lift == lastLift) return lastEffect
        val effect = shader?.refract(
            size, size.minDimension / 2f, 0f, edgeWidth(lift), 5f * density * lift, depth = false,
        )?.asComposeRenderEffect() ?: return null
        lastSize = size
        lastLift = lift
        lastEffect = effect
        return effect
    }
}

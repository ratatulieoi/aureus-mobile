package com.aureus.moneytracking.ui.dock

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.RenderEffect as ComposeEffect
import androidx.compose.ui.graphics.asComposeRenderEffect

internal fun interface GlassFilter {
    fun effect(size: Size, radius: Float, pill: Rect, padding: Float): ComposeEffect
}

@RequiresApi(31)
internal fun glassFilter(density: Float): GlassFilter? {
    val blur = try {
        RenderEffect.createBlurEffect(5f * density, 5f * density, Shader.TileMode.CLAMP)
    } catch (_: RuntimeException) {
        return null
    }
    val soft = blur.asComposeRenderEffect()
    val fallback = GlassFilter { _, _, _, _ -> soft }
    if (Build.VERSION.SDK_INT < 33) return fallback
    return try {
        RefractingGlass(density, blur, soft)
    } catch (_: RuntimeException) {
        fallback
    }
}

@RequiresApi(33)
private class RefractingGlass(
    density: Float,
    private val blur: RenderEffect,
    private val fallback: ComposeEffect,
) : GlassFilter {
    private var shader: RuntimeShader? = RuntimeShader(Refraction).apply { setFloatUniform("unitPx", density) }
    private var lastSize = Size.Zero
    private var lastPill = Rect.Zero
    private var lastEffect = fallback

    override fun effect(size: Size, radius: Float, pill: Rect, padding: Float): ComposeEffect {
        val lens = shader ?: return fallback
        if (size == lastSize && pill == lastPill) return lastEffect
        return try {
            lens.setFloatUniform("outer", size.width / 2f, size.height / 2f, radius, padding)
            lens.setFloatUniform("pill", pill.center.x, pill.center.y, pill.width / 2f, pill.height / 2f)
            val bend = RenderEffect.createRuntimeShaderEffect(lens, "scene")
            lastEffect = RenderEffect.createChainEffect(bend, blur).asComposeRenderEffect()
            lastSize = size
            lastPill = pill
            lastEffect
        } catch (_: RuntimeException) {
            // Stop retrying on a device that rejects a uniform or shader effect.
            shader = null
            fallback
        }
    }
}

// Displace a sample towards the centre of curvature of each rounded edge. The flat core stays still.
private const val Refraction = """
    uniform shader scene;
    uniform float unitPx;
    uniform float4 outer;
    uniform float4 pill;

    float2 bend(float2 p, float2 extent, float radius, float strength) {
        float2 core = max(extent - radius, float2(0.0));
        float2 normal = p - clamp(p, -core, core);
        float distanceToCore = length(normal);
        float depth = (radius - distanceToCore) / unitPx;
        float weight = smoothstep(-1.0, 1.5, depth) * (1.0 - smoothstep(1.5, 10.0, depth));
        return normal * (weight * strength * unitPx / max(distanceToCore, 1.0));
    }

    half4 main(float2 xy) {
        float2 p = xy - outer.w;
        float2 rim = bend(p - outer.xy, outer.xy, outer.z, 4.25);
        float2 lens = bend(p - pill.xy, pill.zw, min(pill.z, pill.w), 3.5);
        return scene.eval(xy - rim - lens);
    }
"""

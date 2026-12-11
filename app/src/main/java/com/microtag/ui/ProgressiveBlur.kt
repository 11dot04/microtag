package com.microtag.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.asComposeRenderEffect

/**
 * Progressive blur: content gets blurrier toward an edge instead of being cut or faded to nothing, so nothing hard
 * shows and the tiles keep their own colour (a plain fade over black turned the lime ones olive).
 *
 * One AGSL shader on the whole scrolling layer. Each pixel's blur radius depends only on how far down it is: full for
 * the first [holdPx] from the top, easing to nothing by [bandPx]. Below that it is a single sample, so the cost is
 * small. The bottom edge works the same way, mirrored. Needs Android 13 (AGSL); older versions get a short gradient instead (see DashboardScreen).
 */
object ProgressiveBlur {
    private const val AGSL = """
uniform shader content;
uniform float holdPx;
uniform float bandPx;
uniform float maxR;
uniform float strength;
uniform float heightPx;
uniform float botHoldPx;
uniform float botBandPx;
uniform float botStrength;
half4 main(float2 p) {
    // The top edge (strength: the docked numeral) and the bottom edge (botStrength: the search bar) blur by their own bands.
    float tt = (1.0 - smoothstep(holdPx, bandPx, p.y)) * strength;
    float tb = (1.0 - smoothstep(botHoldPx, botBandPx, heightPx - p.y)) * botStrength;
    float t = max(tt, tb);
    float r = maxR * t;
    half4 c = content.eval(p);
    if (r < 0.6) return c;
    // Each pixel turns its sample pattern by a different amount (interleaved gradient noise), so a coarse pattern
    // shows as fine grain instead of ghost copies of the tiles.
    float jitter = fract(52.9829189 * fract(dot(p, float2(0.06711056, 0.00583715)))) * 6.2831853;
    half4 acc = half4(0.0);
    float ws = 0.0;
    for (int i = 0; i < 36; i++) {
        float fi = float(i);
        float a = fi * 2.39996323 + jitter;
        float d = sqrt((fi + 0.5) / 36.0) * r;
        // Gaussian-ish weights: the middle counts most, so the result is smooth, not a flat box.
        float w = exp(-2.0 * (d * d) / (r * r));
        acc += content.eval(p + float2(cos(a), sin(a)) * d) * w;
        ws += w;
    }
    half4 b = acc / ws;
    return b * (1.0 - 0.3 * tt) * (1.0 - 0.12 * tb);
}
"""

    val supported: Boolean get() = Build.VERSION.SDK_INT >= 33

    fun newShader(): RuntimeShader? = if (supported) RuntimeShader(AGSL) else null

    /** Sets the effect on a layer. [strength] is 0 (nothing) to 1 (full). */
    fun apply(
        scope: GraphicsLayerScope, shader: RuntimeShader, holdPx: Float, bandPx: Float, maxRadiusPx: Float, strength: Float,
        /** The bottom edge: blur is full at the very bottom and eases out over [botBandPx]; [botStrength] 0 turns it off. */
        botHoldPx: Float = 0f, botBandPx: Float = 1f, botStrength: Float = 0f
    ) {
        if (strength <= 0.001f && botStrength <= 0.001f) { scope.renderEffect = null; return }
        shader.setFloatUniform("holdPx", holdPx)
        shader.setFloatUniform("bandPx", bandPx)
        shader.setFloatUniform("maxR", maxRadiusPx)
        shader.setFloatUniform("strength", strength)
        shader.setFloatUniform("heightPx", scope.size.height)
        shader.setFloatUniform("botHoldPx", botHoldPx)
        shader.setFloatUniform("botBandPx", botBandPx)
        shader.setFloatUniform("botStrength", botStrength)
        scope.renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }
}

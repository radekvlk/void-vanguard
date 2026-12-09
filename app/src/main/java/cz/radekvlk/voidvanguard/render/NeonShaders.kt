package cz.radekvlk.voidvanguard.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build

/**
 * Hardware-accelerated AGSL RuntimeShader effects (API 33+) with crisp Canvas radial-gradient fallback.
 */
class NeonShaders {
    private val shaderPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val fallbackPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var shockwaveShader: Any? = null

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shockwaveShader = runCatching {
                RuntimeShader(SHOCKWAVE_AGSL)
            }.getOrNull()
        }
    }

    fun drawShockwave(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        radiusPx: Float,
        progress: Float,
        colorArgb: Int
    ) {
        if (!cx.isFinite() || !cy.isFinite() || !radiusPx.isFinite() || radiusPx <= 4f) return
        val alpha = (1f - progress).coerceIn(0f, 1f)

        if (canvas.isHardwareAccelerated &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            shockwaveShader is RuntimeShader
        ) {
            val drawn = runCatching {
                val shader = shockwaveShader as RuntimeShader
                val r = Color.red(colorArgb) / 255f
                val g = Color.green(colorArgb) / 255f
                val b = Color.blue(colorArgb) / 255f
                shader.setFloatUniform("uCenter", cx, cy)
                shader.setFloatUniform("uRadius", radiusPx)
                shader.setFloatUniform("uWidth", (radiusPx * 0.22f).coerceIn(14f, 68f))
                shader.setFloatUniform("uColor", r, g, b, alpha)
                shaderPaint.shader = shader
                canvas.drawCircle(cx, cy, radiusPx + 48f, shaderPaint)
                true
            }.getOrDefault(false)
            if (drawn) return
        }

        // Crisp fallback for API 29-32 or if shader fails
        val innerStop = ((radiusPx - 28f) / radiusPx).coerceIn(0.4f, 0.92f)
        val aInt = (alpha * 220f).toInt().coerceIn(0, 255)
        val ringColor = Color.argb(aInt, Color.red(colorArgb), Color.green(colorArgb), Color.blue(colorArgb))
        val coreColor = Color.argb((alpha * 255f).toInt().coerceIn(0, 255), 255, 255, 255)
        fallbackPaint.shader = RadialGradient(
            cx,
            cy,
            radiusPx + 8f,
            intArrayOf(Color.TRANSPARENT, ringColor, coreColor, Color.TRANSPARENT),
            floatArrayOf(0f, innerStop, 0.95f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawCircle(cx, cy, radiusPx + 8f, fallbackPaint)
    }

    companion object {
        private const val SHOCKWAVE_AGSL = """
            uniform float2 uCenter;
            uniform float uRadius;
            uniform float uWidth;
            uniform float4 uColor;

            half4 main(float2 fragCoord) {
                float d = length(fragCoord - uCenter);
                float delta = abs(d - uRadius);
                float ring = smoothstep(uWidth, 0.0, delta);
                float core = smoothstep(uWidth * 0.28, 0.0, delta);
                float3 rgb = mix(uColor.rgb, float3(1.0), core * 0.7);
                float a = clamp(ring * uColor.a, 0.0, 1.0);
                return half4(rgb * a, a);
            }
        """
    }
}

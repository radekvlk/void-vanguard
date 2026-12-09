package cz.radekvlk.voidvanguard.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint

/**
 * Zero-allocation multi-layer Canvas shockwave rings safe across all GPUs (including Adreno 830).
 */
class NeonShaders {
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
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
        if (alpha <= 0.01f) return

        val r = Color.red(colorArgb)
        val g = Color.green(colorArgb)
        val b = Color.blue(colorArgb)
        val ringWidth = (radiusPx * 0.24f).coerceIn(14f, 52f)

        // Outer soft bloom
        ringPaint.color = Color.argb((alpha * 78f).toInt().coerceIn(0, 255), r, g, b)
        ringPaint.strokeWidth = ringWidth
        canvas.drawCircle(cx, cy, radiusPx, ringPaint)

        // Mid neon ring
        ringPaint.color = Color.argb((alpha * 195f).toInt().coerceIn(0, 255), r, g, b)
        ringPaint.strokeWidth = ringWidth * 0.42f
        canvas.drawCircle(cx, cy, radiusPx, ringPaint)

        // Inner bright white core
        ringPaint.color = Color.argb((alpha * 235f).toInt().coerceIn(0, 255), 255, 255, 255)
        ringPaint.strokeWidth = ringWidth * 0.14f
        canvas.drawCircle(cx, cy, radiusPx, ringPaint)
    }
}

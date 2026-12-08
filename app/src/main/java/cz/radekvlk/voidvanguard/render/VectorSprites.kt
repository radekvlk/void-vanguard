package cz.radekvlk.voidvanguard.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import cz.radekvlk.voidvanguard.engine.Boss
import cz.radekvlk.voidvanguard.engine.Enemy
import cz.radekvlk.voidvanguard.engine.EnemyState
import cz.radekvlk.voidvanguard.engine.EnemyType
import cz.radekvlk.voidvanguard.engine.PowerUp
import cz.radekvlk.voidvanguard.engine.PowerUpType
import cz.radekvlk.voidvanguard.engine.Ufo
import cz.radekvlk.voidvanguard.model.ShipChassis
import cz.radekvlk.voidvanguard.model.VisualTheme
import kotlin.math.sin

class VectorSprites {
    private val path = Path()
    private val rect = RectF()

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = Color.WHITE
    }

    fun drawPlayerShip(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        scale: Float,
        chassis: ShipChassis,
        primaryColor: Int,
        secondaryColor: Int,
        alpha: Int = 255,
        thrusterPulse: Float = 1f
    ) {
        path.reset()
        when (chassis) {
            ShipChassis.VANGUARD -> {
                path.moveTo(cx, cy - 23f * scale)
                path.lineTo(cx + 22f * scale, cy + 16f * scale)
                path.lineTo(cx + 8f * scale, cy + 10f * scale)
                path.lineTo(cx, cy + 20f * scale)
                path.lineTo(cx - 8f * scale, cy + 10f * scale)
                path.lineTo(cx - 22f * scale, cy + 16f * scale)
                path.close()
            }
            ShipChassis.PHANTOM -> {
                path.moveTo(cx, cy - 25f * scale)
                path.lineTo(cx + 14f * scale, cy - 2f * scale)
                path.lineTo(cx + 25f * scale, cy + 14f * scale)
                path.lineTo(cx + 9f * scale, cy + 17f * scale)
                path.lineTo(cx, cy + 10f * scale)
                path.lineTo(cx - 9f * scale, cy + 17f * scale)
                path.lineTo(cx - 25f * scale, cy + 14f * scale)
                path.lineTo(cx - 14f * scale, cy - 2f * scale)
                path.close()
            }
            ShipChassis.BASTION -> {
                path.moveTo(cx, cy - 21f * scale)
                path.lineTo(cx + 12f * scale, cy - 12f * scale)
                path.lineTo(cx + 26f * scale, cy + 4f * scale)
                path.lineTo(cx + 22f * scale, cy + 19f * scale)
                path.lineTo(cx + 8f * scale, cy + 14f * scale)
                path.lineTo(cx - 8f * scale, cy + 14f * scale)
                path.lineTo(cx - 22f * scale, cy + 19f * scale)
                path.lineTo(cx - 26f * scale, cy + 4f * scale)
                path.lineTo(cx - 12f * scale, cy - 12f * scale)
                path.close()
            }
        }

        // Translucent OLED body fill + neon bloom stroke + crisp white core
        fillPaint.color = withAlpha(primaryColor, (alpha * 0.18f).toInt())
        canvas.drawPath(path, fillPaint)

        glowPaint.color = withAlpha(primaryColor, (alpha * 0.42f).toInt())
        glowPaint.strokeWidth = 8.5f * scale
        canvas.drawPath(path, glowPaint)

        strokePaint.color = withAlpha(primaryColor, alpha)
        strokePaint.strokeWidth = 2.6f * scale
        canvas.drawPath(path, strokePaint)

        // Cockpit diamond
        fillPaint.color = withAlpha(Color.WHITE, (alpha * 0.92f).toInt())
        path.reset()
        path.moveTo(cx, cy - 11f * scale)
        path.lineTo(cx + 5f * scale, cy + 2f * scale)
        path.lineTo(cx, cy + 7f * scale)
        path.lineTo(cx - 5f * scale, cy + 2f * scale)
        path.close()
        canvas.drawPath(path, fillPaint)

        // Twin plasma thruster flame
        if (alpha > 150) {
            val flameLen = (9f + 7f * thrusterPulse) * scale
            fillPaint.color = withAlpha(secondaryColor, (alpha * 0.8f).toInt())
            canvas.drawCircle(cx - 9f * scale, cy + 15f * scale + flameLen * 0.25f, 3.2f * scale, fillPaint)
            canvas.drawCircle(cx + 9f * scale, cy + 15f * scale + flameLen * 0.25f, 3.2f * scale, fillPaint)
        }
    }

    fun drawWingman(canvas: Canvas, cx: Float, cy: Float, scale: Float, color: Int) {
        path.reset()
        path.moveTo(cx, cy - 10f * scale)
        path.lineTo(cx + 9f * scale, cy + 8f * scale)
        path.lineTo(cx, cy + 4f * scale)
        path.lineTo(cx - 9f * scale, cy + 8f * scale)
        path.close()
        fillPaint.color = withAlpha(color, 70)
        canvas.drawPath(path, fillPaint)
        strokePaint.color = color
        strokePaint.strokeWidth = 2f * scale
        canvas.drawPath(path, strokePaint)
    }

    fun drawEnemy(
        canvas: Canvas,
        enemy: Enemy,
        cx: Float,
        cy: Float,
        scale: Float,
        marchFrame: Int,
        theme: VisualTheme
    ) {
        val baseColor = when {
            enemy.hitFlashTimer > 0f -> Color.WHITE
            enemy.stunnedTimer > 0f -> 0xFF64B5F6.toInt()
            enemy.type == EnemyType.SCOUT -> theme.primaryNeonArgb.toInt()
            enemy.type == EnemyType.STRIKER -> theme.secondaryNeonArgb.toInt()
            enemy.type == EnemyType.AEGIS -> theme.shieldNeonArgb.toInt()
            enemy.type == EnemyType.SPLITTER -> 0xFFFFB000.toInt()
            enemy.type == EnemyType.MINI_DRONE -> 0xFFFFD166.toInt()
            enemy.type == EnemyType.WEAVER -> theme.bossNeonArgb.toInt()
            else -> theme.primaryNeonArgb.toInt()
        }

        val legSwing = if (marchFrame == 0) -3.5f * scale else 3.5f * scale
        val r = enemy.type.radius * scale

        path.reset()
        when (enemy.type) {
            EnemyType.SCOUT -> {
                // Sleek neon octopus silhouette
                path.moveTo(cx, cy - r * 0.9f)
                path.lineTo(cx + r * 0.85f, cy - r * 0.1f)
                path.lineTo(cx + r * 0.95f, cy + r * 0.65f + legSwing)
                path.lineTo(cx + r * 0.35f, cy + r * 0.35f)
                path.lineTo(cx, cy + r * 0.78f - legSwing * 0.5f)
                path.lineTo(cx - r * 0.35f, cy + r * 0.35f)
                path.lineTo(cx - r * 0.95f, cy + r * 0.65f + legSwing)
                path.lineTo(cx - r * 0.85f, cy - r * 0.1f)
                path.close()
            }
            EnemyType.STRIKER -> {
                // Wide cyber crab with twin cannons
                path.moveTo(cx - r * 0.5f, cy - r * 0.85f)
                path.lineTo(cx + r * 0.5f, cy - r * 0.85f)
                path.lineTo(cx + r * 1.0f, cy - r * 0.15f)
                path.lineTo(cx + r * 0.78f, cy + r * 0.85f + legSwing * 0.7f)
                path.lineTo(cx + r * 0.35f, cy + r * 0.45f)
                path.lineTo(cx - r * 0.35f, cy + r * 0.45f)
                path.lineTo(cx - r * 0.78f, cy + r * 0.85f + legSwing * 0.7f)
                path.lineTo(cx - r * 1.0f, cy - r * 0.15f)
                path.close()
            }
            EnemyType.AEGIS -> {
                // Heavy hexagonal armored squid
                path.moveTo(cx, cy - r * 0.95f)
                path.lineTo(cx + r * 0.9f, cy - r * 0.35f)
                path.lineTo(cx + r * 0.75f, cy + r * 0.7f)
                path.lineTo(cx, cy + r * 0.92f)
                path.lineTo(cx - r * 0.75f, cy + r * 0.7f)
                path.lineTo(cx - r * 0.9f, cy - r * 0.35f)
                path.close()
            }
            EnemyType.SPLITTER -> {
                // Twin-core diamond carrier
                path.moveTo(cx, cy - r * 0.95f)
                path.lineTo(cx + r * 1.0f, cy)
                path.lineTo(cx + r * 0.45f, cy + r * 0.85f)
                path.lineTo(cx, cy + r * 0.4f)
                path.lineTo(cx - r * 0.45f, cy + r * 0.85f)
                path.lineTo(cx - r * 1.0f, cy)
                path.close()
            }
            EnemyType.MINI_DRONE -> {
                path.moveTo(cx, cy - r)
                path.lineTo(cx + r, cy + r * 0.55f)
                path.lineTo(cx, cy + r * 0.25f)
                path.lineTo(cx - r, cy + r * 0.55f)
                path.close()
            }
            EnemyType.WEAVER -> {
                // Quantum hourglass interceptor
                path.moveTo(cx - r * 0.85f, cy - r * 0.8f)
                path.lineTo(cx + r * 0.85f, cy - r * 0.8f)
                path.lineTo(cx + r * 0.32f, cy)
                path.lineTo(cx + r * 0.9f, cy + r * 0.8f)
                path.lineTo(cx - r * 0.9f, cy + r * 0.8f)
                path.lineTo(cx - r * 0.32f, cy)
                path.close()
            }
        }

        fillPaint.color = withAlpha(baseColor, 48)
        canvas.drawPath(path, fillPaint)

        glowPaint.color = withAlpha(baseColor, 95)
        glowPaint.strokeWidth = 6.5f * scale
        canvas.drawPath(path, glowPaint)

        strokePaint.color = baseColor
        strokePaint.strokeWidth = 2.2f * scale
        canvas.drawPath(path, strokePaint)

        // Glowing eyes / core
        fillPaint.color = if (enemy.fireTelegraphTimer > 0f) Color.WHITE else baseColor
        canvas.drawCircle(cx - r * 0.3f, cy - r * 0.08f, 2.4f * scale, fillPaint)
        canvas.drawCircle(cx + r * 0.3f, cy - r * 0.08f, 2.4f * scale, fillPaint)

        // Front shield arc for Aegis
        if (enemy.frontShieldHp > 0) {
            val shieldColor = theme.shieldNeonArgb.toInt()
            rect.set(cx - r * 1.15f, cy - r * 0.3f, cx + r * 1.15f, cy + r * 1.25f)
            glowPaint.color = withAlpha(shieldColor, 110)
            glowPaint.strokeWidth = 6f * scale
            canvas.drawArc(rect, 20f, 140f, false, glowPaint)
            strokePaint.color = shieldColor
            strokePaint.strokeWidth = 2.6f * scale
            canvas.drawArc(rect, 20f, 140f, false, strokePaint)
        }

        // Telegraph ring when Weaver is about to blink
        if (enemy.state == EnemyState.BLINK_TELEGRAPH) {
            strokePaint.color = withAlpha(theme.secondaryNeonArgb.toInt(), 210)
            strokePaint.strokeWidth = 2f * scale
            canvas.drawCircle(cx, cy, r * (1.3f + 0.3f * sin(enemy.blinkTimer * 22f)), strokePaint)
        }
    }

    fun drawUfo(canvas: Canvas, ufo: Ufo, cx: Float, cy: Float, scale: Float, time: Float) {
        val color = if (ufo.hitFlash > 0f) Color.WHITE else 0xFFFFE066.toInt()
        val rx = 30f * scale
        val ry = 11f * scale

        rect.set(cx - rx, cy - ry, cx + rx, cy + ry)
        fillPaint.color = withAlpha(color, 55)
        canvas.drawOval(rect, fillPaint)
        glowPaint.color = withAlpha(color, 115)
        glowPaint.strokeWidth = 7f * scale
        canvas.drawOval(rect, glowPaint)
        strokePaint.color = color
        strokePaint.strokeWidth = 2.4f * scale
        canvas.drawOval(rect, strokePaint)

        // Upper dome
        rect.set(cx - rx * 0.45f, cy - ry * 1.85f, cx + rx * 0.45f, cy)
        canvas.drawArc(rect, 180f, 180f, false, strokePaint)

        // Running lights
        for (i in -2..2) {
            val pulse = ((sin(time * 12f + i) + 1f) * 0.5f * 200f + 55f).toInt()
            fillPaint.color = Color.argb(pulse, 255, 60, 150)
            canvas.drawCircle(cx + i * 9.5f * scale, cy, 2.3f * scale, fillPaint)
        }
    }

    fun drawBoss(
        canvas: Canvas,
        boss: Boss,
        cx: Float,
        cy: Float,
        scale: Float,
        theme: VisualTheme
    ) {
        val mainColor = when {
            boss.hitFlashTimer > 0f -> Color.WHITE
            boss.stunnedTimer > 0f -> 0xFF64B5F6.toInt()
            boss.phase == 2 -> theme.dangerNeonArgb.toInt()
            else -> theme.bossNeonArgb.toInt()
        }
        val hw = boss.width * 0.5f * scale
        val hh = boss.height * 0.5f * scale

        path.reset()
        path.moveTo(cx - hw * 0.65f, cy - hh)
        path.lineTo(cx + hw * 0.65f, cy - hh)
        path.lineTo(cx + hw, cy - hh * 0.1f)
        path.lineTo(cx + hw * 0.78f, cy + hh * 0.85f)
        path.lineTo(cx + hw * 0.25f, cy + hh)
        path.lineTo(cx - hw * 0.25f, cy + hh)
        path.lineTo(cx - hw * 0.78f, cy + hh * 0.85f)
        path.lineTo(cx - hw, cy - hh * 0.1f)
        path.close()

        fillPaint.color = withAlpha(mainColor, 55)
        canvas.drawPath(path, fillPaint)
        glowPaint.color = withAlpha(mainColor, 110)
        glowPaint.strokeWidth = 9f * scale
        canvas.drawPath(path, glowPaint)
        strokePaint.color = mainColor
        strokePaint.strokeWidth = 3f * scale
        canvas.drawPath(path, strokePaint)

        // Reactor core
        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, 13f * scale, fillPaint)
        corePaint.color = mainColor
        corePaint.strokeWidth = 2.5f * scale
        canvas.drawCircle(cx, cy, 21f * scale, corePaint)

        // Turrets
        for (t in boss.turrets) {
            if (!t.isAlive) continue
            val tx = cx + t.offsetX * scale
            val ty = cy + t.offsetY * scale
            val tColor = if (t.hitFlash > 0f) Color.WHITE else theme.secondaryNeonArgb.toInt()
            fillPaint.color = withAlpha(tColor, 90)
            canvas.drawCircle(tx, ty, 15f * scale, fillPaint)
            strokePaint.color = tColor
            strokePaint.strokeWidth = 2.4f * scale
            canvas.drawCircle(tx, ty, 15f * scale, strokePaint)
        }
    }

    fun drawPowerUp(canvas: Canvas, pu: PowerUp, cx: Float, cy: Float, scale: Float, time: Float) {
        val color = pu.type.accentArgb.toInt()
        val r = pu.radius * scale
        if (pu.type == PowerUpType.STAR_CORE) {
            path.reset()
            path.moveTo(cx, cy - r * 0.9f)
            path.lineTo(cx + r * 0.75f, cy)
            path.lineTo(cx, cy + r * 0.9f)
            path.lineTo(cx - r * 0.75f, cy)
            path.close()
            fillPaint.color = withAlpha(color, 180)
            canvas.drawPath(path, fillPaint)
            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = 1.6f * scale
            canvas.drawPath(path, strokePaint)
            return
        }

        val pulse = 1f + 0.1f * sin(time * 9f)
        fillPaint.color = withAlpha(color, 65)
        canvas.drawCircle(cx, cy, r * pulse, fillPaint)
        strokePaint.color = color
        strokePaint.strokeWidth = 2.4f * scale
        canvas.drawCircle(cx, cy, r * pulse, strokePaint)
    }

    companion object {
        fun withAlpha(argb: Int, alpha: Int): Int {
            val a = alpha.coerceIn(0, 255)
            return Color.argb(a, Color.red(argb), Color.green(argb), Color.blue(argb))
        }
    }
}

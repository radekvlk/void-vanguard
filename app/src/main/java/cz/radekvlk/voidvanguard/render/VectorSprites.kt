package cz.radekvlk.voidvanguard.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import cz.radekvlk.voidvanguard.engine.Boss
import cz.radekvlk.voidvanguard.engine.BossArchetype
import cz.radekvlk.voidvanguard.engine.Enemy
import cz.radekvlk.voidvanguard.engine.EnemyState
import cz.radekvlk.voidvanguard.engine.EnemyType
import cz.radekvlk.voidvanguard.engine.PixelExplosion
import cz.radekvlk.voidvanguard.engine.PowerUp
import cz.radekvlk.voidvanguard.engine.PowerUpType
import cz.radekvlk.voidvanguard.engine.Ufo
import cz.radekvlk.voidvanguard.engine.WorldCoords
import cz.radekvlk.voidvanguard.model.ShipChassis
import cz.radekvlk.voidvanguard.model.VisualTheme
import kotlin.math.cos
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
                path.moveTo(cx, cy - 24f * scale)
                path.lineTo(cx + 22f * scale, cy + 16f * scale)
                path.lineTo(cx + 8f * scale, cy + 10f * scale)
                path.lineTo(cx, cy + 20f * scale)
                path.lineTo(cx - 8f * scale, cy + 10f * scale)
                path.lineTo(cx - 22f * scale, cy + 16f * scale)
                path.close()
            }
            ShipChassis.PHANTOM -> {
                path.moveTo(cx, cy - 26f * scale)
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
                path.moveTo(cx, cy - 22f * scale)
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

        fillPaint.color = withAlpha(primaryColor, (alpha * 0.22f).toInt())
        canvas.drawPath(path, fillPaint)

        glowPaint.color = withAlpha(primaryColor, (alpha * 0.48f).toInt())
        glowPaint.strokeWidth = 9.5f * scale
        canvas.drawPath(path, glowPaint)

        strokePaint.color = withAlpha(primaryColor, alpha)
        strokePaint.strokeWidth = 2.7f * scale
        canvas.drawPath(path, strokePaint)

        // Cockpit crystal core
        fillPaint.color = withAlpha(Color.WHITE, (alpha * 0.94f).toInt())
        path.reset()
        path.moveTo(cx, cy - 12f * scale)
        path.lineTo(cx + 5f * scale, cy + 2f * scale)
        path.lineTo(cx, cy + 7f * scale)
        path.lineTo(cx - 5f * scale, cy + 2f * scale)
        path.close()
        canvas.drawPath(path, fillPaint)

        // Glowing vertical ion thrusters
        if (alpha > 150) {
            val flameH = (11f + 9f * thrusterPulse) * scale
            fillPaint.color = withAlpha(primaryColor, (alpha * 0.55f).toInt())
            canvas.drawOval(
                cx - 12.5f * scale, cy + 13f * scale,
                cx - 5.5f * scale, cy + 13f * scale + flameH,
                fillPaint
            )
            canvas.drawOval(
                cx + 5.5f * scale, cy + 13f * scale,
                cx + 12.5f * scale, cy + 13f * scale + flameH,
                fillPaint
            )
            fillPaint.color = withAlpha(Color.WHITE, (alpha * 0.85f).toInt())
            canvas.drawCircle(cx - 9f * scale, cy + 16f * scale, 2.3f * scale, fillPaint)
            canvas.drawCircle(cx + 9f * scale, cy + 16f * scale, 2.3f * scale, fillPaint)
        }
    }

    fun drawMiniShipIcon(canvas: Canvas, cx: Float, cy: Float, scale: Float, color: Int) {
        path.reset()
        path.moveTo(cx, cy - 9f * scale)
        path.lineTo(cx + 8f * scale, cy + 6f * scale)
        path.lineTo(cx + 3f * scale, cy + 4f * scale)
        path.lineTo(cx, cy + 8f * scale)
        path.lineTo(cx - 3f * scale, cy + 4f * scale)
        path.lineTo(cx - 8f * scale, cy + 6f * scale)
        path.close()

        fillPaint.color = withAlpha(color, 130)
        canvas.drawPath(path, fillPaint)
        strokePaint.color = color
        strokePaint.strokeWidth = 1.6f * scale
        canvas.drawPath(path, strokePaint)
    }

    fun drawWingman(canvas: Canvas, cx: Float, cy: Float, scale: Float, color: Int) {
        path.reset()
        path.moveTo(cx, cy - 10f * scale)
        path.lineTo(cx + 9f * scale, cy + 8f * scale)
        path.lineTo(cx, cy + 4f * scale)
        path.lineTo(cx - 9f * scale, cy + 8f * scale)
        path.close()
        fillPaint.color = withAlpha(color, 85)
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
        theme: VisualTheme,
        classicStyle: Boolean = false,
        worldY: Float = enemy.y
    ) {
        val frame = marchFrame % 2
        val matrix = when (enemy.type) {
            EnemyType.CLASSIC_SQUID -> if (frame == 0) SQUID_0 else SQUID_1
            EnemyType.CLASSIC_CRAB -> if (frame == 0) CRAB_0 else CRAB_1
            EnemyType.CLASSIC_OCTOPUS -> if (frame == 0) OCTOPUS_0 else OCTOPUS_1
            EnemyType.SCOUT -> if (frame == 0) OCTOPUS_0 else OCTOPUS_1
            EnemyType.STRIKER -> if (frame == 0) CRAB_0 else CRAB_1
            EnemyType.AEGIS -> if (frame == 0) SQUID_0 else SQUID_1
            EnemyType.SPLITTER -> if (frame == 0) SPLITTER_0 else SPLITTER_1
            EnemyType.MINI_DRONE -> MINI_0
            EnemyType.WEAVER -> if (frame == 0) WEAVER_0 else WEAVER_1
        }

        if (classicStyle) {
            val bandColor = when {
                enemy.hitFlashTimer > 0f -> Color.WHITE
                worldY >= WorldCoords.BUNKER_Y - 68f -> 0xFF33FF55.toInt()
                else -> 0xFFF5FFF8.toInt()
            }
            val cell = (enemy.type.radius * 0.21f) * scale
            drawClassicPixelMatrix(
                canvas = canvas,
                matrix = matrix,
                cx = cx,
                cy = cy,
                cellPx = cell,
                color = bandColor,
                glowAlpha = 46
            )
            if (enemy.frontShieldHp > 0) {
                val shieldColor = 0xFF33FF55.toInt()
                val r = enemy.type.radius * scale
                rect.set(cx - r * 1.18f, cy - r * 0.2f, cx + r * 1.18f, cy + r * 1.25f)
                strokePaint.color = shieldColor
                strokePaint.strokeWidth = 2.4f * scale
                canvas.drawArc(rect, 20f, 140f, false, strokePaint)
            }
            return
        }

        val rowBand = ((enemy.homeY - 140f) / 56f).toInt()
        val baseColor = when {
            enemy.hitFlashTimer > 0f -> Color.WHITE
            enemy.stunnedTimer > 0f -> 0xFF64B5F6.toInt()
            enemy.type == EnemyType.SCOUT || enemy.type == EnemyType.CLASSIC_OCTOPUS ->
                if (rowBand % 2 == 0) 0xFF2BFF88.toInt() else 0xFFFFB000.toInt()
            enemy.type == EnemyType.STRIKER || enemy.type == EnemyType.CLASSIC_CRAB ->
                if (rowBand == 0) 0xFF00F0FF.toInt() else 0xFFFF3DF0.toInt()
            enemy.type == EnemyType.AEGIS || enemy.type == EnemyType.CLASSIC_SQUID -> 0xFFFFC83D.toInt()
            enemy.type == EnemyType.SPLITTER -> 0xFFFF4D6D.toInt()
            enemy.type == EnemyType.MINI_DRONE -> 0xFFFFE066.toInt()
            enemy.type == EnemyType.WEAVER -> 0xFFC75BFF.toInt()
            else -> theme.primaryNeonArgb.toInt()
        }

        val cell = (enemy.type.radius * 0.21f) * scale
        drawPixelCrystalMatrix(
            canvas = canvas,
            matrix = matrix,
            cx = cx,
            cy = cy,
            cellPx = cell,
            color = baseColor,
            eyeFlash = enemy.fireTelegraphTimer > 0f
        )

        // Front curved energy shield for Aegis
        if (enemy.frontShieldHp > 0) {
            val shieldColor = 0xFF2BFF88.toInt()
            val r = enemy.type.radius * scale
            rect.set(cx - r * 1.18f, cy - r * 0.2f, cx + r * 1.18f, cy + r * 1.25f)
            glowPaint.color = withAlpha(shieldColor, 125)
            glowPaint.strokeWidth = 6f * scale
            canvas.drawArc(rect, 20f, 140f, false, glowPaint)
            strokePaint.color = shieldColor
            strokePaint.strokeWidth = 2.6f * scale
            canvas.drawArc(rect, 20f, 140f, false, strokePaint)
        }

        if (enemy.state == EnemyState.BLINK_TELEGRAPH) {
            val r = enemy.type.radius * scale
            strokePaint.color = withAlpha(0xFFC75BFF.toInt(), 220)
            strokePaint.strokeWidth = 2.2f * scale
            canvas.drawCircle(cx, cy, r * (1.3f + 0.25f * sin(enemy.blinkTimer * 22f)), strokePaint)
        }
    }

    fun drawClassicCannon(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        scale: Float,
        color: Int,
        alpha: Int = 255
    ) {
        val cell = 3.8f * scale
        drawClassicPixelMatrix(
            canvas = canvas,
            matrix = CLASSIC_CANNON,
            cx = cx,
            cy = cy,
            cellPx = cell,
            color = withAlpha(color, alpha),
            glowAlpha = (alpha * 0.22f).toInt()
        )
    }

    fun drawClassicMiniCannonIcon(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        scale: Float,
        color: Int
    ) {
        val cell = 1.65f * scale
        drawClassicPixelMatrix(
            canvas = canvas,
            matrix = CLASSIC_CANNON,
            cx = cx,
            cy = cy,
            cellPx = cell,
            color = color,
            glowAlpha = 36
        )
    }

    fun drawClassicUfo(
        canvas: Canvas,
        ufo: Ufo,
        cx: Float,
        cy: Float,
        scale: Float
    ) {
        val color = if (ufo.hitFlash > 0f) Color.WHITE else 0xFFFF2A3C.toInt()
        drawClassicPixelMatrix(
            canvas = canvas,
            matrix = CLASSIC_UFO,
            cx = cx,
            cy = cy,
            cellPx = 3.9f * scale,
            color = color,
            glowAlpha = 58
        )
    }

    fun drawPixelExplosion(
        canvas: Canvas,
        explosion: PixelExplosion,
        cx: Float,
        cy: Float,
        scale: Float,
        time: Float
    ) {
        val matrix = when {
            explosion.isPlayer -> if (((time * 18f).toInt() % 2) == 0) CLASSIC_PLAYER_EXPLOSION_0 else CLASSIC_PLAYER_EXPLOSION_1
            else -> CLASSIC_EXPLOSION
        }
        val cell = when {
            explosion.isPlayer -> 3.8f * scale
            explosion.isUfo -> 4.2f * scale
            else -> 3.4f * scale
        }
        val alpha = ((explosion.life / explosion.maxLife).coerceIn(0.25f, 1f) * 255f).toInt()
        drawClassicPixelMatrix(
            canvas = canvas,
            matrix = matrix,
            cx = cx,
            cy = cy,
            cellPx = cell,
            color = withAlpha(explosion.colorArgb.toInt(), alpha),
            glowAlpha = 50
        )
    }

    fun drawClassicScoreTableSprite(
        canvas: Canvas,
        kind: Int,
        cx: Float,
        cy: Float,
        cellPx: Float,
        color: Int
    ) {
        val matrix = when (kind) {
            0 -> CLASSIC_UFO
            1 -> SQUID_0
            2 -> CRAB_0
            else -> OCTOPUS_0
        }
        drawClassicPixelMatrix(
            canvas = canvas,
            matrix = matrix,
            cx = cx,
            cy = cy,
            cellPx = cellPx,
            color = color,
            glowAlpha = 45
        )
    }

    private fun drawClassicPixelMatrix(
        canvas: Canvas,
        matrix: Array<String>,
        cx: Float,
        cy: Float,
        cellPx: Float,
        color: Int,
        glowAlpha: Int
    ) {
        val rows = matrix.size
        val cols = matrix[0].length
        val startX = cx - (cols * cellPx) * 0.5f
        val startY = cy - (rows * cellPx) * 0.5f
        val bloomColor = withAlpha(color, glowAlpha)
        val overlap = cellPx * 0.04f

        for (r in 0 until rows) {
            val rowStr = matrix[r]
            for (c in 0 until cols) {
                if (rowStr[c] == '.') continue
                val x0 = startX + c * cellPx
                val y0 = startY + r * cellPx

                if (glowAlpha > 0) {
                    fillPaint.color = bloomColor
                    canvas.drawRect(
                        x0 - cellPx * 0.18f,
                        y0 - cellPx * 0.18f,
                        x0 + cellPx * 1.18f,
                        y0 + cellPx * 1.18f,
                        fillPaint
                    )
                }

                fillPaint.color = color
                canvas.drawRect(
                    x0 - overlap,
                    y0 - overlap,
                    x0 + cellPx + overlap,
                    y0 + cellPx + overlap,
                    fillPaint
                )
            }
        }
    }

    private fun drawPixelCrystalMatrix(
        canvas: Canvas,
        matrix: Array<String>,
        cx: Float,
        cy: Float,
        cellPx: Float,
        color: Int,
        eyeFlash: Boolean
    ) {
        val rows = matrix.size
        val cols = matrix[0].length
        val startX = cx - (cols * cellPx) * 0.5f
        val startY = cy - (rows * cellPx) * 0.5f
        val bloomColor = withAlpha(color, 72)
        val coreColor = if (eyeFlash) Color.WHITE else withAlpha(Color.WHITE, 140)
        val pad = cellPx * 0.10f
        val corner = cellPx * 0.22f

        for (r in 0 until rows) {
            val rowStr = matrix[r]
            for (c in 0 until cols) {
                val ch = rowStr[c]
                if (ch == '.') continue
                val x0 = startX + c * cellPx
                val y0 = startY + r * cellPx

                // Outer bloom halo
                fillPaint.color = bloomColor
                rect.set(x0 - cellPx * 0.22f, y0 - cellPx * 0.22f, x0 + cellPx * 1.22f, y0 + cellPx * 1.22f)
                canvas.drawRoundRect(rect, corner * 1.5f, corner * 1.5f, fillPaint)

                // Crisp crystal pixel block
                fillPaint.color = if (ch == 'E' && eyeFlash) Color.WHITE else color
                rect.set(x0 + pad, y0 + pad, x0 + cellPx - pad, y0 + cellPx - pad)
                canvas.drawRoundRect(rect, corner, corner, fillPaint)

                // Inner specular jewel dot
                if (ch == '#') {
                    fillPaint.color = coreColor
                    rect.set(
                        x0 + cellPx * 0.28f,
                        y0 + cellPx * 0.28f,
                        x0 + cellPx * 0.72f,
                        y0 + cellPx * 0.72f
                    )
                    canvas.drawRoundRect(rect, corner * 0.5f, corner * 0.5f, fillPaint)
                }
            }
        }
    }

    fun drawUfo(canvas: Canvas, ufo: Ufo, cx: Float, cy: Float, scale: Float, time: Float) {
        val color = if (ufo.hitFlash > 0f) Color.WHITE else 0xFFFF3B5C.toInt()
        val gold = 0xFFFFE066.toInt()
        val rx = 34f * scale
        val ry = 12f * scale

        // Speed trail
        val trailDir = if (ufo.vx >= 0f) -1f else 1f
        for (i in 1..3) {
            fillPaint.color = withAlpha(gold, 65 - i * 18)
            canvas.drawLine(
                cx,
                cy + (i - 2) * 3.5f * scale,
                cx + trailDir * (54f + i * 14f) * scale,
                cy + (i - 2) * 3.5f * scale,
                fillPaint.apply { strokeWidth = 2.2f * scale }
            )
        }

        rect.set(cx - rx, cy - ry, cx + rx, cy + ry)
        fillPaint.color = withAlpha(color, 75)
        canvas.drawOval(rect, fillPaint)
        glowPaint.color = withAlpha(color, 130)
        glowPaint.strokeWidth = 8f * scale
        canvas.drawOval(rect, glowPaint)
        strokePaint.color = color
        strokePaint.strokeWidth = 2.5f * scale
        canvas.drawOval(rect, strokePaint)

        // Glowing golden upper dome
        rect.set(cx - rx * 0.46f, cy - ry * 1.9f, cx + rx * 0.46f, cy)
        fillPaint.color = withAlpha(gold, 80)
        canvas.drawArc(rect, 180f, 180f, true, fillPaint)
        strokePaint.color = gold
        strokePaint.strokeWidth = 2.2f * scale
        canvas.drawArc(rect, 180f, 180f, false, strokePaint)

        for (i in -2..2) {
            val pulse = ((sin(time * 14f + i) + 1f) * 0.5f * 200f + 55f).toInt()
            fillPaint.color = Color.argb(pulse, 255, 230, 120)
            canvas.drawCircle(cx + i * 11f * scale, cy, 2.4f * scale, fillPaint)
        }
    }

    fun drawBoss(
        canvas: Canvas,
        boss: Boss,
        cx: Float,
        cy: Float,
        scale: Float,
        time: Float,
        theme: VisualTheme
    ) {
        val flash = boss.hitFlashTimer > 0f
        val stunned = boss.stunnedTimer > 0f
        val enraged = boss.phase == 2

        when (boss.archetype) {
            BossArchetype.CYBER_KRAKEN -> drawCyberKrakenBoss(canvas, boss, cx, cy, scale, time, flash, stunned, enraged)
            BossArchetype.IRON_SCORPION -> drawIronScorpionBoss(canvas, boss, cx, cy, scale, time, flash, stunned, enraged)
            BossArchetype.HYDRA_CARRIER -> drawHydraCarrierBoss(canvas, boss, cx, cy, scale, time, flash, stunned, enraged)
            BossArchetype.QUANTUM_PHANTOM -> drawQuantumPhantomBoss(canvas, boss, cx, cy, scale, time, flash, stunned, enraged)
            BossArchetype.OMEGA_INVADER -> drawOmegaInvaderBoss(canvas, boss, cx, cy, scale, time, flash, stunned, enraged)
        }

        // Protective core shield barrier while turrets are alive
        if (boss.hasActiveTurretShield) {
            val shieldRx = boss.width * 0.34f * scale
            val shieldRy = boss.height * 0.62f * scale
            val shieldAlpha = (100 + 60 * ((sin(time * 9f) + 1f) * 0.5f)).toInt()
            rect.set(cx - shieldRx, cy - shieldRy, cx + shieldRx, cy + shieldRy)
            glowPaint.color = withAlpha(0xFF00F0FF.toInt(), shieldAlpha / 2)
            glowPaint.strokeWidth = 7f * scale
            canvas.drawArc(rect, 15f, 150f, false, glowPaint)
            strokePaint.color = withAlpha(0xFF00F0FF.toInt(), shieldAlpha)
            strokePaint.strokeWidth = 2.4f * scale
            canvas.drawArc(rect, 15f, 150f, false, strokePaint)
        }

        // Draw destructible turrets consistently on top of every boss hull
        for (t in boss.turrets) {
            if (!t.isAlive) continue
            val tx = cx + t.offsetX * scale
            val ty = cy + t.offsetY * scale
            val tColor = when {
                t.hitFlash > 0f -> Color.WHITE
                enraged -> 0xFFFF3B5C.toInt()
                else -> 0xFFFFE066.toInt()
            }
            fillPaint.color = withAlpha(tColor, 85)
            canvas.drawCircle(tx, ty, 15.5f * scale, fillPaint)
            glowPaint.color = withAlpha(tColor, 115)
            glowPaint.strokeWidth = 6f * scale
            canvas.drawCircle(tx, ty, 15.5f * scale, glowPaint)
            strokePaint.color = tColor
            strokePaint.strokeWidth = 2.4f * scale
            canvas.drawCircle(tx, ty, 15.5f * scale, strokePaint)
            fillPaint.color = Color.WHITE
            canvas.drawCircle(tx, ty, 4.5f * scale, fillPaint)
        }
    }

    private fun drawCyberKrakenBoss(
        canvas: Canvas,
        boss: Boss,
        cx: Float,
        cy: Float,
        scale: Float,
        time: Float,
        flash: Boolean,
        stunned: Boolean,
        enraged: Boolean
    ) {
        val main = bossColor(0xFF2BFF88.toInt(), 0xFF00F0FF.toInt(), flash, stunned, enraged)
        val accent = 0xFF00F0FF.toInt()
        val hw = boss.width * 0.48f * scale
        val hh = boss.height * 0.48f * scale

        // 6 animated waving neon tentacles underneath
        for (i in -3..2) {
            val baseX = cx + (i + 0.5f) * (hw * 0.30f)
            val wave = sin(time * 5.2f + i * 1.1f) * 14f * scale
            path.reset()
            path.moveTo(baseX, cy + hh * 0.35f)
            path.quadTo(baseX + wave, cy + hh * 1.1f, baseX - wave * 0.6f, cy + hh * 1.65f)
            glowPaint.color = withAlpha(accent, 95)
            glowPaint.strokeWidth = 8f * scale
            canvas.drawPath(path, glowPaint)
            strokePaint.color = accent
            strokePaint.strokeWidth = 3f * scale
            canvas.drawPath(path, strokePaint)
        }

        // Giant domed Kraken head
        path.reset()
        path.moveTo(cx, cy - hh * 1.1f)
        path.cubicTo(cx + hw * 0.95f, cy - hh * 0.95f, cx + hw, cy + hh * 0.2f, cx + hw * 0.72f, cy + hh * 0.65f)
        path.lineTo(cx - hw * 0.72f, cy + hh * 0.65f)
        path.cubicTo(cx - hw, cy + hh * 0.2f, cx - hw * 0.95f, cy - hh * 0.95f, cx, cy - hh * 1.1f)
        path.close()
        drawNeonHull(canvas, path, main, scale)

        // Glowing pixel eyes
        fillPaint.color = Color.WHITE
        canvas.drawRoundRect(cx - 42f * scale, cy - 12f * scale, cx - 18f * scale, cy + 6f * scale, 4f * scale, 4f * scale, fillPaint)
        canvas.drawRoundRect(cx + 18f * scale, cy - 12f * scale, cx + 42f * scale, cy + 6f * scale, 4f * scale, 4f * scale, fillPaint)
    }

    private fun drawIronScorpionBoss(
        canvas: Canvas,
        boss: Boss,
        cx: Float,
        cy: Float,
        scale: Float,
        time: Float,
        flash: Boolean,
        stunned: Boolean,
        enraged: Boolean
    ) {
        val main = bossColor(0xFFFFB000.toInt(), 0xFFFF3B5C.toInt(), flash, stunned, enraged)
        val crimson = 0xFFFF3B5C.toInt()
        val hw = boss.width * 0.5f * scale
        val hh = boss.height * 0.5f * scale

        // Armored central carapace
        path.reset()
        path.moveTo(cx - hw * 0.52f, cy - hh)
        path.lineTo(cx + hw * 0.52f, cy - hh)
        path.lineTo(cx + hw * 0.76f, cy)
        path.lineTo(cx + hw * 0.42f, cy + hh * 0.88f)
        path.lineTo(cx - hw * 0.42f, cy + hh * 0.88f)
        path.lineTo(cx - hw * 0.76f, cy)
        path.close()
        drawNeonHull(canvas, path, main, scale)

        // Articulated pincer arms curving outward & forward
        val pinch = sin(time * 4f) * 8f * scale
        for (sign in listOf(-1f, 1f)) {
            path.reset()
            path.moveTo(cx + sign * hw * 0.55f, cy - hh * 0.35f)
            path.lineTo(cx + sign * hw * 1.05f, cy - hh * 0.1f)
            path.lineTo(cx + sign * hw * 1.08f, cy + hh * 0.95f)
            path.lineTo(cx + sign * (hw * 0.78f + pinch), cy + hh * 1.25f)
            path.lineTo(cx + sign * hw * 0.72f, cy + hh * 0.48f)
            glowPaint.color = withAlpha(crimson, 110)
            glowPaint.strokeWidth = 8.5f * scale
            canvas.drawPath(path, glowPaint)
            strokePaint.color = crimson
            strokePaint.strokeWidth = 3f * scale
            canvas.drawPath(path, strokePaint)
        }

        // Laser core lens
        fillPaint.color = if (enraged) Color.WHITE else crimson
        canvas.drawCircle(cx, cy + 8f * scale, 15f * scale, fillPaint)
    }

    private fun drawHydraCarrierBoss(
        canvas: Canvas,
        boss: Boss,
        cx: Float,
        cy: Float,
        scale: Float,
        time: Float,
        flash: Boolean,
        stunned: Boolean,
        enraged: Boolean
    ) {
        val main = bossColor(0xFFFF3DF0.toInt(), 0xFFFF3B5C.toInt(), flash, stunned, enraged)
        val gold = 0xFFFFE066.toInt()
        val hw = boss.width * 0.52f * scale
        val hh = boss.height * 0.48f * scale

        // Sweeping Manta Carrier wings
        path.reset()
        path.moveTo(cx, cy - hh)
        path.lineTo(cx + hw * 0.45f, cy - hh * 0.55f)
        path.lineTo(cx + hw, cy - hh * 0.1f)
        path.lineTo(cx + hw * 0.85f, cy + hh * 0.85f)
        path.lineTo(cx + hw * 0.3f, cy + hh * 0.55f)
        path.lineTo(cx, cy + hh)
        path.lineTo(cx - hw * 0.3f, cy + hh * 0.55f)
        path.lineTo(cx - hw * 0.85f, cy + hh * 0.85f)
        path.lineTo(cx - hw, cy - hh * 0.1f)
        path.lineTo(cx - hw * 0.45f, cy - hh * 0.55f)
        path.close()
        drawNeonHull(canvas, path, main, scale)

        // Pulsing honeycomb drone launch bays
        val pulse = 0.7f + 0.3f * sin(time * 7f)
        for (ox in listOf(-46f, 0f, 46f)) {
            fillPaint.color = withAlpha(gold, (150 * pulse).toInt())
            canvas.drawCircle(cx + ox * scale, cy - 4f * scale, 10f * scale, fillPaint)
            strokePaint.color = gold
            strokePaint.strokeWidth = 2f * scale
            canvas.drawCircle(cx + ox * scale, cy - 4f * scale, 10f * scale, strokePaint)
        }
    }

    private fun drawQuantumPhantomBoss(
        canvas: Canvas,
        boss: Boss,
        cx: Float,
        cy: Float,
        scale: Float,
        time: Float,
        flash: Boolean,
        stunned: Boolean,
        enraged: Boolean
    ) {
        val main = bossColor(0xFFC75BFF.toInt(), 0xFF00F0FF.toInt(), flash, stunned, enraged)
        val cyan = 0xFF00F0FF.toInt()
        val hw = boss.width * 0.46f * scale
        val hh = boss.height * 0.52f * scale

        // Counter-rotating concentric glitch rings
        val rOuter = 44f * scale
        val startA = (time * 95f) % 360f
        rect.set(cx - rOuter, cy - rOuter, cx + rOuter, cy + rOuter)
        strokePaint.color = cyan
        strokePaint.strokeWidth = 2.6f * scale
        canvas.drawArc(rect, startA, 110f, false, strokePaint)
        canvas.drawArc(rect, startA + 180f, 110f, false, strokePaint)

        // Sharp crystalline diamond prism
        path.reset()
        path.moveTo(cx, cy - hh * 1.15f)
        path.lineTo(cx + hw * 0.95f, cy)
        path.lineTo(cx + hw * 0.42f, cy + hh * 0.95f)
        path.lineTo(cx, cy + hh * 0.45f)
        path.lineTo(cx - hw * 0.42f, cy + hh * 0.95f)
        path.lineTo(cx - hw * 0.95f, cy)
        path.close()
        drawNeonHull(canvas, path, main, scale)

        // Glowing energy eye core
        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, 12f * scale, fillPaint)
        strokePaint.color = cyan
        strokePaint.strokeWidth = 2.5f * scale
        canvas.drawCircle(cx, cy, 20f * scale, strokePaint)
    }

    private fun drawOmegaInvaderBoss(
        canvas: Canvas,
        boss: Boss,
        cx: Float,
        cy: Float,
        scale: Float,
        time: Float,
        flash: Boolean,
        stunned: Boolean,
        enraged: Boolean
    ) {
        val main = bossColor(0xFFFF3B5C.toInt(), 0xFFFFE066.toInt(), flash, stunned, enraged)
        val cyan = 0xFF00F0FF.toInt()
        val gold = 0xFFFFE066.toInt()
        val hw = boss.width * 0.5f * scale
        val hh = boss.height * 0.5f * scale

        // Colossal crowned dreadnought silhouette
        path.reset()
        path.moveTo(cx - hw * 0.72f, cy - hh)
        path.lineTo(cx - hw * 0.35f, cy - hh * 0.6f)
        path.lineTo(cx, cy - hh * 1.18f)
        path.lineTo(cx + hw * 0.35f, cy - hh * 0.6f)
        path.lineTo(cx + hw * 0.72f, cy - hh)
        path.lineTo(cx + hw, cy - hh * 0.1f)
        path.lineTo(cx + hw * 0.85f, cy + hh * 0.85f)
        path.lineTo(cx + hw * 0.25f, cy + hh)
        path.lineTo(cx - hw * 0.25f, cy + hh)
        path.lineTo(cx - hw * 0.85f, cy + hh * 0.85f)
        path.lineTo(cx - hw, cy - hh * 0.1f)
        path.close()
        drawNeonHull(canvas, path, main, scale)

        // Multi-ring sovereign core
        val pulse = 1f + 0.12f * sin(time * 10f)
        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy, 14f * scale, fillPaint)
        strokePaint.color = gold
        strokePaint.strokeWidth = 3f * scale
        canvas.drawCircle(cx, cy, 24f * scale * pulse, strokePaint)
        strokePaint.color = cyan
        strokePaint.strokeWidth = 2.2f * scale
        canvas.drawCircle(cx, cy, 34f * scale, strokePaint)
    }

    private fun bossColor(
        normal: Int,
        enragedColor: Int,
        flash: Boolean,
        stunned: Boolean,
        enraged: Boolean
    ): Int = when {
        flash -> Color.WHITE
        stunned -> 0xFF64B5F6.toInt()
        enraged -> enragedColor
        else -> normal
    }

    private fun drawNeonHull(canvas: Canvas, hullPath: Path, color: Int, scale: Float) {
        fillPaint.color = withAlpha(color, 58)
        canvas.drawPath(hullPath, fillPaint)
        glowPaint.color = withAlpha(color, 118)
        glowPaint.strokeWidth = 9.5f * scale
        canvas.drawPath(hullPath, glowPaint)
        strokePaint.color = color
        strokePaint.strokeWidth = 3f * scale
        canvas.drawPath(hullPath, strokePaint)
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
            fillPaint.color = withAlpha(color, 195)
            canvas.drawPath(path, fillPaint)
            strokePaint.color = Color.WHITE
            strokePaint.strokeWidth = 1.6f * scale
            canvas.drawPath(path, strokePaint)
            return
        }

        val pulse = 1f + 0.1f * sin(time * 9f)
        fillPaint.color = withAlpha(color, 72)
        canvas.drawCircle(cx, cy, r * pulse, fillPaint)
        strokePaint.color = color
        strokePaint.strokeWidth = 2.5f * scale
        canvas.drawCircle(cx, cy, r * pulse, strokePaint)
    }

    companion object {
        fun withAlpha(argb: Int, alpha: Int): Int {
            val a = alpha.coerceIn(0, 255)
            return Color.argb(a, Color.red(argb), Color.green(argb), Color.blue(argb))
        }

        // Authentic 1978 Space Invaders pixel matrices (Squid 8x8, Crab 11x8, Octopus 12x8)
        private val SQUID_0 = arrayOf(
            "...##...",
            "..####..",
            ".######.",
            "##E##E##",
            "########",
            "..#..#..",
            ".#.##.#.",
            "#.#..#.#"
        )
        private val SQUID_1 = arrayOf(
            "...##...",
            "..####..",
            ".######.",
            "##E##E##",
            "########",
            ".#.##.#.",
            "#......#",
            ".#....#."
        )
        private val CRAB_0 = arrayOf(
            "..#.....#..",
            "...#...#...",
            "..#######..",
            ".##E###E##.",
            "###########",
            "#.#######.#",
            "#.#.....#.#",
            "...##.##..."
        )
        private val CRAB_1 = arrayOf(
            "..#.....#..",
            "#..#...#..#",
            "#.#######.#",
            "###E###E###",
            "###########",
            ".#########.",
            "..#.....#..",
            ".#.......#."
        )
        private val OCTOPUS_0 = arrayOf(
            "....####....",
            ".##########.",
            "############",
            "###E####E###",
            "############",
            "...##..##...",
            "..##.##.##..",
            "##........##"
        )
        private val OCTOPUS_1 = arrayOf(
            "....####....",
            ".##########.",
            "############",
            "###E####E###",
            "############",
            "..###..###..",
            ".##..##..##.",
            "..##....##.."
        )
        private val CLASSIC_CANNON = arrayOf(
            "......#......",
            ".....###.....",
            ".....###.....",
            ".###########.",
            "#############",
            "#############",
            "#############",
            "#############"
        )
        private val CLASSIC_UFO = arrayOf(
            ".....######.....",
            "...##########...",
            "..############..",
            ".##.##.##.##.##.",
            "################",
            "..###..##..###..",
            "...#........#..."
        )
        private val CLASSIC_EXPLOSION = arrayOf(
            "....#...#....",
            ".#...#.#...#.",
            "..#.......#..",
            "...#.....#...",
            "##.........##",
            "...#.....#...",
            "..#..#.#..#..",
            ".#..#...#..#."
        )
        private val CLASSIC_PLAYER_EXPLOSION_0 = arrayOf(
            ".#....#...#....",
            "...#....#...#..",
            ".#..##.###.#...",
            "..###########..",
            "####.#####.####",
            ".#############.",
            "..###..#..###..",
            "#...#.....#...#"
        )
        private val CLASSIC_PLAYER_EXPLOSION_1 = arrayOf(
            "#...#....#....#",
            "..#...#....#...",
            "...#.###.##..#.",
            ".#############.",
            "..####.###.###.",
            "###.#######.###",
            ".#..##...##..#.",
            "..#....#....#.."
        )
        private val SPLITTER_0 = arrayOf(
            "..###..###..",
            ".##########.",
            "##E##..##E##",
            "############",
            ".####..####.",
            "..#......#.."
        )
        private val SPLITTER_1 = arrayOf(
            ".###....###.",
            "############",
            "##E##..##E##",
            ".##########.",
            "..###..###..",
            ".#........#."
        )
        private val MINI_0 = arrayOf(
            "..##..",
            ".####.",
            "#E##E#",
            ".####.",
            "#....#"
        )
        private val WEAVER_0 = arrayOf(
            "#########",
            ".##E#E##.",
            "..#####..",
            "...###...",
            "..#####..",
            ".#.#.#.#."
        )
        private val WEAVER_1 = arrayOf(
            "#########",
            ".##E#E##.",
            "...###...",
            "..#####..",
            ".##...##.",
            "#.......#"
        )
    }
}

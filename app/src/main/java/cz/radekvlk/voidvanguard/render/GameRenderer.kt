package cz.radekvlk.voidvanguard.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import cz.radekvlk.voidvanguard.engine.BossLaserState
import cz.radekvlk.voidvanguard.engine.GameEngine
import cz.radekvlk.voidvanguard.engine.ProjectileKind
import cz.radekvlk.voidvanguard.engine.WorldCoords
import kotlin.math.sin

class GameRenderer {

    private val sprites = VectorSprites()
    private val shaders = NeonShaders()
    private val stars = Array(72) { idx ->
        Star(
            xNorm = ((idx * 173 + 31) % 1000) / 1000f,
            yNorm = ((idx * 389 + 97) % 1000) / 1000f,
            layer = (idx % 3) + 1
        )
    }

    private val bgPaint = Paint().apply { color = Color.BLACK }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val framePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bunkerPaint = Paint().apply { style = Paint.Style.FILL }
    private val projGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
    }
    private val projCorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
        color = Color.WHITE
    }
    private val laserPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }
    private val rect = RectF()

    data class ArenaTransform(
        val originX: Float,
        val originY: Float,
        val scale: Float,
        val arenaPxW: Float,
        val arenaPxH: Float
    )

    fun computeTransform(viewW: Int, viewH: Int): ArenaTransform {
        val w = viewW.coerceAtLeast(1).toFloat()
        val h = viewH.coerceAtLeast(1).toFloat()
        val scale = minOf(w / WorldCoords.WORLD_W, h / WorldCoords.WORLD_H)
        val arenaW = WorldCoords.WORLD_W * scale
        val arenaH = WorldCoords.WORLD_H * scale
        return ArenaTransform(
            originX = (w - arenaW) * 0.5f,
            originY = (h - arenaH) * 0.5f,
            scale = scale,
            arenaPxW = arenaW,
            arenaPxH = arenaH
        )
    }

    fun render(canvas: Canvas, width: Int, height: Int, engine: GameEngine) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val tf = computeTransform(width, height)
        val theme = engine.profile.selectedTheme
        val primary = theme.primaryNeonArgb.toInt()
        val secondary = theme.secondaryNeonArgb.toInt()
        val danger = theme.dangerNeonArgb.toInt()
        val shield = theme.shieldNeonArgb.toInt()
        val time = engine.elapsedTime

        canvas.save()
        if (engine.profile.screenShakeEnabled && engine.shakeTrauma > 0.01f) {
            val mag = engine.shakeTrauma * engine.shakeTrauma * 14f * tf.scale
            val sx = sin(time * 95f) * mag
            val sy = sin(time * 123f + 1.1f) * mag
            canvas.translate(sx, sy)
        }

        // Clip to tactical arena
        rect.set(tf.originX, tf.originY, tf.originX + tf.arenaPxW, tf.originY + tf.arenaPxH)
        canvas.save()
        canvas.clipRect(rect)

        drawParallaxBackground(canvas, tf, time, theme.gridColorArgb.toInt(), primary)
        drawDangerLine(canvas, tf, danger, time)
        drawBunkers(canvas, tf, engine, shield)
        drawShockwaves(canvas, tf, engine)
        drawPowerUps(canvas, tf, engine, time)
        drawEnemies(canvas, tf, engine, time)
        drawUfo(canvas, tf, engine, time)
        drawBoss(canvas, tf, engine, danger, time)
        drawPlayer(canvas, tf, engine, primary, secondary, time)
        drawProjectiles(canvas, tf, engine, primary, secondary, danger)
        drawParticlesAndTexts(canvas, tf, engine)

        canvas.restore()

        // Crisp neon arena perimeter frame
        framePaint.color = VectorSprites.withAlpha(primary, 90)
        framePaint.strokeWidth = 2f
        canvas.drawRect(rect, framePaint)

        canvas.restore()
    }

    private fun drawParallaxBackground(
        canvas: Canvas,
        tf: ArenaTransform,
        time: Float,
        gridColor: Int,
        primaryColor: Int
    ) {
        // Subtle OLED perspective grid lines
        gridPaint.color = VectorSprites.withAlpha(gridColor, 120)
        gridPaint.strokeWidth = 1f
        val cols = 10
        for (i in 1 until cols) {
            val x = tf.originX + (tf.arenaPxW / cols) * i
            canvas.drawLine(x, tf.originY, x, tf.originY + tf.arenaPxH, gridPaint)
        }
        val rowSpacing = 95f * tf.scale
        val scrollOffset = (time * 28f * tf.scale) % rowSpacing
        var y = tf.originY + scrollOffset
        while (y < tf.originY + tf.arenaPxH) {
            canvas.drawLine(tf.originX, y, tf.originX + tf.arenaPxW, y, gridPaint)
            y += rowSpacing
        }

        // 3-layer parallax starfield
        for (s in stars) {
            val speed = s.layer * 0.032f
            val yFrac = (s.yNorm + time * speed) % 1f
            val px = tf.originX + s.xNorm * tf.arenaPxW
            val py = tf.originY + yFrac * tf.arenaPxH
            val alpha = 75 + s.layer * 55
            starPaint.color = if (s.layer == 3) {
                VectorSprites.withAlpha(primaryColor, alpha)
            } else {
                Color.argb(alpha, 210, 230, 255)
            }
            canvas.drawCircle(px, py, (0.9f + s.layer * 0.65f) * tf.scale, starPaint)
        }
    }

    private fun drawDangerLine(canvas: Canvas, tf: ArenaTransform, dangerColor: Int, time: Float) {
        val py = tf.originY + WorldCoords.DANGER_LINE_Y * tf.scale
        val alpha = (40 + 25 * ((sin(time * 4f) + 1f) * 0.5f)).toInt()
        gridPaint.color = VectorSprites.withAlpha(dangerColor, alpha)
        gridPaint.strokeWidth = 1.4f * tf.scale
        canvas.drawLine(
            tf.originX + WorldCoords.ARENA_LEFT * tf.scale,
            py,
            tf.originX + WorldCoords.ARENA_RIGHT * tf.scale,
            py,
            gridPaint
        )
    }

    private fun drawBunkers(
        canvas: Canvas,
        tf: ArenaTransform,
        engine: GameEngine,
        shieldColor: Int
    ) {
        val s = tf.scale
        for (b in engine.bunkers) {
            val cellPx = b.cellSize * s
            val pad = 0.65f * s
            for (r in 0 until b.rows) {
                for (c in 0 until b.cols) {
                    val hp = b.cellAt(r, c)
                    if (hp <= 0) continue
                    val x0 = tf.originX + (b.left + c * b.cellSize) * s + pad
                    val y0 = tf.originY + (b.top + r * b.cellSize) * s + pad
                    val alpha = if (hp >= b.maxCellHp) 225 else 135
                    bunkerPaint.color = VectorSprites.withAlpha(shieldColor, alpha)
                    canvas.drawRect(x0, y0, x0 + cellPx - pad * 2f, y0 + cellPx - pad * 2f, bunkerPaint)
                }
            }
        }
    }

    private fun drawShockwaves(canvas: Canvas, tf: ArenaTransform, engine: GameEngine) {
        for (sw in engine.shockwaves) {
            val px = tf.originX + sw.x * tf.scale
            val py = tf.originY + sw.y * tf.scale
            val progress = (1f - (sw.life / sw.maxLife)).coerceIn(0f, 1f)
            shaders.drawShockwave(canvas, px, py, sw.radius * tf.scale, progress, sw.colorArgb.toInt())
        }
    }

    private fun drawPowerUps(canvas: Canvas, tf: ArenaTransform, engine: GameEngine, time: Float) {
        for (pu in engine.powerUps) {
            val px = tf.originX + pu.x * tf.scale
            val py = tf.originY + pu.y * tf.scale
            sprites.drawPowerUp(canvas, pu, px, py, tf.scale, time)
        }
    }

    private fun drawEnemies(canvas: Canvas, tf: ArenaTransform, engine: GameEngine, time: Float) {
        val theme = engine.profile.selectedTheme
        for (e in engine.enemies) {
            val px = tf.originX + e.x * tf.scale
            val py = tf.originY + e.y * tf.scale
            sprites.drawEnemy(canvas, e, px, py, tf.scale, engine.marchAnimFrame, theme)
        }
        // Subtle blink target marker for Weaver
        for (e in engine.enemies) {
            if (e.state == cz.radekvlk.voidvanguard.engine.EnemyState.BLINK_TELEGRAPH) {
                val tx = tf.originX + e.blinkTargetX * tf.scale
                val ty = tf.originY + e.blinkTargetY * tf.scale
                val pulse = 10f + 5f * sin(time * 20f)
                gridPaint.color = VectorSprites.withAlpha(theme.secondaryNeonArgb.toInt(), 180)
                gridPaint.strokeWidth = 1.8f * tf.scale
                canvas.drawCircle(tx, ty, pulse * tf.scale, gridPaint)
            }
        }
    }

    private fun drawUfo(canvas: Canvas, tf: ArenaTransform, engine: GameEngine, time: Float) {
        val ufo = engine.ufo ?: return
        sprites.drawUfo(
            canvas,
            ufo,
            tf.originX + ufo.x * tf.scale,
            tf.originY + ufo.y * tf.scale,
            tf.scale,
            time
        )
    }

    private fun drawBoss(
        canvas: Canvas,
        tf: ArenaTransform,
        engine: GameEngine,
        dangerColor: Int,
        time: Float
    ) {
        val b = engine.boss ?: return
        val bx = tf.originX + b.x * tf.scale
        val by = tf.originY + b.y * tf.scale

        // Boss sweeping laser telegraph / beam
        when (b.laserState) {
            BossLaserState.TELEGRAPH -> {
                val lx = tf.originX + b.laserTargetX * tf.scale
                val alpha = (90 + 130 * ((sin(time * 28f) + 1f) * 0.5f)).toInt()
                gridPaint.color = VectorSprites.withAlpha(dangerColor, alpha)
                gridPaint.strokeWidth = 3f * tf.scale
                canvas.drawLine(bx, by + 20f * tf.scale, lx, tf.originY + tf.arenaPxH, gridPaint)
            }
            BossLaserState.FIRING -> {
                val lx = tf.originX + b.laserX * tf.scale
                val halfW = 16f * tf.scale
                laserPaint.color = VectorSprites.withAlpha(dangerColor, 145)
                canvas.drawRect(lx - halfW * 1.5f, by, lx + halfW * 1.5f, tf.originY + tf.arenaPxH, laserPaint)
                laserPaint.color = Color.WHITE
                canvas.drawRect(lx - halfW * 0.45f, by, lx + halfW * 0.45f, tf.originY + tf.arenaPxH, laserPaint)
            }
            BossLaserState.IDLE -> Unit
        }

        sprites.drawBoss(canvas, b, bx, by, tf.scale, engine.profile.selectedTheme)
    }

    private fun drawPlayer(
        canvas: Canvas,
        tf: ArenaTransform,
        engine: GameEngine,
        primaryColor: Int,
        secondaryColor: Int,
        time: Float
    ) {
        val p = engine.player
        // Dash afterimages
        for (ghost in p.afterimages) {
            sprites.drawPlayerShip(
                canvas = canvas,
                cx = tf.originX + ghost.x * tf.scale,
                cy = tf.originY + ghost.y * tf.scale,
                scale = tf.scale,
                chassis = p.chassis,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                alpha = (ghost.alpha * 150f).toInt().coerceIn(0, 255),
                thrusterPulse = 0f
            )
        }

        val invulnBlink = p.invulnTimer > 0f && ((time * 18f).toInt() % 2 == 0)
        val alpha = if (invulnBlink) 115 else 255
        val px = tf.originX + p.x * tf.scale
        val py = tf.originY + p.y * tf.scale
        val pulse = (sin(time * 24f) + 1f) * 0.5f

        sprites.drawPlayerShip(
            canvas = canvas,
            cx = px,
            cy = py,
            scale = tf.scale,
            chassis = p.chassis,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            alpha = alpha,
            thrusterPulse = pulse
        )

        if (p.wingmanTimer > 0f) {
            val leftX = (p.x - 40f).coerceAtLeast(WorldCoords.ARENA_LEFT + 8f)
            val rightX = (p.x + 40f).coerceAtMost(WorldCoords.ARENA_RIGHT - 8f)
            sprites.drawWingman(canvas, tf.originX + leftX * tf.scale, py - 4f * tf.scale, tf.scale, secondaryColor)
            sprites.drawWingman(canvas, tf.originX + rightX * tf.scale, py - 4f * tf.scale, tf.scale, secondaryColor)
        }
    }

    private fun drawProjectiles(
        canvas: Canvas,
        tf: ArenaTransform,
        engine: GameEngine,
        primaryColor: Int,
        secondaryColor: Int,
        dangerColor: Int
    ) {
        val s = tf.scale
        for (p in engine.projectiles) {
            val px = tf.originX + p.x * s
            val py = tf.originY + p.y * s
            when (p.kind) {
                ProjectileKind.PLAYER_PLASMA -> {
                    projGlowPaint.color = VectorSprites.withAlpha(primaryColor, 115)
                    canvas.drawRoundRect(px - 4.2f * s, py - 12f * s, px + 4.2f * s, py + 10f * s, 4f * s, 4f * s, projGlowPaint)
                    canvas.drawRoundRect(px - 1.8f * s, py - 9f * s, px + 1.8f * s, py + 7f * s, 2f * s, 2f * s, projCorePaint)
                }
                ProjectileKind.PLAYER_SPREAD -> {
                    val c = 0xFFFFB000.toInt()
                    projGlowPaint.color = VectorSprites.withAlpha(c, 150)
                    canvas.drawCircle(px, py, 6.2f * s, projGlowPaint)
                    canvas.drawCircle(px, py, 2.6f * s, projCorePaint)
                }
                ProjectileKind.PLAYER_RAILGUN -> {
                    val c = 0xFF00FFAA.toInt()
                    projGlowPaint.color = VectorSprites.withAlpha(c, 140)
                    canvas.drawRoundRect(px - 6f * s, py - 30f * s, px + 6f * s, py + 24f * s, 5f * s, 5f * s, projGlowPaint)
                    canvas.drawRoundRect(px - 2.3f * s, py - 27f * s, px + 2.3f * s, py + 20f * s, 2f * s, 2f * s, projCorePaint)
                }
                ProjectileKind.PLAYER_MISSILE -> {
                    projGlowPaint.color = VectorSprites.withAlpha(secondaryColor, 165)
                    canvas.drawCircle(px, py, 6.8f * s, projGlowPaint)
                    canvas.drawCircle(px, py, 3f * s, projCorePaint)
                }
                ProjectileKind.ENEMY_PLASMA -> {
                    projGlowPaint.color = VectorSprites.withAlpha(dangerColor, 145)
                    canvas.drawRoundRect(px - 4.5f * s, py - 9f * s, px + 4.5f * s, py + 9f * s, 4f * s, 4f * s, projGlowPaint)
                    canvas.drawCircle(px, py, 2.3f * s, projCorePaint)
                }
                ProjectileKind.ENEMY_HEAVY, ProjectileKind.BOSS_ORB -> {
                    projGlowPaint.color = VectorSprites.withAlpha(dangerColor, 160)
                    canvas.drawCircle(px, py, 9f * s, projGlowPaint)
                    canvas.drawCircle(px, py, 4f * s, projCorePaint)
                }
            }
        }
    }

    private fun drawParticlesAndTexts(canvas: Canvas, tf: ArenaTransform, engine: GameEngine) {
        val s = tf.scale
        for (pt in engine.particles) {
            val alpha = ((pt.life / pt.maxLife).coerceIn(0f, 1f) * 240f).toInt()
            particlePaint.color = VectorSprites.withAlpha(pt.colorArgb.toInt(), alpha)
            canvas.drawCircle(
                tf.originX + pt.x * s,
                tf.originY + pt.y * s,
                pt.size * s,
                particlePaint
            )
        }

        textPaint.textSize = 15f * s
        for (ft in engine.floatingTexts) {
            val alpha = ((ft.life / ft.maxLife).coerceIn(0f, 1f) * 255f).toInt()
            textPaint.color = VectorSprites.withAlpha(ft.colorArgb.toInt(), alpha)
            canvas.drawText(
                ft.text,
                tf.originX + ft.x * s,
                tf.originY + ft.y * s,
                textPaint
            )
        }
    }

    private data class Star(
        val xNorm: Float,
        val yNorm: Float,
        val layer: Int
    )
}

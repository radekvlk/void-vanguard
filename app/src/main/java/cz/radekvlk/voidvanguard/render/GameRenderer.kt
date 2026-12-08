package cz.radekvlk.voidvanguard.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import cz.radekvlk.voidvanguard.engine.BossArchetype
import cz.radekvlk.voidvanguard.engine.BossLaserState
import cz.radekvlk.voidvanguard.engine.EnemyState
import cz.radekvlk.voidvanguard.engine.GameEngine
import cz.radekvlk.voidvanguard.engine.ProjectileKind
import cz.radekvlk.voidvanguard.engine.WorldCoords
import kotlin.math.sin

class GameRenderer {

    private val sprites = VectorSprites()
    private val shaders = NeonShaders()
    private val stars = Array(96) { idx ->
        Star(
            xNorm = ((idx * 173 + 31) % 1000) / 1000f,
            yNorm = ((idx * 389 + 97) % 1000) / 1000f,
            layer = (idx % 3) + 1
        )
    }

    private val bgPaint = Paint().apply { color = Color.BLACK }
    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bunkerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val projGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
    }
    private val boltPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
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
    private val boltPath = Path()

    data class ArenaTransform(
        val widthPx: Float,
        val heightPx: Float,
        val scaleX: Float,
        val scaleY: Float,
        val spriteScale: Float
    )

    fun computeTransform(viewW: Int, viewH: Int): ArenaTransform {
        val w = viewW.coerceAtLeast(1).toFloat()
        val h = viewH.coerceAtLeast(1).toFloat()
        val sx = w / WorldCoords.WORLD_W
        val sy = h / WorldCoords.WORLD_H
        return ArenaTransform(
            widthPx = w,
            heightPx = h,
            scaleX = sx,
            scaleY = sy,
            spriteScale = minOf(sx, sy)
        )
    }

    fun render(canvas: Canvas, width: Int, height: Int, engine: GameEngine) {
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

        val tf = computeTransform(width, height)
        val theme = engine.profile.selectedTheme
        val primary = 0xFF00F0FF.toInt()
        val secondary = 0xFFFF3DF0.toInt()
        val danger = 0xFFFF3B5C.toInt()
        val emerald = 0xFF2BFF88.toInt()
        val time = engine.elapsedTime

        canvas.save()
        if (engine.profile.screenShakeEnabled && engine.shakeTrauma > 0.01f) {
            val mag = engine.shakeTrauma * engine.shakeTrauma * 14f * tf.spriteScale
            val sx = sin(time * 95f) * mag
            val sy = sin(time * 123f + 1.1f) * mag
            canvas.translate(sx, sy)
        }

        drawFullScreenStarfieldAndHorizonGrid(canvas, tf, time, engine.sector)
        drawDangerLine(canvas, tf, danger, time)
        drawBunkers(canvas, tf, engine, emerald)
        drawShockwaves(canvas, tf, engine)
        drawPowerUps(canvas, tf, engine, time)
        drawEnemies(canvas, tf, engine, time)
        drawUfo(canvas, tf, engine, time)
        drawBoss(canvas, tf, engine, danger, time)
        drawPlayer(canvas, tf, engine, primary, secondary, time)
        drawProjectiles(canvas, tf, engine, primary, secondary, danger, emerald, time)
        drawPixelParticlesAndTexts(canvas, tf, engine)

        canvas.restore()
    }

    private fun drawFullScreenStarfieldAndHorizonGrid(
        canvas: Canvas,
        tf: ArenaTransform,
        time: Float,
        level: Int
    ) {
        val w = tf.widthPx
        val h = tf.heightPx

        // Crisp 3-layer OLED starfield across the entire screen
        for (s in stars) {
            val speed = s.layer * 0.03f
            val yFrac = (s.yNorm + time * speed) % 1f
            val px = s.xNorm * w
            val py = yFrac * h
            val alpha = 65 + s.layer * 55
            starPaint.color = if (s.layer == 3) {
                VectorSprites.withAlpha(0xFF00F0FF.toInt(), alpha)
            } else {
                Color.argb(alpha, 220, 235, 255)
            }
            canvas.drawCircle(px, py, (0.85f + s.layer * 0.55f) * tf.spriteScale, starPaint)
        }

        // Mockup C subtle receding synthwave perspective grid ONLY in bottom ~22% of screen
        val horizonY = h * 0.78f
        val gridTint = when (((level - 1) % 5) + 1) {
            1 -> 0xFF7B3FE4.toInt()
            2 -> 0xFF9C4D00.toInt()
            3 -> 0xFFB81D7B.toInt()
            4 -> 0xFF3E4CE0.toInt()
            else -> 0xFFB32038.toInt()
        }
        gridPaint.color = VectorSprites.withAlpha(gridTint, 92)
        gridPaint.strokeWidth = 1.15f

        val numRays = 14
        val topSpread = w * 0.58f
        val bottomSpread = w * 1.45f
        for (i in -numRays / 2..numRays / 2) {
            val frac = i / (numRays * 0.5f)
            val xTop = w * 0.5f + frac * (topSpread * 0.5f)
            val xBot = w * 0.5f + frac * (bottomSpread * 0.5f)
            canvas.drawLine(xTop, horizonY, xBot, h, gridPaint)
        }

        val numRows = 6
        val scroll = (time * 0.45f) % 1f
        for (r in 0 until numRows) {
            val t = ((r + scroll) / numRows).coerceIn(0f, 1f)
            val curved = t * t
            val y = horizonY + curved * (h - horizonY)
            gridPaint.color = VectorSprites.withAlpha(gridTint, (35 + 85 * curved).toInt())
            canvas.drawLine(0f, y, w, y, gridPaint)
        }
    }

    private fun drawDangerLine(canvas: Canvas, tf: ArenaTransform, dangerColor: Int, time: Float) {
        val py = WorldCoords.DANGER_LINE_Y * tf.scaleY
        val alpha = (26 + 18 * ((sin(time * 4f) + 1f) * 0.5f)).toInt()
        gridPaint.color = VectorSprites.withAlpha(dangerColor, alpha)
        gridPaint.strokeWidth = 1.1f * tf.spriteScale
        canvas.drawLine(0f, py, tf.widthPx, py, gridPaint)
    }

    private fun drawBunkers(
        canvas: Canvas,
        tf: ArenaTransform,
        engine: GameEngine,
        emerald: Int
    ) {
        for (b in engine.bunkers) {
            val cellW = b.cellSize * tf.scaleX
            val cellH = b.cellSize * tf.scaleY
            val blockSize = minOf(cellW, cellH)
            val pad = blockSize * 0.12f
            val corner = blockSize * 0.22f
            for (r in 0 until b.rows) {
                for (c in 0 until b.cols) {
                    val hp = b.cellAt(r, c)
                    if (hp <= 0) continue
                    val x0 = (b.left + c * b.cellSize) * tf.scaleX
                    val y0 = (b.top + r * b.cellSize) * tf.scaleY
                    val alpha = if (hp >= b.maxCellHp) 230 else 135

                    // Subtle bloom behind micro-block
                    bunkerPaint.color = VectorSprites.withAlpha(emerald, (alpha * 0.28f).toInt())
                    rect.set(x0 - pad, y0 - pad, x0 + blockSize + pad, y0 + blockSize + pad)
                    canvas.drawRoundRect(rect, corner * 1.4f, corner * 1.4f, bunkerPaint)

                    // Crisp micro-block
                    bunkerPaint.color = VectorSprites.withAlpha(emerald, alpha)
                    rect.set(x0 + pad, y0 + pad, x0 + blockSize - pad, y0 + blockSize - pad)
                    canvas.drawRoundRect(rect, corner, corner, bunkerPaint)
                }
            }
        }
    }

    private fun drawShockwaves(canvas: Canvas, tf: ArenaTransform, engine: GameEngine) {
        for (sw in engine.shockwaves) {
            val px = sw.x * tf.scaleX
            val py = sw.y * tf.scaleY
            val progress = (1f - (sw.life / sw.maxLife)).coerceIn(0f, 1f)
            shaders.drawShockwave(canvas, px, py, sw.radius * tf.spriteScale, progress, sw.colorArgb.toInt())
        }
    }

    private fun drawPowerUps(canvas: Canvas, tf: ArenaTransform, engine: GameEngine, time: Float) {
        for (pu in engine.powerUps) {
            sprites.drawPowerUp(
                canvas,
                pu,
                pu.x * tf.scaleX,
                pu.y * tf.scaleY,
                tf.spriteScale,
                time
            )
        }
    }

    private fun drawEnemies(canvas: Canvas, tf: ArenaTransform, engine: GameEngine, time: Float) {
        val theme = engine.profile.selectedTheme
        for (e in engine.enemies) {
            sprites.drawEnemy(
                canvas,
                e,
                e.x * tf.scaleX,
                e.y * tf.scaleY,
                tf.spriteScale,
                engine.marchAnimFrame,
                theme
            )
        }
        for (e in engine.enemies) {
            if (e.state == EnemyState.BLINK_TELEGRAPH) {
                val tx = e.blinkTargetX * tf.scaleX
                val ty = e.blinkTargetY * tf.scaleY
                val pulse = 11f + 5f * sin(time * 20f)
                gridPaint.color = VectorSprites.withAlpha(0xFFC75BFF.toInt(), 190)
                gridPaint.strokeWidth = 2f * tf.spriteScale
                canvas.drawCircle(tx, ty, pulse * tf.spriteScale, gridPaint)
            }
        }
    }

    private fun drawUfo(canvas: Canvas, tf: ArenaTransform, engine: GameEngine, time: Float) {
        val ufo = engine.ufo ?: return
        sprites.drawUfo(
            canvas,
            ufo,
            ufo.x * tf.scaleX,
            ufo.y * tf.scaleY,
            tf.spriteScale,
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
        val bx = b.x * tf.scaleX
        val by = b.y * tf.scaleY

        // Quantum Phantom teleport destination telegraph ring
        if (b.archetype == BossArchetype.QUANTUM_PHANTOM && b.blinkTelegraphTimer > 0f) {
            val tx = b.blinkTargetX * tf.scaleX
            val pulseR = (28f + 10f * sin(time * 22f)) * tf.spriteScale
            gridPaint.color = VectorSprites.withAlpha(0xFF00F0FF.toInt(), 195)
            gridPaint.strokeWidth = 2.6f * tf.spriteScale
            canvas.drawCircle(tx, by, pulseR, gridPaint)
        }

        when (b.laserState) {
            BossLaserState.TELEGRAPH -> {
                val lx = b.laserTargetX * tf.scaleX
                val alpha = (95 + 135 * ((sin(time * 28f) + 1f) * 0.5f)).toInt()
                gridPaint.color = VectorSprites.withAlpha(dangerColor, alpha)
                gridPaint.strokeWidth = 3.2f * tf.spriteScale
                canvas.drawLine(bx, by + 20f * tf.spriteScale, lx, tf.heightPx, gridPaint)
            }
            BossLaserState.FIRING -> {
                val lx = b.laserX * tf.scaleX
                val halfW = 16f * tf.spriteScale
                laserPaint.color = VectorSprites.withAlpha(dangerColor, 150)
                canvas.drawRect(lx - halfW * 1.5f, by, lx + halfW * 1.5f, tf.heightPx, laserPaint)
                laserPaint.color = Color.WHITE
                canvas.drawRect(lx - halfW * 0.45f, by, lx + halfW * 0.45f, tf.heightPx, laserPaint)
            }
            BossLaserState.IDLE -> Unit
        }

        sprites.drawBoss(canvas, b, bx, by, tf.spriteScale, time, engine.profile.selectedTheme)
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
        for (ghost in p.afterimages) {
            sprites.drawPlayerShip(
                canvas = canvas,
                cx = ghost.x * tf.scaleX,
                cy = ghost.y * tf.scaleY,
                scale = tf.spriteScale,
                chassis = p.chassis,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                alpha = (ghost.alpha * 150f).toInt().coerceIn(0, 255),
                thrusterPulse = 0f
            )
        }

        val invulnBlink = p.invulnTimer > 0f && ((time * 18f).toInt() % 2 == 0)
        val alpha = if (invulnBlink) 115 else 255
        val px = p.x * tf.scaleX
        val py = p.y * tf.scaleY
        val pulse = (sin(time * 24f) + 1f) * 0.5f

        sprites.drawPlayerShip(
            canvas = canvas,
            cx = px,
            cy = py,
            scale = tf.spriteScale,
            chassis = p.chassis,
            primaryColor = primaryColor,
            secondaryColor = secondaryColor,
            alpha = alpha,
            thrusterPulse = pulse
        )

        if (p.wingmanTimer > 0f) {
            val leftX = (p.x - 40f).coerceAtLeast(WorldCoords.ARENA_LEFT + 8f) * tf.scaleX
            val rightX = (p.x + 40f).coerceAtMost(WorldCoords.ARENA_RIGHT - 8f) * tf.scaleX
            sprites.drawWingman(canvas, leftX, py - 4f * tf.spriteScale, tf.spriteScale, secondaryColor)
            sprites.drawWingman(canvas, rightX, py - 4f * tf.spriteScale, tf.spriteScale, secondaryColor)
        }
    }

    private fun drawProjectiles(
        canvas: Canvas,
        tf: ArenaTransform,
        engine: GameEngine,
        primaryColor: Int,
        secondaryColor: Int,
        dangerColor: Int,
        emerald: Int,
        time: Float
    ) {
        val s = tf.spriteScale
        val zigFlip = if (((time * 16f).toInt() % 2) == 0) 1f else -1f

        for (p in engine.projectiles) {
            val px = p.x * tf.scaleX
            val py = p.y * tf.scaleY
            when (p.kind) {
                ProjectileKind.PLAYER_PLASMA -> {
                    projGlowPaint.color = VectorSprites.withAlpha(primaryColor, 130)
                    canvas.drawRoundRect(px - 4.5f * s, py - 14f * s, px + 4.5f * s, py + 12f * s, 4f * s, 4f * s, projGlowPaint)
                    canvas.drawRoundRect(px - 1.9f * s, py - 10f * s, px + 1.9f * s, py + 8f * s, 2f * s, 2f * s, projCorePaint)
                }
                ProjectileKind.PLAYER_SPREAD -> {
                    val c = 0xFFFFB000.toInt()
                    projGlowPaint.color = VectorSprites.withAlpha(c, 160)
                    canvas.drawCircle(px, py, 6.4f * s, projGlowPaint)
                    canvas.drawCircle(px, py, 2.7f * s, projCorePaint)
                }
                ProjectileKind.PLAYER_RAILGUN -> {
                    // Mockup C piercing emerald vertical beam
                    projGlowPaint.color = VectorSprites.withAlpha(emerald, 145)
                    canvas.drawRoundRect(px - 7f * s, py - 42f * s, px + 7f * s, py + 30f * s, 6f * s, 6f * s, projGlowPaint)
                    canvas.drawRoundRect(px - 2.4f * s, py - 38f * s, px + 2.4f * s, py + 26f * s, 2f * s, 2f * s, projCorePaint)
                }
                ProjectileKind.PLAYER_MISSILE -> {
                    projGlowPaint.color = VectorSprites.withAlpha(secondaryColor, 170)
                    canvas.drawCircle(px, py, 6.8f * s, projGlowPaint)
                    canvas.drawCircle(px, py, 3f * s, projCorePaint)
                }
                ProjectileKind.ENEMY_PLASMA -> {
                    // Classic Space Invaders glowing zigzag lightning bolt
                    boltPath.reset()
                    boltPath.moveTo(px - 3.5f * s * zigFlip, py - 10f * s)
                    boltPath.lineTo(px + 3.5f * s * zigFlip, py - 3f * s)
                    boltPath.lineTo(px - 3.5f * s * zigFlip, py + 3f * s)
                    boltPath.lineTo(px + 3.5f * s * zigFlip, py + 10f * s)

                    boltPaint.color = VectorSprites.withAlpha(primaryColor, 120)
                    boltPaint.strokeWidth = 6.5f * s
                    canvas.drawPath(boltPath, boltPaint)

                    boltPaint.color = 0xFF66F7FF.toInt()
                    boltPaint.strokeWidth = 2.4f * s
                    canvas.drawPath(boltPath, boltPaint)
                }
                ProjectileKind.ENEMY_HEAVY, ProjectileKind.BOSS_ORB -> {
                    projGlowPaint.color = VectorSprites.withAlpha(dangerColor, 165)
                    canvas.drawCircle(px, py, 9.2f * s, projGlowPaint)
                    canvas.drawCircle(px, py, 4f * s, projCorePaint)
                }
            }
        }
    }

    private fun drawPixelParticlesAndTexts(canvas: Canvas, tf: ArenaTransform, engine: GameEngine) {
        val s = tf.spriteScale
        for (pt in engine.particles) {
            val alpha = ((pt.life / pt.maxLife).coerceIn(0f, 1f) * 245f).toInt()
            val px = pt.x * tf.scaleX
            val py = pt.y * tf.scaleY
            val half = pt.size * s * 0.9f
            particlePaint.color = VectorSprites.withAlpha(pt.colorArgb.toInt(), alpha)
            canvas.drawRect(px - half, py - half, px + half, py + half, particlePaint)
        }

        textPaint.textSize = 15f * s
        for (ft in engine.floatingTexts) {
            val alpha = ((ft.life / ft.maxLife).coerceIn(0f, 1f) * 255f).toInt()
            textPaint.color = VectorSprites.withAlpha(ft.colorArgb.toInt(), alpha)
            canvas.drawText(
                ft.text,
                ft.x * tf.scaleX,
                ft.y * tf.scaleY,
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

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
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.VisualTheme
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
    private val scanlinePaint = Paint().apply {
        color = Color.argb(26, 0, 14, 6)
        strokeWidth = 1.2f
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
        val isClassicStyle = engine.mode == GameMode.CLASSIC_1978 || theme == VisualTheme.CLASSIC_1978
        val primary = theme.primaryNeonArgb.toInt()
        val secondary = theme.secondaryNeonArgb.toInt()
        val danger = theme.dangerNeonArgb.toInt()
        val shield = theme.shieldNeonArgb.toInt()
        val time = engine.elapsedTime

        canvas.save()
        if (engine.profile.screenShakeEnabled && engine.shakeTrauma > 0.01f) {
            val mag = engine.shakeTrauma * engine.shakeTrauma * 14f * tf.spriteScale
            val sx = sin(time * 95f) * mag
            val sy = sin(time * 123f + 1.1f) * mag
            canvas.translate(sx, sy)
        }

        if (isClassicStyle) {
            drawClassicGroundLine(canvas, tf)
        } else {
            drawFullScreenStarfieldAndHorizonGrid(canvas, tf, time, engine.sector, theme)
            drawDangerLine(canvas, tf, danger, time)
        }

        drawBunkers(canvas, tf, engine, if (isClassicStyle) 0xFF33FF55.toInt() else shield, isClassicStyle)
        drawShockwaves(canvas, tf, engine)
        drawPowerUps(canvas, tf, engine, time)
        drawEnemies(canvas, tf, engine, time, isClassicStyle)
        drawUfo(canvas, tf, engine, time, isClassicStyle)
        drawBoss(canvas, tf, engine, danger, time)
        drawPlayer(canvas, tf, engine, primary, secondary, time, isClassicStyle)
        drawProjectiles(canvas, tf, engine, primary, secondary, danger, shield, time, isClassicStyle)
        drawPixelParticlesAndTexts(canvas, tf, engine, time)

        if (isClassicStyle) {
            drawSubtleCrtScanlines(canvas, tf)
        }

        canvas.restore()
    }

    private fun drawClassicGroundLine(canvas: Canvas, tf: ArenaTransform) {
        val py = WorldCoords.GROUND_LINE_Y * tf.scaleY
        val green = 0xFF33FF55.toInt()
        gridPaint.color = VectorSprites.withAlpha(green, 90)
        gridPaint.strokeWidth = 6f * tf.spriteScale
        canvas.drawLine(0f, py, tf.widthPx, py, gridPaint)
        gridPaint.color = green
        gridPaint.strokeWidth = 2.4f * tf.spriteScale
        canvas.drawLine(0f, py, tf.widthPx, py, gridPaint)
    }

    private fun drawSubtleCrtScanlines(canvas: Canvas, tf: ArenaTransform) {
        val step = (5.5f * tf.spriteScale).coerceAtLeast(4f)
        var y = 0f
        while (y < tf.heightPx) {
            canvas.drawLine(0f, y, tf.widthPx, y, scanlinePaint)
            y += step
        }
    }

    private fun drawFullScreenStarfieldAndHorizonGrid(
        canvas: Canvas,
        tf: ArenaTransform,
        time: Float,
        level: Int,
        theme: VisualTheme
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
                VectorSprites.withAlpha(theme.primaryNeonArgb.toInt(), alpha)
            } else {
                Color.argb(alpha, 220, 235, 255)
            }
            canvas.drawCircle(px, py, (0.85f + s.layer * 0.55f) * tf.spriteScale, starPaint)
        }

        // Mockup C subtle receding synthwave perspective grid ONLY in bottom ~22% of screen
        val horizonY = h * 0.78f
        val gridTint = if (theme == VisualTheme.CYBER_CYAN) {
            when (((level - 1) % 5) + 1) {
                1 -> 0xFF7B3FE4.toInt()
                2 -> 0xFF9C4D00.toInt()
                3 -> 0xFFB81D7B.toInt()
                4 -> 0xFF3E4CE0.toInt()
                else -> 0xFFB32038.toInt()
            }
        } else {
            theme.gridColorArgb.toInt()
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
        bunkerColor: Int,
        classicStyle: Boolean
    ) {
        for (b in engine.bunkers) {
            val cellW = b.cellSize * tf.scaleX
            val cellH = b.cellSize * tf.scaleY
            if (classicStyle) {
                val overlap = 0.35f
                for (r in 0 until b.rows) {
                    for (c in 0 until b.cols) {
                        val hp = b.cellAt(r, c)
                        if (hp <= 0) continue
                        val x0 = (b.left + c * b.cellSize) * tf.scaleX
                        val y0 = (b.top + r * b.cellSize) * tf.scaleY
                        bunkerPaint.color = VectorSprites.withAlpha(bunkerColor, 240)
                        canvas.drawRect(x0 - overlap, y0 - overlap, x0 + cellW + overlap, y0 + cellH + overlap, bunkerPaint)
                    }
                }
                continue
            }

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
                    bunkerPaint.color = VectorSprites.withAlpha(bunkerColor, (alpha * 0.28f).toInt())
                    rect.set(x0 - pad, y0 - pad, x0 + blockSize + pad, y0 + blockSize + pad)
                    canvas.drawRoundRect(rect, corner * 1.4f, corner * 1.4f, bunkerPaint)

                    // Crisp micro-block
                    bunkerPaint.color = VectorSprites.withAlpha(bunkerColor, alpha)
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

    private fun drawEnemies(
        canvas: Canvas,
        tf: ArenaTransform,
        engine: GameEngine,
        time: Float,
        classicStyle: Boolean
    ) {
        val theme = engine.profile.selectedTheme
        for (e in engine.enemies) {
            sprites.drawEnemy(
                canvas = canvas,
                enemy = e,
                cx = e.x * tf.scaleX,
                cy = e.y * tf.scaleY,
                scale = tf.spriteScale,
                marchFrame = engine.marchAnimFrame,
                theme = theme,
                classicStyle = classicStyle,
                worldY = e.y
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

    private fun drawUfo(
        canvas: Canvas,
        tf: ArenaTransform,
        engine: GameEngine,
        time: Float,
        classicStyle: Boolean
    ) {
        val ufo = engine.ufo ?: return
        if (classicStyle) {
            sprites.drawClassicUfo(
                canvas = canvas,
                ufo = ufo,
                cx = ufo.x * tf.scaleX,
                cy = ufo.y * tf.scaleY,
                scale = tf.spriteScale
            )
        } else {
            sprites.drawUfo(
                canvas,
                ufo,
                ufo.x * tf.scaleX,
                ufo.y * tf.scaleY,
                tf.spriteScale,
                time
            )
        }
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
        time: Float,
        classicStyle: Boolean
    ) {
        val p = engine.player
        if (classicStyle) {
            if (p.lives <= 0) return
            val playerExploding = engine.explosions.any { it.isPlayer }
            if (playerExploding) return
            val invulnBlink = p.invulnTimer > 0f && ((time * 18f).toInt() % 2 == 0)
            val alpha = if (invulnBlink) 120 else 255
            sprites.drawClassicCannon(
                canvas = canvas,
                cx = p.x * tf.scaleX,
                cy = p.y * tf.scaleY,
                scale = tf.spriteScale,
                color = 0xFF33FF55.toInt(),
                alpha = alpha
            )
            return
        }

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
        time: Float,
        classicStyle: Boolean
    ) {
        val s = tf.spriteScale
        val zigFlip = if (((time * 16f).toInt() % 2) == 0) 1f else -1f
        val animPhase = ((time * 14f).toInt() % 4)

        for (p in engine.projectiles) {
            val px = p.x * tf.scaleX
            val py = p.y * tf.scaleY
            when (p.kind) {
                ProjectileKind.PLAYER_CLASSIC_LASER -> {
                    // Authentic 1978 cellophane color band laser (green bottom -> white middle -> red UFO zone)
                    val bandColor = when {
                        p.y < 140f -> 0xFFFF2A3C.toInt()
                        p.y > WorldCoords.BUNKER_Y - 60f -> 0xFF33FF55.toInt()
                        else -> 0xFFF5FFF8.toInt()
                    }
                    projGlowPaint.color = VectorSprites.withAlpha(bandColor, 95)
                    canvas.drawRect(px - 3.6f * s, py - 12f * s, px + 3.6f * s, py + 12f * s, projGlowPaint)
                    projGlowPaint.color = bandColor
                    canvas.drawRect(px - 1.5f * s, py - 10f * s, px + 1.5f * s, py + 10f * s, projGlowPaint)
                }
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
                ProjectileKind.ENEMY_SQUIGGLY, ProjectileKind.ENEMY_PLASMA -> {
                    val boltColor = if (classicStyle) {
                        if (p.y >= WorldCoords.BUNKER_Y - 68f) 0xFF33FF55.toInt() else 0xFFF5FFF8.toInt()
                    } else {
                        0xFF66F7FF.toInt()
                    }
                    boltPath.reset()
                    boltPath.moveTo(px - 3.5f * s * zigFlip, py - 10f * s)
                    boltPath.lineTo(px + 3.5f * s * zigFlip, py - 3f * s)
                    boltPath.lineTo(px - 3.5f * s * zigFlip, py + 3f * s)
                    boltPath.lineTo(px + 3.5f * s * zigFlip, py + 10f * s)

                    boltPaint.color = VectorSprites.withAlpha(if (classicStyle) boltColor else primaryColor, 100)
                    boltPaint.strokeWidth = 6.2f * s
                    canvas.drawPath(boltPath, boltPaint)

                    boltPaint.color = boltColor
                    boltPaint.strokeWidth = 2.4f * s
                    canvas.drawPath(boltPath, boltPaint)
                }
                ProjectileKind.ENEMY_PLUNGER -> {
                    val boltColor = if (p.y >= WorldCoords.BUNKER_Y - 68f) 0xFF33FF55.toInt() else 0xFFF5FFF8.toInt()
                    projGlowPaint.color = boltColor
                    // Vertical stem + sliding horizontal T-bar
                    canvas.drawRect(px - 1.5f * s, py - 10f * s, px + 1.5f * s, py + 10f * s, projGlowPaint)
                    val barY = py + ((animPhase - 1.5f) * 4.2f) * s
                    canvas.drawRect(px - 5.2f * s, barY - 1.6f * s, px + 5.2f * s, barY + 1.6f * s, projGlowPaint)
                }
                ProjectileKind.ENEMY_ROLLING -> {
                    val boltColor = if (p.y >= WorldCoords.BUNKER_Y - 68f) 0xFF33FF55.toInt() else 0xFFF5FFF8.toInt()
                    projGlowPaint.color = boltColor
                    canvas.drawRect(px - 1.5f * s, py - 10f * s, px + 1.5f * s, py + 10f * s, projGlowPaint)
                    val tickOffset = if (animPhase % 2 == 0) 4.2f * s else -4.2f * s
                    canvas.drawRect(px, py - 5f * s, px + tickOffset, py - 2.5f * s, projGlowPaint)
                    canvas.drawRect(px - tickOffset, py + 2.5f * s, px, py + 5f * s, projGlowPaint)
                }
                ProjectileKind.ENEMY_HEAVY, ProjectileKind.BOSS_ORB -> {
                    projGlowPaint.color = VectorSprites.withAlpha(dangerColor, 165)
                    canvas.drawCircle(px, py, 9.2f * s, projGlowPaint)
                    canvas.drawCircle(px, py, 4f * s, projCorePaint)
                }
            }
        }
    }

    private fun drawPixelParticlesAndTexts(
        canvas: Canvas,
        tf: ArenaTransform,
        engine: GameEngine,
        time: Float
    ) {
        val s = tf.spriteScale
        for (ex in engine.explosions) {
            sprites.drawPixelExplosion(
                canvas = canvas,
                explosion = ex,
                cx = ex.x * tf.scaleX,
                cy = ex.y * tf.scaleY,
                scale = s,
                time = time
            )
        }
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

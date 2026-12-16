package cz.radekvlk.voidvanguard.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import cz.radekvlk.voidvanguard.engine.BossArchetype
import cz.radekvlk.voidvanguard.engine.BossBeamMode
import cz.radekvlk.voidvanguard.engine.BossLaserState
import cz.radekvlk.voidvanguard.engine.EnemyState
import cz.radekvlk.voidvanguard.engine.GameEngine
import cz.radekvlk.voidvanguard.engine.ProjectileKind
import cz.radekvlk.voidvanguard.engine.WorldCoords
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.VisualTheme
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.ceil
import kotlin.math.cos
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
    private val horizonPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val bunkerBitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val bunkerCaches = ArrayList<CachedBunker>(4)
    private var cachedHorizonBitmap: Bitmap? = null
    private var cachedHorizonW = -1
    private var cachedHorizonH = -1
    private val horizonDestRect = RectF()
    private val rect = RectF()
    private val projPath = Path()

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
            drawAtmosphericPlanetarySpace(canvas, tf, time)
            drawClassicGroundLine(canvas, tf, engine.player.x)
        } else {
            drawFullScreenStarfieldAndHorizonGrid(canvas, tf, time, engine.sector, theme)
            drawDangerLine(canvas, tf, danger, time)
        }

        drawBunkers(canvas, tf, engine, if (isClassicStyle) 0xFF38FF9C.toInt() else shield, isClassicStyle)
        drawShockwaves(canvas, tf, engine)
        drawPowerUps(canvas, tf, engine, time)
        drawEnemies(canvas, tf, engine, time, isClassicStyle)
        drawUfo(canvas, tf, engine, time, isClassicStyle)
        drawBoss(canvas, tf, engine, danger, time)
        drawPlayer(canvas, tf, engine, primary, secondary, time, isClassicStyle)
        drawProjectiles(canvas, tf, engine, primary, secondary, danger, shield, time, isClassicStyle)
        drawPixelParticlesAndTexts(canvas, tf, engine, time)

        canvas.restore()
    }

    private fun drawAtmosphericPlanetarySpace(canvas: Canvas, tf: ArenaTransform, time: Float) {
        val w = tf.widthPx
        val h = tf.heightPx

        // Subtle crisp micro-stars in deep OLED space
        for (s in stars) {
            val speed = s.layer * 0.012f
            val yFrac = (s.yNorm + time * speed) % 1f
            val px = s.xNorm * w
            val py = yFrac * h * 0.86f
            val alpha = 28 + s.layer * 30
            starPaint.color = if (s.layer == 3) {
                VectorSprites.withAlpha(0xFF66F7FF.toInt(), alpha)
            } else {
                Color.argb(alpha, 210, 230, 245)
            }
            canvas.drawCircle(px, py, (0.65f + s.layer * 0.35f) * tf.spriteScale, starPaint)
        }

        // Pre-baked immutable half-res strip for the emerald-teal planetary atmosphere glow + rim.
        // Avoids per-frame 4000px+ stroked drawCircle + full-screen RadialGradient shader on Vulkan HWUI.
        val viewW = w.toInt().coerceAtLeast(1)
        val viewH = h.toInt().coerceAtLeast(1)
        val existing = cachedHorizonBitmap
        if (existing == null || existing.isRecycled || cachedHorizonW != viewW || cachedHorizonH != viewH) {
            val r = maxOf(w * 1.15f, h * 0.95f)
            val cx = w * 0.5f
            val cy = h + r * 0.72f
            val stripTop = (cy - r).toInt().coerceIn(0, (viewH - 1).coerceAtLeast(0))
            val stripH = (viewH - stripTop).coerceAtLeast(1)
            val bmpW = (viewW / 2).coerceAtLeast(1)
            val bmpH = (stripH / 2).coerceAtLeast(1)

            val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val offCanvas = Canvas(bmp)
            offCanvas.scale(bmpW.toFloat() / viewW.toFloat(), bmpH.toFloat() / stripH.toFloat())
            offCanvas.translate(0f, -stripTop.toFloat())

            horizonPaint.shader = RadialGradient(
                cx,
                cy,
                r,
                intArrayOf(
                    0xFF0A2422.toInt(),
                    0xFF0E3832.toInt(),
                    0xFF19584C.toInt(),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0.0f, 0.76f, 0.92f, 1.0f),
                Shader.TileMode.CLAMP
            )
            offCanvas.drawCircle(cx, cy, r, horizonPaint)

            gridPaint.color = VectorSprites.withAlpha(0xFF38FF9C.toInt(), 52)
            gridPaint.strokeWidth = 1.5f * tf.spriteScale
            offCanvas.drawCircle(cx, cy, r * 0.93f, gridPaint)

            cachedHorizonBitmap = bmp
            cachedHorizonW = viewW
            cachedHorizonH = viewH
            horizonDestRect.set(0f, stripTop.toFloat(), w, h)
        }
        val horizonBmp = cachedHorizonBitmap
        if (horizonBmp != null && !horizonBmp.isRecycled) {
            canvas.drawBitmap(horizonBmp, null, horizonDestRect, bunkerBitmapPaint)
        }
    }

    private fun drawClassicGroundLine(canvas: Canvas, tf: ArenaTransform, playerWorldX: Float) {
        val py = WorldCoords.GROUND_LINE_Y * tf.scaleY
        val green = 0xFF38FF9C.toInt()
        gridPaint.color = VectorSprites.withAlpha(green, 54)
        gridPaint.strokeWidth = 5.5f * tf.spriteScale
        canvas.drawLine(0f, py, tf.widthPx, py, gridPaint)
        gridPaint.color = VectorSprites.withAlpha(green, 175)
        gridPaint.strokeWidth = 1.8f * tf.spriteScale
        canvas.drawLine(0f, py, tf.widthPx, py, gridPaint)

        // Bright reflection pool right beneath the cannon
        val px = playerWorldX * tf.scaleX
        val span = 62f * tf.spriteScale
        gridPaint.color = VectorSprites.withAlpha(0xFFFFFFFF.toInt(), 210)
        gridPaint.strokeWidth = 2.4f * tf.spriteScale
        canvas.drawLine(px - span, py, px + span, py, gridPaint)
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
        while (bunkerCaches.size < engine.bunkers.size) {
            bunkerCaches += CachedBunker()
        }
        for (idx in engine.bunkers.indices) {
            val b = engine.bunkers[idx]
            val cache = bunkerCaches[idx]
            val cellW = b.cellSize * tf.scaleX
            val cellH = b.cellSize * tf.scaleY
            val margin = ceil(maxOf(cellW, cellH) * 0.45f).toInt().coerceAtLeast(2)
            val bmpW = ceil(b.width * tf.scaleX + margin * 2f).toInt().coerceAtLeast(1)
            val bmpH = ceil(b.height * tf.scaleY + margin * 2f).toInt().coerceAtLeast(1)

            val needsRebake = cache.bitmap == null ||
                cache.bitmap!!.isRecycled ||
                cache.version != b.renderVersion ||
                cache.widthPx != bmpW ||
                cache.heightPx != bmpH ||
                cache.color != bunkerColor ||
                cache.classic != classicStyle

            if (needsRebake) {
                // Allocate a fresh immutable bitmap rather than erasing/mutating an existing one
                // that HardwareRenderer RenderThread may still be sampling for the prior frame.
                val bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                cache.bitmap = bmp
                val offCanvas = Canvas(bmp)
                bakeBunkerBitmap(
                    canvas = offCanvas,
                    margin = margin.toFloat(),
                    cellW = cellW,
                    cellH = cellH,
                    b = b,
                    bunkerColor = bunkerColor,
                    classicStyle = classicStyle
                )
                cache.version = b.renderVersion
                cache.widthPx = bmpW
                cache.heightPx = bmpH
                cache.color = bunkerColor
                cache.classic = classicStyle
            }

            val bmp = cache.bitmap ?: continue
            canvas.drawBitmap(
                bmp,
                b.left * tf.scaleX - margin,
                b.top * tf.scaleY - margin,
                bunkerBitmapPaint
            )
            if (classicStyle && b.hasActiveScorch) {
                drawBunkerScorchOverlay(canvas, tf, b, bunkerColor)
            }
        }
    }

    private fun drawBunkerScorchOverlay(
        canvas: Canvas,
        tf: ArenaTransform,
        b: cz.radekvlk.voidvanguard.engine.Bunker,
        bunkerColor: Int
    ) {
        val cellW = b.cellSize * tf.scaleX
        val cellH = b.cellSize * tf.scaleY
        val originX = b.left * tf.scaleX
        val originY = b.top * tf.scaleY
        val padX = cellW * 0.08f
        val padY = cellH * 0.08f
        val corner = minOf(cellW, cellH) * 0.16f

        for (r in 0 until b.rows) {
            for (c in 0 until b.cols) {
                if (b.cellAt(r, c) <= 0) continue
                val scorch = b.scorchAt(r, c).coerceIn(0f, 1f)
                if (scorch <= 0.02f) continue
                val x0 = originX + c * cellW
                val y0 = originY + r * cellH
                if (scorch > 0.08f) {
                    bunkerPaint.color = VectorSprites.withAlpha(0xFFFFB02E.toInt(), (95 * scorch).toInt())
                    rect.set(x0 - padX * 2f, y0 - padY * 2f, x0 + cellW + padX * 2f, y0 + cellH + padY * 2f)
                    canvas.drawRoundRect(rect, corner * 1.4f, corner * 1.4f, bunkerPaint)
                }
                val cellColor = blendColors(bunkerColor, 0xFFFFC845.toInt(), scorch * 0.85f)
                bunkerPaint.color = VectorSprites.withAlpha(cellColor, (225 * scorch).toInt())
                rect.set(x0 + padX, y0 + padY, x0 + cellW - padX, y0 + cellH - padY)
                canvas.drawRoundRect(rect, corner, corner, bunkerPaint)
            }
        }
    }

    private fun bakeBunkerBitmap(
        canvas: Canvas,
        margin: Float,
        cellW: Float,
        cellH: Float,
        b: cz.radekvlk.voidvanguard.engine.Bunker,
        bunkerColor: Int,
        classicStyle: Boolean
    ) {
        if (classicStyle) {
            val padX = cellW * 0.08f
            val padY = cellH * 0.08f
            val corner = minOf(cellW, cellH) * 0.16f
            val highlightColor = VectorSprites.withAlpha(
                blendColors(bunkerColor, Color.WHITE, 0.42f),
                175
            )
            val baseFillColor = VectorSprites.withAlpha(bunkerColor, 225)
            for (r in 0 until b.rows) {
                for (c in 0 until b.cols) {
                    val hp = b.cellAt(r, c)
                    if (hp <= 0) continue
                    val x0 = margin + c * cellW
                    val y0 = margin + r * cellH
                    bunkerPaint.color = baseFillColor
                    rect.set(x0 + padX, y0 + padY, x0 + cellW - padX, y0 + cellH - padY)
                    canvas.drawRoundRect(rect, corner, corner, bunkerPaint)

                    bunkerPaint.color = highlightColor
                    canvas.drawRect(
                        x0 + padX * 1.4f,
                        y0 + padY * 1.2f,
                        x0 + cellW - padX * 1.4f,
                        y0 + padY * 1.2f + cellH * 0.18f,
                        bunkerPaint
                    )
                }
            }
            return
        }

        val blockSize = minOf(cellW, cellH)
        val pad = blockSize * 0.12f
        val corner = blockSize * 0.22f
        for (r in 0 until b.rows) {
            for (c in 0 until b.cols) {
                val hp = b.cellAt(r, c)
                if (hp <= 0) continue
                val x0 = margin + c * cellW
                val y0 = margin + r * cellH
                val alpha = if (hp >= b.maxCellHp) 230 else 135

                bunkerPaint.color = VectorSprites.withAlpha(bunkerColor, (alpha * 0.28f).toInt())
                rect.set(x0 - pad, y0 - pad, x0 + blockSize + pad, y0 + blockSize + pad)
                canvas.drawRoundRect(rect, corner * 1.4f, corner * 1.4f, bunkerPaint)

                bunkerPaint.color = VectorSprites.withAlpha(bunkerColor, alpha)
                rect.set(x0 + pad, y0 + pad, x0 + blockSize - pad, y0 + blockSize - pad)
                canvas.drawRoundRect(rect, corner, corner, bunkerPaint)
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
                scale = tf.spriteScale,
                time = time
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
                val emitterY = by + 22f * tf.spriteScale
                when (b.beamMode) {
                    BossBeamMode.NONE -> Unit
                    BossBeamMode.FLAME_CONE -> {
                        val pulse = (sin(time * 24f) + 1f) * 0.5f
                        val flameOrange = 0xFFFF7A00.toInt()
                        val reachY = (by + 340f * tf.scaleY).coerceAtMost(tf.heightPx)
                        for (clawSign in listOf(-1f, 1f)) {
                            val ex = bx + clawSign * 86f * tf.scaleX
                            val ey = by + 42f * tf.scaleY
                            laserPaint.color = VectorSprites.withAlpha(flameOrange, (115 + 115 * pulse).toInt())
                            canvas.drawCircle(ex, ey, (13f + 5f * pulse) * tf.spriteScale, laserPaint)
                            gridPaint.color = VectorSprites.withAlpha(flameOrange, (95 + 130 * pulse).toInt())
                            gridPaint.strokeWidth = 2.6f * tf.spriteScale
                            val aimX = b.laserTargetX * tf.scaleX
                            val spreadX = 150f * tf.scaleX
                            canvas.drawLine(ex, ey, aimX - spreadX, reachY, gridPaint)
                            canvas.drawLine(ex, ey, aimX + spreadX, reachY, gridPaint)
                        }
                    }
                    BossBeamMode.DIAGONAL_X -> {
                        val y0World = b.y + b.height * 0.35f
                        val x0L = (b.x - 120f).coerceAtLeast(WorldCoords.ARENA_LEFT + 20f) * tf.scaleX
                        val x0R = (b.x + 120f).coerceAtMost(WorldCoords.ARENA_RIGHT - 20f) * tf.scaleX
                        val y0 = y0World * tf.scaleY
                        val x1R = (b.laserTargetX + 185f).coerceIn(WorldCoords.ARENA_LEFT + 30f, WorldCoords.ARENA_RIGHT - 30f) * tf.scaleX
                        val x1L = (b.laserTargetX - 185f).coerceIn(WorldCoords.ARENA_LEFT + 30f, WorldCoords.ARENA_RIGHT - 30f) * tf.scaleX
                        val xColor = 0xFFC75BFF.toInt()
                        drawDiagonalBeamTelegraph(canvas, tf, x0L, y0, x1R, tf.heightPx, xColor, time)
                        drawDiagonalBeamTelegraph(canvas, tf, x0R, y0, x1L, tf.heightPx, xColor, time)
                    }
                    BossBeamMode.TRI_OVERDRIVE -> {
                        val centerX = b.laserTargetX * tf.scaleX
                        drawSingleBeamTelegraph(canvas, tf, bx, emitterY, centerX, dangerColor, time)
                        if (b.phase >= 2) {
                            val minX = WorldCoords.ARENA_LEFT + 22f
                            val maxX = WorldCoords.ARENA_RIGHT - 22f
                            val leftX = (b.laserTargetX - 195f).coerceIn(minX, maxX) * tf.scaleX
                            val rightX = (b.laserTargetX + 195f).coerceIn(minX, maxX) * tf.scaleX
                            drawSingleBeamTelegraph(canvas, tf, bx - 72f * tf.spriteScale, emitterY, leftX, 0xFFFFB02E.toInt(), time)
                            drawSingleBeamTelegraph(canvas, tf, bx + 72f * tf.spriteScale, emitterY, rightX, 0xFFFFB02E.toInt(), time)
                        }
                    }
                }
            }
            BossLaserState.FIRING -> {
                when (b.beamMode) {
                    BossBeamMode.NONE -> Unit
                    BossBeamMode.FLAME_CONE -> {
                        val pulse = (sin(time * 40f) + 1f) * 0.5f
                        for (clawSign in listOf(-1f, 1f)) {
                            val ex = bx + clawSign * 86f * tf.scaleX
                            val ey = by + 42f * tf.scaleY
                            laserPaint.color = VectorSprites.withAlpha(0xFFFF4500.toInt(), 175)
                            canvas.drawCircle(ex, ey, (20f + 7f * pulse) * tf.spriteScale, laserPaint)
                            laserPaint.color = VectorSprites.withAlpha(0xFFFFE066.toInt(), 215)
                            canvas.drawCircle(ex, ey, (11f + 4f * pulse) * tf.spriteScale, laserPaint)
                            laserPaint.color = Color.WHITE
                            canvas.drawCircle(ex, ey, 5.5f * tf.spriteScale, laserPaint)
                        }
                    }
                    BossBeamMode.DIAGONAL_X -> {
                        val y0World = b.y + b.height * 0.35f
                        val x0L = (b.x - 120f).coerceAtLeast(WorldCoords.ARENA_LEFT + 20f) * tf.scaleX
                        val x0R = (b.x + 120f).coerceAtMost(WorldCoords.ARENA_RIGHT - 20f) * tf.scaleX
                        val y0 = y0World * tf.scaleY
                        val x1R = (b.laserTargetX + 185f).coerceIn(WorldCoords.ARENA_LEFT + 30f, WorldCoords.ARENA_RIGHT - 30f) * tf.scaleX
                        val x1L = (b.laserTargetX - 185f).coerceIn(WorldCoords.ARENA_LEFT + 30f, WorldCoords.ARENA_RIGHT - 30f) * tf.scaleX
                        val xColor = 0xFFC75BFF.toInt()
                        drawDiagonalBeamFiring(canvas, tf, x0L, y0, x1R, tf.heightPx, xColor, time)
                        drawDiagonalBeamFiring(canvas, tf, x0R, y0, x1L, tf.heightPx, xColor, time)
                    }
                    BossBeamMode.TRI_OVERDRIVE -> {
                        drawSingleBeamFiring(canvas, tf, b.laserX * tf.scaleX, by, dangerColor, time)
                        if (b.phase >= 2) {
                            val minX = WorldCoords.ARENA_LEFT + 22f
                            val maxX = WorldCoords.ARENA_RIGHT - 22f
                            val leftX = (b.laserX - 195f).coerceIn(minX, maxX) * tf.scaleX
                            val rightX = (b.laserX + 195f).coerceIn(minX, maxX) * tf.scaleX
                            drawSingleBeamFiring(canvas, tf, leftX, by, 0xFFFFB02E.toInt(), time)
                            drawSingleBeamFiring(canvas, tf, rightX, by, 0xFFFFB02E.toInt(), time)
                        }
                    }
                }
            }
            BossLaserState.IDLE -> Unit
        }

        sprites.drawBoss(canvas, b, bx, by, tf.spriteScale, time, engine.profile.selectedTheme)
    }

    private fun drawDiagonalBeamTelegraph(
        canvas: Canvas,
        tf: ArenaTransform,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        beamColor: Int,
        time: Float
    ) {
        val pulse = (sin(time * 28f) + 1f) * 0.5f
        laserPaint.color = VectorSprites.withAlpha(beamColor, 185)
        canvas.drawCircle(x0, y0, (11f + 5f * pulse) * tf.spriteScale, laserPaint)
        gridPaint.color = VectorSprites.withAlpha(beamColor, (100 + 135 * pulse).toInt())
        gridPaint.strokeWidth = 3.2f * tf.spriteScale
        canvas.drawLine(x0, y0, x1, y1, gridPaint)
        gridPaint.color = VectorSprites.withAlpha(0xFF00F0FF.toInt(), (115 + 120 * pulse).toInt())
        gridPaint.strokeWidth = 2.2f * tf.spriteScale
        canvas.drawCircle(x1, y1 - 14f * tf.spriteScale, (16f + 6f * pulse) * tf.spriteScale, gridPaint)
    }

    private fun drawDiagonalBeamFiring(
        canvas: Canvas,
        tf: ArenaTransform,
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        beamColor: Int,
        time: Float
    ) {
        val pulse = 1f + 0.16f * sin(time * 36f)
        boltPaint.color = VectorSprites.withAlpha(beamColor, 145)
        boltPaint.strokeWidth = 30f * tf.spriteScale * pulse
        canvas.drawLine(x0, y0, x1, y1, boltPaint)
        boltPaint.color = VectorSprites.withAlpha(0xFF00F0FF.toInt(), 205)
        boltPaint.strokeWidth = 14f * tf.spriteScale * pulse
        canvas.drawLine(x0, y0, x1, y1, boltPaint)
        boltPaint.color = Color.WHITE
        boltPaint.strokeWidth = 5.5f * tf.spriteScale
        canvas.drawLine(x0, y0, x1, y1, boltPaint)
    }

    private fun drawSingleBeamTelegraph(
        canvas: Canvas,
        tf: ArenaTransform,
        emitterX: Float,
        emitterY: Float,
        targetX: Float,
        beamColor: Int,
        time: Float
    ) {
        val pulse = (sin(time * 28f) + 1f) * 0.5f
        val alpha = (95 + 135 * pulse).toInt()
        laserPaint.color = VectorSprites.withAlpha(beamColor, 180)
        canvas.drawCircle(emitterX, emitterY, (11f + 5f * pulse) * tf.spriteScale, laserPaint)
        laserPaint.color = Color.WHITE
        canvas.drawCircle(emitterX, emitterY, 4.5f * tf.spriteScale, laserPaint)
        gridPaint.color = VectorSprites.withAlpha(beamColor, alpha)
        gridPaint.strokeWidth = 3.2f * tf.spriteScale
        canvas.drawLine(emitterX, emitterY, targetX, tf.heightPx, gridPaint)
        gridPaint.color = VectorSprites.withAlpha(0xFFFFE066.toInt(), (110 + 120 * pulse).toInt())
        gridPaint.strokeWidth = 2.2f * tf.spriteScale
        canvas.drawCircle(targetX, tf.heightPx - 14f * tf.spriteScale, (16f + 6f * pulse) * tf.spriteScale, gridPaint)
    }

    private fun drawSingleBeamFiring(
        canvas: Canvas,
        tf: ArenaTransform,
        lx: Float,
        by: Float,
        beamColor: Int,
        time: Float
    ) {
        val halfW = (16f + 3f * sin(time * 36f)) * tf.spriteScale
        laserPaint.color = VectorSprites.withAlpha(beamColor, 155)
        canvas.drawRect(lx - halfW * 1.7f, by, lx + halfW * 1.7f, tf.heightPx, laserPaint)
        laserPaint.color = VectorSprites.withAlpha(0xFFFFE066.toInt(), 185)
        canvas.drawRect(lx - halfW * 0.9f, by, lx + halfW * 0.9f, tf.heightPx, laserPaint)
        laserPaint.color = Color.WHITE
        canvas.drawRect(lx - halfW * 0.42f, by, lx + halfW * 0.42f, tf.heightPx, laserPaint)
        laserPaint.color = VectorSprites.withAlpha(beamColor, 180)
        canvas.drawOval(
            lx - halfW * 2.2f,
            tf.heightPx - 24f * tf.spriteScale,
            lx + halfW * 2.2f,
            tf.heightPx,
            laserPaint
        )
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
                color = 0xFF38FF9C.toInt(),
                alpha = alpha,
                muzzleFlash = p.muzzleFlashTimer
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
                    // Glowing emerald-white plasma lance
                    val lanceColor = 0xFF38FF9C.toInt()
                    projGlowPaint.color = VectorSprites.withAlpha(lanceColor, 130)
                    canvas.drawRoundRect(px - 4.2f * s, py - 15f * s, px + 4.2f * s, py + 15f * s, 4f * s, 4f * s, projGlowPaint)
                    canvas.drawRoundRect(px - 1.7f * s, py - 12f * s, px + 1.7f * s, py + 10f * s, 2f * s, 2f * s, projCorePaint)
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
                    val boltColor = 0xFF66F7FF.toInt()
                    val x0 = px - 3.6f * s * zigFlip
                    val y0 = py - 10f * s
                    val x1 = px + 3.6f * s * zigFlip
                    val y1 = py - 3f * s
                    val x2 = x0
                    val y2 = py + 3f * s
                    val x3 = x1
                    val y3 = py + 10f * s

                    boltPaint.color = VectorSprites.withAlpha(if (classicStyle) boltColor else primaryColor, 130)
                    boltPaint.strokeWidth = 6.5f * s
                    canvas.drawLine(x0, y0, x1, y1, boltPaint)
                    canvas.drawLine(x1, y1, x2, y2, boltPaint)
                    canvas.drawLine(x2, y2, x3, y3, boltPaint)

                    boltPaint.color = Color.WHITE
                    boltPaint.strokeWidth = 2.2f * s
                    canvas.drawLine(x0, y0, x1, y1, boltPaint)
                    canvas.drawLine(x1, y1, x2, y2, boltPaint)
                    canvas.drawLine(x2, y2, x3, y3, boltPaint)
                }
                ProjectileKind.ENEMY_PLUNGER -> {
                    val boltColor = 0xFF38FF9C.toInt()
                    projGlowPaint.color = VectorSprites.withAlpha(boltColor, 135)
                    canvas.drawRoundRect(px - 3.2f * s, py - 11f * s, px + 3.2f * s, py + 11f * s, 3f * s, 3f * s, projGlowPaint)
                    val barY = py + ((animPhase - 1.5f) * 4.0f) * s
                    canvas.drawRoundRect(px - 6.8f * s, barY - 3.0f * s, px + 6.8f * s, barY + 3.0f * s, 3f * s, 3f * s, projGlowPaint)
                    projGlowPaint.color = Color.WHITE
                    canvas.drawRect(px - 1.3f * s, py - 9f * s, px + 1.3f * s, py + 9f * s, projGlowPaint)
                    canvas.drawRect(px - 4.8f * s, barY - 1.3f * s, px + 4.8f * s, barY + 1.3f * s, projGlowPaint)
                }
                ProjectileKind.ENEMY_ROLLING -> {
                    val boltColor = 0xFFA6F9FF.toInt()
                    projGlowPaint.color = VectorSprites.withAlpha(boltColor, 135)
                    canvas.drawRoundRect(px - 3.4f * s, py - 11f * s, px + 3.4f * s, py + 11f * s, 3f * s, 3f * s, projGlowPaint)
                    val tickOffset = if (animPhase % 2 == 0) 4.4f * s else -4.4f * s
                    projGlowPaint.color = Color.WHITE
                    canvas.drawRect(px - 1.3f * s, py - 9f * s, px + 1.3f * s, py + 9f * s, projGlowPaint)
                    canvas.drawRect(px, py - 5f * s, px + tickOffset, py - 2.6f * s, projGlowPaint)
                    canvas.drawRect(px - tickOffset, py + 2.6f * s, px, py + 5f * s, projGlowPaint)
                }
                ProjectileKind.ENEMY_HEAVY, ProjectileKind.BOSS_ORB -> {
                    projGlowPaint.color = VectorSprites.withAlpha(dangerColor, 165)
                    canvas.drawCircle(px, py, 9.2f * s, projGlowPaint)
                    canvas.drawCircle(px, py, 4f * s, projCorePaint)
                }
                ProjectileKind.BOSS_WAVE_BOLT -> {
                    val deg = (atan2(p.vy, p.vx) * 180f / PI.toFloat())
                    val zig = if (((time * 24f).toInt() % 2) == 0) 6.5f * s else -6.5f * s
                    canvas.save()
                    canvas.translate(px, py)
                    canvas.rotate(deg)
                    projPath.reset()
                    projPath.moveTo(-21f * s, 0f)
                    projPath.lineTo(-9f * s, zig)
                    projPath.lineTo(1f * s, -zig)
                    projPath.lineTo(11f * s, zig * 0.8f)
                    projPath.lineTo(21f * s, 0f)
                    boltPaint.color = VectorSprites.withAlpha(0xFF00F0FF.toInt(), 165)
                    boltPaint.strokeWidth = 9.5f * s
                    canvas.drawPath(projPath, boltPaint)
                    boltPaint.color = 0xFF38FF9C.toInt()
                    boltPaint.strokeWidth = 4.8f * s
                    canvas.drawPath(projPath, boltPaint)
                    boltPaint.color = Color.WHITE
                    boltPaint.strokeWidth = 2.2f * s
                    canvas.drawPath(projPath, boltPaint)
                    canvas.restore()
                }
                ProjectileKind.BOSS_MINE -> {
                    val nearDetonate = p.splitTimer in 0f..0.70f
                    val mineColor = if (nearDetonate && ((time * 24f).toInt() % 2 == 0)) {
                        0xFFFFE066.toInt()
                    } else {
                        0xFFFF3B5C.toInt()
                    }
                    val blastR = (if (p.blastRadius > 0f) p.blastRadius else 78f) * s
                    val blastPulse = (sin(time * 10f + p.age) + 1f) * 0.5f
                    gridPaint.color = VectorSprites.withAlpha(mineColor, (45 + 75 * blastPulse).toInt())
                    gridPaint.strokeWidth = 1.8f * s
                    canvas.drawCircle(px, py, blastR, gridPaint)

                    val r = 15.5f * s * (1f + 0.12f * sin(time * 14f))
                    canvas.save()
                    canvas.translate(px, py)
                    canvas.rotate(time * 75f)
                    projGlowPaint.color = VectorSprites.withAlpha(mineColor, 125)
                    canvas.drawCircle(0f, 0f, r * 1.35f, projGlowPaint)
                    boltPaint.color = mineColor
                    boltPaint.strokeWidth = 3f * s
                    val spike = r * 1.25f
                    canvas.drawLine(-spike, 0f, spike, 0f, boltPaint)
                    canvas.drawLine(0f, -spike, 0f, spike, boltPaint)
                    val diag = spike * 0.78f
                    canvas.drawLine(-diag, -diag, diag, diag, boltPaint)
                    canvas.drawLine(diag, -diag, -diag, diag, boltPaint)
                    projGlowPaint.color = mineColor
                    canvas.drawCircle(0f, 0f, r * 0.65f, projGlowPaint)
                    canvas.drawCircle(0f, 0f, 5.2f * s, projCorePaint)
                    canvas.restore()
                }
                ProjectileKind.BOSS_BOUNCE -> {
                    val amber = 0xFFFFB000.toInt()
                    val r = 15f * s
                    canvas.save()
                    canvas.translate(px, py)
                    canvas.rotate(time * 540f)
                    projGlowPaint.color = VectorSprites.withAlpha(amber, 115)
                    canvas.drawCircle(0f, 0f, r * 1.25f, projGlowPaint)
                    projPath.reset()
                    val teeth = 8
                    for (t in 0 until teeth) {
                        val a0 = (t.toFloat() / teeth) * (2f * PI).toFloat()
                        val a1 = ((t + 0.55f) / teeth) * (2f * PI).toFloat()
                        val a2 = ((t + 1f) / teeth) * (2f * PI).toFloat()
                        val x0 = cos(a0) * (r * 0.62f)
                        val y0 = sin(a0) * (r * 0.62f)
                        val xt = cos(a1) * (r * 1.15f)
                        val yt = sin(a1) * (r * 1.15f)
                        val x2 = cos(a2) * (r * 0.62f)
                        val y2 = sin(a2) * (r * 0.62f)
                        if (t == 0) projPath.moveTo(x0, y0)
                        projPath.lineTo(xt, yt)
                        projPath.lineTo(x2, y2)
                    }
                    projPath.close()
                    projGlowPaint.color = amber
                    canvas.drawPath(projPath, projGlowPaint)
                    boltPaint.color = Color.WHITE
                    boltPaint.strokeWidth = 1.9f * s
                    canvas.drawPath(projPath, boltPaint)
                    canvas.drawCircle(0f, 0f, 4.4f * s, projCorePaint)
                    canvas.restore()
                }
                ProjectileKind.BOSS_HOMING -> {
                    val mag = 0xFFFF3DF0.toInt()
                    val deg = (atan2(p.vy, p.vx) * 180f / PI.toFloat())
                    val flameLen = (9f + 5f * sin(time * 42f)) * s
                    canvas.save()
                    canvas.translate(px, py)
                    canvas.rotate(deg)
                    // Thruster flame cone
                    projGlowPaint.color = VectorSprites.withAlpha(0xFFFF8800.toInt(), 210)
                    projPath.reset()
                    projPath.moveTo(-10f * s, -4f * s)
                    projPath.lineTo(-10f * s - flameLen, 0f)
                    projPath.lineTo(-10f * s, 4f * s)
                    projPath.close()
                    canvas.drawPath(projPath, projGlowPaint)

                    // Finned missile fuselage
                    projPath.reset()
                    projPath.moveTo(18f * s, 0f)
                    projPath.lineTo(6f * s, -5f * s)
                    projPath.lineTo(-10f * s, -5f * s)
                    projPath.lineTo(-14f * s, -10.5f * s)
                    projPath.lineTo(-8f * s, 0f)
                    projPath.lineTo(-14f * s, 10.5f * s)
                    projPath.lineTo(-10f * s, 5f * s)
                    projPath.lineTo(6f * s, 5f * s)
                    projPath.close()
                    projGlowPaint.color = VectorSprites.withAlpha(mag, 115)
                    canvas.drawCircle(0f, 0f, 16f * s, projGlowPaint)
                    projGlowPaint.color = mag
                    canvas.drawPath(projPath, projGlowPaint)
                    boltPaint.color = Color.WHITE
                    boltPaint.strokeWidth = 1.6f * s
                    canvas.drawPath(projPath, boltPaint)
                    canvas.drawCircle(11f * s, 0f, 3.2f * s, projCorePaint)
                    canvas.restore()
                }
                ProjectileKind.BOSS_BOMB -> {
                    val gold = 0xFFFFE066.toInt()
                    val crimson = 0xFFFF2A45.toInt()
                    val blink = ((time * 12f).toInt() % 2) == 0
                    projGlowPaint.color = VectorSprites.withAlpha(crimson, 140)
                    canvas.drawRoundRect(px - 9f * s, py - 15f * s, px + 9f * s, py + 15f * s, 7f * s, 7f * s, projGlowPaint)
                    projGlowPaint.color = gold
                    canvas.drawRoundRect(px - 5.5f * s, py - 11f * s, px + 5.5f * s, py + 11f * s, 5f * s, 5f * s, projGlowPaint)
                    boltPaint.color = crimson
                    boltPaint.strokeWidth = 3f * s
                    canvas.drawLine(px - 11f * s, py - 10f * s, px + 11f * s, py - 10f * s, boltPaint)
                    canvas.drawLine(px - 9f * s, py - 4f * s, px + 9f * s, py - 4f * s, boltPaint)
                    projGlowPaint.color = if (blink) Color.WHITE else crimson
                    canvas.drawCircle(px, py + 6f * s, 3.6f * s, projGlowPaint)
                }
                ProjectileKind.BOSS_MORTAR -> {
                    val tx = p.targetX * tf.scaleX
                    val ty = p.targetY * tf.scaleY
                    val blastR = (if (p.blastRadius > 0f) p.blastRadius else 72f) * s
                    val pulse = (sin(time * 22f) + 1f) * 0.5f
                    val reticleColor = if (pulse > 0.5f) 0xFFFF3B5C.toInt() else 0xFFFFB000.toInt()

                    // Ground blast reticle at impact target
                    projGlowPaint.color = VectorSprites.withAlpha(reticleColor, (36 + 50 * pulse).toInt())
                    canvas.drawCircle(tx, ty, blastR, projGlowPaint)
                    gridPaint.color = VectorSprites.withAlpha(reticleColor, (150 + 95 * pulse).toInt())
                    gridPaint.strokeWidth = 2.4f * s
                    canvas.drawCircle(tx, ty, blastR, gridPaint)
                    canvas.drawLine(tx - 16f * s, ty, tx + 16f * s, ty, gridPaint)
                    canvas.drawLine(tx, ty - 16f * s, tx, ty + 16f * s, gridPaint)

                    // Mortar shell in flight
                    val deg = (atan2(p.vy, p.vx) * 180f / PI.toFloat())
                    canvas.save()
                    canvas.translate(px, py)
                    canvas.rotate(deg)
                    projGlowPaint.color = VectorSprites.withAlpha(0xFFFF6A00.toInt(), 175)
                    canvas.drawRoundRect(-12f * s, -7f * s, 12f * s, 7f * s, 6f * s, 6f * s, projGlowPaint)
                    projGlowPaint.color = 0xFFFFE066.toInt()
                    canvas.drawRoundRect(-8f * s, -4f * s, 9f * s, 4f * s, 4f * s, 4f * s, projGlowPaint)
                    canvas.drawCircle(5f * s, 0f, 3.2f * s, projCorePaint)
                    canvas.restore()
                }
                ProjectileKind.BOSS_FLAME -> {
                    val deg = (atan2(p.vy, p.vx) * 180f / PI.toFloat())
                    val lifeFrac = (p.life / 0.95f).coerceIn(0.2f, 1f)
                    val flameScale = s * (1.25f - 0.35f * lifeFrac)
                    canvas.save()
                    canvas.translate(px, py)
                    canvas.rotate(deg)
                    projGlowPaint.color = VectorSprites.withAlpha(0xFFFF3800.toInt(), (165 * lifeFrac).toInt())
                    canvas.drawOval(-16f * flameScale, -10f * flameScale, 15f * flameScale, 10f * flameScale, projGlowPaint)
                    projGlowPaint.color = VectorSprites.withAlpha(0xFFFFAE00.toInt(), (215 * lifeFrac).toInt())
                    canvas.drawOval(-10f * flameScale, -6.5f * flameScale, 11f * flameScale, 6.5f * flameScale, projGlowPaint)
                    projGlowPaint.color = VectorSprites.withAlpha(Color.WHITE, (220 * lifeFrac).toInt())
                    canvas.drawCircle(2f * flameScale, 0f, 4.2f * flameScale, projGlowPaint)
                    canvas.restore()
                }
                ProjectileKind.BOSS_SPLIT_ORB -> {
                    val violet = 0xFFC75BFF.toInt()
                    val deg = (atan2(p.vy, p.vx) * 180f / PI.toFloat())
                    canvas.save()
                    canvas.translate(px, py)
                    canvas.rotate(deg)
                    projPath.reset()
                    projPath.moveTo(19f * s, 0f)
                    projPath.lineTo(-4f * s, -9.5f * s)
                    projPath.lineTo(-17f * s, 0f)
                    projPath.lineTo(-4f * s, 9.5f * s)
                    projPath.close()
                    projGlowPaint.color = VectorSprites.withAlpha(violet, 145)
                    canvas.drawCircle(0f, 0f, 14f * s, projGlowPaint)
                    projGlowPaint.color = violet
                    canvas.drawPath(projPath, projGlowPaint)
                    boltPaint.color = 0xFF00F0FF.toInt()
                    boltPaint.strokeWidth = 2f * s
                    canvas.drawPath(projPath, boltPaint)
                    boltPaint.color = Color.WHITE
                    boltPaint.strokeWidth = 2.2f * s
                    canvas.drawLine(-11f * s, 0f, 14f * s, 0f, boltPaint)
                    canvas.restore()
                }
                ProjectileKind.BOSS_SHARD -> {
                    val deg = (atan2(p.vy, p.vx) * 180f / PI.toFloat())
                    canvas.save()
                    canvas.translate(px, py)
                    canvas.rotate(deg)
                    projPath.reset()
                    projPath.moveTo(13f * s, 0f)
                    projPath.lineTo(-7f * s, -4.5f * s)
                    projPath.lineTo(-11f * s, 0f)
                    projPath.lineTo(-7f * s, 4.5f * s)
                    projPath.close()
                    projGlowPaint.color = 0xFF00F0FF.toInt()
                    canvas.drawPath(projPath, projGlowPaint)
                    boltPaint.color = Color.WHITE
                    boltPaint.strokeWidth = 1.6f * s
                    canvas.drawLine(-6f * s, 0f, 10f * s, 0f, boltPaint)
                    canvas.restore()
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

    private fun blendColors(c1: Int, c2: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        val r = (Color.red(c1) + (Color.red(c2) - Color.red(c1)) * f).toInt().coerceIn(0, 255)
        val g = (Color.green(c1) + (Color.green(c2) - Color.green(c1)) * f).toInt().coerceIn(0, 255)
        val b = (Color.blue(c1) + (Color.blue(c2) - Color.blue(c1)) * f).toInt().coerceIn(0, 255)
        return Color.argb(255, r, g, b)
    }

    private class CachedBunker(
        var bitmap: Bitmap? = null,
        var version: Int = -1,
        var widthPx: Int = 0,
        var heightPx: Int = 0,
        var color: Int = 0,
        var classic: Boolean = false
    )

    private data class Star(
        val xNorm: Float,
        val yNorm: Float,
        val layer: Int
    )
}

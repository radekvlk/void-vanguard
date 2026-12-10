package cz.radekvlk.voidvanguard.render

import android.graphics.Bitmap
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
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

class VectorSprites {
    private val path = Path()
    private val rect = RectF()
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG)

    private data class VoxelSpriteKey(
        val matrixId: Int,
        val cellHalfPx: Int,
        val color: Int,
        val glowAlpha: Int,
        val eyeFlash: Boolean,
        val crystal: Boolean
    )

    private val spriteCache = object : LinkedHashMap<VoxelSpriteKey, Bitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<VoxelSpriteKey, Bitmap>?): Boolean {
            return size > MAX_SPRITE_CACHE_ENTRIES
        }
    }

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
            val voxelColor = when {
                enemy.hitFlashTimer > 0f -> Color.WHITE
                enemy.stunnedTimer > 0f -> 0xFF64B5F6.toInt()
                enemy.type == EnemyType.CLASSIC_SQUID || enemy.type == EnemyType.AEGIS -> 0xFF66F7FF.toInt()
                enemy.type == EnemyType.CLASSIC_CRAB || enemy.type == EnemyType.STRIKER -> 0xFFF2F8FF.toInt()
                enemy.type == EnemyType.CLASSIC_OCTOPUS || enemy.type == EnemyType.SCOUT -> 0xFF38FF9C.toInt()
                enemy.type == EnemyType.SPLITTER -> theme.dangerNeonArgb.toInt()
                enemy.type == EnemyType.WEAVER -> theme.secondaryNeonArgb.toInt()
                else -> 0xFF38FF9C.toInt()
            }
            val cell = (enemy.type.radius * 0.215f) * scale
            drawMicroVoxelMatrix(
                canvas = canvas,
                matrix = matrix,
                cx = cx,
                cy = cy,
                cellPx = cell,
                color = voxelColor,
                glowAlpha = 52,
                eyeFlash = enemy.fireTelegraphTimer > 0f
            )
            if (enemy.frontShieldHp > 0) {
                val shieldColor = 0xFF38FF9C.toInt()
                val r = enemy.type.radius * scale
                rect.set(cx - r * 1.18f, cy - r * 0.2f, cx + r * 1.18f, cy + r * 1.25f)
                glowPaint.color = withAlpha(shieldColor, 100)
                glowPaint.strokeWidth = 5f * scale
                canvas.drawArc(rect, 20f, 140f, false, glowPaint)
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
        alpha: Int = 255,
        muzzleFlash: Float = 0f
    ) {
        val cellHalfPx = (scale * 40f).roundToInt().coerceAtLeast(4)
        val qScale = cellHalfPx / 40f
        val key = VoxelSpriteKey(
            matrixId = CANNON_SPRITE_ID,
            cellHalfPx = cellHalfPx,
            color = color,
            glowAlpha = 0,
            eyeFlash = false,
            crystal = false
        )
        var bmp = spriteCache[key]
        if (bmp == null || bmp.isRecycled) {
            val bmpW = ceil(66f * qScale).toInt().coerceAtLeast(2)
            val bmpH = ceil(58f * qScale).toInt().coerceAtLeast(2)
            bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val offCanvas = Canvas(bmp)
            renderClassicCannonRaw(
                canvas = offCanvas,
                cx = bmpW * 0.5f,
                cy = bmpH * 0.5f,
                scale = qScale,
                color = color
            )
            spriteCache[key] = bmp
        }
        bitmapPaint.alpha = alpha.coerceIn(0, 255)
        canvas.drawBitmap(bmp, cx - bmp.width * 0.5f, cy - bmp.height * 0.5f, bitmapPaint)
        bitmapPaint.alpha = 255

        // Muzzle flash burst at tip when firing
        if (muzzleFlash > 0f) {
            val topY = cy - 19f * scale
            val intensity = (muzzleFlash / 0.095f).coerceIn(0f, 1f)
            val flashR = (9f + 7f * intensity) * scale
            fillPaint.color = withAlpha(color, (150 * intensity).toInt())
            canvas.drawCircle(cx, topY - 2f * scale, flashR, fillPaint)
            fillPaint.color = withAlpha(Color.WHITE, (240 * intensity).toInt())
            canvas.drawCircle(cx, topY - 2f * scale, flashR * 0.48f, fillPaint)
        }
    }

    private fun renderClassicCannonRaw(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        scale: Float,
        color: Int
    ) {
        val hullColor = withAlpha(color, 255)
        val whiteCore = withAlpha(Color.WHITE, 235)
        val baseW = 24f * scale
        val topY = cy - 19f * scale
        val botY = cy + 16f * scale

        // Subtle reflection pool underneath cannon
        fillPaint.color = withAlpha(color, 56)
        canvas.drawOval(cx - baseW * 1.25f, botY - 2f * scale, cx + baseW * 1.25f, botY + 9f * scale, fillPaint)

        // Stepped armored 1978 silhouette (outer hull)
        path.reset()
        path.moveTo(cx, topY)
        path.lineTo(cx + 3.8f * scale, cy - 8f * scale)
        path.lineTo(cx + 12f * scale, cy - 6f * scale)
        path.lineTo(cx + 15f * scale, cy + 2f * scale)
        path.lineTo(cx + baseW, cy + 4f * scale)
        path.lineTo(cx + baseW, botY)
        path.lineTo(cx - baseW, botY)
        path.lineTo(cx - baseW, cy + 4f * scale)
        path.lineTo(cx - 15f * scale, cy + 2f * scale)
        path.lineTo(cx - 12f * scale, cy - 6f * scale)
        path.lineTo(cx - 3.8f * scale, cy - 8f * scale)
        path.close()

        fillPaint.color = withAlpha(color, 71)
        canvas.drawPath(path, fillPaint)
        glowPaint.color = withAlpha(color, 115)
        glowPaint.strokeWidth = 8.5f * scale
        canvas.drawPath(path, glowPaint)
        strokePaint.color = blendTowardWhite(hullColor, 0.35f)
        strokePaint.strokeWidth = 2.4f * scale
        canvas.drawPath(path, strokePaint)

        // Illuminated inner armor core & canopy
        path.reset()
        path.moveTo(cx, cy - 11f * scale)
        path.lineTo(cx + 8.5f * scale, cy + 2f * scale)
        path.lineTo(cx + 14f * scale, cy + 12f * scale)
        path.lineTo(cx - 14f * scale, cy + 12f * scale)
        path.lineTo(cx - 8.5f * scale, cy + 2f * scale)
        path.close()
        fillPaint.color = withAlpha(color, 148)
        canvas.drawPath(path, fillPaint)

        fillPaint.color = whiteCore
        canvas.drawRoundRect(
            cx - 2.2f * scale,
            cy - 4f * scale,
            cx + 2.2f * scale,
            cy + 9f * scale,
            1.5f * scale,
            1.5f * scale,
            fillPaint
        )
    }

    fun drawClassicMiniCannonIcon(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        scale: Float,
        color: Int
    ) {
        drawClassicCannon(
            canvas = canvas,
            cx = cx,
            cy = cy + 1.5f * scale,
            scale = 0.40f * scale,
            color = color,
            alpha = 240,
            muzzleFlash = 0f
        )
    }

    fun drawClassicUfo(
        canvas: Canvas,
        ufo: Ufo,
        cx: Float,
        cy: Float,
        scale: Float,
        time: Float = 0f
    ) {
        val hit = ufo.hitFlash > 0f
        drawVoxelUfo(
            canvas = canvas,
            cx = cx,
            cy = cy,
            cellPx = 4.15f * scale,
            hullColor = if (hit) Color.WHITE else 0xFFFF2A45.toInt(),
            windowColor = 0xFFFFE066.toInt(),
            time = time,
            vx = ufo.vx,
            showTrail = true,
            hp = ufo.hp,
            maxHp = ufo.maxHp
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
        val progress = (1f - (explosion.life / explosion.maxLife)).coerceIn(0f, 1f)
        val alpha = ((1f - progress).coerceIn(0.18f, 1f) * 255f).toInt()
        val color = explosion.colorArgb.toInt()

        if (explosion.isPlayer) {
            val matrix = if (((time * 18f).toInt() % 2) == 0) CLASSIC_PLAYER_EXPLOSION_0 else CLASSIC_PLAYER_EXPLOSION_1
            drawMicroVoxelMatrix(
                canvas = canvas,
                matrix = matrix,
                cx = cx,
                cy = cy,
                cellPx = 3.8f * scale,
                color = color,
                glowAlpha = 55,
                drawAlpha = alpha
            )
            return
        }

        // Radial core flash (fades quickly)
        val flashAlpha = ((1f - progress * 1.4f).coerceIn(0f, 1f) * 220f).toInt()
        if (flashAlpha > 0) {
            fillPaint.color = withAlpha(color, flashAlpha / 2)
            canvas.drawCircle(cx, cy, (14f + 12f * progress) * scale, fillPaint)
            fillPaint.color = withAlpha(Color.WHITE, flashAlpha)
            canvas.drawCircle(cx, cy, (6f + 4f * progress) * scale, fillPaint)
        }

        // Hybrid 1978 starburst rays expanding gently outward
        val rayScale = (1f + progress * 0.45f) * scale
        val baseCell = (if (explosion.isUfo) 4.0f else 3.2f) * rayScale
        drawClassicPixelMatrix(
            canvas = canvas,
            matrix = CLASSIC_EXPLOSION,
            cx = cx,
            cy = cy,
            cellPx = baseCell,
            color = withAlpha(blendTowardWhite(color, 0.35f), alpha),
            glowAlpha = (60 * (1f - progress)).toInt()
        )
    }

    fun drawClassicScoreTableSprite(
        canvas: Canvas,
        kind: Int,
        cx: Float,
        cy: Float,
        cellPx: Float,
        color: Int,
        frame: Int = 0
    ) {
        val f = frame % 2
        if (kind == 0) {
            drawVoxelUfo(
                canvas = canvas,
                cx = cx,
                cy = cy,
                cellPx = cellPx * 0.72f,
                hullColor = color,
                windowColor = 0xFFFFE066.toInt(),
                time = f * 0.8f,
                vx = 1f,
                showTrail = false
            )
            return
        }
        val matrix = when (kind) {
            1 -> if (f == 0) SQUID_0 else SQUID_1
            2 -> if (f == 0) CRAB_0 else CRAB_1
            else -> if (f == 0) OCTOPUS_0 else OCTOPUS_1
        }
        drawMicroVoxelMatrix(
            canvas = canvas,
            matrix = matrix,
            cx = cx,
            cy = cy,
            cellPx = cellPx,
            color = color,
            glowAlpha = 48
        )
    }

    fun drawAmbientSilhouette(
        canvas: Canvas,
        kind: Int,
        cx: Float,
        cy: Float,
        cellPx: Float,
        color: Int,
        frame: Int
    ) {
        val f = frame % 2
        val matrix = when (kind % 3) {
            0 -> if (f == 0) SQUID_0 else SQUID_1
            1 -> if (f == 0) CRAB_0 else CRAB_1
            else -> if (f == 0) OCTOPUS_0 else OCTOPUS_1
        }
        drawClassicPixelMatrix(
            canvas = canvas,
            matrix = matrix,
            cx = cx,
            cy = cy,
            cellPx = cellPx,
            color = color,
            glowAlpha = 0
        )
    }

    private fun drawMicroVoxelMatrix(
        canvas: Canvas,
        matrix: Array<String>,
        cx: Float,
        cy: Float,
        cellPx: Float,
        color: Int,
        glowAlpha: Int,
        eyeFlash: Boolean = false,
        drawAlpha: Int = 255
    ) {
        val cellHalfPx = (cellPx * 2f).roundToInt().coerceAtLeast(2)
        val qCell = cellHalfPx * 0.5f
        val key = VoxelSpriteKey(
            matrixId = System.identityHashCode(matrix),
            cellHalfPx = cellHalfPx,
            color = color,
            glowAlpha = glowAlpha,
            eyeFlash = eyeFlash,
            crystal = false
        )
        var bmp = spriteCache[key]
        if (bmp == null || bmp.isRecycled) {
            val rows = matrix.size
            val cols = matrix[0].length
            val margin = ceil(qCell * 0.45f).coerceAtLeast(1f)
            val bmpW = ceil(cols * qCell + margin * 2f).toInt().coerceAtLeast(1)
            val bmpH = ceil(rows * qCell + margin * 2f).toInt().coerceAtLeast(1)
            bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val offCanvas = Canvas(bmp)
            renderMicroVoxelMatrixRaw(
                canvas = offCanvas,
                matrix = matrix,
                startX = margin,
                startY = margin,
                cellPx = qCell,
                color = color,
                glowAlpha = glowAlpha,
                eyeFlash = eyeFlash
            )
            spriteCache[key] = bmp
        }
        bitmapPaint.alpha = drawAlpha.coerceIn(0, 255)
        canvas.drawBitmap(bmp, cx - bmp.width * 0.5f, cy - bmp.height * 0.5f, bitmapPaint)
        bitmapPaint.alpha = 255
    }

    private fun renderMicroVoxelMatrixRaw(
        canvas: Canvas,
        matrix: Array<String>,
        startX: Float,
        startY: Float,
        cellPx: Float,
        color: Int,
        glowAlpha: Int,
        eyeFlash: Boolean
    ) {
        val rows = matrix.size
        val cols = matrix[0].length
        val bloomColor = withAlpha(color, glowAlpha)
        val highlightColor = withAlpha(blendTowardWhite(color, 0.50f), Color.alpha(color))
        val shadeColor = withAlpha(scaleColor(color, 0.65f), Color.alpha(color))
        val pad = cellPx * 0.06f
        val corner = cellPx * 0.16f

        for (r in 0 until rows) {
            val rowStr = matrix[r]
            for (c in 0 until cols) {
                val ch = rowStr[c]
                if (ch == '.') continue
                val x0 = startX + c * cellPx
                val y0 = startY + r * cellPx

                if (glowAlpha > 0) {
                    fillPaint.color = bloomColor
                    rect.set(x0 - cellPx * 0.18f, y0 - cellPx * 0.18f, x0 + cellPx * 1.18f, y0 + cellPx * 1.18f)
                    canvas.drawRoundRect(rect, corner * 1.4f, corner * 1.4f, fillPaint)
                }

                // Bottom-right micro-bevel shadow
                fillPaint.color = shadeColor
                rect.set(x0 + pad, y0 + pad, x0 + cellPx - pad, y0 + cellPx - pad)
                canvas.drawRoundRect(rect, corner, corner, fillPaint)

                // Main illuminated voxel face
                fillPaint.color = if (ch == 'E' && eyeFlash) Color.WHITE else color
                rect.set(x0 + pad, y0 + pad, x0 + cellPx - pad * 1.8f, y0 + cellPx - pad * 1.8f)
                canvas.drawRoundRect(rect, corner, corner, fillPaint)

                // Top-left specular rim highlight
                fillPaint.color = highlightColor
                canvas.drawRect(
                    x0 + pad * 1.5f,
                    y0 + pad * 1.5f,
                    x0 + cellPx - pad * 2.4f,
                    y0 + pad * 1.5f + cellPx * 0.18f,
                    fillPaint
                )

                // Subtle recessed dark eye accent on 'E' cells when not flashing
                if (ch == 'E' && !eyeFlash) {
                    fillPaint.color = withAlpha(0xFF040A0E.toInt(), (Color.alpha(color) * 0.68f).toInt())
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

    private fun blendTowardWhite(argb: Int, amount: Float): Int {
        val t = amount.coerceIn(0f, 1f)
        val r = (Color.red(argb) + (255 - Color.red(argb)) * t).toInt().coerceIn(0, 255)
        val g = (Color.green(argb) + (255 - Color.green(argb)) * t).toInt().coerceIn(0, 255)
        val b = (Color.blue(argb) + (255 - Color.blue(argb)) * t).toInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(argb), r, g, b)
    }

    private fun scaleColor(argb: Int, factor: Float): Int {
        val r = (Color.red(argb) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(argb) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(argb) * factor).toInt().coerceIn(0, 255)
        return Color.argb(Color.alpha(argb), r, g, b)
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
        val cellHalfPx = (cellPx * 2f).roundToInt().coerceAtLeast(2)
        val qCell = cellHalfPx * 0.5f
        val key = VoxelSpriteKey(
            matrixId = System.identityHashCode(matrix),
            cellHalfPx = cellHalfPx,
            color = color,
            glowAlpha = 72,
            eyeFlash = eyeFlash,
            crystal = true
        )
        var bmp = spriteCache[key]
        if (bmp == null || bmp.isRecycled) {
            val rows = matrix.size
            val cols = matrix[0].length
            val margin = ceil(qCell * 0.45f).coerceAtLeast(1f)
            val bmpW = ceil(cols * qCell + margin * 2f).toInt().coerceAtLeast(1)
            val bmpH = ceil(rows * qCell + margin * 2f).toInt().coerceAtLeast(1)
            bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
            val offCanvas = Canvas(bmp)
            renderPixelCrystalMatrixRaw(
                canvas = offCanvas,
                matrix = matrix,
                startX = margin,
                startY = margin,
                cellPx = qCell,
                color = color,
                eyeFlash = eyeFlash
            )
            spriteCache[key] = bmp
        }
        canvas.drawBitmap(bmp, cx - bmp.width * 0.5f, cy - bmp.height * 0.5f, bitmapPaint)
    }

    private fun renderPixelCrystalMatrixRaw(
        canvas: Canvas,
        matrix: Array<String>,
        startX: Float,
        startY: Float,
        cellPx: Float,
        color: Int,
        eyeFlash: Boolean
    ) {
        val rows = matrix.size
        val cols = matrix[0].length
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
        val hit = ufo.hitFlash > 0f
        drawVoxelUfo(
            canvas = canvas,
            cx = cx,
            cy = cy,
            cellPx = 4.35f * scale,
            hullColor = if (hit) Color.WHITE else 0xFFFF2A45.toInt(),
            windowColor = 0xFFFFE066.toInt(),
            time = time,
            vx = ufo.vx,
            showTrail = true,
            hp = ufo.hp,
            maxHp = ufo.maxHp
        )
    }

    private fun drawVoxelUfo(
        canvas: Canvas,
        cx: Float,
        cy: Float,
        cellPx: Float,
        hullColor: Int,
        windowColor: Int,
        time: Float,
        vx: Float,
        showTrail: Boolean,
        hp: Int = 1,
        maxHp: Int = 1
    ) {
        val rows = CLASSIC_UFO.size
        val cols = CLASSIC_UFO[0].length
        val totalW = cols * cellPx
        val totalH = rows * cellPx
        val startX = cx - totalW * 0.5f
        val startY = cy - totalH * 0.5f

        if (showTrail) {
            val trailDir = if (vx >= 0f) -1f else 1f
            val trailBaseX = cx + trailDir * (totalW * 0.54f)
            for (i in 1..4) {
                val fleckSize = cellPx * (0.95f - i * 0.14f)
                val alpha = (115 - i * 22).coerceAtLeast(18)
                val tx = trailBaseX + trailDir * i * cellPx * 2.15f
                val ty = cy + ((i % 2) * 2 - 1) * cellPx * 0.65f
                fillPaint.color = withAlpha(hullColor, alpha)
                rect.set(tx - fleckSize * 0.5f, ty - fleckSize * 0.5f, tx + fleckSize * 0.5f, ty + fleckSize * 0.5f)
                canvas.drawRoundRect(rect, cellPx * 0.16f, cellPx * 0.16f, fillPaint)
            }
        }

        // Cached static UFO hull (1 drawBitmap), followed by only the 4 animated golden windows
        drawMicroVoxelMatrix(
            canvas = canvas,
            matrix = CLASSIC_UFO_HULL,
            cx = cx,
            cy = cy,
            cellPx = cellPx,
            color = hullColor,
            glowAlpha = 58
        )

        val pad = cellPx * 0.06f
        val corner = cellPx * 0.16f
        val winRow = 3
        val rowStr = CLASSIC_UFO[winRow]
        val y0 = startY + winRow * cellPx
        for (c in 0 until cols) {
            if (rowStr[c] != 'W') continue
            val x0 = startX + c * cellPx
            val pulse = 0.45f + 0.55f * sin(time * 12f + c * 0.9f)
            val winColor = blendTowardWhite(windowColor, pulse * 0.65f)
            fillPaint.color = withAlpha(windowColor, (90 + 90 * pulse).toInt().coerceIn(0, 255))
            rect.set(x0 - cellPx * 0.25f, y0 - cellPx * 0.25f, x0 + cellPx * 1.25f, y0 + cellPx * 1.25f)
            canvas.drawRoundRect(rect, corner * 1.5f, corner * 1.5f, fillPaint)

            fillPaint.color = winColor
            rect.set(x0 + pad, y0 + pad, x0 + cellPx - pad, y0 + cellPx - pad)
            canvas.drawRoundRect(rect, corner, corner, fillPaint)
        }

        // Compact pixel HP pips underneath multi-HP UFOs in Campaign / Endless
        if (maxHp > 1 && hp > 0) {
            val pipW = cellPx * 1.4f
            val pipH = cellPx * 0.6f
            val gap = cellPx * 0.55f
            val totalPipsW = maxHp * pipW + (maxHp - 1) * gap
            val pipStartX = cx - totalPipsW * 0.5f
            val pipY = startY + totalH + cellPx * 0.9f
            for (i in 0 until maxHp) {
                val px = pipStartX + i * (pipW + gap)
                fillPaint.color = if (i < hp) windowColor else withAlpha(hullColor, 70)
                rect.set(px, pipY, px + pipW, pipY + pipH)
                canvas.drawRoundRect(rect, corner * 0.6f, corner * 0.6f, fillPaint)
            }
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
        val enraged = boss.phase >= 2
        val overdrive = boss.phase >= 3

        // Phase 3 Critical Overdrive outer energy aura
        if (overdrive && !stunned) {
            val auraRx = (boss.width * 0.56f + 10f * sin(time * 16f)) * scale
            val auraRy = (boss.height * 0.62f + 6f * cos(time * 14f)) * scale
            val auraColor = if (flash) Color.WHITE else 0xFFFFB02EL.toInt()
            rect.set(cx - auraRx, cy - auraRy, cx + auraRx, cy + auraRy)
            glowPaint.color = withAlpha(auraColor, 95)
            glowPaint.strokeWidth = 10f * scale
            canvas.drawOval(rect, glowPaint)
            strokePaint.color = withAlpha(0xFFFF3B5C.toInt(), 170)
            strokePaint.strokeWidth = 1.8f * scale
            canvas.drawArc(rect, (time * 140f) % 360f, 120f, false, strokePaint)
            canvas.drawArc(rect, (time * 140f + 180f) % 360f, 120f, false, strokePaint)
        }

        when (boss.archetype) {
            BossArchetype.CYBER_KRAKEN -> drawCyberKrakenBoss(canvas, boss, cx, cy, scale, time, flash, stunned, enraged)
            BossArchetype.IRON_SCORPION -> drawIronScorpionBoss(canvas, boss, cx, cy, scale, time, flash, stunned, enraged)
            BossArchetype.HYDRA_CARRIER -> drawHydraCarrierBoss(canvas, boss, cx, cy, scale, time, flash, stunned, enraged)
            BossArchetype.QUANTUM_PHANTOM -> drawQuantumPhantomBoss(canvas, boss, cx, cy, scale, time, flash, stunned, enraged)
            BossArchetype.OMEGA_INVADER -> drawOmegaInvaderBoss(canvas, boss, cx, cy, scale, time, flash, stunned, enraged)
        }

        // Attack telegraph charge ring at boss core before signature specials
        if (boss.attackTelegraphTimer > 0f) {
            val charge = (boss.attackTelegraphTimer / 0.45f).coerceIn(0f, 1f)
            val chargeR = (18f + 18f * (1f - charge)) * scale
            val chargeColor = if (boss.phase >= 3) 0xFFFFE066.toInt() else 0xFFFF3B5C.toInt()
            fillPaint.color = withAlpha(chargeColor, (110 * charge).toInt())
            canvas.drawCircle(cx, cy + boss.height * 0.28f * scale, chargeR, fillPaint)
            strokePaint.color = withAlpha(Color.WHITE, (220 * charge).toInt())
            strokePaint.strokeWidth = 2.2f * scale
            canvas.drawCircle(cx, cy + boss.height * 0.28f * scale, chargeR * 0.72f, strokePaint)
        }

        // Protective segmented core shield barrier while turrets are alive
        if (boss.hasActiveTurretShield) {
            val shieldRx = boss.width * 0.36f * scale
            val shieldRy = boss.height * 0.65f * scale
            val hitBoost = if (boss.shieldPulseTimer > 0f) (boss.shieldPulseTimer / 0.28f).coerceIn(0f, 1f) else 0f
            val shieldAlpha = (115 + 65 * ((sin(time * 9f) + 1f) * 0.5f) + 75 * hitBoost).toInt().coerceIn(0, 255)
            val shieldColor = if (hitBoost > 0.25f) blendTowardWhite(0xFF00F0FF.toInt(), hitBoost * 0.65f) else 0xFF00F0FF.toInt()
            rect.set(cx - shieldRx, cy - shieldRy, cx + shieldRx, cy + shieldRy)
            glowPaint.color = withAlpha(shieldColor, (shieldAlpha * 0.52f).toInt())
            glowPaint.strokeWidth = (7f + 4f * hitBoost) * scale
            canvas.drawArc(rect, 15f, 150f, false, glowPaint)
            strokePaint.color = withAlpha(shieldColor, shieldAlpha)
            strokePaint.strokeWidth = (2.6f + 1.2f * hitBoost) * scale
            for (seg in 0..2) {
                val startA = 16f + seg * 52f
                canvas.drawArc(rect, startA, 42f, false, strokePaint)
            }
        }

        // Draw destructible turrets & charred sockets consistently on top of every boss hull
        for (t in boss.turrets) {
            val tx = cx + t.offsetX * scale
            val ty = cy + t.offsetY * scale
            if (!t.isAlive) {
                fillPaint.color = withAlpha(0xFF141820.toInt(), 210)
                canvas.drawCircle(tx, ty, 11f * scale, fillPaint)
                strokePaint.color = withAlpha(0xFFFF4D2E.toInt(), (75 + 45 * sin(time * 8f + t.id)).toInt().coerceIn(20, 140))
                strokePaint.strokeWidth = 1.6f * scale
                canvas.drawCircle(tx, ty, 11f * scale, strokePaint)
                continue
            }

            val tColor = when {
                t.hitFlash > 0f -> Color.WHITE
                boss.phase >= 3 -> 0xFFFFB02E.toInt()
                enraged -> 0xFFFF3B5C.toInt()
                else -> 0xFFFFE066.toInt()
            }
            val r = 15.5f * scale

            // Armored gun pod base + downward barrel
            fillPaint.color = withAlpha(tColor, 85)
            canvas.drawCircle(tx, ty, r, fillPaint)
            glowPaint.color = withAlpha(tColor, 115)
            glowPaint.strokeWidth = 5.5f * scale
            canvas.drawCircle(tx, ty, r, glowPaint)

            // Downward turret muzzle barrel
            fillPaint.color = withAlpha(tColor, 200)
            rect.set(tx - 3.2f * scale, ty + r * 0.55f, tx + 3.2f * scale, ty + r * 1.22f)
            canvas.drawRoundRect(rect, 1.5f * scale, 1.5f * scale, fillPaint)

            // Circular HP progress arc
            val hpFrac = if (t.maxHp > 0) (t.hp.toFloat() / t.maxHp).coerceIn(0f, 1f) else 0f
            strokePaint.color = withAlpha(tColor, 60)
            strokePaint.strokeWidth = 2.2f * scale
            canvas.drawCircle(tx, ty, r, strokePaint)

            rect.set(tx - r, ty - r, tx + r, ty + r)
            strokePaint.color = tColor
            strokePaint.strokeWidth = 2.6f * scale
            canvas.drawArc(rect, -90f, 360f * hpFrac, false, strokePaint)

            fillPaint.color = Color.WHITE
            canvas.drawCircle(tx, ty, 4.4f * scale, fillPaint)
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
        val accent = if (boss.phase >= 3) 0xFFFFE066.toInt() else 0xFF00F0FF.toInt()
        val hw = boss.width * 0.48f * scale
        val hh = boss.height * 0.48f * scale

        // 6 animated waving neon tentacles with glowing plasma nodes
        for (i in -3..2) {
            val baseX = cx + (i + 0.5f) * (hw * 0.30f)
            val wave = sin(time * 5.2f + i * 1.1f) * 15f * scale
            val tipX = baseX - wave * 0.6f
            val tipY = cy + hh * 1.65f
            path.reset()
            path.moveTo(baseX, cy + hh * 0.35f)
            path.quadTo(baseX + wave, cy + hh * 1.1f, tipX, tipY)
            glowPaint.color = withAlpha(accent, 95)
            glowPaint.strokeWidth = 8f * scale
            canvas.drawPath(path, glowPaint)
            strokePaint.color = accent
            strokePaint.strokeWidth = 3f * scale
            canvas.drawPath(path, strokePaint)

            fillPaint.color = Color.WHITE
            canvas.drawCircle(tipX, tipY, 3.2f * scale, fillPaint)
        }

        // Giant armored domed Kraken head
        path.reset()
        path.moveTo(cx, cy - hh * 1.12f)
        path.cubicTo(cx + hw * 0.96f, cy - hh * 0.96f, cx + hw, cy + hh * 0.22f, cx + hw * 0.72f, cy + hh * 0.66f)
        path.lineTo(cx - hw * 0.72f, cy + hh * 0.66f)
        path.cubicTo(cx - hw, cy + hh * 0.22f, cx - hw * 0.96f, cy - hh * 0.96f, cx, cy - hh * 1.12f)
        path.close()
        drawNeonHull(canvas, path, main, scale)

        // Inner armored ridge plates
        strokePaint.color = withAlpha(accent, 155)
        strokePaint.strokeWidth = 1.8f * scale
        canvas.drawLine(cx - hw * 0.56f, cy - hh * 0.32f, cx + hw * 0.56f, cy - hh * 0.32f, strokePaint)

        // Space Invaders Squid micro-voxel crest in center
        drawMicroVoxelMatrix(
            canvas = canvas,
            matrix = BOSS_CREST_KRAKEN,
            cx = cx,
            cy = cy - 4f * scale,
            cellPx = 5.4f * scale,
            color = if (flash) Color.WHITE else accent,
            glowAlpha = 50,
            eyeFlash = boss.attackTelegraphTimer > 0f
        )

        // Lower plasma jaw core
        val jawPulse = 0.75f + 0.25f * sin(time * 9f)
        fillPaint.color = withAlpha(accent, (180 * jawPulse).toInt())
        canvas.drawCircle(cx, cy + hh * 0.48f, 9f * scale, fillPaint)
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
        val crimson = if (boss.phase >= 3) 0xFFFFE066.toInt() else 0xFFFF3B5C.toInt()
        val hw = boss.width * 0.5f * scale
        val hh = boss.height * 0.5f * scale

        // Armored hexagonal central carapace + inner plate
        path.reset()
        path.moveTo(cx - hw * 0.54f, cy - hh)
        path.lineTo(cx + hw * 0.54f, cy - hh)
        path.lineTo(cx + hw * 0.78f, cy)
        path.lineTo(cx + hw * 0.44f, cy + hh * 0.88f)
        path.lineTo(cx - hw * 0.44f, cy + hh * 0.88f)
        path.lineTo(cx - hw * 0.78f, cy)
        path.close()
        drawNeonHull(canvas, path, main, scale)

        // Overhead curved stinger tail & glowing emitter
        val stingerX = cx + sin(time * 3.5f) * 12f * scale
        val stingerY = cy - hh * 1.18f
        strokePaint.color = main
        strokePaint.strokeWidth = 3.2f * scale
        canvas.drawLine(cx, cy - hh * 0.75f, stingerX, stingerY, strokePaint)
        fillPaint.color = if (enraged || boss.attackTelegraphTimer > 0f) Color.WHITE else crimson
        canvas.drawCircle(stingerX, stingerY, 7f * scale, fillPaint)

        // Articulated dual-jointed pincer arms (clamp sharply during lunge)
        val lungeClamp = if (boss.lungeTimer > 0f) 18f * scale else 0f
        val pinch = sin(time * 4.5f) * 8f * scale - lungeClamp
        for (sign in listOf(-1f, 1f)) {
            path.reset()
            path.moveTo(cx + sign * hw * 0.55f, cy - hh * 0.35f)
            path.lineTo(cx + sign * hw * 1.06f, cy - hh * 0.1f)
            path.lineTo(cx + sign * hw * 1.08f, cy + hh * 0.95f)
            path.lineTo(cx + sign * (hw * 0.76f + pinch), cy + hh * 1.32f)
            path.lineTo(cx + sign * hw * 0.70f, cy + hh * 0.48f)
            glowPaint.color = withAlpha(crimson, 110)
            glowPaint.strokeWidth = 8.5f * scale
            canvas.drawPath(path, glowPaint)
            strokePaint.color = crimson
            strokePaint.strokeWidth = 3f * scale
            canvas.drawPath(path, strokePaint)
            fillPaint.color = Color.WHITE
            canvas.drawCircle(cx + sign * (hw * 0.76f + pinch), cy + hh * 1.32f, 4f * scale, fillPaint)
        }

        // Riveted Space Invaders Crab crest
        drawMicroVoxelMatrix(
            canvas = canvas,
            matrix = BOSS_CREST_SCORPION,
            cx = cx,
            cy = cy - 6f * scale,
            cellPx = 4.6f * scale,
            color = if (flash) Color.WHITE else crimson,
            glowAlpha = 45,
            eyeFlash = boss.attackTelegraphTimer > 0f
        )

        // Laser core lens
        fillPaint.color = if (enraged) Color.WHITE else crimson
        canvas.drawCircle(cx, cy + 16f * scale, 11f * scale, fillPaint)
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

        // Twin rear ion thruster flames
        val flameLen = (14f + 7f * sin(time * 22f)) * scale
        for (sign in listOf(-1f, 1f)) {
            fillPaint.color = withAlpha(0xFF00F0FF.toInt(), 150)
            canvas.drawOval(
                cx + sign * 34f * scale - 6f * scale,
                cy - hh * 0.85f - flameLen,
                cx + sign * 34f * scale + 6f * scale,
                cy - hh * 0.55f,
                fillPaint
            )
        }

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

        // Wing energy conduits
        strokePaint.color = withAlpha(gold, 150)
        strokePaint.strokeWidth = 2f * scale
        canvas.drawLine(cx - hw * 0.82f, cy + 4f * scale, cx - 28f * scale, cy - 8f * scale, strokePaint)
        canvas.drawLine(cx + hw * 0.82f, cy + 4f * scale, cx + 28f * scale, cy - 8f * scale, strokePaint)

        // Space Invaders voxel bridge crest
        drawMicroVoxelMatrix(
            canvas = canvas,
            matrix = BOSS_CREST_HYDRA,
            cx = cx,
            cy = cy - 12f * scale,
            cellPx = 4.2f * scale,
            color = if (flash) Color.WHITE else gold,
            glowAlpha = 45,
            eyeFlash = boss.attackTelegraphTimer > 0f
        )

        // Pulsing drone launch bays
        val pulse = 0.7f + 0.3f * sin(time * 7f)
        for (ox in listOf(-46f, 0f, 46f)) {
            fillPaint.color = withAlpha(gold, (150 * pulse).toInt())
            canvas.drawCircle(cx + ox * scale, cy + 12f * scale, 9.5f * scale, fillPaint)
            strokePaint.color = gold
            strokePaint.strokeWidth = 2f * scale
            canvas.drawCircle(cx + ox * scale, cy + 12f * scale, 9.5f * scale, strokePaint)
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
        val cyan = if (boss.phase >= 3) 0xFFFFE066.toInt() else 0xFF00F0FF.toInt()
        val hw = boss.width * 0.46f * scale
        val hh = boss.height * 0.52f * scale

        // Counter-rotating concentric glitch rings
        val rOuter = 48f * scale
        val rInner = 34f * scale
        val startA = (time * 95f) % 360f
        rect.set(cx - rOuter, cy - rOuter, cx + rOuter, cy + rOuter)
        strokePaint.color = cyan
        strokePaint.strokeWidth = 2.6f * scale
        canvas.drawArc(rect, startA, 110f, false, strokePaint)
        canvas.drawArc(rect, startA + 180f, 110f, false, strokePaint)

        rect.set(cx - rInner, cy - rInner, cx + rInner, cy + rInner)
        strokePaint.color = main
        strokePaint.strokeWidth = 2f * scale
        canvas.drawArc(rect, -startA * 1.4f, 95f, false, strokePaint)
        canvas.drawArc(rect, -startA * 1.4f + 180f, 95f, false, strokePaint)

        // Floating detached oscillating wing shards
        val drift = sin(time * 5.8f) * 8f * scale
        for (sign in listOf(-1f, 1f)) {
            path.reset()
            path.moveTo(cx + sign * (hw * 1.05f + drift), cy - 16f * scale)
            path.lineTo(cx + sign * (hw * 1.24f + drift), cy + 6f * scale)
            path.lineTo(cx + sign * (hw * 1.00f + drift), cy + 28f * scale)
            path.close()
            drawNeonHull(canvas, path, cyan, scale)
        }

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

        // Space Invaders Phantom voxel crest + singularity eye
        drawMicroVoxelMatrix(
            canvas = canvas,
            matrix = BOSS_CREST_PHANTOM,
            cx = cx,
            cy = cy - 4f * scale,
            cellPx = 4.5f * scale,
            color = if (flash) Color.WHITE else cyan,
            glowAlpha = 52,
            eyeFlash = boss.attackTelegraphTimer > 0f
        )

        fillPaint.color = Color.WHITE
        canvas.drawCircle(cx, cy + 4f * scale, 9f * scale, fillPaint)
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

        // Glowing shoulder armor pauldrons
        strokePaint.color = gold
        strokePaint.strokeWidth = 2.4f * scale
        canvas.drawLine(cx - hw * 0.86f, cy - hh * 0.15f, cx - hw * 0.42f, cy - hh * 0.38f, strokePaint)
        canvas.drawLine(cx + hw * 0.86f, cy - hh * 0.15f, cx + hw * 0.42f, cy - hh * 0.38f, strokePaint)

        // Iconic Space Invaders Sovereign Boss voxel visage
        drawMicroVoxelMatrix(
            canvas = canvas,
            matrix = BOSS_CREST_OMEGA,
            cx = cx,
            cy = cy - 4f * scale,
            cellPx = 5.4f * scale,
            color = if (flash) Color.WHITE else gold,
            glowAlpha = 55,
            eyeFlash = boss.attackTelegraphTimer > 0f
        )

        // Triple-ring sovereign core
        val pulse = 1f + 0.12f * sin(time * 10f)
        val rot = (time * 75f) % 360f
        strokePaint.color = gold
        strokePaint.strokeWidth = 2.8f * scale
        canvas.drawCircle(cx, cy + 4f * scale, 22f * scale * pulse, strokePaint)
        rect.set(cx - 34f * scale, cy + 4f * scale - 34f * scale, cx + 34f * scale, cy + 4f * scale + 34f * scale)
        strokePaint.color = cyan
        strokePaint.strokeWidth = 2.2f * scale
        canvas.drawArc(rect, rot, 105f, false, strokePaint)
        canvas.drawArc(rect, rot + 180f, 105f, false, strokePaint)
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
            val cellHalfPx = (r * 2f).roundToInt().coerceAtLeast(4)
            val qR = cellHalfPx * 0.5f
            val key = VoxelSpriteKey(
                matrixId = STAR_CORE_SPRITE_ID,
                cellHalfPx = cellHalfPx,
                color = color,
                glowAlpha = 0,
                eyeFlash = false,
                crystal = false
            )
            var bmp = spriteCache[key]
            if (bmp == null || bmp.isRecycled) {
                val pad = ceil(maxOf(3f * scale, qR * 0.15f)).coerceAtLeast(2f)
                val bmpW = ceil(qR * 1.6f + pad * 2f).toInt().coerceAtLeast(2)
                val bmpH = ceil(qR * 1.9f + pad * 2f).toInt().coerceAtLeast(2)
                bmp = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                val offCanvas = Canvas(bmp)
                val bx = bmpW * 0.5f
                val by = bmpH * 0.5f
                path.reset()
                path.moveTo(bx, by - qR * 0.9f)
                path.lineTo(bx + qR * 0.75f, by)
                path.lineTo(bx, by + qR * 0.9f)
                path.lineTo(bx - qR * 0.75f, by)
                path.close()
                fillPaint.color = withAlpha(color, 195)
                offCanvas.drawPath(path, fillPaint)
                strokePaint.color = Color.WHITE
                strokePaint.strokeWidth = 1.6f * (qR / pu.radius.coerceAtLeast(1f))
                offCanvas.drawPath(path, strokePaint)
                spriteCache[key] = bmp
            }
            canvas.drawBitmap(bmp, cx - bmp.width * 0.5f, cy - bmp.height * 0.5f, bitmapPaint)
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
        private const val MAX_SPRITE_CACHE_ENTRIES = 64
        private const val CANNON_SPRITE_ID = -1001
        private const val STAR_CORE_SPRITE_ID = -1002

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
            ".##W##W##W##W##.",
            "################",
            "..###..##..###..",
            "...#........#..."
        )
        private val CLASSIC_UFO_HULL = arrayOf(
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
        private val BOSS_CREST_KRAKEN = arrayOf(
            "...##...",
            "..####..",
            ".######.",
            "##E##E##",
            "########",
            "..#..#.."
        )
        private val BOSS_CREST_SCORPION = arrayOf(
            "..#.....#..",
            "...#...#...",
            "..#######..",
            ".##E###E##.",
            "###########"
        )
        private val BOSS_CREST_HYDRA = arrayOf(
            "....####....",
            ".##########.",
            "###E####E###",
            "..###..###.."
        )
        private val BOSS_CREST_PHANTOM = arrayOf(
            "...###...",
            ".#######.",
            "##E###E##",
            ".#######.",
            "...###..."
        )
        private val BOSS_CREST_OMEGA = arrayOf(
            "..#...#...#..",
            "..#########..",
            ".###########.",
            "##E#######E##",
            "#############",
            "..###...###.."
        )
    }
}

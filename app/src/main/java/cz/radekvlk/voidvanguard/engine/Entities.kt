package cz.radekvlk.voidvanguard.engine

import cz.radekvlk.voidvanguard.model.ShipChassis
import cz.radekvlk.voidvanguard.model.WeaponType
import kotlin.math.abs

data class Afterimage(
    var x: Float,
    var y: Float,
    var alpha: Float
)

data class PlayerShip(
    var x: Float = WorldCoords.WORLD_W * 0.5f,
    val y: Float = WorldCoords.PLAYER_Y,
    val radius: Float = 25f,
    var vx: Float = 0f,
    var lives: Int = 3,
    var maxLives: Int = 4,
    var chassis: ShipChassis = ShipChassis.VANGUARD,
    var weapon: WeaponType = WeaponType.TWIN_PLASMA,
    var weaponTimer: Float = 0f,
    val weaponMaxDuration: Float = 8.5f,
    var wingmanTimer: Float = 0f,
    var fireCooldown: Float = 0f,
    var dashCooldown: Float = 0f,
    var dashCooldownMax: Float = 2.6f,
    var dashActiveTimer: Float = 0f,
    var dashDirection: Float = 1f,
    var invulnTimer: Float = 0f,
    var empCharge: Float = 0.25f,
    var lastMoveSign: Float = 1f,
    var muzzleFlashTimer: Float = 0f,
    val afterimages: MutableList<Afterimage> = mutableListOf()
)

enum class EnemyType(
    val baseHp: Int,
    val radius: Float,
    val scoreValue: Int
) {
    SCOUT(1, 18f, 110),
    STRIKER(2, 20f, 160),
    AEGIS(2, 22f, 220),
    SPLITTER(2, 23f, 240),
    MINI_DRONE(1, 13f, 90),
    WEAVER(2, 20f, 250),
    CLASSIC_SQUID(1, 17f, 30),
    CLASSIC_CRAB(1, 18f, 20),
    CLASSIC_OCTOPUS(1, 19f, 10)
}

enum class EnemyState {
    FORMATION,
    DIVING,
    BLINK_TELEGRAPH
}

data class Enemy(
    val id: Int,
    val type: EnemyType,
    var x: Float,
    var y: Float,
    var homeX: Float,
    var homeY: Float,
    var hp: Int,
    val maxHp: Int,
    var frontShieldHp: Int = 0,
    var state: EnemyState = EnemyState.FORMATION,
    var diveTime: Float = 0f,
    var divePhase: Float = 0f,
    var blinkTimer: Float = 0f,
    var blinkTargetX: Float = x,
    var blinkTargetY: Float = y,
    var stunnedTimer: Float = 0f,
    var hitFlashTimer: Float = 0f,
    var fireTelegraphTimer: Float = 0f
)

data class BossTurret(
    val id: Int,
    var offsetX: Float,
    var offsetY: Float,
    var hp: Int,
    val maxHp: Int,
    var fireTimer: Float = 1.2f,
    var hitFlash: Float = 0f
) {
    val isAlive: Boolean get() = hp > 0
}

enum class BossLaserState {
    IDLE,
    TELEGRAPH,
    FIRING
}

enum class BossBeamMode {
    NONE,
    FLAME_CONE,
    DIAGONAL_X,
    TRI_OVERDRIVE
}

enum class BossArchetype {
    CYBER_KRAKEN,
    IRON_SCORPION,
    HYDRA_CARRIER,
    QUANTUM_PHANTOM,
    OMEGA_INVADER
}

data class Boss(
    val sector: Int,
    val name: String,
    val archetype: BossArchetype,
    var x: Float = WorldCoords.WORLD_W * 0.5f,
    var y: Float = 156f,
    var vx: Float = 115f,
    val width: Float = 260f,
    val height: Float = 90f,
    var coreHp: Int,
    val maxCoreHp: Int,
    val turrets: MutableList<BossTurret>,
    var phase: Int = 1,
    var laserState: BossLaserState = BossLaserState.IDLE,
    var laserTimer: Float = 3.2f,
    var laserX: Float = WorldCoords.WORLD_W * 0.5f,
    var laserTargetX: Float = WorldCoords.WORLD_W * 0.5f,
    var barrageTimer: Float = 1.4f,
    var specialTimer: Float = 4.0f,
    var blinkTelegraphTimer: Float = 0f,
    var blinkTargetX: Float = WorldCoords.WORLD_W * 0.5f,
    var shieldAbsorbCounter: Int = 0,
    var stunnedTimer: Float = 0f,
    var hitFlashTimer: Float = 0f,
    var combatTime: Float = 0f,
    var baseY: Float = 156f,
    var entranceProgress: Float = 1f,
    var lungeTimer: Float = 0f,
    var attackTelegraphTimer: Float = 0f,
    var spiralAngle: Float = 0f,
    var shieldPulseTimer: Float = 0f,
    var damageSparkTimer: Float = 0f,
    val beamMode: BossBeamMode = BossBeamMode.NONE,
    val weaponTag: String = "",
    val weaponTier: Int = 0,
    var beamSecondaryOffset: Float = 115f,
    var weaponCycleIndex: Int = 0,
    var carpetBombRemaining: Int = 0,
    var carpetBombTimer: Float = 0f,
    var carpetBombDir: Float = 1f,
    var flameEmitTimer: Float = 0f,
    var activeStanceLabel: String = ""
) {
    val hasActiveTurretShield: Boolean get() = turrets.any { it.isAlive }
    val totalHp: Int get() = coreHp + turrets.sumOf { it.hp.coerceAtLeast(0) }
    val totalMaxHp: Int get() = maxCoreHp + turrets.sumOf { it.maxHp }
    val hpFraction: Float get() = if (totalMaxHp > 0) totalHp.toFloat() / totalMaxHp else 0f
}

data class Ufo(
    var x: Float,
    var y: Float = WorldCoords.UFO_Y,
    var vx: Float,
    var hp: Int = 2,
    val radius: Float = 26f,
    var hitFlash: Float = 0f,
    val maxHp: Int = hp
)

enum class ProjectileKind {
    PLAYER_PLASMA,
    PLAYER_SPREAD,
    PLAYER_RAILGUN,
    PLAYER_MISSILE,
    PLAYER_CLASSIC_LASER,
    ENEMY_PLASMA,
    ENEMY_HEAVY,
    ENEMY_SQUIGGLY,
    ENEMY_PLUNGER,
    ENEMY_ROLLING,
    BOSS_ORB,
    BOSS_WAVE_BOLT,
    BOSS_MINE,
    BOSS_BOUNCE,
    BOSS_HOMING,
    BOSS_BOMB,
    BOSS_SPLIT_ORB,
    BOSS_MORTAR,
    BOSS_FLAME,
    BOSS_SHARD
}

data class Projectile(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    val fromPlayer: Boolean,
    val kind: ProjectileKind,
    val damage: Int = 1,
    val radius: Float = 5f,
    var pierceRemaining: Int = 1,
    var life: Float = 4f,
    val hitEnemyIds: MutableSet<Int> = mutableSetOf(),
    var age: Float = 0f,
    var waveAmp: Float = 0f,
    var waveFreq: Float = 0f,
    var wavePhase: Float = 0f,
    var bouncesRemaining: Int = 0,
    var homingTimer: Float = 0f,
    var splitTimer: Float = 0f,
    var targetX: Float = 0f,
    var targetY: Float = 0f,
    var blastRadius: Float = 0f
)

class Bunker(
    val centerX: Float,
    val centerY: Float,
    val cols: Int = 16,
    val rows: Int = 8,
    val cellSize: Float = 7.5f,
    val maxCellHp: Int = 2
) {
    val cells: IntArray = IntArray(cols * rows)
    val cellScorch: FloatArray = FloatArray(cols * rows)
    var renderVersion: Int = 0
        private set
    var hasActiveScorch: Boolean = false
        private set

    val width: Float get() = cols * cellSize
    val height: Float get() = rows * cellSize
    val left: Float get() = centerX - width * 0.5f
    val top: Float get() = centerY - height * 0.5f

    init {
        reset(maxCellHp)
    }

    fun reset(cellHp: Int = maxCellHp) {
        cellScorch.fill(0f)
        hasActiveScorch = false
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val topBevel = r == 0 && (c <= 1 || c >= cols - 2)
                val bottomArch = r >= rows - 2 && c in 5 until (cols - 5)
                val innerArch = r == rows - 3 && c in 6 until (cols - 6)
                cells[r * cols + c] = if (topBevel || bottomArch || innerArch) 0 else cellHp
            }
        }
        renderVersion += 1
    }

    fun cellAt(row: Int, col: Int): Int = cells[row * cols + col]

    fun scorchAt(row: Int, col: Int): Float = cellScorch[row * cols + col]

    fun updateScorch(dt: Float) {
        var anyActive = false
        for (i in cellScorch.indices) {
            val s = cellScorch[i]
            if (s > 0f) {
                val next = (s - dt * 1.35f).coerceAtLeast(0f)
                cellScorch[i] = next
                if (next > 0.01f) {
                    anyActive = true
                } else {
                    cellScorch[i] = 0f
                }
            }
        }
        if (hasActiveScorch && !anyActive) {
            hasActiveScorch = false
            renderVersion += 1
        } else {
            hasActiveScorch = anyActive
        }
    }

    fun hitTestAndErode(wx: Float, wy: Float, blastRadius: Float, damage: Int): Boolean {
        if (wx < left - blastRadius || wx > left + width + blastRadius) return false
        if (wy < top - blastRadius || wy > top + height + blastRadius) return false

        var hit = false
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val idx = r * cols + c
                if (cells[idx] <= 0) continue
                val cx = left + (c + 0.5f) * cellSize
                val cy = top + (r + 0.5f) * cellSize
                if (abs(wx - cx) <= cellSize * 0.65f + blastRadius * 0.55f &&
                    abs(wy - cy) <= cellSize * 0.65f + blastRadius * 0.55f
                ) {
                    hit = true
                    break
                }
            }
            if (hit) break
        }
        if (!hit) return false

        erodeAt(wx, wy, blastRadius, damage)
        return true
    }

    fun erodeAt(wx: Float, wy: Float, blastRadius: Float, damage: Int) {
        val rSq = blastRadius * blastRadius
        val rimR = blastRadius + cellSize * 1.6f
        val rimSq = rimR * rimR
        var damagedAny = false
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val idx = r * cols + c
                if (cells[idx] <= 0) continue
                val cx = left + (c + 0.5f) * cellSize
                val cy = top + (r + 0.5f) * cellSize
                val dx = cx - wx
                val dy = cy - wy
                if (dx * dx + dy * dy <= rSq) {
                    cells[idx] = (cells[idx] - damage).coerceAtLeast(0)
                    damagedAny = true
                }
            }
        }
        if (damagedAny) {
            hasActiveScorch = true
            renderVersion += 1
            for (r in 0 until rows) {
                for (c in 0 until cols) {
                    val idx = r * cols + c
                    if (cells[idx] <= 0) continue
                    val cx = left + (c + 0.5f) * cellSize
                    val cy = top + (r + 0.5f) * cellSize
                    val dx = cx - wx
                    val dy = cy - wy
                    if (dx * dx + dy * dy <= rimSq) {
                        cellScorch[idx] = 1f
                    }
                }
            }
        }
    }

    fun repairFraction(fraction: Float) {
        var repairedAny = false
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val topBevel = r == 0 && (c <= 1 || c >= cols - 2)
                val bottomArch = r >= rows - 2 && c in 5 until (cols - 5)
                val innerArch = r == rows - 3 && c in 6 until (cols - 6)
                if (topBevel || bottomArch || innerArch) continue
                val idx = r * cols + c
                if (cells[idx] < maxCellHp) {
                    val threshold = ((r * 7 + c * 13) % 100) / 100f
                    if (threshold < fraction) {
                        cells[idx] = (cells[idx] + 1).coerceAtMost(maxCellHp)
                        repairedAny = true
                    }
                }
            }
        }
        if (repairedAny) {
            renderVersion += 1
        }
    }

    fun aliveCellsCount(): Int = cells.count { it > 0 }
}

enum class PowerUpType(val label: String, val accentArgb: Long) {
    WEAPON_SPREAD("VULCAN", 0xFFFFB000L),
    WEAPON_RAILGUN("RAILGUN", 0xFF00FFAAL),
    WEAPON_HOMING("SEEKERS", 0xFFFF3DF0L),
    WINGMAN("WINGMAN", 0xFF00F0FFL),
    SHIELD_REPAIR("+SHIELD", 0xFF18FF9CL),
    STAR_CORE("CORE", 0xFFFFE066L)
}

data class PowerUp(
    var x: Float,
    var y: Float,
    var vy: Float,
    val type: PowerUpType,
    val value: Int = 5,
    val radius: Float = 16f
)

data class Particle(
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var life: Float,
    val maxLife: Float,
    val size: Float,
    val colorArgb: Long
)

data class Shockwave(
    var x: Float,
    var y: Float,
    var radius: Float,
    val maxRadius: Float,
    var life: Float,
    val maxLife: Float,
    val colorArgb: Long,
    val isEmp: Boolean = false
)

data class FloatingText(
    var x: Float,
    var y: Float,
    val text: String,
    var life: Float,
    val maxLife: Float,
    val colorArgb: Long
)

data class PixelExplosion(
    val x: Float,
    val y: Float,
    var life: Float,
    val maxLife: Float,
    val colorArgb: Long,
    val isUfo: Boolean = false,
    val isPlayer: Boolean = false
)

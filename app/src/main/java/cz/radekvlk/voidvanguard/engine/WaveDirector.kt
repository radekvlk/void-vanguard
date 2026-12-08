package cz.radekvlk.voidvanguard.engine

import cz.radekvlk.voidvanguard.model.GameMode

data class SectorDefinition(
    val number: Int,
    val name: String,
    val subtitle: String,
    val bossName: String,
    val baseMarchSpeed: Float,
    val baseFireInterval: Float,
    val baseDiveInterval: Float
)

data class WaveSpawn(
    val sector: SectorDefinition,
    val waveInSector: Int,
    val totalWave: Int,
    val enemies: List<Enemy>,
    val boss: Boss?,
    val marchSpeed: Float,
    val enemyFireInterval: Float,
    val diveInterval: Float
)

object WaveDirector {

    val sectors: List<SectorDefinition> = listOf(
        SectorDefinition(
            number = 1,
            name = "ORBITAL PERIMETER",
            subtitle = "Vanguard Recon Grid",
            bossName = "OVERSEER MK-I",
            baseMarchSpeed = 48f,
            baseFireInterval = 1.15f,
            baseDiveInterval = 5.2f
        ),
        SectorDefinition(
            number = 2,
            name = "AEGIS BELT",
            subtitle = "Shielded Phalanx Line",
            bossName = "AEGIS BASTION",
            baseMarchSpeed = 56f,
            baseFireInterval = 0.98f,
            baseDiveInterval = 4.4f
        ),
        SectorDefinition(
            number = 3,
            name = "FRACTURE NEBULA",
            subtitle = "Recursive Drone Swarm",
            bossName = "HYDRA CORE",
            baseMarchSpeed = 63f,
            baseFireInterval = 0.86f,
            baseDiveInterval = 3.8f
        ),
        SectorDefinition(
            number = 4,
            name = "PHASE RIFT",
            subtitle = "Quantum Blink Interceptors",
            bossName = "CHRONO WEAVER",
            baseMarchSpeed = 70f,
            baseFireInterval = 0.76f,
            baseDiveInterval = 3.3f
        ),
        SectorDefinition(
            number = 5,
            name = "VOID CITADEL",
            subtitle = "Dreadnought Sovereign",
            bossName = "VOID SOVEREIGN",
            baseMarchSpeed = 78f,
            baseFireInterval = 0.66f,
            baseDiveInterval = 2.9f
        )
    )

    fun sectorFor(number: Int): SectorDefinition {
        val idx = ((number - 1).coerceAtLeast(0)) % sectors.size
        return sectors[idx]
    }

    fun buildWave(
        mode: GameMode,
        sectorNumber: Int,
        waveInSector: Int,
        totalWaveNumber: Int,
        nextId: () -> Int
    ): WaveSpawn {
        val sector = sectorFor(sectorNumber)
        val endlessCycle = if (mode == GameMode.ENDLESS) ((totalWaveNumber - 1) / 25) else 0
        val speedScale = 1f + (waveInSector - 1) * 0.06f + endlessCycle * 0.14f
        val fireScale = (1f - (waveInSector - 1) * 0.05f - endlessCycle * 0.08f).coerceAtLeast(0.45f)

        if (waveInSector == 5) {
            val boss = buildBoss(sectorNumber, sector.bossName, endlessCycle)
            return WaveSpawn(
                sector = sector,
                waveInSector = waveInSector,
                totalWave = totalWaveNumber,
                enemies = emptyList(),
                boss = boss,
                marchSpeed = sector.baseMarchSpeed,
                enemyFireInterval = sector.baseFireInterval * fireScale,
                diveInterval = 999f
            )
        }

        val cols = when {
            sectorNumber == 1 && waveInSector == 1 -> 9
            sectorNumber <= 2 -> 10
            else -> 11
        }
        val rows = when {
            waveInSector <= 2 -> 4
            else -> 5
        }

        val spacingX = (740f / (cols - 1)).coerceAtMost(74f)
        val totalW = spacingX * (cols - 1)
        val startX = (WorldCoords.WORLD_W - totalW) * 0.5f
        val spacingY = 56f

        val enemies = mutableListOf<Enemy>()
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val type = chooseEnemyType(sectorNumber, waveInSector, r, rows, c, cols)
                val ex = startX + c * spacingX
                val ey = WorldCoords.FORMATION_START_Y + r * spacingY
                val hp = type.baseHp + if (endlessCycle > 0 && r == 0) 1 else 0
                val shieldHp = if (type == EnemyType.AEGIS) 2 + endlessCycle else 0
                enemies += Enemy(
                    id = nextId(),
                    type = type,
                    x = ex,
                    y = ey,
                    homeX = ex,
                    homeY = ey,
                    hp = hp,
                    maxHp = hp,
                    frontShieldHp = shieldHp
                )
            }
        }

        return WaveSpawn(
            sector = sector,
            waveInSector = waveInSector,
            totalWave = totalWaveNumber,
            enemies = enemies,
            boss = null,
            marchSpeed = sector.baseMarchSpeed * speedScale,
            enemyFireInterval = sector.baseFireInterval * fireScale,
            diveInterval = (sector.baseDiveInterval * fireScale).coerceAtLeast(1.8f)
        )
    }

    private fun chooseEnemyType(
        sector: Int,
        wave: Int,
        row: Int,
        rows: Int,
        col: Int,
        cols: Int
    ): EnemyType {
        val isEdge = col == 0 || col == cols - 1
        return when (sector) {
            1 -> when {
                row == 0 && wave >= 3 -> EnemyType.STRIKER
                row <= 1 -> EnemyType.STRIKER
                else -> EnemyType.SCOUT
            }
            2 -> when {
                row == 0 -> EnemyType.AEGIS
                row == 1 -> EnemyType.STRIKER
                row == rows - 1 && isEdge -> EnemyType.AEGIS
                else -> EnemyType.SCOUT
            }
            3 -> when {
                row == 0 -> EnemyType.SPLITTER
                row == 1 && (col % 2 == 0) -> EnemyType.AEGIS
                row == 1 -> EnemyType.STRIKER
                else -> EnemyType.SCOUT
            }
            4 -> when {
                row == 0 -> EnemyType.WEAVER
                row == 1 && (col % 2 == 1) -> EnemyType.SPLITTER
                row == 2 -> EnemyType.AEGIS
                else -> if (isEdge) EnemyType.WEAVER else EnemyType.STRIKER
            }
            else -> when {
                row == 0 -> if (col % 2 == 0) EnemyType.WEAVER else EnemyType.SPLITTER
                row == 1 -> EnemyType.AEGIS
                row == 2 -> EnemyType.STRIKER
                row == 3 && isEdge -> EnemyType.WEAVER
                else -> EnemyType.SCOUT
            }
        }
    }

    private fun buildBoss(sector: Int, bossName: String, endlessCycle: Int): Boss {
        val scale = 1f + (sector - 1) * 0.35f + endlessCycle * 0.55f
        val coreHp = (34 * scale).toInt()
        val turretHp = (12 * scale).toInt()
        val turrets = mutableListOf(
            BossTurret(id = 1, offsetX = -96f, offsetY = 24f, hp = turretHp, maxHp = turretHp, fireTimer = 0.9f),
            BossTurret(id = 2, offsetX = 96f, offsetY = 24f, hp = turretHp, maxHp = turretHp, fireTimer = 1.3f)
        )
        if (sector >= 3) {
            turrets += BossTurret(id = 3, offsetX = 0f, offsetY = 38f, hp = turretHp, maxHp = turretHp, fireTimer = 1.6f)
        }
        return Boss(
            sector = sector,
            name = bossName,
            vx = 110f + sector * 12f,
            coreHp = coreHp,
            maxCoreHp = coreHp,
            turrets = turrets
        )
    }
}

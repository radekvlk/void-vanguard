package cz.radekvlk.voidvanguard.engine

import cz.radekvlk.voidvanguard.model.DifficultyLevel
import cz.radekvlk.voidvanguard.model.GameMode

data class SectorDefinition(
    val number: Int,
    val name: String,
    val subtitle: String,
    val bossName: String,
    val bossArchetype: BossArchetype,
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

    const val WAVES_PER_LEVEL = 4

    val sectors: List<SectorDefinition> = listOf(
        SectorDefinition(
            number = 1,
            name = "NEON PERIMETER",
            subtitle = "Cyber-Kraken Recon Grid",
            bossName = "CYBER KRAKEN",
            bossArchetype = BossArchetype.CYBER_KRAKEN,
            baseMarchSpeed = 40f,
            baseFireInterval = 1.12f,
            baseDiveInterval = 5.2f
        ),
        SectorDefinition(
            number = 2,
            name = "SCORPIO BELT",
            subtitle = "Shielded Phalanx Line",
            bossName = "IRON SCORPION",
            bossArchetype = BossArchetype.IRON_SCORPION,
            baseMarchSpeed = 46f,
            baseFireInterval = 0.98f,
            baseDiveInterval = 4.5f
        ),
        SectorDefinition(
            number = 3,
            name = "HYDRA NEBULA",
            subtitle = "Recursive Drone Swarm",
            bossName = "HYDRA CARRIER",
            bossArchetype = BossArchetype.HYDRA_CARRIER,
            baseMarchSpeed = 52f,
            baseFireInterval = 0.86f,
            baseDiveInterval = 3.9f
        ),
        SectorDefinition(
            number = 4,
            name = "QUANTUM RIFT",
            subtitle = "Phase Blink Interceptors",
            bossName = "QUANTUM PHANTOM",
            bossArchetype = BossArchetype.QUANTUM_PHANTOM,
            baseMarchSpeed = 58f,
            baseFireInterval = 0.76f,
            baseDiveInterval = 3.4f
        ),
        SectorDefinition(
            number = 5,
            name = "OMEGA CITADEL",
            subtitle = "Sovereign Mothership Fleet",
            bossName = "OMEGA OVERLORD",
            bossArchetype = BossArchetype.OMEGA_INVADER,
            baseMarchSpeed = 64f,
            baseFireInterval = 0.68f,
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
        difficulty: DifficultyLevel = DifficultyLevel.NORMAL,
        nextId: () -> Int
    ): WaveSpawn {
        if (mode == GameMode.CLASSIC_1978) {
            return buildClassicWave(totalWaveNumber, difficulty, nextId)
        }
        val sector = sectorFor(sectorNumber)
        val endlessCycle = maxOf(
            if (mode == GameMode.ENDLESS) ((totalWaveNumber - 1) / (5 * WAVES_PER_LEVEL)) else 0,
            ((sectorNumber - 1) / sectors.size).coerceAtLeast(0)
        )
        val speedScale = (1f + (waveInSector - 1) * 0.08f + endlessCycle * 0.12f) * difficulty.enemySpeedMult
        val fireScale = ((1f - (waveInSector - 1) * 0.06f - endlessCycle * 0.06f).coerceAtLeast(0.52f)) * difficulty.enemyFireIntervalMult

        if (waveInSector == WAVES_PER_LEVEL) {
            val boss = buildBoss(sector, endlessCycle, difficulty)
            return WaveSpawn(
                sector = sector,
                waveInSector = waveInSector,
                totalWave = totalWaveNumber,
                enemies = emptyList(),
                boss = boss,
                marchSpeed = sector.baseMarchSpeed * difficulty.enemySpeedMult,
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
            waveInSector == 1 -> 4
            else -> 5
        }

        val spacingX = (640f / (cols - 1)).coerceAtMost(68f)
        val totalW = spacingX * (cols - 1)
        val startX = (WorldCoords.WORLD_W - totalW) * 0.5f
        val spacingY = 50f

        val enemies = mutableListOf<Enemy>()
        for (r in 0 until rows) {
            for (c in 0 until cols) {
                val type = chooseEnemyType(sectorNumber, waveInSector, r, rows, c, cols)
                val ex = startX + c * spacingX
                val ey = WorldCoords.FORMATION_START_Y + r * spacingY
                val levelHpBonus = if (sectorNumber >= 2 && r == 0) 1 else 0
                val hp = type.baseHp + levelHpBonus + if (endlessCycle > 0 && r <= 1) 1 else 0
                val aegisBase = if (difficulty == DifficultyLevel.EASY) 2 else 3
                val shieldHp = if (type == EnemyType.AEGIS) aegisBase + endlessCycle else 0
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
            diveInterval = (sector.baseDiveInterval * fireScale).coerceAtLeast(2.2f)
        )
    }

    private fun buildClassicWave(
        totalWaveNumber: Int,
        difficulty: DifficultyLevel,
        nextId: () -> Int
    ): WaveSpawn {
        val cols = 11
        val rows = 5
        val spacingX = 60f
        val totalW = spacingX * (cols - 1)
        val startX = (WorldCoords.WORLD_W - totalW) * 0.5f
        val rackOffset = ((totalWaveNumber - 1) % 6) * 16f
        val startY = WorldCoords.FORMATION_START_Y + rackOffset
        val spacingY = 46f

        val enemies = ArrayList<Enemy>(cols * rows)
        for (r in 0 until rows) {
            val type = when (r) {
                0 -> EnemyType.CLASSIC_SQUID
                1, 2 -> EnemyType.CLASSIC_CRAB
                else -> EnemyType.CLASSIC_OCTOPUS
            }
            for (c in 0 until cols) {
                val ex = startX + c * spacingX
                val ey = startY + r * spacingY
                enemies += Enemy(
                    id = nextId(),
                    type = type,
                    x = ex,
                    y = ey,
                    homeX = ex,
                    homeY = ey,
                    hp = 1,
                    maxHp = 1,
                    frontShieldHp = 0
                )
            }
        }

        val waveFireScale = (1f - ((totalWaveNumber - 1).coerceAtMost(8)) * 0.04f).coerceAtLeast(0.62f)
        val enemyFireInterval = (1.35f * difficulty.enemyFireIntervalMult * waveFireScale).coerceAtLeast(0.58f)
        return WaveSpawn(
            sector = SectorDefinition(
                number = 1,
                name = "RETRO SECTOR",
                subtitle = "Classic 5x11 Arcade Formation",
                bossName = "",
                bossArchetype = BossArchetype.CYBER_KRAKEN,
                baseMarchSpeed = 40f,
                baseFireInterval = enemyFireInterval,
                baseDiveInterval = 999f
            ),
            waveInSector = totalWaveNumber,
            totalWave = totalWaveNumber,
            enemies = enemies,
            boss = null,
            marchSpeed = 40f * difficulty.enemySpeedMult,
            enemyFireInterval = enemyFireInterval,
            diveInterval = 999f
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
                row == 0 && wave >= 2 -> EnemyType.AEGIS
                row <= 1 -> EnemyType.STRIKER
                row == 2 && wave >= 3 -> EnemyType.STRIKER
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

    private fun buildBoss(
        sector: SectorDefinition,
        endlessCycle: Int,
        difficulty: DifficultyLevel
    ): Boss {
        val scale = (1f + (sector.number - 1) * 0.36f + endlessCycle * 0.55f) * difficulty.bossHpMult
        val coreHp = (88 * scale).toInt().coerceAtLeast(40)
        val turretHp = (26 * scale).toInt().coerceAtLeast(12)

        val turrets = when (sector.bossArchetype) {
            BossArchetype.CYBER_KRAKEN -> mutableListOf(
                BossTurret(id = 1, offsetX = -102f, offsetY = 26f, hp = turretHp, maxHp = turretHp, fireTimer = 0.8f),
                BossTurret(id = 2, offsetX = 102f, offsetY = 26f, hp = turretHp, maxHp = turretHp, fireTimer = 1.15f)
            )
            BossArchetype.IRON_SCORPION -> mutableListOf(
                BossTurret(id = 1, offsetX = -114f, offsetY = 20f, hp = turretHp + 4, maxHp = turretHp + 4, fireTimer = 0.7f),
                BossTurret(id = 2, offsetX = 114f, offsetY = 20f, hp = turretHp + 4, maxHp = turretHp + 4, fireTimer = 1.0f)
            )
            BossArchetype.HYDRA_CARRIER -> mutableListOf(
                BossTurret(id = 1, offsetX = -110f, offsetY = 22f, hp = turretHp, maxHp = turretHp, fireTimer = 0.8f),
                BossTurret(id = 2, offsetX = 0f, offsetY = 38f, hp = turretHp, maxHp = turretHp, fireTimer = 1.1f),
                BossTurret(id = 3, offsetX = 110f, offsetY = 22f, hp = turretHp, maxHp = turretHp, fireTimer = 1.35f)
            )
            BossArchetype.QUANTUM_PHANTOM -> mutableListOf(
                BossTurret(id = 1, offsetX = -96f, offsetY = 18f, hp = turretHp, maxHp = turretHp, fireTimer = 0.75f),
                BossTurret(id = 2, offsetX = 96f, offsetY = 18f, hp = turretHp, maxHp = turretHp, fireTimer = 1.05f)
            )
            BossArchetype.OMEGA_INVADER -> mutableListOf(
                BossTurret(id = 1, offsetX = -132f, offsetY = 20f, hp = turretHp, maxHp = turretHp, fireTimer = 0.7f),
                BossTurret(id = 2, offsetX = -56f, offsetY = 38f, hp = turretHp, maxHp = turretHp, fireTimer = 0.95f),
                BossTurret(id = 3, offsetX = 56f, offsetY = 38f, hp = turretHp, maxHp = turretHp, fireTimer = 1.2f),
                BossTurret(id = 4, offsetX = 132f, offsetY = 20f, hp = turretHp, maxHp = turretHp, fireTimer = 1.45f)
            )
        }

        val width = if (sector.bossArchetype == BossArchetype.OMEGA_INVADER) 316f else 264f
        val height = if (sector.bossArchetype == BossArchetype.OMEGA_INVADER) 104f else 92f
        val (beamMode, baseWeaponTag) = when (sector.bossArchetype) {
            BossArchetype.CYBER_KRAKEN -> BossBeamMode.NONE to "LIGHTNING WHIPS • DEPTH MINES"
            BossArchetype.IRON_SCORPION -> BossBeamMode.FLAME_CONE to "SAWBLADES • MORTARS • FLAME"
            BossArchetype.HYDRA_CARRIER -> BossBeamMode.NONE to "CRUISE MISSILES • CARPET BOMBS"
            BossArchetype.QUANTUM_PHANTOM -> BossBeamMode.DIAGONAL_X to "CRYSTAL SPEARS • X-BLADES"
            BossArchetype.OMEGA_INVADER -> BossBeamMode.TRI_OVERDRIVE to "MULTI-STANCE • MEGA-LASER"
        }
        val tierBonusTag = if (endlessCycle > 0) {
            when (sector.bossArchetype) {
                BossArchetype.CYBER_KRAKEN -> " + SAWBLADES"
                BossArchetype.IRON_SCORPION -> " + MINES"
                BossArchetype.HYDRA_CARRIER -> " + SPEARS"
                BossArchetype.QUANTUM_PHANTOM -> " + MISSILES"
                BossArchetype.OMEGA_INVADER -> ""
            }
        } else {
            ""
        }
        val weaponTag = baseWeaponTag + tierBonusTag
        val tierSuffix = when (endlessCycle) {
            0 -> ""
            1 -> " MK-II"
            2 -> " MK-III"
            3 -> " MK-IV"
            else -> " MK-${endlessCycle + 1}"
        }

        return Boss(
            sector = sector.number,
            name = sector.bossName + tierSuffix,
            archetype = sector.bossArchetype,
            y = 48f,
            baseY = 156f,
            entranceProgress = 0f,
            vx = 132f + sector.number * 16f,
            width = width,
            height = height,
            coreHp = coreHp,
            maxCoreHp = coreHp,
            turrets = turrets,
            specialTimer = 2.6f,
            beamMode = beamMode,
            weaponTag = weaponTag,
            weaponTier = endlessCycle
        )
    }
}

package cz.radekvlk.voidvanguard.engine

import cz.radekvlk.voidvanguard.model.DifficultyLevel
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.GamePhase
import cz.radekvlk.voidvanguard.model.PlayerProfile
import cz.radekvlk.voidvanguard.model.VisualTheme
import cz.radekvlk.voidvanguard.model.WeaponType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GameEngineTest {

    @Test
    fun `player movement clamps inside arena and auto-fire spawns projectiles`() {
        val engine = GameEngine(Random(1))
        engine.startRun(GameMode.CAMPAIGN, 1, PlayerProfile(autoFireEnabled = true))

        engine.step(0.016f, PlayerInput(dragDeltaNormalizedX = -5f))
        assertEquals(WorldCoords.ARENA_LEFT + engine.player.radius, engine.player.x, 0.01f)
        assertTrue(engine.projectiles.any { it.fromPlayer })

        engine.step(0.016f, PlayerInput(dragDeltaNormalizedX = 5f))
        assertEquals(WorldCoords.ARENA_RIGHT - engine.player.radius, engine.player.x, 0.01f)
    }

    @Test
    fun `phase dash grants invulnerability and respects cooldown`() {
        val engine = GameEngine(Random(2))
        engine.startRun(GameMode.CAMPAIGN, 1, PlayerProfile(autoFireEnabled = false))
        engine.player.invulnTimer = 0f

        val startX = engine.player.x
        engine.step(0.016f, PlayerInput(dashRequested = true, dashDirHint = 1f))

        assertTrue(engine.player.x > startX)
        assertTrue(engine.player.invulnTimer > 0.1f)
        assertTrue(engine.player.dashCooldown > 1.0f)
    }

    @Test
    fun `emp nova clears enemy projectiles and stuns enemies`() {
        val engine = GameEngine(Random(3))
        engine.startRun(GameMode.CAMPAIGN, 1, PlayerProfile(autoFireEnabled = false))
        engine.player.empCharge = 1.0f
        engine.projectiles += Projectile(
            x = 500f, y = 400f, vx = 0f, vy = 200f,
            fromPlayer = false, kind = ProjectileKind.ENEMY_PLASMA
        )

        engine.step(0.016f, PlayerInput(empRequested = true))

        assertEquals(0f, engine.player.empCharge, 0.001f)
        assertTrue(engine.projectiles.none { !it.fromPlayer })
        assertTrue(engine.shockwaves.any { it.isEmp })
        assertTrue(engine.enemies.all { it.stunnedTimer > 1.5f })
    }

    @Test
    fun `aegis shield absorbs initial hit and splitter spawns two mini drones`() {
        val engine = GameEngine(Random(4))
        engine.startRun(GameMode.CAMPAIGN, 3, PlayerProfile(autoFireEnabled = false))
        engine.enemies.clear()

        val aegis = Enemy(
            id = 900, type = EnemyType.AEGIS, x = 300f, y = 300f,
            homeX = 300f, homeY = 300f, hp = 2, maxHp = 2, frontShieldHp = 2
        )
        val splitter = Enemy(
            id = 901, type = EnemyType.SPLITTER, x = 600f, y = 300f,
            homeX = 600f, homeY = 300f, hp = 1, maxHp = 1
        )
        engine.enemies += aegis
        engine.enemies += splitter

        engine.projectiles += Projectile(
            x = 300f, y = 300f, vx = 0f, vy = -10f,
            fromPlayer = true, kind = ProjectileKind.PLAYER_PLASMA, damage = 1
        )
        engine.projectiles += Projectile(
            x = 600f, y = 300f, vx = 0f, vy = -10f,
            fromPlayer = true, kind = ProjectileKind.PLAYER_PLASMA, damage = 1
        )

        engine.step(0.016f, PlayerInput())

        assertEquals(1, aegis.frontShieldHp)
        assertEquals(2, aegis.hp)
        assertTrue(engine.enemies.none { it.id == 901 })
        assertEquals(2, engine.enemies.count { it.type == EnemyType.MINI_DRONE })
    }

    @Test
    fun `boss wave spawns on wave 4 and defeating boss opens level clear`() {
        val engine = GameEngine(Random(5))
        engine.startRun(GameMode.CAMPAIGN, 1, PlayerProfile(autoFireEnabled = false))
        // Clear wave 1..3 quickly by advancing state through steps
        for (w in 1 until WaveDirector.WAVES_PER_LEVEL) {
            engine.enemies.clear()
            engine.step(0.016f, PlayerInput())
            repeat(30) { engine.step(0.05f, PlayerInput()) }
        }
        assertEquals(WaveDirector.WAVES_PER_LEVEL, engine.waveInSector)
        assertNotNull(engine.boss)
        assertEquals(BossArchetype.CYBER_KRAKEN, engine.boss!!.archetype)

        // Defeat boss
        val b = engine.boss!!
        b.turrets.forEach { it.hp = 0 }
        b.coreHp = 1
        engine.projectiles += Projectile(
            x = b.x, y = b.y, vx = 0f, vy = -10f,
            fromPlayer = true, kind = ProjectileKind.PLAYER_PLASMA, damage = 2
        )
        engine.step(0.016f, PlayerInput())

        assertEquals(GamePhase.SECTOR_CLEAR, engine.phase)
        engine.advanceAfterSectorClear()
        assertEquals(2, engine.sector)
        assertEquals(1, engine.waveInSector)
        assertEquals(GamePhase.PLAYING, engine.phase)
    }

    @Test
    fun `hydra carrier spawns mini drone escorts and quantum phantom blinks`() {
        val engine = GameEngine(Random(9))
        engine.startRun(GameMode.CAMPAIGN, 3, PlayerProfile(autoFireEnabled = false))
        for (w in 1 until WaveDirector.WAVES_PER_LEVEL) {
            engine.enemies.clear()
            engine.step(0.016f, PlayerInput())
            repeat(30) { engine.step(0.05f, PlayerInput()) }
        }
        assertEquals(BossArchetype.HYDRA_CARRIER, engine.boss!!.archetype)
        engine.boss!!.specialTimer = 0.01f
        engine.step(0.03f, PlayerInput())
        assertTrue(engine.enemies.any { it.type == EnemyType.MINI_DRONE })

        // Level 4 Quantum Phantom blink
        engine.startRun(GameMode.CAMPAIGN, 4, PlayerProfile(autoFireEnabled = false))
        for (w in 1 until WaveDirector.WAVES_PER_LEVEL) {
            engine.enemies.clear()
            engine.step(0.016f, PlayerInput())
            repeat(30) { engine.step(0.05f, PlayerInput()) }
        }
        val phantom = engine.boss!!
        assertEquals(BossArchetype.QUANTUM_PHANTOM, phantom.archetype)
        val initialX = phantom.x
        phantom.specialTimer = 0.01f
        engine.step(0.03f, PlayerInput())
        assertTrue(phantom.blinkTelegraphTimer > 0f)
        repeat(20) { engine.step(0.05f, PlayerInput()) }
        assertTrue(phantom.x != initialX)
    }

    @Test
    fun `defeating boss while enemy projectiles are active does not throw ConcurrentModificationException`() {
        val engine = GameEngine(Random(11))
        engine.startRun(GameMode.CAMPAIGN, 1, PlayerProfile(autoFireEnabled = false))
        for (w in 1 until WaveDirector.WAVES_PER_LEVEL) {
            engine.enemies.clear()
            engine.step(0.016f, PlayerInput())
            repeat(30) { engine.step(0.05f, PlayerInput()) }
        }
        val b = engine.boss!!
        b.turrets.forEach { it.hp = 0 }
        b.coreHp = 1

        // Add active enemy projectiles AND player shots hitting the boss in the same tick
        engine.projectiles += Projectile(
            x = b.x - 40f, y = 400f, vx = 0f, vy = 320f,
            fromPlayer = false, kind = ProjectileKind.BOSS_ORB
        )
        engine.projectiles += Projectile(
            x = b.x, y = b.y, vx = 0f, vy = -10f,
            fromPlayer = true, kind = ProjectileKind.PLAYER_PLASMA, damage = 2
        )
        engine.projectiles += Projectile(
            x = b.x + 20f, y = 450f, vx = 0f, vy = 320f,
            fromPlayer = false, kind = ProjectileKind.BOSS_ORB
        )

        engine.step(0.016f, PlayerInput())

        assertEquals(null, engine.boss)
        assertEquals(GamePhase.SECTOR_CLEAR, engine.phase)
        assertTrue(engine.projectiles.none { !it.fromPlayer })
    }

    @Test
    fun `piercing railgun killing splitter with another enemy behind it does not throw`() {
        val engine = GameEngine(Random(12))
        engine.startRun(GameMode.CAMPAIGN, 3, PlayerProfile(autoFireEnabled = false))
        engine.enemies.clear()

        engine.enemies += Enemy(
            id = 950, type = EnemyType.SPLITTER, x = 500f, y = 400f,
            homeX = 500f, homeY = 400f, hp = 1, maxHp = 1
        )
        engine.enemies += Enemy(
            id = 951, type = EnemyType.SCOUT, x = 500f, y = 398f,
            homeX = 500f, homeY = 398f, hp = 2, maxHp = 2
        )
        engine.projectiles += Projectile(
            x = 500f, y = 400f, vx = 0f, vy = -10f,
            fromPlayer = true, kind = ProjectileKind.PLAYER_RAILGUN, damage = 2, pierceRemaining = 6
        )

        engine.step(0.016f, PlayerInput())

        assertTrue(engine.enemies.none { it.id == 950 || it.id == 951 })
        assertEquals(2, engine.enemies.count { it.type == EnemyType.MINI_DRONE })
    }

    @Test
    fun `hard blocks normal plasma at own bunker while normal lets plasma pass and railgun always pierces`() {
        val normalEngine = GameEngine(Random(14))
        normalEngine.startRun(GameMode.CAMPAIGN, 1, PlayerProfile(autoFireEnabled = false, difficulty = DifficultyLevel.NORMAL))
        val normalBunker = normalEngine.bunkers.first()
        val normalInitialHp = normalBunker.cells.sum()
        normalEngine.projectiles += Projectile(
            x = normalBunker.centerX, y = normalBunker.centerY + 8f, vx = 0f, vy = -800f,
            fromPlayer = true, kind = ProjectileKind.PLAYER_PLASMA, damage = 1
        )
        normalEngine.step(0.016f, PlayerInput())
        assertEquals(normalInitialHp, normalBunker.cells.sum())
        assertTrue(normalEngine.projectiles.any { it.kind == ProjectileKind.PLAYER_PLASMA })

        val hardEngine = GameEngine(Random(15))
        hardEngine.startRun(GameMode.CAMPAIGN, 1, PlayerProfile(autoFireEnabled = false, difficulty = DifficultyLevel.HARD))
        val bunker = hardEngine.bunkers.first()
        val initialHpSum = bunker.cells.sum()

        hardEngine.projectiles += Projectile(
            x = bunker.centerX, y = bunker.centerY + 8f, vx = 0f, vy = -800f,
            fromPlayer = true, kind = ProjectileKind.PLAYER_PLASMA, damage = 1
        )
        hardEngine.step(0.016f, PlayerInput())

        assertTrue(bunker.cells.sum() < initialHpSum)
        assertTrue(hardEngine.projectiles.none { it.kind == ProjectileKind.PLAYER_PLASMA })

        val afterPlasmaHpSum = bunker.cells.sum()
        hardEngine.projectiles += Projectile(
            x = bunker.centerX, y = bunker.centerY + 8f, vx = 0f, vy = -800f,
            fromPlayer = true, kind = ProjectileKind.PLAYER_RAILGUN, damage = 2, pierceRemaining = 4
        )
        hardEngine.step(0.016f, PlayerInput())

        assertEquals(afterPlasmaHpSum, bunker.cells.sum())
        assertTrue(hardEngine.projectiles.any { it.kind == ProjectileKind.PLAYER_RAILGUN })
    }

    @Test
    fun `boss turret shield absorbs hits until turrets are destroyed and kraken fires tentacle wave`() {
        val engine = GameEngine(Random(16))
        engine.startRun(GameMode.CAMPAIGN, 1, PlayerProfile(autoFireEnabled = false, difficulty = DifficultyLevel.HARD))
        for (w in 1 until WaveDirector.WAVES_PER_LEVEL) {
            engine.enemies.clear()
            engine.step(0.016f, PlayerInput())
            repeat(30) { engine.step(0.05f, PlayerInput()) }
        }
        val kraken = engine.boss!!
        assertEquals(BossArchetype.CYBER_KRAKEN, kraken.archetype)
        assertTrue(kraken.hasActiveTurretShield)

        val startCore = kraken.coreHp
        // First 2 hits against shielded core are absorbed on HARD while turrets live
        repeat(2) {
            engine.projectiles += Projectile(
                x = kraken.x, y = kraken.y, vx = 0f, vy = -10f,
                fromPlayer = true, kind = ProjectileKind.PLAYER_PLASMA, damage = 1
            )
            engine.step(0.016f, PlayerInput())
        }
        assertEquals(startCore, kraken.coreHp)

        // Trigger Kraken Tentacle Wave Lash + Bio-Mines
        kraken.specialTimer = 0.01f
        engine.step(0.02f, PlayerInput())
        assertEquals(BossBeamMode.NONE, kraken.beamMode)
        assertTrue(engine.projectiles.count { !it.fromPlayer && it.kind == ProjectileKind.BOSS_WAVE_BOLT } >= 4)
        assertTrue(engine.projectiles.any { !it.fromPlayer && it.kind == ProjectileKind.BOSS_MINE })

        // Destroy turrets -> shield drops and core takes full damage
        kraken.turrets.forEach { it.hp = 0 }
        assertEquals(false, kraken.hasActiveTurretShield)
        engine.projectiles += Projectile(
            x = kraken.x, y = kraken.y, vx = 0f, vy = -10f,
            fromPlayer = true, kind = ProjectileKind.PLAYER_RAILGUN, damage = 2
        )
        engine.step(0.016f, PlayerInput())
        assertEquals(startCore - 2, kraken.coreHp)
    }

    @Test
    fun `difficulty levels scale starting lives and boss hp`() {
        val easy = GameEngine(Random(20))
        easy.startRun(GameMode.CAMPAIGN, 1, PlayerProfile(difficulty = DifficultyLevel.EASY))
        val normal = GameEngine(Random(20))
        normal.startRun(GameMode.CAMPAIGN, 1, PlayerProfile(difficulty = DifficultyLevel.NORMAL))
        val hard = GameEngine(Random(20))
        hard.startRun(GameMode.CAMPAIGN, 1, PlayerProfile(difficulty = DifficultyLevel.HARD))

        assertTrue(easy.player.lives > normal.player.lives)

        val easyBoss = WaveDirector.buildWave(GameMode.CAMPAIGN, 1, 4, 4, DifficultyLevel.EASY) { 1 }.boss!!
        val normalBoss = WaveDirector.buildWave(GameMode.CAMPAIGN, 1, 4, 4, DifficultyLevel.NORMAL) { 1 }.boss!!
        val hardBoss = WaveDirector.buildWave(GameMode.CAMPAIGN, 1, 4, 4, DifficultyLevel.HARD) { 1 }.boss!!

        assertTrue(easyBoss.totalMaxHp < normalBoss.totalMaxHp)
        assertTrue(normalBoss.totalMaxHp < hardBoss.totalMaxHp)
    }

    @Test
    fun `iron scorpion executes pincer lunge and crossfire salvo`() {
        val engine = GameEngine(Random(21))
        engine.startRun(GameMode.CAMPAIGN, 2, PlayerProfile(autoFireEnabled = false))
        for (w in 1 until WaveDirector.WAVES_PER_LEVEL) {
            engine.enemies.clear()
            engine.step(0.016f, PlayerInput())
            repeat(30) { engine.step(0.05f, PlayerInput()) }
        }
        val scorpion = engine.boss!!
        assertEquals(BossArchetype.IRON_SCORPION, scorpion.archetype)
        scorpion.specialTimer = 0.01f
        engine.step(0.02f, PlayerInput())

        assertTrue(scorpion.lungeTimer > 0f)
        assertTrue(engine.projectiles.count { !it.fromPlayer } >= 4)
        assertTrue(engine.projectiles.any { !it.fromPlayer && it.kind == ProjectileKind.ENEMY_HEAVY })
    }

    @Test
    fun `omega invader fires spiral halo in phase 1 and escalates through phase 2 and phase 3`() {
        val engine = GameEngine(Random(22))
        engine.startRun(GameMode.CAMPAIGN, 5, PlayerProfile(autoFireEnabled = false))
        for (w in 1 until WaveDirector.WAVES_PER_LEVEL) {
            engine.enemies.clear()
            engine.step(0.016f, PlayerInput())
            repeat(30) { engine.step(0.05f, PlayerInput()) }
        }
        val omega = engine.boss!!
        assertEquals(BossArchetype.OMEGA_INVADER, omega.archetype)
        assertEquals(1, omega.phase)

        omega.specialTimer = 0.01f
        engine.step(0.02f, PlayerInput())
        assertTrue(engine.projectiles.count { !it.fromPlayer && it.kind == ProjectileKind.BOSS_ORB } >= 4)

        // Drop total HP below 60% -> Phase 2
        omega.turrets.forEach { it.hp = 0 }
        omega.coreHp = (omega.totalMaxHp * 0.50f).toInt().coerceAtLeast(1)
        engine.step(0.016f, PlayerInput())
        assertEquals(2, omega.phase)

        // Drop total HP below 28% -> Phase 3
        omega.coreHp = (omega.totalMaxHp * 0.20f).toInt().coerceAtLeast(1)
        engine.step(0.016f, PlayerInput())
        assertEquals(3, omega.phase)
    }

    @Test
    fun `destroying boss turret drops tactical powerup`() {
        val engine = GameEngine(Random(23))
        engine.startRun(GameMode.CAMPAIGN, 1, PlayerProfile(autoFireEnabled = false))
        for (w in 1 until WaveDirector.WAVES_PER_LEVEL) {
            engine.enemies.clear()
            engine.step(0.016f, PlayerInput())
            repeat(30) { engine.step(0.05f, PlayerInput()) }
        }
        val b = engine.boss!!
        val targetTurret = b.turrets.first()
        targetTurret.hp = 1
        engine.powerUps.clear()

        engine.projectiles += Projectile(
            x = b.x + targetTurret.offsetX,
            y = b.y + targetTurret.offsetY,
            vx = 0f,
            vy = -10f,
            fromPlayer = true,
            kind = ProjectileKind.PLAYER_PLASMA,
            damage = 2
        )
        engine.step(0.016f, PlayerInput())

        assertEquals(0, targetTurret.hp)
        assertTrue(engine.powerUps.isNotEmpty())
    }

    @Test
    fun `homing missiles steer smoothly for 180 frames without hangs or NaN coordinates`() {
        val engine = GameEngine(Random(24))
        engine.startRun(GameMode.CAMPAIGN, 1, PlayerProfile(autoFireEnabled = true))
        engine.player.weapon = WeaponType.HOMING_MISSILES
        engine.player.weaponTimer = 8f

        repeat(180) {
            engine.step(0.016f, PlayerInput())
        }

        assertTrue(engine.player.x.isFinite())
        assertTrue(engine.projectiles.all { it.x.isFinite() && it.y.isFinite() && it.vx.isFinite() && it.vy.isFinite() })
    }

    @Test
    fun `campaign sector 3 wave 2 has wide horizontal sweep, controlled descent, and capped enemy projectiles`() {
        val engine = GameEngine(Random(25))
        engine.startRun(GameMode.CAMPAIGN, 3, PlayerProfile(autoFireEnabled = false, difficulty = DifficultyLevel.NORMAL))
        // Advance from wave 1 to wave 2 (5x11 = 55 enemies)
        engine.enemies.clear()
        engine.step(0.016f, PlayerInput())
        repeat(30) { engine.step(0.05f, PlayerInput()) }
        assertEquals(2, engine.waveInSector)
        assertEquals(55, engine.enemies.size)

        val formationLeft = engine.enemies.minOf { it.homeX }
        val formationRight = engine.enemies.maxOf { it.homeX }
        val formationSpan = formationRight - formationLeft
        val availableArenaSpan = (WorldCoords.ARENA_RIGHT - 28f) - (WorldCoords.ARENA_LEFT + 28f)
        val sweepMargin = availableArenaSpan - formationSpan
        assertTrue("Horizontal sweep should be >= 200f but was $sweepMargin", sweepMargin >= 200f)

        val initialHomeY = engine.enemies.minOf { it.homeY }
        var maxObservedEnemyProjectiles = 0
        repeat(200) {
            engine.step(0.05f, PlayerInput())
            maxObservedEnemyProjectiles = maxOf(
                maxObservedEnemyProjectiles,
                engine.projectiles.count { !it.fromPlayer }
            )
        }

        val verticalDrop = engine.enemies.minOf { it.homeY } - initialHomeY
        assertTrue("Formation homeY dropped too fast over 10s: $verticalDrop", verticalDrop < 60f)
        assertTrue("Enemy projectile count exceeded fair cap: $maxObservedEnemyProjectiles", maxObservedEnemyProjectiles <= 10)
    }

    @Test
    fun `defeating level 5 boss triggers campaign victory and continueIntoEndlessFromVictory advances to level 6 keeping lives and score`() {
        val engine = GameEngine(Random(30))
        engine.startRun(GameMode.CAMPAIGN, 5, PlayerProfile(autoFireEnabled = false, difficulty = DifficultyLevel.EASY))
        assertEquals(5, engine.player.lives)
        engine.player.lives = 6

        for (w in 1 until WaveDirector.WAVES_PER_LEVEL) {
            engine.enemies.clear()
            engine.step(0.016f, PlayerInput())
            repeat(30) { engine.step(0.05f, PlayerInput()) }
        }
        val omega = engine.boss!!
        assertEquals(BossArchetype.OMEGA_INVADER, omega.archetype)
        omega.turrets.forEach { it.hp = 0 }
        omega.coreHp = 1
        engine.projectiles += Projectile(
            x = omega.x, y = omega.y, vx = 0f, vy = -10f,
            fromPlayer = true, kind = ProjectileKind.PLAYER_PLASMA, damage = 2
        )
        engine.step(0.016f, PlayerInput())

        assertEquals(GamePhase.VICTORY, engine.phase)
        assertTrue(engine.hasClearedCampaign)
        assertEquals(6, engine.player.lives)
        val scoreAtVictory = engine.score
        assertTrue(scoreAtVictory > 0)

        engine.continueIntoEndlessFromVictory()
        assertEquals(GamePhase.PLAYING, engine.phase)
        assertEquals(6, engine.sector)
        assertEquals(1, engine.waveInSector)
        assertEquals(0, engine.runStarCores)
        assertEquals(6, engine.player.lives)
        assertEquals(scoreAtVictory, engine.score)

        // Advancing through Level 6 boss should yield SECTOR_CLEAR, NOT repeat VICTORY
        for (w in 1 until WaveDirector.WAVES_PER_LEVEL) {
            engine.enemies.clear()
            engine.step(0.016f, PlayerInput())
            repeat(30) { engine.step(0.05f, PlayerInput()) }
        }
        val level6Boss = engine.boss!!
        level6Boss.turrets.forEach { it.hp = 0 }
        level6Boss.coreHp = 1
        engine.projectiles += Projectile(
            x = level6Boss.x, y = level6Boss.y, vx = 0f, vy = -10f,
            fromPlayer = true, kind = ProjectileKind.PLAYER_PLASMA, damage = 2
        )
        engine.step(0.016f, PlayerInput())
        assertEquals(GamePhase.SECTOR_CLEAR, engine.phase)
    }

    @Test
    fun `user facing mode theme and sector labels contain no third party trademarks`() {
        val forbidden = listOf("SPACE INVADERS", "1978", "INVADER")
        for (mode in GameMode.entries) {
            for (word in forbidden) {
                assertFalse("${mode.title} leaked $word", mode.title.contains(word, ignoreCase = true))
                assertFalse("${mode.shortTitle} leaked $word", mode.shortTitle.contains(word, ignoreCase = true))
            }
        }
        for (theme in VisualTheme.entries) {
            for (word in forbidden) {
                assertFalse("${theme.displayName} leaked $word", theme.displayName.contains(word, ignoreCase = true))
                assertFalse("${theme.shortName} leaked $word", theme.shortName.contains(word, ignoreCase = true))
            }
        }
        for (sec in WaveDirector.sectors) {
            for (word in forbidden) {
                assertFalse("${sec.name} leaked $word", sec.name.contains(word, ignoreCase = true))
                assertFalse("${sec.bossName} leaked $word", sec.bossName.contains(word, ignoreCase = true))
            }
        }
        val retroWave = WaveDirector.buildWave(GameMode.CLASSIC_1978, 1, 1, 1) { 1 }
        for (word in forbidden) {
            assertFalse("Retro sector name leaked $word", retroWave.sector.name.contains(word, ignoreCase = true))
            assertFalse("Retro sector subtitle leaked $word", retroWave.sector.subtitle.contains(word, ignoreCase = true))
        }
    }

    private fun advanceToSectorBoss(engine: GameEngine, sector: Int, difficulty: DifficultyLevel = DifficultyLevel.NORMAL): Boss {
        engine.startRun(GameMode.CAMPAIGN, sector, PlayerProfile(autoFireEnabled = false, difficulty = difficulty))
        for (w in 1 until WaveDirector.WAVES_PER_LEVEL) {
            engine.enemies.clear()
            engine.step(0.016f, PlayerInput())
            repeat(30) { engine.step(0.05f, PlayerInput()) }
        }
        return engine.boss!!
    }

    @Test
    fun `kraken bio-mines detonate into radial shards and can be shot down mid-air`() {
        val engine = GameEngine(Random(40))
        val kraken = advanceToSectorBoss(engine, 1)
        assertEquals(BossBeamMode.NONE, kraken.beamMode)

        // Mine detonating naturally spawns radial ENEMY_PLASMA shards
        engine.projectiles.clear()
        engine.projectiles += Projectile(
            x = 500f, y = 400f, vx = 0f, vy = 80f,
            fromPlayer = false, kind = ProjectileKind.BOSS_MINE, radius = 10f, splitTimer = 0.01f
        )
        engine.step(0.02f, PlayerInput())
        assertTrue(engine.projectiles.none { it.kind == ProjectileKind.BOSS_MINE })
        assertEquals(6, engine.projectiles.count { !it.fromPlayer && it.kind == ProjectileKind.ENEMY_PLASMA })

        // Player shot intercepts BOSS_MINE cleanly mid-air without detonating shards
        engine.projectiles.clear()
        val scoreBefore = engine.score
        engine.projectiles += Projectile(
            x = 500f, y = 400f, vx = 0f, vy = 60f,
            fromPlayer = false, kind = ProjectileKind.BOSS_MINE, radius = 10f, splitTimer = 2.0f
        )
        engine.projectiles += Projectile(
            x = 500f, y = 406f, vx = 0f, vy = -400f,
            fromPlayer = true, kind = ProjectileKind.PLAYER_PLASMA, radius = 5f
        )
        engine.step(0.016f, PlayerInput())
        assertTrue(engine.projectiles.none { it.kind == ProjectileKind.BOSS_MINE })
        assertTrue(engine.projectiles.none { it.kind == ProjectileKind.ENEMY_PLASMA })
        assertTrue(engine.score > scoreBefore)
    }

    @Test
    fun `iron scorpion uses flame cone, bouncing sawblades, and targeted mortars`() {
        val engine = GameEngine(Random(41))
        val scorpion = advanceToSectorBoss(engine, 2)
        assertEquals(BossBeamMode.FLAME_CONE, scorpion.beamMode)

        scorpion.turrets.first().fireTimer = 0.01f
        engine.step(0.02f, PlayerInput())
        val bounceShot = engine.projectiles.firstOrNull { it.kind == ProjectileKind.BOSS_BOUNCE }
        assertNotNull(bounceShot)

        // Place near left arena wall moving left -> verify reflection
        bounceShot!!.x = WorldCoords.ARENA_LEFT + bounceShot.radius + 1f
        bounceShot.vx = -300f
        bounceShot.vy = 200f
        bounceShot.bouncesRemaining = 1
        engine.step(0.02f, PlayerInput())
        assertTrue(bounceShot.vx > 0f)
        assertEquals(0, bounceShot.bouncesRemaining)

        // Core barrage fires targeted BOSS_MORTAR shells that detonate at targetY
        engine.projectiles.clear()
        scorpion.barrageTimer = 0.01f
        engine.step(0.02f, PlayerInput())
        val mortars = engine.projectiles.filter { it.kind == ProjectileKind.BOSS_MORTAR }
        assertTrue(mortars.isNotEmpty())
        mortars.forEach {
            it.y = it.targetY - 1f
            it.vy = 400f
        }
        engine.step(0.02f, PlayerInput())
        assertTrue(engine.projectiles.none { it.kind == ProjectileKind.BOSS_MORTAR })
        assertTrue(engine.shockwaves.isNotEmpty())

        // Flame cone firing emits BOSS_FLAME jets instead of vertical laser
        scorpion.laserState = BossLaserState.FIRING
        scorpion.laserTimer = 0.5f
        scorpion.flameEmitTimer = 0.01f
        scorpion.laserTargetX = 500f
        engine.step(0.02f, PlayerInput())
        assertTrue(engine.projectiles.any { it.kind == ProjectileKind.BOSS_FLAME })
    }

    @Test
    fun `hydra carrier has no beam, fires destructible homing seekers, and drops carpet bombs`() {
        val engine = GameEngine(Random(42))
        val hydra = advanceToSectorBoss(engine, 3)
        assertEquals(BossBeamMode.NONE, hydra.beamMode)

        // Beam timer expiring does not enter TELEGRAPH/FIRING
        hydra.laserTimer = 0.01f
        engine.step(0.02f, PlayerInput())
        assertEquals(BossLaserState.IDLE, hydra.laserState)

        // Core barrage starts carpet-bombing sequence dropping BOSS_BOMB
        hydra.barrageTimer = 0.01f
        repeat(20) { engine.step(0.05f, PlayerInput()) }
        assertTrue(engine.projectiles.any { it.kind == ProjectileKind.BOSS_BOMB })

        // Turret fires BOSS_HOMING which can be shot down mid-air
        engine.projectiles.clear()
        hydra.turrets.first().fireTimer = 0.01f
        engine.step(0.02f, PlayerInput())
        val seeker = engine.projectiles.firstOrNull { it.kind == ProjectileKind.BOSS_HOMING }
        assertNotNull(seeker)

        engine.projectiles += Projectile(
            x = seeker!!.x, y = seeker.y, vx = 0f, vy = -200f,
            fromPlayer = true, kind = ProjectileKind.PLAYER_PLASMA, radius = 6f
        )
        engine.step(0.016f, PlayerInput())
        assertTrue(engine.projectiles.none { it.kind == ProjectileKind.BOSS_HOMING })
    }

    @Test
    fun `quantum phantom fires splitting crystal spears into 4 shards and uses diagonal X-beams`() {
        val engine = GameEngine(Random(43))
        val phantom = advanceToSectorBoss(engine, 4)
        assertEquals(BossBeamMode.DIAGONAL_X, phantom.beamMode)

        // Split orb shatters mid-air into 4 BOSS_SHARD daggers
        engine.projectiles.clear()
        engine.projectiles += Projectile(
            x = 500f, y = 300f, vx = 0f, vy = 260f,
            fromPlayer = false, kind = ProjectileKind.BOSS_SPLIT_ORB, radius = 9f, splitTimer = 0.01f
        )
        engine.step(0.02f, PlayerInput())
        assertTrue(engine.projectiles.none { it.kind == ProjectileKind.BOSS_SPLIT_ORB })
        assertEquals(4, engine.projectiles.count { !it.fromPlayer && it.kind == ProjectileKind.BOSS_SHARD })

        // Diagonal X-beam leaves center target pocket safe while damaging along diagonal ray
        engine.player.invulnTimer = 0f
        val startLives = engine.player.lives
        phantom.x = 500f
        phantom.y = 156f
        phantom.laserState = BossLaserState.FIRING
        phantom.laserTimer = 0.5f
        phantom.laserTargetX = 500f
        engine.player.x = 500f // center pocket between X legs
        engine.step(0.016f, PlayerInput())
        assertEquals(startLives, engine.player.lives)

        val y0 = phantom.y + phantom.height * 0.35f
        val x0R = phantom.x + 120f
        val x1L = 500f - 185f
        val t = (WorldCoords.PLAYER_Y - y0) / (WorldCoords.WORLD_H - y0)
        val rayXAtPlayer = x0R + (x1L - x0R) * t
        engine.player.x = rayXAtPlayer
        engine.step(0.016f, PlayerInput())
        assertEquals(startLives - 1, engine.player.lives)
    }

    @Test
    fun `omega overlord uses tri-overdrive beams, asymmetric turrets, and MK-II tier on level 6+`() {
        val engine = GameEngine(Random(44))
        val omega = advanceToSectorBoss(engine, 5)
        assertEquals(BossBeamMode.TRI_OVERDRIVE, omega.beamMode)

        // Outer turret (id 1) fires BOSS_BOUNCE in Phase 1; inner turret (id 2) fires BOSS_HOMING
        engine.projectiles.clear()
        omega.turrets.first { it.id == 1 }.fireTimer = 0.01f
        omega.turrets.first { it.id == 2 }.fireTimer = 0.01f
        engine.step(0.02f, PlayerInput())
        assertTrue(engine.projectiles.any { it.kind == ProjectileKind.BOSS_BOUNCE })
        assertTrue(engine.projectiles.any { it.kind == ProjectileKind.BOSS_HOMING })

        // Level 6+ boss has weaponTier >= 1 and MK-II name without forbidden trademarks
        val mk2Boss = WaveDirector.buildWave(GameMode.CAMPAIGN, 6, 4, 24, DifficultyLevel.NORMAL) { 1 }.boss!!
        assertEquals(1, mk2Boss.weaponTier)
        assertTrue(mk2Boss.name.contains("MK-II"))
        assertFalse(mk2Boss.name.contains("INVADER", ignoreCase = true))
    }

    @Test
    fun `campaign startRun supports starting directly on level 7 and yields sector clear`() {
        val engine = GameEngine(Random(45))
        engine.startRun(GameMode.CAMPAIGN, 7, PlayerProfile(autoFireEnabled = false))
        assertEquals(7, engine.sector)
        assertTrue(engine.hasClearedCampaign)

        for (w in 1 until WaveDirector.WAVES_PER_LEVEL) {
            engine.enemies.clear()
            engine.step(0.016f, PlayerInput())
            repeat(30) { engine.step(0.05f, PlayerInput()) }
        }
        val b = engine.boss!!
        assertEquals(BossArchetype.IRON_SCORPION, b.archetype)
        assertEquals(1, b.weaponTier)
        assertTrue(b.name.contains("MK-II"))
        b.turrets.forEach { it.hp = 0 }
        b.coreHp = 1
        engine.projectiles += Projectile(
            x = b.x, y = b.y, vx = 0f, vy = -10f,
            fromPlayer = true, kind = ProjectileKind.PLAYER_PLASMA, damage = 2
        )
        engine.step(0.016f, PlayerInput())
        assertEquals(GamePhase.SECTOR_CLEAR, engine.phase)
    }
}

package cz.radekvlk.voidvanguard.engine

import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.GamePhase
import cz.radekvlk.voidvanguard.model.PlayerProfile
import org.junit.Assert.assertEquals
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
}

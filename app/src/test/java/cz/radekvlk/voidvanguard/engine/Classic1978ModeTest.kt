package cz.radekvlk.voidvanguard.engine

import cz.radekvlk.voidvanguard.model.DifficultyLevel
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.GamePhase
import cz.radekvlk.voidvanguard.model.PlayerProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class Classic1978ModeTest {

    @Test
    fun `classic 1978 spawns authentic 5x11 formation with 30-20-10 scoring and descending racks`() {
        var seq = 1
        val wave1 = WaveDirector.buildWave(GameMode.CLASSIC_1978, 1, 1, 1, DifficultyLevel.NORMAL) { seq++ }
        assertEquals(55, wave1.enemies.size)
        assertEquals(11, wave1.enemies.count { it.type == EnemyType.CLASSIC_SQUID && it.type.scoreValue == 30 })
        assertEquals(22, wave1.enemies.count { it.type == EnemyType.CLASSIC_CRAB && it.type.scoreValue == 20 })
        assertEquals(22, wave1.enemies.count { it.type == EnemyType.CLASSIC_OCTOPUS && it.type.scoreValue == 10 })
        assertTrue(wave1.enemies.all { it.hp == 1 && it.frontShieldHp == 0 })

        val wave2 = WaveDirector.buildWave(GameMode.CLASSIC_1978, 1, 2, 2, DifficultyLevel.NORMAL) { seq++ }
        assertTrue(wave2.enemies.first().y > wave1.enemies.first().y)
    }

    @Test
    fun `classic 1978 enforces single player laser on screen and discrete beat-march acceleration`() {
        val engine = GameEngine(Random(42))
        engine.startRun(GameMode.CLASSIC_1978, 1, PlayerProfile(autoFireEnabled = true))
        engine.drainSoundEvents()

        // Step once: fires 1 laser + triggers muzzle flash; stepping again immediately should NOT spawn a second laser
        engine.step(0.016f, PlayerInput())
        assertEquals(1, engine.projectiles.count { it.fromPlayer })
        assertTrue(engine.player.muzzleFlashTimer > 0f)
        repeat(4) { engine.step(0.025f, PlayerInput()) }
        assertEquals(1, engine.projectiles.count { it.fromPlayer })
        assertEquals(0f, engine.player.muzzleFlashTimer, 0.001f)

        // Verify discrete step-march emits BEAT_PULSE and moves formation only on beat ticks
        val startX = engine.enemies.first().x
        repeat(20) { engine.step(0.05f, PlayerInput()) }
        val movedX = engine.enemies.first().x
        assertTrue(movedX > startX)

        // With only 1 invader left, beat cadence accelerates sharply
        val lone = engine.enemies.first()
        engine.enemies.clear()
        engine.enemies += lone
        engine.drainSoundEvents()
        var beats = 0
        repeat(15) {
            engine.step(0.03f, PlayerInput())
            beats += engine.drainSoundEvents().count { it is SoundEvent.BEAT_PULSE }
        }
        assertTrue(beats >= 3)
    }

    @Test
    fun `mid-air projectile interception destroys both shots and emits SHOT_CLASH`() {
        val engine = GameEngine(Random(7))
        engine.startRun(GameMode.CLASSIC_1978, 1, PlayerProfile(autoFireEnabled = false))
        engine.drainSoundEvents()

        engine.projectiles += Projectile(
            x = 500f, y = 500f, vx = 0f, vy = -100f,
            fromPlayer = true, kind = ProjectileKind.PLAYER_CLASSIC_LASER, radius = 5f
        )
        engine.projectiles += Projectile(
            x = 500f, y = 498f, vx = 0f, vy = 100f,
            fromPlayer = false, kind = ProjectileKind.ENEMY_SQUIGGLY, radius = 5.5f
        )

        engine.step(0.016f, PlayerInput())
        val sounds = engine.drainSoundEvents()
        assertTrue(engine.projectiles.isEmpty())
        assertTrue(SoundEvent.SHOT_CLASH in sounds)
    }

    @Test
    fun `classic 1978 awards mystery UFO 300 on 8th shot, 1UP at 1500 pts, and ends on invasion`() {
        val engine = GameEngine(Random(9))
        engine.startRun(GameMode.CLASSIC_1978, 1, PlayerProfile(autoFireEnabled = false, difficulty = DifficultyLevel.NORMAL))
        val startingLives = engine.player.lives

        // Fire 7 dummy shots far to the left edge (into top border)
        engine.player.x = WorldCoords.ARENA_LEFT + engine.player.radius
        repeat(7) {
            engine.step(0.05f, PlayerInput(manualFireHeld = true))
            repeat(25) { engine.step(0.05f, PlayerInput()) }
        }
        engine.drainSoundEvents()

        // Advance time until UFO spawns naturally (<= 20s)
        var spawnedUfo = false
        for (i in 0 until 550) {
            engine.step(0.05f, PlayerInput())
            if (engine.ufo != null) {
                spawnedUfo = true
                break
            }
        }
        assertTrue(spawnedUfo)
        val spawned = engine.ufo!!
        val spawnSounds = engine.drainSoundEvents()
        assertTrue(SoundEvent.UFO_LOOP_START in spawnSounds)

        // Move player under UFO and fire the 8th shot -> exact 300 mystery points!
        engine.player.x = spawned.x
        val scoreBeforeUfo = engine.score
        engine.step(0.016f, PlayerInput(manualFireHeld = true))
        val shot8 = engine.projectiles.first { it.fromPlayer }
        shot8.x = spawned.x
        shot8.y = spawned.y + 4f
        engine.step(0.016f, PlayerInput())
        assertEquals(300, engine.score - scoreBeforeUfo)
        val ufoKillSounds = engine.drainSoundEvents()
        assertTrue(SoundEvent.UFO_LOOP_STOP in ufoKillSounds)
        assertTrue(SoundEvent.UFO_EXPLODE in ufoKillSounds)

        // Crossing 1,500 points awards 1UP bonus cannon
        // Kill enough Squids (30 pts each) using player projectiles
        var guard = 0
        while (engine.score < 1500 && guard < 100) {
            guard++
            if (engine.enemies.isEmpty()) {
                repeat(35) { engine.step(0.05f, PlayerInput()) }
            }
            val target = engine.enemies.first()
            engine.projectiles += Projectile(
                x = target.x, y = target.y, vx = 0f, vy = -10f,
                fromPlayer = true, kind = ProjectileKind.PLAYER_CLASSIC_LASER, radius = 6f
            )
            engine.step(0.016f, PlayerInput())
        }
        assertTrue(engine.score >= 1500)
        assertEquals(startingLives + 1, engine.player.lives)

        // Invasion down to danger line triggers immediate GAME_OVER
        val invader = engine.enemies.first()
        invader.y = WorldCoords.DANGER_LINE_Y - invader.type.radius
        repeat(30) {
            if (engine.phase == GamePhase.PLAYING) {
                engine.step(0.05f, PlayerInput())
            }
        }
        assertEquals(GamePhase.GAME_OVER, engine.phase)
        assertEquals(0, engine.player.lives)
    }

    @Test
    fun `classic 1978 player hit with multiple active projectiles does not throw and clears lower enemy shots`() {
        val engine = GameEngine(Random(77))
        engine.startRun(GameMode.CLASSIC_1978, 1, PlayerProfile(autoFireEnabled = false, difficulty = DifficultyLevel.NORMAL))
        val startingLives = engine.player.lives
        engine.player.invulnTimer = 0f

        // Index 0: hits player inside updateProjectiles loop
        engine.projectiles += Projectile(
            x = engine.player.x,
            y = engine.player.y,
            vx = 0f,
            vy = 10f,
            fromPlayer = false,
            kind = ProjectileKind.ENEMY_ROLLING
        )
        // Index 1: another lower enemy shot that must be cleared cleanly via deferred mutation
        engine.projectiles += Projectile(
            x = 200f,
            y = WorldCoords.BUNKER_Y + 20f,
            vx = 0f,
            vy = 10f,
            fromPlayer = false,
            kind = ProjectileKind.ENEMY_PLUNGER
        )
        // Index 2: upper enemy shot above bunker clearing threshold -> stays active
        engine.projectiles += Projectile(
            x = 300f,
            y = WorldCoords.BUNKER_Y - 120f,
            vx = 0f,
            vy = 10f,
            fromPlayer = false,
            kind = ProjectileKind.ENEMY_SQUIGGLY
        )
        // Index 3: player laser -> stays active
        engine.projectiles += Projectile(
            x = 700f,
            y = 400f,
            vx = 0f,
            vy = -10f,
            fromPlayer = true,
            kind = ProjectileKind.PLAYER_CLASSIC_LASER
        )

        engine.step(0.016f, PlayerInput())

        assertEquals(startingLives - 1, engine.player.lives)
        assertTrue(engine.projectiles.none { !it.fromPlayer && it.y > WorldCoords.BUNKER_Y - 40f })
        assertTrue(engine.projectiles.any { !it.fromPlayer && it.kind == ProjectileKind.ENEMY_SQUIGGLY })
        assertTrue(engine.projectiles.any { it.fromPlayer && it.kind == ProjectileKind.PLAYER_CLASSIC_LASER })
    }

    @Test
    fun `classic 1978 formation descent pacing on normal stays fair and controlled over 10 seconds`() {
        val engine = GameEngine(Random(101))
        engine.startRun(GameMode.CLASSIC_1978, 1, PlayerProfile(autoFireEnabled = false, difficulty = DifficultyLevel.NORMAL))
        val initialMinY = engine.enemies.minOf { it.y }
        val initialMaxY = engine.enemies.maxOf { it.y }

        // Simulate 10 seconds (200 steps * 0.05s) without shooting
        repeat(200) {
            engine.step(0.05f, PlayerInput())
        }

        val finalMinY = engine.enemies.minOf { it.y }
        val finalMaxY = engine.enemies.maxOf { it.y }
        val verticalDrop = finalMinY - initialMinY

        assertTrue("Formation dropped too fast: $verticalDrop", verticalDrop < 40f)
        assertTrue("Formation descended too close to bunkers: $finalMaxY", finalMaxY < WorldCoords.BUNKER_Y - 100f)
        assertEquals(initialMaxY - initialMinY, finalMaxY - finalMinY, 0.1f)
    }
}

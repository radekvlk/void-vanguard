package cz.radekvlk.voidvanguard.engine

import cz.radekvlk.voidvanguard.data.ProfileMutations
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.PlayerProfile
import cz.radekvlk.voidvanguard.model.ShipChassis
import cz.radekvlk.voidvanguard.model.UpgradeType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BunkerAndWaveTest {

    @Test
    fun `bunker erodes on hit and repairs partially`() {
        val bunker = Bunker(centerX = 500f, centerY = 780f)
        val initialAlive = bunker.aliveCellsCount()
        assertTrue(initialAlive > 60)

        val hit = bunker.hitTestAndErode(500f, 780f, blastRadius = 22f, damage = 2)
        assertTrue(hit)
        val afterDamage = bunker.aliveCellsCount()
        assertTrue(afterDamage < initialAlive)

        bunker.repairFraction(0.75f)
        assertTrue(bunker.aliveCellsCount() >= afterDamage)
    }

    @Test
    fun `bunker crater scorches adjacent surviving cells and decays cleanly`() {
        val bunker = Bunker(centerX = 500f, centerY = 780f, cols = 20, rows = 13, cellSize = 5.8f, maxCellHp = 1)
        assertTrue(bunker.hitTestAndErode(500f, 760f, blastRadius = 10f, damage = 1))

        var maxScorch = 0f
        for (r in 0 until bunker.rows) {
            for (c in 0 until bunker.cols) {
                if (bunker.cellAt(r, c) > 0) {
                    maxScorch = maxOf(maxScorch, bunker.scorchAt(r, c))
                }
            }
        }
        assertTrue(maxScorch > 0.5f)

        repeat(20) { bunker.updateScorch(0.1f) }
        var remainingScorch = 0f
        for (r in 0 until bunker.rows) {
            for (c in 0 until bunker.cols) {
                remainingScorch = maxOf(remainingScorch, bunker.scorchAt(r, c))
            }
        }
        assertEquals(0f, remainingScorch, 0.001f)
    }

    @Test
    fun `bunker renderVersion and hasActiveScorch track cache invalidation cleanly`() {
        val bunker = Bunker(centerX = 500f, centerY = 780f, cols = 20, rows = 13, cellSize = 5.8f, maxCellHp = 1)
        val initialVersion = bunker.renderVersion
        assertFalse(bunker.hasActiveScorch)

        assertTrue(bunker.hitTestAndErode(500f, 760f, blastRadius = 10f, damage = 1))
        assertTrue(bunker.hasActiveScorch)
        assertEquals(initialVersion + 1, bunker.renderVersion)

        // Calling updateScorch once scorch finishes clears hasActiveScorch and bumps renderVersion once
        repeat(20) { bunker.updateScorch(0.1f) }
        assertFalse(bunker.hasActiveScorch)
        val settledVersion = bunker.renderVersion
        assertTrue(settledVersion > initialVersion + 1)

        // Further updates with no scorch do not bump renderVersion
        bunker.updateScorch(0.1f)
        assertEquals(settledVersion, bunker.renderVersion)
    }

    @Test
    fun `wave director builds wide formation and unique bosses on wave 4 of each level`() {
        var seq = 1
        val wave1 = WaveDirector.buildWave(GameMode.CAMPAIGN, 1, 1, 1) { seq++ }
        assertNull(wave1.boss)
        assertTrue(wave1.enemies.size >= 36)

        val expectedArchetypes = listOf(
            BossArchetype.CYBER_KRAKEN,
            BossArchetype.IRON_SCORPION,
            BossArchetype.HYDRA_CARRIER,
            BossArchetype.QUANTUM_PHANTOM,
            BossArchetype.OMEGA_INVADER
        )
        expectedArchetypes.forEachIndexed { idx, expected ->
            val level = idx + 1
            val bossWave = WaveDirector.buildWave(
                GameMode.CAMPAIGN,
                level,
                WaveDirector.WAVES_PER_LEVEL,
                level * WaveDirector.WAVES_PER_LEVEL
            ) { seq++ }
            assertNotNull(bossWave.boss)
            assertTrue(bossWave.enemies.isEmpty())
            assertEquals(expected, bossWave.boss!!.archetype)
        }
    }

    @Test
    fun `profile mutations purchase upgrades and unlock chassis`() {
        val richProfile = PlayerProfile(starCores = 400)
        val afterUpgrade = ProfileMutations.purchaseUpgrade(richProfile, UpgradeType.FIRE_RATE)
        assertNotNull(afterUpgrade)
        assertEquals(1, afterUpgrade!!.upgrades.fireRate)
        assertTrue(afterUpgrade.starCores < 400)

        val afterChassis = ProfileMutations.unlockOrSelectChassis(afterUpgrade, ShipChassis.PHANTOM)
        assertNotNull(afterChassis)
        assertTrue(ShipChassis.PHANTOM in afterChassis!!.unlockedChassis)
        assertEquals(ShipChassis.PHANTOM, afterChassis.selectedChassis)

        val poorProfile = PlayerProfile(starCores = 5)
        assertNull(ProfileMutations.purchaseUpgrade(poorProfile, UpgradeType.HULL_PLATING))
        assertFalse(ShipChassis.BASTION in poorProfile.unlockedChassis)
    }
}

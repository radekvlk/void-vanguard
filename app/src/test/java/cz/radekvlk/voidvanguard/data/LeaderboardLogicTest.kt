package cz.radekvlk.voidvanguard.data

import cz.radekvlk.voidvanguard.model.DifficultyLevel
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.PlayerProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeaderboardLogicTest {

    @Test
    fun `entries are sorted by score descending then wave descending and capped at 10 per mode`() {
        var list = emptyList<HighScoreEntry>()
        for (i in 1..13) {
            list = LeaderboardLogic.insertEntry(
                list,
                HighScoreEntry(
                    id = i.toLong(),
                    pilotName = "P$i",
                    score = i * 100,
                    mode = GameMode.CLASSIC_1978,
                    difficulty = DifficultyLevel.NORMAL,
                    waveReached = i,
                    sectorReached = 1,
                    timestampMs = i.toLong()
                )
            )
        }
        // Add an entry in Campaign to ensure per-mode isolation
        list = LeaderboardLogic.insertEntry(
            list,
            HighScoreEntry(
                id = 99L,
                pilotName = "CMP",
                score = 5000,
                mode = GameMode.CAMPAIGN,
                difficulty = DifficultyLevel.HARD,
                waveReached = 4,
                sectorReached = 5,
                victory = true,
                timestampMs = 99L
            )
        )

        val classic = LeaderboardLogic.entriesForMode(list, GameMode.CLASSIC_1978)
        assertEquals(10, classic.size)
        assertEquals(1300, classic.first().score)
        assertEquals(400, classic.last().score)

        val campaign = LeaderboardLogic.entriesForMode(list, GameMode.CAMPAIGN)
        assertEquals(1, campaign.size)
        assertEquals("CMP", campaign.first().pilotName)
    }

    @Test
    fun `qualifies predictedRank and isNewTopRecord handle full and partial tables`() {
        var list = emptyList<HighScoreEntry>()
        assertFalse(LeaderboardLogic.qualifies(list, GameMode.CLASSIC_1978, 0))
        assertTrue(LeaderboardLogic.qualifies(list, GameMode.CLASSIC_1978, 120))
        assertTrue(LeaderboardLogic.isNewTopRecord(list, GameMode.CLASSIC_1978, 120))
        assertEquals(1, LeaderboardLogic.predictedRank(list, GameMode.CLASSIC_1978, 120))

        for (i in 1..10) {
            list = LeaderboardLogic.insertEntry(
                list,
                HighScoreEntry(
                    id = i.toLong(),
                    pilotName = "ACE",
                    score = i * 200,
                    mode = GameMode.CLASSIC_1978,
                    difficulty = DifficultyLevel.NORMAL,
                    waveReached = 1,
                    sectorReached = 1,
                    timestampMs = i.toLong()
                )
            )
        }

        // Lowest score in full top-10 is 200
        assertFalse(LeaderboardLogic.qualifies(list, GameMode.CLASSIC_1978, 150))
        assertFalse(LeaderboardLogic.qualifies(list, GameMode.CLASSIC_1978, 200))
        assertNull(LeaderboardLogic.predictedRank(list, GameMode.CLASSIC_1978, 200))

        assertTrue(LeaderboardLogic.qualifies(list, GameMode.CLASSIC_1978, 250))
        assertEquals(10, LeaderboardLogic.predictedRank(list, GameMode.CLASSIC_1978, 250))
        assertFalse(LeaderboardLogic.isNewTopRecord(list, GameMode.CLASSIC_1978, 250))

        assertTrue(LeaderboardLogic.isNewTopRecord(list, GameMode.CLASSIC_1978, 2500))
        assertEquals(1, LeaderboardLogic.predictedRank(list, GameMode.CLASSIC_1978, 2500))
    }

    @Test
    fun `sanitizePilotName clearMode and serialize round-trip work safely`() {
        assertEquals("ACE", LeaderboardLogic.sanitizePilotName("   !!!   "))
        assertEquals("RAD-1_X", LeaderboardLogic.sanitizePilotName(" rad-1_x "))
        assertEquals("ABCDEFGH", LeaderboardLogic.sanitizePilotName("abcdefghijk"))

        val entry1 = HighScoreEntry(
            id = 1000L,
            pilotName = "rad_1",
            score = 1850,
            mode = GameMode.CLASSIC_1978,
            difficulty = DifficultyLevel.NORMAL,
            waveReached = 3,
            sectorReached = 1,
            victory = false,
            timestampMs = 1000L
        )
        val entry2 = HighScoreEntry(
            id = 2000L,
            pilotName = "END",
            score = 9200,
            mode = GameMode.ENDLESS,
            difficulty = DifficultyLevel.HARD,
            waveReached = 7,
            sectorReached = 2,
            victory = false,
            timestampMs = 2000L
        )

        val serialized = LeaderboardLogic.serialize(listOf(entry1, entry2)) + "\ncorrupt|line\n\nv1|bad|data"
        val restored = LeaderboardLogic.deserialize(serialized)
        assertEquals(2, restored.size)
        val restoredClassic = LeaderboardLogic.entriesForMode(restored, GameMode.CLASSIC_1978).single()
        assertEquals("RAD_1", restoredClassic.pilotName)
        assertEquals(1850, restoredClassic.score)

        val cleared = LeaderboardLogic.clearMode(restored, GameMode.CLASSIC_1978)
        assertTrue(LeaderboardLogic.entriesForMode(cleared, GameMode.CLASSIC_1978).isEmpty())
        assertEquals(1, LeaderboardLogic.entriesForMode(cleared, GameMode.ENDLESS).size)
    }

    @Test
    fun `migrateLegacyBestScores seeds non-zero scores when leaderboard is empty`() {
        val legacyProfile = PlayerProfile(
            classicBestScore = 640,
            campaignBestScore = 4200,
            endlessBestScore = 0,
            highestUnlockedSector = 3
        )
        val migrated = LeaderboardLogic.migrateLegacyBestScores(emptyList(), legacyProfile, 5000L)
        assertEquals(1, LeaderboardLogic.entriesForMode(migrated, GameMode.CLASSIC_1978).size)
        assertEquals(640, LeaderboardLogic.entriesForMode(migrated, GameMode.CLASSIC_1978).first().score)
        assertEquals(1, LeaderboardLogic.entriesForMode(migrated, GameMode.CAMPAIGN).size)
        assertEquals(3, LeaderboardLogic.entriesForMode(migrated, GameMode.CAMPAIGN).first().sectorReached)
        assertTrue(LeaderboardLogic.entriesForMode(migrated, GameMode.ENDLESS).isEmpty())
    }

    @Test
    fun `reconcileLocalWithProfile syncs higher profile best into non-empty leaderboard and raises lower profile best`() {
        val existing = listOf(
            HighScoreEntry(
                id = 10L,
                pilotName = "BOB",
                score = 57_000,
                mode = GameMode.CAMPAIGN,
                difficulty = DifficultyLevel.NORMAL,
                waveReached = 2,
                sectorReached = 2,
                timestampMs = 10L
            ),
            HighScoreEntry(
                id = 11L,
                pilotName = "BOB",
                score = 12_000,
                mode = GameMode.ENDLESS,
                difficulty = DifficultyLevel.NORMAL,
                waveReached = 8,
                sectorReached = 2,
                timestampMs = 11L
            )
        )
        val profile = PlayerProfile(
            lastPilotName = "BOB",
            campaignBestScore = 215_000,
            endlessBestScore = 3_000,
            highestUnlockedSector = 4
        )
        val (reconciledEntries, reconciledProfile) = LeaderboardLogic.reconcileLocalWithProfile(
            existing = existing,
            profile = profile,
            nowMs = 5000L
        )

        val campaignTop = LeaderboardLogic.entriesForMode(reconciledEntries, GameMode.CAMPAIGN).first()
        assertEquals(215_000, campaignTop.score)
        assertEquals(4, campaignTop.sectorReached)
        assertEquals(215_000, reconciledProfile.campaignBestScore)
        assertEquals(12_000, reconciledProfile.endlessBestScore)
    }

    @Test
    fun `insertEntry updates existing run entry with same id in place without duplicates`() {
        val initial = listOf(
            HighScoreEntry(
                id = 9001L,
                pilotName = "ACE",
                score = 60_000,
                mode = GameMode.CAMPAIGN,
                difficulty = DifficultyLevel.NORMAL,
                waveReached = 2,
                sectorReached = 2,
                timestampMs = 9001L
            )
        )
        val updated = LeaderboardLogic.insertEntry(
            initial,
            HighScoreEntry(
                id = 9001L,
                pilotName = "BOB",
                score = 240_000,
                mode = GameMode.CAMPAIGN,
                difficulty = DifficultyLevel.NORMAL,
                waveReached = 4,
                sectorReached = 5,
                victory = true,
                timestampMs = 9999L
            )
        )
        val campaign = LeaderboardLogic.entriesForMode(updated, GameMode.CAMPAIGN)
        assertEquals(1, campaign.size)
        assertEquals("BOB", campaign.first().pilotName)
        assertEquals(240_000, campaign.first().score)
        assertTrue(campaign.first().victory)
    }

    @Test
    fun `reconcileLocalWithProfile and recordRunOutcome preserve level 7+ unlocks without clamping to 5`() {
        val entries = listOf(
            HighScoreEntry(
                id = 700L,
                pilotName = "BOB",
                score = 856_430,
                mode = GameMode.CAMPAIGN,
                difficulty = DifficultyLevel.EASY,
                waveReached = 4,
                sectorReached = 7,
                victory = true,
                timestampMs = 700L
            )
        )
        val (_, reconciled) = LeaderboardLogic.reconcileLocalWithProfile(
            existing = entries,
            profile = PlayerProfile(highestUnlockedSector = 5, campaignBestScore = 856_430),
            nowMs = 900L
        )
        assertEquals(7, reconciled.highestUnlockedSector)

        val updated = ProfileMutations.recordRunOutcome(
            profile = reconciled,
            mode = GameMode.CAMPAIGN,
            score = 920_000,
            earnedCores = 40,
            reachedSector = 8,
            victory = true
        )
        assertEquals(8, updated.highestUnlockedSector)
    }

    @Test
    fun `easy and hard entries are isolated per difficulty so easy runs never evict hard records`() {
        var list = emptyList<HighScoreEntry>()
        for (i in 1..10) {
            list = LeaderboardLogic.insertEntry(
                list,
                HighScoreEntry(
                    id = i.toLong(),
                    pilotName = "EASY$i",
                    score = i * 100_000,
                    mode = GameMode.CAMPAIGN,
                    difficulty = DifficultyLevel.EASY,
                    waveReached = 4,
                    sectorReached = 5,
                    timestampMs = i.toLong()
                )
            )
        }
        list = LeaderboardLogic.insertEntry(
            list,
            HighScoreEntry(
                id = 500L,
                pilotName = "BOB",
                score = 45_000,
                mode = GameMode.CAMPAIGN,
                difficulty = DifficultyLevel.HARD,
                waveReached = 2,
                sectorReached = 2,
                timestampMs = 500L
            )
        )

        val easyEntries = LeaderboardLogic.entriesForMode(list, GameMode.CAMPAIGN, DifficultyLevel.EASY)
        val hardEntries = LeaderboardLogic.entriesForMode(list, GameMode.CAMPAIGN, DifficultyLevel.HARD)
        val allEntries = LeaderboardLogic.entriesForMode(list, GameMode.CAMPAIGN)

        assertEquals(10, easyEntries.size)
        assertEquals(1, hardEntries.size)
        assertEquals(45_000, hardEntries.first().score)
        assertEquals(11, allEntries.size)

        assertTrue(LeaderboardLogic.qualifies(list, GameMode.CAMPAIGN, 50_000, DifficultyLevel.HARD))
        assertEquals(1, LeaderboardLogic.predictedRank(list, GameMode.CAMPAIGN, 50_000, DifficultyLevel.HARD))
        assertTrue(LeaderboardLogic.isNewTopRecord(list, GameMode.CAMPAIGN, 50_000, DifficultyLevel.HARD))
        assertFalse(LeaderboardLogic.isNewTopRecord(list, GameMode.CAMPAIGN, 50_000, DifficultyLevel.EASY))

        val restored = LeaderboardLogic.deserialize(LeaderboardLogic.serialize(list))
        assertEquals(1, LeaderboardLogic.entriesForMode(restored, GameMode.CAMPAIGN, DifficultyLevel.HARD).size)

        val clearedHard = LeaderboardLogic.clearMode(restored, GameMode.CAMPAIGN, DifficultyLevel.HARD)
        assertTrue(LeaderboardLogic.entriesForMode(clearedHard, GameMode.CAMPAIGN, DifficultyLevel.HARD).isEmpty())
        assertEquals(10, LeaderboardLogic.entriesForMode(clearedHard, GameMode.CAMPAIGN, DifficultyLevel.EASY).size)
    }
}

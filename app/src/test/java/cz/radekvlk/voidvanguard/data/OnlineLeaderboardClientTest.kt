package cz.radekvlk.voidvanguard.data

import cz.radekvlk.voidvanguard.model.DifficultyLevel
import cz.radekvlk.voidvanguard.model.GameMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OnlineLeaderboardClientTest {

    @Test
    fun `parseScoresResponse parses multi-mode JSON, sorts properly, and ignores corrupt rows`() {
        val raw = """
            {
              "ok": true,
              "serverTimeMs": 1700000000000,
              "scores": {
                "CLASSIC_1978": [
                  {
                    "playerId": "player-aaa-1111",
                    "pilotName": "radek",
                    "score": 4200,
                    "mode": "CLASSIC_1978",
                    "difficulty": "NORMAL",
                    "waveReached": 3,
                    "sectorReached": 1,
                    "victory": false,
                    "timestampMs": 1700000000100
                  },
                  {
                    "playerId": "bad",
                    "pilotName": "SHORT",
                    "score": 999999
                  },
                  {
                    "playerId": "player-bbb-2222",
                    "pilotName": "VIPER-99!",
                    "score": 7800,
                    "mode": "CLASSIC_1978",
                    "difficulty": "HARD",
                    "waveReached": 5,
                    "sectorReached": 1,
                    "victory": false,
                    "timestampMs": 1700000000200
                  }
                ],
                "CAMPAIGN": [
                  {
                    "playerId": "player-ccc-3333",
                    "pilotName": "NOVA",
                    "score": 21500,
                    "mode": "CAMPAIGN",
                    "difficulty": "NORMAL",
                    "waveReached": 4,
                    "sectorReached": 5,
                    "victory": true,
                    "timestampMs": 1700000000300
                  }
                ],
                "ENDLESS": []
              }
            }
        """.trimIndent()

        val snapshot = OnlineLeaderboardProtocol.parseScoresResponse(raw, nowMs = 5555L)
        assertEquals(5555L, snapshot.fetchedAtMs)

        val classic = snapshot.entriesFor(GameMode.CLASSIC_1978)
        assertEquals(2, classic.size)
        assertEquals("VIPER-99", classic[0].pilotName)
        assertEquals(7800, classic[0].score)
        assertEquals(DifficultyLevel.HARD, classic[0].difficulty)
        assertEquals("RADEK", classic[1].pilotName)

        val campaign = snapshot.entriesFor(GameMode.CAMPAIGN)
        assertEquals(1, campaign.size)
        assertTrue(campaign[0].victory)
        assertEquals(5, campaign[0].sectorReached)

        assertTrue(snapshot.entriesFor(GameMode.ENDLESS).isEmpty())
    }

    @Test
    fun `buildSubmitPayload and buildRenamePayload construct valid JSON parseable by MiniJson`() {
        val entry = HighScoreEntry(
            id = 999L,
            pilotName = "  ace_1  ",
            score = 15400,
            mode = GameMode.CAMPAIGN,
            difficulty = DifficultyLevel.HARD,
            waveReached = 4,
            sectorReached = 3,
            victory = false,
            timestampMs = 1700001234567L
        )
        val submitJson = OnlineLeaderboardProtocol.buildSubmitPayload("device-id-12345678", entry)
        val submitMap = MiniJson.parse(submitJson) as Map<*, *>
        assertEquals("device-id-12345678", submitMap["playerId"])
        assertEquals("ACE_1", submitMap["pilotName"])
        assertEquals(15400L, submitMap["score"])
        assertEquals("CAMPAIGN", submitMap["mode"])
        assertEquals("HARD", submitMap["difficulty"])
        assertEquals(4L, submitMap["waveReached"])
        assertEquals(3L, submitMap["sectorReached"])
        assertEquals(false, submitMap["victory"])

        val renameJson = OnlineLeaderboardProtocol.buildRenamePayload("device-id-12345678", "nova_x")
        val renameMap = MiniJson.parse(renameJson) as Map<*, *>
        assertEquals("device-id-12345678", renameMap["playerId"])
        assertEquals("NOVA_X", renameMap["pilotName"])
    }

    @Test
    fun `parseSubmitResponse reads updated flag and rank`() {
        val raw = """
            {"ok":true,"updated":true,"rank":2,"scores":{"CLASSIC_1978":[],"CAMPAIGN":[],"ENDLESS":[]}}
        """.trimIndent()
        val result = OnlineLeaderboardProtocol.parseSubmitResponse(raw, nowMs = 1234L)
        assertTrue(result.updated)
        assertEquals(2, result.rank)

        val rawNoRank = """
            {"ok":true,"updated":false,"rank":null,"scores":{"CLASSIC_1978":[],"CAMPAIGN":[],"ENDLESS":[]}}
        """.trimIndent()
        val result2 = OnlineLeaderboardProtocol.parseSubmitResponse(rawNoRank, nowMs = 1234L)
        assertFalse(result2.updated)
        assertNull(result2.rank)
    }

    @Test
    fun `serializeCache and deserializeCache roundtrip cleanly`() {
        val snapshot = OnlineLeaderboardSnapshot(
            entriesByMode = mapOf(
                GameMode.CLASSIC_1978 to listOf(
                    OnlineScoreEntry(
                        playerId = "player-1111-aaaa",
                        pilotName = "PILOT1",
                        score = 3200,
                        mode = GameMode.CLASSIC_1978,
                        difficulty = DifficultyLevel.NORMAL,
                        waveReached = 3,
                        sectorReached = 1,
                        victory = false,
                        timestampMs = 1000L
                    )
                ),
                GameMode.CAMPAIGN to listOf(
                    OnlineScoreEntry(
                        playerId = "player-2222-bbbb",
                        pilotName = "ACE",
                        score = 19500,
                        mode = GameMode.CAMPAIGN,
                        difficulty = DifficultyLevel.HARD,
                        waveReached = 4,
                        sectorReached = 5,
                        victory = true,
                        timestampMs = 2000L
                    )
                ),
                GameMode.ENDLESS to emptyList()
            ),
            fetchedAtMs = 88888L
        )

        val serialized = OnlineLeaderboardProtocol.serializeCache(snapshot)
        val restored = OnlineLeaderboardProtocol.deserializeCache(serialized)
        assertEquals(88888L, restored.fetchedAtMs)
        assertEquals(snapshot.entriesFor(GameMode.CLASSIC_1978), restored.entriesFor(GameMode.CLASSIC_1978))
        assertEquals(snapshot.entriesFor(GameMode.CAMPAIGN), restored.entriesFor(GameMode.CAMPAIGN))
        assertTrue(restored.entriesFor(GameMode.ENDLESS).isEmpty())
    }

    @Test
    fun `level 6 plus sectorReached and high scores above 200k roundtrip without clamping to 5`() {
        val entry = HighScoreEntry(
            id = 777L,
            pilotName = "BOB",
            score = 850_000,
            mode = GameMode.CAMPAIGN,
            difficulty = DifficultyLevel.NORMAL,
            waveReached = 3,
            sectorReached = 7,
            victory = true,
            timestampMs = 1700009999000L
        )
        val payload = OnlineLeaderboardProtocol.buildSubmitPayload("player-bob-1234", entry)
        val parsedPayload = MiniJson.parse(payload) as Map<*, *>
        assertEquals(850_000L, parsedPayload["score"])
        assertEquals(7L, parsedPayload["sectorReached"])

        val rawResponse = """
            {
              "ok": true,
              "scores": {
                "CLASSIC_1978": [],
                "CAMPAIGN": [$payload],
                "ENDLESS": []
              }
            }
        """.trimIndent()
        val parsedSnapshot = OnlineLeaderboardProtocol.parseScoresResponse(rawResponse, nowMs = 9999L)
        val campaign = parsedSnapshot.entriesFor(GameMode.CAMPAIGN)
        assertEquals(1, campaign.size)
        assertEquals(7, campaign[0].sectorReached)
        assertEquals(850_000, campaign[0].score)

        val cached = OnlineLeaderboardProtocol.deserializeCache(OnlineLeaderboardProtocol.serializeCache(parsedSnapshot))
        assertEquals(7, cached.entriesFor(GameMode.CAMPAIGN)[0].sectorReached)
        assertEquals(850_000, cached.entriesFor(GameMode.CAMPAIGN)[0].score)
    }

    @Test
    fun `mergeOptimisticEntry promotes higher score to rank 1 and does not downgrade existing record`() {
        val myId = "player-me-123456"
        val otherId = "player-other-1234"
        val initial = OnlineLeaderboardSnapshot(
            entriesByMode = mapOf(
                GameMode.CAMPAIGN to listOf(
                    OnlineScoreEntry(
                        playerId = otherId,
                        pilotName = "ACE",
                        score = 150_700,
                        mode = GameMode.CAMPAIGN,
                        difficulty = DifficultyLevel.NORMAL,
                        waveReached = 4,
                        sectorReached = 1,
                        victory = false,
                        timestampMs = 1000L
                    ),
                    OnlineScoreEntry(
                        playerId = myId,
                        pilotName = "BOB",
                        score = 57_000,
                        mode = GameMode.CAMPAIGN,
                        difficulty = DifficultyLevel.NORMAL,
                        waveReached = 2,
                        sectorReached = 2,
                        victory = false,
                        timestampMs = 1000L
                    )
                )
            )
        )

        val newRecord = HighScoreEntry(
            id = 2000L,
            pilotName = "BOB",
            score = 250_000,
            mode = GameMode.CAMPAIGN,
            difficulty = DifficultyLevel.NORMAL,
            waveReached = 2,
            sectorReached = 4,
            victory = false,
            timestampMs = 2000L
        )
        val promoted = OnlineLeaderboardProtocol.mergeOptimisticEntry(initial, myId, newRecord)
        val campaignAfterPromote = promoted.entriesFor(GameMode.CAMPAIGN)
        assertEquals(2, campaignAfterPromote.size)
        assertEquals(myId, campaignAfterPromote[0].playerId)
        assertEquals(250_000, campaignAfterPromote[0].score)
        assertEquals(4, campaignAfterPromote[0].sectorReached)

        val lowerRun = newRecord.copy(id = 3000L, score = 40_000, sectorReached = 2, timestampMs = 3000L)
        val unchanged = OnlineLeaderboardProtocol.mergeOptimisticEntry(promoted, myId, lowerRun)
        val campaignAfterLower = unchanged.entriesFor(GameMode.CAMPAIGN)
        assertEquals(250_000, campaignAfterLower[0].score)
    }

    @Test
    fun `applyPendingOptimistic preserves unsynced higher scores over stale server snapshot and findHigherLocalEntriesToSync finds upgrades`() {
        val myId = "player-me-123456"
        val serverSnap = OnlineLeaderboardSnapshot(
            entriesByMode = mapOf(
                GameMode.CAMPAIGN to listOf(
                    OnlineScoreEntry(
                        playerId = myId,
                        pilotName = "BOB",
                        score = 57_000,
                        mode = GameMode.CAMPAIGN,
                        difficulty = DifficultyLevel.NORMAL,
                        waveReached = 1,
                        sectorReached = 3,
                        victory = false,
                        timestampMs = 1000L
                    )
                ),
                GameMode.CLASSIC_1978 to emptyList(),
                GameMode.ENDLESS to emptyList()
            )
        )
        val pending = listOf(
            HighScoreEntry(
                id = 500L,
                pilotName = "BOB",
                score = 215_000,
                mode = GameMode.CAMPAIGN,
                difficulty = DifficultyLevel.NORMAL,
                waveReached = 4,
                sectorReached = 5,
                victory = true,
                timestampMs = 2000L
            )
        )

        val merged = OnlineLeaderboardProtocol.applyPendingOptimistic(serverSnap, myId, pending)
        assertEquals(215_000, merged.entriesFor(GameMode.CAMPAIGN).first().score)

        val localEntries = listOf(
            HighScoreEntry(
                id = 500L,
                pilotName = "ACE",
                score = 215_000,
                mode = GameMode.CAMPAIGN,
                difficulty = DifficultyLevel.NORMAL,
                waveReached = 4,
                sectorReached = 5,
                victory = true,
                timestampMs = 2000L
            ),
            HighScoreEntry(
                id = 501L,
                pilotName = "ACE",
                score = 4_500,
                mode = GameMode.ENDLESS,
                difficulty = DifficultyLevel.NORMAL,
                waveReached = 5,
                sectorReached = 2,
                victory = false,
                timestampMs = 2001L
            )
        )
        val toSync = OnlineLeaderboardProtocol.findHigherLocalEntriesToSync(
            localEntries = localEntries,
            serverSnapshot = serverSnap,
            playerId = myId,
            pilotName = "bob"
        )
        assertEquals(2, toSync.size)
        assertTrue(toSync.all { it.pilotName == "BOB" })
        assertEquals(215_000, toSync.first { it.mode == GameMode.CAMPAIGN }.score)
        assertEquals(4_500, toSync.first { it.mode == GameMode.ENDLESS }.score)
    }

    @Test
    fun `mergeOptimisticEntry and findHigherLocalEntriesToSync keep separate records per difficulty`() {
        val myId = "player-me-123456"
        val initial = OnlineLeaderboardSnapshot(
            entriesByMode = mapOf(
                GameMode.CAMPAIGN to listOf(
                    OnlineScoreEntry(
                        playerId = myId,
                        pilotName = "BOB",
                        score = 2_205_830,
                        mode = GameMode.CAMPAIGN,
                        difficulty = DifficultyLevel.EASY,
                        waveReached = 4,
                        sectorReached = 7,
                        victory = true,
                        timestampMs = 1000L
                    )
                )
            )
        )

        val hardRun = HighScoreEntry(
            id = 2000L,
            pilotName = "bob-2",
            score = 185_000,
            mode = GameMode.CAMPAIGN,
            difficulty = DifficultyLevel.HARD,
            waveReached = 3,
            sectorReached = 3,
            victory = false,
            timestampMs = 2000L
        )
        val merged = OnlineLeaderboardProtocol.mergeOptimisticEntry(initial, myId, hardRun)
        val campaignAll = merged.entriesFor(GameMode.CAMPAIGN)
        assertEquals(2, campaignAll.size)

        val easyOnly = merged.entriesFor(GameMode.CAMPAIGN, DifficultyLevel.EASY)
        val hardOnly = merged.entriesFor(GameMode.CAMPAIGN, DifficultyLevel.HARD)
        assertEquals(1, easyOnly.size)
        assertEquals(2_205_830, easyOnly.first().score)
        assertEquals("BOB-2", easyOnly.first().pilotName)
        assertEquals(1, hardOnly.size)
        assertEquals(185_000, hardOnly.first().score)
        assertEquals("BOB-2", hardOnly.first().pilotName)

        val localEntries = listOf(
            HighScoreEntry(
                id = 100L,
                pilotName = "BOB",
                score = 2_205_830,
                mode = GameMode.CAMPAIGN,
                difficulty = DifficultyLevel.EASY,
                waveReached = 4,
                sectorReached = 7,
                victory = true,
                timestampMs = 1000L
            ),
            HighScoreEntry(
                id = 200L,
                pilotName = "BOB",
                score = 185_000,
                mode = GameMode.CAMPAIGN,
                difficulty = DifficultyLevel.HARD,
                waveReached = 3,
                sectorReached = 3,
                victory = false,
                timestampMs = 2000L
            )
        )
        val toSync = OnlineLeaderboardProtocol.findHigherLocalEntriesToSync(
            localEntries = localEntries,
            serverSnapshot = initial,
            playerId = myId,
            pilotName = "BOB"
        )
        assertEquals(1, toSync.size)
        assertEquals(DifficultyLevel.HARD, toSync.single().difficulty)
        assertEquals(185_000, toSync.single().score)
    }
}

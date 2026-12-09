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
}

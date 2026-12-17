package cz.radekvlk.voidvanguard.data

import android.content.Context
import android.content.SharedPreferences
import cz.radekvlk.voidvanguard.model.DifficultyLevel
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.PlayerProfile

data class HighScoreEntry(
    val id: Long,
    val pilotName: String,
    val score: Int,
    val mode: GameMode,
    val difficulty: DifficultyLevel,
    val waveReached: Int,
    val sectorReached: Int,
    val victory: Boolean = false,
    val timestampMs: Long = id
)

object LeaderboardLogic {
    const val MAX_ENTRIES_PER_MODE = 10

    fun sanitizePilotName(raw: String): String {
        val cleaned = raw.trim()
            .uppercase()
            .filter { it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }
            .take(8)
        return cleaned.ifEmpty { "ACE" }
    }

    fun entriesForMode(
        all: List<HighScoreEntry>,
        mode: GameMode,
        difficulty: DifficultyLevel? = null
    ): List<HighScoreEntry> {
        val limit = if (difficulty == null) {
            MAX_ENTRIES_PER_MODE * DifficultyLevel.entries.size
        } else {
            MAX_ENTRIES_PER_MODE
        }
        return all.asSequence()
            .filter { it.mode == mode && it.score > 0 && (difficulty == null || it.difficulty == difficulty) }
            .sortedWith(
                compareByDescending<HighScoreEntry> { it.score }
                    .thenByDescending { it.waveReached }
                    .thenBy { it.timestampMs }
            )
            .take(limit)
            .toList()
    }

    fun qualifies(
        all: List<HighScoreEntry>,
        mode: GameMode,
        score: Int,
        difficulty: DifficultyLevel? = null
    ): Boolean {
        if (score <= 0) return false
        val current = entriesForMode(all, mode, difficulty)
        if (current.size < MAX_ENTRIES_PER_MODE) return true
        return score > current.last().score
    }

    fun predictedRank(
        all: List<HighScoreEntry>,
        mode: GameMode,
        score: Int,
        difficulty: DifficultyLevel? = null
    ): Int? {
        if (!qualifies(all, mode, score, difficulty)) return null
        val current = entriesForMode(all, mode, difficulty)
        val betterCount = current.count { it.score >= score }
        return (betterCount + 1).coerceIn(1, MAX_ENTRIES_PER_MODE)
    }

    fun isNewTopRecord(
        all: List<HighScoreEntry>,
        mode: GameMode,
        score: Int,
        difficulty: DifficultyLevel? = null
    ): Boolean {
        if (score <= 0) return false
        val top = entriesForMode(all, mode, difficulty).firstOrNull()?.score ?: 0
        return score > top
    }

    fun insertEntry(all: List<HighScoreEntry>, entry: HighScoreEntry): List<HighScoreEntry> {
        val normalized = entry.copy(pilotName = sanitizePilotName(entry.pilotName))
        val others = all.filterNot { it.mode == normalized.mode && it.difficulty == normalized.difficulty }
        val updatedBucket = entriesForMode(
            all.filter {
                it.mode == normalized.mode &&
                    it.difficulty == normalized.difficulty &&
                    it.id != normalized.id
            } + normalized,
            normalized.mode,
            normalized.difficulty
        )
        return others + updatedBucket
    }

    fun clearMode(
        all: List<HighScoreEntry>,
        mode: GameMode,
        difficulty: DifficultyLevel? = null
    ): List<HighScoreEntry> {
        return if (difficulty == null) {
            all.filter { it.mode != mode }
        } else {
            all.filterNot { it.mode == mode && it.difficulty == difficulty }
        }
    }

    fun migrateLegacyBestScores(
        existing: List<HighScoreEntry>,
        profile: PlayerProfile,
        nowMs: Long
    ): List<HighScoreEntry> {
        if (existing.isNotEmpty()) return existing
        val seeded = mutableListOf<HighScoreEntry>()
        if (profile.classicBestScore > 0) {
            seeded += HighScoreEntry(
                id = nowMs,
                pilotName = "PILOT",
                score = profile.classicBestScore,
                mode = GameMode.CLASSIC_1978,
                difficulty = profile.difficulty,
                waveReached = 1,
                sectorReached = 1,
                timestampMs = nowMs
            )
        }
        if (profile.campaignBestScore > 0) {
            seeded += HighScoreEntry(
                id = nowMs + 1,
                pilotName = "PILOT",
                score = profile.campaignBestScore,
                mode = GameMode.CAMPAIGN,
                difficulty = profile.difficulty,
                waveReached = 1,
                sectorReached = profile.highestUnlockedSector.coerceIn(1, 999),
                timestampMs = nowMs + 1
            )
        }
        if (profile.endlessBestScore > 0) {
            seeded += HighScoreEntry(
                id = nowMs + 2,
                pilotName = "PILOT",
                score = profile.endlessBestScore,
                mode = GameMode.ENDLESS,
                difficulty = profile.difficulty,
                waveReached = 1,
                sectorReached = 1,
                timestampMs = nowMs + 2
            )
        }
        return seeded
    }

    /**
     * Reconciles per-mode local leaderboard entries with [PlayerProfile] best scores
     * so neither store can silently drift behind the other.
     */
    fun reconcileLocalWithProfile(
        existing: List<HighScoreEntry>,
        profile: PlayerProfile,
        nowMs: Long
    ): Pair<List<HighScoreEntry>, PlayerProfile> {
        var entries = existing
        var nextProfile = profile
        for (mode in GameMode.entries) {
            val profileBest = nextProfile.bestScoreFor(mode)
            val localBest = entriesForMode(entries, mode).firstOrNull()?.score ?: 0
            if (profileBest > localBest) {
                val entry = HighScoreEntry(
                    id = nowMs + mode.ordinal,
                    pilotName = sanitizePilotName(nextProfile.lastPilotName),
                    score = profileBest,
                    mode = mode,
                    difficulty = nextProfile.difficulty,
                    waveReached = 1,
                    sectorReached = if (mode == GameMode.CAMPAIGN) nextProfile.highestUnlockedSector.coerceIn(1, 999) else 1,
                    victory = false,
                    timestampMs = nowMs + mode.ordinal
                )
                entries = insertEntry(entries, entry)
            } else if (localBest > profileBest) {
                nextProfile = when (mode) {
                    GameMode.CLASSIC_1978 -> nextProfile.copy(classicBestScore = localBest)
                    GameMode.CAMPAIGN -> nextProfile.copy(campaignBestScore = localBest)
                    GameMode.ENDLESS -> nextProfile.copy(endlessBestScore = localBest)
                }
            }
        }
        val highestCampaignSector = entries.asSequence()
            .filter { it.mode == GameMode.CAMPAIGN }
            .maxOfOrNull { it.sectorReached } ?: 1
        if (highestCampaignSector > nextProfile.highestUnlockedSector) {
            nextProfile = nextProfile.copy(highestUnlockedSector = highestCampaignSector.coerceIn(1, 999))
        }
        return entries to nextProfile
    }

    fun serialize(entries: List<HighScoreEntry>): String {
        return entries.joinToString("\n") { e ->
            listOf(
                "v1",
                e.id.toString(),
                sanitizePilotName(e.pilotName),
                e.score.coerceAtLeast(0).toString(),
                e.mode.name,
                e.difficulty.name,
                e.waveReached.coerceAtLeast(1).toString(),
                e.sectorReached.coerceAtLeast(1).toString(),
                e.victory.toString(),
                e.timestampMs.toString()
            ).joinToString("|")
        }
    }

    fun deserialize(raw: String): List<HighScoreEntry> {
        if (raw.isBlank()) return emptyList()
        val parsed = mutableListOf<HighScoreEntry>()
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val parts = trimmed.split('|')
            if (parts.size < 10 || parts[0] != "v1") continue
            val entry = runCatching {
                val id = parts[1].toLong()
                val pilot = sanitizePilotName(parts[2])
                val score = parts[3].toInt()
                val mode = GameMode.valueOf(parts[4])
                val difficulty = DifficultyLevel.valueOf(parts[5])
                val wave = parts[6].toInt().coerceAtLeast(1)
                val sector = parts[7].toInt().coerceAtLeast(1)
                val victory = parts[8].toBooleanStrict()
                val timestamp = parts[9].toLong()
                if (score <= 0) return@runCatching null
                HighScoreEntry(
                    id = id,
                    pilotName = pilot,
                    score = score,
                    mode = mode,
                    difficulty = difficulty,
                    waveReached = wave,
                    sectorReached = sector,
                    victory = victory,
                    timestampMs = timestamp
                )
            }.getOrNull()
            if (entry != null) parsed += entry
        }
        return GameMode.entries.flatMap { mode ->
            DifficultyLevel.entries.flatMap { difficulty ->
                entriesForMode(parsed, mode, difficulty)
            }
        }
    }
}

interface LeaderboardStore {
    fun loadAll(): List<HighScoreEntry>
    fun saveAll(entries: List<HighScoreEntry>)
}

class SharedPreferencesLeaderboardRepository(context: Context) : LeaderboardStore {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun loadAll(): List<HighScoreEntry> {
        val raw = prefs.getString(KEY_ENTRIES, "") ?: ""
        return LeaderboardLogic.deserialize(raw)
    }

    override fun saveAll(entries: List<HighScoreEntry>) {
        saveAll(entries, commitSync = false)
    }

    fun saveAll(entries: List<HighScoreEntry>, commitSync: Boolean) {
        val normalized = GameMode.entries.flatMap { mode ->
            DifficultyLevel.entries.flatMap { difficulty ->
                LeaderboardLogic.entriesForMode(entries, mode, difficulty)
            }
        }
        val editor = prefs.edit()
            .putString(KEY_ENTRIES, LeaderboardLogic.serialize(normalized))
        if (commitSync) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    companion object {
        private const val PREFS_NAME = "void_vanguard_leaderboard"
        private const val KEY_ENTRIES = "entries_v1"
    }
}

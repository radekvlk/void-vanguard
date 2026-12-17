package cz.radekvlk.voidvanguard.data

import android.content.Context
import android.content.SharedPreferences
import cz.radekvlk.voidvanguard.BuildConfig
import cz.radekvlk.voidvanguard.model.DifficultyLevel
import cz.radekvlk.voidvanguard.model.GameMode
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID

data class OnlineScoreEntry(
    val playerId: String,
    val pilotName: String,
    val score: Int,
    val mode: GameMode,
    val difficulty: DifficultyLevel,
    val waveReached: Int,
    val sectorReached: Int,
    val victory: Boolean,
    val timestampMs: Long
) {
    fun toHighScoreEntry(localId: Long = timestampMs): HighScoreEntry = HighScoreEntry(
        id = localId,
        pilotName = pilotName,
        score = score,
        mode = mode,
        difficulty = difficulty,
        waveReached = waveReached,
        sectorReached = sectorReached,
        victory = victory,
        timestampMs = timestampMs
    )
}

data class OnlineLeaderboardSnapshot(
    val entriesByMode: Map<GameMode, List<OnlineScoreEntry>> = emptyMap(),
    val fetchedAtMs: Long = 0L
) {
    fun entriesFor(mode: GameMode, difficulty: DifficultyLevel? = null): List<OnlineScoreEntry> {
        val base = entriesByMode[mode].orEmpty()
        return if (difficulty == null) base else base.filter { it.difficulty == difficulty }
    }
}

data class OnlineSubmitResult(
    val updated: Boolean,
    val rank: Int?,
    val snapshot: OnlineLeaderboardSnapshot
)

enum class OnlineSyncStatus {
    IDLE,
    SYNCING,
    ONLINE,
    OFFLINE
}

object OnlineLeaderboardProtocol {
    const val DEFAULT_BASE_URL = "https://voidvanguard.129-159-199-51.sslip.io"
    const val MAX_ONLINE_ENTRIES_PER_MODE = 150
    private val PLAYER_ID_REGEX = Regex("^[A-Za-z0-9_-]{8,64}$")

    fun isValidPlayerId(raw: String): Boolean = PLAYER_ID_REGEX.matches(raw)

    fun sanitizePlayerId(raw: String): String {
        val cleaned = raw.trim().filter {
            it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it == '-' || it == '_'
        }.take(64)
        return if (cleaned.length >= 8) cleaned else UUID.randomUUID().toString()
    }

    fun buildSubmitPayload(playerId: String, entry: HighScoreEntry): String {
        val cleanId = sanitizePlayerId(playerId)
        val cleanName = LeaderboardLogic.sanitizePilotName(entry.pilotName)
        return buildString {
            append('{')
            append("\"playerId\":\"").append(escapeJson(cleanId)).append("\",")
            append("\"pilotName\":\"").append(escapeJson(cleanName)).append("\",")
            append("\"score\":").append(entry.score.coerceAtLeast(1)).append(',')
            append("\"mode\":\"").append(entry.mode.name).append("\",")
            append("\"difficulty\":\"").append(entry.difficulty.name).append("\",")
            append("\"waveReached\":").append(entry.waveReached.coerceAtLeast(1)).append(',')
            append("\"sectorReached\":").append(entry.sectorReached.coerceIn(1, 999)).append(',')
            append("\"victory\":").append(entry.victory).append(',')
            append("\"timestampMs\":").append(entry.timestampMs.coerceAtLeast(1L))
            append('}')
        }
    }

    fun buildRenamePayload(playerId: String, pilotName: String): String {
        val cleanId = sanitizePlayerId(playerId)
        val cleanName = LeaderboardLogic.sanitizePilotName(pilotName)
        return "{\"playerId\":\"${escapeJson(cleanId)}\",\"pilotName\":\"${escapeJson(cleanName)}\"}"
    }

    fun parseScoresResponse(
        rawJson: String,
        nowMs: Long = System.currentTimeMillis()
    ): OnlineLeaderboardSnapshot {
        val root = MiniJson.parse(rawJson) as? Map<*, *>
            ?: throw IllegalArgumentException("Invalid JSON root")
        if (root["ok"] != true) {
            throw IllegalStateException((root["error"] as? String) ?: "Server returned error")
        }
        val scoresObj = root["scores"] as? Map<*, *> ?: emptyMap<String, Any?>()
        val parsed = parseScoresMap(scoresObj)
        return OnlineLeaderboardSnapshot(entriesByMode = parsed, fetchedAtMs = nowMs)
    }

    fun parseSubmitResponse(
        rawJson: String,
        nowMs: Long = System.currentTimeMillis()
    ): OnlineSubmitResult {
        val root = MiniJson.parse(rawJson) as? Map<*, *>
            ?: throw IllegalArgumentException("Invalid JSON root")
        if (root["ok"] != true) {
            throw IllegalStateException((root["error"] as? String) ?: "Server returned error")
        }
        val updated = root["updated"] == true
        val rank = (root["rank"] as? Number)?.toInt()?.takeIf { it > 0 }
        val scoresObj = root["scores"] as? Map<*, *> ?: emptyMap<String, Any?>()
        val snapshot = OnlineLeaderboardSnapshot(
            entriesByMode = parseScoresMap(scoresObj),
            fetchedAtMs = nowMs
        )
        return OnlineSubmitResult(updated = updated, rank = rank, snapshot = snapshot)
    }

    fun sortAndLimit(entries: List<OnlineScoreEntry>, limit: Int = MAX_ONLINE_ENTRIES_PER_MODE): List<OnlineScoreEntry> {
        return entries.asSequence()
            .filter { it.score > 0 }
            .sortedWith(
                compareByDescending<OnlineScoreEntry> { it.score }
                    .thenByDescending { it.waveReached }
                    .thenBy { it.timestampMs }
            )
            .take(limit)
            .toList()
    }

    /**
     * Merges a newly submitted score for [playerId] optimistically into [snapshot]
     * so UI boards reflect new high scores immediately before network sync finishes.
     */
    fun mergeOptimisticEntry(
        snapshot: OnlineLeaderboardSnapshot,
        playerId: String,
        entry: HighScoreEntry
    ): OnlineLeaderboardSnapshot {
        if (entry.score <= 0) return snapshot
        val cleanId = sanitizePlayerId(playerId)
        val cleanName = LeaderboardLogic.sanitizePilotName(entry.pilotName)
        val cleanSector = entry.sectorReached.coerceIn(1, 999)
        val cleanWave = entry.waveReached.coerceAtLeast(1)

        val updatedByMode = linkedMapOf<GameMode, List<OnlineScoreEntry>>()
        for (mode in GameMode.entries) {
            val renamed = snapshot.entriesFor(mode).map { row ->
                if (row.playerId == cleanId) row.copy(pilotName = cleanName) else row
            }
            if (mode == entry.mode) {
                val existing = renamed.firstOrNull {
                    it.playerId == cleanId && it.difficulty == entry.difficulty
                }
                val shouldReplace = existing == null ||
                    entry.score > existing.score ||
                    (entry.score == existing.score && cleanWave > existing.waveReached)
                val nextList = if (shouldReplace) {
                    val candidate = OnlineScoreEntry(
                        playerId = cleanId,
                        pilotName = cleanName,
                        score = entry.score,
                        mode = entry.mode,
                        difficulty = entry.difficulty,
                        waveReached = cleanWave,
                        sectorReached = cleanSector,
                        victory = entry.victory,
                        timestampMs = entry.timestampMs
                    )
                    sortAndLimit(
                        renamed.filterNot {
                            it.playerId == cleanId && it.difficulty == entry.difficulty
                        } + candidate
                    )
                } else {
                    sortAndLimit(renamed)
                }
                updatedByMode[mode] = nextList
            } else {
                updatedByMode[mode] = sortAndLimit(renamed)
            }
        }
        return snapshot.copy(entriesByMode = updatedByMode)
    }

    /**
     * Folds any unsynced [pending] entries onto [snapshot] so stale server fetches never hide
     * higher local runs waiting to upload.
     */
    fun applyPendingOptimistic(
        snapshot: OnlineLeaderboardSnapshot,
        playerId: String,
        pending: List<HighScoreEntry>
    ): OnlineLeaderboardSnapshot {
        var acc = snapshot
        for (entry in pending) {
            acc = mergeOptimisticEntry(acc, playerId, entry)
        }
        return acc
    }

    /**
     * Returns local top entries per (mode, difficulty) that beat the player's record in [serverSnapshot].
     */
    fun findHigherLocalEntriesToSync(
        localEntries: List<HighScoreEntry>,
        serverSnapshot: OnlineLeaderboardSnapshot,
        playerId: String,
        pilotName: String
    ): List<HighScoreEntry> {
        val cleanId = sanitizePlayerId(playerId)
        val cleanName = LeaderboardLogic.sanitizePilotName(pilotName)
        val toSync = mutableListOf<HighScoreEntry>()
        for (mode in GameMode.entries) {
            for (difficulty in DifficultyLevel.entries) {
                val bestLocal = LeaderboardLogic.entriesForMode(localEntries, mode, difficulty).firstOrNull()
                    ?: continue
                val existingOnline = serverSnapshot.entriesFor(mode).firstOrNull {
                    it.playerId == cleanId && it.difficulty == difficulty
                }
                if (existingOnline == null ||
                    bestLocal.score > existingOnline.score ||
                    (bestLocal.score == existingOnline.score && bestLocal.waveReached > existingOnline.waveReached)
                ) {
                    toSync += bestLocal.copy(pilotName = cleanName)
                }
            }
        }
        return toSync
    }

    fun serializeCache(snapshot: OnlineLeaderboardSnapshot): String {
        return buildString {
            append("fetched|").append(snapshot.fetchedAtMs).append('\n')
            for (mode in GameMode.entries) {
                for (e in snapshot.entriesFor(mode)) {
                    append("v1|")
                        .append(e.playerId.replace("|", "")).append('|')
                        .append(LeaderboardLogic.sanitizePilotName(e.pilotName)).append('|')
                        .append(e.score.coerceAtLeast(1)).append('|')
                        .append(e.mode.name).append('|')
                        .append(e.difficulty.name).append('|')
                        .append(e.waveReached.coerceAtLeast(1)).append('|')
                        .append(e.sectorReached.coerceIn(1, 999)).append('|')
                        .append(e.victory).append('|')
                        .append(e.timestampMs)
                        .append('\n')
                }
            }
        }.trimEnd()
    }

    fun deserializeCache(raw: String): OnlineLeaderboardSnapshot {
        if (raw.isBlank()) return OnlineLeaderboardSnapshot()
        var fetchedAtMs = 0L
        val byMode = linkedMapOf<GameMode, MutableList<OnlineScoreEntry>>()
        for (mode in GameMode.entries) {
            byMode[mode] = mutableListOf()
        }
        for (line in raw.lineSequence()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            val parts = trimmed.split('|')
            if (parts.size >= 2 && parts[0] == "fetched") {
                fetchedAtMs = parts[1].toLongOrNull() ?: 0L
                continue
            }
            if (parts.size < 10 || parts[0] != "v1") continue
            val entry = runCatching {
                val playerId = parts[1].trim()
                if (!isValidPlayerId(playerId)) return@runCatching null
                val pilot = LeaderboardLogic.sanitizePilotName(parts[2])
                val score = parts[3].toInt()
                if (score <= 0) return@runCatching null
                val mode = GameMode.valueOf(parts[4])
                val difficulty = DifficultyLevel.valueOf(parts[5])
                val wave = parts[6].toInt().coerceAtLeast(1)
                val sector = parts[7].toInt().coerceIn(1, 999)
                val victory = parts[8].toBooleanStrict()
                val ts = parts[9].toLong()
                OnlineScoreEntry(
                    playerId = playerId,
                    pilotName = pilot,
                    score = score,
                    mode = mode,
                    difficulty = difficulty,
                    waveReached = wave,
                    sectorReached = sector,
                    victory = victory,
                    timestampMs = ts
                )
            }.getOrNull()
            if (entry != null) {
                byMode[entry.mode]?.add(entry)
            }
        }
        val normalized = GameMode.entries.associateWith { mode ->
            sortAndLimit(byMode[mode].orEmpty())
        }
        return OnlineLeaderboardSnapshot(entriesByMode = normalized, fetchedAtMs = fetchedAtMs)
    }

    private fun parseScoresMap(scoresObj: Map<*, *>): Map<GameMode, List<OnlineScoreEntry>> {
        val result = linkedMapOf<GameMode, List<OnlineScoreEntry>>()
        for (mode in GameMode.entries) {
            val rawList = scoresObj[mode.name] as? List<*> ?: emptyList<Any?>()
            val parsedList = rawList.mapNotNull { item ->
                val obj = item as? Map<*, *> ?: return@mapNotNull null
                parseEntryObject(obj, fallbackMode = mode)
            }
            result[mode] = sortAndLimit(parsedList)
        }
        return result
    }

    private fun parseEntryObject(obj: Map<*, *>, fallbackMode: GameMode): OnlineScoreEntry? {
        return runCatching {
            val playerId = (obj["playerId"] as? String)?.trim() ?: return null
            if (!isValidPlayerId(playerId)) return null
            val pilotName = LeaderboardLogic.sanitizePilotName((obj["pilotName"] as? String) ?: "ACE")
            val score = (obj["score"] as? Number)?.toInt() ?: return null
            if (score <= 0) return null
            val modeStr = obj["mode"] as? String
            val mode = if (modeStr != null) GameMode.valueOf(modeStr) else fallbackMode
            val diffStr = obj["difficulty"] as? String ?: DifficultyLevel.NORMAL.name
            val difficulty = runCatching { DifficultyLevel.valueOf(diffStr) }.getOrDefault(DifficultyLevel.NORMAL)
            val wave = ((obj["waveReached"] as? Number)?.toInt() ?: 1).coerceAtLeast(1)
            val sector = ((obj["sectorReached"] as? Number)?.toInt() ?: 1).coerceIn(1, 999)
            val victory = (obj["victory"] as? Boolean) ?: false
            val ts = (obj["timestampMs"] as? Number)?.toLong() ?: 0L
            OnlineScoreEntry(
                playerId = playerId,
                pilotName = pilotName,
                score = score,
                mode = mode,
                difficulty = difficulty,
                waveReached = wave,
                sectorReached = sector,
                victory = victory,
                timestampMs = ts
            )
        }.getOrNull()
    }

    private fun escapeJson(raw: String): String {
        val sb = StringBuilder(raw.length + 8)
        for (ch in raw) {
            when (ch) {
                '\\' -> sb.append("\\\\")
                '"' -> sb.append("\\\"")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (ch.code >= 0x20) sb.append(ch)
            }
        }
        return sb.toString()
    }
}

class OnlineLeaderboardClient(
    private val baseUrl: String = OnlineLeaderboardProtocol.DEFAULT_BASE_URL
) {
    fun fetchAllScores(): Result<OnlineLeaderboardSnapshot> = runCatching {
        val body = requestJson(path = "/api/scores", method = "GET", payload = null)
        OnlineLeaderboardProtocol.parseScoresResponse(body)
    }

    fun submitScore(playerId: String, entry: HighScoreEntry): Result<OnlineSubmitResult> = runCatching {
        val payload = OnlineLeaderboardProtocol.buildSubmitPayload(playerId, entry)
        val body = requestJson(path = "/api/scores", method = "POST", payload = payload)
        OnlineLeaderboardProtocol.parseSubmitResponse(body)
    }

    fun renamePilot(playerId: String, pilotName: String): Result<OnlineLeaderboardSnapshot> = runCatching {
        val payload = OnlineLeaderboardProtocol.buildRenamePayload(playerId, pilotName)
        val body = requestJson(path = "/api/profile/rename", method = "POST", payload = payload)
        OnlineLeaderboardProtocol.parseScoresResponse(body)
    }

    private fun requestJson(path: String, method: String, payload: String?): String {
        val conn = (URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            useCaches = false
            connectTimeout = 6000
            readTimeout = 6000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Cache-Control", "no-cache")
            setRequestProperty("User-Agent", "VoidVanguard-Android/${BuildConfig.VERSION_NAME}")
            if (payload != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        try {
            if (payload != null) {
                conn.outputStream.use { out ->
                    out.write(payload.toByteArray(Charsets.UTF_8))
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code: $body")
            }
            return body
        } finally {
            conn.disconnect()
        }
    }
}

class SharedPreferencesOnlineLeaderboardCache(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getOrCreatePlayerId(): String {
        val existing = prefs.getString(KEY_PLAYER_ID, null)
        if (existing != null && OnlineLeaderboardProtocol.isValidPlayerId(existing)) {
            return existing
        }
        val created = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_PLAYER_ID, created).apply()
        return created
    }

    fun loadCachedSnapshot(): OnlineLeaderboardSnapshot {
        val raw = prefs.getString(KEY_CACHED_SNAPSHOT, "") ?: ""
        return OnlineLeaderboardProtocol.deserializeCache(raw)
    }

    fun saveCachedSnapshot(snapshot: OnlineLeaderboardSnapshot, commitSync: Boolean = false) {
        val editor = prefs.edit()
            .putString(KEY_CACHED_SNAPSHOT, OnlineLeaderboardProtocol.serializeCache(snapshot))
        if (commitSync) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    fun loadPendingSubmissions(): List<HighScoreEntry> {
        val raw = prefs.getString(KEY_PENDING_SUBMISSIONS, "") ?: ""
        return LeaderboardLogic.deserialize(raw)
    }

    fun enqueuePendingSubmission(entry: HighScoreEntry, commitSync: Boolean = false) {
        val current = loadPendingSubmissions().filterNot {
            it.mode == entry.mode && it.difficulty == entry.difficulty && it.score <= entry.score
        }
        val existingSameBucket = current.firstOrNull {
            it.mode == entry.mode && it.difficulty == entry.difficulty
        }
        if (existingSameBucket != null && existingSameBucket.score > entry.score) {
            return
        }
        val updated = current.filterNot {
            it.mode == entry.mode && it.difficulty == entry.difficulty
        } + entry
        val editor = prefs.edit()
            .putString(KEY_PENDING_SUBMISSIONS, LeaderboardLogic.serialize(updated))
        if (commitSync) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    fun removePendingSubmission(mode: GameMode, difficulty: DifficultyLevel, submittedScore: Int) {
        val current = loadPendingSubmissions()
        val remaining = current.filterNot {
            it.mode == mode && it.difficulty == difficulty && it.score <= submittedScore
        }
        prefs.edit()
            .putString(KEY_PENDING_SUBMISSIONS, LeaderboardLogic.serialize(remaining))
            .apply()
    }

    companion object {
        private const val PREFS_NAME = "void_vanguard_online_leaderboard"
        private const val KEY_PLAYER_ID = "player_id_v1"
        private const val KEY_CACHED_SNAPSHOT = "cached_snapshot_v1"
        private const val KEY_PENDING_SUBMISSIONS = "pending_submissions_v1"
    }
}

internal object MiniJson {
    fun parse(input: String): Any? = Parser(input).parseValue()

    private class Parser(private val s: String) {
        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= s.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (val ch = s[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected character '$ch' at $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            skipWhitespace()
            val map = linkedMapOf<String, Any?>()
            if (pos < s.length && s[pos] == '}') {
                pos++
                return map
            }
            while (pos < s.length) {
                skipWhitespace()
                if (pos >= s.length || s[pos] != '"') {
                    throw IllegalArgumentException("Expected string key at $pos")
                }
                val key = parseString()
                skipWhitespace()
                if (pos >= s.length || s[pos] != ':') {
                    throw IllegalArgumentException("Expected ':' at $pos")
                }
                pos++
                map[key] = parseValue()
                skipWhitespace()
                if (pos < s.length && s[pos] == ',') {
                    pos++
                    continue
                }
                if (pos < s.length && s[pos] == '}') {
                    pos++
                    return map
                }
                throw IllegalArgumentException("Expected ',' or '}' at $pos")
            }
            throw IllegalArgumentException("Unterminated object")
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            skipWhitespace()
            val list = mutableListOf<Any?>()
            if (pos < s.length && s[pos] == ']') {
                pos++
                return list
            }
            while (pos < s.length) {
                list.add(parseValue())
                skipWhitespace()
                if (pos < s.length && s[pos] == ',') {
                    pos++
                    continue
                }
                if (pos < s.length && s[pos] == ']') {
                    pos++
                    return list
                }
                throw IllegalArgumentException("Expected ',' or ']' at $pos")
            }
            throw IllegalArgumentException("Unterminated array")
        }

        private fun parseString(): String {
            pos++ // opening '"'
            val sb = StringBuilder()
            while (pos < s.length) {
                val ch = s[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= s.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = s[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > s.length) throw IllegalArgumentException("Bad unicode escape")
                                val hex = s.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Invalid escape \\$esc")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (s[pos] == '-') pos++
            while (pos < s.length && s[pos] in '0'..'9') pos++
            var isFloat = false
            if (pos < s.length && s[pos] == '.') {
                isFloat = true
                pos++
                while (pos < s.length && s[pos] in '0'..'9') pos++
            }
            if (pos < s.length && (s[pos] == 'e' || s[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) pos++
                while (pos < s.length && s[pos] in '0'..'9') pos++
            }
            val token = s.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }

        private fun parseLiteral(literal: String, value: Any?): Any? {
            if (!s.startsWith(literal, pos)) {
                throw IllegalArgumentException("Expected $literal at $pos")
            }
            pos += literal.length
            return value
        }

        private fun skipWhitespace() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }
    }
}

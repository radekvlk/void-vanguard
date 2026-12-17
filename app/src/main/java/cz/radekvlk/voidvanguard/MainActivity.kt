package cz.radekvlk.voidvanguard

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cz.radekvlk.voidvanguard.audio.BackgroundMusicPlayer
import cz.radekvlk.voidvanguard.audio.MusicTrack
import cz.radekvlk.voidvanguard.audio.SynthAudioEngine
import cz.radekvlk.voidvanguard.data.FreezeWatchdog
import cz.radekvlk.voidvanguard.data.HighScoreEntry
import cz.radekvlk.voidvanguard.data.LeaderboardLogic
import cz.radekvlk.voidvanguard.data.OnlineLeaderboardClient
import cz.radekvlk.voidvanguard.data.OnlineLeaderboardProtocol
import cz.radekvlk.voidvanguard.data.OnlineLeaderboardSnapshot
import cz.radekvlk.voidvanguard.data.OnlineSyncStatus
import cz.radekvlk.voidvanguard.data.ProfileMutations
import cz.radekvlk.voidvanguard.data.SharedPreferencesLeaderboardRepository
import cz.radekvlk.voidvanguard.data.SharedPreferencesOnlineLeaderboardCache
import cz.radekvlk.voidvanguard.data.SharedPreferencesProfileRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import cz.radekvlk.voidvanguard.engine.GameEngine
import cz.radekvlk.voidvanguard.haptics.HapticController
import cz.radekvlk.voidvanguard.model.DifficultyLevel
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.GamePhase
import cz.radekvlk.voidvanguard.ui.CockpitGameScreen
import cz.radekvlk.voidvanguard.ui.FreezeReportDialog
import cz.radekvlk.voidvanguard.ui.HangarScreen
import cz.radekvlk.voidvanguard.ui.LeaderboardScreen
import cz.radekvlk.voidvanguard.ui.OtaUpdateHost
import cz.radekvlk.voidvanguard.ui.SettingsOverlay
import cz.radekvlk.voidvanguard.ui.TitleScreen
import cz.radekvlk.voidvanguard.ui.rememberFoldLayoutInfo
import cz.radekvlk.voidvanguard.ui.theme.VoidVanguardTheme

private enum class AppScreen {
    TITLE,
    PLAYING,
    HANGAR,
    LEADERBOARD
}

class MainActivity : ComponentActivity() {

    private lateinit var profileRepo: SharedPreferencesProfileRepository
    private lateinit var leaderboardRepo: SharedPreferencesLeaderboardRepository
    private lateinit var onlineCache: SharedPreferencesOnlineLeaderboardCache
    private val onlineClient = OnlineLeaderboardClient()
    private lateinit var audioEngine: SynthAudioEngine
    private lateinit var musicPlayer: BackgroundMusicPlayer
    private lateinit var hapticController: HapticController
    private lateinit var freezeWatchdog: FreezeWatchdog
    private val gameEngine = GameEngine()
    private var persistOnBackground: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureImmersive120HzWindow()

        profileRepo = SharedPreferencesProfileRepository(this)
        leaderboardRepo = SharedPreferencesLeaderboardRepository(this)
        onlineCache = SharedPreferencesOnlineLeaderboardCache(this)
        audioEngine = SynthAudioEngine(this)
        musicPlayer = BackgroundMusicPlayer(this)
        hapticController = HapticController(this)
        freezeWatchdog = FreezeWatchdog(this)

        val loadedProfile = profileRepo.load()
        val loadedEntries = leaderboardRepo.loadAll()
        val migratedEntries = LeaderboardLogic.migrateLegacyBestScores(
            existing = loadedEntries,
            profile = loadedProfile,
            nowMs = System.currentTimeMillis()
        )
        val (initialLeaderboard, initialProfile) = LeaderboardLogic.reconcileLocalWithProfile(
            existing = migratedEntries,
            profile = loadedProfile,
            nowMs = System.currentTimeMillis()
        )
        if (initialLeaderboard != loadedEntries && initialLeaderboard.isNotEmpty()) {
            leaderboardRepo.saveAll(initialLeaderboard)
        }
        if (initialProfile != loadedProfile) {
            profileRepo.save(initialProfile)
        }

        audioEngine.enabled = initialProfile.sfxEnabled
        audioEngine.musicActive = initialProfile.musicEnabled
        musicPlayer.enabled = initialProfile.musicEnabled
        hapticController.enabled = initialProfile.hapticsEnabled

        setContent {
            var profile by remember { mutableStateOf(initialProfile) }
            var leaderboardEntries by remember { mutableStateOf(initialLeaderboard) }
            val playerId = remember { onlineCache.getOrCreatePlayerId() }
            var onlineSnapshot by remember { mutableStateOf(onlineCache.loadCachedSnapshot()) }
            var onlineStatus by remember { mutableStateOf(OnlineSyncStatus.IDLE) }
            var lastOnlineRank by remember { mutableStateOf<Int?>(null) }
            var screen by remember { mutableStateOf(AppScreen.TITLE) }
            var leaderboardInitialMode by remember { mutableStateOf(GameMode.CLASSIC_1978) }
            var leaderboardInitialDifficulty by remember { mutableStateOf<DifficultyLevel?>(null) }
            var hasSavedHighScore by remember { mutableStateOf(false) }
            var savedHighScoreId by remember { mutableStateOf<Long?>(null) }
            var currentRunEntryId by remember { mutableStateOf(0L) }
            var lastSavedRunScore by remember { mutableIntStateOf(0) }
            var lastSavedPilotName by remember { mutableStateOf<String?>(null) }
            var bankedRunStarCores by remember { mutableIntStateOf(0) }
            var topRecordAtRunStart by remember { mutableIntStateOf(0) }
            var showSettings by remember { mutableStateOf(false) }
            var showUpdateDialog by remember { mutableStateOf(false) }
            var gamePhase by remember { mutableStateOf(GamePhase.TITLE) }
            var freezeReportToShow by remember {
                mutableStateOf<Pair<String, Boolean>?>(
                    if (FreezeWatchdog.hasUnreadReport(this)) {
                        FreezeWatchdog.buildCombinedDiagnosticReport(this) to true
                    } else {
                        null
                    }
                )
            }
            val lifecycleOwner = LocalLifecycleOwner.current
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME &&
                        freezeReportToShow == null &&
                        FreezeWatchdog.hasUnreadReport(this@MainActivity)
                    ) {
                        freezeReportToShow = FreezeWatchdog.buildCombinedDiagnosticReport(this@MainActivity) to true
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }
            var lastMode by remember { mutableStateOf(GameMode.CLASSIC_1978) }
            var lastStartSector by remember { mutableIntStateOf(1) }

            val foldInfo = rememberFoldLayoutInfo(this)
            val coroutineScope = rememberCoroutineScope()

            val updateProfile: (cz.radekvlk.voidvanguard.model.PlayerProfile) -> Unit = { updated ->
                profile = updated
                profileRepo.save(updated, commitSync = false)
                audioEngine.enabled = updated.sfxEnabled
                audioEngine.musicActive = updated.musicEnabled
                musicPlayer.enabled = updated.musicEnabled
                hapticController.enabled = updated.hapticsEnabled
                gameEngine.updateProfile(updated)
            }

            LaunchedEffect(screen, gamePhase, showSettings, showUpdateDialog) {
                val track = if (screen == AppScreen.PLAYING) {
                    MusicTrack.ACTION_THEME
                } else {
                    MusicTrack.MENU_AMBIENT
                }
                musicPlayer.setTrack(track)
                val shouldDuck = showSettings || showUpdateDialog ||
                    (screen == AppScreen.PLAYING && gamePhase != GamePhase.PLAYING)
                musicPlayer.setDucked(shouldDuck)
            }

            val refreshOnlineLeaderboard: () -> Unit = {
                val localEntriesSnapshot = leaderboardEntries
                val pilotNameSnapshot = profile.lastPilotName
                coroutineScope.launch {
                    onlineStatus = OnlineSyncStatus.SYNCING
                    val result = withContext(Dispatchers.IO) {
                        val pending = onlineCache.loadPendingSubmissions()
                        var latestSnap: OnlineLeaderboardSnapshot? = null
                        for (item in pending) {
                            val res = onlineClient.submitScore(playerId, item)
                            if (res.isSuccess) {
                                onlineCache.removePendingSubmission(item.mode, item.difficulty, item.score)
                                latestSnap = res.getOrNull()?.snapshot
                            }
                        }
                        val fetched = onlineClient.fetchAllScores()
                        val serverSnap = if (fetched.isSuccess) {
                            fetched.getOrNull()
                        } else {
                            latestSnap
                        }
                        if (serverSnap != null) {
                            var currentSnap: OnlineLeaderboardSnapshot = serverSnap
                            val higherLocals = OnlineLeaderboardProtocol.findHigherLocalEntriesToSync(
                                localEntries = localEntriesSnapshot,
                                serverSnapshot = currentSnap,
                                playerId = playerId,
                                pilotName = pilotNameSnapshot
                            )
                            for (localEntry in higherLocals) {
                                val syncRes = onlineClient.submitScore(playerId, localEntry)
                                if (syncRes.isSuccess) {
                                    currentSnap = syncRes.getOrNull()?.snapshot ?: currentSnap
                                }
                            }
                            val remainingPending = onlineCache.loadPendingSubmissions()
                            val mergedSnap = OnlineLeaderboardProtocol.applyPendingOptimistic(
                                snapshot = currentSnap,
                                playerId = playerId,
                                pending = remainingPending
                            )
                            Result.success(mergedSnap)
                        } else {
                            fetched
                        }
                    }
                    result.onSuccess { snap ->
                        onlineSnapshot = snap
                        onlineCache.saveCachedSnapshot(snap)
                        onlineStatus = OnlineSyncStatus.ONLINE
                        // Keep profile best scores & unlocked Campaign sector in sync with server record
                        var syncedProfile = profile
                        for (mode in GameMode.entries) {
                            val myEntries = snap.entriesFor(mode).filter { it.playerId == playerId }
                            val maxServerScore = myEntries.maxOfOrNull { it.score } ?: 0
                            if (maxServerScore > syncedProfile.bestScoreFor(mode)) {
                                syncedProfile = when (mode) {
                                    GameMode.CLASSIC_1978 -> syncedProfile.copy(classicBestScore = maxServerScore)
                                    GameMode.CAMPAIGN -> syncedProfile.copy(campaignBestScore = maxServerScore)
                                    GameMode.ENDLESS -> syncedProfile.copy(endlessBestScore = maxServerScore)
                                }
                            }
                            if (mode == GameMode.CAMPAIGN) {
                                val maxServerSector = myEntries.maxOfOrNull { it.sectorReached } ?: 1
                                if (maxServerSector > syncedProfile.highestUnlockedSector) {
                                    syncedProfile = syncedProfile.copy(
                                        highestUnlockedSector = maxServerSector.coerceIn(1, 999)
                                    )
                                }
                            }
                        }
                        if (syncedProfile != profile) {
                            updateProfile(syncedProfile)
                        }
                    }.onFailure {
                        onlineStatus = OnlineSyncStatus.OFFLINE
                    }
                }
            }

            LaunchedEffect(Unit) {
                refreshOnlineLeaderboard()
            }

            LaunchedEffect(screen) {
                if (screen == AppScreen.TITLE &&
                    (onlineCache.loadPendingSubmissions().isNotEmpty() || onlineStatus != OnlineSyncStatus.ONLINE)
                ) {
                    refreshOnlineLeaderboard()
                }
            }

            val submitEntryOnline: (HighScoreEntry) -> Unit = { entry ->
                coroutineScope.launch {
                    onlineStatus = OnlineSyncStatus.SYNCING
                    val res = withContext(Dispatchers.IO) {
                        onlineClient.submitScore(playerId, entry)
                    }
                    res.onSuccess { submitResult ->
                        onlineCache.removePendingSubmission(entry.mode, entry.difficulty, entry.score)
                        val remainingPending = onlineCache.loadPendingSubmissions()
                        val merged = OnlineLeaderboardProtocol.applyPendingOptimistic(
                            snapshot = submitResult.snapshot,
                            playerId = playerId,
                            pending = remainingPending
                        )
                        onlineSnapshot = merged
                        onlineCache.saveCachedSnapshot(merged)
                        lastOnlineRank = submitResult.rank
                        onlineStatus = OnlineSyncStatus.ONLINE
                    }.onFailure {
                        onlineStatus = OnlineSyncStatus.OFFLINE
                    }
                }
            }

            val updatePilotNickname: (String) -> Unit = { rawName ->
                val sanitized = LeaderboardLogic.sanitizePilotName(rawName)
                updateProfile(profile.copy(lastPilotName = sanitized, hasCustomPilotName = true))
                val localEntriesSnapshot = leaderboardEntries
                coroutineScope.launch {
                    onlineStatus = OnlineSyncStatus.SYNCING
                    val res = withContext(Dispatchers.IO) {
                        val renamedRes = onlineClient.renamePilot(playerId, sanitized)
                        val baseSnap = renamedRes.getOrNull()
                        if (baseSnap != null) {
                            var currentSnap: OnlineLeaderboardSnapshot = baseSnap
                            val higherLocals = OnlineLeaderboardProtocol.findHigherLocalEntriesToSync(
                                localEntries = localEntriesSnapshot,
                                serverSnapshot = currentSnap,
                                playerId = playerId,
                                pilotName = sanitized
                            )
                            for (localEntry in higherLocals) {
                                val synced = onlineClient.submitScore(playerId, localEntry)
                                if (synced.isSuccess) {
                                    currentSnap = synced.getOrNull()?.snapshot ?: currentSnap
                                }
                            }
                            Result.success(currentSnap)
                        } else {
                            renamedRes
                        }
                    }
                    res.onSuccess { snap ->
                        onlineSnapshot = snap
                        onlineCache.saveCachedSnapshot(snap)
                        onlineStatus = OnlineSyncStatus.ONLINE
                    }.onFailure {
                        onlineStatus = OnlineSyncStatus.OFFLINE
                    }
                }
            }

            val launchRun: (GameMode, Int) -> Unit = { mode, sector ->
                lastMode = mode
                lastStartSector = sector
                hasSavedHighScore = false
                savedHighScoreId = null
                currentRunEntryId = System.currentTimeMillis()
                lastSavedRunScore = 0
                lastSavedPilotName = null
                bankedRunStarCores = 0
                val localBestForDiff = LeaderboardLogic.entriesForMode(
                    leaderboardEntries,
                    mode,
                    profile.difficulty
                ).firstOrNull()?.score ?: 0
                val onlineBestForDiff = onlineSnapshot.entriesFor(mode, profile.difficulty)
                    .firstOrNull { it.playerId == playerId }?.score ?: 0
                val bestForDifficulty = maxOf(localBestForDiff, onlineBestForDiff)
                topRecordAtRunStart = bestForDifficulty
                lastOnlineRank = null
                audioEngine.stopUfoLoop()
                gameEngine.startRun(mode, sector, profile, bestScoreOverride = bestForDifficulty)
                gamePhase = gameEngine.phase
                screen = AppScreen.PLAYING
            }

            val persistCurrentRun: (String?, Boolean, Boolean) -> Unit = { pilotNameOverride, syncOnline, commitSync ->
                val score = gameEngine.score
                val mode = gameEngine.mode
                val unbankedCores = (gameEngine.runStarCores - bankedRunStarCores).coerceAtLeast(0)
                if (score > 0 || unbankedCores > 0) {
                    val sanitized = LeaderboardLogic.sanitizePilotName(pilotNameOverride ?: profile.lastPilotName)
                    val victory = gameEngine.phase == GamePhase.VICTORY || gameEngine.hasClearedCampaign
                    var nextProfile = ProfileMutations.recordRunOutcome(
                        profile = profile,
                        mode = mode,
                        score = score,
                        earnedCores = unbankedCores,
                        reachedSector = gameEngine.sector,
                        victory = victory
                    )
                    if (pilotNameOverride != null &&
                        (nextProfile.lastPilotName != sanitized || !nextProfile.hasCustomPilotName)
                    ) {
                        nextProfile = nextProfile.copy(lastPilotName = sanitized, hasCustomPilotName = true)
                    }
                    if (nextProfile != profile) {
                        profile = nextProfile
                        profileRepo.save(nextProfile, commitSync = commitSync)
                        audioEngine.enabled = nextProfile.sfxEnabled
                        audioEngine.musicActive = nextProfile.musicEnabled
                        musicPlayer.enabled = nextProfile.musicEnabled
                        hapticController.enabled = nextProfile.hapticsEnabled
                        gameEngine.updateProfile(nextProfile)
                    }
                    bankedRunStarCores += unbankedCores

                    if (score > 0) {
                        if (currentRunEntryId == 0L) {
                            currentRunEntryId = System.currentTimeMillis()
                        }
                        val needsEntryWrite = (score > lastSavedRunScore) ||
                            (sanitized != lastSavedPilotName) ||
                            !hasSavedHighScore
                        if (needsEntryWrite) {
                            val now = System.currentTimeMillis()
                            val entry = HighScoreEntry(
                                id = currentRunEntryId,
                                pilotName = sanitized,
                                score = score,
                                mode = mode,
                                difficulty = profile.difficulty,
                                waveReached = if (mode == GameMode.CLASSIC_1978) gameEngine.totalWave else gameEngine.waveInSector,
                                sectorReached = gameEngine.sector,
                                victory = victory,
                                timestampMs = now
                            )
                            val alreadyInLocal = leaderboardEntries.any { it.id == currentRunEntryId }
                            if (alreadyInLocal || LeaderboardLogic.qualifies(leaderboardEntries, mode, score, profile.difficulty)) {
                                val updatedList = LeaderboardLogic.insertEntry(leaderboardEntries, entry)
                                leaderboardEntries = updatedList
                                leaderboardRepo.saveAll(updatedList, commitSync = commitSync)
                                savedHighScoreId = currentRunEntryId
                            }
                            lastSavedRunScore = score
                            lastSavedPilotName = sanitized
                            hasSavedHighScore = true
                            onlineCache.enqueuePendingSubmission(entry, commitSync = commitSync)
                            val optimisticSnapshot = OnlineLeaderboardProtocol.mergeOptimisticEntry(
                                snapshot = onlineSnapshot,
                                playerId = playerId,
                                entry = entry
                            )
                            onlineSnapshot = optimisticSnapshot
                            onlineCache.saveCachedSnapshot(optimisticSnapshot, commitSync = commitSync)
                            if (syncOnline) {
                                submitEntryOnline(entry)
                            }
                        }
                    }
                }
            }

            val saveHighScoreForCurrentRun: (String) -> Unit = { rawName ->
                persistCurrentRun(rawName, true, false)
            }

            val persistCurrentRunIfNeeded: () -> Unit = {
                persistCurrentRun(null, true, false)
            }

            DisposableEffect(screen) {
                persistOnBackground = if (screen == AppScreen.PLAYING) {
                    { persistCurrentRun(null, true, true) }
                } else {
                    null
                }
                onDispose {
                    persistOnBackground = null
                }
            }

            BackHandler(enabled = screen != AppScreen.TITLE || showSettings || showUpdateDialog) {
                when {
                    showUpdateDialog -> showUpdateDialog = false
                    showSettings -> showSettings = false
                    screen == AppScreen.HANGAR || screen == AppScreen.LEADERBOARD -> screen = AppScreen.TITLE
                    screen == AppScreen.PLAYING -> {
                        if (gameEngine.phase == GamePhase.PLAYING) {
                            audioEngine.stopUfoLoop()
                            gameEngine.setPaused(true)
                        } else {
                            audioEngine.stopUfoLoop()
                            persistCurrentRunIfNeeded()
                            screen = AppScreen.TITLE
                        }
                    }
                }
            }

            VoidVanguardTheme(theme = profile.selectedTheme) {
                when (screen) {
                    AppScreen.TITLE -> {
                        TitleScreen(
                            profile = profile,
                            leaderboardEntries = leaderboardEntries,
                            onlineEntries = onlineSnapshot.entriesByMode,
                            currentPlayerId = playerId,
                            onlineStatus = onlineStatus,
                            foldInfo = foldInfo,
                            initialMode = lastMode,
                            onStartGame = launchRun,
                            onSelectDifficulty = { diff -> updateProfile(profile.copy(difficulty = diff)) },
                            onRefreshOnline = refreshOnlineLeaderboard,
                            onChangePilotName = updatePilotNickname,
                            onOpenLeaderboard = { activeMode, activeDiff ->
                                leaderboardInitialMode = activeMode
                                leaderboardInitialDifficulty = activeDiff
                                screen = AppScreen.LEADERBOARD
                            },
                            onOpenHangar = { screen = AppScreen.HANGAR },
                            onOpenSettings = { showSettings = true },
                            onCheckUpdates = if (BuildConfig.ENABLE_GITHUB_OTA) {
                                { showUpdateDialog = true }
                            } else {
                                null
                            }
                        )
                    }
                    AppScreen.HANGAR -> {
                        HangarScreen(
                            profile = profile,
                            foldInfo = foldInfo,
                            onUpdateProfile = updateProfile,
                            onBack = { screen = AppScreen.TITLE }
                        )
                    }
                    AppScreen.LEADERBOARD -> {
                        LeaderboardScreen(
                            entries = leaderboardEntries,
                            onlineEntries = onlineSnapshot.entriesByMode,
                            currentPlayerId = playerId,
                            onlineStatus = onlineStatus,
                            profile = profile,
                            initialMode = leaderboardInitialMode,
                            initialDifficulty = leaderboardInitialDifficulty,
                            foldInfo = foldInfo,
                            onRefreshOnline = refreshOnlineLeaderboard,
                            onChangePilotName = updatePilotNickname,
                            onClearMode = { modeToClear, diffToClear ->
                                val nextList = LeaderboardLogic.clearMode(leaderboardEntries, modeToClear, diffToClear)
                                leaderboardEntries = nextList
                                leaderboardRepo.saveAll(nextList)
                            },
                            onBack = { screen = AppScreen.TITLE }
                        )
                    }
                    AppScreen.PLAYING -> {
                        CockpitGameScreen(
                            engine = gameEngine,
                            profile = profile,
                            leaderboardEntries = leaderboardEntries,
                            onlineEntries = onlineSnapshot.entriesByMode,
                            currentPlayerId = playerId,
                            onlineStatus = onlineStatus,
                            lastOnlineRank = lastOnlineRank,
                            hasSavedHighScore = hasSavedHighScore,
                            savedHighScoreId = savedHighScoreId,
                            foldInfo = foldInfo,
                            audioEngine = audioEngine,
                            hapticController = hapticController,
                            freezeWatchdog = freezeWatchdog,
                            onOpenDiagnostics = {
                                freezeReportToShow = FreezeWatchdog.buildCombinedDiagnosticReport(this@MainActivity) to false
                            },
                            onPhaseChanged = { phase ->
                                gamePhase = phase
                                if (phase == GamePhase.SECTOR_CLEAR || phase == GamePhase.PAUSED) {
                                    persistCurrentRunIfNeeded()
                                }
                            },
                            onUpdateProfile = updateProfile,
                            onRunEnded = { hud ->
                                if (hud.score > topRecordAtRunStart && hud.score > 0) {
                                    audioEngine.playNewRecordFanfare()
                                }
                                persistCurrentRunIfNeeded()
                            },
                            onSaveHighScore = saveHighScoreForCurrentRun,
                            onOpenLeaderboard = {
                                persistCurrentRunIfNeeded()
                                leaderboardInitialMode = gameEngine.mode
                                leaderboardInitialDifficulty = gameEngine.profile.difficulty
                                screen = AppScreen.LEADERBOARD
                            },
                            onContinueEndless = {
                                persistCurrentRunIfNeeded()
                                bankedRunStarCores = 0
                                lastOnlineRank = null
                            },
                            onRestartRun = {
                                val fromCampaignVictory =
                                    gameEngine.mode == GameMode.CAMPAIGN && gameEngine.phase == GamePhase.VICTORY
                                persistCurrentRunIfNeeded()
                                if (fromCampaignVictory) {
                                    launchRun(GameMode.CAMPAIGN, 1)
                                } else {
                                    launchRun(lastMode, lastStartSector)
                                }
                            },
                            onOpenHangar = {
                                persistCurrentRunIfNeeded()
                                screen = AppScreen.HANGAR
                            },
                            onExitToTitle = {
                                audioEngine.stopUfoLoop()
                                persistCurrentRunIfNeeded()
                                screen = AppScreen.TITLE
                            }
                        )
                    }
                }

                if (showSettings) {
                    SettingsOverlay(
                        profile = profile,
                        onUpdateProfile = updateProfile,
                        onCheckUpdates = if (BuildConfig.ENABLE_GITHUB_OTA) {
                            {
                                showSettings = false
                                showUpdateDialog = true
                            }
                        } else {
                            null
                        },
                        onOpenDiagnostics = {
                            showSettings = false
                            freezeReportToShow = FreezeWatchdog.buildCombinedDiagnosticReport(this@MainActivity) to false
                        },
                        onDismiss = { showSettings = false }
                    )
                }

                if (BuildConfig.ENABLE_GITHUB_OTA && showUpdateDialog) {
                    OtaUpdateHost(
                        profile = profile,
                        onDismiss = { showUpdateDialog = false }
                    )
                }

                val pendingReport = freezeReportToShow
                if (pendingReport != null) {
                    FreezeReportDialog(
                        report = pendingReport.first,
                        profile = profile,
                        isAutoCaptured = pendingReport.second,
                        onDismiss = {
                            FreezeWatchdog.markRead(this@MainActivity)
                            freezeReportToShow = null
                        }
                    )
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        musicPlayer.setAppForeground(true)
    }

    override fun onPause() {
        super.onPause()
        freezeWatchdog.disarm()
        audioEngine.stopUfoLoop()
        musicPlayer.setAppForeground(false)
        if (gameEngine.phase == GamePhase.PLAYING) {
            gameEngine.setPaused(true)
        }
        persistOnBackground?.invoke()
    }

    override fun onDestroy() {
        freezeWatchdog.release()
        hapticController.release()
        musicPlayer.release()
        audioEngine.release()
        super.onDestroy()
    }

    private fun configureImmersive120HzWindow() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}

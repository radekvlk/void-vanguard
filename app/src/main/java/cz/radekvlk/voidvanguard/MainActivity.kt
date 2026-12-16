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

        val initialProfile = profileRepo.load()
        val loadedEntries = leaderboardRepo.loadAll()
        val initialLeaderboard = LeaderboardLogic.migrateLegacyBestScores(
            existing = loadedEntries,
            profile = initialProfile,
            nowMs = System.currentTimeMillis()
        )
        if (initialLeaderboard !== loadedEntries && initialLeaderboard.isNotEmpty()) {
            leaderboardRepo.saveAll(initialLeaderboard)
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
            var hasSavedHighScore by remember { mutableStateOf(false) }
            var hasRecordedRunOutcome by remember { mutableStateOf(false) }
            var savedHighScoreId by remember { mutableStateOf<Long?>(null) }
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
                profileRepo.save(updated)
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
                coroutineScope.launch {
                    onlineStatus = OnlineSyncStatus.SYNCING
                    val result = withContext(Dispatchers.IO) {
                        val pending = onlineCache.loadPendingSubmissions()
                        var latestSnap: OnlineLeaderboardSnapshot? = null
                        for (item in pending) {
                            val res = onlineClient.submitScore(playerId, item)
                            if (res.isSuccess) {
                                onlineCache.removePendingSubmission(item.mode, item.score)
                                latestSnap = res.getOrNull()?.snapshot
                            }
                        }
                        val fetched = onlineClient.fetchAllScores()
                        if (fetched.isSuccess) {
                            fetched
                        } else {
                            latestSnap?.let { Result.success(it) } ?: fetched
                        }
                    }
                    result.onSuccess { snap ->
                        onlineSnapshot = snap
                        onlineCache.saveCachedSnapshot(snap)
                        onlineStatus = OnlineSyncStatus.ONLINE
                    }.onFailure {
                        onlineStatus = OnlineSyncStatus.OFFLINE
                    }
                }
            }

            LaunchedEffect(Unit) {
                refreshOnlineLeaderboard()
            }

            val submitEntryOnline: (HighScoreEntry) -> Unit = { entry ->
                onlineCache.enqueuePendingSubmission(entry)
                val optimisticSnapshot = OnlineLeaderboardProtocol.mergeOptimisticEntry(
                    snapshot = onlineSnapshot,
                    playerId = playerId,
                    entry = entry
                )
                onlineSnapshot = optimisticSnapshot
                onlineCache.saveCachedSnapshot(optimisticSnapshot)
                coroutineScope.launch {
                    onlineStatus = OnlineSyncStatus.SYNCING
                    val res = withContext(Dispatchers.IO) {
                        onlineClient.submitScore(playerId, entry)
                    }
                    res.onSuccess { submitResult ->
                        onlineCache.removePendingSubmission(entry.mode, entry.score)
                        onlineSnapshot = submitResult.snapshot
                        onlineCache.saveCachedSnapshot(submitResult.snapshot)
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
                coroutineScope.launch {
                    onlineStatus = OnlineSyncStatus.SYNCING
                    val res = withContext(Dispatchers.IO) {
                        val renamedRes = onlineClient.renamePilot(playerId, sanitized)
                        var snap = renamedRes.getOrNull()
                        if (snap != null) {
                            for (mode in GameMode.entries) {
                                val bestLocal = LeaderboardLogic.entriesForMode(leaderboardEntries, mode).firstOrNull()
                                val existingOnline = snap!!.entriesFor(mode).firstOrNull { it.playerId == playerId }
                                if (bestLocal != null && (existingOnline == null || bestLocal.score > existingOnline.score)) {
                                    val synced = onlineClient.submitScore(playerId, bestLocal.copy(pilotName = sanitized))
                                    if (synced.isSuccess) {
                                        snap = synced.getOrNull()?.snapshot ?: snap
                                    }
                                }
                            }
                        }
                        if (snap != null) Result.success(snap!!) else renamedRes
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
                hasRecordedRunOutcome = false
                savedHighScoreId = null
                lastOnlineRank = null
                audioEngine.stopUfoLoop()
                gameEngine.startRun(mode, sector, profile)
                gamePhase = gameEngine.phase
                screen = AppScreen.PLAYING
            }

            val saveHighScoreForCurrentRun: (String) -> Unit = { rawName ->
                if (!hasSavedHighScore && gameEngine.score > 0) {
                    val sanitized = LeaderboardLogic.sanitizePilotName(rawName)
                    val now = System.currentTimeMillis()
                    val entry = HighScoreEntry(
                        id = now,
                        pilotName = sanitized,
                        score = gameEngine.score,
                        mode = gameEngine.mode,
                        difficulty = profile.difficulty,
                        waveReached = if (gameEngine.mode == GameMode.CLASSIC_1978) gameEngine.totalWave else gameEngine.waveInSector,
                        sectorReached = gameEngine.sector,
                        victory = gameEngine.phase == GamePhase.VICTORY || gameEngine.hasClearedCampaign,
                        timestampMs = now
                    )
                    if (LeaderboardLogic.qualifies(leaderboardEntries, gameEngine.mode, gameEngine.score)) {
                        val updatedList = LeaderboardLogic.insertEntry(leaderboardEntries, entry)
                        leaderboardEntries = updatedList
                        leaderboardRepo.saveAll(updatedList)
                        savedHighScoreId = entry.id
                    }
                    hasSavedHighScore = true
                    if (profile.lastPilotName != sanitized || !profile.hasCustomPilotName) {
                        updateProfile(profile.copy(lastPilotName = sanitized, hasCustomPilotName = true))
                    }
                    submitEntryOnline(entry)
                }
            }

            val persistCurrentRunIfNeeded: () -> Unit = {
                if (!hasSavedHighScore && gameEngine.score > 0) {
                    saveHighScoreForCurrentRun(profile.lastPilotName)
                }
                if (!hasRecordedRunOutcome && (gameEngine.runStarCores > 0 || gameEngine.score > 0)) {
                    val nextProfile = ProfileMutations.recordRunOutcome(
                        profile = profile,
                        mode = gameEngine.mode,
                        score = gameEngine.score,
                        earnedCores = gameEngine.runStarCores,
                        reachedSector = gameEngine.sector,
                        victory = gameEngine.phase == GamePhase.VICTORY || gameEngine.hasClearedCampaign
                    )
                    updateProfile(nextProfile)
                    hasRecordedRunOutcome = true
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
                            onOpenLeaderboard = { activeMode ->
                                leaderboardInitialMode = activeMode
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
                            foldInfo = foldInfo,
                            onRefreshOnline = refreshOnlineLeaderboard,
                            onChangePilotName = updatePilotNickname,
                            onClearMode = { modeToClear ->
                                val nextList = LeaderboardLogic.clearMode(leaderboardEntries, modeToClear)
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
                            onPhaseChanged = { phase -> gamePhase = phase },
                            onUpdateProfile = updateProfile,
                            onRunEnded = { hud ->
                                if (LeaderboardLogic.isNewTopRecord(leaderboardEntries, hud.mode, hud.score)) {
                                    audioEngine.playNewRecordFanfare()
                                }
                                if (!hasRecordedRunOutcome) {
                                    val nextProfile = ProfileMutations.recordRunOutcome(
                                        profile = profile,
                                        mode = hud.mode,
                                        score = hud.score,
                                        earnedCores = hud.runStarCores,
                                        reachedSector = hud.sector,
                                        victory = hud.phase == GamePhase.VICTORY || gameEngine.hasClearedCampaign
                                    )
                                    updateProfile(nextProfile)
                                    hasRecordedRunOutcome = true
                                }
                            },
                            onSaveHighScore = saveHighScoreForCurrentRun,
                            onOpenLeaderboard = {
                                persistCurrentRunIfNeeded()
                                leaderboardInitialMode = gameEngine.mode
                                screen = AppScreen.LEADERBOARD
                            },
                            onContinueEndless = {
                                hasSavedHighScore = false
                                hasRecordedRunOutcome = false
                                savedHighScoreId = null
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

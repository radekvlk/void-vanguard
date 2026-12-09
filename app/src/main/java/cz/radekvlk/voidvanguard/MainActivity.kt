package cz.radekvlk.voidvanguard

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import cz.radekvlk.voidvanguard.audio.SynthAudioEngine
import cz.radekvlk.voidvanguard.data.ProfileMutations
import cz.radekvlk.voidvanguard.data.SharedPreferencesProfileRepository
import cz.radekvlk.voidvanguard.engine.GameEngine
import cz.radekvlk.voidvanguard.haptics.HapticController
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.GamePhase
import cz.radekvlk.voidvanguard.ui.CockpitGameScreen
import cz.radekvlk.voidvanguard.ui.HangarScreen
import cz.radekvlk.voidvanguard.ui.OtaUpdateDialog
import cz.radekvlk.voidvanguard.ui.SettingsOverlay
import cz.radekvlk.voidvanguard.ui.TitleScreen
import cz.radekvlk.voidvanguard.ui.rememberFoldLayoutInfo
import cz.radekvlk.voidvanguard.ui.theme.VoidVanguardTheme

private enum class AppScreen {
    TITLE,
    PLAYING,
    HANGAR
}

class MainActivity : ComponentActivity() {

    private lateinit var profileRepo: SharedPreferencesProfileRepository
    private lateinit var audioEngine: SynthAudioEngine
    private lateinit var hapticController: HapticController
    private val gameEngine = GameEngine()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        configureImmersive120HzWindow()

        profileRepo = SharedPreferencesProfileRepository(this)
        audioEngine = SynthAudioEngine(this)
        hapticController = HapticController(this)

        val initialProfile = profileRepo.load()
        audioEngine.enabled = initialProfile.sfxEnabled
        hapticController.enabled = initialProfile.hapticsEnabled

        setContent {
            var profile by remember { mutableStateOf(initialProfile) }
            var screen by remember { mutableStateOf(AppScreen.TITLE) }
            var showSettings by remember { mutableStateOf(false) }
            var showUpdateDialog by remember { mutableStateOf(false) }
            var lastMode by remember { mutableStateOf(GameMode.CAMPAIGN) }
            var lastStartSector by remember { mutableIntStateOf(1) }

            val foldInfo = rememberFoldLayoutInfo(this)

            val updateProfile: (cz.radekvlk.voidvanguard.model.PlayerProfile) -> Unit = { updated ->
                profile = updated
                profileRepo.save(updated)
                audioEngine.enabled = updated.sfxEnabled
                hapticController.enabled = updated.hapticsEnabled
                gameEngine.updateProfile(updated)
            }

            val launchRun: (GameMode, Int) -> Unit = { mode, sector ->
                lastMode = mode
                lastStartSector = sector
                gameEngine.startRun(mode, sector, profile)
                screen = AppScreen.PLAYING
            }

            BackHandler(enabled = screen != AppScreen.TITLE || showSettings || showUpdateDialog) {
                when {
                    showUpdateDialog -> showUpdateDialog = false
                    showSettings -> showSettings = false
                    screen == AppScreen.HANGAR -> screen = AppScreen.TITLE
                    screen == AppScreen.PLAYING -> {
                        if (gameEngine.phase == GamePhase.PLAYING) {
                            gameEngine.setPaused(true)
                        } else {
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
                            foldInfo = foldInfo,
                            onStartGame = launchRun,
                            onSelectDifficulty = { diff -> updateProfile(profile.copy(difficulty = diff)) },
                            onOpenHangar = { screen = AppScreen.HANGAR },
                            onOpenSettings = { showSettings = true },
                            onCheckUpdates = { showUpdateDialog = true }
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
                    AppScreen.PLAYING -> {
                        CockpitGameScreen(
                            engine = gameEngine,
                            profile = profile,
                            foldInfo = foldInfo,
                            audioEngine = audioEngine,
                            hapticController = hapticController,
                            onUpdateProfile = updateProfile,
                            onRunEnded = { hud ->
                                val nextProfile = ProfileMutations.recordRunOutcome(
                                    profile = profile,
                                    mode = hud.mode,
                                    score = hud.score,
                                    earnedCores = hud.runStarCores,
                                    reachedSector = hud.sector,
                                    victory = hud.phase == GamePhase.VICTORY
                                )
                                updateProfile(nextProfile)
                            },
                            onRestartRun = { launchRun(lastMode, lastStartSector) },
                            onOpenHangar = { screen = AppScreen.HANGAR },
                            onExitToTitle = {
                                if (gameEngine.runStarCores > 0 || gameEngine.score > 0) {
                                    val nextProfile = ProfileMutations.recordRunOutcome(
                                        profile = profile,
                                        mode = gameEngine.mode,
                                        score = gameEngine.score,
                                        earnedCores = gameEngine.runStarCores,
                                        reachedSector = gameEngine.sector,
                                        victory = false
                                    )
                                    updateProfile(nextProfile)
                                }
                                screen = AppScreen.TITLE
                            }
                        )
                    }
                }

                if (showSettings) {
                    SettingsOverlay(
                        profile = profile,
                        onUpdateProfile = updateProfile,
                        onCheckUpdates = {
                            showSettings = false
                            showUpdateDialog = true
                        },
                        onDismiss = { showSettings = false }
                    )
                }

                if (showUpdateDialog) {
                    OtaUpdateDialog(
                        profile = profile,
                        onDismiss = { showUpdateDialog = false }
                    )
                }
            }
        }
    }

    override fun onPause() {
        super.onPause()
        if (gameEngine.phase == GamePhase.PLAYING) {
            gameEngine.setPaused(true)
        }
    }

    override fun onDestroy() {
        audioEngine.release()
        super.onDestroy()
    }

    private fun configureImmersive120HzWindow() {
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val modes = display?.supportedModes
            val maxRefresh = modes?.maxOfOrNull { it.refreshRate } ?: 120f
            val params = window.attributes
            params.preferredRefreshRate = maxRefresh
            window.attributes = params
        }
    }
}

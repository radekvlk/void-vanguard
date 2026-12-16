package cz.radekvlk.voidvanguard.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import cz.radekvlk.voidvanguard.BuildConfig
import cz.radekvlk.voidvanguard.audio.SynthAudioEngine
import cz.radekvlk.voidvanguard.data.FreezeWatchdog
import cz.radekvlk.voidvanguard.data.HighScoreEntry
import cz.radekvlk.voidvanguard.data.OnlineScoreEntry
import cz.radekvlk.voidvanguard.data.OnlineSyncStatus
import cz.radekvlk.voidvanguard.engine.GameEngine
import cz.radekvlk.voidvanguard.haptics.HapticController
import cz.radekvlk.voidvanguard.model.FoldLayoutInfo
import cz.radekvlk.voidvanguard.model.FoldPosture
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.GamePhase
import cz.radekvlk.voidvanguard.model.HudSnapshot
import cz.radekvlk.voidvanguard.model.PlayerProfile
import cz.radekvlk.voidvanguard.model.WeaponType
import cz.radekvlk.voidvanguard.render.GameArenaCanvas
import cz.radekvlk.voidvanguard.render.GameInputState
import cz.radekvlk.voidvanguard.render.GameRenderer
import cz.radekvlk.voidvanguard.render.VectorSprites
import cz.radekvlk.voidvanguard.ui.theme.NeonPanel
import cz.radekvlk.voidvanguard.ui.theme.VoidColors
import cz.radekvlk.voidvanguard.ui.theme.toVoidColors
import kotlinx.coroutines.isActive
import kotlin.math.abs

@Composable
fun CockpitGameScreen(
    engine: GameEngine,
    profile: PlayerProfile,
    leaderboardEntries: List<HighScoreEntry>,
    onlineEntries: Map<GameMode, List<OnlineScoreEntry>>,
    currentPlayerId: String,
    onlineStatus: OnlineSyncStatus,
    lastOnlineRank: Int?,
    hasSavedHighScore: Boolean,
    savedHighScoreId: Long?,
    foldInfo: FoldLayoutInfo,
    audioEngine: SynthAudioEngine,
    hapticController: HapticController,
    freezeWatchdog: FreezeWatchdog,
    onOpenDiagnostics: (() -> Unit)? = null,
    onPhaseChanged: ((GamePhase) -> Unit)? = null,
    onUpdateProfile: (PlayerProfile) -> Unit,
    onRunEnded: (HudSnapshot) -> Unit,
    onSaveHighScore: (String) -> Unit,
    onOpenLeaderboard: () -> Unit,
    onContinueEndless: () -> Unit = {},
    onRestartRun: () -> Unit,
    onOpenHangar: () -> Unit,
    onExitToTitle: () -> Unit
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    val colors = profile.selectedTheme.toVoidColors()
    var hud by remember { mutableStateOf(engine.snapshotHud()) }
    var showSettings by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var outcomeRecordedForPhase by remember { mutableStateOf<GamePhase?>(null) }

    val renderer = remember { GameRenderer() }
    val inputState = remember { GameInputState() }
    val frameTick = remember { mutableLongStateOf(0L) }
    var isResumed by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    isResumed = false
                    inputState.reset()
                    freezeWatchdog.disarm()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            audioEngine.stopUfoLoop()
            inputState.reset()
            freezeWatchdog.disarm()
        }
    }

    LaunchedEffect(profile) {
        engine.updateProfile(profile)
        audioEngine.enabled = profile.sfxEnabled
        hapticController.enabled = profile.hapticsEnabled
    }

    // Native Compose frame loop synced with Compose VSync — eliminates AndroidView invalidate deadlock
    LaunchedEffect(Unit) {
        var lastFrameNanos = 0L
        var lastHudPublishNanos = 0L
        var lastPublishedPhase: GamePhase? = null
        var lastPublishedLives = -1

        while (isActive) {
            withFrameNanos { frameTimeNanos ->
                if (!isResumed) {
                    lastFrameNanos = 0L
                    freezeWatchdog.disarm()
                    return@withFrameNanos
                }

                if (engine.phase == GamePhase.PLAYING) {
                    freezeWatchdog.setStage("FRAME_START")
                    freezeWatchdog.beat(
                        mode = engine.mode.name,
                        sector = engine.sector,
                        wave = if (engine.mode == GameMode.CLASSIC_1978) engine.totalWave else engine.waveInSector,
                        score = engine.score,
                        enemies = engine.enemies.size,
                        projectiles = engine.projectiles.size
                    )
                } else {
                    freezeWatchdog.disarm()
                }

                val dt = if (lastFrameNanos == 0L || engine.phase != GamePhase.PLAYING) {
                    1f / 120f
                } else {
                    ((frameTimeNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                }
                lastFrameNanos = if (engine.phase == GamePhase.PLAYING) frameTimeNanos else 0L

                val input = inputState.consumeForFrame()
                freezeWatchdog.setStage("ENGINE_STEP")
                engine.step(dt, input)

                freezeWatchdog.setStage("AUDIO")
                val sounds = engine.drainSoundEvents()
                if (sounds.isNotEmpty()) {
                    runCatching { audioEngine.playAll(sounds) }
                }

                freezeWatchdog.setStage("HAPTICS")
                val haptics = engine.drainHapticEvents()
                if (haptics.isNotEmpty()) {
                    runCatching { hapticController.triggerAll(haptics) }
                }

                freezeWatchdog.setStage("HUD")
                val phaseChanged = engine.phase != lastPublishedPhase
                val livesChanged = engine.player.lives != lastPublishedLives
                if (phaseChanged || livesChanged || (frameTimeNanos - lastHudPublishNanos) >= HUD_PUBLISH_INTERVAL_NS) {
                    lastHudPublishNanos = frameTimeNanos
                    lastPublishedPhase = engine.phase
                    lastPublishedLives = engine.player.lives
                    hud = engine.snapshotHud()
                }

                freezeWatchdog.setStage("FRAME_END")
                frameTick.longValue = frameTimeNanos
            }
        }
    }

    // Auto-pause when folding or unfolding between Cover and Wide/Flex
    var prevCoverState by remember { mutableStateOf(foldInfo.posture == FoldPosture.FOLDED_COVER) }
    LaunchedEffect(foldInfo.posture) {
        val isNowCover = foldInfo.posture == FoldPosture.FOLDED_COVER
        if (isNowCover != prevCoverState) {
            prevCoverState = isNowCover
            if (engine.phase == GamePhase.PLAYING) {
                engine.setPaused(true)
                hud = engine.snapshotHud()
            }
        }
    }

    // Persist star cores & high score once when run finishes
    LaunchedEffect(hud.phase) {
        onPhaseChanged?.invoke(hud.phase)
        if (hud.phase == GamePhase.PAUSED || hud.phase == GamePhase.SECTOR_CLEAR) {
            audioEngine.stopUfoLoop()
        }
        if (hud.phase == GamePhase.GAME_OVER || hud.phase == GamePhase.VICTORY) {
            audioEngine.stopUfoLoop()
            if (outcomeRecordedForPhase != hud.phase) {
                outcomeRecordedForPhase = hud.phase
                onRunEnded(hud)
            }
        } else if (hud.phase == GamePhase.PLAYING) {
            outcomeRecordedForPhase = null
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        when (foldInfo.posture) {
            FoldPosture.FLEX_TABLETOP -> {
                FlexTabletopLayout(
                    renderer = renderer,
                    engine = engine,
                    frameTickProvider = { frameTick.longValue },
                    onRenderStage = { freezeWatchdog.setStage(it) },
                    hud = hud,
                    profile = profile,
                    foldInfo = foldInfo,
                    colors = colors,
                    onDragDelta = { inputState.addNormalizedDragDelta(it) },
                    onDash = { inputState.requestDash(it) },
                    onEmp = { inputState.requestEmp() },
                    onFireHeld = { inputState.setManualFireHeld(it) },
                    onPause = {
                        engine.setPaused(true)
                        hud = engine.snapshotHud()
                    }
                )
            }

            FoldPosture.UNFOLDED_WIDE, FoldPosture.FOLDED_COVER -> {
                FullScreenEdgeToEdgeLayout(
                    renderer = renderer,
                    engine = engine,
                    frameTickProvider = { frameTick.longValue },
                    onRenderStage = { freezeWatchdog.setStage(it) },
                    hud = hud,
                    profile = profile,
                    isWide = foldInfo.isWideScreen,
                    colors = colors,
                    onDragDelta = { inputState.addNormalizedDragDelta(it) },
                    onDash = { inputState.requestDash(it) },
                    onEmp = { inputState.requestEmp() },
                    onFireHeld = { inputState.setManualFireHeld(it) },
                    onPause = {
                        engine.setPaused(true)
                        hud = engine.snapshotHud()
                    }
                )
            }
        }

        if (hud.phase == GamePhase.PAUSED ||
            hud.phase == GamePhase.SECTOR_CLEAR ||
            hud.phase == GamePhase.GAME_OVER ||
            hud.phase == GamePhase.VICTORY
        ) {
            GamePhaseOverlay(
                hud = hud,
                profile = profile,
                leaderboardEntries = leaderboardEntries,
                onlineEntries = onlineEntries,
                currentPlayerId = currentPlayerId,
                onlineStatus = onlineStatus,
                lastOnlineRank = lastOnlineRank,
                hasSavedHighScore = hasSavedHighScore,
                savedHighScoreId = savedHighScoreId,
                onSaveHighScore = onSaveHighScore,
                onOpenLeaderboard = {
                    audioEngine.stopUfoLoop()
                    onOpenLeaderboard()
                },
                onResume = {
                    engine.setPaused(false)
                    hud = engine.snapshotHud()
                },
                onNextSector = {
                    engine.advanceAfterSectorClear()
                    hud = engine.snapshotHud()
                },
                onContinueEndless = {
                    onContinueEndless()
                    engine.continueIntoEndlessFromVictory()
                    hud = engine.snapshotHud()
                },
                onRestart = {
                    audioEngine.stopUfoLoop()
                    onRestartRun()
                },
                onOpenHangar = {
                    audioEngine.stopUfoLoop()
                    onOpenHangar()
                },
                onOpenSettings = { showSettings = true },
                onExitToTitle = {
                    audioEngine.stopUfoLoop()
                    onExitToTitle()
                }
            )
        }

        if (showSettings) {
            SettingsOverlay(
                profile = profile,
                onUpdateProfile = onUpdateProfile,
                onCheckUpdates = if (BuildConfig.ENABLE_GITHUB_OTA) {
                    {
                        showSettings = false
                        showUpdateDialog = true
                    }
                } else {
                    null
                },
                onOpenDiagnostics = onOpenDiagnostics?.let { openDiag ->
                    {
                        showSettings = false
                        openDiag()
                    }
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
    }
}

/**
 * 100% edge-to-edge full-screen Mockup C layout (NO sidebars, NO box frame).
 * Default: Right thumb drags anywhere on the right half; Left thumb taps DASH & EMP on bottom-left.
 */
@Composable
private fun FullScreenEdgeToEdgeLayout(
    renderer: GameRenderer,
    engine: GameEngine,
    frameTickProvider: () -> Long,
    onRenderStage: (String) -> Unit,
    hud: HudSnapshot,
    profile: PlayerProfile,
    isWide: Boolean,
    colors: VoidColors,
    onDragDelta: (Float) -> Unit,
    onDash: (Float) -> Unit,
    onEmp: () -> Unit,
    onFireHeld: (Boolean) -> Unit,
    onPause: () -> Unit
) {
    val fullScreenWidthPxRef = remember { floatArrayOf(1000f) }
    val sliderThumbFractionState = remember { mutableFloatStateOf(0.5f) }
    val dragActiveState = remember { mutableStateOf(false) }
    val lastDragSignRef = remember { floatArrayOf(1f) }

    val moveOnLeft = profile.leftThumbMove
    val isClassic = hud.mode == GameMode.CLASSIC_1978
    val fullWidthDrag = isClassic && profile.autoFireEnabled
    val btnSize: Dp = if (isWide) 76.dp else 62.dp
    val sliderWidth: Dp = if (isWide) 186.dp else 142.dp
    val sliderHeight: Dp = if (isWide) 46.dp else 40.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { fullScreenWidthPxRef[0] = it.width.coerceAtLeast(1).toFloat() }
    ) {
        // 1. Live 120 Hz Neo-Retro Arcade HD full-screen Compose Canvas
        GameArenaCanvas(
            renderer = renderer,
            engine = engine,
            frameTickProvider = frameTickProvider,
            onRenderStage = onRenderStage,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Invisible full-height drag zone for movement thumb (Right half by default, full width in Classic auto-fire)
        Box(
            modifier = Modifier
                .align(if (moveOnLeft) Alignment.CenterStart else Alignment.CenterEnd)
                .fillMaxWidth(if (fullWidthDrag) 1f else 0.56f)
                .fillMaxHeight()
                .pointerInput(moveOnLeft, fullWidthDrag) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = true)
                        dragActiveState.value = true
                        try {
                            var prevX = down.position.x
                            val zoneWidth = size.width.coerceAtLeast(1).toFloat()
                            sliderThumbFractionState.floatValue = (prevX / zoneWidth).coerceIn(0.12f, 0.88f)
                            down.consume()

                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Main)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    change.consume()
                                    break
                                }
                                val dx = change.position.x - prevX
                                prevX = change.position.x
                                sliderThumbFractionState.floatValue = (prevX / zoneWidth).coerceIn(0.12f, 0.88f)
                                if (abs(dx) > 0.01f) {
                                    lastDragSignRef[0] = if (dx > 0f) 1f else -1f
                                    val dragDenominator = if (fullWidthDrag) {
                                        (fullScreenWidthPxRef[0] * 0.78f).coerceAtLeast(1f)
                                    } else {
                                        (zoneWidth * 0.86f).coerceAtLeast(1f)
                                    }
                                    onDragDelta(dx / dragDenominator)
                                }
                                change.consume()
                            }
                        } finally {
                            dragActiveState.value = false
                        }
                    }
                }
        )

        // 3. Floating Neo-Retro Arcade Top HUD inside the screen (safe cutout padding only on HUD)
        FloatingArcadeTopHud(
            hud = hud,
            colors = colors,
            isWide = isWide,
            onPause = onPause,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .safeDrawingPadding()
                .padding(horizontal = if (isWide) 18.dp else 10.dp, vertical = 8.dp)
        )

        // 4. Translucent glowing < (o) > slide pill indicator over movement corner
        SlidePillIndicator(
            thumbFractionProvider = { sliderThumbFractionState.floatValue },
            activeProvider = { dragActiveState.value },
            accentColor = colors.primary,
            modifier = Modifier
                .align(if (moveOnLeft) Alignment.BottomStart else Alignment.BottomEnd)
                .safeDrawingPadding()
                .padding(
                    start = if (moveOnLeft) 18.dp else 0.dp,
                    end = if (moveOnLeft) 0.dp else 18.dp,
                    bottom = 18.dp
                )
                .width(sliderWidth)
                .height(sliderHeight)
        )

        // 5. Floating translucent circular action buttons on opposite corner
        if (!isClassic || !profile.autoFireEnabled) {
            Row(
                modifier = Modifier
                    .align(if (moveOnLeft) Alignment.BottomEnd else Alignment.BottomStart)
                    .safeDrawingPadding()
                    .padding(
                        start = if (moveOnLeft) 0.dp else 18.dp,
                        end = if (moveOnLeft) 18.dp else 0.dp,
                        bottom = 14.dp
                    ),
                horizontalArrangement = Arrangement.spacedBy(if (isWide) 14.dp else 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isClassic) {
                    CircularDashButton(
                        cooldownFraction = hud.dashCooldownFraction,
                        accentColor = colors.primary,
                        onTrigger = { onDash(lastDragSignRef[0]) },
                        modifier = Modifier.size(btnSize)
                    )
                    CircularEmpButton(
                        charge = hud.empCharge,
                        accentColor = colors.secondary,
                        onTrigger = onEmp,
                        modifier = Modifier.size(btnSize)
                    )
                }
                if (!profile.autoFireEnabled) {
                    CircularFireButton(
                        accentColor = if (isClassic) colors.primary else Color(0xFF2BFF88),
                        onFireHeld = onFireHeld,
                        modifier = Modifier.size(btnSize)
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingArcadeTopHud(
    hud: HudSnapshot,
    colors: VoidColors,
    isWide: Boolean,
    onPause: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sprites = remember { VectorSprites() }
    val isClassic = hud.mode == GameMode.CLASSIC_1978
    val primaryAccent = if (isClassic) Color(0xFF33FF55) else colors.primary
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            // Left: Clean stacked SCORE + tabular digits
            Column(horizontalAlignment = Alignment.Start) {
                Text(
                    text = if (isClassic) "SCORE" else "SCORE",
                    color = Color(0xFF94A8B8),
                    fontSize = if (isWide) 11.sp else 9.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.2.sp
                )
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = hud.score.toString().padStart(5, '0'),
                        color = Color.White,
                        fontSize = if (isWide) 24.sp else 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        fontFamily = FontFamily.Monospace
                    )
                    if (!isClassic && hud.combo > 1) {
                        Text(
                            text = "x${hud.combo}",
                            color = colors.secondary,
                            fontSize = if (isWide) 13.sp else 11.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
                if (!isClassic && (hud.activeWeapon != WeaponType.TWIN_PLASMA || hud.wingmanActive)) {
                    val accent = Color(hud.activeWeapon.accentColorArgb)
                    Text(
                        text = hud.activeWeapon.shortLabel + if (hud.wingmanActive) " + WING" else "",
                        color = accent,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Center: HI-SCORE + Frosted Glass Wave Capsule Pill
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "HI-SCORE",
                        color = Color(0xFF94A8B8),
                        fontSize = if (isWide) 12.sp else 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = hud.bestScore.toString().padStart(5, '0'),
                        color = Color.White,
                        fontSize = if (isWide) 17.sp else 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                val wavePillText = when {
                    isClassic -> "RETRO ARCADE • WAVE ${hud.totalWave.toString().padStart(2, '0')}"
                    hud.bossActive -> "LVL ${hud.sector} • BOSS FIGHT"
                    hud.waveInSector == hud.wavesPerLevel - 1 -> "LVL ${hud.sector} • W${hud.waveInSector}/${hud.wavesPerLevel} • BOSS NEXT"
                    else -> "LVL ${hud.sector} • WAVE ${hud.waveInSector}/${hud.wavesPerLevel}"
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x660B151D))
                        .border(1.dp, Color(0x448AA8C7), RoundedCornerShape(50))
                        .padding(horizontal = 10.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = wavePillText,
                        color = Color(0xFFB4C8D8),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            // Right: Stepped miniature cannon life icons + Frosted Pause chip
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                val iconCount = hud.lives.coerceIn(0, 6)
                if (iconCount > 0) {
                    Canvas(
                        modifier = Modifier
                            .width((iconCount * if (isWide) 24 else 18).dp)
                            .height(22.dp)
                    ) {
                        val step = size.width / iconCount
                        val s = if (isWide) 1.05f else 0.85f
                        for (i in 0 until iconCount) {
                            if (isClassic) {
                                sprites.drawClassicMiniCannonIcon(
                                    canvas = drawContext.canvas.nativeCanvas,
                                    cx = step * (i + 0.5f),
                                    cy = size.height * 0.52f,
                                    scale = s,
                                    color = 0xFF38FF9C.toInt()
                                )
                            } else {
                                sprites.drawMiniShipIcon(
                                    canvas = drawContext.canvas.nativeCanvas,
                                    cx = step * (i + 0.5f),
                                    cy = size.height * 0.52f,
                                    scale = s,
                                    color = primaryAccent.toArgbCompat()
                                )
                            }
                        }
                    }
                }
                PauseChip(accentColor = primaryAccent, onClick = onPause)
            }
        }

        // Boss HP bar directly underneath when Boss is active
        if (hud.bossActive) {
            Spacer(modifier = Modifier.height(6.dp))
            val phaseLabel = when {
                hud.bossPhase >= 3 -> "OVERDRIVE"
                hud.bossPhase == 2 -> "PHASE II"
                else -> "PHASE I"
            }
            val barColor = when {
                hud.bossPhase >= 3 -> Color(0xFFFFB02E)
                hud.bossShieldActive -> Color(0xFFFF4D6D)
                else -> Color(0xFFFF3B5C)
            }
            val statusText = if (hud.bossShieldActive) {
                "SHIELD • ${hud.bossAliveTurrets}/${hud.bossTotalTurrets} TURRETS"
            } else {
                "CORE EXPOSED"
            }
            val statusColor = if (hud.bossShieldActive) Color(0xFF00F0FF) else Color(0xFFFFE066)

            Column(
                modifier = Modifier.fillMaxWidth(if (isWide) 0.60f else 0.88f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${hud.bossName} • $phaseLabel",
                        color = barColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 1.1.sp
                    )
                    Text(
                        text = statusText,
                        color = statusColor,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
                if (hud.bossWeaponSummary.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(1.dp))
                    Text(
                        text = hud.bossWeaponSummary,
                        color = Color(0xFFB4C8D8),
                        fontSize = 8.sp,
                        fontWeight = FontWeight.SemiBold,
                        fontFamily = FontFamily.Monospace,
                        letterSpacing = 0.8.sp
                    )
                }
                Spacer(modifier = Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(9.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x99200812))
                        .border(1.dp, barColor.copy(alpha = 0.82f), RoundedCornerShape(4.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(hud.bossHpFraction.coerceIn(0f, 1f))
                            .background(barColor)
                    )
                    // Subtle phase threshold markers at 28% and 60%
                    Row(modifier = Modifier.fillMaxSize()) {
                        Spacer(modifier = Modifier.weight(0.28f))
                        Box(
                            modifier = Modifier
                                .width(1.5.dp)
                                .fillMaxHeight()
                                .background(Color.White.copy(alpha = 0.45f))
                        )
                        Spacer(modifier = Modifier.weight(0.32f))
                        Box(
                            modifier = Modifier
                                .width(1.5.dp)
                                .fillMaxHeight()
                                .background(Color.White.copy(alpha = 0.45f))
                        )
                        Spacer(modifier = Modifier.weight(0.40f))
                    }
                }
            }
        }

        // Transient wave/boss banner
        if (hud.bannerText.isNotEmpty() && hud.phase == GamePhase.PLAYING) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = hud.bannerText,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.5.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                    .border(1.dp, Color(0xFF00F0FF).copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
private fun FlexTabletopLayout(
    renderer: GameRenderer,
    engine: GameEngine,
    frameTickProvider: () -> Long,
    onRenderStage: (String) -> Unit,
    hud: HudSnapshot,
    profile: PlayerProfile,
    foldInfo: FoldLayoutInfo,
    colors: VoidColors,
    onDragDelta: (Float) -> Unit,
    onDash: (Float) -> Unit,
    onEmp: () -> Unit,
    onFireHeld: (Boolean) -> Unit,
    onPause: () -> Unit
) {
    val density = LocalDensity.current
    val hingeTopDp = with(density) { foldInfo.hingeTopPx.toDp() }
    val hingeHeightDp = with(density) { (foldInfo.hingeBottomPx - foldInfo.hingeTopPx).coerceAtLeast(12).toDp() }
    var lastSign by remember { mutableFloatStateOf(1f) }
    val moveOnLeft = profile.leftThumbMove

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Upper half above Fold 8 hinge: Full-bleed arena + floating top HUD
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (foldInfo.hingeTopPx > 0) Modifier.height(hingeTopDp)
                    else Modifier.weight(0.54f)
                )
        ) {
            GameArenaCanvas(
                renderer = renderer,
                engine = engine,
                frameTickProvider = frameTickProvider,
                onRenderStage = onRenderStage,
                modifier = Modifier.fillMaxSize()
            )
            FloatingArcadeTopHud(
                hud = hud,
                colors = colors,
                isWide = true,
                onPause = onPause,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }

        Spacer(modifier = Modifier.height(hingeHeightDp))

        // Lower half below hinge: Swapped Thumb Arcade Deck (Left: DASH/EMP, Right: Slide Rail)
        val isClassic = hud.mode == GameMode.CLASSIC_1978
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color(0xFF03070D))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val actionsBlock: @Composable (Modifier) -> Unit = { mod ->
                Row(
                    modifier = mod,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isClassic) {
                        CircularDashButton(
                            cooldownFraction = hud.dashCooldownFraction,
                            accentColor = colors.primary,
                            onTrigger = { onDash(lastSign) },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                        CircularEmpButton(
                            charge = hud.empCharge,
                            accentColor = colors.secondary,
                            onTrigger = onEmp,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                    if (!profile.autoFireEnabled) {
                        CircularFireButton(
                            accentColor = if (isClassic) colors.primary else Color(0xFF2BFF88),
                            onFireHeld = onFireHeld,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                        )
                    }
                }
            }

            val railBlock: @Composable (Modifier) -> Unit = { mod ->
                ThumbTrackPad(
                    accentColor = colors.primary,
                    panelColor = colors.panel,
                    label = "THRUST RAIL",
                    onDragDelta = { d ->
                        if (abs(d) > 0.001f) lastSign = if (d > 0f) 1f else -1f
                        onDragDelta(d)
                    },
                    modifier = mod
                )
            }

            if (moveOnLeft) {
                railBlock(Modifier.weight(0.42f).fillMaxHeight())
            } else if (!isClassic || !profile.autoFireEnabled) {
                actionsBlock(Modifier.weight(0.34f).fillMaxHeight())
            }

            NeonPanel(
                borderColor = colors.primary,
                panelColor = colors.panel,
                modifier = Modifier
                    .weight(if (isClassic && profile.autoFireEnabled) 0.36f else 0.24f)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = if (isClassic) "CLASSIC • W${hud.totalWave}"
                        else "LVL ${hud.sector} • W${hud.waveInSector}/${hud.wavesPerLevel}",
                        color = colors.primary,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "${hud.score}",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = if (isClassic) "HI ${hud.bestScore}" else "${hud.runStarCores} CORES",
                        color = Color(0xFFFFE066),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            if (moveOnLeft && (!isClassic || !profile.autoFireEnabled)) {
                actionsBlock(Modifier.weight(0.34f).fillMaxHeight())
            } else if (!moveOnLeft) {
                railBlock(Modifier.weight(0.42f).fillMaxHeight())
            }
        }
    }
}

@Composable
private fun SlidePillIndicator(
    thumbFractionProvider: () -> Float,
    activeProvider: () -> Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(Color(0x550C1720).copy(alpha = 0.48f), shape)
            .border(
                BorderStroke(1.2.dp, accentColor.copy(alpha = 0.42f)),
                shape
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val active = activeProvider()
            val thumbFraction = thumbFractionProvider()
            val cy = size.height * 0.5f
            val pad = 18f
            drawLine(
                color = accentColor.copy(alpha = if (active) 0.45f else 0.28f),
                start = Offset(pad, cy),
                end = Offset(size.width - pad, cy),
                strokeWidth = 3f,
                cap = StrokeCap.Round
            )
            val tx = pad + (size.width - pad * 2f) * thumbFraction.coerceIn(0f, 1f)
            drawCircle(
                color = accentColor.copy(alpha = if (active) 0.38f else 0.16f),
                radius = 18f,
                center = Offset(tx, cy)
            )
            drawCircle(
                color = if (active) Color.White else accentColor,
                radius = 10f,
                center = Offset(tx, cy)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("<", color = accentColor.copy(alpha = 0.7f), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
            Text(">", color = accentColor.copy(alpha = 0.7f), fontSize = 12.sp, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun CircularDashButton(
    cooldownFraction: Float,
    accentColor: Color,
    onTrigger: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ready = cooldownFraction <= 0.01f
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = if (ready) 0.42f else 0.26f), CircleShape)
            .border(
                BorderStroke(1.8.dp, if (ready) accentColor else accentColor.copy(alpha = 0.3f)),
                CircleShape
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    onTrigger()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val inset = 5.dp.toPx()
            val d = minOf(size.width, size.height) - inset * 2f
            if (d > 4f) {
                drawArc(
                    color = if (ready) accentColor else accentColor.copy(alpha = 0.65f),
                    startAngle = -90f,
                    sweepAngle = 360f * (1f - cooldownFraction.coerceIn(0f, 1f)),
                    useCenter = false,
                    style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
                    topLeft = Offset((size.width - d) * 0.5f, (size.height - d) * 0.5f),
                    size = androidx.compose.ui.geometry.Size(d, d)
                )
            }
        }
        Text(
            text = "DASH",
            color = if (ready) Color.White else Color(0xFF7D93AC),
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun CircularEmpButton(
    charge: Float,
    accentColor: Color,
    onTrigger: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ready = charge >= 0.999f
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(
                if (ready) accentColor.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.28f),
                CircleShape
            )
            .border(
                BorderStroke(if (ready) 2.4.dp else 1.5.dp, if (ready) accentColor else accentColor.copy(alpha = 0.35f)),
                CircleShape
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    onTrigger()
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val inset = 5.dp.toPx()
            val d = minOf(size.width, size.height) - inset * 2f
            if (d > 4f) {
                drawArc(
                    color = if (ready) Color.White else accentColor,
                    startAngle = -90f,
                    sweepAngle = 360f * charge.coerceIn(0f, 1f),
                    useCenter = false,
                    style = Stroke(width = 3.2.dp.toPx(), cap = StrokeCap.Round),
                    topLeft = Offset((size.width - d) * 0.5f, (size.height - d) * 0.5f),
                    size = androidx.compose.ui.geometry.Size(d, d)
                )
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "EMP",
                color = if (ready) Color.White else Color(0xFF9AB0C8),
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
            if (!ready) {
                Text(
                    text = "${(charge * 100).toInt()}%",
                    color = accentColor.copy(alpha = 0.85f),
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
    }
}

@Composable
private fun CircularFireButton(
    accentColor: Color,
    onFireHeld: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var held by remember { mutableStateOf(false) }
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(
                if (held) accentColor.copy(alpha = 0.34f) else Color(0x550C1720),
                CircleShape
            )
            .border(BorderStroke(1.5.dp, if (held) accentColor else Color(0x668AA8C7)), CircleShape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    held = true
                    onFireHeld(true)
                    down.consume()
                    try {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                        }
                    } finally {
                        held = false
                        onFireHeld(false)
                    }
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "FIRE",
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun ThumbTrackPad(
    accentColor: Color,
    panelColor: Color,
    label: String,
    onDragDelta: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var thumbXFraction by remember { mutableFloatStateOf(0.5f) }
    var active by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(panelColor.copy(alpha = 0.92f), shape)
            .border(
                BorderStroke(1.6.dp, accentColor.copy(alpha = if (active) 0.95f else 0.48f)),
                shape
            )
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    active = true
                    try {
                        var prevX = down.position.x
                        val width = size.width.coerceAtLeast(1).toFloat()
                        thumbXFraction = (prevX / width).coerceIn(0.08f, 0.92f)
                        down.consume()

                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            val dx = change.position.x - prevX
                            prevX = change.position.x
                            thumbXFraction = (prevX / width).coerceIn(0.08f, 0.92f)
                            if (abs(dx) > 0.01f) {
                                onDragDelta(dx / width)
                            }
                            change.consume()
                        }
                    } finally {
                        active = false
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cy = size.height * 0.52f
            drawLine(
                color = accentColor.copy(alpha = 0.28f),
                start = Offset(20f, cy),
                end = Offset(size.width - 20f, cy),
                strokeWidth = 4f,
                cap = StrokeCap.Round
            )
            val tx = size.width * thumbXFraction
            drawCircle(
                color = accentColor.copy(alpha = if (active) 0.35f else 0.16f),
                radius = 28f,
                center = Offset(tx, cy)
            )
            drawCircle(
                color = if (active) Color.White else accentColor,
                radius = 12f,
                center = Offset(tx, cy)
            )
        }
        Text(
            text = "<  $label  >",
            color = accentColor.copy(alpha = 0.8f),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 8.dp)
        )
    }
}

@Composable
private fun PauseChip(accentColor: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(Color(0x66121C24), shape)
            .border(1.dp, accentColor.copy(alpha = 0.45f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Text(
            text = "||",
            color = Color(0xFFD6E4F0),
            fontSize = 12.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace
        )
    }
}

private const val HUD_PUBLISH_INTERVAL_NS = 33_000_000L // ~30 Hz HUD updates

private fun Color.toArgbCompat(): Int {
    val a = (alpha * 255f).toInt().coerceIn(0, 255)
    val r = (red * 255f).toInt().coerceIn(0, 255)
    val g = (green * 255f).toInt().coerceIn(0, 255)
    val b = (blue * 255f).toInt().coerceIn(0, 255)
    return android.graphics.Color.argb(a, r, g, b)
}

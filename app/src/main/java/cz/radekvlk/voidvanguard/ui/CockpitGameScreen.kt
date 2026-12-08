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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import cz.radekvlk.voidvanguard.audio.SynthAudioEngine
import cz.radekvlk.voidvanguard.engine.GameEngine
import cz.radekvlk.voidvanguard.haptics.HapticController
import cz.radekvlk.voidvanguard.model.ControlLayoutMode
import cz.radekvlk.voidvanguard.model.FoldLayoutInfo
import cz.radekvlk.voidvanguard.model.FoldPosture
import cz.radekvlk.voidvanguard.model.GamePhase
import cz.radekvlk.voidvanguard.model.HudSnapshot
import cz.radekvlk.voidvanguard.model.PlayerProfile
import cz.radekvlk.voidvanguard.model.WeaponType
import cz.radekvlk.voidvanguard.render.GameCanvasView
import cz.radekvlk.voidvanguard.ui.theme.NeonPanel
import cz.radekvlk.voidvanguard.ui.theme.VoidColors
import cz.radekvlk.voidvanguard.ui.theme.toVoidColors

@Composable
fun CockpitGameScreen(
    engine: GameEngine,
    profile: PlayerProfile,
    foldInfo: FoldLayoutInfo,
    audioEngine: SynthAudioEngine,
    hapticController: HapticController,
    onUpdateProfile: (PlayerProfile) -> Unit,
    onRunEnded: (HudSnapshot) -> Unit,
    onRestartRun: () -> Unit,
    onOpenHangar: () -> Unit,
    onExitToTitle: () -> Unit
) {
    val context = LocalContext.current
    val colors = profile.selectedTheme.toVoidColors()
    var hud by remember { mutableStateOf(engine.snapshotHud()) }
    var showSettings by remember { mutableStateOf(false) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    var outcomeRecordedForPhase by remember { mutableStateOf<GamePhase?>(null) }

    val canvasView = remember {
        GameCanvasView(
            context = context,
            engine = engine,
            onHudSnapshot = { snapshot -> hud = snapshot },
            onSoundEvents = { events -> audioEngine.playAll(events) },
            onHapticEvents = { events -> hapticController.triggerAll(events) }
        )
    }

    DisposableEffect(Unit) {
        onDispose { canvasView.stopLoop() }
    }

    LaunchedEffect(profile) {
        engine.updateProfile(profile)
        audioEngine.enabled = profile.sfxEnabled
        hapticController.enabled = profile.hapticsEnabled
        canvasView.directTouchDragEnabled =
            foldInfo.posture == FoldPosture.UNFOLDED_WIDE &&
                profile.controlLayoutMode == ControlLayoutMode.FULL_BLEED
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
        canvasView.directTouchDragEnabled =
            foldInfo.posture == FoldPosture.UNFOLDED_WIDE &&
                profile.controlLayoutMode == ControlLayoutMode.FULL_BLEED
    }

    // Persist star cores & high score once when run finishes or sector clears
    LaunchedEffect(hud.phase) {
        if (hud.phase == GamePhase.GAME_OVER || hud.phase == GamePhase.VICTORY) {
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
            FoldPosture.UNFOLDED_WIDE -> {
                if (profile.controlLayoutMode == ControlLayoutMode.COCKPIT) {
                    UnfoldedCockpitLayout(
                        canvasView = canvasView,
                        hud = hud,
                        profile = profile,
                        colors = colors,
                        onDragDelta = { canvasView.addNormalizedDragDelta(it) },
                        onDash = { canvasView.requestDash(it) },
                        onEmp = { canvasView.requestEmp() },
                        onFireHeld = { canvasView.setManualFireHeld(it) },
                        onToggleAutoFire = {
                            onUpdateProfile(profile.copy(autoFireEnabled = !profile.autoFireEnabled))
                        },
                        onPause = {
                            engine.setPaused(true)
                            hud = engine.snapshotHud()
                        }
                    )
                } else {
                    UnfoldedFullBleedLayout(
                        canvasView = canvasView,
                        hud = hud,
                        profile = profile,
                        colors = colors,
                        onDash = { canvasView.requestDash(0f) },
                        onEmp = { canvasView.requestEmp() },
                        onFireHeld = { canvasView.setManualFireHeld(it) },
                        onPause = {
                            engine.setPaused(true)
                            hud = engine.snapshotHud()
                        }
                    )
                }
            }

            FoldPosture.FLEX_TABLETOP -> {
                FlexTabletopLayout(
                    canvasView = canvasView,
                    hud = hud,
                    profile = profile,
                    foldInfo = foldInfo,
                    colors = colors,
                    onDragDelta = { canvasView.addNormalizedDragDelta(it) },
                    onDash = { canvasView.requestDash(it) },
                    onEmp = { canvasView.requestEmp() },
                    onFireHeld = { canvasView.setManualFireHeld(it) },
                    onPause = {
                        engine.setPaused(true)
                        hud = engine.snapshotHud()
                    }
                )
            }

            FoldPosture.FOLDED_COVER -> {
                FoldedCoverLayout(
                    canvasView = canvasView,
                    hud = hud,
                    profile = profile,
                    colors = colors,
                    onDragDelta = { canvasView.addNormalizedDragDelta(it) },
                    onDash = { canvasView.requestDash(it) },
                    onEmp = { canvasView.requestEmp() },
                    onFireHeld = { canvasView.setManualFireHeld(it) },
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
                onResume = {
                    engine.setPaused(false)
                    hud = engine.snapshotHud()
                },
                onNextSector = {
                    engine.advanceAfterSectorClear()
                    hud = engine.snapshotHud()
                },
                onRestart = onRestartRun,
                onOpenHangar = onOpenHangar,
                onOpenSettings = { showSettings = true },
                onExitToTitle = onExitToTitle
            )
        }

        if (showSettings) {
            SettingsOverlay(
                profile = profile,
                onUpdateProfile = onUpdateProfile,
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

@Composable
private fun UnfoldedCockpitLayout(
    canvasView: GameCanvasView,
    hud: HudSnapshot,
    profile: PlayerProfile,
    colors: VoidColors,
    onDragDelta: (Float) -> Unit,
    onDash: (Float) -> Unit,
    onEmp: () -> Unit,
    onFireHeld: (Boolean) -> Unit,
    onToggleAutoFire: () -> Unit,
    onPause: () -> Unit
) {
    var lastDragSign by remember { mutableFloatStateOf(1f) }

    Row(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .safeDrawingPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // LEFT WING (19% width): Telemetry + Left-Thumb Ergonomic Rail
        Column(
            modifier = Modifier
                .weight(0.19f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NeonPanel(borderColor = colors.primary, panelColor = colors.panel) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "SEC ${hud.sector} • W${hud.waveInSector}/5",
                                color = colors.primary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace
                            )
                            Text(
                                text = hud.sectorName,
                                color = colors.textMuted,
                                fontSize = 9.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1
                            )
                        }
                        PauseChip(colors = colors, onClick = onPause)
                    }

                    HullIntegrityBar(lives = hud.lives, maxLives = hud.maxLives, colors = colors)
                    ComboIndicator(combo = hud.combo, fraction = hud.comboTimerFraction, colors = colors)
                }
            }

            // Left-thumb ergonomic control pad
            ThumbTrackPad(
                accentColor = colors.primary,
                panelColor = colors.panel,
                label = "THRUST RAIL",
                onDragDelta = { delta ->
                    if (kotlin.math.abs(delta) > 0.001f) {
                        lastDragSign = if (delta > 0f) 1f else -1f
                    }
                    onDragDelta(delta)
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        }

        // CENTER TACTICAL ARENA (62% width)
        Box(
            modifier = Modifier
                .weight(0.62f)
                .fillMaxHeight()
        ) {
            ArenaHost(canvasView = canvasView, hud = hud, colors = colors)
        }

        // RIGHT WING (19% width): Score + Weapon + Tactical Abilities
        Column(
            modifier = Modifier
                .weight(0.19f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NeonPanel(borderColor = colors.secondary, panelColor = colors.panel) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "SCORE",
                        color = colors.textMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "${hud.score}",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "BEST ${hud.bestScore}",
                            color = colors.textMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "${hud.runStarCores} C",
                            color = Color(0xFFFFE066),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    WeaponBadge(hud = hud, colors = colors)
                    AutoFireChip(enabled = profile.autoFireEnabled, colors = colors, onClick = onToggleAutoFire)
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!profile.autoFireEnabled) {
                    HoldFireButton(
                        accentColor = colors.secondary,
                        onFireHeld = onFireHeld,
                        modifier = Modifier
                            .weight(0.9f)
                            .fillMaxWidth()
                    )
                }

                DashActionPad(
                    cooldownFraction = hud.dashCooldownFraction,
                    accentColor = colors.primary,
                    onTrigger = { onDash(lastDragSign) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )

                EmpActionPad(
                    charge = hud.empCharge,
                    accentColor = colors.secondary,
                    onTrigger = onEmp,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun UnfoldedFullBleedLayout(
    canvasView: GameCanvasView,
    hud: HudSnapshot,
    profile: PlayerProfile,
    colors: VoidColors,
    onDash: () -> Unit,
    onEmp: () -> Unit,
    onFireHeld: (Boolean) -> Unit,
    onPause: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
    ) {
        ArenaHost(canvasView = canvasView, hud = hud, colors = colors)

        // Minimal translucent top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "S${hud.sector}-W${hud.waveInSector}",
                    color = colors.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
                HullIntegrityBar(lives = hud.lives, maxLives = hud.maxLives, colors = colors, compact = true)
            }
            Text(
                text = "${hud.score}  (x${hud.combo})",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
            PauseChip(colors = colors, onClick = onPause)
        }

        // Floating corner action buttons
        Row(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (!profile.autoFireEnabled) {
                HoldFireButton(
                    accentColor = colors.secondary,
                    onFireHeld = onFireHeld,
                    modifier = Modifier.size(86.dp)
                )
            }
            DashActionPad(
                cooldownFraction = hud.dashCooldownFraction,
                accentColor = colors.primary,
                onTrigger = onDash,
                modifier = Modifier.size(86.dp)
            )
            EmpActionPad(
                charge = hud.empCharge,
                accentColor = colors.secondary,
                onTrigger = onEmp,
                modifier = Modifier.size(86.dp)
            )
        }
    }
}

@Composable
private fun FlexTabletopLayout(
    canvasView: GameCanvasView,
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Upper half above Fold 8 hinge: Pure unobstructed arena
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (foldInfo.hingeTopPx > 0) Modifier.height(hingeTopDp)
                    else Modifier.weight(0.54f)
                )
        ) {
            ArenaHost(canvasView = canvasView, hud = hud, colors = colors)
        }

        Spacer(modifier = Modifier.height(hingeHeightDp))

        // Lower half below hinge: Illuminated Cyber-Arcade Deck
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .background(Color(0xFF03070D))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ThumbTrackPad(
                accentColor = colors.primary,
                panelColor = colors.panel,
                label = "ARCADE RAIL",
                onDragDelta = { d ->
                    if (kotlin.math.abs(d) > 0.001f) lastSign = if (d > 0f) 1f else -1f
                    onDragDelta(d)
                },
                modifier = Modifier
                    .weight(0.42f)
                    .fillMaxHeight()
            )

            NeonPanel(
                borderColor = colors.primary,
                panelColor = colors.panel,
                modifier = Modifier
                    .weight(0.24f)
                    .fillMaxHeight()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(10.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "S${hud.sector}-W${hud.waveInSector}",
                            color = colors.primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        PauseChip(colors = colors, onClick = onPause)
                    }
                    Text(
                        text = "${hud.score}",
                        color = Color.White,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace
                    )
                    HullIntegrityBar(lives = hud.lives, maxLives = hud.maxLives, colors = colors, compact = true)
                    WeaponBadge(hud = hud, colors = colors)
                }
            }

            Row(
                modifier = Modifier
                    .weight(0.34f)
                    .fillMaxHeight(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!profile.autoFireEnabled) {
                    HoldFireButton(
                        accentColor = colors.secondary,
                        onFireHeld = onFireHeld,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    )
                }
                DashActionPad(
                    cooldownFraction = hud.dashCooldownFraction,
                    accentColor = colors.primary,
                    onTrigger = { onDash(lastSign) },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
                EmpActionPad(
                    charge = hud.empCharge,
                    accentColor = colors.secondary,
                    onTrigger = onEmp,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                )
            }
        }
    }
}

@Composable
private fun FoldedCoverLayout(
    canvasView: GameCanvasView,
    hud: HudSnapshot,
    profile: PlayerProfile,
    colors: VoidColors,
    onDragDelta: (Float) -> Unit,
    onDash: (Float) -> Unit,
    onEmp: () -> Unit,
    onFireHeld: (Boolean) -> Unit,
    onPause: () -> Unit
) {
    var lastSign by remember { mutableFloatStateOf(1f) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .safeDrawingPadding()
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Compact cover header
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "S${hud.sector}-W${hud.waveInSector} • x${hud.combo}",
                color = colors.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "${hud.score}",
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HullIntegrityBar(lives = hud.lives, maxLives = hud.maxLives, colors = colors, compact = true)
                PauseChip(colors = colors, onClick = onPause)
            }
        }

        // Playfield above thumb area
        Box(
            modifier = Modifier
                .weight(0.74f)
                .fillMaxWidth()
        ) {
            ArenaHost(canvasView = canvasView, hud = hud, colors = colors)
        }

        // Lower thumb deck
        Row(
            modifier = Modifier
                .weight(0.26f)
                .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ThumbTrackPad(
                accentColor = colors.primary,
                panelColor = colors.panel,
                label = "SLIDE",
                onDragDelta = { d ->
                    if (kotlin.math.abs(d) > 0.001f) lastSign = if (d > 0f) 1f else -1f
                    onDragDelta(d)
                },
                modifier = Modifier
                    .weight(0.58f)
                    .fillMaxHeight()
            )
            if (!profile.autoFireEnabled) {
                HoldFireButton(
                    accentColor = colors.secondary,
                    onFireHeld = onFireHeld,
                    modifier = Modifier
                        .weight(0.2f)
                        .fillMaxHeight()
                )
            }
            DashActionPad(
                cooldownFraction = hud.dashCooldownFraction,
                accentColor = colors.primary,
                onTrigger = { onDash(lastSign) },
                modifier = Modifier
                    .weight(0.21f)
                    .fillMaxHeight()
            )
            EmpActionPad(
                charge = hud.empCharge,
                accentColor = colors.secondary,
                onTrigger = onEmp,
                modifier = Modifier
                    .weight(0.21f)
                    .fillMaxHeight()
            )
        }
    }
}

@Composable
private fun ArenaHost(
    canvasView: GameCanvasView,
    hud: HudSnapshot,
    colors: VoidColors
) {
    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            factory = { canvasView },
            modifier = Modifier.fillMaxSize()
        )

        if (hud.bossActive) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
                    .fillMaxWidth(0.68f),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = hud.bossName,
                    color = colors.danger,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.4.sp
                )
                Spacer(modifier = Modifier.height(3.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(7.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0xFF200A14))
                        .border(1.dp, colors.danger.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .fillMaxWidth(hud.bossHpFraction.coerceIn(0f, 1f))
                            .background(colors.danger)
                    )
                }
            }
        }

        if (hud.bannerText.isNotEmpty() && hud.phase == GamePhase.PLAYING) {
            Text(
                text = hud.bannerText,
                color = Color.White,
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.6.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = if (hud.bossActive) 44.dp else 20.dp)
                    .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                    .border(1.dp, colors.primary.copy(alpha = 0.65f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            )
        }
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
                        if (kotlin.math.abs(dx) > 0.01f) {
                            onDragDelta(dx / width)
                        }
                        change.consume()
                    }
                    active = false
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
private fun DashActionPad(
    cooldownFraction: Float,
    accentColor: Color,
    onTrigger: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ready = cooldownFraction <= 0.01f
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                if (ready) accentColor.copy(alpha = 0.22f) else Color(0xFF070C14),
                shape
            )
            .border(
                BorderStroke(1.6.dp, if (ready) accentColor else accentColor.copy(alpha = 0.32f)),
                shape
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
            val r = minOf(size.width, size.height) * 0.34f
            drawCircle(
                color = accentColor.copy(alpha = 0.18f),
                radius = r,
                style = Stroke(width = 4f)
            )
            val sweep = 360f * (1f - cooldownFraction.coerceIn(0f, 1f))
            drawArc(
                color = if (ready) accentColor else accentColor.copy(alpha = 0.55f),
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                style = Stroke(width = 5f, cap = StrokeCap.Round),
                topLeft = Offset(size.width * 0.5f - r, size.height * 0.5f - r),
                size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "DASH",
                color = if (ready) Color.White else Color(0xFF7D93AC),
                fontSize = 13.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = if (ready) "READY" else "SYNC",
                color = accentColor.copy(alpha = if (ready) 0.9f else 0.5f),
                fontSize = 9.sp,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun EmpActionPad(
    charge: Float,
    accentColor: Color,
    onTrigger: () -> Unit,
    modifier: Modifier = Modifier
) {
    val ready = charge >= 0.999f
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(
                if (ready) accentColor.copy(alpha = 0.28f) else Color(0xFF070C14),
                shape
            )
            .border(
                BorderStroke(if (ready) 2.2.dp else 1.4.dp, if (ready) accentColor else accentColor.copy(alpha = 0.32f)),
                shape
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
            val r = minOf(size.width, size.height) * 0.34f
            drawCircle(
                color = accentColor.copy(alpha = 0.16f),
                radius = r,
                style = Stroke(width = 4f)
            )
            drawArc(
                color = if (ready) Color.White else accentColor,
                startAngle = -90f,
                sweepAngle = 360f * charge.coerceIn(0f, 1f),
                useCenter = false,
                style = Stroke(width = 5f, cap = StrokeCap.Round),
                topLeft = Offset(size.width * 0.5f - r, size.height * 0.5f - r),
                size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "EMP",
                color = if (ready) Color.White else Color(0xFF8EA5BD),
                fontSize = 13.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = if (ready) "NOVA!" else "${(charge * 100).toInt()}%",
                color = if (ready) accentColor else accentColor.copy(alpha = 0.7f),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
        }
    }
}

@Composable
private fun HoldFireButton(
    accentColor: Color,
    onFireHeld: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    var held by remember { mutableStateOf(false) }
    val shape = RoundedCornerShape(14.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(accentColor.copy(alpha = if (held) 0.35f else 0.16f), shape)
            .border(BorderStroke(1.6.dp, accentColor), shape)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    held = true
                    onFireHeld(true)
                    down.consume()
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                    }
                    held = false
                    onFireHeld(false)
                }
            },
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "FIRE",
            color = Color.White,
            fontSize = 14.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun HullIntegrityBar(
    lives: Int,
    maxLives: Int,
    colors: VoidColors,
    compact: Boolean = false
) {
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        if (!compact) {
            Text(
                text = "HULL",
                color = colors.textMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier.padding(end = 4.dp)
            )
        }
        for (i in 1..maxLives.coerceAtLeast(1)) {
            Box(
                modifier = Modifier
                    .width(if (compact) 11.dp else 16.dp)
                    .height(if (compact) 7.dp else 9.dp)
                    .background(
                        if (i <= lives) colors.shield else Color(0xFF1F2B38),
                        RoundedCornerShape(2.dp)
                    )
            )
        }
    }
}

@Composable
private fun ComboIndicator(combo: Int, fraction: Float, colors: VoidColors) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "COMBO",
                color = colors.textMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "x$combo",
                color = if (combo > 1) colors.secondary else colors.textMuted,
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .background(Color(0xFF18222D), RoundedCornerShape(2.dp))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction)
                    .background(colors.secondary, RoundedCornerShape(2.dp))
            )
        }
    }
}

@Composable
private fun WeaponBadge(hud: HudSnapshot, colors: VoidColors) {
    val accent = Color(hud.activeWeapon.accentColorArgb)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(accent.copy(alpha = 0.12f), RoundedCornerShape(8.dp))
            .border(1.dp, accent.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 5.dp)
    ) {
        Text(
            text = hud.activeWeapon.shortLabel + if (hud.wingmanActive) " + WING" else "",
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
        if (hud.activeWeapon != WeaponType.TWIN_PLASMA) {
            Spacer(modifier = Modifier.height(3.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(Color(0xFF1B2430))
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxHeight()
                        .fillMaxWidth(hud.weaponTimerFraction)
                        .background(accent)
                )
            }
        }
    }
}

@Composable
private fun AutoFireChip(enabled: Boolean, colors: VoidColors, onClick: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(if (enabled) colors.shield.copy(alpha = 0.16f) else Color(0xFF101822), shape)
            .border(1.dp, if (enabled) colors.shield.copy(alpha = 0.65f) else Color(0xFF334354), shape)
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (enabled) "AUTO-FIRE: ON" else "AUTO-FIRE: OFF",
            color = if (enabled) colors.shield else colors.textMuted,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun PauseChip(colors: VoidColors, onClick: () -> Unit) {
    val shape = RoundedCornerShape(6.dp)
    Box(
        modifier = Modifier
            .clip(shape)
            .background(colors.primary.copy(alpha = 0.14f), shape)
            .border(1.dp, colors.primary.copy(alpha = 0.6f), shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = "||",
            color = Color.White,
            fontSize = 11.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace
        )
    }
}

package cz.radekvlk.voidvanguard.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.radekvlk.voidvanguard.BuildConfig
import cz.radekvlk.voidvanguard.data.HighScoreEntry
import cz.radekvlk.voidvanguard.data.LeaderboardLogic
import cz.radekvlk.voidvanguard.data.OnlineScoreEntry
import cz.radekvlk.voidvanguard.data.OnlineSyncStatus
import cz.radekvlk.voidvanguard.model.ControlLayoutMode
import cz.radekvlk.voidvanguard.model.DifficultyLevel
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.GamePhase
import cz.radekvlk.voidvanguard.model.HudSnapshot
import cz.radekvlk.voidvanguard.model.PlayerProfile
import cz.radekvlk.voidvanguard.ui.theme.NeonActionButton
import cz.radekvlk.voidvanguard.ui.theme.NeonPanel
import cz.radekvlk.voidvanguard.ui.theme.VoidColors
import cz.radekvlk.voidvanguard.ui.theme.toVoidColors
import kotlin.math.roundToInt

@Composable
fun GamePhaseOverlay(
    hud: HudSnapshot,
    profile: PlayerProfile,
    leaderboardEntries: List<HighScoreEntry>,
    onlineEntries: Map<GameMode, List<OnlineScoreEntry>>,
    currentPlayerId: String,
    onlineStatus: OnlineSyncStatus,
    lastOnlineRank: Int?,
    hasSavedHighScore: Boolean,
    savedHighScoreId: Long?,
    onSaveHighScore: (String) -> Unit,
    onOpenLeaderboard: () -> Unit,
    onResume: () -> Unit,
    onNextSector: () -> Unit,
    onContinueEndless: () -> Unit = {},
    onRestart: () -> Unit,
    onOpenHangar: () -> Unit,
    onOpenSettings: () -> Unit,
    onExitToTitle: () -> Unit
) {
    val colors = profile.selectedTheme.toVoidColors()
    val isClassic = hud.mode == GameMode.CLASSIC_1978
    val title: String
    val subtitle: String
    val accent: Color

    when (hud.phase) {
        GamePhase.PAUSED -> {
            title = "SYSTEM PAUSED"
            subtitle = if (isClassic) {
                "RETRO ARCADE • WAVE ${hud.totalWave}"
            } else {
                "LEVEL ${hud.sector} • WAVE ${hud.waveInSector}/${hud.wavesPerLevel}"
            }
            accent = colors.primary
        }
        GamePhase.SECTOR_CLEAR -> {
            title = "LEVEL ${hud.sector} COMPLETE"
            subtitle = "BOSS DEFEATED • BUNKERS REPAIRED"
            accent = colors.shield
        }
        GamePhase.VICTORY -> {
            title = "VICTORY! MISSION COMPLETE"
            subtitle = "OMEGA OVERLORD DESTROYED • ALL 5 LEVELS CLEARED"
            accent = colors.shield
        }
        GamePhase.GAME_OVER -> {
            title = if (isClassic) "GAME OVER" else "HULL BREACH"
            subtitle = if (isClassic) {
                "RETRO ARCADE • WAVE ${hud.totalWave}"
            } else {
                "LEVEL ${hud.sector} • WAVE ${hud.waveInSector}"
            }
            accent = colors.danger
        }
        else -> return
    }

    val isEndPhase = hud.phase == GamePhase.GAME_OVER || hud.phase == GamePhase.VICTORY
    val qualifiesLocal = isEndPhase && LeaderboardLogic.qualifies(leaderboardEntries, hud.mode, hud.score, hud.difficulty)
    val canSaveScore = isEndPhase && hud.score > 0
    val predictedRank = if (qualifiesLocal) {
        LeaderboardLogic.predictedRank(leaderboardEntries, hud.mode, hud.score, hud.difficulty)
    } else {
        null
    }
    var pilotInput by remember(hud.phase, hud.score) { mutableStateOf(profile.lastPilotName) }
    val topOnlineEntries = remember(onlineEntries, hud.mode, hud.difficulty) {
        onlineEntries[hud.mode].orEmpty()
            .filter { it.difficulty == hud.difficulty }
            .take(5)
    }
    val topLocalEntries = remember(leaderboardEntries, hud.mode, hud.difficulty) {
        LeaderboardLogic.entriesForMode(leaderboardEntries, hud.mode, hud.difficulty).take(5)
    }

    val ensureSavedThen: (() -> Unit) -> Unit = { action ->
        if (canSaveScore && (!hasSavedHighScore || LeaderboardLogic.sanitizePilotName(pilotInput) != profile.lastPilotName)) {
            onSaveHighScore(pilotInput)
        }
        action()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.80f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            ),
        contentAlignment = Alignment.Center
    ) {
        NeonPanel(
            borderColor = accent,
            panelColor = colors.panel,
            modifier = Modifier
                .widthIn(max = 480.dp)
                .fillMaxWidth(0.92f)
                .padding(14.dp),
            borderAlpha = 0.85f
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = title,
                    color = accent,
                    fontSize = 21.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.5.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    color = colors.textMuted,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace
                )
                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    StatCell("SCORE", hud.score.toString().padStart(5, '0'), colors.primary)
                    StatCell("HI-SCORE", hud.bestScore.toString().padStart(5, '0'), Color(0xFFFFE066))
                    if (isClassic) {
                        StatCell("WAVE", "W${hud.totalWave}", colors.textPrimary)
                    } else {
                        StatCell("CORES", "+${hud.runStarCores}", Color(0xFFFFE066))
                    }
                }

                if (canSaveScore) {
                    Spacer(modifier = Modifier.height(14.dp))
                    val nameChanged = LeaderboardLogic.sanitizePilotName(pilotInput) != profile.lastPilotName
                    val statusHeadline = when {
                        !hasSavedHighScore && predictedRank == 1 -> "★ NEW #1 HIGH SCORE! ★"
                        !hasSavedHighScore && predictedRank != null -> "TOP 10 RECORD #$predictedRank • SYNC ONLINE"
                        !hasSavedHighScore -> "SUBMIT SCORE TO SHARED BOARD"
                        onlineStatus == OnlineSyncStatus.SYNCING -> "SYNCING SCORE ONLINE..."
                        lastOnlineRank != null -> "★ SAVED • ${hud.difficulty.displayName} RANK #$lastOnlineRank ★"
                        onlineStatus == OnlineSyncStatus.OFFLINE -> "SAVED LOCALLY • WILL SYNC ONLINE"
                        else -> "★ SCORE SAVED & SYNCED ★"
                    }
                    val statusColor = when {
                        lastOnlineRank == 1 || predictedRank == 1 -> Color(0xFFFFE066)
                        lastOnlineRank != null -> Color(0xFF00F0FF)
                        onlineStatus == OnlineSyncStatus.OFFLINE -> colors.secondary
                        else -> Color(0xFFFFE066)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF0A140E))
                            .border(1.3.dp, statusColor.copy(alpha = 0.72f), RoundedCornerShape(10.dp))
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = statusHeadline,
                            color = statusColor,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black.copy(alpha = 0.75f))
                                    .border(1.2.dp, colors.primary.copy(alpha = 0.75f), RoundedCornerShape(8.dp))
                                    .padding(horizontal = 12.dp, vertical = 10.dp)
                            ) {
                                if (pilotInput.isEmpty()) {
                                    Text(
                                        text = "PILOT (MAX 8)",
                                        color = colors.textMuted.copy(alpha = 0.6f),
                                        fontSize = 13.sp,
                                        fontFamily = FontFamily.Monospace
                                    )
                                }
                                BasicTextField(
                                    value = pilotInput,
                                    onValueChange = { raw ->
                                        pilotInput = raw.uppercase()
                                            .filter { it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }
                                            .take(8)
                                    },
                                    singleLine = true,
                                    cursorBrush = SolidColor(colors.primary),
                                    textStyle = TextStyle(
                                        color = Color.White,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace
                                    ),
                                    keyboardOptions = KeyboardOptions(
                                        capitalization = KeyboardCapitalization.Characters,
                                        imeAction = ImeAction.Done
                                    ),
                                    keyboardActions = KeyboardActions(
                                        onDone = { onSaveHighScore(pilotInput) }
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            NeonActionButton(
                                label = when {
                                    !hasSavedHighScore -> "SAVE"
                                    nameChanged -> "UPDATE"
                                    else -> "SAVED ✓"
                                },
                                accentColor = if (!hasSavedHighScore || nameChanged) Color(0xFFFFE066) else colors.primary,
                                onClick = { onSaveHighScore(pilotInput) },
                                fontSize = 12.sp,
                                verticalPadding = 10.dp
                            )
                        }
                    }
                }

                if (isEndPhase && (topOnlineEntries.isNotEmpty() || topLocalEntries.isNotEmpty())) {
                    Spacer(modifier = Modifier.height(14.dp))
                    val showingOnline = topOnlineEntries.isNotEmpty()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color.Black.copy(alpha = 0.45f))
                            .border(1.dp, colors.primary.copy(alpha = 0.30f), RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (showingOnline) {
                                "SHARED ${hud.mode.title} • ${hud.difficulty.displayName} TOP 5"
                            } else {
                                "${hud.mode.title} • ${hud.difficulty.displayName} TOP 5"
                            },
                            color = colors.primary,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.1.sp
                        )
                        if (showingOnline) {
                            topOnlineEntries.forEachIndexed { idx, entry ->
                                val isMine = entry.playerId == currentPlayerId
                                val rowColor = when {
                                    isMine -> Color(0xFF00F0FF)
                                    idx == 0 -> Color(0xFFFFE066)
                                    else -> colors.textPrimary
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (isMine) Color(0xFF00F0FF).copy(alpha = 0.14f) else Color.Transparent,
                                            RoundedCornerShape(4.dp)
                                        )
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (idx == 0) "#1 ★" else "#${idx + 1}",
                                        color = rowColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.width(36.dp)
                                    )
                                    Text(
                                        text = if (isMine) "${entry.pilotName} (YOU)" else entry.pilotName,
                                        color = rowColor,
                                        fontSize = 11.sp,
                                        fontWeight = if (isMine) FontWeight.Black else FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.weight(1f)
                                    )
                                    val diffColor = difficultyBadgeColor(entry.difficulty)
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = formatDimLeadingZeroScore(entry.score, brightColor = rowColor),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = if (entry.mode == GameMode.CLASSIC_1978) {
                                                    "W${entry.waveReached}"
                                                } else {
                                                    "LVL ${entry.sectorReached}-${entry.waveReached}"
                                                },
                                                color = colors.textMuted,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                            Text(
                                                text = entry.difficulty.displayName,
                                                color = diffColor,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Black,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            topLocalEntries.forEachIndexed { idx, entry ->
                                val isMine = savedHighScoreId != null && entry.id == savedHighScoreId
                                val rowColor = when {
                                    isMine -> Color(0xFFFFE066)
                                    idx == 0 -> Color(0xFFFFE066)
                                    else -> colors.textPrimary
                                }
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            if (isMine) Color(0xFFFFE066).copy(alpha = 0.14f) else Color.Transparent,
                                            RoundedCornerShape(4.dp)
                                        )
                                        .padding(horizontal = 4.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (idx == 0) "#1 ★" else "#${idx + 1}",
                                        color = rowColor,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.width(36.dp)
                                    )
                                    Text(
                                        text = entry.pilotName,
                                        color = rowColor,
                                        fontSize = 11.sp,
                                        fontWeight = if (isMine) FontWeight.Black else FontWeight.SemiBold,
                                        fontFamily = FontFamily.Monospace,
                                        modifier = Modifier.weight(1f)
                                    )
                                    val diffColor = difficultyBadgeColor(entry.difficulty)
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = formatDimLeadingZeroScore(entry.score, brightColor = rowColor),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Text(
                                                text = if (entry.mode == GameMode.CLASSIC_1978) {
                                                    "W${entry.waveReached}"
                                                } else {
                                                    "LVL ${entry.sectorReached}-${entry.waveReached}"
                                                },
                                                color = colors.textMuted,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                            Text(
                                                text = entry.difficulty.displayName,
                                                color = diffColor,
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Black,
                                                fontFamily = FontFamily.Monospace,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(18.dp))

                when (hud.phase) {
                    GamePhase.PAUSED -> {
                        val exitLabel = if (hud.score > 0 && !hasSavedHighScore) "SAVE & EXIT TO MENU" else "EXIT TO COMMAND"
                        NeonActionButton("RESUME", colors.primary, onResume, Modifier.fillMaxWidth())
                        Spacer(modifier = Modifier.height(10.dp))
                        NeonActionButton("SETTINGS", colors.secondary, onOpenSettings, Modifier.fillMaxWidth())
                        Spacer(modifier = Modifier.height(10.dp))
                        NeonActionButton("RESTART RUN", colors.shield, onRestart, Modifier.fillMaxWidth())
                        Spacer(modifier = Modifier.height(10.dp))
                        NeonActionButton(exitLabel, colors.danger, onExitToTitle, Modifier.fillMaxWidth())
                    }
                    GamePhase.SECTOR_CLEAR -> {
                        val exitLabel = if (hud.score > 0 && !hasSavedHighScore) "SAVE & EXIT TO MENU" else "EXIT TO COMMAND"
                        NeonActionButton("LAUNCH LEVEL ${hud.sector + 1}", colors.shield, onNextSector, Modifier.fillMaxWidth())
                        Spacer(modifier = Modifier.height(10.dp))
                        NeonActionButton(exitLabel, colors.primary, onExitToTitle, Modifier.fillMaxWidth())
                    }
                    GamePhase.VICTORY, GamePhase.GAME_OVER -> {
                        if (hud.phase == GamePhase.VICTORY) {
                            NeonActionButton(
                                label = "CONTINUE TO LEVEL 6+",
                                accentColor = colors.shield,
                                onClick = onContinueEndless,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                        }
                        NeonActionButton(
                            label = if (hud.phase == GamePhase.VICTORY && hud.mode == GameMode.CAMPAIGN) {
                                "NEW CAMPAIGN (LEVEL 1)"
                            } else {
                                "PLAY AGAIN"
                            },
                            accentColor = colors.primary,
                            onClick = { ensureSavedThen(onRestart) },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            NeonActionButton(
                                label = "HIGH SCORES",
                                accentColor = Color(0xFFFFE066),
                                onClick = { ensureSavedThen(onOpenLeaderboard) },
                                modifier = Modifier.weight(1f),
                                fontSize = 12.sp
                            )
                            if (!isClassic) {
                                NeonActionButton(
                                    label = "HANGAR",
                                    accentColor = colors.secondary,
                                    onClick = { ensureSavedThen(onOpenHangar) },
                                    modifier = Modifier.weight(1f),
                                    fontSize = 12.sp
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        NeonActionButton(
                            label = "COMMAND DECK",
                            accentColor = colors.shield,
                            onClick = { ensureSavedThen(onExitToTitle) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    else -> Unit
                }
            }
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            color = Color(0xFF7B90A8),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
        Text(
            text = value,
            color = color,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
fun SettingsOverlay(
    profile: PlayerProfile,
    onUpdateProfile: (PlayerProfile) -> Unit,
    onCheckUpdates: (() -> Unit)? = null,
    onOpenDiagnostics: (() -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val colors = profile.selectedTheme.toVoidColors()
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.82f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            ),
        contentAlignment = Alignment.Center
    ) {
        NeonPanel(
            borderColor = colors.primary,
            panelColor = colors.panel,
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(0.92f)
                .padding(16.dp),
            borderAlpha = 0.85f
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(22.dp)
            ) {
                Text(
                    text = "SYSTEM SETTINGS",
                    color = colors.primary,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.4.sp
                )
                Spacer(modifier = Modifier.height(14.dp))

                DifficultySelectorRow(
                    selected = profile.difficulty,
                    colors = colors,
                    onSelect = { onUpdateProfile(profile.copy(difficulty = it)) }
                )
                Spacer(modifier = Modifier.height(10.dp))

                SettingToggleRow(
                    title = "Auto-Fire Weapons",
                    subtitle = "Automatically fire while maneuvering",
                    checked = profile.autoFireEnabled,
                    colors = colors,
                    onCheckedChange = { onUpdateProfile(profile.copy(autoFireEnabled = it)) }
                )

                SettingToggleRow(
                    title = "Swap Thumb Controls",
                    subtitle = "OFF = Right thumb moves, Left thumb taps DASH/EMP",
                    checked = profile.leftThumbMove,
                    colors = colors,
                    onCheckedChange = { leftMove ->
                        onUpdateProfile(profile.copy(leftThumbMove = leftMove))
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Thumb Drag Sensitivity: ${(profile.dragSensitivity * 100).roundToInt()}%",
                    color = colors.textPrimary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    fontFamily = FontFamily.Monospace
                )
                Slider(
                    value = profile.dragSensitivity,
                    onValueChange = { onUpdateProfile(profile.copy(dragSensitivity = it)) },
                    valueRange = 0.7f..2.0f,
                    colors = SliderDefaults.colors(
                        thumbColor = colors.primary,
                        activeTrackColor = colors.primary,
                        inactiveTrackColor = colors.primary.copy(alpha = 0.2f)
                    )
                )

                SettingToggleRow(
                    title = "Arcade Combat SFX",
                    subtitle = "Stylized neon lasers, explosions & arcade cues",
                    checked = profile.sfxEnabled,
                    colors = colors,
                    onCheckedChange = { onUpdateProfile(profile.copy(sfxEnabled = it)) }
                )

                SettingToggleRow(
                    title = "Space Soundtrack",
                    subtitle = "Atmospheric menu ambient & cyber-techno combat music",
                    checked = profile.musicEnabled,
                    colors = colors,
                    onCheckedChange = { onUpdateProfile(profile.copy(musicEnabled = it)) }
                )

                SettingToggleRow(
                    title = "Haptic Feedback",
                    subtitle = "Tactile composition feedback on fire, dash & explosions",
                    checked = profile.hapticsEnabled,
                    colors = colors,
                    onCheckedChange = { onUpdateProfile(profile.copy(hapticsEnabled = it)) }
                )

                SettingToggleRow(
                    title = "Camera Impact Shake",
                    subtitle = "Micro-shake on EMP, explosions & boss impacts",
                    checked = profile.screenShakeEnabled,
                    colors = colors,
                    onCheckedChange = { onUpdateProfile(profile.copy(screenShakeEnabled = it)) }
                )

                Spacer(modifier = Modifier.height(16.dp))
                if (onOpenDiagnostics != null) {
                    NeonActionButton(
                        label = "DIAGNOSTIC LOG",
                        accentColor = colors.secondary,
                        onClick = onOpenDiagnostics,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }
                if (onCheckUpdates != null) {
                    NeonActionButton(
                        label = "CHECK GITHUB UPDATES (v${BuildConfig.VERSION_NAME})",
                        accentColor = Color(0xFFFFE066),
                        onClick = onCheckUpdates,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                }
                NeonActionButton(
                    label = "DONE",
                    accentColor = colors.primary,
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@Composable
private fun SettingToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    colors: VoidColors,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                color = colors.textPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = subtitle,
                color = colors.textMuted,
                fontSize = 11.sp
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.Black,
                checkedTrackColor = colors.primary,
                uncheckedThumbColor = colors.textMuted,
                uncheckedTrackColor = colors.panel
            )
        )
    }
}

@Composable
internal fun DifficultySelectorRow(
    selected: DifficultyLevel,
    colors: VoidColors,
    onSelect: (DifficultyLevel) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = "DIFFICULTY",
            color = colors.primary,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 1.2.sp
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (level in DifficultyLevel.entries) {
                val active = level == selected
                val accent = when (level) {
                    DifficultyLevel.EASY -> colors.shield
                    DifficultyLevel.NORMAL -> colors.primary
                    DifficultyLevel.HARD -> colors.danger
                }
                val shape = RoundedCornerShape(8.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(shape)
                        .background(
                            if (active) accent.copy(alpha = 0.22f) else Color(0xFF0A1018),
                            shape
                        )
                        .border(
                            BorderStroke(1.4.dp, if (active) accent else accent.copy(alpha = 0.32f)),
                            shape
                        )
                        .clickable { onSelect(level) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = level.displayName,
                        color = if (active) Color.White else accent.copy(alpha = 0.78f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
        Text(
            text = selected.description,
            color = colors.textMuted,
            fontSize = 11.sp
        )
    }
}

@Composable
fun FreezeReportDialog(
    report: String,
    profile: PlayerProfile,
    isAutoCaptured: Boolean = true,
    onDismiss: () -> Unit
) {
    val colors = profile.selectedTheme.toVoidColors()
    val clipboard = LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.86f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            ),
        contentAlignment = Alignment.Center
    ) {
        NeonPanel(
            borderColor = if (isAutoCaptured) colors.danger else colors.secondary,
            panelColor = colors.panel,
            modifier = Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth(0.94f)
                .padding(16.dp),
            borderAlpha = 0.9f
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Text(
                    text = if (isAutoCaptured) "FREEZE DIAGNOSTIC CAPTURED" else "SYSTEM DIAGNOSTIC LOG",
                    color = if (isAutoCaptured) colors.danger else colors.secondary,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.2.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (isAutoCaptured) {
                        "A main-thread stall was detected during the previous session. Copy this report to help diagnose it:"
                    } else {
                        "Recent Android crash/stall diagnostics and last watchdog snapshot:"
                    },
                    color = colors.textMuted,
                    fontSize = 12.sp
                )
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 280.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xFF060A10))
                        .border(1.dp, colors.primary.copy(alpha = 0.35f), RoundedCornerShape(8.dp))
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp)
                ) {
                    Text(
                        text = report,
                        color = Color(0xFFD6E4F0),
                        fontSize = 10.sp,
                        lineHeight = 14.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NeonActionButton(
                        label = if (copied) "COPIED" else "COPY DIAGNOSTIC",
                        accentColor = Color(0xFFFFE066),
                        onClick = {
                            clipboard.setText(AnnotatedString(report))
                            copied = true
                        },
                        modifier = Modifier.weight(1f),
                        fontSize = 12.sp
                    )
                    NeonActionButton(
                        label = "CLOSE",
                        accentColor = colors.primary,
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

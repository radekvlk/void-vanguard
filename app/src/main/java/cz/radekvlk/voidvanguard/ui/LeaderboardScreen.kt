package cz.radekvlk.voidvanguard.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.radekvlk.voidvanguard.data.HighScoreEntry
import cz.radekvlk.voidvanguard.data.LeaderboardLogic
import cz.radekvlk.voidvanguard.data.OnlineScoreEntry
import cz.radekvlk.voidvanguard.data.OnlineSyncStatus
import cz.radekvlk.voidvanguard.model.DifficultyLevel
import cz.radekvlk.voidvanguard.model.FoldLayoutInfo
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.PlayerProfile
import cz.radekvlk.voidvanguard.ui.theme.NeonActionButton
import cz.radekvlk.voidvanguard.ui.theme.NeonPanel
import cz.radekvlk.voidvanguard.ui.theme.toVoidColors

private data class HallOfFameRow(
    val pilotName: String,
    val score: Int,
    val mode: GameMode,
    val difficulty: DifficultyLevel,
    val waveReached: Int,
    val sectorReached: Int,
    val victory: Boolean,
    val isMine: Boolean
)

@Composable
fun LeaderboardScreen(
    entries: List<HighScoreEntry>,
    onlineEntries: Map<GameMode, List<OnlineScoreEntry>>,
    currentPlayerId: String,
    onlineStatus: OnlineSyncStatus,
    profile: PlayerProfile,
    initialMode: GameMode,
    initialDifficulty: DifficultyLevel? = null,
    foldInfo: FoldLayoutInfo,
    onRefreshOnline: () -> Unit,
    onChangePilotName: (String) -> Unit,
    onClearMode: (GameMode, DifficultyLevel?) -> Unit,
    onBack: () -> Unit
) {
    val colors = profile.selectedTheme.toVoidColors()
    var selectedMode by remember(initialMode) { mutableStateOf(initialMode) }
    var selectedDifficulty by remember(initialDifficulty) { mutableStateOf(initialDifficulty) }
    var showOnline by remember { mutableStateOf(true) }
    var confirmClear by remember(selectedMode, selectedDifficulty, showOnline) { mutableStateOf(false) }
    var showPilotDialog by remember { mutableStateOf(false) }

    val displayRows = remember(entries, onlineEntries, selectedMode, selectedDifficulty, showOnline, currentPlayerId) {
        if (showOnline) {
            val filtered = onlineEntries[selectedMode].orEmpty().let { list ->
                if (selectedDifficulty == null) list else list.filter { it.difficulty == selectedDifficulty }
            }
            filtered.take(25).map { e ->
                val isMine = e.playerId == currentPlayerId
                HallOfFameRow(
                    pilotName = if (isMine) "${e.pilotName} (YOU)" else e.pilotName,
                    score = e.score,
                    mode = e.mode,
                    difficulty = e.difficulty,
                    waveReached = e.waveReached,
                    sectorReached = e.sectorReached,
                    victory = e.victory,
                    isMine = isMine
                )
            }
        } else {
            LeaderboardLogic.entriesForMode(entries, selectedMode, selectedDifficulty).map { e ->
                HallOfFameRow(
                    pilotName = e.pilotName,
                    score = e.score,
                    mode = e.mode,
                    difficulty = e.difficulty,
                    waveReached = e.waveReached,
                    sectorReached = e.sectorReached,
                    victory = e.victory,
                    isMine = false
                )
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(if (foldInfo.isWideScreen) 18.dp else 12.dp)
        ) {
            // Header bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NeonActionButton(
                        label = "< BACK",
                        accentColor = colors.primary,
                        onClick = onBack,
                        fontSize = 12.sp,
                        verticalPadding = 8.dp
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "HIGH SCORES",
                            color = Color(0xFFFFE066),
                            fontSize = if (foldInfo.isWideScreen) 21.sp else 17.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.6.sp
                        )
                        val diffSuffix = selectedDifficulty?.displayName ?: "ALL"
                        Text(
                            text = if (showOnline) "SHARED ONLINE • $diffSuffix TOP 25" else "MY LOCAL • $diffSuffix TOP ${LeaderboardLogic.MAX_ENTRIES_PER_MODE}",
                            color = colors.textMuted,
                            fontSize = 10.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }

                if (showOnline) {
                    NeonActionButton(
                        label = if (onlineStatus == OnlineSyncStatus.SYNCING) "SYNCING..." else "REFRESH",
                        accentColor = Color(0xFF00F0FF),
                        onClick = onRefreshOnline,
                        fontSize = 11.sp,
                        verticalPadding = 7.dp
                    )
                } else if (displayRows.isNotEmpty()) {
                    if (confirmClear) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            NeonActionButton(
                                label = "CANCEL",
                                accentColor = colors.textMuted,
                                onClick = { confirmClear = false },
                                fontSize = 11.sp,
                                verticalPadding = 7.dp
                            )
                            NeonActionButton(
                                label = "CONFIRM CLEAR",
                                accentColor = colors.danger,
                                onClick = {
                                    onClearMode(selectedMode, selectedDifficulty)
                                    confirmClear = false
                                },
                                fontSize = 11.sp,
                                verticalPadding = 7.dp
                            )
                        }
                    } else {
                        NeonActionButton(
                            label = "CLEAR",
                            accentColor = colors.danger,
                            onClick = { confirmClear = true },
                            fontSize = 11.sp,
                            verticalPadding = 7.dp
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Scope switcher (ONLINE TOP | MY LOCAL) + Pilot nickname pill (stacked on narrow portrait)
            val scopeSwitcher: @Composable (Modifier) -> Unit = { switcherModifier ->
                Row(
                    modifier = switcherModifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0xFF080D14))
                        .border(1.dp, Color(0x337AA0B8), RoundedCornerShape(50))
                        .padding(3.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    for ((onlineOption, label) in listOf(true to "ONLINE TOP", false to "MY LOCAL")) {
                        val active = showOnline == onlineOption
                        val accent = if (onlineOption) Color(0xFF00F0FF) else Color(0xFF38FF9C)
                        Box(
                            modifier = Modifier
                                .then(if (foldInfo.isWideScreen) Modifier else Modifier.weight(1f))
                                .clip(RoundedCornerShape(50))
                                .background(if (active) accent.copy(alpha = 0.20f) else Color.Transparent)
                                .then(
                                    if (active) Modifier.border(1.dp, accent, RoundedCornerShape(50))
                                    else Modifier
                                )
                                .clickable { showOnline = onlineOption }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (active) accent else colors.textMuted,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }

            val pilotBadge: @Composable () -> Unit = {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Color(0x660B151D))
                        .border(1.dp, Color(0x4400F0FF), RoundedCornerShape(50))
                        .clickable { showPilotDialog = true }
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "PILOT: ${profile.lastPilotName} ✎",
                        color = Color(0xFF00F0FF),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            if (foldInfo.isWideScreen) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    scopeSwitcher(Modifier)
                    pilotBadge()
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    scopeSwitcher(Modifier.fillMaxWidth())
                    Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
                        pilotBadge()
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

        // 3 Mode Filter Tabs
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (mode in GameMode.entries) {
                val active = mode == selectedMode
                val tabColor = when (mode) {
                    GameMode.CLASSIC_1978 -> colors.primary
                    GameMode.CAMPAIGN -> Color(0xFF00F0FF)
                    GameMode.ENDLESS -> Color(0xFFFF3DF0)
                }
                val shape = RoundedCornerShape(10.dp)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(shape)
                        .background(
                            if (active) tabColor.copy(alpha = 0.22f) else Color(0xFF080D14),
                            shape
                        )
                        .border(
                            BorderStroke(1.5.dp, if (active) tabColor else tabColor.copy(alpha = 0.30f)),
                            shape
                        )
                        .clickable {
                            selectedMode = mode
                            confirmClear = false
                        }
                        .padding(vertical = 10.dp, horizontal = 6.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (foldInfo.isWideScreen) mode.title else mode.shortTitle,
                        color = if (active) Color.White else tabColor.copy(alpha = 0.8f),
                        fontSize = if (foldInfo.isWideScreen) 12.sp else 11.sp,
                        fontWeight = FontWeight.Black,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        DifficultyFilterBar(
            selected = selectedDifficulty,
            onSelect = {
                selectedDifficulty = it
                confirmClear = false
            }
        )

        Spacer(modifier = Modifier.height(10.dp))

        // Main Leaderboard Panel
        NeonPanel(
            borderColor = colors.primary,
            panelColor = colors.panel,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            borderAlpha = 0.6f
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (foldInfo.isWideScreen) 18.dp else 12.dp)
            ) {
                // Table Column Header
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "RANK",
                        color = colors.textMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.weight(0.13f)
                    )
                    Text(
                        text = "PILOT",
                        color = colors.textMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.weight(0.24f)
                    )
                    Text(
                        text = "SCORE",
                        color = colors.textMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(0.27f)
                    )
                    Text(
                        text = if (selectedMode == GameMode.CLASSIC_1978) "WAVE" else "LEVEL",
                        color = colors.textMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(0.19f)
                    )
                    Text(
                        text = "DIFF",
                        color = colors.textMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(0.17f)
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.primary.copy(alpha = 0.3f))
                )

                if (displayRows.isEmpty()) {
                    val emptyTitle = when {
                        showOnline && onlineStatus == OnlineSyncStatus.SYNCING -> "SYNCING SHARED BOARD..."
                        showOnline && onlineStatus == OnlineSyncStatus.OFFLINE -> "OFFLINE — TAP REFRESH"
                        else -> "NO RECORDS YET"
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = emptyTitle,
                                color = Color(0xFFFFE066),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.5.sp,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            val diffSubtitle = selectedDifficulty?.let { " (${it.displayName})" } ?: ""
                            Text(
                                text = "PLAY ${selectedMode.title}$diffSubtitle TO CLAIM #1",
                                color = colors.textMuted,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                textAlign = TextAlign.Center
                            )
                            if (selectedMode == GameMode.CLASSIC_1978) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "BONUS SHIP AT 1,500 PTS • TOP BONUS CRUISER: 300",
                                    color = colors.primary,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState())
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        displayRows.forEachIndexed { index, entry ->
                            val rank = index + 1
                            val rowColor = when {
                                entry.isMine -> Color(0xFF00F0FF)
                                rank == 1 -> Color(0xFFFFD65A)
                                rank == 2 -> Color(0xFFD8EEFF)
                                rank == 3 -> Color(0xFFFFAB5E)
                                else -> colors.textPrimary
                            }
                            val bgColor = when {
                                entry.isMine -> Color(0x2200F0FF)
                                rank == 1 -> Color(0x22FFD65A)
                                rank == 2 -> Color(0x14D8EEFF)
                                rank == 3 -> Color(0x14FFAB5E)
                                else -> Color(0x142A4842)
                            }
                            val borderStrokeColor = when {
                                entry.isMine -> Color(0xAA00F0FF)
                                rank == 1 -> Color(0x99FFD65A)
                                else -> colors.primary.copy(alpha = 0.18f)
                            }
                            val waveText = if (entry.mode == GameMode.CLASSIC_1978) {
                                "W${entry.waveReached}"
                            } else {
                                "LVL ${entry.sectorReached}-${entry.waveReached}"
                            }
                            val diffLabel = if (!foldInfo.isWideScreen && entry.difficulty == DifficultyLevel.NORMAL) {
                                "NORM"
                            } else {
                                entry.difficulty.displayName
                            }
                            val diffColor = difficultyBadgeColor(entry.difficulty)

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bgColor)
                                    .border(
                                        BorderStroke(1.dp, borderStrokeColor),
                                        RoundedCornerShape(10.dp)
                                    )
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (rank == 1) "#1 ★" else "#$rank",
                                    color = rowColor,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    modifier = Modifier.weight(0.13f)
                                )
                                Text(
                                    text = entry.pilotName,
                                    color = rowColor,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(0.24f)
                                )
                                Text(
                                    text = formatDimLeadingZeroScore(
                                        entry.score,
                                        brightColor = if (rank == 1) Color(0xFFFFE588) else Color.White
                                    ),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(0.27f)
                                )
                                Text(
                                    text = waveText,
                                    color = if (entry.victory) colors.shield else colors.primary,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.weight(0.19f)
                                )
                                Text(
                                    text = diffLabel,
                                    color = diffColor,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    fontFamily = FontFamily.Monospace,
                                    textAlign = TextAlign.End,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.weight(0.17f)
                                )
                            }
                        }
                    }

                    // Footer summary
                    val topEntry = displayRows.first()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "RECORD HOLDER: ${topEntry.pilotName} (${topEntry.score})",
                            color = Color(0xFFFFE066),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                        val localCountLabel = if (selectedDifficulty == null) {
                            "${displayRows.size} RECORDS"
                        } else {
                            "${displayRows.size} / ${LeaderboardLogic.MAX_ENTRIES_PER_MODE}"
                        }
                        Text(
                            text = if (showOnline) "${displayRows.size} PILOTS" else localCountLabel,
                            color = colors.textMuted,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }

        if (showPilotDialog) {
            PilotNicknameDialog(
                currentName = profile.lastPilotName,
                colors = colors,
                onSave = { newName ->
                    onChangePilotName(newName)
                    showPilotDialog = false
                },
                onDismiss = { showPilotDialog = false }
            )
        }
    }
}

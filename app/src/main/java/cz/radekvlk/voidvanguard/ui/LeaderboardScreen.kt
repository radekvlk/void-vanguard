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
import cz.radekvlk.voidvanguard.model.FoldLayoutInfo
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.PlayerProfile
import cz.radekvlk.voidvanguard.ui.theme.NeonActionButton
import cz.radekvlk.voidvanguard.ui.theme.NeonPanel
import cz.radekvlk.voidvanguard.ui.theme.toVoidColors

@Composable
fun LeaderboardScreen(
    entries: List<HighScoreEntry>,
    profile: PlayerProfile,
    initialMode: GameMode,
    foldInfo: FoldLayoutInfo,
    onClearMode: (GameMode) -> Unit,
    onBack: () -> Unit
) {
    val colors = profile.selectedTheme.toVoidColors()
    var selectedMode by remember(initialMode) { mutableStateOf(initialMode) }
    var confirmClear by remember(selectedMode) { mutableStateOf(false) }

    val modeEntries = remember(entries, selectedMode) {
        LeaderboardLogic.entriesForMode(entries, selectedMode)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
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
                    Text(
                        text = "HALL OF FAME • TOP 10 PER MODE",
                        color = colors.textMuted,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }

            if (modeEntries.isNotEmpty()) {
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
                                onClearMode(selectedMode)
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

        Spacer(modifier = Modifier.height(14.dp))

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

        Spacer(modifier = Modifier.height(12.dp))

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
                        modifier = Modifier.weight(0.14f)
                    )
                    Text(
                        text = "PILOT",
                        color = colors.textMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier.weight(0.26f)
                    )
                    Text(
                        text = "SCORE",
                        color = colors.textMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(0.28f)
                    )
                    Text(
                        text = "WAVE",
                        color = colors.textMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(0.18f)
                    )
                    Text(
                        text = "DIFF",
                        color = colors.textMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(0.14f)
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(colors.primary.copy(alpha = 0.3f))
                )

                if (modeEntries.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "NO RECORDS YET",
                                color = Color(0xFFFFE066),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                letterSpacing = 1.5.sp
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "PLAY ${selectedMode.title} TO CLAIM #1",
                                color = colors.textMuted,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                textAlign = TextAlign.Center
                            )
                            if (selectedMode == GameMode.CLASSIC_1978) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "BONUS CANNON AT 1,500 PTS • TOP MYSTERY UFO: 300",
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
                        modeEntries.forEachIndexed { index, entry ->
                            val rank = index + 1
                            val rowColor = when (rank) {
                                1 -> Color(0xFFFFD65A)
                                2 -> Color(0xFFD8EEFF)
                                3 -> Color(0xFFFFAB5E)
                                else -> colors.textPrimary
                            }
                            val bgColor = when (rank) {
                                1 -> Color(0x22FFD65A)
                                2 -> Color(0x14D8EEFF)
                                3 -> Color(0x14FFAB5E)
                                else -> Color(0x142A4842)
                            }
                            val waveText = when {
                                entry.victory -> "CLEAR"
                                entry.mode == GameMode.CAMPAIGN -> "L${entry.sectorReached}•W${entry.waveReached}"
                                else -> "W${entry.waveReached}"
                            }
                            val diffShort = when (entry.difficulty.displayName) {
                                "EASY" -> "ESY"
                                "HARD" -> "HRD"
                                else -> "NRM"
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(bgColor)
                                    .border(
                                        BorderStroke(
                                            1.dp,
                                            if (rank == 1) Color(0x99FFD65A)
                                            else colors.primary.copy(alpha = 0.18f)
                                        ),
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
                                    modifier = Modifier.weight(0.14f)
                                )
                                Text(
                                    text = entry.pilotName,
                                    color = rowColor,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(0.26f)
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
                                    modifier = Modifier.weight(0.28f)
                                )
                                Text(
                                    text = waveText,
                                    color = if (entry.victory) colors.shield else colors.primary,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.weight(0.18f)
                                )
                                Text(
                                    text = diffShort,
                                    color = colors.textMuted,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    textAlign = TextAlign.End,
                                    modifier = Modifier.weight(0.14f)
                                )
                            }
                        }
                    }

                    // Footer summary
                    val topEntry = modeEntries.first()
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
                        Text(
                            text = "${modeEntries.size} / ${LeaderboardLogic.MAX_ENTRIES_PER_MODE}",
                            color = colors.textMuted,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }
    }
}

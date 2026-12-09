package cz.radekvlk.voidvanguard.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.radekvlk.voidvanguard.BuildConfig
import cz.radekvlk.voidvanguard.data.HighScoreEntry
import cz.radekvlk.voidvanguard.data.LeaderboardLogic
import cz.radekvlk.voidvanguard.engine.WaveDirector
import cz.radekvlk.voidvanguard.model.DifficultyLevel
import cz.radekvlk.voidvanguard.model.FoldLayoutInfo
import cz.radekvlk.voidvanguard.model.FoldPosture
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.PlayerProfile
import cz.radekvlk.voidvanguard.render.VectorSprites
import cz.radekvlk.voidvanguard.ui.theme.NeonActionButton
import cz.radekvlk.voidvanguard.ui.theme.NeonPanel
import cz.radekvlk.voidvanguard.ui.theme.VoidColors
import cz.radekvlk.voidvanguard.ui.theme.toVoidColors

@Composable
fun TitleScreen(
    profile: PlayerProfile,
    leaderboardEntries: List<HighScoreEntry>,
    foldInfo: FoldLayoutInfo,
    onStartGame: (GameMode, Int) -> Unit,
    onSelectDifficulty: (DifficultyLevel) -> Unit,
    onOpenLeaderboard: () -> Unit,
    onOpenHangar: () -> Unit,
    onOpenSettings: () -> Unit,
    onCheckUpdates: () -> Unit
) {
    val colors = profile.selectedTheme.toVoidColors()
    var selectedSector by remember(profile.highestUnlockedSector) {
        mutableIntStateOf(profile.highestUnlockedSector.coerceIn(1, 5))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .safeDrawingPadding()
            .padding(if (foldInfo.isWideScreen) 18.dp else 14.dp)
    ) {
        if (foldInfo.isWideScreen) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Left column: 1978 Brand + Score Advance Table + Best Scores
                NeonPanel(
                    borderColor = colors.primary,
                    panelColor = colors.panel,
                    modifier = Modifier
                        .weight(0.46f)
                        .fillMaxHeight()
                ) {
                    TitleShowcaseColumn(
                        profile = profile,
                        leaderboardEntries = leaderboardEntries,
                        colors = colors,
                        foldPosture = foldInfo.posture,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp)
                    )
                }

                // Right column: Mission launcher
                NeonPanel(
                    borderColor = colors.secondary,
                    panelColor = colors.panel,
                    modifier = Modifier
                        .weight(0.54f)
                        .fillMaxHeight()
                ) {
                    TitleLaunchColumn(
                        profile = profile,
                        colors = colors,
                        selectedSector = selectedSector,
                        onSelectSector = { selectedSector = it },
                        onStartGame = onStartGame,
                        onSelectDifficulty = onSelectDifficulty,
                        onOpenLeaderboard = onOpenLeaderboard,
                        onOpenHangar = onOpenHangar,
                        onOpenSettings = onOpenSettings,
                        onCheckUpdates = onCheckUpdates,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(20.dp)
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                NeonPanel(borderColor = colors.primary, panelColor = colors.panel) {
                    TitleShowcaseColumn(
                        profile = profile,
                        leaderboardEntries = leaderboardEntries,
                        colors = colors,
                        foldPosture = foldInfo.posture,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    )
                }
                NeonPanel(borderColor = colors.secondary, panelColor = colors.panel) {
                    TitleLaunchColumn(
                        profile = profile,
                        colors = colors,
                        selectedSector = selectedSector,
                        onSelectSector = { selectedSector = it },
                        onStartGame = onStartGame,
                        onSelectDifficulty = onSelectDifficulty,
                        onOpenLeaderboard = onOpenLeaderboard,
                        onOpenHangar = onOpenHangar,
                        onOpenSettings = onOpenSettings,
                        onCheckUpdates = onCheckUpdates,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun TitleShowcaseColumn(
    profile: PlayerProfile,
    leaderboardEntries: List<HighScoreEntry>,
    colors: VoidColors,
    foldPosture: FoldPosture,
    modifier: Modifier = Modifier
) {
    val classicTop = remember(leaderboardEntries) {
        LeaderboardLogic.entriesForMode(leaderboardEntries, GameMode.CLASSIC_1978).firstOrNull()
    }
    val classicDisplayBest = maxOf(profile.classicBestScore, classicTop?.score ?: 0)
    val campaignDisplayBest = maxOf(
        profile.campaignBestScore,
        LeaderboardLogic.entriesForMode(leaderboardEntries, GameMode.CAMPAIGN).firstOrNull()?.score ?: 0
    )
    val endlessDisplayBest = maxOf(
        profile.endlessBestScore,
        LeaderboardLogic.entriesForMode(leaderboardEntries, GameMode.ENDLESS).firstOrNull()?.score ?: 0
    )

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "1978 ARCADE EDITION",
                color = Color(0xFFFF2A3C),
                fontSize = 11.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 2.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "SPACE INVADERS",
                color = colors.primary,
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 2.2.sp
            )
            Text(
                text = "VOID VANGUARD • Z FOLD 8",
                color = colors.textMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.4.sp
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Iconic 1978 *SCORE ADVANCE TABLE*
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Color(0xFF020604))
                .border(1.dp, colors.primary.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "* SCORE ADVANCE TABLE *",
                color = Color(0xFFF5FFF8),
                fontSize = 12.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.2.sp
            )
            ScoreAdvanceRow(kind = 0, label = "= ? MYSTERY", spriteColor = 0xFFFF2A3C.toInt(), textColor = Color(0xFFFF2A3C))
            ScoreAdvanceRow(kind = 1, label = "= 30 POINTS", spriteColor = 0xFFF5FFF8.toInt(), textColor = Color(0xFFF5FFF8))
            ScoreAdvanceRow(kind = 2, label = "= 20 POINTS", spriteColor = 0xFFF5FFF8.toInt(), textColor = Color(0xFFF5FFF8))
            ScoreAdvanceRow(kind = 3, label = "= 10 POINTS", spriteColor = 0xFF33FF55.toInt(), textColor = Color(0xFF33FF55))
        }

        Spacer(modifier = Modifier.height(14.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (classicTop != null) {
                Text(
                    text = "1978 RECORD: ${classicTop.pilotName} — ${classicTop.score.toString().padStart(6, '0')}",
                    color = Color(0xFFFFE066),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            } else {
                Text(
                    text = "BONUS CANNON AT 1,500 PTS",
                    color = colors.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
            Text(
                text = "POSTURE: ${foldPosture.name.replace('_', ' ')} • CORES: ${profile.starCores}",
                color = colors.textMuted,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                MetricPill("1978 BEST", classicDisplayBest.toString().padStart(5, '0'), colors.primary)
                MetricPill("CAMPAIGN", campaignDisplayBest.toString().padStart(5, '0'), Color(0xFF00F0FF))
                MetricPill("ENDLESS", endlessDisplayBest.toString().padStart(5, '0'), Color(0xFFFF3DF0))
            }
        }
    }
}

@Composable
private fun ScoreAdvanceRow(
    kind: Int,
    label: String,
    spriteColor: Int,
    textColor: Color
) {
    val sprites = remember { VectorSprites() }
    Row(
        modifier = Modifier.fillMaxWidth(0.86f),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Canvas(
            modifier = Modifier
                .width(44.dp)
                .height(22.dp)
        ) {
            val cellPx = (minOf(size.width / 16f, size.height / 8f) * 0.92f).coerceAtLeast(1.8f)
            sprites.drawClassicScoreTableSprite(
                canvas = drawContext.canvas.nativeCanvas,
                kind = kind,
                cx = size.width * 0.5f,
                cy = size.height * 0.5f,
                cellPx = cellPx,
                color = spriteColor
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = label,
            color = textColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.width(118.dp)
        )
    }
}

@Composable
private fun TitleLaunchColumn(
    profile: PlayerProfile,
    colors: VoidColors,
    selectedSector: Int,
    onSelectSector: (Int) -> Unit,
    onStartGame: (GameMode, Int) -> Unit,
    onSelectDifficulty: (DifficultyLevel) -> Unit,
    onOpenLeaderboard: () -> Unit,
    onOpenHangar: () -> Unit,
    onOpenSettings: () -> Unit,
    onCheckUpdates: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sectorDef = WaveDirector.sectorFor(selectedSector)
    Column(modifier = modifier, verticalArrangement = Arrangement.SpaceBetween) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            NeonActionButton(
                label = "PLAY CLASSIC 1978",
                accentColor = colors.primary,
                onClick = { onStartGame(GameMode.CLASSIC_1978, 1) },
                modifier = Modifier.fillMaxWidth(),
                fontSize = 16.sp,
                verticalPadding = 15.dp
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NeonActionButton(
                    label = "HIGH SCORES",
                    accentColor = Color(0xFFFFE066),
                    onClick = onOpenLeaderboard,
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                    verticalPadding = 11.dp
                )
                NeonActionButton(
                    label = "HANGAR & TECH",
                    accentColor = colors.shield,
                    onClick = onOpenHangar,
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                    verticalPadding = 11.dp
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        DifficultySelectorRow(
            selected = profile.difficulty,
            colors = colors,
            onSelect = onSelectDifficulty
        )

        Spacer(modifier = Modifier.height(12.dp))

        Column {
            Text(
                text = "MODERN CAMPAIGN & ENDLESS",
                color = colors.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.2.sp
            )
            Spacer(modifier = Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (sec in 1..5) {
                    val unlocked = sec <= profile.highestUnlockedSector
                    val selected = sec == selectedSector
                    val shape = RoundedCornerShape(10.dp)
                    val border = when {
                        selected -> Color(0xFF00F0FF)
                        unlocked -> Color(0xFF00F0FF).copy(alpha = 0.35f)
                        else -> Color(0xFF2B3744)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(shape)
                            .background(
                                if (selected) Color(0xFF00F0FF).copy(alpha = 0.20f)
                                else Color(0xFF0A1018),
                                shape
                            )
                            .border(BorderStroke(1.4.dp, border), shape)
                            .clickable(enabled = unlocked) { onSelectSector(sec) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (unlocked) "L$sec" else "LOCK",
                            color = when {
                                selected -> Color.White
                                unlocked -> Color(0xFF00F0FF)
                                else -> Color(0xFF536375)
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "L${sectorDef.number}: ${sectorDef.name} • Boss: ${sectorDef.bossName}",
                color = colors.textMuted,
                fontSize = 11.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NeonActionButton(
                    label = "CAMPAIGN L$selectedSector",
                    accentColor = Color(0xFF00F0FF),
                    onClick = { onStartGame(GameMode.CAMPAIGN, selectedSector) },
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                    verticalPadding = 12.dp
                )
                NeonActionButton(
                    label = "ENDLESS",
                    accentColor = Color(0xFFFF3DF0),
                    onClick = { onStartGame(GameMode.ENDLESS, 1) },
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                    verticalPadding = 12.dp
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NeonActionButton(
                    label = "SETTINGS",
                    accentColor = Color(0xFF8AA8C7),
                    onClick = onOpenSettings,
                    modifier = Modifier.weight(1f),
                    fontSize = 12.sp,
                    verticalPadding = 10.dp
                )
                NeonActionButton(
                    label = "UPDATE v${BuildConfig.VERSION_NAME}",
                    accentColor = Color(0xFFFFE066),
                    onClick = onCheckUpdates,
                    modifier = Modifier.weight(1f),
                    fontSize = 12.sp,
                    verticalPadding = 10.dp
                )
            }
        }
    }
}

@Composable
private fun MetricPill(label: String, value: String, color: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = label,
            color = Color(0xFF7D93AC),
            fontSize = 10.sp,
            fontFamily = FontFamily.Monospace
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = value,
            color = color,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

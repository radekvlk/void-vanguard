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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.radekvlk.voidvanguard.BuildConfig
import cz.radekvlk.voidvanguard.engine.WaveDirector
import cz.radekvlk.voidvanguard.model.DifficultyLevel
import cz.radekvlk.voidvanguard.model.FoldLayoutInfo
import cz.radekvlk.voidvanguard.model.FoldPosture
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.PlayerProfile
import cz.radekvlk.voidvanguard.ui.theme.NeonActionButton
import cz.radekvlk.voidvanguard.ui.theme.NeonPanel
import cz.radekvlk.voidvanguard.ui.theme.ShipPreviewCanvas
import cz.radekvlk.voidvanguard.ui.theme.VoidColors
import cz.radekvlk.voidvanguard.ui.theme.toVoidColors

@Composable
fun TitleScreen(
    profile: PlayerProfile,
    foldInfo: FoldLayoutInfo,
    onStartGame: (GameMode, Int) -> Unit,
    onSelectDifficulty: (DifficultyLevel) -> Unit,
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
            .padding(18.dp)
    ) {
        if (foldInfo.isWideScreen) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                // Left column: Brand + Ship showcase + Telemetry stats
                NeonPanel(
                    borderColor = colors.primary,
                    panelColor = colors.panel,
                    modifier = Modifier
                        .weight(0.46f)
                        .fillMaxHeight()
                ) {
                    TitleShowcaseColumn(
                        profile = profile,
                        colors = colors,
                        foldPosture = foldInfo.posture,
                        modifier = Modifier
                            .fillMaxSize()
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
    colors: VoidColors,
    foldPosture: FoldPosture,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "GALAXY Z FOLD 8 EDITION",
                color = colors.secondary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 2.sp
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "VOID VANGUARD",
                color = colors.primary,
                fontSize = 30.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 2.5.sp
            )
            Text(
                text = "CYBER-NEON TACTICAL INVADERS",
                color = colors.textMuted,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.4.sp
            )
        }

        ShipPreviewCanvas(
            chassis = profile.selectedChassis,
            theme = profile.selectedTheme,
            modifier = Modifier.size(132.dp)
        )

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = profile.selectedChassis.displayName,
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "POSTURE: ${foldPosture.name.replace('_', ' ')}",
                color = colors.shield,
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                MetricPill("CAMPAIGN", "${profile.campaignBestScore}", colors.primary)
                MetricPill("ENDLESS", "${profile.endlessBestScore}", colors.secondary)
                MetricPill("CORES", "${profile.starCores}", Color(0xFFFFE066))
            }
        }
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
    onOpenHangar: () -> Unit,
    onOpenSettings: () -> Unit,
    onCheckUpdates: () -> Unit,
    modifier: Modifier = Modifier
) {
    val sectorDef = WaveDirector.sectorFor(selectedSector)
    Column(modifier = modifier, verticalArrangement = Arrangement.SpaceBetween) {
        Column {
            Text(
                text = "SELECT DEPLOYMENT LEVEL",
                color = colors.primary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.2.sp
            )
            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                for (sec in 1..5) {
                    val unlocked = sec <= profile.highestUnlockedSector
                    val selected = sec == selectedSector
                    val shape = RoundedCornerShape(10.dp)
                    val border = when {
                        selected -> colors.primary
                        unlocked -> colors.primary.copy(alpha = 0.35f)
                        else -> Color(0xFF2B3744)
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(shape)
                            .background(
                                if (selected) colors.primary.copy(alpha = 0.22f)
                                else Color(0xFF0A1018),
                                shape
                            )
                            .border(BorderStroke(1.5.dp, border), shape)
                            .clickable(enabled = unlocked) { onSelectSector(sec) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (unlocked) "L$sec" else "LOCK",
                            color = when {
                                selected -> Color.White
                                unlocked -> colors.primary
                                else -> Color(0xFF536375)
                            },
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "LEVEL ${sectorDef.number}: ${sectorDef.name}",
                color = Color.White,
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace
            )
            Text(
                text = "${sectorDef.subtitle} • Boss: ${sectorDef.bossName}",
                color = colors.textMuted,
                fontSize = 12.sp
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        DifficultySelectorRow(
            selected = profile.difficulty,
            colors = colors,
            onSelect = onSelectDifficulty
        )

        Spacer(modifier = Modifier.height(12.dp))

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            NeonActionButton(
                label = "PLAY LEVEL $selectedSector",
                accentColor = colors.primary,
                onClick = { onStartGame(GameMode.CAMPAIGN, selectedSector) },
                modifier = Modifier.fillMaxWidth(),
                fontSize = 15.sp,
                verticalPadding = 15.dp
            )
            NeonActionButton(
                label = "ENDLESS ARCADE",
                accentColor = colors.secondary,
                onClick = { onStartGame(GameMode.ENDLESS, 1) },
                modifier = Modifier.fillMaxWidth(),
                verticalPadding = 14.dp
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                NeonActionButton(
                    label = "HANGAR & TECH",
                    accentColor = colors.shield,
                    onClick = onOpenHangar,
                    modifier = Modifier.weight(1f)
                )
                NeonActionButton(
                    label = "SETTINGS",
                    accentColor = Color(0xFF8AA8C7),
                    onClick = onOpenSettings,
                    modifier = Modifier.weight(1f)
                )
            }
            NeonActionButton(
                label = "GITHUB UPDATE (v${BuildConfig.VERSION_NAME})",
                accentColor = Color(0xFFFFE066),
                onClick = onCheckUpdates,
                modifier = Modifier.fillMaxWidth(),
                fontSize = 13.sp,
                verticalPadding = 11.dp
            )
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
            fontSize = 16.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

package cz.radekvlk.voidvanguard.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.radekvlk.voidvanguard.BuildConfig
import cz.radekvlk.voidvanguard.data.HighScoreEntry
import cz.radekvlk.voidvanguard.data.LeaderboardLogic
import cz.radekvlk.voidvanguard.data.OnlineScoreEntry
import cz.radekvlk.voidvanguard.data.OnlineSyncStatus
import cz.radekvlk.voidvanguard.engine.WaveDirector
import cz.radekvlk.voidvanguard.model.DifficultyLevel
import cz.radekvlk.voidvanguard.model.FoldLayoutInfo
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.PlayerProfile
import cz.radekvlk.voidvanguard.render.VectorSprites
import cz.radekvlk.voidvanguard.ui.theme.NeonActionButton
import cz.radekvlk.voidvanguard.ui.theme.NeonPanel
import cz.radekvlk.voidvanguard.ui.theme.VoidColors
import cz.radekvlk.voidvanguard.ui.theme.toVoidColors
import kotlinx.coroutines.delay

@Composable
fun TitleScreen(
    profile: PlayerProfile,
    leaderboardEntries: List<HighScoreEntry>,
    onlineEntries: Map<GameMode, List<OnlineScoreEntry>>,
    currentPlayerId: String,
    onlineStatus: OnlineSyncStatus,
    foldInfo: FoldLayoutInfo,
    initialMode: GameMode = GameMode.CLASSIC_1978,
    onStartGame: (GameMode, Int) -> Unit,
    onSelectDifficulty: (DifficultyLevel) -> Unit,
    onRefreshOnline: () -> Unit,
    onChangePilotName: (String) -> Unit,
    onOpenLeaderboard: (GameMode, DifficultyLevel?) -> Unit,
    onOpenHangar: () -> Unit,
    onOpenSettings: () -> Unit,
    onCheckUpdates: (() -> Unit)? = null
) {
    val colors = profile.selectedTheme.toVoidColors()
    var selectedMode by remember(initialMode) { mutableStateOf(initialMode) }
    var leaderboardTabMode by remember(initialMode) { mutableStateOf(initialMode) }
    var leaderboardDifficultyFilter by remember { mutableStateOf<DifficultyLevel?>(null) }
    var leaderboardScopeOnline by remember { mutableStateOf(true) }
    var showPilotDialog by remember { mutableStateOf(false) }
    var selectedSector by remember(profile.highestUnlockedSector) {
        mutableIntStateOf(profile.highestUnlockedSector.coerceIn(1, 999))
    }
    var animTick by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(650L)
            animTick = (animTick + 1) % 24
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        AmbientSpaceBackdrop(
            accentColor = colors.primary,
            animTick = animTick,
            modifier = Modifier.fillMaxSize()
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = if (foldInfo.isWideScreen) 24.dp else 14.dp, vertical = 14.dp)
        ) {
            if (foldInfo.isWideScreen) {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TitleLauncherColumn(
                        profile = profile,
                        colors = colors,
                        selectedMode = selectedMode,
                        selectedSector = selectedSector,
                        animFrame = animTick % 2,
                        isWide = true,
                        onSelectMode = { mode ->
                            selectedMode = mode
                            leaderboardTabMode = mode
                        },
                        onSelectSector = { selectedSector = it },
                        onSelectDifficulty = onSelectDifficulty,
                        onStartGame = { onStartGame(selectedMode, selectedSector) },
                        onOpenHangar = onOpenHangar,
                        onOpenSettings = onOpenSettings,
                        onCheckUpdates = onCheckUpdates,
                        onOpenPilotDialog = { showPilotDialog = true },
                        modifier = Modifier
                            .weight(0.55f)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                    )

                    TitleLeaderboardCard(
                        entries = leaderboardEntries,
                        onlineEntries = onlineEntries,
                        currentPlayerId = currentPlayerId,
                        onlineStatus = onlineStatus,
                        showOnline = leaderboardScopeOnline,
                        activeTab = leaderboardTabMode,
                        activeDifficulty = leaderboardDifficultyFilter,
                        colors = colors,
                        isWide = true,
                        onToggleScope = { leaderboardScopeOnline = it },
                        onRefreshOnline = onRefreshOnline,
                        onSelectTab = { leaderboardTabMode = it },
                        onSelectDifficultyFilter = { leaderboardDifficultyFilter = it },
                        onOpenFullHallOfFame = { onOpenLeaderboard(leaderboardTabMode, leaderboardDifficultyFilter) },
                        modifier = Modifier
                            .weight(0.45f)
                            .fillMaxHeight(0.92f)
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    TitleLauncherColumn(
                        profile = profile,
                        colors = colors,
                        selectedMode = selectedMode,
                        selectedSector = selectedSector,
                        animFrame = animTick % 2,
                        isWide = false,
                        onSelectMode = { mode ->
                            selectedMode = mode
                            leaderboardTabMode = mode
                        },
                        onSelectSector = { selectedSector = it },
                        onSelectDifficulty = onSelectDifficulty,
                        onStartGame = { onStartGame(selectedMode, selectedSector) },
                        onOpenHangar = onOpenHangar,
                        onOpenSettings = onOpenSettings,
                        onCheckUpdates = onCheckUpdates,
                        onOpenPilotDialog = { showPilotDialog = true },
                        modifier = Modifier.fillMaxWidth()
                    )

                    TitleLeaderboardCard(
                        entries = leaderboardEntries,
                        onlineEntries = onlineEntries,
                        currentPlayerId = currentPlayerId,
                        onlineStatus = onlineStatus,
                        showOnline = leaderboardScopeOnline,
                        activeTab = leaderboardTabMode,
                        activeDifficulty = leaderboardDifficultyFilter,
                        colors = colors,
                        isWide = false,
                        onToggleScope = { leaderboardScopeOnline = it },
                        onRefreshOnline = onRefreshOnline,
                        onSelectTab = { leaderboardTabMode = it },
                        onSelectDifficultyFilter = { leaderboardDifficultyFilter = it },
                        onOpenFullHallOfFame = { onOpenLeaderboard(leaderboardTabMode, leaderboardDifficultyFilter) },
                        modifier = Modifier.fillMaxWidth()
                    )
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

@Composable
private fun AmbientSpaceBackdrop(
    accentColor: Color,
    animTick: Int,
    modifier: Modifier = Modifier
) {
    val sprites = remember { VectorSprites() }
    val stars = remember {
        List(78) { idx ->
            Triple(
                ((idx * 173 + 29) % 1000) / 1000f,
                ((idx * 389 + 71) % 1000) / 1000f,
                (idx % 3) + 1
            )
        }
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // Crisp distant micro-stars
        for ((xn, yn, layer) in stars) {
            drawCircle(
                color = Color.White.copy(alpha = 0.14f + layer * 0.12f),
                radius = 0.8f + layer * 0.55f,
                center = Offset(xn * w, yn * h * 0.88f)
            )
        }

        // Faint ambient marching Void Vanguard silhouettes in deep background
        val cellPx = (minOf(w, h) * 0.0042f).coerceIn(2.2f, 4.4f)
        val stepOffset = ((animTick % 8) - 4) * cellPx * 1.8f
        val frame = animTick % 2
        val baseX = w * 0.60f + stepOffset
        val baseY = h * 0.14f
        for (r in 0..2) {
            for (c in 0..7) {
                sprites.drawAmbientSilhouette(
                    canvas = drawContext.canvas.nativeCanvas,
                    kind = r,
                    cx = baseX + c * cellPx * 15f,
                    cy = baseY + r * cellPx * 11f,
                    cellPx = cellPx,
                    color = android.graphics.Color.argb(28, 120, 175, 165),
                    frame = frame
                )
            }
        }

        // Subtle curved emerald-teal planetary horizon glow at bottom
        val r = maxOf(w * 1.1f, h * 0.9f)
        val cx = w * 0.5f
        val cy = h + r * 0.74f
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to Color(0xFF0A2422),
                    0.76f to Color(0xFF0E3832),
                    0.92f to accentColor.copy(alpha = 0.24f),
                    1.0f to Color.Transparent
                ),
                center = Offset(cx, cy),
                radius = r
            ),
            radius = r,
            center = Offset(cx, cy)
        )
        drawCircle(
            color = accentColor.copy(alpha = 0.22f),
            radius = r * 0.93f,
            center = Offset(cx, cy),
            style = Stroke(width = 1.6f)
        )
    }
}

@Composable
private fun TitleLauncherColumn(
    profile: PlayerProfile,
    colors: VoidColors,
    selectedMode: GameMode,
    selectedSector: Int,
    animFrame: Int,
    isWide: Boolean,
    onSelectMode: (GameMode) -> Unit,
    onSelectSector: (Int) -> Unit,
    onSelectDifficulty: (DifficultyLevel) -> Unit,
    onStartGame: () -> Unit,
    onOpenHangar: () -> Unit,
    onOpenSettings: () -> Unit,
    onCheckUpdates: (() -> Unit)?,
    onOpenPilotDialog: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Luminous Title + Pill Badge
        Text(
            text = "VOID\nVANGUARD",
            color = Color(0xFFEAF7F1),
            fontSize = if (isWide) 38.sp else 32.sp,
            lineHeight = if (isWide) 38.sp else 32.sp,
            fontWeight = FontWeight.Black,
            fontFamily = FontFamily.Monospace,
            textAlign = TextAlign.Center,
            letterSpacing = 2.4.sp,
            style = TextStyle(
                shadow = Shadow(
                    color = colors.primary.copy(alpha = 0.52f),
                    offset = Offset(0f, 0f),
                    blurRadius = 18f
                )
            )
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0x660B1E1A))
                .border(1.dp, colors.primary.copy(alpha = 0.50f), RoundedCornerShape(50))
                .padding(horizontal = 14.dp, vertical = 4.dp)
        ) {
            Text(
                text = "NEON ARCADE EDITION",
                color = colors.primary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.6.sp
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Compact Horizontal Glass * SCORE ADVANCE TABLE *
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0x880B161E))
                .border(1.dp, Color(0x447AA0B8), RoundedCornerShape(14.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "* HOSTILE BOUNTY TABLE *",
                color = Color(0xFFB7CCD9),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.4.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ScoreAdvanceTile(kind = 0, label = "? BONUS", spriteColor = 0xFFFF2A45.toInt(), textColor = Color(0xFFB7CCD9), frame = animFrame)
                ScoreAdvanceTile(kind = 1, label = "30", spriteColor = 0xFF66F7FF.toInt(), textColor = Color.White, frame = animFrame)
                ScoreAdvanceTile(kind = 2, label = "20", spriteColor = 0xFFF2F8FF.toInt(), textColor = Color.White, frame = animFrame)
                ScoreAdvanceTile(kind = 3, label = "10", spriteColor = 0xFF38FF9C.toInt(), textColor = Color.White, frame = animFrame)
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Segmented Mode Selector: RETRO ARCADE | CAMPAIGN | ENDLESS
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(Color(0x880A141C))
                .border(1.dp, Color(0x337AA0B8), RoundedCornerShape(50))
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (mode in GameMode.entries) {
                val active = mode == selectedMode
                val label = when (mode) {
                    GameMode.CLASSIC_1978 -> "RETRO ARCADE"
                    GameMode.CAMPAIGN -> "CAMPAIGN"
                    GameMode.ENDLESS -> "ENDLESS"
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (active) colors.primary.copy(alpha = 0.20f) else Color.Transparent)
                        .then(
                            if (active) Modifier.border(1.2.dp, colors.primary, RoundedCornerShape(50))
                            else Modifier
                        )
                        .clickable { onSelectMode(mode) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active) Color.White else Color(0xFF93AAB8),
                        fontSize = if (isWide) 11.sp else 10.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        if (selectedMode == GameMode.CAMPAIGN) {
            Spacer(modifier = Modifier.height(8.dp))
            val sectorDef = WaveDirector.sectorFor(selectedSector)
            val maxShownSector = maxOf(5, profile.highestUnlockedSector)
            val sectorScrollState = rememberScrollState()
            LaunchedEffect(maxShownSector) {
                if (maxShownSector > 5) {
                    sectorScrollState.scrollTo(sectorScrollState.maxValue)
                }
            }
            Row(
                modifier = if (maxShownSector > 5) {
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(sectorScrollState)
                } else {
                    Modifier.fillMaxWidth()
                },
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (sec in 1..maxShownSector) {
                    val unlocked = sec <= profile.highestUnlockedSector
                    val selected = sec == selectedSector
                    val shape = RoundedCornerShape(50)
                    Box(
                        modifier = (if (maxShownSector > 5) Modifier.widthIn(min = 52.dp) else Modifier.weight(1f))
                            .clip(shape)
                            .background(
                                when {
                                    selected -> colors.secondary.copy(alpha = 0.22f)
                                    unlocked -> Color(0x660B151D)
                                    else -> Color(0x44080D12)
                                }
                            )
                            .border(
                                BorderStroke(
                                    1.dp,
                                    when {
                                        selected -> colors.secondary
                                        unlocked -> colors.secondary.copy(alpha = 0.32f)
                                        else -> Color(0xFF283440)
                                    }
                                ),
                                shape
                            )
                            .clickable(enabled = unlocked) { onSelectSector(sec) }
                            .padding(horizontal = if (maxShownSector > 5) 10.dp else 0.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (unlocked) "L$sec" else "LOCK",
                            color = when {
                                selected -> Color.White
                                unlocked -> colors.secondary
                                else -> Color(0xFF536375)
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            maxLines = 1,
                            softWrap = false
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            val endlessTier = ((selectedSector - 1) / WaveDirector.sectors.size).coerceAtLeast(0)
            val tierSuffix = when (endlessTier) {
                0 -> ""
                1 -> " MK-II"
                2 -> " MK-III"
                3 -> " MK-IV"
                else -> " MK-${endlessTier + 1}"
            }
            Text(
                text = "L$selectedSector: ${sectorDef.name} • Boss: ${sectorDef.bossName}$tierSuffix",
                color = Color(0xFF8AA2B2),
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Compact Difficulty Pills
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(50))
                .background(Color(0x660A131B))
                .border(1.dp, Color(0x337AA0B8), RoundedCornerShape(50))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (level in DifficultyLevel.entries) {
                val active = level == profile.difficulty
                val accent = when (level) {
                    DifficultyLevel.EASY -> colors.primary
                    DifficultyLevel.NORMAL -> colors.secondary
                    DifficultyLevel.HARD -> colors.danger
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (active) accent.copy(alpha = 0.22f) else Color.Transparent)
                        .then(
                            if (active) Modifier.border(1.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(50))
                            else Modifier
                        )
                        .clickable { onSelectDifficulty(level) }
                        .padding(horizontal = 14.dp, vertical = 5.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = level.displayName,
                        color = if (active) Color.White else Color(0xFF8AA2B2),
                        fontSize = 11.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Dominant Glowing Emerald-Mint Pill CTA Button
        val ctaLabel = when (selectedMode) {
            GameMode.CLASSIC_1978 -> "▶  PLAY RETRO ARCADE"
            GameMode.CAMPAIGN -> "▶  PLAY CAMPAIGN L$selectedSector"
            GameMode.ENDLESS -> "▶  PLAY ENDLESS ARCADE"
        }
        val ctaAccent = when (selectedMode) {
            GameMode.CLASSIC_1978 -> colors.primary
            GameMode.CAMPAIGN -> colors.secondary
            GameMode.ENDLESS -> Color(0xFFFF3DF0)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(
                    Brush.horizontalGradient(
                        listOf(
                            ctaAccent.copy(alpha = 0.48f),
                            ctaAccent.copy(alpha = 0.88f),
                            ctaAccent.copy(alpha = 0.48f)
                        )
                    )
                )
                .border(1.5.dp, Color.White.copy(alpha = 0.65f), RoundedCornerShape(50))
                .clickable(onClick = onStartGame)
                .padding(vertical = 15.dp, horizontal = 18.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = ctaLabel,
                color = Color(0xFF02110B),
                fontSize = 15.sp,
                fontWeight = FontWeight.Black,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 1.2.sp
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        UtilityGlassPill(
            label = "PILOT: ${profile.lastPilotName} ✎",
            accent = Color(0xFF00F0FF),
            onClick = onOpenPilotDialog
        )

        Spacer(modifier = Modifier.height(8.dp))

        // Minimalist Bottom Utility Pills: HANGAR, SETTINGS, v1.5.0
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            UtilityGlassPill("HANGAR", onClick = onOpenHangar)
            UtilityGlassPill("SETTINGS", onClick = onOpenSettings)
            if (onCheckUpdates != null) {
                UtilityGlassPill("v${BuildConfig.VERSION_NAME}", accent = Color(0xFFFFE066), onClick = onCheckUpdates)
            } else {
                UtilityGlassPill("v${BuildConfig.VERSION_NAME}", accent = Color(0xFF8AA2B2), onClick = null)
            }
        }
    }
}

@Composable
private fun ScoreAdvanceTile(
    kind: Int,
    label: String,
    spriteColor: Int,
    textColor: Color,
    frame: Int
) {
    val sprites = remember { VectorSprites() }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            modifier = Modifier
                .width(42.dp)
                .height(24.dp)
        ) {
            val cellPx = (minOf(size.width / 16f, size.height / 8f) * 0.94f).coerceAtLeast(1.8f)
            sprites.drawClassicScoreTableSprite(
                canvas = drawContext.canvas.nativeCanvas,
                kind = kind,
                cx = size.width * 0.5f,
                cy = size.height * 0.5f,
                cellPx = cellPx,
                color = spriteColor,
                frame = frame
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            color = textColor,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
    }
}

@Composable
private fun UtilityGlassPill(
    label: String,
    accent: Color = Color(0xFFD6E4F0),
    onClick: (() -> Unit)?
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(Color(0x660B151D))
            .border(1.dp, Color(0x447AA0B8), RoundedCornerShape(50))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = accent,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            letterSpacing = 0.8.sp
        )
    }
}

private data class TitleScoreRow(
    val pilotName: String,
    val score: Int,
    val waveTag: String,
    val difficulty: DifficultyLevel,
    val isMine: Boolean
)

internal fun difficultyBadgeColor(difficulty: DifficultyLevel): Color = when (difficulty) {
    DifficultyLevel.EASY -> Color(0xFF38FF9C)
    DifficultyLevel.NORMAL -> Color(0xFF00F0FF)
    DifficultyLevel.HARD -> Color(0xFFFF4D6D)
}

@Composable
internal fun DifficultyFilterBar(
    selected: DifficultyLevel?,
    onSelect: (DifficultyLevel?) -> Unit,
    modifier: Modifier = Modifier
) {
    val options: List<Pair<DifficultyLevel?, String>> = listOf(
        null to "ALL",
        DifficultyLevel.EASY to DifficultyLevel.EASY.displayName,
        DifficultyLevel.NORMAL to DifficultyLevel.NORMAL.displayName,
        DifficultyLevel.HARD to DifficultyLevel.HARD.displayName
    )
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(50))
            .background(Color(0x66070D12))
            .border(1.dp, Color(0x337AA0B8), RoundedCornerShape(50))
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for ((diff, label) in options) {
            val active = selected == diff
            val accent = if (diff == null) Color(0xFFFFD65A) else difficultyBadgeColor(diff)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(if (active) accent.copy(alpha = 0.22f) else Color.Transparent)
                    .then(
                        if (active) Modifier.border(1.dp, accent, RoundedCornerShape(50))
                        else Modifier
                    )
                    .clickable { onSelect(diff) }
                    .padding(horizontal = 4.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    color = if (active) accent else Color(0xFF8AA2B2),
                    fontSize = 9.sp,
                    fontWeight = if (active) FontWeight.Black else FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun TitleLeaderboardCard(
    entries: List<HighScoreEntry>,
    onlineEntries: Map<GameMode, List<OnlineScoreEntry>>,
    currentPlayerId: String,
    onlineStatus: OnlineSyncStatus,
    showOnline: Boolean,
    activeTab: GameMode,
    activeDifficulty: DifficultyLevel?,
    colors: VoidColors,
    isWide: Boolean,
    onToggleScope: (Boolean) -> Unit,
    onRefreshOnline: () -> Unit,
    onSelectTab: (GameMode) -> Unit,
    onSelectDifficultyFilter: (DifficultyLevel?) -> Unit,
    onOpenFullHallOfFame: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tabRows = remember(entries, onlineEntries, activeTab, activeDifficulty, showOnline, currentPlayerId) {
        if (showOnline) {
            val filtered = onlineEntries[activeTab].orEmpty().let { list ->
                if (activeDifficulty == null) list else list.filter { it.difficulty == activeDifficulty }
            }
            filtered.take(6).map { e ->
                val tag = if (e.mode == GameMode.CLASSIC_1978) {
                    "W${e.waveReached}"
                } else {
                    "LVL ${e.sectorReached}-${e.waveReached}"
                }
                TitleScoreRow(
                    pilotName = if (e.playerId == currentPlayerId) "${e.pilotName} (YOU)" else e.pilotName,
                    score = e.score,
                    waveTag = tag,
                    difficulty = e.difficulty,
                    isMine = e.playerId == currentPlayerId
                )
            }
        } else {
            LeaderboardLogic.entriesForMode(entries, activeTab, activeDifficulty).take(6).map { e ->
                val tag = if (e.mode == GameMode.CLASSIC_1978) {
                    "W${e.waveReached}"
                } else {
                    "LVL ${e.sectorReached}-${e.waveReached}"
                }
                TitleScoreRow(
                    pilotName = e.pilotName,
                    score = e.score,
                    waveTag = tag,
                    difficulty = e.difficulty,
                    isMine = false
                )
            }
        }
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0x8E0A141C))
            .border(1.dp, Color(0x447AA0B8), RoundedCornerShape(18.dp))
            .padding(16.dp)
    ) {
        // Card Header Row 1: ★ HIGH SCORES on left, scope badge + refresh on right
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "★",
                    color = Color(0xFFFFD65A),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = "HIGH SCORES",
                    color = Color.White,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.sp,
                    maxLines = 1,
                    softWrap = false
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val badgeColor = if (showOnline) Color(0xFF00F0FF) else Color(0xFF38FF9C)
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(badgeColor.copy(alpha = 0.14f))
                        .border(1.dp, badgeColor.copy(alpha = 0.55f), RoundedCornerShape(50))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (showOnline) "GLOBAL" else "DEVICE",
                        color = badgeColor,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false
                    )
                }

                if (showOnline) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .background(Color(0x66070D12))
                            .border(1.dp, Color(0x4400F0FF), RoundedCornerShape(50))
                            .clickable(onClick = onRefreshOnline)
                            .padding(horizontal = 8.dp, vertical = 3.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (onlineStatus == OnlineSyncStatus.SYNCING) "…" else "↻",
                            color = Color(0xFF00F0FF),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Black,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        // Card Header Row 2: Full-width Portrait-Safe ONLINE | LOCAL Toggle
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(Color(0x66070D12))
                .border(1.dp, Color(0x337AA0B8), RoundedCornerShape(50))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for ((isOnlineOption, label) in listOf(true to "ONLINE", false to "LOCAL")) {
                val active = showOnline == isOnlineOption
                val pillAccent = if (isOnlineOption) Color(0xFF00F0FF) else Color(0xFF38FF9C)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (active) pillAccent.copy(alpha = 0.20f) else Color.Transparent)
                        .then(
                            if (active) Modifier.border(1.dp, pillAccent, RoundedCornerShape(50))
                            else Modifier
                        )
                        .clickable { onToggleScope(isOnlineOption) }
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        color = if (active) pillAccent else Color(0xFF8AA2B2),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(50))
                .background(Color(0x66070D12))
                .border(1.dp, Color(0x337AA0B8), RoundedCornerShape(50))
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            for (mode in GameMode.entries) {
                val active = mode == activeTab
                val tabLabel = when (mode) {
                    GameMode.CLASSIC_1978 -> "RETRO"
                    GameMode.CAMPAIGN -> "CAMPAIGN"
                    GameMode.ENDLESS -> "ENDLESS"
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (active) Color(0x33FFD65A) else Color.Transparent)
                        .then(
                            if (active) Modifier.border(1.dp, Color(0xFFFFD65A), RoundedCornerShape(50))
                            else Modifier
                        )
                        .clickable { onSelectTab(mode) }
                        .padding(horizontal = 4.dp, vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = tabLabel,
                        color = if (active) Color(0xFFFFE588) else Color(0xFF93AAB8),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        DifficultyFilterBar(
            selected = activeDifficulty,
            onSelect = onSelectDifficultyFilter
        )

        Spacer(modifier = Modifier.height(10.dp))

        val bodyContent: @Composable () -> Unit = {
            if (tabRows.isEmpty()) {
                val emptyHeadline = when {
                    showOnline && onlineStatus == OnlineSyncStatus.SYNCING -> "SYNCING SHARED BOARD..."
                    showOnline && onlineStatus == OnlineSyncStatus.OFFLINE -> "OFFLINE — TAP ↻ TO RETRY"
                    showOnline -> "NO ONLINE RECORDS YET"
                    else -> "NO RECORDS YET"
                }
                val diffHint = if (activeDifficulty != null) " (${activeDifficulty.displayName})" else ""
                val emptySub = if (showOnline) {
                    "SET YOUR PILOT NAME & PLAY ${activeTab.title}$diffHint"
                } else {
                    "PLAY ${activeTab.title}$diffHint TO CLAIM #1"
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 36.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = emptyHeadline,
                            color = Color(0xFFFFD65A),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = emptySub,
                            color = Color(0xFF8AA2B2),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Column(
                    modifier = if (isWide) {
                        Modifier
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                    } else {
                        Modifier.fillMaxWidth()
                    },
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    tabRows.forEachIndexed { index, row ->
                        val rank = index + 1
                        val rankColor = when {
                            row.isMine -> Color(0xFF00F0FF)
                            rank == 1 -> Color(0xFFFFD65A)
                            rank == 2 -> Color(0xFFD8EEFF)
                            rank == 3 -> Color(0xFFFFAB5E)
                            else -> colors.primary
                        }
                        val rowBg = when {
                            row.isMine -> Color(0x2200F0FF)
                            rank == 1 -> Color(0x24FFD65A)
                            rank == 2 -> Color(0x16D8EEFF)
                            rank == 3 -> Color(0x16FFAB5E)
                            else -> Color(0x142A4842)
                        }
                        val borderColor = when {
                            row.isMine -> Color(0xAA00F0FF)
                            rank == 1 -> Color(0x99FFD65A)
                            rank == 2 -> Color(0x44D8EEFF)
                            rank == 3 -> Color(0x44FFAB5E)
                            else -> Color(0x2838FF9C)
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(rowBg)
                                .border(1.dp, borderColor, RoundedCornerShape(10.dp))
                                .padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (rank == 1) "#1 ★" else "#$rank",
                                color = rankColor,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                modifier = Modifier.width(42.dp)
                            )
                            Text(
                                text = row.pilotName,
                                color = if (row.isMine || rank <= 3) rankColor else Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            val diffColor = difficultyBadgeColor(row.difficulty)
                            Column(
                                horizontalAlignment = Alignment.End,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = formatDimLeadingZeroScore(row.score, brightColor = if (rank == 1) Color(0xFFFFE588) else Color.White),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = row.waveTag,
                                        color = if (rank == 1) Color(0xFFFFD65A) else Color(0xFF93AAB8),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(4.dp))
                                            .background(diffColor.copy(alpha = 0.16f))
                                            .border(0.8.dp, diffColor.copy(alpha = 0.55f), RoundedCornerShape(4.dp))
                                            .padding(horizontal = 5.dp, vertical = 1.dp)
                                    ) {
                                        Text(
                                            text = row.difficulty.displayName,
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
        }

        if (isWide) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                bodyContent()
            }
        } else {
            bodyContent()
        }

        Spacer(modifier = Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .clip(RoundedCornerShape(50))
                .background(Color(0x66101D26))
                .border(1.dp, Color(0x447AA0B8), RoundedCornerShape(50))
                .clickable(onClick = onOpenFullHallOfFame)
                .padding(horizontal = 18.dp, vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "FULL HALL OF FAME →",
                color = Color(0xFFD6E4F0),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
                letterSpacing = 0.8.sp
            )
        }
    }
}

internal fun formatDimLeadingZeroScore(score: Int, brightColor: Color): androidx.compose.ui.text.AnnotatedString {
    val padded = score.coerceAtLeast(0).toString().padStart(6, '0')
    val firstNonZero = padded.indexOfFirst { it != '0' }
    val splitIndex = if (firstNonZero == -1) padded.length - 1 else firstNonZero
    val leadingZeros = padded.substring(0, splitIndex)
    val significant = padded.substring(splitIndex)
    return buildAnnotatedString {
        if (leadingZeros.isNotEmpty()) {
            withStyle(SpanStyle(color = brightColor.copy(alpha = 0.34f))) {
                append(leadingZeros)
            }
        }
        withStyle(SpanStyle(color = brightColor)) {
            append(significant)
        }
    }
}

@Composable
internal fun PilotNicknameDialog(
    currentName: String,
    colors: VoidColors,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var input by remember(currentName) { mutableStateOf(currentName) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.80f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.Center
    ) {
        NeonPanel(
            borderColor = Color(0xFF00F0FF),
            panelColor = colors.panel,
            modifier = Modifier
                .widthIn(max = 400.dp)
                .fillMaxWidth(0.90f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            borderAlpha = 0.85f
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "PILOT CALLSIGN",
                    color = Color(0xFF00F0FF),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace,
                    letterSpacing = 1.4.sp
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "VISIBLE ON SHARED ONLINE LEADERBOARD (MAX 8 CHARS)",
                    color = colors.textMuted,
                    fontSize = 10.sp,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(14.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color.Black.copy(alpha = 0.78f))
                        .border(1.3.dp, Color(0xFF00F0FF).copy(alpha = 0.75f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 14.dp, vertical = 12.dp)
                ) {
                    if (input.isEmpty()) {
                        Text(
                            text = "ENTER NICKNAME",
                            color = colors.textMuted.copy(alpha = 0.6f),
                            fontSize = 14.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                    BasicTextField(
                        value = input,
                        onValueChange = { raw ->
                            input = raw.uppercase()
                                .filter { it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_' }
                                .take(8)
                        },
                        singleLine = true,
                        cursorBrush = SolidColor(Color(0xFF00F0FF)),
                        textStyle = TextStyle(
                            color = Color.White,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                            letterSpacing = 1.2.sp
                        ),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Characters,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = { onSave(input) }
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NeonActionButton(
                        label = "CANCEL",
                        accentColor = colors.textMuted,
                        onClick = onDismiss,
                        modifier = Modifier.weight(1f),
                        fontSize = 12.sp
                    )
                    NeonActionButton(
                        label = "SAVE",
                        accentColor = Color(0xFFFFE066),
                        onClick = { onSave(input) },
                        modifier = Modifier.weight(1f),
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

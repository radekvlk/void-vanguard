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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cz.radekvlk.voidvanguard.data.ProfileMutations
import cz.radekvlk.voidvanguard.model.FoldLayoutInfo
import cz.radekvlk.voidvanguard.model.PlayerProfile
import cz.radekvlk.voidvanguard.model.ShipChassis
import cz.radekvlk.voidvanguard.model.UpgradeType
import cz.radekvlk.voidvanguard.model.VisualTheme
import cz.radekvlk.voidvanguard.ui.theme.NeonActionButton
import cz.radekvlk.voidvanguard.ui.theme.NeonPanel
import cz.radekvlk.voidvanguard.ui.theme.ShipPreviewCanvas
import cz.radekvlk.voidvanguard.ui.theme.VoidColors
import cz.radekvlk.voidvanguard.ui.theme.toVoidColors

@Composable
fun HangarScreen(
    profile: PlayerProfile,
    foldInfo: FoldLayoutInfo,
    onUpdateProfile: (PlayerProfile) -> Unit,
    onBack: () -> Unit
) {
    val colors = profile.selectedTheme.toVoidColors()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.background)
            .safeDrawingPadding()
            .padding(16.dp)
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
                Text(
                    text = "HANGAR & TECH LAB",
                    color = colors.primary,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Black,
                    fontFamily = FontFamily.Monospace
                )
            }
            NeonPanel(
                borderColor = Color(0xFFFFE066),
                panelColor = colors.panel,
                cornerRadius = 8.dp
            ) {
                Text(
                    text = "STAR CORES: ${profile.starCores}",
                    color = Color(0xFFFFE066),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (foldInfo.isWideScreen) {
            Row(
                modifier = Modifier.fillMaxSize(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                NeonPanel(
                    borderColor = colors.primary,
                    panelColor = colors.panel,
                    modifier = Modifier
                        .weight(0.45f)
                        .fillMaxHeight()
                ) {
                    ChassisAndThemeColumn(
                        profile = profile,
                        colors = colors,
                        onUpdateProfile = onUpdateProfile,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp)
                    )
                }

                NeonPanel(
                    borderColor = colors.secondary,
                    panelColor = colors.panel,
                    modifier = Modifier
                        .weight(0.55f)
                        .fillMaxHeight()
                ) {
                    UpgradesColumn(
                        profile = profile,
                        colors = colors,
                        onUpdateProfile = onUpdateProfile,
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp)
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
                    ChassisAndThemeColumn(
                        profile = profile,
                        colors = colors,
                        onUpdateProfile = onUpdateProfile,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    )
                }
                NeonPanel(borderColor = colors.secondary, panelColor = colors.panel) {
                    UpgradesColumn(
                        profile = profile,
                        colors = colors,
                        onUpdateProfile = onUpdateProfile,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun ChassisAndThemeColumn(
    profile: PlayerProfile,
    colors: VoidColors,
    onUpdateProfile: (PlayerProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "CHASSIS HULLS",
            color = colors.primary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )

        for (chassis in ShipChassis.entries) {
            val unlocked = chassis in profile.unlockedChassis
            val selected = chassis == profile.selectedChassis
            val border = when {
                selected -> colors.shield
                unlocked -> colors.primary.copy(alpha = 0.45f)
                else -> Color(0xFF344252)
            }
            val shape = RoundedCornerShape(10.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(if (selected) colors.shield.copy(alpha = 0.12f) else Color(0xFF070C14), shape)
                    .border(BorderStroke(1.3.dp, border), shape)
                    .clickable {
                        ProfileMutations.unlockOrSelectChassis(profile, chassis)?.let(onUpdateProfile)
                    }
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ShipPreviewCanvas(
                    chassis = chassis,
                    theme = profile.selectedTheme,
                    modifier = Modifier.size(56.dp),
                    scale = 1.25f
                )
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = chassis.displayName,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = chassis.tagline,
                        color = colors.textMuted,
                        fontSize = 11.sp
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        selected -> "ACTIVE"
                        unlocked -> "EQUIP"
                        else -> "${chassis.unlockCost} C"
                    },
                    color = when {
                        selected -> colors.shield
                        unlocked -> colors.primary
                        profile.starCores >= chassis.unlockCost -> Color(0xFFFFE066)
                        else -> Color(0xFF607080)
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "OLED NEON THEME",
            color = colors.primary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            for (theme in VisualTheme.entries) {
                val active = theme == profile.selectedTheme
                val accent = Color(theme.primaryNeonArgb)
                val shape = RoundedCornerShape(8.dp)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(shape)
                        .background(if (active) accent.copy(alpha = 0.16f) else Color(0xFF080D14), shape)
                        .border(BorderStroke(1.3.dp, if (active) accent else accent.copy(alpha = 0.35f)), shape)
                        .clickable { onUpdateProfile(profile.copy(selectedTheme = theme)) }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = theme.displayName.split(" ").first(),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
            }
        }
    }
}

@Composable
private fun UpgradesColumn(
    profile: PlayerProfile,
    colors: VoidColors,
    onUpdateProfile: (PlayerProfile) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "PERMANENT SHIP SYSTEMS",
            color = colors.secondary,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace
        )

        for (upg in UpgradeType.entries) {
            val lvl = profile.upgrades.levelOf(upg)
            val cost = upg.nextCost(lvl)
            val canBuy = cost != null && profile.starCores >= cost
            val shape = RoundedCornerShape(10.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(shape)
                    .background(Color(0xFF070C14), shape)
                    .border(BorderStroke(1.dp, colors.secondary.copy(alpha = 0.35f)), shape)
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = upg.title,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = upg.description,
                        color = colors.textMuted,
                        fontSize = 11.sp
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        for (i in 1..upg.maxLevel) {
                            Box(
                                modifier = Modifier
                                    .width(22.dp)
                                    .height(5.dp)
                                    .background(
                                        if (i <= lvl) colors.shield else Color(0xFF233040),
                                        RoundedCornerShape(2.dp)
                                    )
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                NeonActionButton(
                    label = if (cost == null) "MAX" else "$cost C",
                    accentColor = if (cost == null) colors.shield else Color(0xFFFFE066),
                    enabled = canBuy,
                    onClick = {
                        ProfileMutations.purchaseUpgrade(profile, upg)?.let(onUpdateProfile)
                    },
                    fontSize = 12.sp,
                    verticalPadding = 8.dp
                )
            }
        }
    }
}

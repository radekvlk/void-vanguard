package cz.radekvlk.voidvanguard.model

enum class GameMode(val title: String) {
    CAMPAIGN("SECTOR CAMPAIGN"),
    ENDLESS("ENDLESS ARCADE")
}

enum class VisualTheme(
    val displayName: String,
    val backgroundArgb: Long,
    val panelArgb: Long,
    val primaryNeonArgb: Long,
    val secondaryNeonArgb: Long,
    val dangerNeonArgb: Long,
    val shieldNeonArgb: Long,
    val gridColorArgb: Long,
    val bossNeonArgb: Long
) {
    CYBER_CYAN(
        displayName = "Cyber Cyan",
        backgroundArgb = 0xFF000000L,
        panelArgb = 0xFF050A12L,
        primaryNeonArgb = 0xFF00F0FFL,
        secondaryNeonArgb = 0xFFFF2E97L,
        dangerNeonArgb = 0xFFFF3B5CL,
        shieldNeonArgb = 0xFF18FF9CL,
        gridColorArgb = 0xFF0A2A3DL,
        bossNeonArgb = 0xFF9D4EDDL
    ),
    RETRO_EMERALD(
        displayName = "Retro Emerald",
        backgroundArgb = 0xFF000000L,
        panelArgb = 0xFF030D08L,
        primaryNeonArgb = 0xFF2BFF88L,
        secondaryNeonArgb = 0xFF00E5FFL,
        dangerNeonArgb = 0xFFFF5252L,
        shieldNeonArgb = 0xFF69F0AEL,
        gridColorArgb = 0xFF09321FL,
        bossNeonArgb = 0xFFFFB300L
    ),
    SYNTH_MAGENTA(
        displayName = "Synthwave Magenta",
        backgroundArgb = 0xFF000000L,
        panelArgb = 0xFF0D0412L,
        primaryNeonArgb = 0xFFFF3DF0L,
        secondaryNeonArgb = 0xFF00F5D4L,
        dangerNeonArgb = 0xFFFF4D6DL,
        shieldNeonArgb = 0xFF4CC9F0L,
        gridColorArgb = 0xFF330D42L,
        bossNeonArgb = 0xFFFF9E00L
    ),
    AMBER_CRT(
        displayName = "Amber Tactical",
        backgroundArgb = 0xFF000000L,
        panelArgb = 0xFF0F0902L,
        primaryNeonArgb = 0xFFFFB000L,
        secondaryNeonArgb = 0xFF00E5FFL,
        dangerNeonArgb = 0xFFFF3D3DL,
        shieldNeonArgb = 0xFF76FF03L,
        gridColorArgb = 0xFF382200L,
        bossNeonArgb = 0xFFFF5E5BL
    )
}

enum class ShipChassis(
    val displayName: String,
    val tagline: String,
    val speedMultiplier: Float,
    val fireRateMultiplier: Float,
    val dashCooldownMultiplier: Float,
    val bonusLives: Int,
    val unlockCost: Int
) {
    VANGUARD(
        displayName = "VANGUARD MK-I",
        tagline = "Balanced interceptor with crisp plasma cadence.",
        speedMultiplier = 1.0f,
        fireRateMultiplier = 1.0f,
        dashCooldownMultiplier = 1.0f,
        bonusLives = 0,
        unlockCost = 0
    ),
    PHANTOM(
        displayName = "PHANTOM X-9",
        tagline = "Hyper-agile stealth hull with rapid Phase Dash.",
        speedMultiplier = 1.18f,
        fireRateMultiplier = 1.10f,
        dashCooldownMultiplier = 0.78f,
        bonusLives = 0,
        unlockCost = 180
    ),
    BASTION(
        displayName = "BASTION TITAN",
        tagline = "Reinforced dreadnought hull (+1 extra shield life).",
        speedMultiplier = 0.94f,
        fireRateMultiplier = 1.05f,
        dashCooldownMultiplier = 1.05f,
        bonusLives = 1,
        unlockCost = 260
    )
}

enum class WeaponType(
    val displayName: String,
    val shortLabel: String,
    val accentColorArgb: Long
) {
    TWIN_PLASMA("Twin Plasma", "PLASMA", 0xFF00F0FFL),
    SPREAD_VULCAN("Spread Vulcan", "VULCAN", 0xFFFFB000L),
    PIERCING_RAILGUN("Piercing Railgun", "RAILGUN", 0xFF00FFAAL),
    HOMING_MISSILES("Homing Missiles", "SEEKER", 0xFFFF3DF0L)
}

enum class ControlLayoutMode(val displayName: String) {
    COCKPIT("Tactical Cockpit (Thumbs Outside Arena)"),
    FULL_BLEED("Full-Bleed Direct Touch")
}

enum class FoldPosture {
    UNFOLDED_WIDE,
    FLEX_TABLETOP,
    FOLDED_COVER
}

data class FoldLayoutInfo(
    val posture: FoldPosture = FoldPosture.UNFOLDED_WIDE,
    val hingeTopPx: Int = 0,
    val hingeBottomPx: Int = 0,
    val isWideScreen: Boolean = true
)

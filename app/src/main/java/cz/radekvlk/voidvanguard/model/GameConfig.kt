package cz.radekvlk.voidvanguard.model

enum class DifficultyLevel(
    val displayName: String,
    val description: String,
    val enemySpeedMult: Float,
    val enemyFireIntervalMult: Float,
    val maxVolleyShooters: Int,
    val aimedShotChance: Float,
    val bossHpMult: Float,
    val bossShieldAbsorbEvery: Int,
    val playerFireCooldownMult: Float,
    val weaponDropChance: Float,
    val weaponDurationMult: Float,
    val ownBunkerBlocksPlayerShots: Boolean,
    val bonusLives: Int
) {
    EASY(
        displayName = "EASY",
        description = "Relaxed pace, +2 hulls, generous weapon drops",
        enemySpeedMult = 0.62f,
        enemyFireIntervalMult = 1.60f,
        maxVolleyShooters = 1,
        aimedShotChance = 0.08f,
        bossHpMult = 0.55f,
        bossShieldAbsorbEvery = 2,
        playerFireCooldownMult = 0.80f,
        weaponDropChance = 0.075f,
        weaponDurationMult = 1.32f,
        ownBunkerBlocksPlayerShots = false,
        bonusLives = 2
    ),
    NORMAL(
        displayName = "NORMAL",
        description = "Balanced arcade challenge & tactical bosses",
        enemySpeedMult = 0.82f,
        enemyFireIntervalMult = 1.25f,
        maxVolleyShooters = 2,
        aimedShotChance = 0.16f,
        bossHpMult = 0.72f,
        bossShieldAbsorbEvery = 2,
        playerFireCooldownMult = 0.85f,
        weaponDropChance = 0.058f,
        weaponDurationMult = 1.20f,
        ownBunkerBlocksPlayerShots = false,
        bonusLives = 0
    ),
    HARD(
        displayName = "HARD",
        description = "Intense aimed volleys, strict bunkers & tough bosses",
        enemySpeedMult = 1.05f,
        enemyFireIntervalMult = 0.95f,
        maxVolleyShooters = 3,
        aimedShotChance = 0.30f,
        bossHpMult = 1.00f,
        bossShieldAbsorbEvery = 3,
        playerFireCooldownMult = 0.98f,
        weaponDropChance = 0.036f,
        weaponDurationMult = 1.0f,
        ownBunkerBlocksPlayerShots = true,
        bonusLives = 0
    )
}

enum class GameMode(val title: String, val shortTitle: String) {
    CLASSIC_1978("CLASSIC 1978", "1978"),
    CAMPAIGN("SECTOR CAMPAIGN", "CAMPAIGN"),
    ENDLESS("ENDLESS ARCADE", "ENDLESS")
}

enum class VisualTheme(
    val displayName: String,
    val shortName: String,
    val backgroundArgb: Long,
    val panelArgb: Long,
    val primaryNeonArgb: Long,
    val secondaryNeonArgb: Long,
    val dangerNeonArgb: Long,
    val shieldNeonArgb: Long,
    val gridColorArgb: Long,
    val bossNeonArgb: Long
) {
    CLASSIC_1978(
        displayName = "1978 Remastered",
        shortName = "1978",
        backgroundArgb = 0xFF000000L,
        panelArgb = 0xFF071118L,
        primaryNeonArgb = 0xFF38FF9CL,
        secondaryNeonArgb = 0xFF66F7FFL,
        dangerNeonArgb = 0xFFFF3855L,
        shieldNeonArgb = 0xFF38FF9CL,
        gridColorArgb = 0xFF0D2E28L,
        bossNeonArgb = 0xFFFF4D6DL
    ),
    CYBER_CYAN(
        displayName = "Cyber Cyan",
        shortName = "Cyber",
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
        shortName = "Emerald",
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
        shortName = "Synth",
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
        shortName = "Amber",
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
    TWIN_PLASMA("Pulse Cannon", "PULSE", 0xFF00F0FFL),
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

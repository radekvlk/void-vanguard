package cz.radekvlk.voidvanguard.model

enum class UpgradeType(
    val title: String,
    val description: String,
    val maxLevel: Int = 5,
    val baseCost: Int = 40
) {
    FIRE_RATE("Plasma Capacitors", "+7% fire rate per level", 5, 45),
    HULL_PLATING("Hull Plating", "+1 starting hull life at Lv.2 & Lv.5", 5, 65),
    DASH_COOLDOWN("Phase Thrusters", "-9% Phase Dash cooldown per level", 5, 50),
    EMP_CHARGE("EMP Dynamo", "+12% faster EMP Nova charge per level", 5, 50),
    BUNKER_ARMOR("Bunker Lattice", "+12% voxel bunker durability & repair", 5, 40),
    CORE_MAGNET("Core Tractor", "+35% Star Core & module magnet range", 5, 35);

    fun nextCost(currentLevel: Int): Int? {
        if (currentLevel >= maxLevel) return null
        return baseCost + currentLevel * (baseCost / 2 + 15)
    }
}

data class UpgradeLevels(
    val fireRate: Int = 0,
    val hullPlating: Int = 0,
    val dashCooldown: Int = 0,
    val empCharge: Int = 0,
    val bunkerArmor: Int = 0,
    val coreMagnet: Int = 0
) {
    fun levelOf(type: UpgradeType): Int = when (type) {
        UpgradeType.FIRE_RATE -> fireRate
        UpgradeType.HULL_PLATING -> hullPlating
        UpgradeType.DASH_COOLDOWN -> dashCooldown
        UpgradeType.EMP_CHARGE -> empCharge
        UpgradeType.BUNKER_ARMOR -> bunkerArmor
        UpgradeType.CORE_MAGNET -> coreMagnet
    }

    fun incremented(type: UpgradeType): UpgradeLevels = when (type) {
        UpgradeType.FIRE_RATE -> copy(fireRate = (fireRate + 1).coerceAtMost(type.maxLevel))
        UpgradeType.HULL_PLATING -> copy(hullPlating = (hullPlating + 1).coerceAtMost(type.maxLevel))
        UpgradeType.DASH_COOLDOWN -> copy(dashCooldown = (dashCooldown + 1).coerceAtMost(type.maxLevel))
        UpgradeType.EMP_CHARGE -> copy(empCharge = (empCharge + 1).coerceAtMost(type.maxLevel))
        UpgradeType.BUNKER_ARMOR -> copy(bunkerArmor = (bunkerArmor + 1).coerceAtMost(type.maxLevel))
        UpgradeType.CORE_MAGNET -> copy(coreMagnet = (coreMagnet + 1).coerceAtMost(type.maxLevel))
    }

    fun fireRateMultiplier(): Float = 1f + fireRate * 0.07f
    fun bonusLives(): Int = (if (hullPlating >= 2) 1 else 0) + (if (hullPlating >= 5) 1 else 0)
    fun dashCooldownMultiplier(): Float = (1f - dashCooldown * 0.09f).coerceAtLeast(0.5f)
    fun empChargeMultiplier(): Float = 1f + empCharge * 0.12f
    fun bunkerRepairMultiplier(): Float = 1f + bunkerArmor * 0.12f
    fun magnetRadius(): Float = 95f + coreMagnet * 42f
}

data class PlayerProfile(
    val starCores: Int = 0,
    val classicBestScore: Int = 0,
    val campaignBestScore: Int = 0,
    val endlessBestScore: Int = 0,
    val highestUnlockedSector: Int = 1,
    val lastPilotName: String = "ACE",
    val hasCustomPilotName: Boolean = false,
    val selectedChassis: ShipChassis = ShipChassis.VANGUARD,
    val unlockedChassis: Set<ShipChassis> = setOf(ShipChassis.VANGUARD),
    val selectedTheme: VisualTheme = VisualTheme.CLASSIC_1978,
    val upgrades: UpgradeLevels = UpgradeLevels(),
    val difficulty: DifficultyLevel = DifficultyLevel.NORMAL,
    val autoFireEnabled: Boolean = true,
    val leftThumbMove: Boolean = false,
    val controlLayoutMode: ControlLayoutMode = ControlLayoutMode.FULL_BLEED,
    val dragSensitivity: Float = 1.15f,
    val hapticsEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val musicEnabled: Boolean = true,
    val screenShakeEnabled: Boolean = true
) {
    fun bestScoreFor(mode: GameMode): Int = when (mode) {
        GameMode.CLASSIC_1978 -> classicBestScore
        GameMode.CAMPAIGN -> campaignBestScore
        GameMode.ENDLESS -> endlessBestScore
    }
}

enum class GamePhase {
    TITLE,
    PLAYING,
    PAUSED,
    SECTOR_CLEAR,
    GAME_OVER,
    VICTORY
}

data class HudSnapshot(
    val phase: GamePhase = GamePhase.TITLE,
    val mode: GameMode = GameMode.CLASSIC_1978,
    val difficulty: DifficultyLevel = DifficultyLevel.NORMAL,
    val sector: Int = 1,
    val sectorName: String = "NEON PERIMETER",
    val waveInSector: Int = 1,
    val wavesPerLevel: Int = 4,
    val totalWave: Int = 1,
    val score: Int = 0,
    val bestScore: Int = 0,
    val runStarCores: Int = 0,
    val lives: Int = 3,
    val maxLives: Int = 4,
    val combo: Int = 1,
    val comboTimerFraction: Float = 0f,
    val empCharge: Float = 0f,
    val dashCooldownFraction: Float = 0f,
    val activeWeapon: WeaponType = WeaponType.TWIN_PLASMA,
    val weaponTimerFraction: Float = 0f,
    val wingmanActive: Boolean = false,
    val bossActive: Boolean = false,
    val bossName: String = "",
    val bossHpFraction: Float = 0f,
    val bossPhase: Int = 1,
    val bossShieldActive: Boolean = false,
    val bossAliveTurrets: Int = 0,
    val bossTotalTurrets: Int = 0,
    val enemiesRemaining: Int = 0,
    val autoFireEnabled: Boolean = true,
    val bannerText: String = "",
    val bossWeaponSummary: String = ""
)

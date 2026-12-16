package cz.radekvlk.voidvanguard.data

import android.content.Context
import android.content.SharedPreferences
import cz.radekvlk.voidvanguard.model.ControlLayoutMode
import cz.radekvlk.voidvanguard.model.DifficultyLevel
import cz.radekvlk.voidvanguard.model.GameMode
import cz.radekvlk.voidvanguard.model.PlayerProfile
import cz.radekvlk.voidvanguard.model.ShipChassis
import cz.radekvlk.voidvanguard.model.UpgradeLevels
import cz.radekvlk.voidvanguard.model.UpgradeType
import cz.radekvlk.voidvanguard.model.VisualTheme

interface ProfileStore {
    fun load(): PlayerProfile
    fun save(profile: PlayerProfile)
}

class SharedPreferencesProfileRepository(context: Context) : ProfileStore {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun load(): PlayerProfile {
        val unlockedRaw = prefs.getStringSet(KEY_UNLOCKED_CHASSIS, setOf(ShipChassis.VANGUARD.name))
            ?: setOf(ShipChassis.VANGUARD.name)
        val unlockedChassis = unlockedRaw.mapNotNull { name ->
            runCatching { ShipChassis.valueOf(name) }.getOrNull()
        }.toSet().ifEmpty { setOf(ShipChassis.VANGUARD) }

        val selectedChassis = prefs.getString(KEY_SELECTED_CHASSIS, ShipChassis.VANGUARD.name)
            ?.let { runCatching { ShipChassis.valueOf(it) }.getOrNull() }
            ?.takeIf { it in unlockedChassis }
            ?: ShipChassis.VANGUARD

        val storedTheme = prefs.getString(KEY_SELECTED_THEME, VisualTheme.CLASSIC_1978.name)
            ?.let { runCatching { VisualTheme.valueOf(it) }.getOrNull() }
            ?: VisualTheme.CLASSIC_1978

        val migrated130 = prefs.getBoolean(KEY_CLASSIC_THEME_MIGRATED_130, false)
        val selectedTheme = if (!migrated130) {
            prefs.edit()
                .putString(KEY_SELECTED_THEME, VisualTheme.CLASSIC_1978.name)
                .putBoolean(KEY_CLASSIC_THEME_MIGRATED_130, true)
                .apply()
            VisualTheme.CLASSIC_1978
        } else {
            storedTheme
        }

        val layoutMode = prefs.getString(KEY_CONTROL_LAYOUT, ControlLayoutMode.FULL_BLEED.name)
            ?.let { runCatching { ControlLayoutMode.valueOf(it) }.getOrNull() }
            ?: ControlLayoutMode.FULL_BLEED

        val difficulty = prefs.getString(KEY_DIFFICULTY, DifficultyLevel.NORMAL.name)
            ?.let { runCatching { DifficultyLevel.valueOf(it) }.getOrNull() }
            ?: DifficultyLevel.NORMAL

        val lastPilotName = LeaderboardLogic.sanitizePilotName(
            prefs.getString(KEY_LAST_PILOT_NAME, "ACE") ?: "ACE"
        )
        val hasCustomPilotName = prefs.getBoolean(KEY_HAS_CUSTOM_PILOT_NAME, lastPilotName != "ACE")

        return PlayerProfile(
            starCores = prefs.getInt(KEY_STAR_CORES, 0).coerceAtLeast(0),
            classicBestScore = prefs.getInt(KEY_CLASSIC_BEST, 0).coerceAtLeast(0),
            campaignBestScore = prefs.getInt(KEY_CAMPAIGN_BEST, 0).coerceAtLeast(0),
            endlessBestScore = prefs.getInt(KEY_ENDLESS_BEST, 0).coerceAtLeast(0),
            highestUnlockedSector = prefs.getInt(KEY_HIGHEST_SECTOR, 1).coerceIn(1, 999),
            lastPilotName = lastPilotName,
            hasCustomPilotName = hasCustomPilotName,
            selectedChassis = selectedChassis,
            unlockedChassis = unlockedChassis,
            selectedTheme = selectedTheme,
            upgrades = UpgradeLevels(
                fireRate = prefs.getInt(KEY_UPG_FIRE, 0).coerceIn(0, 5),
                hullPlating = prefs.getInt(KEY_UPG_HULL, 0).coerceIn(0, 5),
                dashCooldown = prefs.getInt(KEY_UPG_DASH, 0).coerceIn(0, 5),
                empCharge = prefs.getInt(KEY_UPG_EMP, 0).coerceIn(0, 5),
                bunkerArmor = prefs.getInt(KEY_UPG_BUNKER, 0).coerceIn(0, 5),
                coreMagnet = prefs.getInt(KEY_UPG_MAGNET, 0).coerceIn(0, 5)
            ),
            difficulty = difficulty,
            autoFireEnabled = prefs.getBoolean(KEY_AUTO_FIRE, true),
            leftThumbMove = prefs.getBoolean(KEY_LEFT_THUMB_MOVE, false),
            controlLayoutMode = layoutMode,
            dragSensitivity = prefs.getFloat(KEY_DRAG_SENSITIVITY, 1.15f).coerceIn(0.6f, 2.2f),
            hapticsEnabled = prefs.getBoolean(KEY_HAPTICS, true),
            sfxEnabled = prefs.getBoolean(KEY_SFX, true),
            musicEnabled = prefs.getBoolean(KEY_MUSIC, true),
            screenShakeEnabled = prefs.getBoolean(KEY_SCREEN_SHAKE, true)
        )
    }

    override fun save(profile: PlayerProfile) {
        save(profile, commitSync = false)
    }

    fun save(profile: PlayerProfile, commitSync: Boolean) {
        val editor = prefs.edit()
            .putInt(KEY_STAR_CORES, profile.starCores)
            .putInt(KEY_CLASSIC_BEST, profile.classicBestScore)
            .putInt(KEY_CAMPAIGN_BEST, profile.campaignBestScore)
            .putInt(KEY_ENDLESS_BEST, profile.endlessBestScore)
            .putInt(KEY_HIGHEST_SECTOR, profile.highestUnlockedSector.coerceIn(1, 999))
            .putString(KEY_LAST_PILOT_NAME, LeaderboardLogic.sanitizePilotName(profile.lastPilotName))
            .putBoolean(KEY_HAS_CUSTOM_PILOT_NAME, profile.hasCustomPilotName)
            .putString(KEY_SELECTED_CHASSIS, profile.selectedChassis.name)
            .putStringSet(KEY_UNLOCKED_CHASSIS, profile.unlockedChassis.map { it.name }.toSet())
            .putString(KEY_SELECTED_THEME, profile.selectedTheme.name)
            .putBoolean(KEY_CLASSIC_THEME_MIGRATED_130, true)
            .putInt(KEY_UPG_FIRE, profile.upgrades.fireRate)
            .putInt(KEY_UPG_HULL, profile.upgrades.hullPlating)
            .putInt(KEY_UPG_DASH, profile.upgrades.dashCooldown)
            .putInt(KEY_UPG_EMP, profile.upgrades.empCharge)
            .putInt(KEY_UPG_BUNKER, profile.upgrades.bunkerArmor)
            .putInt(KEY_UPG_MAGNET, profile.upgrades.coreMagnet)
            .putString(KEY_DIFFICULTY, profile.difficulty.name)
            .putBoolean(KEY_AUTO_FIRE, profile.autoFireEnabled)
            .putBoolean(KEY_LEFT_THUMB_MOVE, profile.leftThumbMove)
            .putString(KEY_CONTROL_LAYOUT, profile.controlLayoutMode.name)
            .putFloat(KEY_DRAG_SENSITIVITY, profile.dragSensitivity)
            .putBoolean(KEY_HAPTICS, profile.hapticsEnabled)
            .putBoolean(KEY_SFX, profile.sfxEnabled)
            .putBoolean(KEY_MUSIC, profile.musicEnabled)
            .putBoolean(KEY_SCREEN_SHAKE, profile.screenShakeEnabled)
        if (commitSync) {
            editor.commit()
        } else {
            editor.apply()
        }
    }

    companion object {
        private const val PREFS_NAME = "void_vanguard_profile"
        private const val KEY_STAR_CORES = "star_cores"
        private const val KEY_CLASSIC_BEST = "classic_best"
        private const val KEY_CAMPAIGN_BEST = "campaign_best"
        private const val KEY_ENDLESS_BEST = "endless_best"
        private const val KEY_HIGHEST_SECTOR = "highest_sector"
        private const val KEY_LAST_PILOT_NAME = "last_pilot_name"
        private const val KEY_HAS_CUSTOM_PILOT_NAME = "has_custom_pilot_name"
        private const val KEY_SELECTED_CHASSIS = "selected_chassis"
        private const val KEY_UNLOCKED_CHASSIS = "unlocked_chassis"
        private const val KEY_SELECTED_THEME = "selected_theme"
        private const val KEY_CLASSIC_THEME_MIGRATED_130 = "classic_theme_migrated_130"
        private const val KEY_UPG_FIRE = "upg_fire"
        private const val KEY_UPG_HULL = "upg_hull"
        private const val KEY_UPG_DASH = "upg_dash"
        private const val KEY_UPG_EMP = "upg_emp"
        private const val KEY_UPG_BUNKER = "upg_bunker"
        private const val KEY_UPG_MAGNET = "upg_magnet"
        private const val KEY_DIFFICULTY = "difficulty"
        private const val KEY_AUTO_FIRE = "auto_fire"
        private const val KEY_LEFT_THUMB_MOVE = "left_thumb_move"
        private const val KEY_CONTROL_LAYOUT = "control_layout"
        private const val KEY_DRAG_SENSITIVITY = "drag_sensitivity"
        private const val KEY_HAPTICS = "haptics"
        private const val KEY_SFX = "sfx"
        private const val KEY_MUSIC = "music_enabled"
        private const val KEY_SCREEN_SHAKE = "screen_shake"
    }
}

object ProfileMutations {
    fun purchaseUpgrade(profile: PlayerProfile, type: UpgradeType): PlayerProfile? {
        val current = profile.upgrades.levelOf(type)
        val cost = type.nextCost(current) ?: return null
        if (profile.starCores < cost) return null
        return profile.copy(
            starCores = profile.starCores - cost,
            upgrades = profile.upgrades.incremented(type)
        )
    }

    fun unlockOrSelectChassis(profile: PlayerProfile, chassis: ShipChassis): PlayerProfile? {
        if (chassis in profile.unlockedChassis) {
            return profile.copy(selectedChassis = chassis)
        }
        if (profile.starCores < chassis.unlockCost) return null
        return profile.copy(
            starCores = profile.starCores - chassis.unlockCost,
            unlockedChassis = profile.unlockedChassis + chassis,
            selectedChassis = chassis
        )
    }

    fun recordRunOutcome(
        profile: PlayerProfile,
        mode: GameMode,
        score: Int,
        earnedCores: Int,
        reachedSector: Int,
        victory: Boolean
    ): PlayerProfile {
        val unlockedSector = if (mode == GameMode.CAMPAIGN) {
            val next = if (victory) maxOf(6, reachedSector) else reachedSector
            maxOf(profile.highestUnlockedSector, next).coerceIn(1, 999)
        } else {
            profile.highestUnlockedSector
        }
        return profile.copy(
            starCores = profile.starCores + earnedCores,
            classicBestScore = if (mode == GameMode.CLASSIC_1978) {
                maxOf(profile.classicBestScore, score)
            } else {
                profile.classicBestScore
            },
            campaignBestScore = if (mode == GameMode.CAMPAIGN) {
                maxOf(profile.campaignBestScore, score)
            } else {
                profile.campaignBestScore
            },
            endlessBestScore = if (mode == GameMode.ENDLESS) {
                maxOf(profile.endlessBestScore, score)
            } else {
                profile.endlessBestScore
            },
            highestUnlockedSector = unlockedSector
        )
    }
}

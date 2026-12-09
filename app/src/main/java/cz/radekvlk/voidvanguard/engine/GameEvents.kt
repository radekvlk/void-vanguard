package cz.radekvlk.voidvanguard.engine

sealed interface SoundEvent {
    data object FIRE_PLASMA : SoundEvent
    data object FIRE_SPREAD : SoundEvent
    data object FIRE_RAILGUN : SoundEvent
    data object FIRE_MISSILE : SoundEvent
    data object FIRE_CLASSIC : SoundEvent
    data object ENEMY_FIRE : SoundEvent
    data object ENEMY_HIT : SoundEvent
    data object ENEMY_EXPLODE : SoundEvent
    data object SHIELD_BLOCK : SoundEvent
    data object SHIELD_BREAK : SoundEvent
    data object BUNKER_HIT : SoundEvent
    data object SHOT_CLASH : SoundEvent
    data object PLAYER_HIT : SoundEvent
    data object DASH : SoundEvent
    data object EMP_NOVA : SoundEvent
    data object POWERUP : SoundEvent
    data object STAR_CORE : SoundEvent
    data object UFO_HUM : SoundEvent
    data object UFO_LOOP_START : SoundEvent
    data object UFO_LOOP_STOP : SoundEvent
    data object UFO_EXPLODE : SoundEvent
    data object EXTRA_LIFE : SoundEvent
    data object NEW_RECORD : SoundEvent
    data object BOSS_WARNING : SoundEvent
    data object BOSS_LASER : SoundEvent
    data object BOSS_EXPLODE : SoundEvent
    data object WAVE_CLEAR : SoundEvent
    data object GAME_OVER : SoundEvent
    data class BEAT_PULSE(val step: Int) : SoundEvent
}

enum class HapticEvent {
    LIGHT_FIRE,
    ENEMY_KILL,
    DASH,
    PLAYER_HIT,
    EMP_NOVA,
    BOSS_EXPLODE,
    POWERUP
}

data class PlayerInput(
    val dragDeltaNormalizedX: Float = 0f,
    val moveAxis: Float = 0f,
    val manualFireHeld: Boolean = false,
    val dashRequested: Boolean = false,
    val dashDirHint: Float = 0f,
    val empRequested: Boolean = false
)

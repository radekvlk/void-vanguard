package cz.radekvlk.voidvanguard.haptics

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import cz.radekvlk.voidvanguard.engine.HapticEvent

class HapticController(context: Context) {

    @Volatile
    var enabled: Boolean = true

    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private var lastFireHapticMs = 0L
    private var lastKillHapticMs = 0L

    fun triggerAll(events: List<HapticEvent>) {
        if (!enabled) return
        val vib = vibrator ?: return
        if (!vib.hasVibrator()) return
        val now = System.currentTimeMillis()

        for (ev in events) {
            runCatching {
                when (ev) {
                    HapticEvent.LIGHT_FIRE -> {
                        if (now - lastFireHapticMs >= 110L) {
                            lastFireHapticMs = now
                            playPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_TICK, 0.25f, 10L, 45)
                        }
                    }
                    HapticEvent.ENEMY_KILL -> {
                        if (now - lastKillHapticMs >= 45L) {
                            lastKillHapticMs = now
                            playPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_CLICK, 0.55f, 18L, 95)
                        }
                    }
                    HapticEvent.DASH -> {
                        playPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.72f, 28L, 140)
                    }
                    HapticEvent.PLAYER_HIT -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            playPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_THUD, 0.95f, 65L, 220)
                        } else {
                            vib.vibrate(VibrationEffect.createOneShot(65L, 220))
                        }
                    }
                    HapticEvent.EMP_NOVA -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && vib.areAllPrimitivesSupported(
                                VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                                VibrationEffect.Composition.PRIMITIVE_THUD
                            )
                        ) {
                            val comp = VibrationEffect.startComposition()
                                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.85f)
                                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 35)
                                .compose()
                            vib.vibrate(comp)
                        } else {
                            vib.vibrate(VibrationEffect.createOneShot(90L, 230))
                        }
                    }
                    HapticEvent.BOSS_EXPLODE -> {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && vib.areAllPrimitivesSupported(
                                VibrationEffect.Composition.PRIMITIVE_THUD,
                                VibrationEffect.Composition.PRIMITIVE_SPIN
                            )
                        ) {
                            val comp = VibrationEffect.startComposition()
                                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f)
                                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 0.9f, 50)
                                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.95f, 60)
                                .compose()
                            vib.vibrate(comp)
                        } else {
                            vib.vibrate(VibrationEffect.createOneShot(180L, 255))
                        }
                    }
                    HapticEvent.POWERUP -> {
                        playPrimitive(vib, VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.5f, 25L, 120)
                    }
                }
            }
        }
    }

    private fun playPrimitive(
        vib: Vibrator,
        primitiveId: Int,
        scale: Float,
        fallbackMs: Long,
        fallbackAmp: Int
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && vib.areAllPrimitivesSupported(primitiveId)) {
            val comp = VibrationEffect.startComposition()
                .addPrimitive(primitiveId, scale)
                .compose()
            vib.vibrate(comp)
        } else {
            vib.vibrate(VibrationEffect.createOneShot(fallbackMs, fallbackAmp))
        }
    }
}

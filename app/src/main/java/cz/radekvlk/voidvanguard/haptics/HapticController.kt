package cz.radekvlk.voidvanguard.haptics

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import cz.radekvlk.voidvanguard.engine.HapticEvent
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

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

    private val hasVibrator: Boolean = runCatching { vibrator?.hasVibrator() == true }.getOrDefault(false)
    private val released = AtomicBoolean(false)
    private val inFlight = AtomicBoolean(false)
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "VoidHaptics").apply { isDaemon = true }
    }

    private val fireEffect: VibrationEffect?
    private val killEffect: VibrationEffect?
    private val dashEffect: VibrationEffect?
    private val hitEffect: VibrationEffect?
    private val empEffect: VibrationEffect?
    private val bossEffect: VibrationEffect?
    private val powerupEffect: VibrationEffect?

    private var lastFireHapticMs = 0L
    private var lastKillHapticMs = 0L

    init {
        val vib = vibrator
        if (vib != null && hasVibrator) {
            fireEffect = buildSingleEffect(vib, VibrationEffect.Composition.PRIMITIVE_TICK, 0.25f, 10L, 45)
            killEffect = buildSingleEffect(vib, VibrationEffect.Composition.PRIMITIVE_CLICK, 0.55f, 18L, 95)
            dashEffect = buildSingleEffect(vib, VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.72f, 28L, 140)
            hitEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                buildSingleEffect(vib, VibrationEffect.Composition.PRIMITIVE_THUD, 0.95f, 65L, 220)
            } else {
                VibrationEffect.createOneShot(65L, 220)
            }
            empEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                runCatching {
                    vib.areAllPrimitivesSupported(
                        VibrationEffect.Composition.PRIMITIVE_QUICK_RISE,
                        VibrationEffect.Composition.PRIMITIVE_THUD
                    )
                }.getOrDefault(false)
            ) {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.85f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f, 35)
                    .compose()
            } else {
                VibrationEffect.createOneShot(90L, 230)
            }
            bossEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                runCatching {
                    vib.areAllPrimitivesSupported(
                        VibrationEffect.Composition.PRIMITIVE_THUD,
                        VibrationEffect.Composition.PRIMITIVE_SPIN
                    )
                }.getOrDefault(false)
            ) {
                VibrationEffect.startComposition()
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 1.0f)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_SPIN, 0.9f, 50)
                    .addPrimitive(VibrationEffect.Composition.PRIMITIVE_THUD, 0.95f, 60)
                    .compose()
            } else {
                VibrationEffect.createOneShot(180L, 255)
            }
            powerupEffect = buildSingleEffect(vib, VibrationEffect.Composition.PRIMITIVE_QUICK_RISE, 0.5f, 25L, 120)
        } else {
            fireEffect = null
            killEffect = null
            dashEffect = null
            hitEffect = null
            empEffect = null
            bossEffect = null
            powerupEffect = null
        }
    }

    fun triggerAll(events: List<HapticEvent>) {
        if (!enabled || !hasVibrator || released.get()) return
        val vib = vibrator ?: return
        val now = System.currentTimeMillis()

        // Coalesce into at most 1 vibration per frame, picking the strongest event
        var chosenPriority = -1
        var chosenEffect: VibrationEffect? = null

        for (ev in events) {
            val (priority, effect) = when (ev) {
                HapticEvent.BOSS_EXPLODE -> 6 to bossEffect
                HapticEvent.EMP_NOVA -> 5 to empEffect
                HapticEvent.PLAYER_HIT -> 4 to hitEffect
                HapticEvent.POWERUP -> 3 to powerupEffect
                HapticEvent.DASH -> 2 to dashEffect
                HapticEvent.ENEMY_KILL -> {
                    if (now - lastKillHapticMs >= 45L) {
                        lastKillHapticMs = now
                        1 to killEffect
                    } else {
                        -1 to null
                    }
                }
                HapticEvent.LIGHT_FIRE -> {
                    if (now - lastFireHapticMs >= 110L) {
                        lastFireHapticMs = now
                        0 to fireEffect
                    } else {
                        -1 to null
                    }
                }
            }
            if (effect != null && priority > chosenPriority) {
                chosenPriority = priority
                chosenEffect = effect
            }
        }

        val effectToPlay = chosenEffect ?: return
        if (!inFlight.compareAndSet(false, true)) {
            return
        }
        runCatching {
            executor.execute {
                try {
                    if (!released.get() && enabled) {
                        vib.vibrate(effectToPlay)
                    }
                } catch (_: Throwable) {
                } finally {
                    inFlight.set(false)
                }
            }
        }.onFailure {
            inFlight.set(false)
        }
    }

    fun release() {
        if (released.compareAndSet(false, true)) {
            runCatching { executor.shutdownNow() }
        }
    }

    private fun buildSingleEffect(
        vib: Vibrator,
        primitiveId: Int,
        scale: Float,
        fallbackMs: Long,
        fallbackAmp: Int
    ): VibrationEffect {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            runCatching { vib.areAllPrimitivesSupported(primitiveId) }.getOrDefault(false)
        ) {
            VibrationEffect.startComposition()
                .addPrimitive(primitiveId, scale)
                .compose()
        } else {
            VibrationEffect.createOneShot(fallbackMs, fallbackAmp)
        }
    }
}

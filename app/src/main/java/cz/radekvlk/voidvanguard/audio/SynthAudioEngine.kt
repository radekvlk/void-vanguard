package cz.radekvlk.voidvanguard.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import cz.radekvlk.voidvanguard.engine.SoundEvent
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Remastered analog-hardware-inspired procedural synthesizer (SN76477-style Space Invaders SFX,
 * phone-speaker-friendly harmonic bass, seamless looping UFO warble, soft-clip saturation & echo)
 * loaded into SoundPool.
 */
class SynthAudioEngine(context: Context) {

    @Volatile
    var enabled: Boolean = true
        set(value) {
            field = value
            if (!value) stopUfoLoop()
        }

    private val soundPool: SoundPool
    private val soundIds = ConcurrentHashMap<String, Int>()
    private val cacheDir = File(context.cacheDir, "void_sfx_v4").apply { mkdirs() }
    private val pitchRng = Random(1337)
    private var lastFirePlayedMs = 0L
    private var lastBunkerPlayedMs = 0L
    private var lastEnemyFirePlayedMs = 0L
    private var lastEnemyHitPlayedMs = 0L
    private var lastEnemyExplodePlayedMs = 0L
    private var lastShieldBlockPlayedMs = 0L

    private val ufoLock = Any()
    private val released = AtomicBoolean(false)
    private val queuedBatches = AtomicInteger(0)
    private val audioExecutor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "VoidAudio").apply { isDaemon = true }
    }

    private var ufoStreamId: Int = 0
    private var ufoWanted: Boolean = false

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(16)
            .setAudioAttributes(attrs)
            .build()

        soundPool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0 && !released.get()) {
                runCatching {
                    audioExecutor.execute {
                        if (released.get()) return@execute
                        synchronized(ufoLock) {
                            if (sampleId == soundIds["ufo_loop"] && ufoWanted && enabled && ufoStreamId == 0) {
                                ufoStreamId = soundPool.play(sampleId, 0.34f, 0.34f, 2, -1, 1f)
                            }
                        }
                    }
                }
            }
        }

        audioExecutor.execute {
            if (!released.get()) {
                runCatching { synthesizeAll() }
            }
        }
    }

    private fun synthesizeAll() {
        loadClip("fire_classic", synthClassicLaser())
        loadClip("fire_plasma", synthSciFiBlaster())
        loadClip("fire_spread", synthSpreadBlaster())
        loadClip("fire_railgun", synthRailgun())
        loadClip("fire_missile", synthMissileWhoosh())
        loadClip("enemy_fire", synthEnemyZap())
        loadClip("enemy_hit", synthRicochetPing())
        loadClip("enemy_explode", synthClassicInvaderKill())
        loadClip("shield_block", synthCrystallinePing(0.11f, 1240f, 1860f, 0.72f))
        loadClip("shield_break", synthShieldShatter())
        loadClip("bunker_hit", synthBunkerCrunch())
        loadClip("shot_clash", synthShotClash())
        loadClip("player_hit", synthClassicPlayerExplosion())
        loadClip("dash", synthPhaseDash())
        loadClip("emp", synthEmpNova())
        loadClip("powerup", synthHarmonicArpeggio(floatArrayOf(523.25f, 659.25f, 783.99f, 1046.50f), 0.06f, 0.78f, echo = true))
        loadClip("star_core", synthHarmonicArpeggio(floatArrayOf(987.77f, 1479.98f), 0.055f, 0.68f, echo = true))
        loadClip("ufo_loop", synthSeamlessUfoLoop())
        loadClip("ufo_explode", synthUfoCrash())
        loadClip("boss_warn", synthBossBrassAlarm())
        loadClip("boss_laser", synthBossLaserBeam())
        loadClip("boss_explode", synthBossDetonation())
        loadClip("wave_clear", synthHarmonicArpeggio(floatArrayOf(440f, 554.37f, 659.25f, 880f, 1108.73f), 0.075f, 0.80f, echo = true))
        loadClip("extra_life", synthExtraLifeFanfare())
        loadClip("new_record", synthNewRecordFanfare())
        loadClip("game_over", synthHarmonicArpeggio(floatArrayOf(392f, 349.23f, 311.13f, 261.63f), 0.14f, 0.76f, echo = true))

        // Iconic 4-note descending 1978 Space Invaders bass march (F2, Eb2, D2, C2) with rich harmonics
        val beatNotes = floatArrayOf(98.0f, 87.31f, 82.41f, 73.42f)
        beatNotes.forEachIndexed { idx, freq ->
            loadClip("beat_$idx", synthClassicMarchBass(0.13f, freq))
        }
    }

    fun playAll(events: List<SoundEvent>) {
        if (released.get()) return
        if (!enabled) {
            stopUfoLoop()
            return
        }
        if (events.isEmpty()) return
        val hasCritical = events.any {
            it == SoundEvent.UFO_LOOP_START ||
                it == SoundEvent.UFO_LOOP_STOP ||
                it == SoundEvent.UFO_HUM ||
                it == SoundEvent.UFO_EXPLODE ||
                it == SoundEvent.PLAYER_HIT ||
                it == SoundEvent.BOSS_EXPLODE ||
                it == SoundEvent.WAVE_CLEAR ||
                it == SoundEvent.GAME_OVER
        }
        if (!hasCritical && queuedBatches.get() >= 6) {
            return
        }
        queuedBatches.incrementAndGet()
        runCatching {
            audioExecutor.execute {
                try {
                    if (!released.get()) {
                        dispatchEventsOnAudioThread(events)
                    }
                } catch (_: Throwable) {
                } finally {
                    queuedBatches.decrementAndGet()
                }
            }
        }.onFailure {
            queuedBatches.decrementAndGet()
        }
    }

    private fun dispatchEventsOnAudioThread(events: List<SoundEvent>) {
        if (!enabled) {
            stopUfoLoopInternal()
            return
        }
        val now = System.currentTimeMillis()
        for (ev in events) {
            when (ev) {
                SoundEvent.FIRE_CLASSIC -> {
                    if (now - lastFirePlayedMs >= 40L) {
                        lastFirePlayedMs = now
                        play("fire_classic", 0.62f, pitchJitter = 0.03f)
                    }
                }
                SoundEvent.FIRE_PLASMA -> {
                    if (now - lastFirePlayedMs >= 55L) {
                        lastFirePlayedMs = now
                        play("fire_plasma", 0.56f, pitchJitter = 0.05f)
                    }
                }
                SoundEvent.FIRE_SPREAD -> {
                    if (now - lastFirePlayedMs >= 55L) {
                        lastFirePlayedMs = now
                        play("fire_spread", 0.58f, pitchJitter = 0.05f)
                    }
                }
                SoundEvent.FIRE_RAILGUN -> play("fire_railgun", 0.78f)
                SoundEvent.FIRE_MISSILE -> play("fire_missile", 0.56f, pitchJitter = 0.05f)
                SoundEvent.ENEMY_FIRE -> {
                    if (now - lastEnemyFirePlayedMs >= 90L) {
                        lastEnemyFirePlayedMs = now
                        play("enemy_fire", 0.24f, pitchJitter = 0.08f)
                    }
                }
                SoundEvent.ENEMY_HIT -> {
                    if (now - lastEnemyHitPlayedMs >= 45L) {
                        lastEnemyHitPlayedMs = now
                        play("enemy_hit", 0.50f, pitchJitter = 0.08f)
                    }
                }
                SoundEvent.ENEMY_EXPLODE -> {
                    if (now - lastEnemyExplodePlayedMs >= 40L) {
                        lastEnemyExplodePlayedMs = now
                        play("enemy_explode", 0.68f, pitchJitter = 0.09f)
                    }
                }
                SoundEvent.SHIELD_BLOCK -> {
                    if (now - lastShieldBlockPlayedMs >= 45L) {
                        lastShieldBlockPlayedMs = now
                        play("shield_block", 0.52f, pitchJitter = 0.06f)
                    }
                }
                SoundEvent.SHIELD_BREAK -> play("shield_break", 0.74f)
                SoundEvent.BUNKER_HIT -> {
                    if (now - lastBunkerPlayedMs >= 45L) {
                        lastBunkerPlayedMs = now
                        play("bunker_hit", 0.34f, pitchJitter = 0.10f)
                    }
                }
                SoundEvent.SHOT_CLASH -> play("shot_clash", 0.54f, pitchJitter = 0.06f)
                SoundEvent.PLAYER_HIT -> play("player_hit", 0.88f)
                SoundEvent.DASH -> play("dash", 0.60f)
                SoundEvent.EMP_NOVA -> play("emp", 0.88f)
                SoundEvent.POWERUP -> play("powerup", 0.70f)
                SoundEvent.STAR_CORE -> play("star_core", 0.46f, pitchJitter = 0.04f)
                SoundEvent.UFO_HUM, SoundEvent.UFO_LOOP_START -> startUfoLoopInternal()
                SoundEvent.UFO_LOOP_STOP -> stopUfoLoopInternal()
                SoundEvent.UFO_EXPLODE -> {
                    stopUfoLoopInternal()
                    play("ufo_explode", 0.82f)
                }
                SoundEvent.EXTRA_LIFE -> play("extra_life", 0.82f)
                SoundEvent.NEW_RECORD -> play("new_record", 0.84f)
                SoundEvent.BOSS_WARNING -> play("boss_warn", 0.74f)
                SoundEvent.BOSS_LASER -> play("boss_laser", 0.80f)
                SoundEvent.BOSS_EXPLODE -> play("boss_explode", 0.94f)
                SoundEvent.WAVE_CLEAR -> play("wave_clear", 0.74f)
                SoundEvent.GAME_OVER -> {
                    stopUfoLoopInternal()
                    play("game_over", 0.72f)
                }
                is SoundEvent.BEAT_PULSE -> play("beat_${ev.step % 4}", 0.56f)
            }
        }
    }

    fun startUfoLoop() {
        if (released.get()) return
        runCatching {
            audioExecutor.execute {
                if (!released.get()) startUfoLoopInternal()
            }
        }
    }

    fun stopUfoLoop() {
        if (released.get()) return
        runCatching {
            audioExecutor.execute {
                if (!released.get()) stopUfoLoopInternal()
            }
        }
    }

    private fun startUfoLoopInternal() {
        synchronized(ufoLock) {
            ufoWanted = true
            if (!enabled || ufoStreamId != 0) return
            val id = soundIds["ufo_loop"] ?: return
            ufoStreamId = soundPool.play(id, 0.34f, 0.34f, 2, -1, 1f)
        }
    }

    private fun stopUfoLoopInternal() {
        synchronized(ufoLock) {
            ufoWanted = false
            val sid = ufoStreamId
            if (sid != 0) {
                soundPool.stop(sid)
                ufoStreamId = 0
            }
        }
    }

    fun playNewRecordFanfare() {
        if (!enabled || released.get()) return
        runCatching {
            audioExecutor.execute {
                if (!released.get() && enabled) play("new_record", 0.84f)
            }
        }
    }

    private fun play(key: String, volume: Float, pitchJitter: Float = 0f) {
        val id = soundIds[key] ?: return
        val rate = if (pitchJitter > 0f) {
            (1f + (pitchRng.nextFloat() * 2f - 1f) * pitchJitter).coerceIn(0.84f, 1.20f)
        } else {
            1f
        }
        soundPool.play(id, volume, volume, 1, 0, rate)
    }

    fun release() {
        if (released.compareAndSet(false, true)) {
            runCatching { stopUfoLoopInternal() }
            runCatching { audioExecutor.shutdownNow() }
            runCatching { soundPool.release() }
        }
    }

    private fun loadClip(name: String, samples: ShortArray) {
        val file = File(cacheDir, "$name.wav")
        writeWav(file, samples)
        val id = soundPool.load(file.absolutePath, 1)
        soundIds[name] = id
    }

    private fun envelope(i: Int, total: Int, attackSamples: Int = 96): Double {
        val att = if (i < attackSamples) i.toDouble() / attackSamples else 1.0
        val relStart = (total * 0.85).toInt()
        val rel = if (i > relStart && total > relStart) {
            (total - i).toDouble() / (total - relStart)
        } else {
            1.0
        }
        return att * rel
    }

    private fun normalizeAndFinalize(
        buf: DoubleArray,
        targetPeak: Double = 0.86,
        drive: Double = 1.35
    ): ShortArray {
        val out = ShortArray(buf.size)
        val shaped = DoubleArray(buf.size)
        var maxAbs = 1e-6
        val norm = tanh(drive)
        for (i in buf.indices) {
            val s = tanh(buf[i] * drive) / norm
            shaped[i] = s
            val a = abs(s)
            if (a > maxAbs) maxAbs = a
        }
        val gain = (targetPeak / maxAbs).coerceAtMost(2.8)
        for (i in shaped.indices) {
            out[i] = (shaped[i] * gain * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun addEcho(buf: DoubleArray, delaySec: Float, decay: Double): DoubleArray {
        val delaySamples = (SAMPLE_RATE * delaySec).toInt().coerceAtLeast(1)
        val out = buf.copyOf()
        for (i in delaySamples until out.size) {
            out[i] += out[i - delaySamples] * decay
        }
        return out
    }

    private fun synthClassicMarchBass(durationSec: Float, freq: Float): ShortArray {
        val count = (SAMPLE_RATE * durationSec).toInt().coerceAtLeast(1)
        val buf = DoubleArray(count)
        var p = 0.0
        var lp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val pitchEnv = freq * (1.0 + 0.22 * exp(-22.0 * t))
            p += 2.0 * PI * pitchEnv / SAMPLE_RATE
            // Warm analog square-saw hybrid with 2nd, 3rd, and 4th harmonics so phone speakers hear the beat clearly
            val osc = sin(p) * 0.56 +
                sin(2.0 * p) * 0.36 +
                sin(3.0 * p) * 0.22 +
                sin(4.0 * p) * 0.12
            val cutoff = 0.14 + 0.48 * exp(-9.5 * t)
            lp += cutoff * (osc - lp)
            buf[i] = lp * envelope(i, count, 64) * exp(-4.2 * t)
        }
        return normalizeAndFinalize(buf, targetPeak = 0.88, drive = 1.45)
    }

    private fun synthClassicLaser(): ShortArray {
        val count = (SAMPLE_RATE * 0.12f).toInt()
        val buf = DoubleArray(count)
        val rng = Random(1978)
        var p = 0.0
        var lp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = 1750.0 * exp(-t * ln(1750.0 / 260.0))
            p += 2.0 * PI * freq / SAMPLE_RATE
            // Soft square + harmonic shimmer inspired by SN76477 laser
            val sq = tanh(sin(p) * 2.4) * 0.72 + sin(2.0 * p) * 0.24
            val white = rng.nextDouble() * 2.0 - 1.0
            lp += 0.55 * (white - lp)
            val transient = lp * exp(-34.0 * t) * 0.35
            buf[i] = (sq * exp(-4.8 * t) + transient) * envelope(i, count, 44)
        }
        return normalizeAndFinalize(buf, targetPeak = 0.84, drive = 1.35)
    }

    private fun synthClassicInvaderKill(): ShortArray {
        val count = (SAMPLE_RATE * 0.19f).toInt()
        val buf = DoubleArray(count)
        val rng = Random(78)
        var p = 0.0
        var modP = 0.0
        var lp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = 1180.0 * exp(-t * ln(1180.0 / 165.0))
            p += 2.0 * PI * freq / SAMPLE_RATE
            modP += 2.0 * PI * (freq * 1.45) / SAMPLE_RATE
            val squelch = tanh(sin(p + 1.1 * sin(modP)) * 2.0) * 0.62
            val white = rng.nextDouble() * 2.0 - 1.0
            val cut = (0.48 * (1.0 - t * 0.65)).coerceAtLeast(0.06)
            lp += cut * (white - lp)
            val crunch = lp * exp(-5.2 * t) * 0.55
            buf[i] = (squelch * exp(-5.6 * t) + crunch) * envelope(i, count, 48)
        }
        return normalizeAndFinalize(buf, targetPeak = 0.88, drive = 1.4)
    }

    private fun synthSeamlessUfoLoop(): ShortArray {
        // Exact integer carrier & LFO cycles in 0.48s @ 44100 Hz (21168 samples):
        // 4 LFO cycles (8.333 Hz), 288 carrier cycles (600 Hz mean) -> zero-click seamless loop!
        val count = (SAMPLE_RATE * 48) / 100
        val buf = DoubleArray(count)
        var carrierPhase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val lfo = sin(2.0 * PI * 4.0 * t)
            val freq = 600.0 + 145.0 * lfo
            carrierPhase += 2.0 * PI * freq / SAMPLE_RATE
            val voice = sin(carrierPhase) * 0.68 +
                sin(2.0 * carrierPhase) * 0.22 +
                sin(3.0 * carrierPhase) * 0.10
            buf[i] = voice
        }
        return normalizeAndFinalize(buf, targetPeak = 0.78, drive = 1.25)
    }

    private fun synthUfoCrash(): ShortArray {
        val count = (SAMPLE_RATE * 0.64f).toInt()
        val buf = DoubleArray(count)
        val rng = Random(300)
        var p = 0.0
        var lfo = 0.0
        var lp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            lfo += 2.0 * PI * (12.0 - 6.0 * t) / SAMPLE_RATE
            val baseFreq = 900.0 * exp(-t * ln(900.0 / 120.0))
            val freq = baseFreq + 110.0 * sin(lfo) * (1.0 - t * 0.7)
            p += 2.0 * PI * freq / SAMPLE_RATE
            val white = rng.nextDouble() * 2.0 - 1.0
            lp += (0.34 * (1.0 - t * 0.7)).coerceAtLeast(0.04) * (white - lp)
            val tone = tanh(sin(p) * 1.9) * exp(-2.5 * t) * 0.65
            val debris = lp * exp(-2.8 * t) * 0.55
            buf[i] = (tone + debris) * envelope(i, count, 80)
        }
        return normalizeAndFinalize(addEcho(buf, 0.075f, 0.25), targetPeak = 0.90, drive = 1.4)
    }

    private fun synthClassicPlayerExplosion(): ShortArray {
        val count = (SAMPLE_RATE * 0.60f).toInt()
        val buf = DoubleArray(count)
        val rng = Random(1979)
        var subPhase = 0.0
        var lp = 0.0
        var midLp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val subFreq = 135.0 * exp(-3.8 * t) + 32.0
            subPhase += 2.0 * PI * subFreq / SAMPLE_RATE
            val sub = sin(subPhase) * exp(-3.4 * t) * 0.58

            val white = rng.nextDouble() * 2.0 - 1.0
            val cut = (0.32 * (1.0 - t * 0.80)).coerceAtLeast(0.03)
            lp += cut * (white - lp)
            midLp += 0.16 * (white - midLp)
            val sputter = 0.75 + 0.25 * sin(t * 70.0)
            val roar = (lp * 0.75 + midLp * 0.35) * exp(-2.6 * t) * sputter
            buf[i] = (sub + roar) * envelope(i, count, 64)
        }
        return normalizeAndFinalize(addEcho(buf, 0.07f, 0.22), targetPeak = 0.92, drive = 1.55)
    }

    private fun synthEnemyZap(): ShortArray {
        val count = (SAMPLE_RATE * 0.055f).toInt()
        val buf = DoubleArray(count)
        var p = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val f = 920.0 * exp(-t * ln(920.0 / 340.0))
            p += 2.0 * PI * f / SAMPLE_RATE
            buf[i] = tanh(sin(p) * 1.8) * envelope(i, count, 32) * exp(-8.5 * t)
        }
        return normalizeAndFinalize(buf, targetPeak = 0.72, drive = 1.25)
    }

    private fun synthShotClash(): ShortArray {
        val count = (SAMPLE_RATE * 0.065f).toInt()
        val buf = DoubleArray(count)
        val rng = Random(17)
        var p1 = 0.0
        var p2 = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val f = 1950.0 * exp(-t * ln(1950.0 / 620.0))
            p1 += 2.0 * PI * f / SAMPLE_RATE
            p2 += 2.0 * PI * (f * 1.62) / SAMPLE_RATE
            val spark = (rng.nextDouble() * 2.0 - 1.0) * exp(-28.0 * t) * 0.45
            buf[i] = ((sin(p1) * 0.6 + sin(p2) * 0.4) * exp(-12.0 * t) + spark) * envelope(i, count, 32)
        }
        return normalizeAndFinalize(buf, targetPeak = 0.80, drive = 1.3)
    }

    private fun synthBunkerCrunch(): ShortArray {
        val count = (SAMPLE_RATE * 0.045f).toInt()
        val buf = DoubleArray(count)
        val rng = Random(51)
        var lp = 0.0
        var p = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            p += 2.0 * PI * (240.0 - 130.0 * t) / SAMPLE_RATE
            val white = rng.nextDouble() * 2.0 - 1.0
            lp += 0.30 * (white - lp)
            buf[i] = (lp * 0.65 + sin(p) * 0.45) * exp(-16.0 * t) * envelope(i, count, 28)
        }
        return normalizeAndFinalize(buf, targetPeak = 0.76, drive = 1.3)
    }

    private fun synthExtraLifeFanfare(): ShortArray {
        val notes = floatArrayOf(523.25f, 659.25f, 783.99f, 1046.50f, 1318.51f, 1567.98f)
        return synthHarmonicArpeggio(notes, 0.072f, 0.86f, echo = true)
    }

    private fun synthNewRecordFanfare(): ShortArray {
        val notes = floatArrayOf(523.25f, 659.25f, 783.99f, 987.77f, 1046.50f, 783.99f, 1046.50f)
        return synthHarmonicArpeggio(notes, 0.088f, 0.88f, echo = true)
    }

    private fun synthSciFiBlaster(): ShortArray {
        val count = (SAMPLE_RATE * 0.105f).toInt()
        val buf = DoubleArray(count)
        var whipPhase = 0.0
        var modPhase = 0.0
        var kickPhase = 0.0
        var lp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = 2350.0 * exp(-t * ln(2350.0 / 290.0))
            whipPhase += 2.0 * PI * freq / SAMPLE_RATE
            modPhase += 2.0 * PI * (freq * 2.4) / SAMPLE_RATE
            val fmMod = exp(-36.0 * t) * 2.1 * sin(modPhase)
            val richOsc = sin(whipPhase + fmMod) * 0.62 +
                sin(2.0 * whipPhase) * 0.28 +
                sin(3.0 * whipPhase) * 0.14
            val cut = (0.85 * exp(-3.5 * t) + 0.18).coerceIn(0.15, 0.95)
            lp += cut * (richOsc - lp)

            val kickFreq = 190.0 * exp(-18.0 * t) + 72.0
            kickPhase += 2.0 * PI * kickFreq / SAMPLE_RATE
            val kick = sin(kickPhase) * exp(-28.0 * t) * 0.52

            buf[i] = (lp * exp(-5.2 * t) * 0.78 + kick) * envelope(i, count, 64)
        }
        return normalizeAndFinalize(buf, targetPeak = 0.82, drive = 1.35)
    }

    private fun synthSpreadBlaster(): ShortArray {
        val count = (SAMPLE_RATE * 0.115f).toInt()
        val buf = DoubleArray(count)
        val rng = Random(31)
        var p1 = 0.0
        var p2 = 0.0
        var lp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val f = 1900.0 * exp(-t * ln(1900.0 / 210.0))
            p1 += 2.0 * PI * f / SAMPLE_RATE
            p2 += 2.0 * PI * (f * 1.498) / SAMPLE_RATE
            val white = rng.nextDouble() * 2.0 - 1.0
            lp += 0.45 * (white - lp)
            val osc = sin(p1) * 0.55 + sin(p2) * 0.32 + sin(2.0 * p1) * 0.22
            val snap = lp * exp(-38.0 * t) * 0.45
            buf[i] = (osc * exp(-5.0 * t) + snap) * envelope(i, count, 64)
        }
        return normalizeAndFinalize(buf, targetPeak = 0.82, drive = 1.35)
    }

    private fun synthRicochetPing(): ShortArray {
        val count = (SAMPLE_RATE * 0.075f).toInt()
        val buf = DoubleArray(count)
        var p1 = 0.0
        var p2 = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val f = 1650.0 * exp(-t * ln(1650.0 / 580.0))
            p1 += 2.0 * PI * f / SAMPLE_RATE
            p2 += 2.0 * PI * (f * 2.02) / SAMPLE_RATE
            buf[i] = (sin(p1) * 0.68 + sin(p2) * 0.32) * envelope(i, count, 48) * exp(-10.0 * t)
        }
        return normalizeAndFinalize(buf, targetPeak = 0.72, drive = 1.25)
    }

    private fun synthRailgun(): ShortArray {
        val count = (SAMPLE_RATE * 0.24f).toInt()
        val buf = DoubleArray(count)
        val rng = Random(7)
        var subPhase = 0.0
        var chimePhaseA = 0.0
        var chimePhaseB = 0.0
        var lpNoise = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val subFreq = 160.0 * exp(-6.0 * t) + 38.0
            subPhase += 2.0 * PI * subFreq / SAMPLE_RATE
            chimePhaseA += 2.0 * PI * (1380.0 - 420.0 * t) / SAMPLE_RATE
            chimePhaseB += 2.0 * PI * (2070.0 - 630.0 * t) / SAMPLE_RATE
            val white = rng.nextDouble() * 2.0 - 1.0
            lpNoise += (0.35 * (1.0 - t) + 0.04) * (white - lpNoise)
            val sub = sin(subPhase) * exp(-4.5 * t) * 0.6
            val chime = (sin(chimePhaseA) + 0.6 * sin(chimePhaseB)) * exp(-7.5 * t) * 0.35
            val sizzle = lpNoise * exp(-9.0 * t) * 0.45
            buf[i] = (sub + chime + sizzle) * envelope(i, count, 88)
        }
        return normalizeAndFinalize(addEcho(buf, 0.045f, 0.22), targetPeak = 0.88, drive = 1.4)
    }

    private fun synthMissileWhoosh(): ShortArray {
        val count = (SAMPLE_RATE * 0.16f).toInt()
        val buf = DoubleArray(count)
        val rng = Random(23)
        var lp = 0.0
        var prevLp = 0.0
        var tone = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val white = rng.nextDouble() * 2.0 - 1.0
            lp += (0.08 + 0.22 * t) * (white - lp)
            val bp = lp - prevLp * 0.65
            prevLp = lp
            tone += 2.0 * PI * (380.0 + 460.0 * t) / SAMPLE_RATE
            buf[i] = (bp * 0.65 + sin(tone) * 0.35) * envelope(i, count, 180) * exp(-3.5 * t)
        }
        return normalizeAndFinalize(buf, targetPeak = 0.76, drive = 1.3)
    }

    private fun synthCrystallinePing(durationSec: Float, f1: Float, f2: Float, peak: Float): ShortArray {
        val count = (SAMPLE_RATE * durationSec).toInt()
        val buf = DoubleArray(count)
        var p1 = 0.0
        var p2 = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            p1 += 2.0 * PI * f1 / SAMPLE_RATE
            p2 += 2.0 * PI * f2 / SAMPLE_RATE
            buf[i] = (sin(p1) * 0.65 + sin(p2) * 0.35) * envelope(i, count, 70) * exp(-6.8 * t)
        }
        return normalizeAndFinalize(addEcho(buf, 0.03f, 0.25), targetPeak = peak.toDouble(), drive = 1.25)
    }

    private fun synthShieldShatter(): ShortArray {
        val count = (SAMPLE_RATE * 0.32f).toInt()
        val buf = DoubleArray(count)
        val freqs = doubleArrayOf(1480.0, 1174.66, 880.0, 587.33)
        val phases = DoubleArray(freqs.size)
        val rng = Random(91)
        var lp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            var chord = 0.0
            for (k in freqs.indices) {
                val f = freqs[k] * (1.0 - 0.35 * t)
                phases[k] += 2.0 * PI * f / SAMPLE_RATE
                chord += sin(phases[k]) * 0.25
            }
            val white = rng.nextDouble() * 2.0 - 1.0
            lp += (0.28 * (1.0 - t) + 0.03) * (white - lp)
            buf[i] = (chord * exp(-4.0 * t) + lp * exp(-6.0 * t) * 0.5) * envelope(i, count, 90)
        }
        return normalizeAndFinalize(addEcho(buf, 0.055f, 0.28), targetPeak = 0.84, drive = 1.35)
    }

    private fun synthPhaseDash(): ShortArray {
        val count = (SAMPLE_RATE * 0.16f).toInt()
        val buf = DoubleArray(count)
        val rng = Random(12)
        var lp = 0.0
        var prevLp = 0.0
        var p1 = 0.0
        var p2 = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val f = 320.0 + 960.0 * t * t
            p1 += 2.0 * PI * f / SAMPLE_RATE
            p2 += 2.0 * PI * (f * 1.498) / SAMPLE_RATE
            val white = rng.nextDouble() * 2.0 - 1.0
            lp += (0.14 + 0.24 * t) * (white - lp)
            val airy = (lp - prevLp * 0.75) * 0.55
            prevLp = lp
            buf[i] = (sin(p1) * 0.45 + sin(p2) * 0.30 + airy) * envelope(i, count, 110) * exp(-4.5 * t)
        }
        return normalizeAndFinalize(buf, targetPeak = 0.78, drive = 1.3)
    }

    private fun synthEmpNova(): ShortArray {
        val count = (SAMPLE_RATE * 0.56f).toInt()
        val buf = DoubleArray(count)
        var subPhase = 0.0
        val chordFreqs = doubleArrayOf(220.0, 329.63, 440.0, 554.37, 659.25)
        val cPhases = DoubleArray(chordFreqs.size)
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val subFreq = 220.0 * exp(-4.0 * t) + 40.0
            subPhase += 2.0 * PI * subFreq / SAMPLE_RATE
            val sub = sin(subPhase) * exp(-3.4 * t) * 0.6
            var pad = 0.0
            for (k in chordFreqs.indices) {
                cPhases[k] += 2.0 * PI * chordFreqs[k] / SAMPLE_RATE
                pad += sin(cPhases[k]) * 0.16
            }
            val padEnv = sin(minOf(1.0, t * 4.5) * PI * 0.5) * exp(-3.0 * t)
            buf[i] = (sub + pad * padEnv) * envelope(i, count, 140)
        }
        return normalizeAndFinalize(addEcho(buf, 0.08f, 0.30), targetPeak = 0.90, drive = 1.4)
    }

    private fun synthHarmonicArpeggio(
        freqs: FloatArray,
        noteSec: Float,
        peak: Float,
        echo: Boolean
    ): ShortArray {
        val noteSamples = (SAMPLE_RATE * noteSec).toInt().coerceAtLeast(1)
        val tailSamples = if (echo) (SAMPLE_RATE * 0.14f).toInt() else 0
        val buf = DoubleArray(noteSamples * freqs.size + tailSamples)
        for ((idx, f) in freqs.withIndex()) {
            var p1 = 0.0
            var p2 = 0.0
            val offset = idx * noteSamples
            val span = (noteSamples * 1.45).toInt().coerceAtMost(buf.size - offset)
            for (i in 0 until span) {
                val t = i.toDouble() / span
                p1 += 2.0 * PI * f / SAMPLE_RATE
                p2 += 2.0 * PI * (f * 2.0) / SAMPLE_RATE
                val chime = sin(p1) * 0.72 + sin(p2) * 0.28 * exp(-5.0 * t)
                buf[offset + i] += chime * envelope(i, span, 80) * exp(-3.2 * t)
            }
        }
        val processed = if (echo) addEcho(buf, 0.075f, 0.26) else buf
        return normalizeAndFinalize(processed, targetPeak = peak.toDouble(), drive = 1.28)
    }

    private fun synthBossBrassAlarm(): ShortArray {
        val count = (SAMPLE_RATE * 0.42f).toInt()
        val buf = DoubleArray(count)
        var p1 = 0.0
        var p2 = 0.0
        var lp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val pulseEnv = if (((t * 2.0) % 1.0) < 0.72) 1.0 else 0.15
            val f = if (t < 0.5) 146.83 else 130.81
            p1 += 2.0 * PI * f / SAMPLE_RATE
            p2 += 2.0 * PI * (f * 1.006) / SAMPLE_RATE
            val raw = (sin(p1) + 0.5 * sin(2.0 * p1) + sin(p2) + 0.5 * sin(2.0 * p2)) * 0.35
            lp += 0.24 * (raw - lp)
            buf[i] = lp * pulseEnv * envelope(i, count, 150) * exp(-1.6 * t)
        }
        return normalizeAndFinalize(addEcho(buf, 0.07f, 0.24), targetPeak = 0.84, drive = 1.38)
    }

    private fun synthBossLaserBeam(): ShortArray {
        val count = (SAMPLE_RATE * 0.48f).toInt()
        val buf = DoubleArray(count)
        val rng = Random(55)
        var p1 = 0.0
        var p2 = 0.0
        var lp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = 110.0 + 80.0 * sin(t * 20.0)
            p1 += 2.0 * PI * freq / SAMPLE_RATE
            p2 += 2.0 * PI * (freq * 2.01) / SAMPLE_RATE
            val white = rng.nextDouble() * 2.0 - 1.0
            lp += 0.26 * (white - lp)
            val env = sin(PI * t) * 0.9 + 0.1
            buf[i] = (sin(p1) * 0.45 + sin(p2) * 0.25 + lp * 0.5) * env * envelope(i, count, 150)
        }
        return normalizeAndFinalize(buf, targetPeak = 0.86, drive = 1.4)
    }

    private fun synthBossDetonation(): ShortArray {
        val count = (SAMPLE_RATE * 0.72f).toInt()
        val buf = DoubleArray(count)
        val rng = Random(77)
        var subPhase = 0.0
        var lp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val subFreq = 125.0 * exp(-3.5 * t) + 26.0
            subPhase += 2.0 * PI * subFreq / SAMPLE_RATE
            val sub = sin(subPhase) * exp(-2.4 * t) * 0.7
            val white = rng.nextDouble() * 2.0 - 1.0
            val cut = (0.28 * (1.0 - t * 0.85)).coerceAtLeast(0.02)
            lp += cut * (white - lp)
            val reboom = if (t > 0.18 && t < 0.45) 1.35 else 1.0
            buf[i] = (sub + lp * exp(-2.1 * t) * 0.7 * reboom) * envelope(i, count, 120)
        }
        return normalizeAndFinalize(addEcho(buf, 0.09f, 0.28), targetPeak = 0.94, drive = 1.48)
    }

    private fun writeWav(file: File, pcm: ShortArray) {
        val dataSize = pcm.size * 2
        val totalSize = 36 + dataSize
        val header = ByteArray(44)
        header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte(); header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
        writeIntLE(header, 4, totalSize)
        header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte(); header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
        header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte(); header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
        writeIntLE(header, 16, 16)
        writeShortLE(header, 20, 1)
        writeShortLE(header, 22, 1)
        writeIntLE(header, 24, SAMPLE_RATE)
        writeIntLE(header, 28, SAMPLE_RATE * 2)
        writeShortLE(header, 32, 2)
        writeShortLE(header, 34, 16)
        header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte(); header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
        writeIntLE(header, 40, dataSize)

        FileOutputStream(file).use { fos ->
            fos.write(header)
            val bytes = ByteArray(dataSize)
            for (i in pcm.indices) {
                val s = pcm[i].toInt()
                bytes[i * 2] = (s and 0xFF).toByte()
                bytes[i * 2 + 1] = ((s ushr 8) and 0xFF).toByte()
            }
            fos.write(bytes)
        }
    }

    private fun writeIntLE(buf: ByteArray, offset: Int, v: Int) {
        buf[offset] = (v and 0xFF).toByte()
        buf[offset + 1] = ((v ushr 8) and 0xFF).toByte()
        buf[offset + 2] = ((v ushr 16) and 0xFF).toByte()
        buf[offset + 3] = ((v ushr 24) and 0xFF).toByte()
    }

    private fun writeShortLE(buf: ByteArray, offset: Int, v: Int) {
        buf[offset] = (v and 0xFF).toByte()
        buf[offset + 1] = ((v ushr 8) and 0xFF).toByte()
    }

    companion object {
        private const val SAMPLE_RATE = 44100
    }
}

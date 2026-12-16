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
import kotlin.random.Random

/**
 * Loads procedural realistic & neo-retro DSP audio clips synthesized by [AudioSynthesizer]
 * into SoundPool and dispatches non-blocking playback from a single background thread.
 */
class SynthAudioEngine(context: Context) {

    @Volatile
    var enabled: Boolean = true
        set(value) {
            field = value
            if (!value) stopUfoLoop()
        }

    @Volatile
    var musicActive: Boolean = false

    private val soundPool: SoundPool
    private val soundIds = ConcurrentHashMap<String, Int>()
    private val legacyCacheDirs = listOf(
        File(context.cacheDir, "void_sfx_v4"),
        File(context.cacheDir, "void_sfx_v5"),
        File(context.cacheDir, "void_sfx_v6")
    )
    private val cacheDir = File(context.cacheDir, "void_sfx_v7").apply { mkdirs() }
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
        runCatching {
            for (dir in legacyCacheDirs) {
                if (dir.exists()) dir.deleteRecursively()
            }
        }
        loadClip("fire_classic", AudioSynthesizer.synthClassicLaser())
        loadClip("fire_plasma", AudioSynthesizer.synthSciFiBlaster())
        loadClip("fire_spread", AudioSynthesizer.synthSpreadBlaster())
        loadClip("fire_railgun", AudioSynthesizer.synthRailgun())
        loadClip("fire_missile", AudioSynthesizer.synthMissileWhoosh())
        loadClip("enemy_fire", AudioSynthesizer.synthEnemyZap())
        loadClip("enemy_hit", AudioSynthesizer.synthRicochetPing())
        loadClip("enemy_explode", AudioSynthesizer.synthClassicInvaderKill())
        loadClip("shield_block", AudioSynthesizer.synthCrystallinePing(0.11f, 1240f, 1860f, 0.72f))
        loadClip("shield_break", AudioSynthesizer.synthShieldShatter())
        loadClip("bunker_hit", AudioSynthesizer.synthBunkerCrunch())
        loadClip("shot_clash", AudioSynthesizer.synthShotClash())
        loadClip("player_hit", AudioSynthesizer.synthClassicPlayerExplosion())
        loadClip("dash", AudioSynthesizer.synthPhaseDash())
        loadClip("emp", AudioSynthesizer.synthEmpNova())
        loadClip(
            "powerup",
            AudioSynthesizer.synthHarmonicArpeggio(floatArrayOf(523.25f, 659.25f, 783.99f, 1046.50f), 0.06f, 0.78f, echo = true)
        )
        loadClip(
            "star_core",
            AudioSynthesizer.synthHarmonicArpeggio(floatArrayOf(987.77f, 1479.98f), 0.055f, 0.68f, echo = true)
        )
        loadClip("ufo_loop", AudioSynthesizer.synthSeamlessUfoLoop())
        loadClip("ufo_explode", AudioSynthesizer.synthUfoCrash())
        loadClip("boss_warn", AudioSynthesizer.synthBossBrassAlarm())
        loadClip("boss_laser", AudioSynthesizer.synthBossLaserBeam())
        loadClip("boss_explode", AudioSynthesizer.synthBossDetonation())
        loadClip(
            "wave_clear",
            AudioSynthesizer.synthHarmonicArpeggio(floatArrayOf(440f, 554.37f, 659.25f, 880f, 1108.73f), 0.075f, 0.80f, echo = true)
        )
        loadClip("extra_life", AudioSynthesizer.synthExtraLifeFanfare())
        loadClip("new_record", AudioSynthesizer.synthNewRecordFanfare())
        loadClip(
            "game_over",
            AudioSynthesizer.synthHarmonicArpeggio(floatArrayOf(392f, 349.23f, 311.13f, 261.63f), 0.14f, 0.76f, echo = true)
        )

        // Original 4-note D-minor cyber pulse march (D2, F2, A2, E2) with rich harmonics
        val beatNotes = floatArrayOf(73.42f, 87.31f, 110.0f, 82.41f)
        beatNotes.forEachIndexed { idx, freq ->
            loadClip("beat_$idx", AudioSynthesizer.synthClassicMarchBass(0.13f, freq))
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
                        play("fire_classic", 0.66f, pitchJitter = 0.04f)
                    }
                }
                SoundEvent.FIRE_PLASMA -> {
                    if (now - lastFirePlayedMs >= 55L) {
                        lastFirePlayedMs = now
                        play("fire_plasma", 0.62f, pitchJitter = 0.05f)
                    }
                }
                SoundEvent.FIRE_SPREAD -> {
                    if (now - lastFirePlayedMs >= 55L) {
                        lastFirePlayedMs = now
                        play("fire_spread", 0.64f, pitchJitter = 0.05f)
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
                        play("enemy_explode", 0.74f, pitchJitter = 0.11f)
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
                SoundEvent.BOSS_EXPLODE -> play("boss_explode", 0.95f)
                SoundEvent.WAVE_CLEAR -> play("wave_clear", 0.74f)
                SoundEvent.GAME_OVER -> {
                    stopUfoLoopInternal()
                    play("game_over", 0.72f)
                }
                is SoundEvent.BEAT_PULSE -> {
                    val beatVol = if (musicActive) 0.26f else 0.54f
                    play("beat_${ev.step % 4}", beatVol)
                }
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

    private fun writeWav(file: File, pcm: ShortArray) {
        val sampleRate = AudioSynthesizer.SAMPLE_RATE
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
        writeIntLE(header, 24, sampleRate)
        writeIntLE(header, 28, sampleRate * 2)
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
}

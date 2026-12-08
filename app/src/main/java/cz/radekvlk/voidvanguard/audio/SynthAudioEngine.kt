package cz.radekvlk.voidvanguard.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import cz.radekvlk.voidvanguard.engine.SoundEvent
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * 100% offline procedural synthesizer generating retro-modern synth effects into SoundPool.
 */
class SynthAudioEngine(context: Context) {

    @Volatile
    var enabled: Boolean = true

    private val soundPool: SoundPool
    private val soundIds = HashMap<String, Int>()
    private val cacheDir = File(context.cacheDir, "void_sfx").apply { mkdirs() }
    private var lastFirePlayedMs = 0L

    init {
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        soundPool = SoundPool.Builder()
            .setMaxStreams(10)
            .setAudioAttributes(attrs)
            .build()

        synthesizeAll()
    }

    private fun synthesizeAll() {
        loadClip("fire_plasma", synthSweep(0.085f, 920f, 340f, 0.24f, wave = Wave.SQUARE))
        loadClip("fire_spread", synthSweep(0.095f, 680f, 220f, 0.24f, wave = Wave.SAW))
        loadClip("fire_railgun", synthRailgun())
        loadClip("fire_missile", synthSweep(0.14f, 420f, 880f, 0.22f, wave = Wave.TRI))
        loadClip("enemy_hit", synthSweep(0.06f, 440f, 210f, 0.20f, wave = Wave.SQUARE))
        loadClip("enemy_explode", synthNoiseBurst(0.18f, 0.34f, lowPass = 0.25f))
        loadClip("shield_block", synthSweep(0.07f, 1280f, 960f, 0.22f, wave = Wave.SINE))
        loadClip("shield_break", synthSweep(0.16f, 1100f, 240f, 0.30f, wave = Wave.SAW))
        loadClip("player_hit", synthNoiseBurst(0.28f, 0.48f, lowPass = 0.14f))
        loadClip("dash", synthSweep(0.12f, 260f, 1340f, 0.26f, wave = Wave.SINE))
        loadClip("emp", synthEmpNova())
        loadClip("powerup", synthArpeggio(floatArrayOf(523.25f, 659.25f, 783.99f, 1046.5f), 0.055f, 0.26f))
        loadClip("star_core", synthArpeggio(floatArrayOf(880f, 1318.5f), 0.045f, 0.22f))
        loadClip("ufo", synthSweep(0.26f, 480f, 760f, 0.18f, wave = Wave.SINE))
        loadClip("boss_warn", synthArpeggio(floatArrayOf(220f, 165f, 220f, 165f), 0.09f, 0.32f))
        loadClip("boss_laser", synthNoiseBurst(0.45f, 0.42f, lowPass = 0.32f))
        loadClip("boss_explode", synthNoiseBurst(0.65f, 0.55f, lowPass = 0.11f))
        loadClip("wave_clear", synthArpeggio(floatArrayOf(440f, 554.37f, 659.25f, 880f), 0.075f, 0.28f))
        loadClip("game_over", synthArpeggio(floatArrayOf(392f, 349.23f, 311.13f, 261.63f), 0.13f, 0.30f))

        val beatNotes = floatArrayOf(82.41f, 73.42f, 65.41f, 58.27f)
        beatNotes.forEachIndexed { idx, freq ->
            loadClip("beat_$idx", synthSweep(0.085f, freq * 1.1f, freq * 0.72f, 0.24f, wave = Wave.SINE))
        }
    }

    fun playAll(events: List<SoundEvent>) {
        if (!enabled) return
        val now = System.currentTimeMillis()
        for (ev in events) {
            when (ev) {
                SoundEvent.FIRE_PLASMA -> {
                    if (now - lastFirePlayedMs >= 55L) {
                        lastFirePlayedMs = now
                        play("fire_plasma", 0.45f)
                    }
                }
                SoundEvent.FIRE_SPREAD -> {
                    if (now - lastFirePlayedMs >= 55L) {
                        lastFirePlayedMs = now
                        play("fire_spread", 0.5f)
                    }
                }
                SoundEvent.FIRE_RAILGUN -> play("fire_railgun", 0.75f)
                SoundEvent.FIRE_MISSILE -> play("fire_missile", 0.55f)
                SoundEvent.ENEMY_HIT -> play("enemy_hit", 0.45f)
                SoundEvent.ENEMY_EXPLODE -> play("enemy_explode", 0.65f)
                SoundEvent.SHIELD_BLOCK -> play("shield_block", 0.5f)
                SoundEvent.SHIELD_BREAK -> play("shield_break", 0.65f)
                SoundEvent.PLAYER_HIT -> play("player_hit", 0.85f)
                SoundEvent.DASH -> play("dash", 0.6f)
                SoundEvent.EMP_NOVA -> play("emp", 0.9f)
                SoundEvent.POWERUP -> play("powerup", 0.7f)
                SoundEvent.STAR_CORE -> play("star_core", 0.45f)
                SoundEvent.UFO_HUM -> play("ufo", 0.45f)
                SoundEvent.BOSS_WARNING -> play("boss_warn", 0.8f)
                SoundEvent.BOSS_LASER -> play("boss_laser", 0.85f)
                SoundEvent.BOSS_EXPLODE -> play("boss_explode", 0.95f)
                SoundEvent.WAVE_CLEAR -> play("wave_clear", 0.75f)
                SoundEvent.GAME_OVER -> play("game_over", 0.75f)
                is SoundEvent.BEAT_PULSE -> play("beat_${ev.step % 4}", 0.42f)
            }
        }
    }

    private fun play(key: String, volume: Float) {
        val id = soundIds[key] ?: return
        soundPool.play(id, volume, volume, 1, 0, 1f)
    }

    fun release() {
        soundPool.release()
    }

    private fun loadClip(name: String, samples: ShortArray) {
        val file = File(cacheDir, "$name.wav")
        writeWav(file, samples)
        val id = soundPool.load(file.absolutePath, 1)
        soundIds[name] = id
    }

    private enum class Wave { SINE, SQUARE, SAW, TRI }

    private fun synthSweep(
        durationSec: Float,
        fStart: Float,
        fEnd: Float,
        amp: Float,
        wave: Wave
    ): ShortArray {
        val count = (SAMPLE_RATE * durationSec).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val freq = fStart + (fEnd - fStart) * t
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val raw = when (wave) {
                Wave.SINE -> sin(phase)
                Wave.SQUARE -> if (sin(phase) >= 0.0) 1.0 else -1.0
                Wave.SAW -> ((phase / PI) % 2.0) - 1.0
                Wave.TRI -> 1.0 - 2.0 * kotlin.math.abs(((phase / PI) % 2.0) - 1.0)
            }
            val env = exp(-4.2 * t)
            out[i] = (raw * env * amp * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun synthNoiseBurst(durationSec: Float, amp: Float, lowPass: Float): ShortArray {
        val count = (SAMPLE_RATE * durationSec).toInt().coerceAtLeast(1)
        val out = ShortArray(count)
        val rng = Random(42)
        var filtered = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val white = rng.nextDouble() * 2.0 - 1.0
            filtered += lowPass * (white - filtered)
            val env = exp(-3.5 * t)
            out[i] = (filtered * env * amp * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun synthRailgun(): ShortArray {
        val count = (SAMPLE_RATE * 0.20f).toInt()
        val out = ShortArray(count)
        val rng = Random(7)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val freq = 1650f * (1f - t * 0.72f)
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val crack = (rng.nextDouble() * 2.0 - 1.0) * exp(-16.0 * t)
            val beam = sin(phase) * exp(-4.5 * t)
            val sample = (crack * 0.45 + beam * 0.55) * 0.42
            out[i] = (sample * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun synthEmpNova(): ShortArray {
        val count = (SAMPLE_RATE * 0.48f).toInt()
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val freq = 260f * exp(-2.2f * t) + 45f
            phase += 2.0 * PI * freq / SAMPLE_RATE
            val sub = sin(phase)
            val shimmer = sin(phase * 3.0) * 0.35
            val env = exp(-3.2 * t)
            out[i] = ((sub + shimmer) * env * 0.45 * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun synthArpeggio(freqs: FloatArray, noteSec: Float, amp: Float): ShortArray {
        val noteSamples = (SAMPLE_RATE * noteSec).toInt().coerceAtLeast(1)
        val out = ShortArray(noteSamples * freqs.size)
        for ((idx, f) in freqs.withIndex()) {
            var phase = 0.0
            for (i in 0 until noteSamples) {
                val t = i.toFloat() / noteSamples
                phase += 2.0 * PI * f / SAMPLE_RATE
                val env = exp(-3.0 * t)
                val v = (sin(phase) * env * amp * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
                out[idx * noteSamples + i] = v
            }
        }
        return out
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

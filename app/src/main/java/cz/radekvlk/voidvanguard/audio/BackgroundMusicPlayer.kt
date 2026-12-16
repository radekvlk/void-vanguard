package cz.radekvlk.voidvanguard.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

enum class MusicTrack(val fileName: String, val baseVolume: Float) {
    MENU_AMBIENT("menu_ambient.pcm", 0.42f),
    ACTION_THEME("action_theme.pcm", 0.40f)
}

/**
 * Streams seamlessly looping stereo background music via [AudioTrack] on a dedicated
 * low-priority daemon thread, with disk caching and smooth fade/duck transitions.
 */
class BackgroundMusicPlayer(context: Context) {

    private val legacyCacheDirs = listOf(
        File(context.cacheDir, "void_bgm_v1"),
        File(context.cacheDir, "void_bgm_v2"),
        File(context.cacheDir, "void_bgm_v3")
    )
    private val cacheDir = File(context.cacheDir, "void_bgm_v4").apply { mkdirs() }
    private val lock = Object()
    private val fileLock = Any()
    private val released = AtomicBoolean(false)

    @Volatile
    var enabled: Boolean = true
        set(value) {
            field = value
            wakeLoop()
        }

    @Volatile
    private var appForeground: Boolean = true

    @Volatile
    private var ducked: Boolean = false

    @Volatile
    private var requestedTrack: MusicTrack = MusicTrack.MENU_AMBIENT

    private var activeTrack: MusicTrack? = null
    private var activeSamples: ShortArray? = null
    private var cursor = 0
    private var currentGain = 0f

    private var audioTrack: AudioTrack? = null
    private val workerThread: Thread

    init {
        workerThread = Thread(::runLoop, "VoidMusic").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY + 1
            start()
        }
        Thread({
            runCatching {
                for (dir in legacyCacheDirs) {
                    if (dir.exists()) dir.deleteRecursively()
                }
                if (!released.get()) {
                    loadOrSynthesizeTrack(MusicTrack.ACTION_THEME)
                }
            }
        }, "VoidMusicPrewarm").apply {
            isDaemon = true
            priority = Thread.MIN_PRIORITY
            start()
        }
    }

    fun setTrack(track: MusicTrack) {
        if (requestedTrack != track) {
            requestedTrack = track
            wakeLoop()
        }
    }

    fun setDucked(isDucked: Boolean) {
        if (ducked != isDucked) {
            ducked = isDucked
            wakeLoop()
        }
    }

    fun setAppForeground(foreground: Boolean) {
        if (appForeground != foreground) {
            appForeground = foreground
            wakeLoop()
        }
    }

    fun release() {
        if (released.compareAndSet(false, true)) {
            wakeLoop()
            runCatching { workerThread.join(450L) }
            releaseAudioTrack()
        }
    }

    private fun wakeLoop() {
        synchronized(lock) {
            lock.notifyAll()
        }
    }

    private fun runLoop() {
        val chunkBuffer = ShortArray(CHUNK_SHORTS)
        while (!released.get()) {
            try {
                val shouldPlay = enabled && appForeground
                val targetTrack = requestedTrack
                val switchingTrack = activeTrack != targetTrack

                val desiredGain = when {
                    !shouldPlay -> 0f
                    switchingTrack -> 0f
                    ducked -> 0.15f
                    else -> targetTrack.baseVolume
                }

                // If muted/backgrounded and already faded out, pause AudioTrack and wait cleanly
                if (!shouldPlay && currentGain <= 0.001f) {
                    currentGain = 0f
                    pauseAudioTrack()
                    synchronized(lock) {
                        if (!released.get() && (!enabled || !appForeground)) {
                            lock.wait(500L)
                        }
                    }
                    continue
                }

                // Swap track once faded down or on first load
                if (activeSamples == null || (switchingTrack && currentGain <= 0.004f)) {
                    activeSamples = loadOrSynthesizeTrack(targetTrack)
                    activeTrack = targetTrack
                    cursor = 0
                    currentGain = 0f
                }

                val samples = activeSamples ?: continue
                if (samples.isEmpty()) continue

                val track = ensureAudioTrack()
                if (track == null) {
                    Thread.sleep(150L)
                    continue
                }
                if (track.playState != AudioTrack.PLAYSTATE_PLAYING) {
                    track.play()
                }

                // Ramp gain smoothly across this ~64ms chunk (~250ms full fade)
                val startGain = currentGain
                val stepGain = (desiredGain - startGain).coerceIn(-GAIN_STEP_MAX, GAIN_STEP_MAX)
                val endGain = (startGain + stepGain).coerceIn(0f, 1f)
                currentGain = endGain

                val len = samples.size
                val invChunk = 1f / CHUNK_SHORTS
                for (i in 0 until CHUNK_SHORTS) {
                    val g = startGain + (endGain - startGain) * (i * invChunk)
                    val s = (samples[cursor] * g).toInt().coerceIn(-32767, 32767).toShort()
                    chunkBuffer[i] = s
                    cursor++
                    if (cursor >= len) cursor = 0
                }

                val written = track.write(chunkBuffer, 0, CHUNK_SHORTS, AudioTrack.WRITE_BLOCKING)
                if (written < 0) {
                    releaseAudioTrack()
                    Thread.sleep(100L)
                }
            } catch (_: InterruptedException) {
                break
            } catch (_: Throwable) {
                releaseAudioTrack()
                runCatching { Thread.sleep(200L) }
            }
        }
        releaseAudioTrack()
    }

    private fun ensureAudioTrack(): AudioTrack? {
        val existing = audioTrack
        if (existing != null && existing.state == AudioTrack.STATE_INITIALIZED) {
            return existing
        }
        releaseAudioTrack()
        return runCatching {
            val minBufBytes = AudioTrack.getMinBufferSize(
                MusicSynthesizer.SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_STEREO,
                AudioFormat.ENCODING_PCM_16BIT
            ).coerceAtLeast(CHUNK_SHORTS * 2)
            val bufferSizeBytes = maxOf(minBufBytes * 2, CHUNK_SHORTS * 4)

            val attrs = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
            val format = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(MusicSynthesizer.SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                .build()

            AudioTrack.Builder()
                .setAudioAttributes(attrs)
                .setAudioFormat(format)
                .setBufferSizeInBytes(bufferSizeBytes)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
                .also { audioTrack = it }
        }.getOrNull()
    }

    private fun pauseAudioTrack() {
        val track = audioTrack ?: return
        runCatching {
            if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                track.pause()
                track.flush()
            }
        }
    }

    private fun releaseAudioTrack() {
        val track = audioTrack
        audioTrack = null
        if (track != null) {
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.release() }
        }
    }

    private fun loadOrSynthesizeTrack(track: MusicTrack): ShortArray {
        synchronized(fileLock) {
            val file = File(cacheDir, track.fileName)
            if (file.exists() && file.length() > 0 && file.length() % 2L == 0L) {
                val cached = runCatching { readPcm(file) }.getOrNull()
                if (cached != null && cached.isNotEmpty()) {
                    return cached
                }
            }

            val generated = when (track) {
                MusicTrack.MENU_AMBIENT -> MusicSynthesizer.synthMenuAmbientTrack()
                MusicTrack.ACTION_THEME -> MusicSynthesizer.synthActionThemeTrack()
            }
            runCatching { writePcm(file, generated) }
            return generated
        }
    }

    private fun writePcm(file: File, samples: ShortArray) {
        val bytes = ByteArray(samples.size * 2)
        for (i in samples.indices) {
            val v = samples[i].toInt()
            bytes[i * 2] = (v and 0xFF).toByte()
            bytes[i * 2 + 1] = ((v ushr 8) and 0xFF).toByte()
        }
        val tmp = File(file.parentFile, "${file.name}.tmp")
        FileOutputStream(tmp).use { it.write(bytes) }
        if (file.exists()) file.delete()
        if (!tmp.renameTo(file)) {
            tmp.copyTo(file, overwrite = true)
            tmp.delete()
        }
    }

    private fun readPcm(file: File): ShortArray {
        val len = file.length().toInt()
        val bytes = ByteArray(len)
        FileInputStream(file).use { fis ->
            var off = 0
            while (off < len) {
                val r = fis.read(bytes, off, len - off)
                if (r <= 0) break
                off += r
            }
        }
        val out = ShortArray(len / 2)
        for (i in out.indices) {
            val lo = bytes[i * 2].toInt() and 0xFF
            val hi = bytes[i * 2 + 1].toInt()
            out[i] = ((hi shl 8) or lo).toShort()
        }
        return out
    }

    companion object {
        private const val CHUNK_FRAMES = 2048
        private const val CHUNK_SHORTS = CHUNK_FRAMES * 2
        private const val GAIN_STEP_MAX = 0.25f
    }
}

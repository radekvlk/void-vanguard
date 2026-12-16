package cz.radekvlk.voidvanguard.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Pure-Kotlin stereo procedural music synthesizer in D minor (harmonically locked to the
 * Space Invaders G-F-E-D bass motif) at 32 kHz, interleaved stereo 16-bit PCM.
 *
 * Uses circular buffer writes and circular stereo delay/reverb so every track loops
 * seamlessly with zero boundary click or gap.
 */
object MusicSynthesizer {

    const val SAMPLE_RATE = 32000

    private fun midiToHz(midi: Int): Double = 440.0 * 2.0.pow((midi - 69) / 12.0)

    private fun addStereoNote(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        durationFrames: Int,
        pan: Double,
        renderSample: (localFrame: Int, totalFrames: Int) -> Double
    ) {
        val total = left.size
        if (total == 0 || durationFrames <= 0) return
        val p = pan.coerceIn(-1.0, 1.0)
        val gainL = kotlin.math.sqrt(0.5 * (1.0 - p))
        val gainR = kotlin.math.sqrt(0.5 * (1.0 + p))
        for (k in 0 until durationFrames) {
            val s = renderSample(k, durationFrames)
            val idx = ((startFrame + k) % total + total) % total
            left[idx] += s * gainL
            right[idx] += s * gainR
        }
    }

    private fun addPadChord(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        barFrames: Int,
        notes: IntArray,
        amp: Double,
        brightness: Double
    ) {
        val attackFrames = (SAMPLE_RATE * 0.28).toInt()
        val releaseFrames = (SAMPLE_RATE * 0.42).toInt()
        val durFrames = barFrames + releaseFrames
        val total = left.size

        for ((nIdx, midi) in notes.withIndex()) {
            val freq = midiToHz(midi)
            val detune = 1.0032
            val pan = ((nIdx.toDouble() / (notes.size - 1).coerceAtLeast(1)) - 0.5) * 1.1
            val gainL = kotlin.math.sqrt(0.5 * (1.0 - pan))
            val gainR = kotlin.math.sqrt(0.5 * (1.0 + pan))
            var p1 = 0.0
            var p2 = 0.0
            var p3 = 0.0
            var lp = 0.0
            val voiceAmp = amp / notes.size.coerceAtLeast(1)

            for (k in 0 until durFrames) {
                val att = if (k < attackFrames) (k.toDouble() / attackFrames) else 1.0
                val rel = if (k >= barFrames) {
                    (1.0 - (k - barFrames).toDouble() / releaseFrames).coerceIn(0.0, 1.0)
                } else {
                    1.0
                }
                val env = att * rel

                p1 += 2.0 * PI * freq / SAMPLE_RATE
                p2 += 2.0 * PI * (freq * detune) / SAMPLE_RATE
                p3 += 2.0 * PI * (freq / detune) / SAMPLE_RATE

                // Warm Juno-style detuned analog string wave
                val raw = (sin(p1) * 0.55 + sin(2.0 * p1) * 0.22 + sin(3.0 * p1) * 0.09) +
                    (sin(p2) * 0.35 + sin(2.0 * p2) * 0.14) +
                    (sin(p3) * 0.35 + sin(2.0 * p3) * 0.14)
                val cutoff = (0.06 + brightness * 0.14 * (0.65 + 0.35 * sin(2.0 * PI * k / durFrames)))
                    .coerceIn(0.04, 0.35)
                lp += cutoff * (raw - lp)

                val sample = lp * env * voiceAmp
                val idx = ((startFrame + k) % total + total) % total
                left[idx] += sample * gainL
                right[idx] += sample * gainR
            }
        }
    }

    private fun addPluckArp(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        durationFrames: Int,
        midi: Int,
        amp: Double,
        pan: Double
    ) {
        val freq = midiToHz(midi)
        var p1 = 0.0
        var p2 = 0.0
        var lp = 0.0
        val attackFrames = (SAMPLE_RATE * 0.005).toInt().coerceAtLeast(16)
        addStereoNote(left, right, startFrame, durationFrames, pan) { k, total ->
            val t = k.toDouble() / total
            val att = if (k < attackFrames) k.toDouble() / attackFrames else 1.0
            val env = att * exp(-4.8 * t) * (1.0 - t * t)
            p1 += 2.0 * PI * freq / SAMPLE_RATE
            p2 += 2.0 * PI * (freq * 2.0) / SAMPLE_RATE
            val osc = sin(p1) * 0.65 + sin(p2) * 0.26 * exp(-6.0 * t) + sin(3.0 * p1) * 0.12 * exp(-9.0 * t)
            val cut = (0.08 + 0.35 * exp(-7.5 * t)).coerceIn(0.05, 0.45)
            lp += cut * (osc - lp)
            lp * env * amp
        }
    }

    private fun addAnalogBass(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        durationFrames: Int,
        midi: Int,
        amp: Double
    ) {
        val freq = midiToHz(midi)
        var p = 0.0
        var lp = 0.0
        val attackFrames = (SAMPLE_RATE * 0.006).toInt().coerceAtLeast(16)
        addStereoNote(left, right, startFrame, durationFrames, pan = 0.0) { k, total ->
            val t = k.toDouble() / total
            val att = if (k < attackFrames) k.toDouble() / attackFrames else 1.0
            val rel = if (t > 0.85) (1.0 - t) / 0.15 else 1.0
            p += 2.0 * PI * freq / SAMPLE_RATE
            val osc = tanh((sin(p) * 0.68 + sin(2.0 * p) * 0.32 + sin(3.0 * p) * 0.16) * 1.45)
            val cut = (0.10 + 0.38 * exp(-8.0 * t)).coerceIn(0.06, 0.48)
            lp += cut * (osc - lp)
            lp * att * rel * exp(-1.8 * t) * amp
        }
    }

    /**
     * Applies circular stereo ping-pong delay + circular 4-tap stereo hall reverb
     * so reflections wrap cleanly across loop end -> start.
     */
    private fun applyCircularStereoSpace(
        left: DoubleArray,
        right: DoubleArray,
        delayFrames: Int,
        delayWet: Double,
        reverbWet: Double
    ) {
        val n = left.size
        val dryL = left.copyOf()
        val dryR = right.copyOf()

        // Circular stereo ping-pong delay (L -> R -> L)
        if (delayWet > 0.0 && delayFrames > 0) {
            val d1 = delayFrames
            val d2 = delayFrames * 2
            var lp1 = 0.0
            var lp2 = 0.0
            for (i in 0 until n) {
                val i1 = ((i - d1) % n + n) % n
                val i2 = ((i - d2) % n + n) % n
                lp1 += 0.35 * (dryL[i1] - lp1)
                lp2 += 0.30 * (dryR[i2] - lp2)
                right[i] += lp1 * delayWet
                left[i] += lp2 * (delayWet * 0.58)
            }
        }

        // Circular 4-tap stereo hall reverb
        if (reverbWet > 0.0) {
            val tapsL = intArrayOf(
                (SAMPLE_RATE * 0.031).toInt(),
                (SAMPLE_RATE * 0.059).toInt(),
                (SAMPLE_RATE * 0.097).toInt(),
                (SAMPLE_RATE * 0.149).toInt()
            )
            val tapsR = intArrayOf(
                (SAMPLE_RATE * 0.037).toInt(),
                (SAMPLE_RATE * 0.067).toInt(),
                (SAMPLE_RATE * 0.109).toInt(),
                (SAMPLE_RATE * 0.163).toInt()
            )
            val gains = doubleArrayOf(0.46, 0.34, 0.24, 0.16)
            for (t in tapsL.indices) {
                var lpL = 0.0
                var lpR = 0.0
                val g = reverbWet * gains[t]
                for (i in 0 until n) {
                    val idxL = ((i - tapsL[t]) % n + n) % n
                    val idxR = ((i - tapsR[t]) % n + n) % n
                    lpL += 0.32 * (dryL[idxL] - lpL)
                    lpR += 0.32 * (dryR[idxR] - lpR)
                    left[i] += (lpL * 0.75 + lpR * 0.25) * g
                    right[i] += (lpR * 0.75 + lpL * 0.25) * g
                }
            }
        }
    }

    private fun masterStereoToPcm(
        left: DoubleArray,
        right: DoubleArray,
        targetPeak: Double = 0.78,
        drive: Double = 1.25
    ): ShortArray {
        val n = left.size
        val meanL = if (n > 0) left.sum() / n else 0.0
        val meanR = if (n > 0) right.sum() / n else 0.0

        val norm = tanh(drive)
        val shapedL = DoubleArray(n)
        val shapedR = DoubleArray(n)
        var maxAbs = 1e-6

        for (i in 0 until n) {
            val sL = tanh((left[i] - meanL) * drive) / norm
            val sR = tanh((right[i] - meanR) * drive) / norm
            shapedL[i] = sL
            shapedR[i] = sR
            val m = maxOf(abs(sL), abs(sR))
            if (m > maxAbs) maxAbs = m
        }

        val gain = (targetPeak / maxAbs).coerceAtMost(2.4)
        val out = ShortArray(n * 2)
        for (i in 0 until n) {
            out[i * 2] = (shapedL[i] * gain * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
            out[i * 2 + 1] = (shapedR[i] * gain * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    /**
     * Cosmic Ambient track for Title / Hangar / Leaderboard:
     * 8 bars @ 96 BPM = exactly 20.0 seconds (640,000 stereo frames) in D minor.
     * Dm9 (2 bars) -> Bbmaj7 (2 bars) -> Fmaj7 (2 bars) -> Asus4 (1 bar) -> A7 (1 bar).
     */
    fun synthMenuAmbientTrack(): ShortArray {
        val barFrames = SAMPLE_RATE * 5 / 2 // 2.5s per bar @ 96 BPM -> 80,000 frames
        val bars = 8
        val totalFrames = barFrames * bars // 640,000 frames = 20.0s
        val left = DoubleArray(totalFrames)
        val right = DoubleArray(totalFrames)

        val chords = arrayOf(
            intArrayOf(50, 53, 57, 60, 64), // Dm9
            intArrayOf(50, 53, 57, 60, 64), // Dm9
            intArrayOf(46, 50, 53, 57, 62), // Bbmaj7
            intArrayOf(46, 50, 53, 57, 62), // Bbmaj7
            intArrayOf(41, 45, 48, 52, 57), // Fmaj7
            intArrayOf(41, 45, 48, 52, 57), // Fmaj7
            intArrayOf(45, 50, 52, 57, 62), // Asus4
            intArrayOf(45, 49, 52, 55, 61)  // A7
        )
        val bassRoots = intArrayOf(38, 38, 34, 34, 41, 41, 33, 33) // D2, Bb1, F2, A1
        val arpPatterns = arrayOf(
            intArrayOf(62, 69, 65, 72, 69, 64, 69, 74),
            intArrayOf(62, 69, 65, 72, 69, 64, 72, 76),
            intArrayOf(58, 65, 62, 69, 65, 62, 69, 74),
            intArrayOf(58, 65, 62, 69, 65, 62, 67, 69),
            intArrayOf(65, 72, 69, 76, 72, 69, 64, 69),
            intArrayOf(65, 72, 69, 76, 72, 69, 67, 72),
            intArrayOf(64, 69, 74, 69, 64, 69, 72, 69),
            intArrayOf(61, 69, 64, 67, 64, 69, 73, 69)
        )

        val eighthFrames = barFrames / 8
        val halfBarFrames = barFrames / 2
        for (b in 0 until bars) {
            val barStart = b * barFrames
            addPadChord(left, right, barStart, barFrames, chords[b], amp = 0.56, brightness = 0.55)
            // Soft warm sub-bass pulse twice per bar
            addAnalogBass(left, right, barStart, halfBarFrames, bassRoots[b], amp = 0.28)
            addAnalogBass(left, right, barStart + halfBarFrames, halfBarFrames, bassRoots[b], amp = 0.22)
            // Gentle crystalline space arpeggio
            val pat = arpPatterns[b]
            for (s in 0 until 8) {
                val pan = if (s % 2 == 0) -0.42 else 0.42
                addPluckArp(
                    left,
                    right,
                    barStart + s * eighthFrames,
                    durationFrames = (eighthFrames * 1.45).toInt(),
                    midi = pat[s],
                    amp = 0.20,
                    pan = pan
                )
            }
        }

        // Dotted-eighth cosmic delay (0.46875s @ 96 BPM) + lush space hall
        applyCircularStereoSpace(
            left,
            right,
            delayFrames = (SAMPLE_RATE * 0.46875).toInt(),
            delayWet = 0.30,
            reverbWet = 0.36
        )
        return masterStereoToPcm(left, right, targetPeak = 0.76, drive = 1.20)
    }

    private fun addGrittyBass(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        durationFrames: Int,
        midi: Int,
        amp: Double
    ) {
        val freq = midiToHz(midi)
        var p = 0.0
        var lp = 0.0
        val attackFrames = (SAMPLE_RATE * 0.003).toInt().coerceAtLeast(10)
        addStereoNote(left, right, startFrame, durationFrames, pan = 0.0) { k, total ->
            val t = k.toDouble() / total
            val att = if (k < attackFrames) k.toDouble() / attackFrames else 1.0
            val rel = if (t > 0.82) (1.0 - t) / 0.18 else 1.0
            p += 2.0 * PI * freq / SAMPLE_RATE
            val saw = sin(p) * 0.55 +
                sin(2.0 * p) * 0.36 +
                sin(3.0 * p) * 0.25 +
                sin(4.0 * p) * 0.18 +
                sin(5.0 * p) * 0.12 +
                sin(6.0 * p) * 0.08
            val driven = tanh(saw * 2.15)
            // Keep 700-1400 Hz bite audible on phone speakers
            val cut = (0.24 + 0.34 * exp(-5.0 * t)).coerceIn(0.18, 0.58)
            lp += cut * (driven - lp)
            lp * att * rel * exp(-1.2 * t) * amp
        }
    }

    private fun addPowerStab(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        durationFrames: Int,
        notes: IntArray,
        amp: Double
    ) {
        val attackFrames = (SAMPLE_RATE * 0.008).toInt().coerceAtLeast(16)
        val total = left.size
        val voiceAmp = amp / notes.size.coerceAtLeast(1)
        for ((nIdx, midi) in notes.withIndex()) {
            val freq = midiToHz(midi)
            val pan = ((nIdx.toDouble() / (notes.size - 1).coerceAtLeast(1)) - 0.5) * 0.85
            val gainL = kotlin.math.sqrt(0.5 * (1.0 - pan))
            val gainR = kotlin.math.sqrt(0.5 * (1.0 + pan))
            var p1 = 0.0
            var p2 = 0.0
            var lp = 0.0
            for (k in 0 until durationFrames) {
                val t = k.toDouble() / durationFrames
                val att = if (k < attackFrames) k.toDouble() / attackFrames else 1.0
                val env = att * exp(-3.8 * t) * (1.0 - t * t)
                p1 += 2.0 * PI * freq / SAMPLE_RATE
                p2 += 2.0 * PI * (freq * 1.0045) / SAMPLE_RATE
                val raw = tanh((sin(p1) * 0.6 + sin(2.0 * p1) * 0.32 + sin(3.0 * p1) * 0.18 +
                    sin(p2) * 0.5 + sin(2.0 * p2) * 0.25) * 1.6)
                val cut = (0.16 + 0.38 * exp(-6.0 * t)).coerceIn(0.12, 0.55)
                lp += cut * (raw - lp)
                val s = lp * env * voiceAmp
                val idx = ((startFrame + k) % total + total) % total
                left[idx] += s * gainL
                right[idx] += s * gainR
            }
        }
    }

    private fun addSharpArp(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        durationFrames: Int,
        midi: Int,
        amp: Double,
        pan: Double
    ) {
        val freq = midiToHz(midi)
        var p = 0.0
        var lp = 0.0
        val attackFrames = (SAMPLE_RATE * 0.002).toInt().coerceAtLeast(8)
        addStereoNote(left, right, startFrame, durationFrames, pan) { k, total ->
            val t = k.toDouble() / total
            val att = if (k < attackFrames) k.toDouble() / attackFrames else 1.0
            val env = att * exp(-5.2 * t) * (1.0 - t * t)
            p += 2.0 * PI * freq / SAMPLE_RATE
            val sqSaw = tanh((sin(p) * 0.72 + sin(2.0 * p) * 0.22 + sin(3.0 * p) * 0.34 + sin(5.0 * p) * 0.16) * 1.8)
            val cut = (0.20 + 0.40 * exp(-6.5 * t)).coerceIn(0.16, 0.58)
            lp += cut * (sqSaw - lp)
            lp * env * amp
        }
    }

    private fun addActionLead(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        durationFrames: Int,
        midi: Int,
        amp: Double,
        pan: Double
    ) {
        val baseFreq = midiToHz(midi)
        var p1 = 0.0
        var p2 = 0.0
        var vibP = 0.0
        var lp = 0.0
        val attackFrames = (SAMPLE_RATE * 0.006).toInt().coerceAtLeast(12)
        val releaseFrames = (SAMPLE_RATE * 0.025).toInt().coerceAtMost(durationFrames / 3)
        addStereoNote(left, right, startFrame, durationFrames, pan) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val att = if (k < attackFrames) k.toDouble() / attackFrames else 1.0
            val rel = if (k > total - releaseFrames && releaseFrames > 0) {
                (total - k).toDouble() / releaseFrames
            } else {
                1.0
            }
            vibP += 2.0 * PI * 6.2 / SAMPLE_RATE
            val vibDepth = if (sec > 0.09) ((sec - 0.09) * 4.0).coerceAtMost(1.0) * 0.006 else 0.0
            val f = baseFreq * (1.0 + vibDepth * sin(vibP))
            p1 += 2.0 * PI * f / SAMPLE_RATE
            p2 += 2.0 * PI * (f * 1.005) / SAMPLE_RATE
            val dual = (sin(p1) * 0.58 + sin(2.0 * p1) * 0.34 + sin(3.0 * p1) * 0.22 + sin(4.0 * p1) * 0.12) +
                (sin(p2) * 0.45 + sin(2.0 * p2) * 0.26 + sin(3.0 * p2) * 0.14)
            val driven = tanh(dual * 1.65)
            val cut = (0.28 + 0.30 * exp(-4.0 * t)).coerceIn(0.22, 0.58)
            lp += cut * (driven - lp)
            lp * att * rel * amp
        }
    }

    private fun addPunchyKick(left: DoubleArray, right: DoubleArray, startFrame: Int, amp: Double) {
        val dur = (SAMPLE_RATE * 0.18).toInt()
        var p = 0.0
        addStereoNote(left, right, startFrame, dur, pan = 0.0) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            // Prominent 185 Hz -> 52 Hz beater punch for phone speakers
            val f = 52.0 + 133.0 * exp(-sec * 52.0)
            p += 2.0 * PI * f / SAMPLE_RATE
            val att = if (k < 12) k / 12.0 else 1.0
            val beaterClick = (sin(p * 3.0) * 0.5 + sin(p * 5.0) * 0.3) * exp(-sec * 180.0) * 0.45
            val body = (sin(p) * 0.78 + sin(2.0 * p) * 0.26) * exp(-sec * 13.5)
            tanh((body + beaterClick) * 1.45) * att * (1.0 - t * t) * amp
        }
    }

    private fun addGatedSnare(left: DoubleArray, right: DoubleArray, startFrame: Int, amp: Double, seed: Int) {
        val dur = (SAMPLE_RATE * 0.14).toInt()
        val rng = Random(seed)
        var p = 0.0
        var lp = 0.0
        var prevLp = 0.0
        addStereoNote(left, right, startFrame, dur, pan = 0.0) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val att = if (k < 10) k / 10.0 else 1.0
            val f = 140.0 + 130.0 * exp(-sec * 65.0)
            p += 2.0 * PI * f / SAMPLE_RATE
            val crack = (sin(p) * 0.72 + sin(2.0 * p) * 0.30) * exp(-sec * 22.0) * 0.68
            val white = rng.nextDouble() * 2.0 - 1.0
            lp += 0.58 * (white - lp)
            val bpNoise = lp - prevLp * 0.42
            prevLp = lp
            // Gated sustain hold before crisp drop
            val gateEnv = if (sec < 0.095) 1.0 else exp(-(sec - 0.095) * 45.0)
            val noiseBurst = bpNoise * gateEnv * 0.82
            tanh((crack + noiseBurst) * 1.35) * att * (1.0 - t * 0.35) * amp
        }
    }

    private fun addActionHiHat(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        amp: Double,
        pan: Double,
        open: Boolean,
        seed: Int
    ) {
        val dur = (SAMPLE_RATE * (if (open) 0.11 else 0.036)).toInt()
        val rng = Random(seed)
        var prev = 0.0
        var prev2 = 0.0
        val decay = if (open) 24.0 else 88.0
        addStereoNote(left, right, startFrame, dur, pan = pan) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val white = rng.nextDouble() * 2.0 - 1.0
            val hp1 = white - prev * 0.85
            prev = white
            val hp2 = hp1 - prev2 * 0.72
            prev2 = hp1
            hp2 * exp(-sec * decay) * (1.0 - t) * amp
        }
    }

    /**
     * High-energy 150 BPM D-minor arcade space-combat soundtrack:
     * 16 bars @ 150 BPM = exactly 25.6 seconds (819,200 stereo frames at 32 kHz).
     */
    fun synthActionThemeTrack(): ShortArray {
        val barFrames = SAMPLE_RATE * 16 / 10 // 1.6s per bar @ 150 BPM -> 51,200 frames
        val bars = 16
        val totalFrames = barFrames * bars // 819,200 frames = 25.6s
        val left = DoubleArray(totalFrames)
        val right = DoubleArray(totalFrames)

        // Dynamic 1-bar chord progression in D minor
        val chords = arrayOf(
            // Bars 0-3
            intArrayOf(50, 57, 62, 65), // Dm
            intArrayOf(50, 57, 62, 65), // Dm
            intArrayOf(46, 53, 58, 62), // Bb
            intArrayOf(48, 55, 60, 64), // C
            // Bars 4-7
            intArrayOf(50, 57, 62, 65), // Dm
            intArrayOf(41, 48, 53, 57), // F
            intArrayOf(43, 50, 55, 58), // Gm
            intArrayOf(45, 52, 57, 61), // A7
            // Bars 8-11 (Assault chorus)
            intArrayOf(46, 53, 58, 62), // Bb
            intArrayOf(48, 55, 60, 64), // C
            intArrayOf(50, 57, 62, 65), // Dm
            intArrayOf(41, 48, 53, 57), // F
            // Bars 12-15 (Climax & fill)
            intArrayOf(43, 50, 55, 58), // Gm
            intArrayOf(46, 53, 58, 62), // Bb
            intArrayOf(48, 55, 60, 64), // C
            intArrayOf(45, 52, 57, 61)  // A7
        )
        val bassRoots = intArrayOf(
            38, 38, 34, 36,
            38, 41, 43, 33,
            34, 36, 38, 41,
            43, 34, 36, 33
        )

        val beatFrames = barFrames / 4       // 12,800 (0.4s)
        val eighthFrames = barFrames / 8     // 6,400 (0.2s)
        val sixteenthFrames = barFrames / 16 // 3,200 (0.1s)

        for (b in 0 until bars) {
            val barStart = b * barFrames
            val chord = chords[b]
            val root = bassRoots[b]
            val isFillBar = b == 3 || b == 7 || b == 11 || b == 15
            val isChorus = b >= 8

            // 1. Tight rhythmic power-chord stabs (on beat 1 and syncopated "and" of beat 2 / beat 4)
            addPowerStab(left, right, barStart, durationFrames = (beatFrames * 1.4).toInt(), notes = chord, amp = 0.24)
            addPowerStab(left, right, barStart + 3 * eighthFrames, durationFrames = (beatFrames * 1.1).toInt(), notes = chord, amp = 0.18)
            if (isChorus) {
                addPowerStab(left, right, barStart + 6 * eighthFrames, durationFrames = (beatFrames * 0.9).toInt(), notes = chord, amp = 0.18)
            }

            // 2. Relentless 16th-note galloping darksynth bassline with root / octave / fifth motion
            for (step in 0 until 16) {
                val interval = when {
                    step % 4 == 2 -> 12
                    step == 7 || step == 15 -> 7
                    else -> 0
                }
                val isKickStep = step % 4 == 0
                val duck = if (isKickStep) 0.68 else 1.0
                val amp = (if (step % 4 == 0) 0.36 else 0.31) * duck
                addGrittyBass(
                    left,
                    right,
                    barStart + step * sixteenthFrames,
                    durationFrames = (sixteenthFrames * 0.90).toInt(),
                    midi = root + interval,
                    amp = amp
                )
            }

            // 3. Fast stereo 16th-note cyber-arcade arpeggio
            for (step in 0 until 16) {
                val note = chord[step % chord.size] + if (step % 8 >= 4) 12 else 0
                val pan = if (step % 2 == 0) -0.48 else 0.48
                addSharpArp(
                    left,
                    right,
                    barStart + step * sixteenthFrames,
                    durationFrames = (sixteenthFrames * 0.88).toInt(),
                    midi = note,
                    amp = if (isChorus) 0.19 else 0.15,
                    pan = pan
                )
            }

            // 4. Driving 4-on-the-floor kick, loud gated snare & energetic hats + fills
            for (beat in 0 until 4) {
                addPunchyKick(left, right, barStart + beat * beatFrames, amp = 0.56)
            }
            if (isFillBar) {
                // Extra syncopated double-kick push & rapid snare fill on beat 4
                addPunchyKick(left, right, barStart + 7 * eighthFrames, amp = 0.46)
                addGatedSnare(left, right, barStart + beatFrames, amp = 0.46, seed = 900 + b * 4)
                addGatedSnare(left, right, barStart + 3 * beatFrames, amp = 0.46, seed = 901 + b * 4)
                addGatedSnare(left, right, barStart + 14 * sixteenthFrames, amp = 0.36, seed = 902 + b * 4)
                addGatedSnare(left, right, barStart + 15 * sixteenthFrames, amp = 0.42, seed = 903 + b * 4)
            } else {
                addGatedSnare(left, right, barStart + beatFrames, amp = 0.46, seed = 900 + b * 4)
                addGatedSnare(left, right, barStart + 3 * beatFrames, amp = 0.46, seed = 901 + b * 4)
            }
            for (step in 0 until 16) {
                val isOffbeat = step % 4 == 2
                val hatAmp = if (isOffbeat) 0.14 else 0.085
                val hatPan = if (step % 2 == 0) -0.32 else 0.32
                addActionHiHat(
                    left,
                    right,
                    barStart + step * sixteenthFrames,
                    amp = hatAmp,
                    pan = hatPan,
                    open = isOffbeat,
                    seed = 1400 + b * 16 + step
                )
            }
        }

        // 5. Catchy, syncopated 8th/16th-note heroic action lead riff (in 16th-note steps)
        // Tuple: (bar, sixteenthOffset, durationSixteenths, midi)
        val riff = arrayOf(
            // Bars 0-3
            intArrayOf(0, 0, 2, 74), intArrayOf(0, 2, 2, 74), intArrayOf(0, 4, 2, 77), intArrayOf(0, 6, 2, 79),
            intArrayOf(0, 8, 4, 81), intArrayOf(0, 12, 2, 79), intArrayOf(0, 14, 2, 77),
            intArrayOf(1, 0, 3, 76), intArrayOf(1, 3, 3, 74), intArrayOf(1, 6, 2, 72), intArrayOf(1, 8, 4, 74), intArrayOf(1, 12, 4, 69),
            intArrayOf(2, 0, 2, 70), intArrayOf(2, 2, 2, 74), intArrayOf(2, 4, 2, 77), intArrayOf(2, 6, 2, 79),
            intArrayOf(2, 8, 4, 82), intArrayOf(2, 12, 4, 81),
            intArrayOf(3, 0, 3, 79), intArrayOf(3, 3, 3, 77), intArrayOf(3, 6, 2, 76), intArrayOf(3, 8, 4, 74), intArrayOf(3, 12, 4, 76),
            // Bars 4-7
            intArrayOf(4, 0, 2, 74), intArrayOf(4, 2, 2, 74), intArrayOf(4, 4, 2, 77), intArrayOf(4, 6, 2, 81),
            intArrayOf(4, 8, 4, 86), intArrayOf(4, 12, 2, 84), intArrayOf(4, 14, 2, 81),
            intArrayOf(5, 0, 3, 84), intArrayOf(5, 3, 3, 81), intArrayOf(5, 6, 2, 79), intArrayOf(5, 8, 4, 77), intArrayOf(5, 12, 4, 76),
            intArrayOf(6, 0, 2, 74), intArrayOf(6, 2, 2, 77), intArrayOf(6, 4, 2, 79), intArrayOf(6, 6, 2, 82),
            intArrayOf(6, 8, 4, 81), intArrayOf(6, 12, 4, 79),
            intArrayOf(7, 0, 4, 76), intArrayOf(7, 4, 4, 79), intArrayOf(7, 8, 4, 76), intArrayOf(7, 12, 4, 73),
            // Bars 8-11 (Assault chorus: octave soaring hook)
            intArrayOf(8, 0, 2, 82), intArrayOf(8, 2, 2, 82), intArrayOf(8, 4, 2, 81), intArrayOf(8, 6, 2, 79),
            intArrayOf(8, 8, 4, 82), intArrayOf(8, 12, 4, 86),
            intArrayOf(9, 0, 2, 84), intArrayOf(9, 2, 2, 84), intArrayOf(9, 4, 2, 82), intArrayOf(9, 6, 2, 81),
            intArrayOf(9, 8, 4, 79), intArrayOf(9, 12, 4, 84),
            intArrayOf(10, 0, 2, 86), intArrayOf(10, 2, 2, 86), intArrayOf(10, 4, 2, 84), intArrayOf(10, 6, 2, 81),
            intArrayOf(10, 8, 4, 86), intArrayOf(10, 12, 4, 81),
            intArrayOf(11, 0, 3, 84), intArrayOf(11, 3, 3, 81), intArrayOf(11, 6, 2, 79), intArrayOf(11, 8, 4, 77), intArrayOf(11, 12, 4, 81),
            // Bars 12-15 (Climax & resolution into Dm)
            intArrayOf(12, 0, 2, 79), intArrayOf(12, 2, 2, 82), intArrayOf(12, 4, 2, 81), intArrayOf(12, 6, 2, 79),
            intArrayOf(12, 8, 4, 77), intArrayOf(12, 12, 4, 74),
            intArrayOf(13, 0, 2, 77), intArrayOf(13, 2, 2, 79), intArrayOf(13, 4, 2, 82), intArrayOf(13, 6, 2, 84),
            intArrayOf(13, 8, 4, 86), intArrayOf(13, 12, 4, 82),
            intArrayOf(14, 0, 3, 84), intArrayOf(14, 3, 3, 82), intArrayOf(14, 6, 2, 81), intArrayOf(14, 8, 4, 79), intArrayOf(14, 12, 4, 76),
            intArrayOf(15, 0, 4, 77), intArrayOf(15, 4, 4, 76), intArrayOf(15, 8, 4, 74), intArrayOf(15, 12, 4, 73)
        )
        for (ev in riff) {
            val start = ev[0] * barFrames + ev[1] * sixteenthFrames
            val dur = ev[2] * sixteenthFrames
            val midi = ev[3]
            addActionLead(left, right, start, dur, midi, amp = 0.30, pan = 0.06)
        }

        // Tight rhythmic 8th-note stereo delay (0.20s @ 150 BPM) + compact room reverb
        applyCircularStereoSpace(
            left,
            right,
            delayFrames = (SAMPLE_RATE * 0.20).toInt(),
            delayWet = 0.16,
            reverbWet = 0.14
        )
        return masterStereoToPcm(left, right, targetPeak = 0.84, drive = 1.38)
    }
}

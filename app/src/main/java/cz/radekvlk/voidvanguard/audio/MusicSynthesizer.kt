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

    private fun addGuitarPowerChord(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        durationFrames: Int,
        rootMidi: Int,
        palmMuted: Boolean,
        amp: Double,
        pan: Double
    ) {
        // Power chord: root + fifth (+7) + octave (+12)
        val intervals = intArrayOf(0, 7, 12)
        val attackFrames = (SAMPLE_RATE * 0.004).toInt().coerceAtLeast(10)
        val voiceAmp = amp / 3.0
        for (semi in intervals) {
            val freq = midiToHz(rootMidi + semi)
            var p1 = 0.0
            var p2 = 0.0
            var hpPrev = 0.0
            var lp = 0.0
            addStereoNote(left, right, startFrame, durationFrames, pan) { k, total ->
                val sec = k.toDouble() / SAMPLE_RATE
                val t = k.toDouble() / total
                val att = if (k < attackFrames) k.toDouble() / attackFrames else 1.0
                val decayEnv = if (palmMuted) exp(-sec * 24.0) else exp(-sec * 3.4) * (1.0 - t * t)
                p1 += 2.0 * PI * freq / SAMPLE_RATE
                p2 += 2.0 * PI * (freq * 1.0038) / SAMPLE_RATE

                val raw = (sin(p1) * 0.56 + sin(2.0 * p1) * 0.34 + sin(3.0 * p1) * 0.24 + sin(4.0 * p1) * 0.16) +
                    (sin(p2) * 0.44 + sin(2.0 * p2) * 0.26 + sin(3.0 * p2) * 0.16)
                // Tube amp asymmetric distortion
                val tube = tanh((raw + 0.12 * raw * raw) * (if (palmMuted) 2.2 else 2.4))
                // Guitar cabinet bandpass (~200 - 2800 Hz)
                val hp = tube - hpPrev * 0.94
                hpPrev = tube
                val cut = if (palmMuted) {
                    (0.14 + 0.32 * exp(-sec * 35.0)).coerceIn(0.12, 0.46)
                } else {
                    (0.28 + 0.24 * exp(-sec * 6.0)).coerceIn(0.20, 0.52)
                }
                lp += cut * (hp - lp)
                lp * att * decayEnv * voiceAmp
            }
        }
    }

    private fun addEpicBrass(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        durationFrames: Int,
        notes: IntArray,
        amp: Double
    ) {
        // Cinematic brass swell ("BWAH!"): 3 detuned voices per note with 60ms brightness swell
        val swellFrames = (SAMPLE_RATE * 0.065).toInt().coerceAtLeast(32)
        val releaseFrames = (SAMPLE_RATE * 0.08).toInt().coerceAtMost(durationFrames / 3)
        val total = left.size
        val voiceAmp = amp / notes.size.coerceAtLeast(1)

        for ((nIdx, midi) in notes.withIndex()) {
            val freq = midiToHz(midi)
            val pan = ((nIdx.toDouble() / (notes.size - 1).coerceAtLeast(1)) - 0.5) * 0.88
            val gainL = kotlin.math.sqrt(0.5 * (1.0 - pan))
            val gainR = kotlin.math.sqrt(0.5 * (1.0 + pan))
            var p1 = 0.0
            var p2 = 0.0
            var p3 = 0.0
            var lp = 0.0
            for (k in 0 until durationFrames) {
                val t = k.toDouble() / durationFrames
                val swell = if (k < swellFrames) k.toDouble() / swellFrames else 1.0
                val rel = if (k > durationFrames - releaseFrames && releaseFrames > 0) {
                    (durationFrames - k).toDouble() / releaseFrames
                } else {
                    1.0
                }
                p1 += 2.0 * PI * freq / SAMPLE_RATE
                p2 += 2.0 * PI * (freq * 1.0042) / SAMPLE_RATE
                p3 += 2.0 * PI * (freq / 1.0042) / SAMPLE_RATE

                val stack = (sin(p1) * 0.56 + sin(2.0 * p1) * 0.34 + sin(3.0 * p1) * 0.22 + sin(4.0 * p1) * 0.12) +
                    (sin(p2) * 0.38 + sin(2.0 * p2) * 0.22) +
                    (sin(p3) * 0.38 + sin(2.0 * p3) * 0.22)
                val driven = tanh(stack * 1.55)
                val cut = (0.09 + 0.38 * swell * (1.0 - 0.35 * t)).coerceIn(0.08, 0.48)
                lp += cut * (driven - lp)

                val s = lp * swell * rel * voiceAmp
                val idx = ((startFrame + k) % total + total) % total
                left[idx] += s * gainL
                right[idx] += s * gainR
            }
        }
    }

    private fun addHeroicLead(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        durationFrames: Int,
        midi: Int,
        slideFromMidi: Int? = null,
        amp: Double = 0.30,
        pan: Double = 0.06
    ) {
        val targetFreq = midiToHz(midi)
        val startFreq = if (slideFromMidi != null) midiToHz(slideFromMidi) else targetFreq
        var p1 = 0.0
        var p2 = 0.0
        var vibP = 0.0
        var lp = 0.0
        val attackFrames = (SAMPLE_RATE * 0.010).toInt().coerceAtLeast(16)
        val releaseFrames = (SAMPLE_RATE * 0.045).toInt().coerceAtMost(durationFrames / 3)

        addStereoNote(left, right, startFrame, durationFrames, pan) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val att = if (k < attackFrames) k.toDouble() / attackFrames else 1.0
            val rel = if (k > total - releaseFrames && releaseFrames > 0) {
                (total - k).toDouble() / releaseFrames
            } else {
                1.0
            }
            val slideProgress = (sec / 0.040).coerceIn(0.0, 1.0)
            val curvedSlide = slideProgress * (2.0 - slideProgress)
            val glideFreq = startFreq + (targetFreq - startFreq) * curvedSlide

            vibP += 2.0 * PI * 5.8 / SAMPLE_RATE
            val vibDepth = if (sec > 0.11) ((sec - 0.11) * 3.5).coerceAtMost(1.0) * 0.007 else 0.0
            val f = glideFreq * (1.0 + vibDepth * sin(vibP))
            p1 += 2.0 * PI * f / SAMPLE_RATE
            p2 += 2.0 * PI * (f * 1.0048) / SAMPLE_RATE

            val dual = (sin(p1) * 0.56 + sin(2.0 * p1) * 0.34 + sin(3.0 * p1) * 0.22 + sin(4.0 * p1) * 0.12) +
                (sin(p2) * 0.44 + sin(2.0 * p2) * 0.26 + sin(3.0 * p2) * 0.14)
            val driven = tanh(dual * 1.65)
            val cut = (0.24 + 0.32 * exp(-3.5 * t)).coerceIn(0.20, 0.56)
            lp += cut * (driven - lp)
            lp * att * rel * amp
        }
    }

    private fun addRockBass(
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
        val attackFrames = (SAMPLE_RATE * 0.004).toInt().coerceAtLeast(12)
        addStereoNote(left, right, startFrame, durationFrames, pan = 0.0) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val att = if (k < attackFrames) k.toDouble() / attackFrames else 1.0
            val rel = if (t > 0.82) (1.0 - t) / 0.18 else 1.0
            p += 2.0 * PI * freq / SAMPLE_RATE
            val raw = sin(p) * 0.62 + sin(2.0 * p) * 0.38 + sin(3.0 * p) * 0.22 + sin(4.0 * p) * 0.12
            val driven = tanh(raw * 1.85)
            // Pick attack brightness decaying into warm mid-bass growl
            val cut = (0.16 + 0.36 * exp(-sec * 16.0)).coerceIn(0.14, 0.52)
            lp += cut * (driven - lp)
            lp * att * rel * exp(-1.5 * t) * amp
        }
    }

    private fun addRockKick(left: DoubleArray, right: DoubleArray, startFrame: Int, amp: Double) {
        val dur = (SAMPLE_RATE * 0.20).toInt()
        var p = 0.0
        addStereoNote(left, right, startFrame, dur, pan = 0.0) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val f = 48.0 + 142.0 * exp(-sec * 50.0)
            p += 2.0 * PI * f / SAMPLE_RATE
            val att = if (k < 12) k / 12.0 else 1.0
            val beater = (sin(p * 3.0) * 0.5 + sin(p * 5.0) * 0.28) * exp(-sec * 175.0) * 0.45
            val body = (sin(p) * 0.78 + sin(2.0 * p) * 0.26) * exp(-sec * 12.5)
            tanh((body + beater) * 1.48) * att * (1.0 - t * t) * amp
        }
    }

    private fun addRockSnare(left: DoubleArray, right: DoubleArray, startFrame: Int, amp: Double, seed: Int) {
        val dur = (SAMPLE_RATE * 0.17).toInt()
        val rng = Random(seed)
        var p = 0.0
        var lp = 0.0
        var prevLp = 0.0
        addStereoNote(left, right, startFrame, dur, pan = 0.0) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val att = if (k < 10) k / 10.0 else 1.0
            val f = 148.0 + 135.0 * exp(-sec * 62.0)
            p += 2.0 * PI * f / SAMPLE_RATE
            val shell = (sin(p) * 0.72 + sin(2.0 * p) * 0.30) * exp(-sec * 20.0) * 0.70
            val white = rng.nextDouble() * 2.0 - 1.0
            lp += 0.56 * (white - lp)
            val wires = (lp - prevLp * 0.40) * exp(-sec * 13.0) * 0.85
            prevLp = lp
            tanh((shell + wires) * 1.38) * att * (1.0 - t * 0.30) * amp
        }
    }

    private fun addTom(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        startHz: Double,
        endHz: Double,
        amp: Double,
        pan: Double
    ) {
        val dur = (SAMPLE_RATE * 0.24).toInt()
        var p = 0.0
        addStereoNote(left, right, startFrame, dur, pan = pan) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val att = if (k < 14) k / 14.0 else 1.0
            val f = endHz + (startHz - endHz) * exp(-sec * 24.0)
            p += 2.0 * PI * f / SAMPLE_RATE
            val body = (sin(p) * 0.74 + sin(2.0 * p) * 0.24 + sin(3.0 * p) * 0.10) * exp(-sec * 10.5)
            tanh(body * 1.35) * att * (1.0 - t * t) * amp
        }
    }

    private fun addCrashCymbal(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        amp: Double,
        pan: Double,
        seed: Int
    ) {
        val dur = (SAMPLE_RATE * 0.95).toInt()
        val rng = Random(seed)
        val modes = doubleArrayOf(587.0, 845.0, 1220.0, 1790.0, 2540.0, 3680.0)
        val phases = DoubleArray(modes.size)
        var prev1 = 0.0
        var prev2 = 0.0
        addStereoNote(left, right, startFrame, dur, pan = pan) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val att = if (k < 36) k / 36.0 else 1.0
            var metal = 0.0
            for (m in modes.indices) {
                phases[m] += 2.0 * PI * modes[m] / SAMPLE_RATE
                metal += sin(phases[m]) * (0.20 / (m + 1))
            }
            val white = rng.nextDouble() * 2.0 - 1.0
            val hp1 = white - prev1 * 0.82
            prev1 = white
            val hp2 = hp1 - prev2 * 0.70
            prev2 = hp1
            val sizzle = (hp2 * 0.72 + metal * 0.45) * exp(-sec * 3.4)
            sizzle * att * (1.0 - t * t) * amp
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
        val dur = (SAMPLE_RATE * (if (open) 0.13 else 0.038)).toInt()
        val rng = Random(seed)
        var prev = 0.0
        var prev2 = 0.0
        val decay = if (open) 20.0 else 84.0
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
     * Cinematic sci-fi action-rock combat soundtrack:
     * 16 bars @ 133.33 BPM = exactly 28.8 seconds (921,600 stereo frames at 32 kHz).
     * Features syncopated distorted power-chord riffs, epic brass swells, gliding heroic leads,
     * crash cymbals, syncopated rock drums, and tom fills across 4 distinct sections.
     */
    fun synthActionThemeTrack(): ShortArray {
        val barFrames = SAMPLE_RATE * 18 / 10 // 1.8s per bar @ 133.33 BPM -> 57,600 frames
        val bars = 16
        val totalFrames = barFrames * bars // 921,600 frames = 28.8s
        val left = DoubleArray(totalFrames)
        val right = DoubleArray(totalFrames)

        val beatFrames = barFrames / 4       // 14,400 (0.45s)
        val eighthFrames = barFrames / 8     // 7,200 (0.225s)
        val sixteenthFrames = barFrames / 16 // 3,600 (0.1125s)

        val sectionChords = arrayOf(
            // Section 1: Engage!
            intArrayOf(50, 57, 62, 65), // Dm
            intArrayOf(50, 57, 62, 65), // Dm
            intArrayOf(46, 53, 58, 62), // Bb
            intArrayOf(45, 52, 57, 61), // A7
            // Section 2: Escalation & Brass Tension
            intArrayOf(50, 57, 62, 65), // Dm
            intArrayOf(48, 55, 60, 64), // C
            intArrayOf(46, 53, 58, 62), // Bb
            intArrayOf(45, 52, 57, 61), // A7
            // Section 3: Full-Throttle Heroic Chorus
            intArrayOf(46, 53, 58, 62), // Bb
            intArrayOf(48, 55, 60, 64), // C
            intArrayOf(50, 57, 62, 65), // Dm
            intArrayOf(41, 48, 53, 57), // F
            // Section 4: Climax & Turnaround
            intArrayOf(43, 50, 55, 58), // Gm
            intArrayOf(46, 53, 58, 62), // Bb
            intArrayOf(48, 55, 60, 64), // C
            intArrayOf(45, 52, 57, 61)  // A7
        )
        val bassRoots = intArrayOf(
            38, 38, 34, 33,
            38, 36, 34, 33,
            34, 36, 38, 41,
            43, 34, 36, 33
        )

        fun doubleGuitar(barStart: Int, step16: Int, dur16: Int, root: Int, muted: Boolean, amp: Double) {
            val start = barStart + step16 * sixteenthFrames
            val dur = dur16 * sixteenthFrames
            addGuitarPowerChord(left, right, start, dur, root, muted, amp, pan = -0.36)
            addGuitarPowerChord(left, right, start, dur, root, muted, amp, pan = 0.36)
        }

        fun bassHit(barStart: Int, step16: Int, dur16: Int, midi: Int, amp: Double) {
            addRockBass(left, right, barStart + step16 * sixteenthFrames, dur16 * sixteenthFrames, midi, amp)
        }

        for (b in 0 until bars) {
            val barStart = b * barFrames
            val root = bassRoots[b]
            val gRoot = root + 12
            val chord = sectionChords[b]
            val isSectionStart = b % 4 == 0
            val isFillBar = b % 4 == 3

            // Crash cymbal on section downbeats (Bars 0, 4, 8, 12)
            if (isSectionStart) {
                addCrashCymbal(left, right, barStart, amp = 0.30, pan = -0.35, seed = 4100 + b)
                addCrashCymbal(left, right, barStart, amp = 0.24, pan = 0.42, seed = 4200 + b)
            }

            // 1. Syncopated guitar power-chord riffs & rhythmic rock bass
            when (b) {
                0 -> {
                    // Syncopated chug + open slam with real rests
                    doubleGuitar(barStart, 0, 3, gRoot, false, 0.38)
                    doubleGuitar(barStart, 3, 2, gRoot, true, 0.34)
                    doubleGuitar(barStart, 5, 1, gRoot, true, 0.32)
                    doubleGuitar(barStart, 6, 3, gRoot, false, 0.40)
                    doubleGuitar(barStart, 10, 2, gRoot, true, 0.34)
                    doubleGuitar(barStart, 12, 2, gRoot, false, 0.38)
                    doubleGuitar(barStart, 14, 2, gRoot, true, 0.32)
                    for (s in intArrayOf(0, 3, 6, 10, 12, 14)) bassHit(barStart, s, 2, root, 0.40)
                }
                1 -> {
                    doubleGuitar(barStart, 0, 3, gRoot, false, 0.38)
                    doubleGuitar(barStart, 3, 2, gRoot, true, 0.34)
                    doubleGuitar(barStart, 6, 3, gRoot, false, 0.40)
                    doubleGuitar(barStart, 10, 2, gRoot, true, 0.34)
                    doubleGuitar(barStart, 12, 2, gRoot + 3, false, 0.42) // F5 jump
                    doubleGuitar(barStart, 14, 2, gRoot + 2, false, 0.40) // E5 walkdown
                    bassHit(barStart, 0, 3, root, 0.40)
                    bassHit(barStart, 3, 2, root, 0.36)
                    bassHit(barStart, 6, 3, root, 0.40)
                    bassHit(barStart, 10, 2, root, 0.36)
                    bassHit(barStart, 12, 2, root + 3, 0.42)
                    bassHit(barStart, 14, 2, root + 2, 0.40)
                }
                2 -> {
                    // Bb5 -> C5 punch
                    doubleGuitar(barStart, 0, 3, 46, false, 0.40)
                    doubleGuitar(barStart, 3, 2, 46, true, 0.34)
                    doubleGuitar(barStart, 6, 2, 46, true, 0.34)
                    doubleGuitar(barStart, 8, 3, 48, false, 0.42)
                    doubleGuitar(barStart, 11, 2, 48, true, 0.34)
                    doubleGuitar(barStart, 14, 2, 48, false, 0.38)
                    for (s in intArrayOf(0, 3, 6)) bassHit(barStart, s, 2, 34, 0.40)
                    for (s in intArrayOf(8, 11, 14)) bassHit(barStart, s, 2, 36, 0.42)
                }
                3 -> {
                    // A5 -> C5 -> Dm turnaround
                    doubleGuitar(barStart, 0, 3, 45, false, 0.40)
                    doubleGuitar(barStart, 4, 2, 45, true, 0.34)
                    doubleGuitar(barStart, 6, 2, 48, false, 0.40)
                    doubleGuitar(barStart, 8, 4, 50, false, 0.42)
                    doubleGuitar(barStart, 12, 2, 45, true, 0.36)
                    bassHit(barStart, 0, 3, 33, 0.40)
                    bassHit(barStart, 4, 2, 33, 0.36)
                    bassHit(barStart, 6, 2, 36, 0.40)
                    bassHit(barStart, 8, 4, 38, 0.42)
                }
                4, 5, 6 -> {
                    // Section 2: Heavy half-bar & syncopated power chords + Epic Brass swells!
                    doubleGuitar(barStart, 0, 4, gRoot, false, 0.40)
                    doubleGuitar(barStart, 6, 2, gRoot, true, 0.35)
                    doubleGuitar(barStart, 8, 4, gRoot, false, 0.42)
                    doubleGuitar(barStart, 14, 2, gRoot, true, 0.36)
                    addEpicBrass(left, right, barStart, beatFrames * 2, chord, amp = 0.32)
                    addEpicBrass(left, right, barStart + 2 * beatFrames, (beatFrames * 1.8).toInt(), chord, amp = 0.28)
                    for (s in intArrayOf(0, 3, 6, 8, 11, 14)) bassHit(barStart, s, 2, root, 0.40)
                }
                7 -> {
                    // Tension escalation on A7 into Chorus!
                    for (s in intArrayOf(0, 2, 4, 6, 8, 10, 12)) {
                        doubleGuitar(barStart, s, 2, 45, s < 8, if (s >= 8) 0.42 else 0.35)
                        bassHit(barStart, s, 2, 33, 0.40)
                    }
                    addEpicBrass(left, right, barStart, beatFrames * 3, chord, amp = 0.36)
                }
                8, 9, 10, 11 -> {
                    // Section 3: Full-Throttle Heroic Chorus Anthem
                    doubleGuitar(barStart, 0, 4, gRoot, false, 0.42)
                    doubleGuitar(barStart, 4, 2, gRoot, true, 0.36)
                    doubleGuitar(barStart, 6, 3, gRoot, false, 0.42)
                    doubleGuitar(barStart, 10, 2, gRoot, true, 0.36)
                    doubleGuitar(barStart, 12, 4, gRoot, false, 0.42)
                    addEpicBrass(left, right, barStart, (beatFrames * 1.6).toInt(), chord, amp = 0.28)
                    if (b == 10 || b == 11) {
                        addEpicBrass(left, right, barStart + 2 * beatFrames, (beatFrames * 1.5).toInt(), chord, amp = 0.26)
                    }
                    for (s in intArrayOf(0, 3, 4, 6, 8, 10, 12, 14)) bassHit(barStart, s, 2, root, 0.42)
                }
                12, 13, 14 -> {
                    // Section 4: Climax chord climb (Gm -> Bb -> C)
                    doubleGuitar(barStart, 0, 3, gRoot, false, 0.42)
                    doubleGuitar(barStart, 3, 3, gRoot, false, 0.40)
                    doubleGuitar(barStart, 6, 2, gRoot, true, 0.36)
                    doubleGuitar(barStart, 8, 4, gRoot, false, 0.42)
                    doubleGuitar(barStart, 12, 2, gRoot, true, 0.36)
                    doubleGuitar(barStart, 14, 2, gRoot, false, 0.40)
                    addEpicBrass(left, right, barStart, beatFrames * 2, chord, amp = 0.32)
                    for (s in intArrayOf(0, 3, 6, 8, 11, 14)) bassHit(barStart, s, 2, root, 0.42)
                }
                else -> {
                    // Bar 15: Dramatic stop-time hits on A7 before tom roll turnaround
                    doubleGuitar(barStart, 0, 3, 45, false, 0.44)
                    doubleGuitar(barStart, 4, 3, 45, false, 0.44)
                    doubleGuitar(barStart, 8, 3, 45, false, 0.44)
                    addEpicBrass(left, right, barStart, beatFrames, chord, amp = 0.34)
                    addEpicBrass(left, right, barStart + beatFrames, beatFrames, chord, amp = 0.34)
                    addEpicBrass(left, right, barStart + 2 * beatFrames, (beatFrames * 0.9).toInt(), chord, amp = 0.36)
                    for (s in intArrayOf(0, 4, 8)) bassHit(barStart, s, 3, 33, 0.44)
                }
            }

            // 2. Syncopated Action-Rock Drum Groove + Tom Fills
            val kickSteps = when {
                b == 15 -> intArrayOf(0, 4, 8)
                b % 2 == 0 -> intArrayOf(0, 3, 6, 8, 10)
                else -> intArrayOf(0, 3, 8, 10, 14)
            }
            for (ks in kickSteps) {
                addRockKick(left, right, barStart + ks * sixteenthFrames, amp = 0.56)
            }

            if (isFillBar) {
                if (b == 15) {
                    // Big climax snare + descending tom roll launching into Bar 0 crash!
                    addRockSnare(left, right, barStart + 11 * sixteenthFrames, amp = 0.46, seed = 950 + b)
                    addTom(left, right, barStart + 12 * sixteenthFrames, 240.0, 130.0, amp = 0.46, pan = -0.35)
                    addTom(left, right, barStart + 13 * sixteenthFrames, 185.0, 100.0, amp = 0.46, pan = 0.0)
                    addTom(left, right, barStart + 14 * sixteenthFrames, 135.0, 72.0, amp = 0.48, pan = 0.35)
                    addRockSnare(left, right, barStart + 15 * sixteenthFrames, amp = 0.50, seed = 990 + b)
                } else {
                    addRockSnare(left, right, barStart + beatFrames, amp = 0.48, seed = 910 + b)
                    addRockSnare(left, right, barStart + 3 * beatFrames, amp = 0.48, seed = 920 + b)
                    addTom(left, right, barStart + 13 * sixteenthFrames, 220.0, 120.0, amp = 0.42, pan = -0.25)
                    addTom(left, right, barStart + 14 * sixteenthFrames, 170.0, 92.0, amp = 0.44, pan = 0.15)
                    addRockSnare(left, right, barStart + 15 * sixteenthFrames, amp = 0.44, seed = 930 + b)
                }
            } else {
                addRockSnare(left, right, barStart + beatFrames, amp = 0.48, seed = 910 + b)
                addRockSnare(left, right, barStart + 3 * beatFrames, amp = 0.48, seed = 920 + b)
                if (b >= 8) {
                    // Energetic ghost snare push before next bar
                    addRockSnare(left, right, barStart + 15 * sixteenthFrames, amp = 0.24, seed = 940 + b)
                }
            }

            // Accented driving 8th hi-hat groove (with crisp open hats in Chorus/Climax)
            if (b != 15) {
                for (step8 in 0 until 8) {
                    val isOffbeat = step8 % 2 == 1
                    val hatAmp = if (isOffbeat) 0.13 else 0.09
                    val open = isOffbeat && b >= 8
                    addActionHiHat(
                        left,
                        right,
                        barStart + step8 * eighthFrames,
                        amp = hatAmp,
                        pan = if (isOffbeat) 0.28 else -0.24,
                        open = open,
                        seed = 1500 + b * 8 + step8
                    )
                }
            }
        }

        // 3. Expressive Heroic Lead Melody with pitch slides & breathing room (16th-note steps)
        // [bar, step16, dur16, midi, slideFromMidi (-1 = none)]
        val leadEvents = arrayOf(
            // Section 1 hook (call & response with guitar chugs)
            intArrayOf(0, 0, 4, 74, 72), intArrayOf(0, 6, 4, 81, 77), intArrayOf(0, 12, 3, 79, -1),
            intArrayOf(1, 0, 5, 77, -1), intArrayOf(1, 6, 4, 76, -1), intArrayOf(1, 12, 4, 74, -1),
            intArrayOf(2, 0, 6, 82, 79), intArrayOf(2, 8, 5, 81, -1), intArrayOf(2, 14, 2, 79, -1),
            intArrayOf(3, 0, 6, 76, 74), intArrayOf(3, 8, 4, 74, -1),
            // Section 2 tension melody (bars 4-7)
            intArrayOf(4, 0, 6, 81, 77), intArrayOf(4, 8, 6, 86, 81),
            intArrayOf(5, 0, 6, 84, -1), intArrayOf(5, 8, 6, 81, -1),
            intArrayOf(6, 0, 6, 82, 79), intArrayOf(6, 8, 6, 79, -1),
            intArrayOf(7, 0, 6, 76, -1), intArrayOf(7, 8, 4, 79, -1), intArrayOf(7, 12, 4, 73, -1),
            // Section 3 full-throttle heroic chorus anthem (bars 8-11)
            intArrayOf(8, 0, 3, 82, 79), intArrayOf(8, 3, 3, 82, -1), intArrayOf(8, 6, 4, 86, 82), intArrayOf(8, 12, 4, 84, -1),
            intArrayOf(9, 0, 4, 84, -1), intArrayOf(9, 6, 4, 82, -1), intArrayOf(9, 12, 4, 84, 81),
            intArrayOf(10, 0, 6, 86, 84), intArrayOf(10, 6, 4, 89, 86), intArrayOf(10, 12, 4, 86, -1),
            intArrayOf(11, 0, 6, 84, -1), intArrayOf(11, 8, 6, 81, -1),
            // Section 4 climax & turnaround (bars 12-15)
            intArrayOf(12, 0, 4, 79, 77), intArrayOf(12, 6, 4, 82, 79), intArrayOf(12, 12, 4, 81, -1),
            intArrayOf(13, 0, 4, 82, 79), intArrayOf(13, 6, 4, 86, 82), intArrayOf(13, 12, 4, 84, -1),
            intArrayOf(14, 0, 6, 84, -1), intArrayOf(14, 8, 6, 88, 84),
            intArrayOf(15, 0, 3, 86, 84), intArrayOf(15, 4, 3, 84, -1), intArrayOf(15, 8, 4, 81, -1)
        )
        for (ev in leadEvents) {
            val start = ev[0] * barFrames + ev[1] * sixteenthFrames
            val dur = ev[2] * sixteenthFrames
            val midi = ev[3]
            val slideFrom = if (ev[4] >= 0) ev[4] else null
            addHeroicLead(left, right, start, dur, midi, slideFromMidi = slideFrom, amp = 0.30, pan = 0.06)
        }

        // Tight studio slapback delay (0.225s = 8th note @ 133.33 BPM) + compact punchy room reverb
        applyCircularStereoSpace(
            left,
            right,
            delayFrames = (SAMPLE_RATE * 0.225).toInt(),
            delayWet = 0.15,
            reverbWet = 0.16
        )
        return masterStereoToPcm(left, right, targetPeak = 0.85, drive = 1.38)
    }
}

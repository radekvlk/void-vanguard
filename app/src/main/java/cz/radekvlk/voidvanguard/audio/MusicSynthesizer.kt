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

    private fun addLeadNote(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        durationFrames: Int,
        midi: Int,
        amp: Double,
        pan: Double
    ) {
        val baseFreq = midiToHz(midi)
        var p = 0.0
        var vibP = 0.0
        var lp = 0.0
        val attackFrames = (SAMPLE_RATE * 0.022).toInt().coerceAtLeast(32)
        val releaseFrames = (SAMPLE_RATE * 0.08).toInt().coerceAtMost(durationFrames / 3)
        addStereoNote(left, right, startFrame, durationFrames, pan) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val att = if (k < attackFrames) k.toDouble() / attackFrames else 1.0
            val rel = if (k > total - releaseFrames && releaseFrames > 0) {
                (total - k).toDouble() / releaseFrames
            } else {
                1.0
            }
            vibP += 2.0 * PI * 5.4 / SAMPLE_RATE
            val vibDepth = if (sec > 0.12) ((sec - 0.12) * 3.0).coerceAtMost(1.0) * 0.0055 else 0.0
            val freq = baseFreq * (1.0 + vibDepth * sin(vibP))
            p += 2.0 * PI * freq / SAMPLE_RATE
            val raw = tanh((sin(p) * 0.60 + sin(2.0 * p) * 0.28 + sin(3.0 * p) * 0.15) * 1.35)
            val cut = (0.18 + 0.26 * exp(-3.2 * t)).coerceIn(0.10, 0.45)
            lp += cut * (raw - lp)
            lp * att * rel * amp
        }
    }

    private fun addKick(left: DoubleArray, right: DoubleArray, startFrame: Int, amp: Double) {
        val dur = (SAMPLE_RATE * 0.22).toInt()
        var p = 0.0
        addStereoNote(left, right, startFrame, dur, pan = 0.0) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val f = 46.0 + 112.0 * exp(-sec * 42.0)
            p += 2.0 * PI * f / SAMPLE_RATE
            val att = if (k < 24) k / 24.0 else 1.0
            val click = sin(p * 3.0) * exp(-sec * 160.0) * 0.18
            (sin(p) * exp(-sec * 12.5) + click) * att * (1.0 - t * t) * amp
        }
    }

    private fun addSnare(left: DoubleArray, right: DoubleArray, startFrame: Int, amp: Double, seed: Int) {
        val dur = (SAMPLE_RATE * 0.19).toInt()
        val rng = Random(seed)
        var p = 0.0
        var lp = 0.0
        var prevLp = 0.0
        addStereoNote(left, right, startFrame, dur, pan = 0.0) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val att = if (k < 18) k / 18.0 else 1.0
            val f = 155.0 + 75.0 * exp(-sec * 50.0)
            p += 2.0 * PI * f / SAMPLE_RATE
            val body = sin(p) * exp(-sec * 24.0) * 0.50
            val white = rng.nextDouble() * 2.0 - 1.0
            lp += 0.42 * (white - lp)
            val hp = lp - prevLp * 0.55
            prevLp = lp
            val snareWash = hp * exp(-sec * 14.0) * 0.72
            (body + snareWash) * att * (1.0 - t) * amp
        }
    }

    private fun addHiHat(left: DoubleArray, right: DoubleArray, startFrame: Int, amp: Double, pan: Double, seed: Int) {
        val dur = (SAMPLE_RATE * 0.045).toInt()
        val rng = Random(seed)
        var prev = 0.0
        addStereoNote(left, right, startFrame, dur, pan = pan) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val white = rng.nextDouble() * 2.0 - 1.0
            val hp = white - prev * 0.82
            prev = white
            hp * exp(-sec * 75.0) * (1.0 - t) * amp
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

    /**
     * Melodic Space Synthwave track for Gameplay:
     * 16 bars @ 120 BPM = exactly 32.0 seconds (1,024,000 stereo frames) in D minor.
     * Section A: Dm, Dm, Bb, Bb, F, F, C, A7
     * Section B: Bb, C, Dm, F, Gm, Dm, Bb, A7
     */
    fun synthActionThemeTrack(): ShortArray {
        val barFrames = SAMPLE_RATE * 2 // 2.0s per bar @ 120 BPM -> 64,000 frames
        val bars = 16
        val totalFrames = barFrames * bars // 1,024,000 frames = 32.0s
        val left = DoubleArray(totalFrames)
        val right = DoubleArray(totalFrames)

        val chords = arrayOf(
            // Section A
            intArrayOf(50, 53, 57, 62), // Dm
            intArrayOf(50, 53, 57, 62), // Dm
            intArrayOf(46, 50, 53, 58), // Bb
            intArrayOf(46, 50, 53, 58), // Bb
            intArrayOf(41, 45, 48, 53), // F
            intArrayOf(41, 45, 48, 53), // F
            intArrayOf(48, 52, 55, 60), // C
            intArrayOf(45, 49, 52, 55), // A7
            // Section B
            intArrayOf(46, 50, 53, 58), // Bb
            intArrayOf(48, 52, 55, 60), // C
            intArrayOf(50, 53, 57, 62), // Dm
            intArrayOf(41, 45, 48, 53), // F
            intArrayOf(43, 46, 50, 55), // Gm
            intArrayOf(50, 53, 57, 62), // Dm
            intArrayOf(46, 50, 53, 58), // Bb
            intArrayOf(45, 49, 52, 55)  // A7
        )
        val bassRoots = intArrayOf(
            38, 38, 34, 34, 41, 41, 36, 33,
            34, 36, 38, 41, 43, 38, 34, 33
        )

        val beatFrames = barFrames / 4 // 0.5s
        val eighthFrames = barFrames / 8 // 0.25s
        val sixteenthFrames = barFrames / 16 // 0.125s

        for (b in 0 until bars) {
            val barStart = b * barFrames
            val brightness = if (b >= 8) 0.85 else 0.62

            // 1. Wide Juno analog pad
            addPadChord(left, right, barStart, barFrames, chords[b], amp = 0.42, brightness = brightness)

            // 2. Pumping 16th-note synthwave bassline with subtle kick sidechain ducking on beat 1 & 3
            val root = bassRoots[b]
            for (step in 0 until 16) {
                val beatPos = step % 4
                val isKickStep = step == 0 || step == 8
                val duck = if (isKickStep) 0.55 else if (step == 1 || step == 9) 0.80 else 1.0
                val octaveLift = if (step % 4 == 2) 12 else 0
                val amp = (if (beatPos == 0) 0.34 else 0.27) * duck
                addAnalogBass(
                    left,
                    right,
                    barStart + step * sixteenthFrames,
                    durationFrames = (sixteenthFrames * 0.92).toInt(),
                    midi = root + octaveLift,
                    amp = amp
                )
            }

            // 3. Shimmering stereo arpeggiator weaving chord tones
            val chord = chords[b]
            for (step in 0 until 8) {
                val note = chord[step % chord.size] + 12
                val pan = if (step % 2 == 0) -0.45 else 0.45
                addPluckArp(
                    left,
                    right,
                    barStart + step * eighthFrames,
                    durationFrames = (eighthFrames * 1.15).toInt(),
                    midi = note,
                    amp = if (b >= 8) 0.19 else 0.15,
                    pan = pan
                )
            }

            // 4. Clean electronic drum groove (kick 1 & 3, snare 2 & 4, light 16th hi-hats)
            addKick(left, right, barStart, amp = 0.42)
            addKick(left, right, barStart + 2 * beatFrames, amp = 0.40)
            addSnare(left, right, barStart + beatFrames, amp = 0.28, seed = 900 + b * 2)
            addSnare(left, right, barStart + 3 * beatFrames, amp = 0.28, seed = 901 + b * 2)
            for (step in 0 until 16) {
                if (step % 2 == 1 || b >= 8) {
                    val hatAmp = if (step % 4 == 2) 0.11 else 0.065
                    val hatPan = if (step % 2 == 0) -0.25 else 0.25
                    addHiHat(left, right, barStart + step * sixteenthFrames, hatAmp, hatPan, seed = 1400 + b * 16 + step)
                }
            }
        }

        // 5. Soaring space-opera lead melody across bars 0..15 (units in 8th-note steps)
        // Tuple: (bar, eighthOffset, durationEighths, midi)
        val melody = arrayOf(
            intArrayOf(0, 0, 3, 74), intArrayOf(0, 3, 1, 77), intArrayOf(0, 4, 4, 81),
            intArrayOf(1, 0, 3, 79), intArrayOf(1, 3, 1, 77), intArrayOf(1, 4, 4, 76),
            intArrayOf(2, 0, 3, 74), intArrayOf(2, 3, 1, 77), intArrayOf(2, 4, 4, 79),
            intArrayOf(3, 0, 4, 77), intArrayOf(3, 4, 4, 74),
            intArrayOf(4, 0, 3, 72), intArrayOf(4, 3, 1, 74), intArrayOf(4, 4, 4, 77),
            intArrayOf(5, 0, 3, 76), intArrayOf(5, 3, 1, 74), intArrayOf(5, 4, 4, 72),
            intArrayOf(6, 0, 4, 74), intArrayOf(6, 4, 4, 72),
            intArrayOf(7, 0, 4, 69), intArrayOf(7, 4, 4, 73),
            // Section B (soaring lift)
            intArrayOf(8, 0, 3, 77), intArrayOf(8, 3, 1, 79), intArrayOf(8, 4, 4, 82),
            intArrayOf(9, 0, 3, 81), intArrayOf(9, 3, 1, 79), intArrayOf(9, 4, 4, 77),
            intArrayOf(10, 0, 3, 74), intArrayOf(10, 3, 1, 77), intArrayOf(10, 4, 4, 81),
            intArrayOf(11, 0, 4, 84), intArrayOf(11, 4, 4, 81),
            intArrayOf(12, 0, 3, 79), intArrayOf(12, 3, 1, 82), intArrayOf(12, 4, 4, 81),
            intArrayOf(13, 0, 3, 77), intArrayOf(13, 3, 1, 76), intArrayOf(13, 4, 4, 74),
            intArrayOf(14, 0, 4, 77), intArrayOf(14, 4, 4, 74),
            intArrayOf(15, 0, 4, 76), intArrayOf(15, 4, 4, 73)
        )
        for (ev in melody) {
            val start = ev[0] * barFrames + ev[1] * eighthFrames
            val dur = ev[2] * eighthFrames
            val midi = ev[3]
            addLeadNote(left, right, start, dur, midi, amp = 0.25, pan = 0.08)
        }

        // Dotted-8th stereo delay (0.375s @ 120 BPM) + space hall
        applyCircularStereoSpace(
            left,
            right,
            delayFrames = (SAMPLE_RATE * 0.375).toInt(),
            delayWet = 0.26,
            reverbWet = 0.28
        )
        return masterStereoToPcm(left, right, targetPeak = 0.78, drive = 1.24)
    }
}

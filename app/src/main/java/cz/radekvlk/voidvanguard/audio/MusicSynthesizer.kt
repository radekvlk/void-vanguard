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

    private fun addClubKick(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        amp: Double,
        pitchEnd: Double = 44.0,
        pitchStart: Double = 145.0
    ) {
        val dur = (SAMPLE_RATE * 0.23).toInt()
        var ph = 0.0
        addStereoNote(left, right, startFrame, dur, pan = 0.0) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val f = pitchEnd + (pitchStart - pitchEnd) * exp(-sec * 44.0)
            ph += 2.0 * PI * f / SAMPLE_RATE
            val att = if (k < 14) k / 14.0 else 1.0
            val click = sin(ph * 2.5) * exp(-sec * 165.0) * 0.18
            val sub = sin(ph) * exp(-sec * 11.5)
            tanh((sub + click) * 1.35) * att * (1.0 - t * t) * amp
        }
    }

    private fun addClubClap(left: DoubleArray, right: DoubleArray, startFrame: Int, amp: Double, seed: Int) {
        val dur = (SAMPLE_RATE * 0.14).toInt()
        val rng = Random(seed)
        var lp1 = 0.0
        var lp2 = 0.0
        var hpPrev = 0.0
        addStereoNote(left, right, startFrame, dur, pan = 0.0) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val w = rng.nextDouble() * 2.0 - 1.0
            val burst = if (sec < 0.024 && (k % 290) < 95) 1.25 else 0.75
            val hp = w - hpPrev * 0.78
            hpPrev = w
            lp1 += 0.36 * (hp - lp1)
            lp2 += 0.36 * (lp1 - lp2)
            val att = if (k < 10) k / 10.0 else 1.0
            lp2 * burst * exp(-sec * 19.0) * att * (1.0 - t) * amp
        }
    }

    private fun addClubHiHat(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        amp: Double,
        pan: Double,
        open: Boolean,
        seed: Int
    ) {
        val dur = (SAMPLE_RATE * (if (open) 0.14 else 0.032)).toInt()
        val rng = Random(seed)
        var p1 = 0.0
        var p2 = 0.0
        var lp = 0.0
        val dec = if (open) 18.0 else 88.0
        addStereoNote(left, right, startFrame, dur, pan = pan) { k, total ->
            val sec = k.toDouble() / SAMPLE_RATE
            val t = k.toDouble() / total
            val w = rng.nextDouble() * 2.0 - 1.0
            val h1 = w - p1 * 0.84
            p1 = w
            val h2 = h1 - p2 * 0.74
            p2 = h1
            lp += 0.58 * (h2 - lp)
            lp * exp(-sec * dec) * (1.0 - t) * amp
        }
    }

    private fun addWarmBass(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        durationFrames: Int,
        midi: Int,
        amp: Double,
        brightness: Double = 0.26
    ) {
        val freq = midiToHz(midi)
        var ph = 0.0
        var lp1 = 0.0
        var lp2 = 0.0
        val attF = (SAMPLE_RATE * 0.005).toInt().coerceAtLeast(12)
        addStereoNote(left, right, startFrame, durationFrames, pan = 0.0) { k, total ->
            val t = k.toDouble() / total
            val att = if (k < attF) k.toDouble() / attF else 1.0
            val rel = if (t > 0.80) (1.0 - t) / 0.20 else 1.0
            ph += 2.0 * PI * freq / SAMPLE_RATE
            val osc = tanh((sin(ph) * 0.68 + sin(2.0 * ph) * 0.30 + sin(3.0 * ph) * 0.16 + sin(4.0 * ph) * 0.08) * 1.45)
            val cut = (0.08 + brightness * exp(-7.0 * t)).coerceIn(0.06, 0.42)
            lp1 += cut * (osc - lp1)
            lp2 += cut * (lp1 - lp2)
            lp2 * att * rel * amp
        }
    }

    private fun addWarmPluck(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        durationFrames: Int,
        midi: Int,
        amp: Double,
        pan: Double,
        cutoffScale: Double = 0.20,
        releaseDecay: Double = 5.2
    ) {
        val freq = midiToHz(midi)
        var p1 = 0.0
        var p2 = 0.0
        var lp1 = 0.0
        var lp2 = 0.0
        val attF = (SAMPLE_RATE * 0.009).toInt().coerceAtLeast(24)
        addStereoNote(left, right, startFrame, durationFrames, pan) { k, total ->
            val t = k.toDouble() / total
            val att = if (k < attF) k.toDouble() / attF else 1.0
            val env = att * exp(-releaseDecay * t) * (1.0 - t * t)
            p1 += 2.0 * PI * freq / SAMPLE_RATE
            p2 += 2.0 * PI * (freq * 1.0028) / SAMPLE_RATE
            val o1 = sin(p1) * 0.68 + sin(2.0 * p1) * 0.24 + sin(3.0 * p1) * 0.09
            val o2 = sin(p2) * 0.45 + sin(2.0 * p2) * 0.16
            val cut = (0.05 + cutoffScale * exp(-6.5 * t)).coerceIn(0.04, 0.32)
            lp1 += cut * ((o1 + o2) - lp1)
            lp2 += cut * (lp1 - lp2)
            lp2 * env * amp
        }
    }

    private fun addLushPad(
        left: DoubleArray,
        right: DoubleArray,
        startFrame: Int,
        barFrames: Int,
        notes: IntArray,
        amp: Double,
        brightness: Double = 0.09
    ) {
        val attF = (SAMPLE_RATE * 0.18).toInt()
        val relF = (SAMPLE_RATE * 0.30).toInt()
        val dur = barFrames + relF
        val nTotal = left.size
        val vAmp = amp / notes.size.coerceAtLeast(1)

        for ((idx, midi) in notes.withIndex()) {
            val f = midiToHz(midi)
            val pan = if (notes.size > 1) ((idx.toDouble() / (notes.size - 1)) - 0.5) * 1.05 else 0.0
            val gL = kotlin.math.sqrt(0.5 * (1.0 - pan))
            val gR = kotlin.math.sqrt(0.5 * (1.0 + pan))
            var p1 = 0.0
            var p2 = 0.0
            var p3 = 0.0
            var lp1 = 0.0
            var lp2 = 0.0

            for (k in 0 until dur) {
                val att = if (k < attF) k.toDouble() / attF else 1.0
                val rel = if (k >= barFrames) (1.0 - (k - barFrames).toDouble() / relF).coerceAtLeast(0.0) else 1.0
                p1 += 2.0 * PI * f / SAMPLE_RATE
                p2 += 2.0 * PI * (f * 1.0038) / SAMPLE_RATE
                p3 += 2.0 * PI * (f / 1.0038) / SAMPLE_RATE
                val raw = (sin(p1) * 0.52 + sin(2.0 * p1) * 0.22 + sin(3.0 * p1) * 0.08) +
                    (sin(p2) * 0.36 + sin(2.0 * p2) * 0.15) +
                    (sin(p3) * 0.36 + sin(2.0 * p3) * 0.15)
                val cut = (0.04 + brightness * (0.65 + 0.35 * sin(2.0 * PI * k / dur))).coerceIn(0.03, 0.26)
                lp1 += cut * (raw - lp1)
                lp2 += cut * (lp1 - lp2)
                val s = lp2 * att * rel * vAmp
                val pos = (startFrame + k) % nTotal
                left[pos] += s * gL
                right[pos] += s * gR
            }
        }
    }

    /**
     * Approved Proposal #3 — Groovy Cyber Techno (High-Tech Minimal @ ~136 BPM):
     * 16 bars = 903,424 stereo frames (~28.23s at 32 kHz) in D minor.
     * Warm 24 dB/oct low-passed bassline, hypnotic stereo stabs, punchy 4x4 club kick & claps,
     * zero harsh/squeaky high leads.
     */
    fun synthActionThemeTrack(): ShortArray {
        val step16 = 3529
        val barFrames = step16 * 16 // 56,464 frames (~1.764s)
        val bars = 16
        val totalFrames = barFrames * bars // 903,424 frames (~28.23s)
        val left = DoubleArray(totalFrames)
        val right = DoubleArray(totalFrames)

        val chords = arrayOf(
            intArrayOf(50, 53, 57, 60), // Dm7
            intArrayOf(50, 53, 57, 60), // Dm7
            intArrayOf(46, 50, 53, 58), // Bb
            intArrayOf(48, 52, 55, 60), // C
            intArrayOf(50, 53, 57, 60), // Dm7
            intArrayOf(43, 46, 50, 55), // Gm7
            intArrayOf(46, 50, 53, 58), // Bb
            intArrayOf(45, 49, 52, 55)  // A7
        )
        val roots = intArrayOf(38, 38, 34, 36, 38, 43, 34, 33)
        val bassGroove = intArrayOf(0, -1, 12, 0, -1, 0, 7, -1, 0, -1, 12, 0, -1, 3, 5, 7)
        val stabSteps = intArrayOf(3, 6, 11, 14)

        for (b in 0 until bars) {
            val bs = b * barFrames
            val cycleIdx = b % 8
            val ch = chords[cycleIdx]
            val root = roots[cycleIdx]

            // Subtle dark space atmosphere underneath
            addLushPad(left, right, bs, barFrames, ch, amp = 0.22, brightness = 0.09)

            // Driving 4x4 club kick + offbeat open hi-hat
            for (beat in 0 until 4) {
                addClubKick(left, right, bs + beat * 4 * step16, amp = 0.60, pitchEnd = 44.0, pitchStart = 145.0)
                addClubHiHat(left, right, bs + (beat * 4 + 2) * step16, amp = 0.13, pan = 0.35, open = true, seed = 500 + b * 4 + beat)
                if (b >= 8) {
                    // Subtle closed 16th groove in second half of loop
                    addClubHiHat(left, right, bs + (beat * 4 + 1) * step16, amp = 0.045, pan = -0.25, open = false, seed = 550 + b * 4 + beat)
                    addClubHiHat(left, right, bs + (beat * 4 + 3) * step16, amp = 0.045, pan = -0.25, open = false, seed = 580 + b * 4 + beat)
                }
            }

            // Crisp club clap on beats 2 & 4 + ghost clap turnaround on odd bars
            addClubClap(left, right, bs + 4 * step16, amp = 0.30, seed = 600 + b * 2)
            addClubClap(left, right, bs + 12 * step16, amp = 0.30, seed = 601 + b * 2)
            if (b % 2 == 1) {
                addClubClap(left, right, bs + 15 * step16, amp = 0.16, seed = 650 + b)
            }

            // Bouncy melodic techno bassline
            for (s in 0 until 16) {
                val iv = bassGroove[s]
                if (iv < 0) continue
                addWarmBass(
                    left,
                    right,
                    bs + s * step16,
                    durationFrames = (step16 * 0.90).toInt(),
                    midi = root + iv,
                    amp = if (s == 0) 0.34 else 0.30,
                    brightness = 0.26
                )
            }

            // Hypnotic syncopated stereo chord stabs (warmly low-passed, <= MIDI 60)
            for (i in stabSteps.indices) {
                val stStart = bs + stabSteps[i] * step16
                val pan = if (i % 2 == 0) -0.45 else 0.45
                for (note in ch) {
                    addWarmPluck(
                        left,
                        right,
                        stStart,
                        durationFrames = (step16 * 1.9).toInt(),
                        midi = note,
                        amp = 0.11,
                        pan = pan,
                        cutoffScale = 0.20,
                        releaseDecay = 5.2
                    )
                }
            }
        }

        applyCircularStereoSpace(left, right, delayFrames = step16 * 3, delayWet = 0.24, reverbWet = 0.18)
        return masterStereoToPcm(left, right, targetPeak = 0.82, drive = 1.28)
    }
}

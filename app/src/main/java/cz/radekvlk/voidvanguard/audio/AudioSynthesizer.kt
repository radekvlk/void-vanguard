package cz.radekvlk.voidvanguard.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Pure-Kotlin procedural DSP synthesizer (zero Android dependencies, JVM-testable).
 * Produces realistic, phone-speaker-audible & headphone-rich gunfire, kinetic impacts,
 * 4-pole filtered explosions with discrete shrapnel micro-bursts, and supporting arcade SFX at 44.1 kHz.
 */
object AudioSynthesizer {

    const val SAMPLE_RATE = 44100

    private class PinkNoise(seed: Int) {
        private val rng = Random(seed)
        private var b0 = 0.0
        private var b1 = 0.0
        private var b2 = 0.0
        private var b3 = 0.0
        private var b4 = 0.0
        private var b5 = 0.0
        private var b6 = 0.0

        fun next(): Double {
            val white = rng.nextDouble() * 2.0 - 1.0
            b0 = 0.99886 * b0 + white * 0.0555179
            b1 = 0.99332 * b1 + white * 0.0750759
            b2 = 0.96900 * b2 + white * 0.1538520
            b3 = 0.86650 * b3 + white * 0.3104856
            b4 = 0.55000 * b4 + white * 0.5329522
            b5 = -0.7616 * b5 - white * 0.0168980
            val pink = b0 + b1 + b2 + b3 + b4 + b5 + b6 + white * 0.5362
            b6 = white * 0.115926
            return (pink * 0.14).coerceIn(-1.0, 1.0)
        }

        fun nextWhite(): Double = rng.nextDouble() * 2.0 - 1.0
    }

    private class BrownNoise(seed: Int) {
        private val rng = Random(seed)
        private var state = 0.0

        fun next(): Double {
            val white = rng.nextDouble() * 2.0 - 1.0
            state = (state * 0.985 + white * 0.12).coerceIn(-1.0, 1.0)
            return state
        }
    }

    private class StateVariableFilter {
        private var low = 0.0
        private var band = 0.0
        var high = 0.0
            private set

        fun process(input: Double, cutoffHz: Double, damping: Double = 0.72): Double {
            val f = (2.0 * sin(PI * cutoffHz.coerceIn(25.0, 18000.0) / SAMPLE_RATE)).coerceIn(0.0005, 0.42)
            val q = damping.coerceIn(0.18, 1.8)
            low += f * band
            high = input - low - q * band
            band += f * high
            return low
        }

        fun low(): Double = low
        fun band(): Double = band
        fun high(): Double = high
    }

    /**
     * Two cascaded 2-pole SVF low-pass stages (24 dB/oct) for smooth, hiss-free fireball roars.
     */
    private class LowPassCascade4 {
        private val stage1 = StateVariableFilter()
        private val stage2 = StateVariableFilter()

        fun process(input: Double, cutoffHz: Double, damping: Double = 0.78): Double {
            val s1 = stage1.process(input, cutoffHz, damping)
            return stage2.process(s1, cutoffHz, damping)
        }
    }

    private data class BurstEvent(
        val startSample: Int,
        val lengthSamples: Int,
        val centerHz: Double,
        val amp: Double
    )

    private fun renderMicroBursts(
        totalSamples: Int,
        seed: Int,
        burstCount: Int,
        startSec: Double,
        endSec: Double,
        minFreq: Double,
        maxFreq: Double,
        minDurSec: Double = 0.003,
        maxDurSec: Double = 0.014,
        damping: Double = 0.45
    ): DoubleArray {
        val out = DoubleArray(totalSamples)
        val rng = Random(seed)
        val svf = StateVariableFilter()
        val events = ArrayList<BurstEvent>(burstCount)
        val spanSec = (endSec - startSec).coerceAtLeast(0.01)

        for (b in 0 until burstCount) {
            val frac = rng.nextDouble()
            // Slightly bias events earlier in the window
            val onsetSec = startSec + spanSec * (frac * frac * 0.55 + frac * 0.45)
            val startSample = (onsetSec * SAMPLE_RATE).toInt().coerceIn(0, (totalSamples - 1).coerceAtLeast(0))
            val durSec = minDurSec + rng.nextDouble() * (maxDurSec - minDurSec)
            val lengthSamples = (durSec * SAMPLE_RATE).toInt().coerceAtLeast(32)
            val centerHz = minFreq + rng.nextDouble() * (maxFreq - minFreq)
            val amp = (0.45 + rng.nextDouble() * 0.55) * exp(-1.6 * frac)
            events += BurstEvent(startSample, lengthSamples, centerHz, amp)
        }

        for (ev in events) {
            val end = (ev.startSample + ev.lengthSamples).coerceAtMost(totalSamples)
            val len = (end - ev.startSample).coerceAtLeast(1)
            for (k in 0 until len) {
                val u = k.toDouble() / len
                val env = sin(minOf(1.0, u * 5.0) * PI * 0.5) * exp(-4.8 * u)
                val white = rng.nextDouble() * 2.0 - 1.0
                svf.process(white, ev.centerHz, damping = damping)
                out[ev.startSample + k] += svf.band() * env * ev.amp
            }
        }
        return out
    }

    private fun envelope(i: Int, total: Int, attackSamples: Int = 64): Double {
        val att = if (i < attackSamples && attackSamples > 0) i.toDouble() / attackSamples else 1.0
        val relStart = (total * 0.86).toInt()
        val rel = if (i > relStart && total > relStart) {
            (total - i).toDouble() / (total - relStart)
        } else {
            1.0
        }
        return att * rel
    }

    /**
     * 6-tap damped acoustic reflection network for natural hangar / outdoor decay.
     */
    private fun addRealisticReverb(
        buf: DoubleArray,
        wet: Double = 0.28,
        damping: Double = 0.34
    ): DoubleArray {
        val tapDelaysMs = doubleArrayOf(13.0, 27.0, 43.0, 67.0, 97.0, 139.0)
        val tapGains = doubleArrayOf(0.52, 0.41, 0.32, 0.24, 0.17, 0.11)
        val out = buf.copyOf()
        for (tIdx in tapDelaysMs.indices) {
            val delaySamples = (SAMPLE_RATE * tapDelaysMs[tIdx] / 1000.0).toInt().coerceAtLeast(1)
            val gain = wet * tapGains[tIdx]
            var lp = 0.0
            for (i in delaySamples until out.size) {
                val src = buf[i - delaySamples]
                lp += damping * (src - lp)
                out[i] += lp * gain
            }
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

    private fun removeDcAndNormalize(
        buf: DoubleArray,
        targetPeak: Double = 0.88,
        drive: Double = 1.50,
        applyDcBlock: Boolean = true
    ): ShortArray {
        val work = DoubleArray(buf.size)
        if (applyDcBlock) {
            var prevIn = 0.0
            var prevOut = 0.0
            for (i in buf.indices) {
                val x = buf[i]
                val y = x - prevIn + 0.995 * prevOut
                prevIn = x
                prevOut = y
                work[i] = y
            }
        } else {
            val mean = if (buf.isNotEmpty()) buf.sum() / buf.size else 0.0
            for (i in buf.indices) {
                work[i] = buf[i] - mean
            }
        }

        val shaped = DoubleArray(work.size)
        var maxAbs = 1e-6
        val norm = tanh(drive)
        for (i in work.indices) {
            val v = work[i]
            val asym = v + 0.05 * v * v
            val s = tanh(asym * drive) / norm
            shaped[i] = s
            val a = abs(s)
            if (a > maxAbs) maxAbs = a
        }

        val gain = (targetPeak / maxAbs).coerceAtMost(3.4)
        val out = ShortArray(shaped.size)
        for (i in shaped.indices) {
            out[i] = (shaped[i] * gain * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    // =========================================================================
    // REALISTIC SHOOTING & WEAPON SOUNDS
    // =========================================================================

    fun synthClassicLaser(): ShortArray {
        // Heavy kinetic / plasma autocannon (~0.21s):
        // 3ms metallic breech snap + supersonic muzzle crack + chesty barrel thump + 4-pole pressure tail
        val count = (SAMPLE_RATE * 0.21f).toInt()
        val buf = DoubleArray(count)
        val pink = PinkNoise(1978)
        val brown = BrownNoise(1980)
        val crackSvf = StateVariableFilter()
        val tailLp4 = LowPassCascade4()
        var thumpPhase = 0.0
        var bP1 = 0.0
        var bP2 = 0.0
        var bP3 = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val pN = pink.next()
            val bN = brown.next()
            val wN = pink.nextWhite()

            // 3ms metallic breech mechanical snap (2.1 / 3.3 / 4.9 kHz)
            bP1 += 2.0 * PI * 2100.0 / SAMPLE_RATE
            bP2 += 2.0 * PI * 3320.0 / SAMPLE_RATE
            bP3 += 2.0 * PI * 4940.0 / SAMPLE_RATE
            val breech = (sin(bP1) * 0.5 + sin(bP2) * 0.35 + sin(bP3) * 0.25) * exp(-sec * 420.0) * 0.72

            // Supersonic muzzle crack (900-3200 Hz)
            crackSvf.process(pN * 0.75 + wN * 0.35, 900.0 + 2300.0 * exp(-sec * 62.0), damping = 0.50)
            val crack = crackSvf.band() * exp(-sec * 36.0) * 1.15

            // Phone-audible chesty barrel punch (230 -> 78 Hz + 2nd/3rd harmonics)
            val punchFreq = 78.0 + 152.0 * exp(-sec * 68.0)
            thumpPhase += 2.0 * PI * punchFreq / SAMPLE_RATE
            val punch = (sin(thumpPhase) * 0.68 + sin(2.0 * thumpPhase) * 0.28 + sin(3.0 * thumpPhase) * 0.14) *
                exp(-sec * 24.0) * 1.05

            // 4-pole filtered pressurized barrel tail (no static hiss)
            val tailCut = 260.0 + 1700.0 * exp(-sec * 26.0)
            val tail = tailLp4.process(bN * 0.7 + pN * 0.45, tailCut, damping = 0.76) * exp(-sec * 16.0) * 0.85

            buf[i] = (breech + crack + punch + tail) * envelope(i, count, 14)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.24, damping = 0.42), targetPeak = 0.90, drive = 1.70)
    }

    fun synthSciFiBlaster(): ShortArray {
        // Cinematic starfighter pulse cannon (~0.20s):
        // Physical bolt trigger snap + tight ionized air crack + punchy mid-bass recoil + damped body
        val count = (SAMPLE_RATE * 0.20f).toInt()
        val buf = DoubleArray(count)
        val pink = PinkNoise(2026)
        val brown = BrownNoise(2027)
        val crackSvf = StateVariableFilter()
        val bodyLp4 = LowPassCascade4()
        var recoilPhase = 0.0
        var coilPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val pN = pink.next()
            val bN = brown.next()
            val wN = pink.nextWhite()

            // Crisp physical bolt snap
            val snap = wN * exp(-sec * 380.0) * 0.55

            // Tight ionized pressure crack (2600 -> 520 Hz)
            crackSvf.process(pN * 0.8 + wN * 0.25, 520.0 + 2080.0 * exp(-sec * 42.0), damping = 0.46)
            val airCrack = crackSvf.band() * exp(-sec * 28.0) * 1.10

            // Punchy mid-bass recoil (210 -> 72 Hz)
            val recoilFreq = 72.0 + 138.0 * exp(-sec * 74.0)
            recoilPhase += 2.0 * PI * recoilFreq / SAMPLE_RATE
            val recoil = (sin(recoilPhase) * 0.70 + sin(2.0 * recoilPhase) * 0.28 + sin(3.0 * recoilPhase) * 0.12) *
                exp(-sec * 26.0) * 1.02

            // Warm damped magnetic coil bite (low-frequency, never whistling)
            val coilFreq = 185.0 + 115.0 * exp(-sec * 48.0)
            coilPhase += 2.0 * PI * coilFreq / SAMPLE_RATE
            val coil = tanh(sin(coilPhase) * 1.7) * exp(-sec * 25.0) * 0.28

            // Smooth 4-pole acoustic discharge tail
            val tail = bodyLp4.process(bN * 0.75 + pN * 0.35, 320.0 + 1350.0 * exp(-sec * 24.0)) *
                exp(-sec * 18.0) * 0.82

            buf[i] = (snap + airCrack + recoil + coil + tail) * envelope(i, count, 14)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.24, damping = 0.42), targetPeak = 0.90, drive = 1.65)
    }

    fun synthSpreadBlaster(): ShortArray {
        // Heavy flak / combat scattergun (~0.26s):
        // Wide explosive crack + deep recoil boom + 4-pole blast roar + discrete pellet/shell scatter bursts
        val count = (SAMPLE_RATE * 0.26f).toInt()
        val buf = DoubleArray(count)
        val pink = PinkNoise(3131)
        val brown = BrownNoise(3132)
        val roarLp4 = LowPassCascade4()
        val crackSvf = StateVariableFilter()
        val scatter = renderMicroBursts(
            totalSamples = count,
            seed = 3139,
            burstCount = 12,
            startSec = 0.008,
            endSec = 0.095,
            minFreq = 1100.0,
            maxFreq = 3200.0,
            minDurSec = 0.003,
            maxDurSec = 0.009,
            damping = 0.50
        )
        var boomPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val pN = pink.next()
            val bN = brown.next()
            val wN = pink.nextWhite()

            crackSvf.process(wN * 0.6 + pN * 0.5, 2100.0, damping = 0.55)
            val blastCrack = crackSvf.band() * exp(-sec * 65.0) * 1.05

            val boomFreq = 52.0 + 123.0 * exp(-sec * 44.0)
            boomPhase += 2.0 * PI * boomFreq / SAMPLE_RATE
            val boom = (sin(boomPhase) * 0.70 + sin(2.0 * boomPhase) * 0.30 + sin(3.0 * boomPhase) * 0.14) *
                exp(-sec * 17.0) * 1.12

            val roarCut = 220.0 + 1900.0 * exp(-sec * 18.0)
            val roar = roarLp4.process(bN * 0.75 + pN * 0.45, roarCut, damping = 0.78) * exp(-sec * 13.0) * 1.05

            buf[i] = (blastCrack + boom + roar + scatter[i] * 0.68) * envelope(i, count, 16)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.26, damping = 0.38), targetPeak = 0.91, drive = 1.70)
    }

    fun synthRailgun(): ShortArray {
        // Hypervelocity electromagnetic railgun (~0.50s):
        // Thunderous supersonic whip-crack + massive coil discharge thump + metallic rail ring + hangar echo tail
        val count = (SAMPLE_RATE * 0.50f).toInt()
        val buf = DoubleArray(count)
        val pink = PinkNoise(7007)
        val brown = BrownNoise(7008)
        val crackSvf = StateVariableFilter()
        val bodyLp4 = LowPassCascade4()
        var subPhase = 0.0
        var r1 = 0.0
        var r2 = 0.0
        var r3 = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val pN = pink.next()
            val bN = brown.next()
            val wN = pink.nextWhite()

            // Thunderous supersonic whip-crack
            crackSvf.process(wN * 0.65 + pN * 0.55, 1400.0 + 2600.0 * exp(-sec * 85.0), damping = 0.48)
            val whipCrack = (crackSvf.band() * 0.95 + wN * exp(-sec * 220.0) * 0.55) * exp(-sec * 22.0) * 1.18

            // Massive coil discharge thump (155 -> 36 Hz)
            val subFreq = 36.0 + 119.0 * exp(-sec * 22.0)
            subPhase += 2.0 * PI * subFreq / SAMPLE_RATE
            val thump = (sin(subPhase) * 0.70 + sin(2.0 * subPhase) * 0.28 + sin(3.0 * subPhase) * 0.14) *
                exp(-sec * 8.5) * 1.05

            // 4-pole rolling thunder tail
            val body = bodyLp4.process(bN * 0.75 + pN * 0.45, 190.0 + 2200.0 * exp(-sec * 9.5), damping = 0.76) *
                exp(-sec * 6.8) * 0.95

            // Damped metallic rail ring (1.0, 1.58, 2.31)
            r1 += 2.0 * PI * 610.0 / SAMPLE_RATE
            r2 += 2.0 * PI * (610.0 * 1.58) / SAMPLE_RATE
            r3 += 2.0 * PI * (610.0 * 2.31) / SAMPLE_RATE
            val ring = (sin(r1) * 0.55 + sin(r2) * 0.30 + sin(r3) * 0.15) * exp(-sec * 11.0) * 0.24

            buf[i] = (whipCrack + thump + body + ring) * envelope(i, count, 14)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.32, damping = 0.34), targetPeak = 0.92, drive = 1.72)
    }

    fun synthMissileWhoosh(): ShortArray {
        // Rocket launch (~0.36s):
        // Launch-tube pneumatic THOOM + roaring turbulent rocket afterburner plume + flame flutter
        val count = (SAMPLE_RATE * 0.36f).toInt()
        val buf = DoubleArray(count)
        val pink = PinkNoise(2323)
        val brown = BrownNoise(2324)
        val plumeLp4 = LowPassCascade4()
        val hissSvf = StateVariableFilter()
        val crackle = renderMicroBursts(
            totalSamples = count,
            seed = 2329,
            burstCount = 14,
            startSec = 0.03,
            endSec = 0.30,
            minFreq = 900.0,
            maxFreq = 2600.0,
            minDurSec = 0.004,
            maxDurSec = 0.011,
            damping = 0.52
        )
        var thoomPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val t = i.toDouble() / count
            val pN = pink.next()
            val bN = brown.next()

            // Launch tube pneumatic THOOM (190 -> 62 Hz)
            val thoomFreq = 62.0 + 128.0 * exp(-sec * 52.0)
            thoomPhase += 2.0 * PI * thoomFreq / SAMPLE_RATE
            val thoom = (sin(thoomPhase) * 0.72 + sin(2.0 * thoomPhase) * 0.26) * exp(-sec * 24.0) * 0.88

            // Roaring afterburner plume sweeping through Doppler bandpass
            val plumeEnv = (1.0 - exp(-sec * 36.0)) * exp(-sec * 5.2)
            val lpCut = 260.0 + 780.0 * sin(minOf(1.0, t * 1.3) * PI * 0.5)
            val plumeLow = plumeLp4.process(bN * 0.85 + pN * 0.35, lpCut, damping = 0.74)
            hissSvf.process(pN, 820.0 + 1450.0 * (1.0 - t * 0.45), damping = 0.55)
            val plume = (plumeLow * 0.90 + hissSvf.band() * 0.65) * plumeEnv * 1.25

            buf[i] = (thoom + plume + crackle[i] * 0.45) * envelope(i, count, 28)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.24, damping = 0.38), targetPeak = 0.88, drive = 1.55)
    }

    fun synthEnemyZap(): ShortArray {
        // Distant enemy flak/plasma pop (~0.11s) - grounded, distinct, never shrill
        val count = (SAMPLE_RATE * 0.11f).toInt()
        val buf = DoubleArray(count)
        val pink = PinkNoise(404)
        val brown = BrownNoise(405)
        val svf = StateVariableFilter()
        val lp4 = LowPassCascade4()
        var bodyPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val pN = pink.next()
            val bN = brown.next()

            svf.process(pN, 480.0 + 1150.0 * exp(-sec * 48.0), damping = 0.54)
            val pop = svf.band() * exp(-sec * 34.0) * 0.95

            val bodyFreq = 95.0 + 160.0 * exp(-sec * 70.0)
            bodyPhase += 2.0 * PI * bodyFreq / SAMPLE_RATE
            val body = (sin(bodyPhase) * 0.72 + sin(2.0 * bodyPhase) * 0.24) * exp(-sec * 36.0) * 0.78

            val tail = lp4.process(bN, 420.0, damping = 0.75) * exp(-sec * 24.0) * 0.45
            buf[i] = (pop + body + tail) * envelope(i, count, 18)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.18, damping = 0.45), targetPeak = 0.80, drive = 1.45)
    }

    // =========================================================================
    // REALISTIC IMPACT & EXPLOSION SOUNDS
    // =========================================================================

    fun synthRicochetPing(): ShortArray {
        // Metallic armor impact thud + damped steel modes + short spark burst (~0.12s)
        val count = (SAMPLE_RATE * 0.12f).toInt()
        val buf = DoubleArray(count)
        val pink = PinkNoise(555)
        val svf = StateVariableFilter()
        var thudPhase = 0.0
        val baseMetal = 740.0
        val ratios = doubleArrayOf(1.0, 1.41, 2.17, 2.83)
        val metalPhases = DoubleArray(ratios.size)

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val wN = pink.nextWhite()

            val thudFreq = 86.0 + 125.0 * exp(-sec * 82.0)
            thudPhase += 2.0 * PI * thudFreq / SAMPLE_RATE
            val thud = (sin(thudPhase) * 0.72 + sin(2.0 * thudPhase) * 0.25) * exp(-sec * 42.0) * 0.82

            var metal = 0.0
            for (k in ratios.indices) {
                metalPhases[k] += 2.0 * PI * (baseMetal * ratios[k]) / SAMPLE_RATE
                metal += sin(metalPhases[k]) * exp(-sec * (20.0 + k * 8.0)) * (0.36 / (k + 1))
            }

            svf.process(wN, 2800.0, damping = 0.62)
            val spark = svf.band() * exp(-sec * 120.0) * 0.55

            buf[i] = (thud + metal + spark) * envelope(i, count, 14)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.16, damping = 0.42), targetPeak = 0.82, drive = 1.45)
    }

    fun synthBunkerCrunch(): ShortArray {
        // Concrete / composite fracture crack + falling debris crumble (~0.11s)
        val count = (SAMPLE_RATE * 0.11f).toInt()
        val buf = DoubleArray(count)
        val pink = PinkNoise(5151)
        val brown = BrownNoise(5152)
        val lp4 = LowPassCascade4()
        val crumble = renderMicroBursts(
            totalSamples = count,
            seed = 5159,
            burstCount = 8,
            startSec = 0.005,
            endSec = 0.085,
            minFreq = 700.0,
            maxFreq = 2200.0,
            minDurSec = 0.003,
            maxDurSec = 0.009,
            damping = 0.56
        )
        var impactPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val bN = brown.next()
            val pN = pink.next()

            val freq = 75.0 + 135.0 * exp(-sec * 92.0)
            impactPhase += 2.0 * PI * freq / SAMPLE_RATE
            val thump = (sin(impactPhase) * 0.70 + sin(2.0 * impactPhase) * 0.25) * exp(-sec * 44.0) * 0.82

            val dust = lp4.process(bN * 0.7 + pN * 0.35, 380.0 + 1200.0 * exp(-sec * 35.0)) * exp(-sec * 28.0) * 0.75
            buf[i] = (thump + dust + crumble[i] * 0.80) * envelope(i, count, 14)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.18, damping = 0.45), targetPeak = 0.82, drive = 1.50)
    }

    fun synthShotClash(): ShortArray {
        // Crisp plasma arc discharge snap + spark crackle (~0.12s)
        val count = (SAMPLE_RATE * 0.12f).toInt()
        val buf = DoubleArray(count)
        val pink = PinkNoise(1717)
        val svf = StateVariableFilter()
        val sparks = renderMicroBursts(
            totalSamples = count,
            seed = 1719,
            burstCount = 7,
            startSec = 0.0,
            endSec = 0.08,
            minFreq = 1400.0,
            maxFreq = 3400.0,
            minDurSec = 0.003,
            maxDurSec = 0.008,
            damping = 0.45
        )
        var arcPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val pN = pink.next()
            val f = 360.0 + 1350.0 * exp(-sec * 65.0)
            arcPhase += 2.0 * PI * f / SAMPLE_RATE
            val snap = tanh(sin(arcPhase) * 2.0) * exp(-sec * 45.0) * 0.48
            svf.process(pN, 2200.0, damping = 0.50)
            buf[i] = (snap + svf.band() * exp(-sec * 35.0) * 0.65 + sparks[i] * 0.85) * envelope(i, count, 12)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.18, damping = 0.42), targetPeak = 0.84, drive = 1.50)
    }

    fun synthClassicInvaderKill(): ShortArray {
        // Realistic aerial fighter explosion (~0.58s):
        // Instant acoustic shockwave crack + chest thump (155->48Hz) + sub concussion (90->34Hz)
        // + 4-pole (24dB/oct) sweeping fireball roar (1600->130Hz) + discrete shrapnel micro-bursts + rolling reverb
        val count = (SAMPLE_RATE * 0.58f).toInt()
        val buf = DoubleArray(count)
        val pink = PinkNoise(7878)
        val brown = BrownNoise(7879)
        val crackSvf = StateVariableFilter()
        val fireLp4 = LowPassCascade4()
        val shrapnel = renderMicroBursts(
            totalSamples = count,
            seed = 7888,
            burstCount = 18,
            startSec = 0.015,
            endSec = 0.42,
            minFreq = 850.0,
            maxFreq = 3100.0,
            minDurSec = 0.004,
            maxDurSec = 0.012,
            damping = 0.48
        )
        var chestPhase = 0.0
        var subPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val pN = pink.next()
            val bN = brown.next()
            val wN = pink.nextWhite()

            // Initial acoustic pressure crack (800-2400 Hz)
            crackSvf.process(pN * 0.7 + wN * 0.35, 800.0 + 1600.0 * exp(-sec * 85.0), damping = 0.52)
            val crack = crackSvf.band() * exp(-sec * 52.0) * 1.15

            // Phone-audible chest thump (155 -> 48 Hz + harmonics)
            val chestFreq = 48.0 + 107.0 * exp(-sec * 26.0)
            chestPhase += 2.0 * PI * chestFreq / SAMPLE_RATE
            val chest = (sin(chestPhase) * 0.66 + sin(2.0 * chestPhase) * 0.28 + sin(3.0 * chestPhase) * 0.14) *
                exp(-sec * 11.5) * 0.92

            // Deep sub concussion (90 -> 34 Hz)
            val subFreq = 34.0 + 56.0 * exp(-sec * 18.0)
            subPhase += 2.0 * PI * subFreq / SAMPLE_RATE
            val sub = sin(subPhase) * exp(-sec * 6.5) * 0.65

            // Thick 4-pole sweeping fireball roar (1600 -> 130 Hz) with organic flame flicker
            val flameMod = 0.86 + 0.14 * sin(sec * 29.0 + bN * 1.5)
            val fireCut = 130.0 + 1470.0 * exp(-sec * 7.2)
            val fireball = fireLp4.process(bN * 0.78 + pN * 0.35, fireCut, damping = 0.78) *
                exp(-sec * 4.8) * flameMod * 1.35

            buf[i] = (crack + chest + sub + fireball + shrapnel[i] * 0.58) * envelope(i, count, 16)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.30, damping = 0.34), targetPeak = 0.92, drive = 1.70)
    }

    fun synthUfoCrash(): ShortArray {
        // Heavy cruiser detonation (~1.05s):
        // Tearing metallic hull groan + double fuel-cell detonations (0.00s & 0.18s) + 4-pole fireball + raining debris
        val count = (SAMPLE_RATE * 1.05f).toInt()
        val buf = DoubleArray(count)
        val pink = PinkNoise(3003)
        val brown = BrownNoise(3004)
        val crackSvf = StateVariableFilter()
        val fireLp4 = LowPassCascade4()
        val hullSvf = StateVariableFilter()
        val debris = renderMicroBursts(
            totalSamples = count,
            seed = 3009,
            burstCount = 26,
            startSec = 0.03,
            endSec = 0.88,
            minFreq = 750.0,
            maxFreq = 2900.0,
            minDurSec = 0.004,
            maxDurSec = 0.014,
            damping = 0.46
        )
        var subPhase1 = 0.0
        var subPhase2 = 0.0
        var groanPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val pN = pink.next()
            val bN = brown.next()
            val wN = pink.nextWhite()

            // Primary shockwave crack
            crackSvf.process(pN * 0.75 + wN * 0.3, 1900.0, damping = 0.54)
            val crack = crackSvf.band() * exp(-sec * 46.0) * 1.05

            // Primary fuel cell blast
            val f1 = 30.0 + 115.0 * exp(-sec * 16.0)
            subPhase1 += 2.0 * PI * f1 / SAMPLE_RATE
            val blast1 = (sin(subPhase1) * 0.70 + sin(2.0 * subPhase1) * 0.28) * exp(-sec * 5.2) * 0.92

            // Secondary rupture at 0.18s
            val t2 = (sec - 0.18).coerceAtLeast(0.0)
            val f2 = 34.0 + 120.0 * exp(-t2 * 17.0)
            subPhase2 += 2.0 * PI * f2 / SAMPLE_RATE
            val secEnv = if (sec >= 0.18) (1.0 - exp(-t2 * 85.0)) * exp(-t2 * 5.6) else 0.0
            val blast2 = (sin(subPhase2) * 0.68 + sin(2.0 * subPhase2) * 0.28) * secEnv * 0.85

            // Tearing metallic hull groan (0.04s - 0.40s)
            groanPhase += 2.0 * PI * (115.0 - 45.0 * sec) / SAMPLE_RATE
            hullSvf.process(tanh(sin(groanPhase) * 2.2) * 0.5 + bN * 0.5, 420.0, damping = 0.45)
            val groan = hullSvf.band() * exp(-sec * 4.5) * 0.38

            // Thick 4-pole rolling fireball
            val fireCut = (120.0 + 1650.0 * exp(-sec * 4.5) + 1100.0 * secEnv).coerceIn(120.0, 2800.0)
            val fireball = fireLp4.process(bN * 0.80 + pN * 0.32, fireCut, damping = 0.78) *
                (exp(-sec * 3.2) * 1.10 + secEnv * 0.75)

            buf[i] = (crack + blast1 + blast2 + groan + fireball + debris[i] * 0.62) * envelope(i, count, 20)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.32, damping = 0.32), targetPeak = 0.93, drive = 1.68)
    }

    fun synthClassicPlayerExplosion(): ShortArray {
        // Visceral close-range cockpit/hull destruction (~0.95s):
        // Violent shockwave crack + deep bass impact + tearing steel crunch + 4-pole fireball + sparking electronics
        val count = (SAMPLE_RATE * 0.95f).toInt()
        val buf = DoubleArray(count)
        val pink = PinkNoise(1979)
        val brown = BrownNoise(1981)
        val crackSvf = StateVariableFilter()
        val fireLp4 = LowPassCascade4()
        val sparks = renderMicroBursts(
            totalSamples = count,
            seed = 1989,
            burstCount = 24,
            startSec = 0.02,
            endSec = 0.78,
            minFreq = 900.0,
            maxFreq = 3350.0,
            minDurSec = 0.003,
            maxDurSec = 0.011,
            damping = 0.44
        )
        var chestPhase = 0.0
        var subPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val pN = pink.next()
            val bN = brown.next()
            val wN = pink.nextWhite()

            // Violent close-range shockwave crack
            crackSvf.process(pN * 0.7 + wN * 0.4, 1050.0 + 1950.0 * exp(-sec * 65.0), damping = 0.50)
            val shockCrack = crackSvf.band() * exp(-sec * 38.0) * 1.20

            // Chest-rattling impact + deep sub wave
            val chestFreq = 44.0 + 125.0 * exp(-sec * 22.0)
            chestPhase += 2.0 * PI * chestFreq / SAMPLE_RATE
            val chest = (sin(chestPhase) * 0.68 + sin(2.0 * chestPhase) * 0.28 + sin(3.0 * chestPhase) * 0.14) *
                exp(-sec * 8.0) * 1.02

            val subFreq = 26.0 + 68.0 * exp(-sec * 12.0)
            subPhase += 2.0 * PI * subFreq / SAMPLE_RATE
            val sub = sin(subPhase) * exp(-sec * 4.2) * 0.72

            // Thick 4-pole rolling fireball
            val fireCut = 115.0 + 1850.0 * exp(-sec * 4.2)
            val flameMod = 0.85 + 0.15 * sin(sec * 23.0 + bN * 1.8)
            val fireball = fireLp4.process(bN * 0.82 + pN * 0.34, fireCut, damping = 0.78) *
                exp(-sec * 3.1) * flameMod * 1.38

            buf[i] = (shockCrack + chest + sub + fireball + sparks[i] * 0.65) * envelope(i, count, 18)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.32, damping = 0.32), targetPeak = 0.94, drive = 1.72)
    }

    fun synthBossDetonation(): ShortArray {
        // Capital ship chain-detonation (~1.85s):
        // 4 escalating internal hull ruptures (0.00s, 0.24s, 0.50s, 0.74s)
        // culminating in massive reactor detonation (0.78s..1.85s) with sub drop, 4-pole fireball & wide debris shower
        val count = (SAMPLE_RATE * 1.85f).toInt()
        val buf = DoubleArray(count)
        val pink = PinkNoise(7777)
        val brown = BrownNoise(7778)
        val crackSvf = StateVariableFilter()
        val fireLp4 = LowPassCascade4()
        val debris = renderMicroBursts(
            totalSamples = count,
            seed = 7788,
            burstCount = 42,
            startSec = 0.04,
            endSec = 1.62,
            minFreq = 700.0,
            maxFreq = 3200.0,
            minDurSec = 0.004,
            maxDurSec = 0.014,
            damping = 0.46
        )

        val blastStarts = doubleArrayOf(0.00, 0.24, 0.50, 0.74, 0.79)
        val blastWeights = doubleArrayOf(0.52, 0.66, 0.82, 0.94, 1.35)
        val blastDecays = doubleArrayOf(11.5, 10.0, 8.8, 7.2, 2.2)
        val blastPhases = DoubleArray(blastStarts.size)

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val pN = pink.next()
            val bN = brown.next()
            val wN = pink.nextWhite()

            var subMix = 0.0
            var fireEnergy = 0.0
            var snapEnergy = 0.0
            for (b in blastStarts.indices) {
                if (sec >= blastStarts[b]) {
                    val dtB = sec - blastStarts[b]
                    val env = (1.0 - exp(-dtB * 90.0)) * exp(-dtB * blastDecays[b])
                    val isFinal = b == blastStarts.lastIndex
                    val startFreq = if (isFinal) 125.0 else 160.0
                    val endFreq = if (isFinal) 26.0 else 42.0
                    val f = endFreq + (startFreq - endFreq) * exp(-dtB * (if (isFinal) 9.5 else 22.0))
                    blastPhases[b] += 2.0 * PI * f / SAMPLE_RATE
                    val wave = sin(blastPhases[b]) * 0.68 +
                        sin(2.0 * blastPhases[b]) * 0.28 +
                        sin(3.0 * blastPhases[b]) * 0.14
                    subMix += wave * env * blastWeights[b]
                    fireEnergy += env * blastWeights[b]
                    snapEnergy += exp(-dtB * 48.0) * blastWeights[b]
                }
            }

            crackSvf.process(pN * 0.7 + wN * 0.35, 1750.0, damping = 0.52)
            val cracks = crackSvf.band() * snapEnergy * 0.68

            val fireCut = (115.0 + 1850.0 * (fireEnergy.coerceAtMost(1.6) / 1.6)).coerceIn(115.0, 2400.0)
            val fireball = fireLp4.process(bN * 0.82 + pN * 0.34, fireCut, damping = 0.78) *
                fireEnergy * 0.96

            buf[i] = (subMix * 0.76 + cracks + fireball + debris[i] * 0.60) * envelope(i, count, 22)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.36, damping = 0.30), targetPeak = 0.95, drive = 1.68)
    }

    // =========================================================================
    // SUPPORTING ARCADE & UI SYNTHS
    // =========================================================================

    fun synthClassicMarchBass(durationSec: Float = 0.13f, freq: Float): ShortArray {
        val count = (SAMPLE_RATE * durationSec).toInt().coerceAtLeast(1)
        val buf = DoubleArray(count)
        var p = 0.0
        var lp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val pitchEnv = freq * (1.0 + 0.22 * exp(-22.0 * t))
            p += 2.0 * PI * pitchEnv / SAMPLE_RATE
            val osc = sin(p) * 0.56 +
                sin(2.0 * p) * 0.36 +
                sin(3.0 * p) * 0.22 +
                sin(4.0 * p) * 0.12
            val cutoff = 0.14 + 0.48 * exp(-9.5 * t)
            lp += cutoff * (osc - lp)
            buf[i] = lp * envelope(i, count, 64) * exp(-4.2 * t)
        }
        return removeDcAndNormalize(buf, targetPeak = 0.88, drive = 1.45, applyDcBlock = false)
    }

    fun synthSeamlessUfoLoop(): ShortArray {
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
        return removeDcAndNormalize(buf, targetPeak = 0.78, drive = 1.25, applyDcBlock = false)
    }

    fun synthCrystallinePing(durationSec: Float, f1: Float, f2: Float, peak: Float): ShortArray {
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
        return removeDcAndNormalize(addEcho(buf, 0.03f, 0.25), targetPeak = peak.toDouble(), drive = 1.25)
    }

    fun synthShieldShatter(): ShortArray {
        val count = (SAMPLE_RATE * 0.32f).toInt()
        val buf = DoubleArray(count)
        val freqs = doubleArrayOf(1480.0, 1174.66, 880.0, 587.33)
        val phases = DoubleArray(freqs.size)
        val noise = PinkNoise(9191)
        val svf = StateVariableFilter()
        for (i in 0 until count) {
            val t = i.toDouble() / count
            var chord = 0.0
            for (k in freqs.indices) {
                val f = freqs[k] * (1.0 - 0.35 * t)
                phases[k] += 2.0 * PI * f / SAMPLE_RATE
                chord += sin(phases[k]) * 0.25
            }
            val white = noise.nextWhite()
            svf.process(white, 2800.0 * (1.0 - t * 0.7) + 300.0, damping = 0.60)
            buf[i] = (chord * exp(-4.0 * t) + (svf.band() * 0.65 + svf.high() * 0.35) * exp(-6.0 * t) * 0.7) *
                envelope(i, count, 48)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.24, damping = 0.42), targetPeak = 0.84, drive = 1.35)
    }

    fun synthPhaseDash(): ShortArray {
        val count = (SAMPLE_RATE * 0.16f).toInt()
        val buf = DoubleArray(count)
        val noise = PinkNoise(1212)
        val svf = StateVariableFilter()
        var p1 = 0.0
        var p2 = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val f = 320.0 + 960.0 * t * t
            p1 += 2.0 * PI * f / SAMPLE_RATE
            p2 += 2.0 * PI * (f * 1.498) / SAMPLE_RATE
            val pink = noise.next()
            svf.process(pink, 600.0 + 1800.0 * t, damping = 0.55)
            buf[i] = (sin(p1) * 0.45 + sin(p2) * 0.30 + svf.band() * 0.65) * envelope(i, count, 110) * exp(-4.5 * t)
        }
        return removeDcAndNormalize(buf, targetPeak = 0.78, drive = 1.30)
    }

    fun synthEmpNova(): ShortArray {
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
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.28, damping = 0.36), targetPeak = 0.90, drive = 1.40)
    }

    fun synthHarmonicArpeggio(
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
        return removeDcAndNormalize(processed, targetPeak = peak.toDouble(), drive = 1.28)
    }

    fun synthExtraLifeFanfare(): ShortArray {
        val notes = floatArrayOf(523.25f, 659.25f, 783.99f, 1046.50f, 1318.51f, 1567.98f)
        return synthHarmonicArpeggio(notes, 0.072f, 0.86f, echo = true)
    }

    fun synthNewRecordFanfare(): ShortArray {
        val notes = floatArrayOf(523.25f, 659.25f, 783.99f, 987.77f, 1046.50f, 783.99f, 1046.50f)
        return synthHarmonicArpeggio(notes, 0.088f, 0.88f, echo = true)
    }

    fun synthBossBrassAlarm(): ShortArray {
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
        return removeDcAndNormalize(addEcho(buf, 0.07f, 0.24), targetPeak = 0.84, drive = 1.38)
    }

    fun synthBossLaserBeam(): ShortArray {
        val count = (SAMPLE_RATE * 0.48f).toInt()
        val buf = DoubleArray(count)
        val noise = PinkNoise(5555)
        val lp4 = LowPassCascade4()
        var p1 = 0.0
        var p2 = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = 110.0 + 80.0 * sin(t * 20.0)
            p1 += 2.0 * PI * freq / SAMPLE_RATE
            p2 += 2.0 * PI * (freq * 2.01) / SAMPLE_RATE
            val pink = noise.next()
            val beam = lp4.process(pink, 1200.0 + 500.0 * sin(t * 14.0), damping = 0.65)
            val env = sin(PI * t) * 0.9 + 0.1
            buf[i] = (sin(p1) * 0.45 + sin(p2) * 0.25 + beam * 0.60) * env * envelope(i, count, 150)
        }
        return removeDcAndNormalize(buf, targetPeak = 0.86, drive = 1.40)
    }
}

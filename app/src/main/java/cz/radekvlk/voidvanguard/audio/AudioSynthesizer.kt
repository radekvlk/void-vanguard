package cz.radekvlk.voidvanguard.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/**
 * Pure-Kotlin procedural DSP synthesizer (zero Android dependencies, JVM-testable).
 * Ports the approved "Návrh 1: Stylizovaný herní (Modern Arcade)" sound engine (44.1 kHz, 16-bit PCM)
 * across all 27 game sound effects with RMS-mastered limiting.
 */
object AudioSynthesizer {

    const val SAMPLE_RATE = 44100

    enum class ArcadeWave {
        SQUARE,
        SAW,
        BELL
    }

    private class Mulberry32(seed: Int) {
        private var state: UInt = seed.toUInt()

        fun nextDouble(): Double {
            state += 0x6D2B79F5u
            var t = state
            t = (t xor (t shr 15)) * (t or 1u)
            t = t xor (t + ((t xor (t shr 7)) * (t or 61u)))
            return ((t xor (t shr 14)).toDouble()) / 4294967296.0
        }
    }

    private class PinkNoise(seed: Int) {
        private val rng = Mulberry32(seed)
        private var b0 = 0.0
        private var b1 = 0.0
        private var b2 = 0.0
        private var b3 = 0.0
        private var b4 = 0.0
        private var b5 = 0.0
        private var b6 = 0.0

        fun white(): Double = rng.nextDouble() * 2.0 - 1.0

        fun pink(): Double {
            val w = white()
            b0 = 0.99886 * b0 + w * 0.0555179
            b1 = 0.99332 * b1 + w * 0.0750759
            b2 = 0.96900 * b2 + w * 0.1538520
            b3 = 0.86650 * b3 + w * 0.3104856
            b4 = 0.55000 * b4 + w * 0.5329522
            b5 = -0.7616 * b5 - w * 0.0168980
            val p = b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362
            b6 = w * 0.115926
            return (p * 0.14).coerceIn(-1.0, 1.0)
        }
    }

    private class StateVariableFilter {
        var low = 0.0
            private set
        var band = 0.0
            private set
        var high = 0.0
            private set

        fun process(input: Double, cutoffHz: Double, damping: Double = 0.72): Double {
            val clamped = cutoffHz.coerceIn(25.0, 18500.0)
            val f = (2.0 * sin(PI * clamped / SAMPLE_RATE)).coerceIn(0.0005, 0.43)
            val q = damping.coerceIn(0.14, 1.9)
            low += f * band
            high = input - low - q * band
            band += f * high
            return low
        }
    }

    private fun softSquare(phase: Double): Double = tanh(sin(phase) * 3.4)

    private fun sawWave(phase: Double): Double {
        val raw = (phase / (2.0 * PI)) % 1.0
        val frac = if (raw < 0.0) raw + 1.0 else raw
        return 2.0 * frac - 1.0
    }

    private fun edgeEnv(i: Int, n: Int, att: Int = 32, relFrac: Double = 0.88): Double {
        val a = if (i < att && att > 0) i.toDouble() / att else 1.0
        val rs = (n * relFrac).toInt()
        val r = if (i > rs && n > rs) (n - i).toDouble() / (n - rs) else 1.0
        return a * r
    }

    private fun addAcousticSpace(
        buf: DoubleArray,
        wet: Double = 0.25,
        dampBase: Double = 0.42
    ): DoubleArray {
        val tapsMs = doubleArrayOf(8.0, 15.0, 27.0, 41.0, 61.0, 83.0, 109.0, 139.0)
        val gains = doubleArrayOf(0.54, -0.46, 0.39, -0.33, 0.27, -0.22, 0.17, -0.12)
        val out = buf.copyOf()
        for (t in tapsMs.indices) {
            val delay = ((SAMPLE_RATE * tapsMs[t]) / 1000.0).toInt().coerceAtLeast(1)
            val g = wet * gains[t]
            val lpCoef = (dampBase - t * 0.032).coerceAtLeast(0.10)
            var lp = 0.0
            for (i in delay until out.size) {
                val src = buf[i - delay]
                lp += lpCoef * (src - lp)
                out[i] += lp * g
            }
        }
        return out
    }

    private fun addEcho(buf: DoubleArray, delaySec: Double, decay: Double): DoubleArray {
        val delay = (SAMPLE_RATE * delaySec).toInt().coerceAtLeast(1)
        val out = buf.copyOf()
        for (i in delay until out.size) {
            out[i] += out[i - delay] * decay
        }
        return out
    }

    private fun masterClip(
        buf: DoubleArray,
        targetRms: Double = 0.30,
        drive: Double = 1.5,
        targetPeak: Double = 0.88,
        dcBlock: Boolean = true
    ): ShortArray {
        val n = buf.size
        val work = DoubleArray(n)
        if (dcBlock) {
            var prevIn = 0.0
            var prevOut = 0.0
            for (i in 0 until n) {
                val x = buf[i]
                val y = x - prevIn + 0.996 * prevOut
                prevIn = x
                prevOut = y
                work[i] = y
            }
        } else {
            val mean = if (n > 0) buf.sum() / n else 0.0
            for (i in 0 until n) {
                work[i] = buf[i] - mean
            }
        }

        var rawMax = 1e-6
        for (i in 0 until n) {
            val a = abs(work[i])
            if (a > rawMax) rawMax = a
        }
        val gate = rawMax * 0.02
        var sumSq = 0.0
        var activeCount = 0
        for (i in 0 until n) {
            if (abs(work[i]) > gate) {
                sumSq += work[i] * work[i]
                activeCount++
            }
        }
        val rms = sqrt(sumSq / activeCount.coerceAtLeast(1))
        val preGain = (targetRms / rms.coerceAtLeast(1e-5)).coerceAtMost(8.0)

        val sat = DoubleArray(n)
        val tanhNorm = tanh(drive)
        for (i in 0 until n) {
            val x = work[i] * preGain
            val asym = x + 0.06 * x * x
            sat[i] = tanh(asym * drive) / tanhNorm
        }

        val attCoef = exp(-1.0 / (0.0004 * SAMPLE_RATE))
        val relCoef = exp(-1.0 / (0.042 * SAMPLE_RATE))
        var env = 0.0
        var postMax = 1e-6
        for (i in 0 until n) {
            val a = abs(sat[i])
            env = if (a > env) attCoef * env + (1.0 - attCoef) * a else relCoef * env + (1.0 - relCoef) * a
            if (env > targetPeak) {
                sat[i] *= targetPeak / env
            }
            val absOut = abs(sat[i])
            if (absOut > postMax) postMax = absOut
        }

        val finalScale = if (postMax > targetPeak) targetPeak / postMax else 1.0
        val out = ShortArray(n)
        for (i in 0 until n) {
            val v = (sat[i] * finalScale).coerceIn(-0.99, 0.99)
            out[i] = (v * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    // =========================================================================
    // NÁVRH 1: STYLIZOVANÝ HERNÍ (MODERN ARCADE) — WEAPONS (6)
    // =========================================================================

    fun synthClassicLaser(): ShortArray {
        val n = (SAMPLE_RATE * 0.22f).toInt()
        val buf = DoubleArray(n)
        var p = 0.0
        var mod = 0.0
        for (i in 0 until n) {
            val sec = i.toDouble() / SAMPLE_RATE
            val f = 220.0 + 1580.0 * exp(-sec * 28.0)
            mod += (2.0 * PI * (f * 1.5)) / SAMPLE_RATE
            p += (2.0 * PI * f) / SAMPLE_RATE
            val laser = sin(p + sin(mod) * 1.9 * exp(-sec * 18.0)) * 0.72 + softSquare(p) * 0.35
            buf[i] = laser * exp(-sec * 15.0) * edgeEnv(i, n, 12, 0.85)
        }
        return masterClip(addEcho(buf, 0.045, 0.22), targetRms = 0.30, drive = 1.5, targetPeak = 0.88)
    }

    fun synthSciFiBlaster(): ShortArray {
        val n = (SAMPLE_RATE * 0.22f).toInt()
        val buf = DoubleArray(n)
        var p1 = 0.0
        var p2 = 0.0
        for (i in 0 until n) {
            val sec = i.toDouble() / SAMPLE_RATE
            val f1 = 280.0 + 1150.0 * exp(-sec * 32.0)
            p1 += (2.0 * PI * f1) / SAMPLE_RATE
            p2 += (2.0 * PI * (f1 * 1.498)) / SAMPLE_RATE
            val gate = if (sec < 0.045 || sec > 0.065) 1.0 else 0.25
            buf[i] = (sawWave(p1) * 0.55 + sin(p2) * 0.45) * gate * exp(-sec * 15.0) * edgeEnv(i, n, 10, 0.86)
        }
        return masterClip(addEcho(buf, 0.04, 0.20), targetRms = 0.28, drive = 1.4, targetPeak = 0.86)
    }

    fun synthSpreadBlaster(): ShortArray {
        val n = (SAMPLE_RATE * 0.34f).toInt()
        val buf = DoubleArray(n)
        val offsets = doubleArrayOf(0.0, 0.028, 0.056)
        val baseFreqs = doubleArrayOf(1320.0, 1680.0, 1040.0)
        val blipLen = (0.14 * SAMPLE_RATE).toInt()
        for (idx in offsets.indices) {
            val s0 = (offsets[idx] * SAMPLE_RATE).toInt()
            var p = 0.0
            val baseF = baseFreqs[idx]
            val limit = min(blipLen, n - s0)
            for (k in 0 until limit) {
                val sec = k.toDouble() / SAMPLE_RATE
                p += (2.0 * PI * (210.0 + baseF * exp(-sec * 30.0))) / SAMPLE_RATE
                buf[s0 + k] += softSquare(p) * exp(-sec * 22.0) * 0.65
            }
        }
        return masterClip(addEcho(buf, 0.05, 0.22), targetRms = 0.28, drive = 1.4, targetPeak = 0.88)
    }

    fun synthRailgun(): ShortArray {
        val n = (SAMPLE_RATE * 0.58f).toInt()
        val buf = DoubleArray(n)
        var p = 0.0
        var lfoP = 0.0
        val nz = PinkNoise(104)
        for (i in 0 until n) {
            val sec = i.toDouble() / SAMPLE_RATE
            if (sec < 0.09) {
                val u = sec / 0.09
                p += (2.0 * PI * (240.0 + 1800.0 * u * u)) / SAMPLE_RATE
                buf[i] = softSquare(p) * 0.55
            } else {
                val dt = sec - 0.09
                p += (2.0 * PI * (140.0 + 1900.0 * exp(-dt * 10.0))) / SAMPLE_RATE
                lfoP += (2.0 * PI * 24.0) / SAMPLE_RATE
                buf[i] = (sawWave(p) * (0.65 + 0.35 * sin(lfoP)) + nz.pink() * 0.45) *
                    exp(-dt * 5.2) * edgeEnv(i, n, 12, 0.86)
            }
        }
        return masterClip(addAcousticSpace(buf, wet = 0.25, dampBase = 0.42), targetRms = 0.34, drive = 1.7, targetPeak = 0.90)
    }

    fun synthMissileWhoosh(): ShortArray {
        val n = (SAMPLE_RATE * 0.45f).toInt()
        val buf = DoubleArray(n)
        val nz = PinkNoise(105)
        val svf = StateVariableFilter()
        var p = 0.0
        var stepHold = 0.0
        for (i in 0 until n) {
            val sec = i.toDouble() / SAMPLE_RATE
            val t = i.toDouble() / n
            if (i % 7 == 0) stepHold = nz.white()
            svf.process(stepHold, 800.0 + 1800.0 * t, 0.55)
            p += (2.0 * PI * (340.0 + 980.0 * t)) / SAMPLE_RATE
            buf[i] = (sin(p) * 0.65 * exp(-sec * 6.0) + svf.band * 0.72 * exp(-sec * 3.8)) *
                edgeEnv(i, n, 24, 0.88)
        }
        return masterClip(addEcho(buf, 0.06, 0.25), targetRms = 0.28, drive = 1.45, targetPeak = 0.88)
    }

    fun synthEnemyZap(): ShortArray {
        val n = (SAMPLE_RATE * 0.14f).toInt()
        val buf = DoubleArray(n)
        var p = 0.0
        for (i in 0 until n) {
            val sec = i.toDouble() / SAMPLE_RATE
            p += (2.0 * PI * (190.0 + 780.0 * exp(-sec * 24.0))) / SAMPLE_RATE
            buf[i] = softSquare(p) * exp(-sec * 16.0) * edgeEnv(i, n, 12, 0.84)
        }
        return masterClip(buf, targetRms = 0.26, drive = 1.35, targetPeak = 0.84)
    }

    // =========================================================================
    // NÁVRH 1: STYLIZOVANÝ HERNÍ — EXPLOSIONS (4)
    // =========================================================================

    fun synthClassicInvaderKill(): ShortArray {
        val n = (SAMPLE_RATE * 0.70f).toInt()
        val buf = DoubleArray(n)
        val nz = PinkNoise(107)
        var hold = 0.0
        var p = 0.0
        for (i in 0 until n) {
            val sec = i.toDouble() / SAMPLE_RATE
            val crushRate = min(26, 4 + (sec * 38.0).toInt())
            if (i % crushRate == 0) hold = nz.white()
            p += (2.0 * PI * (55.0 + 240.0 * exp(-sec * 11.0))) / SAMPLE_RATE
            val sq = softSquare(p) * 0.45 * exp(-sec * 7.5)
            buf[i] = (hold * exp(-sec * 5.2) * 0.88 + sq) * edgeEnv(i, n, 12, 0.88)
        }
        return masterClip(addEcho(buf, 0.065, 0.28), targetRms = 0.36, drive = 1.9, targetPeak = 0.91)
    }

    fun synthUfoCrash(): ShortArray {
        val n = (SAMPLE_RATE * 1.22f).toInt()
        val buf = DoubleArray(n)
        val nz = PinkNoise(108)
        var hold = 0.0
        var p = 0.0
        for (i in 0 until n) {
            val sec = i.toDouble() / SAMPLE_RATE
            val step = 6 + (sec * 20.0).toInt()
            if (i % step == 0) hold = nz.white()
            p += (2.0 * PI * (1100.0 * exp(-sec * 3.5) + 80.0)) / SAMPLE_RATE
            val burst = exp(-sec * 4.0) + if (sec > 0.24) exp(-(sec - 0.24) * 3.2) else 0.0
            buf[i] = (hold * burst * 0.75 + softSquare(p) * 0.35 * exp(-sec * 2.5)) * edgeEnv(i, n, 16, 0.88)
        }
        return masterClip(addEcho(buf, 0.075, 0.30), targetRms = 0.36, drive = 1.8, targetPeak = 0.92)
    }

    fun synthClassicPlayerExplosion(): ShortArray {
        val n = (SAMPLE_RATE * 1.02f).toInt()
        val buf = DoubleArray(n)
        val nz = PinkNoise(109)
        var hold = 0.0
        var p = 0.0
        for (i in 0 until n) {
            val sec = i.toDouble() / SAMPLE_RATE
            val step = 5 + (sec * 24.0).toInt()
            if (i % step == 0) hold = nz.white()
            p += (2.0 * PI * (240.0 * exp(-sec * 4.5) + 48.0)) / SAMPLE_RATE
            buf[i] = (hold * exp(-sec * 3.8) * 0.85 + sawWave(p) * 0.48 * exp(-sec * 3.2)) *
                edgeEnv(i, n, 14, 0.88)
        }
        return masterClip(addEcho(buf, 0.08, 0.28), targetRms = 0.38, drive = 1.9, targetPeak = 0.93)
    }

    fun synthBossDetonation(): ShortArray {
        val n = (SAMPLE_RATE * 2.05f).toInt()
        val buf = DoubleArray(n)
        val nz = PinkNoise(110)
        val times = doubleArrayOf(0.00, 0.24, 0.48, 0.72, 0.96)
        var hold = 0.0
        var p = 0.0
        for (i in 0 until n) {
            val sec = i.toDouble() / SAMPLE_RATE
            val step = 5 + (sec * 16.0).toInt()
            if (i % step == 0) hold = nz.white()
            var e = 0.0
            for (idx in times.indices) {
                val ts = times[idx]
                if (sec >= ts) {
                    val dec = if (idx == 4) 2.1 else 6.8
                    e += exp(-(sec - ts) * dec) * (0.6 + idx * 0.16)
                }
            }
            p += (2.0 * PI * (340.0 * exp(-sec * 1.4) + 52.0)) / SAMPLE_RATE
            buf[i] = (hold * e * 0.78 + softSquare(p) * e * 0.35) * edgeEnv(i, n, 18, 0.88)
        }
        return masterClip(addEcho(buf, 0.09, 0.32), targetRms = 0.38, drive = 1.9, targetPeak = 0.94)
    }

    // =========================================================================
    // NÁVRH 1: STYLIZOVANÝ HERNÍ — IMPACTS & SHIELDS (5)
    // =========================================================================

    fun synthRicochetPing(): ShortArray {
        val n = (SAMPLE_RATE * 0.18f).toInt()
        val buf = DoubleArray(n)
        var p = 0.0
        for (i in 0 until n) {
            val sec = i.toDouble() / SAMPLE_RATE
            p += (2.0 * PI * (if (sec < 0.03) 1850.0 else 2400.0)) / SAMPLE_RATE
            buf[i] = softSquare(p) * exp(-sec * 36.0) * edgeEnv(i, n, 8, 0.84)
        }
        return masterClip(buf, targetRms = 0.25, drive = 1.3, targetPeak = 0.82)
    }

    fun synthBunkerCrunch(): ShortArray {
        val n = (SAMPLE_RATE * 0.16f).toInt()
        val buf = DoubleArray(n)
        val nz = PinkNoise(112)
        var hold = 0.0
        for (i in 0 until n) {
            val sec = i.toDouble() / SAMPLE_RATE
            if (i % 14 == 0) hold = nz.white()
            buf[i] = hold * exp(-sec * 34.0) * edgeEnv(i, n, 8, 0.85)
        }
        return masterClip(buf, targetRms = 0.28, drive = 1.5, targetPeak = 0.84)
    }

    fun synthShieldBlock(): ShortArray {
        val n = (SAMPLE_RATE * 0.16f).toInt()
        val buf = DoubleArray(n)
        var p = 0.0
        for (i in 0 until n) {
            val sec = i.toDouble() / SAMPLE_RATE
            val f = 720.0 + 680.0 * sin(sec * 85.0) * exp(-sec * 12.0)
            p += (2.0 * PI * f) / SAMPLE_RATE
            buf[i] = sin(p) * exp(-sec * 20.0) * edgeEnv(i, n, 14, 0.86)
        }
        return masterClip(addEcho(buf, 0.035, 0.25), targetRms = 0.24, drive = 1.3, targetPeak = 0.82)
    }

    @Suppress("UNUSED_PARAMETER")
    fun synthCrystallinePing(durationSec: Float, f1: Float, f2: Float, peak: Float): ShortArray {
        return synthShieldBlock()
    }

    fun synthShieldShatter(): ShortArray {
        val n = (SAMPLE_RATE * 0.44f).toInt()
        val buf = DoubleArray(n)
        val steps = doubleArrayOf(1318.5, 987.77, 783.99, 587.33, 440.0, 293.66, 196.0)
        val lenStep = (n / steps.size).coerceAtLeast(1)
        var p = 0.0
        for (i in 0 until n) {
            val idx = (i / lenStep).coerceAtMost(steps.size - 1)
            p += (2.0 * PI * steps[idx]) / SAMPLE_RATE
            buf[i] = softSquare(p) * exp(-(i.toDouble() / SAMPLE_RATE) * 5.2) * edgeEnv(i, n, 14, 0.88)
        }
        return masterClip(addEcho(buf, 0.045, 0.28), targetRms = 0.28, drive = 1.4, targetPeak = 0.86)
    }

    fun synthShotClash(): ShortArray {
        val n = (SAMPLE_RATE * 0.16f).toInt()
        val buf = DoubleArray(n)
        var p1 = 0.0
        var p2 = 0.0
        for (i in 0 until n) {
            val sec = i.toDouble() / SAMPLE_RATE
            p1 += (2.0 * PI * (1400.0 + 900.0 * exp(-sec * 35.0))) / SAMPLE_RATE
            p2 += (2.0 * PI * 2350.0) / SAMPLE_RATE
            buf[i] = (softSquare(p1) * 0.55 + sin(p2) * 0.45) * exp(-sec * 28.0) * edgeEnv(i, n, 8, 0.85)
        }
        return masterClip(buf, targetRms = 0.26, drive = 1.4, targetPeak = 0.84)
    }

    // =========================================================================
    // NÁVRH 1: STYLIZOVANÝ HERNÍ — BOSS & SKILLS (5)
    // =========================================================================

    fun synthPhaseDash(): ShortArray {
        val n = (SAMPLE_RATE * 0.24f).toInt()
        val buf = DoubleArray(n)
        var p = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / n
            p += (2.0 * PI * (260.0 + 1350.0 * t * t)) / SAMPLE_RATE
            buf[i] = (sawWave(p) * 0.65 + sin(p * 2.0) * 0.35) * sin(PI * t) * edgeEnv(i, n, 18, 0.88)
        }
        return masterClip(addEcho(buf, 0.04, 0.24), targetRms = 0.26, drive = 1.4, targetPeak = 0.84)
    }

    fun synthEmpNova(): ShortArray {
        val n = (SAMPLE_RATE * 0.72f).toInt()
        val buf = DoubleArray(n)
        var p = 0.0
        var lfo = 0.0
        for (i in 0 until n) {
            val sec = i.toDouble() / SAMPLE_RATE
            lfo += (2.0 * PI * (14.0 - 8.0 * (sec / 0.72))) / SAMPLE_RATE
            p += (2.0 * PI * (110.0 + 780.0 * exp(-sec * 5.2))) / SAMPLE_RATE
            val mod = 0.5 + 0.5 * sin(lfo)
            buf[i] = (sawWave(p) * 0.6 + sin(p * 1.5) * 0.4) * mod * exp(-sec * 3.0) * edgeEnv(i, n, 24, 0.88)
        }
        return masterClip(addEcho(buf, 0.08, 0.30), targetRms = 0.30, drive = 1.5, targetPeak = 0.88)
    }

    fun synthBossBrassAlarm(): ShortArray {
        val n = (SAMPLE_RATE * 0.58f).toInt()
        val buf = DoubleArray(n)
        var p = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / n
            val cyc = (t * 2.0) % 1.0
            val f = if (cyc < 0.5) 784.0 else 523.25
            p += (2.0 * PI * f) / SAMPLE_RATE
            buf[i] = softSquare(p) * 0.75 * edgeEnv(i, n, 40, 0.90)
        }
        return masterClip(addEcho(buf, 0.06, 0.25), targetRms = 0.26, drive = 1.35, targetPeak = 0.86)
    }

    fun synthBossLaserBeam(): ShortArray {
        val n = (SAMPLE_RATE * 0.58f).toInt()
        val buf = DoubleArray(n)
        var p = 0.0
        var fm = 0.0
        var lfo = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / n
            lfo += (2.0 * PI * 18.0) / SAMPLE_RATE
            val freq = 340.0 + 180.0 * sin(lfo) + 220.0 * (1.0 - t)
            fm += (2.0 * PI * (freq * 2.0)) / SAMPLE_RATE
            p += (2.0 * PI * freq) / SAMPLE_RATE
            buf[i] = (sawWave(p) * 0.55 + sin(p + sin(fm) * 1.8) * 0.55) * sin(PI * t) * edgeEnv(i, n, 40, 0.90)
        }
        return masterClip(addEcho(buf, 0.05, 0.25), targetRms = 0.30, drive = 1.5, targetPeak = 0.88)
    }

    fun synthSeamlessUfoLoop(): ShortArray {
        // Exact integer carrier & sub-octave cycles in 0.48s (21168 samples @ 44.1 kHz):
        // 525 Hz mean * 0.48s = 252.0 cycles (126.0 cycles at 0.5x sub-octave) + 4.0 LFO cycles -> seamless!
        val n = (SAMPLE_RATE * 48) / 100
        val buf = DoubleArray(n)
        var c = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / n
            c += (2.0 * PI * (525.0 + 160.0 * sin(2.0 * PI * 4.0 * t))) / SAMPLE_RATE
            buf[i] = sin(c) * 0.72 + softSquare(c * 0.5) * 0.22
        }
        // Stateless RMS + soft saturation normalization preserves wrap continuity (< 0.02 step)
        val mean = buf.sum() / n
        var sumSq = 0.0
        for (i in 0 until n) {
            buf[i] -= mean
            sumSq += buf[i] * buf[i]
        }
        val rms = sqrt(sumSq / n).coerceAtLeast(1e-5)
        val preGain = 0.24 / rms
        val drive = 1.25
        val tanhNorm = tanh(drive)
        val sat = DoubleArray(n)
        var maxAbs = 1e-6
        for (i in 0 until n) {
            val s = tanh((buf[i] * preGain) * drive) / tanhNorm
            sat[i] = s
            val a = abs(s)
            if (a > maxAbs) maxAbs = a
        }
        val scale = (0.74 / maxAbs).coerceAtMost(1.0)
        val out = ShortArray(n)
        for (i in 0 until n) {
            out[i] = ((sat[i] * scale).coerceIn(-0.99, 0.99) * Short.MAX_VALUE).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    // =========================================================================
    // NÁVRH 1: STYLIZOVANÝ HERNÍ — REWARDS, UI & MARCH PULSE (7)
    // =========================================================================

    fun synthArcadeArpeggio(
        freqs: FloatArray,
        noteSec: Float,
        totalSec: Float,
        wave: ArcadeWave
    ): ShortArray {
        val n = (SAMPLE_RATE * totalSec).toInt().coerceAtLeast(1)
        val noteS = (SAMPLE_RATE * noteSec).toInt().coerceAtLeast(1)
        val buf = DoubleArray(n)
        for (idx in freqs.indices) {
            val f = freqs[idx].toDouble()
            var p = 0.0
            val off = idx * noteS
            val span = min(n - off, (noteS * 1.45).toInt())
            if (span <= 0) break
            for (i in 0 until span) {
                val t = i.toDouble() / span
                p += (2.0 * PI * f) / SAMPLE_RATE
                val osc = when (wave) {
                    ArcadeWave.SQUARE -> softSquare(p)
                    ArcadeWave.SAW -> sawWave(p) * 0.6 + sin(p) * 0.4
                    ArcadeWave.BELL -> sin(p) * 0.72 + sin(p * 2.0) * 0.28 * exp(-4.0 * t)
                }
                buf[off + i] += osc * edgeEnv(i, span, 36, 0.84) * exp(-3.4 * t)
            }
        }
        return masterClip(addEcho(buf, 0.065, 0.24), targetRms = 0.24, drive = 1.32, targetPeak = 0.84)
    }

    @Suppress("UNUSED_PARAMETER")
    fun synthHarmonicArpeggio(
        freqs: FloatArray,
        noteSec: Float,
        peak: Float,
        echo: Boolean
    ): ShortArray {
        val totalSec = noteSec * freqs.size + 0.14f
        return synthArcadeArpeggio(freqs, noteSec, totalSec, ArcadeWave.BELL)
    }

    fun synthPowerup(): ShortArray = synthArcadeArpeggio(
        floatArrayOf(523.25f, 659.25f, 783.99f, 1046.50f, 1318.51f),
        noteSec = 0.068f,
        totalSec = 0.42f,
        wave = ArcadeWave.SQUARE
    )

    fun synthStarCore(): ShortArray = synthArcadeArpeggio(
        floatArrayOf(987.77f, 1318.51f),
        noteSec = 0.068f,
        totalSec = 0.26f,
        wave = ArcadeWave.BELL
    )

    fun synthWaveClear(): ShortArray = synthArcadeArpeggio(
        floatArrayOf(440.0f, 554.37f, 659.25f, 880.0f, 1108.73f),
        noteSec = 0.075f,
        totalSec = 0.58f,
        wave = ArcadeWave.SAW
    )

    fun synthExtraLifeFanfare(): ShortArray = synthArcadeArpeggio(
        floatArrayOf(523.25f, 659.25f, 783.99f, 1046.50f, 1318.51f, 1567.98f),
        noteSec = 0.072f,
        totalSec = 0.62f,
        wave = ArcadeWave.SQUARE
    )

    fun synthNewRecordFanfare(): ShortArray = synthArcadeArpeggio(
        floatArrayOf(523.25f, 659.25f, 783.99f, 987.77f, 1046.50f, 783.99f, 1046.50f),
        noteSec = 0.082f,
        totalSec = 0.76f,
        wave = ArcadeWave.SAW
    )

    fun synthGameOver(): ShortArray = synthArcadeArpeggio(
        floatArrayOf(392.0f, 349.23f, 311.13f, 261.63f),
        noteSec = 0.145f,
        totalSec = 0.74f,
        wave = ArcadeWave.SAW
    )

    fun synthClassicMarchBass(durationSec: Float = 0.15f, freq: Float): ShortArray {
        val count = (SAMPLE_RATE * durationSec).toInt().coerceAtLeast(1)
        val buf = DoubleArray(count)
        var p = 0.0
        var lp = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            p += (2.0 * PI * freq) / SAMPLE_RATE
            val raw = sawWave(p) * 0.65 + softSquare(p * 0.5) * 0.35
            val cutoff = 0.12 + 0.45 * exp(-8.0 * t)
            lp += cutoff * (raw - lp)
            buf[i] = lp * edgeEnv(i, count, 24, 0.85) * exp(-4.5 * t)
        }
        return masterClip(buf, targetRms = 0.28, drive = 1.4, targetPeak = 0.86, dcBlock = false)
    }
}

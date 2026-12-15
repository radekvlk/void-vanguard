package cz.radekvlk.voidvanguard.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.sin
import kotlin.math.tanh
import kotlin.random.Random

/**
 * Pure-Kotlin procedural DSP synthesizer (zero Android dependencies, JVM-testable).
 * Produces layered, physically inspired gunfire, kinetic impacts, multi-stage explosions,
 * and supporting arcade sound effects at 44.1 kHz.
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

    private fun addRealisticReverb(
        buf: DoubleArray,
        wet: Double = 0.24,
        damping: Double = 0.36
    ): DoubleArray {
        val tapDelaysMs = doubleArrayOf(13.0, 29.0, 47.0, 79.0)
        val tapGains = doubleArrayOf(0.55, 0.42, 0.30, 0.20)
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
        drive: Double = 1.45,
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
            // Subtle asymmetric warmth followed by soft-clipping tanh
            val asym = v + 0.06 * v * v
            val s = tanh(asym * drive) / norm
            shaped[i] = s
            val a = abs(s)
            if (a > maxAbs) maxAbs = a
        }

        val gain = (targetPeak / maxAbs).coerceAtMost(3.2)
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
        // Tactical kinetic/plasma autocannon bark (~0.135s):
        // 4ms breech click + supersonic crack + chesty muzzle thump + resonant blast + gas tail
        val count = (SAMPLE_RATE * 0.135f).toInt()
        val buf = DoubleArray(count)
        val noise = PinkNoise(1978)
        val crackSvf = StateVariableFilter()
        val blastSvf = StateVariableFilter()
        var thumpPhase = 0.0

        for (i in 0 until count) {
            val t = i.toDouble() / count
            val sec = i.toDouble() / SAMPLE_RATE

            // Sharp mechanical breech/bolt snap (0-4ms) + supersonic crack
            val white = noise.nextWhite()
            val pink = noise.next()
            crackSvf.process(white, 2900.0 + 1800.0 * exp(-sec * 160.0), damping = 0.65)
            val breech = crackSvf.high() * exp(-sec * 360.0) * 0.95

            // Low-mid muzzle thump (185 -> 58 Hz) with 2nd/3rd harmonics for phone speakers
            val thumpFreq = 58.0 + 127.0 * exp(-sec * 75.0)
            thumpPhase += 2.0 * PI * thumpFreq / SAMPLE_RATE
            val thump = (sin(thumpPhase) * 0.68 + sin(2.0 * thumpPhase) * 0.24 + sin(3.0 * thumpPhase) * 0.10) *
                exp(-sec * 34.0) * 0.95

            // Pressurized resonant muzzle blast (~950 Hz sweeping down)
            val blastCut = 380.0 + 1150.0 * exp(-sec * 38.0)
            blastSvf.process(pink, blastCut, damping = 0.52)
            val muzzleBlast = blastSvf.band() * exp(-sec * 24.0) * 1.15

            // Short pressurized gas hiss tail
            val gasTail = pink * exp(-sec * 28.0) * 0.28

            buf[i] = (breech + thump + muzzleBlast + gasTail) * envelope(i, count, 18)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.18, damping = 0.42), targetPeak = 0.88, drive = 1.65)
    }

    fun synthSciFiBlaster(): ShortArray {
        // High-energy pulse autocannon (~0.135s):
        // Crisp bolt transient + recoil thump (210->62Hz) + sweeping ionized air crackle + damped EM undertone
        val count = (SAMPLE_RATE * 0.135f).toInt()
        val buf = DoubleArray(count)
        val noise = PinkNoise(2026)
        val crackSvf = StateVariableFilter()
        val airSvf = StateVariableFilter()
        var thumpPhase = 0.0
        var emPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val white = noise.nextWhite()
            val pink = noise.next()

            // Bolt transient
            crackSvf.process(white, 3400.0, damping = 0.70)
            val bolt = crackSvf.high() * exp(-sec * 280.0) * 0.85

            // Recoil punch (210 -> 62 Hz)
            val punchFreq = 62.0 + 148.0 * exp(-sec * 82.0)
            thumpPhase += 2.0 * PI * punchFreq / SAMPLE_RATE
            val recoil = (sin(thumpPhase) * 0.70 + sin(2.0 * thumpPhase) * 0.26) * exp(-sec * 30.0) * 0.90

            // Ionized-air bandpass crackle (3600 -> 650 Hz)
            val airCut = 650.0 + 2950.0 * exp(-sec * 32.0)
            airSvf.process(pink + white * 0.35, airCut, damping = 0.48)
            val ionizedAir = airSvf.band() * exp(-sec * 22.0) * 1.05

            // Dark damped EM coil undertone
            val emFreq = 165.0 + 95.0 * exp(-sec * 40.0)
            emPhase += 2.0 * PI * emFreq / SAMPLE_RATE
            val emBody = tanh(sin(emPhase) * 1.6) * exp(-sec * 28.0) * 0.32

            buf[i] = (bolt + recoil + ionizedAir + emBody) * envelope(i, count, 20)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.19, damping = 0.45), targetPeak = 0.88, drive = 1.60)
    }

    fun synthSpreadBlaster(): ShortArray {
        // Heavy flak / scattergun blast (~0.18s):
        // Wide explosive crack + deep recoil boom (160->44Hz) + broad blast roar + staggered pellet scatter
        val count = (SAMPLE_RATE * 0.18f).toInt()
        val buf = DoubleArray(count)
        val noise = PinkNoise(3131)
        val roarSvf = StateVariableFilter()
        val scatterSvf = StateVariableFilter()
        var boomPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val white = noise.nextWhite()
            val pink = noise.next()

            // Deep recoil boom
            val boomFreq = 44.0 + 116.0 * exp(-sec * 55.0)
            boomPhase += 2.0 * PI * boomFreq / SAMPLE_RATE
            val boom = (sin(boomPhase) * 0.72 + sin(2.0 * boomPhase) * 0.28 + sin(3.0 * boomPhase) * 0.14) *
                exp(-sec * 21.0) * 1.05

            // Broad blast roar
            val roarCut = 320.0 + 2200.0 * exp(-sec * 22.0)
            roarSvf.process(pink * 0.85 + white * 0.25, roarCut, damping = 0.65)
            val roar = (roarSvf.low() * 0.55 + roarSvf.band() * 0.85) * exp(-sec * 16.0)

            // Wide initial crack + staggered shell/pellet scatter micro-impulses
            val initCrack = white * exp(-sec * 190.0) * 0.75
            val scatterEnv = if (sec in 0.015..0.085) {
                val gate = if (abs(white) > 0.72) 1.0 else 0.15
                gate * exp(-(sec - 0.015) * 32.0)
            } else {
                0.0
            }
            scatterSvf.process(white, 2400.0, damping = 0.55)
            val scatter = scatterSvf.band() * scatterEnv * 0.65

            buf[i] = (boom + roar + initCrack + scatter) * envelope(i, count, 22)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.22, damping = 0.38), targetPeak = 0.90, drive = 1.65)
    }

    fun synthRailgun(): ShortArray {
        // Hypervelocity electromagnetic railgun (~0.36s):
        // Ear-snapping supersonic shockwave crack + deep capacitor discharge boom + plasma arc + metallic barrel ring
        val count = (SAMPLE_RATE * 0.36f).toInt()
        val buf = DoubleArray(count)
        val noise = PinkNoise(7007)
        val crackSvf = StateVariableFilter()
        val arcSvf = StateVariableFilter()
        var subPhase = 0.0
        var ringP1 = 0.0
        var ringP2 = 0.0
        var ringP3 = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val white = noise.nextWhite()
            val pink = noise.next()

            // 0-10ms supersonic shockwave crack
            crackSvf.process(white, 3800.0, damping = 0.6)
            val shockCrack = (crackSvf.high() * 0.8 + white * 0.45) * exp(-sec * 185.0) * 1.15

            // Deep capacitor discharge boom (140 -> 32 Hz)
            val subFreq = 32.0 + 108.0 * exp(-sec * 24.0)
            subPhase += 2.0 * PI * subFreq / SAMPLE_RATE
            val boom = (sin(subPhase) * 0.72 + sin(2.0 * subPhase) * 0.28) * exp(-sec * 11.0) * 0.95

            // Plasma arc sizzle
            val arcCut = 520.0 + 3200.0 * exp(-sec * 11.0)
            arcSvf.process(pink + white * 0.3, arcCut, damping = 0.45)
            val arc = arcSvf.band() * exp(-sec * 9.5) * 0.75

            // Damped inharmonic metallic barrel ring (1.0, 1.58, 2.31)
            ringP1 += 2.0 * PI * 640.0 / SAMPLE_RATE
            ringP2 += 2.0 * PI * (640.0 * 1.58) / SAMPLE_RATE
            ringP3 += 2.0 * PI * (640.0 * 2.31) / SAMPLE_RATE
            val ring = (sin(ringP1) * 0.55 + sin(ringP2) * 0.30 + sin(ringP3) * 0.15) *
                exp(-sec * 13.0) * 0.26

            buf[i] = (shockCrack + boom + arc + ring) * envelope(i, count, 16)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.26, damping = 0.35), targetPeak = 0.90, drive = 1.70)
    }

    fun synthMissileWhoosh(): ShortArray {
        // Realistic rocket launch (~0.26s):
        // Tube-launch pop/thump + dual sweeping bandpass turbulent thruster exhaust
        val count = (SAMPLE_RATE * 0.26f).toInt()
        val buf = DoubleArray(count)
        val noise = PinkNoise(2323)
        val thrustLowSvf = StateVariableFilter()
        val thrustHighSvf = StateVariableFilter()
        var popPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val t = i.toDouble() / count
            val pink = noise.next()
            val white = noise.nextWhite()

            // Tube launch pneumatic thump
            val popFreq = 75.0 + 115.0 * exp(-sec * 65.0)
            popPhase += 2.0 * PI * popFreq / SAMPLE_RATE
            val pop = sin(popPhase) * exp(-sec * 36.0) * 0.75

            // Roaring turbulent rocket plume
            val lowCut = 260.0 + 420.0 * t
            val highCut = 900.0 + 1850.0 * sin(minOf(1.0, t * 1.4) * PI * 0.5)
            thrustLowSvf.process(pink, lowCut, damping = 0.65)
            thrustHighSvf.process(pink * 0.7 + white * 0.3, highCut, damping = 0.55)
            val plumeEnv = (1.0 - exp(-sec * 42.0)) * exp(-sec * 7.5)
            val plume = (thrustLowSvf.low() * 0.75 + thrustHighSvf.band() * 0.85) * plumeEnv * 1.2

            buf[i] = (pop + plume) * envelope(i, count, 32)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.20, damping = 0.40), targetPeak = 0.84, drive = 1.45)
    }

    fun synthEnemyZap(): ShortArray {
        // Tight dark enemy plasma crack/spit (~0.075s) - no high cartoon chirp
        val count = (SAMPLE_RATE * 0.075f).toInt()
        val buf = DoubleArray(count)
        val noise = PinkNoise(404)
        val svf = StateVariableFilter()
        var bodyPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val pink = noise.next()
            val white = noise.nextWhite()
            val cut = 520.0 + 1400.0 * exp(-sec * 55.0)
            svf.process(pink + white * 0.25, cut, damping = 0.52)
            val crack = svf.band() * exp(-sec * 42.0) * 0.95

            val bodyFreq = 145.0 + 210.0 * exp(-sec * 80.0)
            bodyPhase += 2.0 * PI * bodyFreq / SAMPLE_RATE
            val body = sin(bodyPhase) * exp(-sec * 48.0) * 0.62

            buf[i] = (crack + body) * envelope(i, count, 18)
        }
        return removeDcAndNormalize(buf, targetPeak = 0.78, drive = 1.40)
    }

    // =========================================================================
    // REALISTIC IMPACT & EXPLOSION SOUNDS
    // =========================================================================

    fun synthRicochetPing(): ShortArray {
        // Realistic metallic hull impact thud + damped inharmonic steel modes + spark transient (~0.095s)
        val count = (SAMPLE_RATE * 0.095f).toInt()
        val buf = DoubleArray(count)
        val noise = PinkNoise(555)
        val svf = StateVariableFilter()
        var thudPhase = 0.0
        val baseMetal = 780.0
        val ratios = doubleArrayOf(1.0, 1.41, 2.17, 2.83)
        val metalPhases = DoubleArray(ratios.size)

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val white = noise.nextWhite()

            // Dull hull impact thud
            val thudFreq = 90.0 + 130.0 * exp(-sec * 95.0)
            thudPhase += 2.0 * PI * thudFreq / SAMPLE_RATE
            val thud = sin(thudPhase) * exp(-sec * 52.0) * 0.72

            // Metallic armor ring
            var metal = 0.0
            for (k in ratios.indices) {
                metalPhases[k] += 2.0 * PI * (baseMetal * ratios[k]) / SAMPLE_RATE
                metal += sin(metalPhases[k]) * exp(-sec * (24.0 + k * 9.0)) * (0.38 / (k + 1))
            }

            // Tiny spark impact transient
            svf.process(white, 3100.0, damping = 0.65)
            val spark = svf.high() * exp(-sec * 160.0) * 0.55

            buf[i] = (thud + metal + spark) * envelope(i, count, 16)
        }
        return removeDcAndNormalize(buf, targetPeak = 0.80, drive = 1.40)
    }

    fun synthBunkerCrunch(): ShortArray {
        // Brittle composite/concrete impact crack + short gravel crumble (~0.075s)
        val count = (SAMPLE_RATE * 0.075f).toInt()
        val buf = DoubleArray(count)
        val noise = PinkNoise(5151)
        val svf = StateVariableFilter()
        var impactPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val white = noise.nextWhite()
            val pink = noise.next()

            val freq = 80.0 + 140.0 * exp(-sec * 110.0)
            impactPhase += 2.0 * PI * freq / SAMPLE_RATE
            val thump = sin(impactPhase) * exp(-sec * 58.0) * 0.68

            svf.process(pink * 0.7 + white * 0.4, 950.0 + 1800.0 * exp(-sec * 65.0), damping = 0.58)
            val gritGate = if (abs(white) > 0.62) 1.35 else 0.65
            val crumble = (svf.band() * 0.7 + svf.high() * 0.45) * gritGate * exp(-sec * 36.0)

            buf[i] = (thump + crumble) * envelope(i, count, 14)
        }
        return removeDcAndNormalize(buf, targetPeak = 0.80, drive = 1.45)
    }

    fun synthShotClash(): ShortArray {
        // Electric arc discharge snap + hot spark crackle (~0.09s)
        val count = (SAMPLE_RATE * 0.09f).toInt()
        val buf = DoubleArray(count)
        val noise = PinkNoise(1717)
        val svf = StateVariableFilter()
        var arcPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val white = noise.nextWhite()
            val pink = noise.next()

            val f = 420.0 + 1600.0 * exp(-sec * 75.0)
            arcPhase += 2.0 * PI * f / SAMPLE_RATE
            val snap = tanh(sin(arcPhase) * 2.2) * exp(-sec * 55.0) * 0.52

            svf.process(white * 0.6 + pink * 0.5, 2600.0, damping = 0.48)
            val crackle = svf.band() * exp(-sec * 38.0) * (if (abs(white) > 0.65) 1.5 else 0.7)

            buf[i] = (snap + crackle) * envelope(i, count, 14)
        }
        return removeDcAndNormalize(buf, targetPeak = 0.82, drive = 1.45)
    }

    fun synthClassicInvaderKill(): ShortArray {
        // Realistic enemy ship detonation (~0.36s):
        // Instant 10ms shockwave crack + low-mid concussion + sweeping fireball roar + metallic shrapnel crackle + reverb
        val count = (SAMPLE_RATE * 0.36f).toInt()
        val buf = DoubleArray(count)
        val noise = PinkNoise(7878)
        val crackSvf = StateVariableFilter()
        val fireSvf = StateVariableFilter()
        val debrisSvf = StateVariableFilter()
        var concussPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val white = noise.nextWhite()
            val pink = noise.next()

            // Initial 10ms shockwave crack
            crackSvf.process(white, 3200.0, damping = 0.65)
            val crack = (crackSvf.high() * 0.7 + white * 0.35) * exp(-sec * 130.0) * 0.95

            // Punchy low-mid concussion (135 -> 38 Hz with 2nd/3rd harmonics for mobile speakers)
            val concussFreq = 38.0 + 97.0 * exp(-sec * 24.0)
            concussPhase += 2.0 * PI * concussFreq / SAMPLE_RATE
            val concussion = (sin(concussPhase) * 0.70 + sin(2.0 * concussPhase) * 0.28 + sin(3.0 * concussPhase) * 0.14) *
                exp(-sec * 12.5) * 0.98

            // Sweeping fireball roar (3800 -> 200 Hz)
            val fireCut = 200.0 + 3600.0 * exp(-sec * 10.5)
            fireSvf.process(pink, fireCut, damping = 0.72)
            val fireball = (fireSvf.low() * 0.78 + fireSvf.band() * 0.45) * exp(-sec * 7.8) * 1.15

            // Stochastic metallic debris/shrapnel crackle bursts
            val sparkle = if (abs(white) > 0.78) (white * 1.3) else 0.0
            debrisSvf.process(sparkle, 2200.0 + 900.0 * exp(-sec * 8.0), damping = 0.55)
            val shrapnel = debrisSvf.band() * exp(-sec * 9.5) * 0.68

            buf[i] = (crack + concussion + fireball + shrapnel) * envelope(i, count, 18)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.25, damping = 0.36), targetPeak = 0.90, drive = 1.65)
    }

    fun synthUfoCrash(): ShortArray {
        // Heavy cruiser / UFO detonation (~0.78s):
        // Deep blast wave + secondary fuel-cell rupture around t=0.15s + heavy fireball roar + tearing hull crunch
        val count = (SAMPLE_RATE * 0.78f).toInt()
        val buf = DoubleArray(count)
        val noise = PinkNoise(3003)
        val fireSvf = StateVariableFilter()
        val tearSvf = StateVariableFilter()
        var subPhase1 = 0.0
        var subPhase2 = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val white = noise.nextWhite()
            val pink = noise.next()

            // Primary blast concussion
            val f1 = 30.0 + 105.0 * exp(-sec * 16.0)
            subPhase1 += 2.0 * PI * f1 / SAMPLE_RATE
            val blast1 = (sin(subPhase1) * 0.72 + sin(2.0 * subPhase1) * 0.28) * exp(-sec * 6.5) * 0.90

            // Secondary fuel-cell rupture peaking at ~0.15s
            val t2 = (sec - 0.14).coerceAtLeast(0.0)
            val f2 = 34.0 + 110.0 * exp(-t2 * 18.0)
            subPhase2 += 2.0 * PI * f2 / SAMPLE_RATE
            val secAttack = if (sec >= 0.14) (1.0 - exp(-t2 * 90.0)) * exp(-t2 * 7.5) else 0.0
            val blast2 = (sin(subPhase2) * 0.70 + sin(2.0 * subPhase2) * 0.26) * secAttack * 0.78

            // Sweeping fireball + secondary surge
            val fireCut = 170.0 + 3200.0 * exp(-sec * 6.2) + 1800.0 * secAttack
            fireSvf.process(pink, fireCut, damping = 0.70)
            val roar = (fireSvf.low() * 0.82 + fireSvf.band() * 0.42) *
                (exp(-sec * 4.5) * 0.95 + secAttack * 0.55)

            // Tearing hull crunch & sizzling debris tail
            val crack = white * (exp(-sec * 140.0) * 0.8 + secAttack * 0.35)
            val grit = if (abs(white) > 0.76) white * 1.25 else 0.0
            tearSvf.process(grit + pink * 0.2, 1850.0, damping = 0.52)
            val debris = tearSvf.band() * exp(-sec * 4.8) * 0.65

            buf[i] = (blast1 + blast2 + roar + crack + debris) * envelope(i, count, 24)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.28, damping = 0.34), targetPeak = 0.92, drive = 1.65)
    }

    fun synthClassicPlayerExplosion(): ShortArray {
        // Visceral close-range hull breach explosion (~0.74s):
        // Hard concussive punch + sharp hull-rupture crack + thick sweeping fireball + stochastic debris crackles
        val count = (SAMPLE_RATE * 0.74f).toInt()
        val buf = DoubleArray(count)
        val noise = PinkNoise(1979)
        val fireSvf = StateVariableFilter()
        val ruptureSvf = StateVariableFilter()
        var subPhase = 0.0

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val white = noise.nextWhite()
            val pink = noise.next()

            // Sharp close-range hull rupture crack
            ruptureSvf.process(white, 2800.0, damping = 0.62)
            val hullCrack = (ruptureSvf.high() * 0.75 + white * 0.4) * exp(-sec * 115.0) * 1.05

            // Deep concussive punch (145 -> 28 Hz with strong 2nd/3rd harmonics)
            val subFreq = 28.0 + 117.0 * exp(-sec * 18.0)
            subPhase += 2.0 * PI * subFreq / SAMPLE_RATE
            val punch = (sin(subPhase) * 0.70 + sin(2.0 * subPhase) * 0.28 + sin(3.0 * subPhase) * 0.14) *
                exp(-sec * 5.8) * 1.02

            // Thick sweeping low-end fireball
            val fireCut = 140.0 + 3400.0 * exp(-sec * 5.4)
            fireSvf.process(pink, fireCut, damping = 0.74)
            val fireball = (fireSvf.low() * 0.88 + fireSvf.band() * 0.40) * exp(-sec * 4.2) * 1.15

            // Irregular stochastic electrical / shrapnel crackles (no periodic buzz!)
            val spark = if (abs(white) > 0.74) white * 1.35 else 0.0
            val crackle = spark * exp(-sec * 5.2) * 0.52

            buf[i] = (hullCrack + punch + fireball + crackle) * envelope(i, count, 20)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.28, damping = 0.34), targetPeak = 0.94, drive = 1.72)
    }

    fun synthBossDetonation(): ShortArray {
        // Multi-stage capital ship chain-detonation (~1.35s):
        // 3 smoothly enveloped escalating internal blasts (0.00s, 0.21s, 0.44s)
        // followed by a massive reactor core blast (0.48s..1.35s) with deep sub-pressure wave & wide reverb
        val count = (SAMPLE_RATE * 1.35f).toInt()
        val buf = DoubleArray(count)
        val noise = PinkNoise(7777)
        val fireSvf = StateVariableFilter()
        val debrisSvf = StateVariableFilter()

        val blastStarts = doubleArrayOf(0.00, 0.21, 0.44, 0.50)
        val blastWeights = doubleArrayOf(0.55, 0.68, 0.82, 1.25)
        val blastDecays = doubleArrayOf(12.0, 10.5, 9.0, 2.8)
        val blastPhases = DoubleArray(blastStarts.size)

        for (i in 0 until count) {
            val sec = i.toDouble() / SAMPLE_RATE
            val white = noise.nextWhite()
            val pink = noise.next()

            var subMix = 0.0
            var fireEnergy = 0.0
            for (b in blastStarts.indices) {
                if (sec >= blastStarts[b]) {
                    val dtB = sec - blastStarts[b]
                    val env = (1.0 - exp(-dtB * 95.0)) * exp(-dtB * blastDecays[b])
                    val startFreq = if (b == 3) 120.0 else 155.0
                    val endFreq = if (b == 3) 24.0 else 38.0
                    val f = endFreq + (startFreq - endFreq) * exp(-dtB * (if (b == 3) 11.0 else 22.0))
                    blastPhases[b] += 2.0 * PI * f / SAMPLE_RATE
                    val wave = sin(blastPhases[b]) * 0.72 + sin(2.0 * blastPhases[b]) * 0.26 + sin(3.0 * blastPhases[b]) * 0.12
                    subMix += wave * env * blastWeights[b]
                    fireEnergy += env * blastWeights[b]
                }
            }

            // Fireball cutoff sweeps sharply up on each internal rupture then decays into deep rumble
            val fireCut = (150.0 + 2600.0 * (fireEnergy.coerceAtMost(1.4) / 1.4)).coerceIn(150.0, 3200.0)
            fireSvf.process(pink, fireCut, damping = 0.72)
            val fireball = (fireSvf.low() * 0.86 + fireSvf.band() * 0.44) * fireEnergy * 0.95

            // Crackling metallic hull debris
            val grit = if (abs(white) > 0.73) white * 1.4 else 0.0
            debrisSvf.process(grit + white * 0.18, 2100.0, damping = 0.54)
            val debris = debrisSvf.band() * fireEnergy * 0.52

            buf[i] = (subMix * 0.72 + fireball + debris) * envelope(i, count, 28)
        }
        return removeDcAndNormalize(addRealisticReverb(buf, wet = 0.34, damping = 0.30), targetPeak = 0.95, drive = 1.65)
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
        val svf = StateVariableFilter()
        var p1 = 0.0
        var p2 = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / count
            val freq = 110.0 + 80.0 * sin(t * 20.0)
            p1 += 2.0 * PI * freq / SAMPLE_RATE
            p2 += 2.0 * PI * (freq * 2.01) / SAMPLE_RATE
            val pink = noise.next()
            svf.process(pink, 1400.0 + 600.0 * sin(t * 14.0), damping = 0.6)
            val env = sin(PI * t) * 0.9 + 0.1
            buf[i] = (sin(p1) * 0.45 + sin(p2) * 0.25 + (svf.low() + svf.band()) * 0.55) * env * envelope(i, count, 150)
        }
        return removeDcAndNormalize(buf, targetPeak = 0.86, drive = 1.40)
    }
}

package cz.radekvlk.voidvanguard.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class AudioSynthesizerTest {

    private fun assertValidClip(name: String, samples: ShortArray, expectedMinSamples: Int) {
        assertTrue("$name too short: ${samples.size}", samples.size >= expectedMinSamples)

        var sum = 0.0
        var sumSq = 0.0
        var peak = 0.0
        for (s in samples) {
            val norm = s.toDouble() / Short.MAX_VALUE
            sum += norm
            sumSq += norm * norm
            val a = abs(norm)
            if (a > peak) peak = a
        }

        val mean = sum / samples.size
        val rms = sqrt(sumSq / samples.size)

        assertTrue("$name RMS too low: $rms", rms > 0.03)
        assertTrue("$name peak out of range [0.50, 0.99]: $peak", peak in 0.50..0.99)
        assertTrue("$name DC offset too high: $mean", abs(mean) < 0.02)
    }

    @Test
    fun `all shooting impact and explosion clips meet quality, headroom and DC standards`() {
        val sr = AudioSynthesizer.SAMPLE_RATE
        assertValidClip("synthClassicLaser", AudioSynthesizer.synthClassicLaser(), (sr * 0.19f).toInt())
        assertValidClip("synthSciFiBlaster", AudioSynthesizer.synthSciFiBlaster(), (sr * 0.18f).toInt())
        assertValidClip("synthSpreadBlaster", AudioSynthesizer.synthSpreadBlaster(), (sr * 0.24f).toInt())
        assertValidClip("synthRailgun", AudioSynthesizer.synthRailgun(), (sr * 0.48f).toInt())
        assertValidClip("synthMissileWhoosh", AudioSynthesizer.synthMissileWhoosh(), (sr * 0.34f).toInt())
        assertValidClip("synthEnemyZap", AudioSynthesizer.synthEnemyZap(), (sr * 0.10f).toInt())
        assertValidClip("synthRicochetPing", AudioSynthesizer.synthRicochetPing(), (sr * 0.10f).toInt())
        assertValidClip("synthBunkerCrunch", AudioSynthesizer.synthBunkerCrunch(), (sr * 0.10f).toInt())
        assertValidClip("synthShotClash", AudioSynthesizer.synthShotClash(), (sr * 0.10f).toInt())
        assertValidClip("synthClassicInvaderKill", AudioSynthesizer.synthClassicInvaderKill(), (sr * 0.55f).toInt())
        assertValidClip("synthUfoCrash", AudioSynthesizer.synthUfoCrash(), (sr * 1.00f).toInt())
        assertValidClip("synthClassicPlayerExplosion", AudioSynthesizer.synthClassicPlayerExplosion(), (sr * 0.90f).toInt())
        assertValidClip("synthBossDetonation", AudioSynthesizer.synthBossDetonation(), (sr * 1.80f).toInt())
        assertValidClip("synthShieldBlock", AudioSynthesizer.synthShieldBlock(), (sr * 0.14f).toInt())
        assertValidClip("synthShieldShatter", AudioSynthesizer.synthShieldShatter(), (sr * 0.40f).toInt())
        assertValidClip("synthPhaseDash", AudioSynthesizer.synthPhaseDash(), (sr * 0.20f).toInt())
        assertValidClip("synthEmpNova", AudioSynthesizer.synthEmpNova(), (sr * 0.65f).toInt())
        assertValidClip("synthBossBrassAlarm", AudioSynthesizer.synthBossBrassAlarm(), (sr * 0.50f).toInt())
        assertValidClip("synthBossLaserBeam", AudioSynthesizer.synthBossLaserBeam(), (sr * 0.50f).toInt())
        assertValidClip("synthPowerup", AudioSynthesizer.synthPowerup(), (sr * 0.38f).toInt())
        assertValidClip("synthStarCore", AudioSynthesizer.synthStarCore(), (sr * 0.22f).toInt())
        assertValidClip("synthWaveClear", AudioSynthesizer.synthWaveClear(), (sr * 0.50f).toInt())
        assertValidClip("synthExtraLifeFanfare", AudioSynthesizer.synthExtraLifeFanfare(), (sr * 0.55f).toInt())
        assertValidClip("synthNewRecordFanfare", AudioSynthesizer.synthNewRecordFanfare(), (sr * 0.70f).toInt())
        assertValidClip("synthGameOver", AudioSynthesizer.synthGameOver(), (sr * 0.65f).toInt())
        assertValidClip("synthSeamlessUfoLoop", AudioSynthesizer.synthSeamlessUfoLoop(), (sr * 48) / 100)
        assertValidClip("synthClassicMarchBass", AudioSynthesizer.synthClassicMarchBass(0.13f, 98.0f), (sr * 0.12f).toInt())
    }

    @Test
    fun `seamless ufo loop connects end to start without click discontinuity`() {
        val ufo = AudioSynthesizer.synthSeamlessUfoLoop()
        assertEquals((AudioSynthesizer.SAMPLE_RATE * 48) / 100, ufo.size)
        val wrapStep = abs(ufo.first().toDouble() - ufo.last().toDouble()) / Short.MAX_VALUE
        val firstStep = abs(ufo[1].toDouble() - ufo[0].toDouble()) / Short.MAX_VALUE
        assertTrue(
            "UFO loop wrap discontinuity too large: wrapStep=$wrapStep vs firstStep=$firstStep",
            abs(wrapStep - firstStep) < 0.02
        )
    }
}

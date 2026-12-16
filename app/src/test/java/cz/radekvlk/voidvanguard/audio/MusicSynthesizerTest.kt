package cz.radekvlk.voidvanguard.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class MusicSynthesizerTest {

    private fun assertValidStereoLoop(name: String, pcm: ShortArray, expectedFrames: Int) {
        assertEquals("$name sample length mismatch", expectedFrames * 2, pcm.size)

        var sumL = 0.0
        var sumR = 0.0
        var sumSqL = 0.0
        var sumSqR = 0.0
        var diffSqLR = 0.0
        var peak = 0.0

        for (f in 0 until expectedFrames) {
            val l = pcm[f * 2].toDouble() / Short.MAX_VALUE
            val r = pcm[f * 2 + 1].toDouble() / Short.MAX_VALUE
            sumL += l
            sumR += r
            sumSqL += l * l
            sumSqR += r * r
            val diff = l - r
            diffSqLR += diff * diff
            val m = maxOf(abs(l), abs(r))
            if (m > peak) peak = m
        }

        val meanL = sumL / expectedFrames
        val meanR = sumR / expectedFrames
        val rmsL = sqrt(sumSqL / expectedFrames)
        val rmsR = sqrt(sumSqR / expectedFrames)
        val stereoDeltaRms = sqrt(diffSqLR / expectedFrames)

        assertTrue("$name RMS L out of range [0.08, 0.55]: $rmsL", rmsL in 0.08..0.55)
        assertTrue("$name RMS R out of range [0.08, 0.55]: $rmsR", rmsR in 0.08..0.55)
        assertTrue("$name peak out of range [0.55, 0.95]: $peak", peak in 0.55..0.95)
        assertTrue("$name DC offset too high: L=$meanL R=$meanR", abs(meanL) < 0.015 && abs(meanR) < 0.015)
        assertTrue("$name stereo separation too narrow: $stereoDeltaRms", stereoDeltaRms > 0.01)

        // Seamless loop wrap check (end frame -> start frame)
        val wrapJumpL = abs(pcm[0].toDouble() - pcm[pcm.size - 2].toDouble()) / Short.MAX_VALUE
        val wrapJumpR = abs(pcm[1].toDouble() - pcm[pcm.size - 1].toDouble()) / Short.MAX_VALUE
        assertTrue(
            "$name loop boundary click detected: L=$wrapJumpL R=$wrapJumpR",
            wrapJumpL < 0.12 && wrapJumpR < 0.12
        )
    }

    private fun computeRms(pcm: ShortArray): Double {
        var sumSq = 0.0
        for (s in pcm) {
            val n = s.toDouble() / Short.MAX_VALUE
            sumSq += n * n
        }
        return sqrt(sumSq / pcm.size.coerceAtLeast(1))
    }

    @Test
    fun `menu ambient track synthesizes clean seamless 20s stereo loop`() {
        val pcm = MusicSynthesizer.synthMenuAmbientTrack()
        assertValidStereoLoop("MENU_AMBIENT", pcm, 640_000)
    }

    @Test
    fun `action theme track synthesizes approved groovy cyber techno 28_2s stereo loop`() {
        val menu = MusicSynthesizer.synthMenuAmbientTrack()
        val action = MusicSynthesizer.synthActionThemeTrack()
        assertValidStereoLoop("ACTION_THEME", action, 903_424)
        val menuRms = computeRms(menu)
        val actionRms = computeRms(action)
        assertTrue(
            "ACTION_THEME RMS ($actionRms) must exceed MENU_AMBIENT RMS ($menuRms) for clear combat energy contrast",
            actionRms > menuRms
        )
    }
}

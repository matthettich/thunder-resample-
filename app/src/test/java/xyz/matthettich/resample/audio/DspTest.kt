package xyz.matthettich.resample.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class DspTest {
    private val rate = 48000

    private fun tone(frames: Int, hz: Double, amp: Float = 0.5f, channels: Int = 2): FloatArray =
        FloatArray(frames * channels) { i ->
            val f = i / channels
            amp * sin(2 * PI * hz * f / rate).toFloat()
        }

    @Test
    fun trimKeepsSelectionAndClamps() {
        val d = tone(1000, 440.0)
        val cut = Dsp.trim(d, 2, 100, 200)
        assertEquals(200, cut.size)
        assertArrayEquals(d.copyOfRange(200, 400), cut, 0f)
        assertEquals(0, Dsp.trim(d, 2, 900, 900).size)
        assertEquals(2 * 1000, Dsp.trim(d, 2, -50, 5000).size)
    }

    @Test
    fun fadeInStartsAtZeroAndReachesFullGain() {
        val d = FloatArray(1000 * 2) { 0.5f }
        Dsp.fadeIn(d, 2, rate, 10) // 480 frames
        assertEquals(0f, d[0], 1e-6f)
        assertTrue(d[240 * 2] < 0.5f) // half way up the ramp
        assertEquals(0.5f, d[600 * 2], 0f) // untouched after the ramp
    }

    @Test
    fun fadeOutEndsAtZero() {
        val d = FloatArray(1000 * 2) { 0.5f }
        Dsp.fadeOut(d, 2, rate, 10)
        assertEquals(0f, d[(1000 - 1) * 2], 1e-3f)
        assertEquals(0.5f, d[100 * 2], 0f)
    }

    @Test
    fun fadeLongerThanTakeFadesEverything() {
        val d = FloatArray(100 * 2) { 0.5f }
        Dsp.fadeIn(d, 2, rate, 1000)
        assertEquals(0f, d[0], 1e-6f)
        assertTrue(abs(d[99 * 2]) < 0.5f)
    }

    @Test
    fun normalizeHitsTarget() {
        val d = FloatArray(100) { 0.25f }
        val target = linear(-0.3f)
        val gain = Dsp.normalize(d, -0.3f)
        assertEquals(target / 0.25f, gain, 1e-4f)
        assertEquals(target, Dsp.peak(d), 1e-5f)
    }

    @Test
    fun normalizeLeavesATakeThatIsAlreadyLouderThanTarget() {
        val d = FloatArray(10) { 0.99f } // above the -0.3 dBFS target
        assertEquals(1f, Dsp.normalize(d, -0.3f), 0f)
        assertEquals(0.99f, d[0], 0f)
    }

    @Test
    fun normalizeIgnoresSilence() {
        val d = FloatArray(10)
        assertEquals(1f, Dsp.normalize(d), 0f)
    }

    @Test
    fun removeDcCentresEachChannel() {
        val d = FloatArray(1000 * 2) { i -> if (i % 2 == 0) 0.25f else -0.25f }
        Dsp.removeDc(d, 2)
        var sumL = 0.0
        var sumR = 0.0
        for (f in 0 until 1000) {
            sumL += d[f * 2]
            sumR += d[f * 2 + 1]
        }
        assertEquals(0.0, sumL, 1e-3)
        assertEquals(0.0, sumR, 1e-3)
    }

    @Test
    fun reverseKeepsFramesTogether() {
        val d = floatArrayOf(1f, -1f, 2f, -2f, 3f, -3f)
        Dsp.reverse(d, 2)
        assertArrayEquals(floatArrayOf(3f, -3f, 2f, -2f, 1f, -1f), d, 0f)
    }

    @Test
    fun reverseOddFramesLeavesMiddleFrame() {
        val d = floatArrayOf(1f, 1f, 2f, 2f, 3f, 3f, 4f, 4f, 5f, 5f)
        Dsp.reverse(d, 2)
        assertArrayEquals(floatArrayOf(5f, 5f, 4f, 4f, 3f, 3f, 2f, 2f, 1f, 1f), d, 0f)
    }

    @Test
    fun zeroCrossingSnapsToACrossing() {
        val d = tone(2000, 100.0)
        val snapped = Dsp.nearestZeroCrossing(d, 2, 500, 512)
        assertTrue(abs(Dsp.mono(d, 2, snapped)) < 0.01f)
        assertTrue(snapped != 500)
    }

    @Test
    fun zeroCrossingFallsBackToTheRequestedFrame() {
        val d = FloatArray(100 * 2) { 0.5f }
        assertEquals(50, Dsp.nearestZeroCrossing(d, 2, 50, 10))
    }

    @Test
    fun toMonoAveragesChannels() {
        val d = floatArrayOf(0.5f, -0.5f, 1f, 0f)
        assertArrayEquals(floatArrayOf(0f, 0.5f), Dsp.toMono(d, 2), 1e-6f)
    }

    @Test
    fun silenceChopFindsThreeNotes() {
        val channels = 2
        // 0..0.5 s note, 0.5..1 s silence, 1..1.5 s note, 1.5..2 s silence, 2..2.5 s note.
        val frames = rate * 5 / 2
        val d = FloatArray(frames * channels)
        for (i in 0 until frames) {
            val inNote = i < rate / 2 || (i in rate until rate * 3 / 2) || i >= rate * 2
            if (inNote) {
                val t = 0.4f * sin(2 * PI * 220.0 * i / rate).toFloat()
                d[i * 2] = t
                d[i * 2 + 1] = t
            }
        }
        val segs = Dsp.silenceChop(d, channels, rate, thresholdDb = -40f, minGapMs = 200)
        assertEquals(3, segs.size)
        assertTrue(segs[0].startFrame <= 10)
        // Pad (20 ms) moves each start slightly before the first loud window.
        assertTrue(segs[1].startFrame in (rate - 1500)..(rate + 1500))
        assertTrue(segs[2].startFrame in (rate * 2 - 1500)..(rate * 2 + 1500))
    }

    @Test
    fun silenceChopDropsTinyScraps() {
        val d = FloatArray(rate * 2 * 2)
        for (i in 0 until 100) {
            d[i * 2] = 0.5f
            d[i * 2 + 1] = 0.5f
        }
        assertTrue(Dsp.silenceChop(d, 2, rate, minLengthMs = 80).isEmpty())
    }

    @Test
    fun silenceChopOnSilenceReturnsNothing() {
        assertTrue(Dsp.silenceChop(FloatArray(rate * 2), 2, rate).isEmpty())
        assertTrue(Dsp.silenceChop(FloatArray(0), 2, rate).isEmpty())
    }

    @Test
    fun transientChopFindsFourHits() {
        val channels = 2
        val frames = rate * 2
        val d = FloatArray(frames * channels)
        val hits = intArrayOf(0, rate / 2, rate, rate * 3 / 2)
        for (h in hits) {
            for (i in 0 until rate / 10) {
                val env = 1f - i / (rate / 10f)
                val v = 0.6f * env * sin(2 * PI * 200.0 * (i + h) / rate).toFloat()
                d[(h + i) * 2] = v
                d[(h + i) * 2 + 1] = v
            }
        }
        val segs = Dsp.transientChop(d, channels, rate, sensitivity = 2f, minGapMs = 100)
        assertEquals(4, segs.size)
        assertEquals(0L, segs.first().startFrame)
    }

    @Test
    fun framesCountsWholeFramesOnly() {
        assertEquals(3, Dsp.frames(FloatArray(7), 2))
        assertEquals(0, Dsp.frames(FloatArray(7), 0))
    }

    private fun linear(db: Float): Float = Math.pow(10.0, db / 20.0).toFloat()
}

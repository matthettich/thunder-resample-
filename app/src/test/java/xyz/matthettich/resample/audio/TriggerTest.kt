package xyz.matthettich.resample.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TriggerTest {
    // 1 kHz sample rate keeps the arithmetic readable: 1 block = 10 ms.
    private val block = 10

    private fun trigger(thresholdDb: Float = -50f) =
        Trigger(sampleRate = 1000, thresholdDb = thresholdDb, holdMs = 1500, preRollMs = 100)

    private fun Trigger.feed(blocks: Int, peak: Float) {
        repeat(blocks) { process(peak, block) }
    }

    @Test
    fun staysQuietBelowThreshold() {
        val t = trigger()
        t.feed(500, 0.001f)
        assertEquals(0, t.count)
        t.close()
        assertEquals(0, t.count)
    }

    @Test
    fun thresholdIsMinus50Db() {
        val t = trigger()
        t.feed(1, 0.002f) // -54 dBFS
        assertEquals(0, t.count)
        assertFalse(t.active)
        t.feed(1, 0.02f) // -34 dBFS
        assertTrue(t.active)
    }

    @Test
    fun oneHitGetsPreRollAndTail() {
        val t = trigger()
        t.feed(20, 0f) // 200 frames of silence
        t.feed(10, 0.5f) // 100 frames loud: frames 200..300
        t.feed(200, 0f) // long enough to auto-stop
        assertEquals(1, t.count)
        val s = t.segments().single()
        // Starts 100 ms (100 frames) before the first loud block, ends 100 ms after the last.
        assertEquals(100L, s.startFrame)
        assertEquals(400L, s.endFrame)
        assertFalse(t.active)
    }

    @Test
    fun fiveHitsBecomeFiveSegments() {
        val t = trigger()
        t.feed(10, 0f)
        repeat(5) {
            t.feed(5, 0.5f) // 50 ms hit
            t.feed(200, 0f) // 2 s silence: above the 1.5 s hold
        }
        assertEquals(5, t.count)
        val segs = t.segments()
        assertEquals(5, segs.size)
        for (i in 1 until segs.size) {
            assertTrue("segment $i must start after ${segs[i - 1].endFrame}", segs[i].startFrame >= segs[i - 1].endFrame)
        }
    }

    @Test
    fun silenceShorterThanHoldKeepsOneTake() {
        val t = trigger()
        t.feed(5, 0.5f)
        t.feed(100, 0f) // 1 s, below the 1.5 s hold
        t.feed(5, 0.5f)
        t.feed(200, 0f)
        assertEquals(1, t.count)
        val s = t.segments().single()
        assertEquals(1200L, s.endFrame) // last loud block ends at 1100, plus 100 ms tail
    }

    @Test
    fun clickTooShortIsDropped() {
        val t = trigger()
        t.feed(1, 0.9f) // 10 ms, below the 20 ms minimum
        t.feed(200, 0f)
        assertEquals(0, t.count)
    }

    @Test
    fun clickAfterSilenceIsDropped() {
        val t = trigger()
        t.feed(50, 0f) // 500 frames, so the 100-frame pre-roll is fully available
        t.feed(1, 0.9f) // 10 ms click
        t.feed(200, 0f)
        // The pre-roll must not count toward the minimum length.
        assertEquals(0, t.count)
    }

    @Test
    fun shortHitAfterSilenceIsKept() {
        val t = trigger()
        t.feed(50, 0f)
        t.feed(3, 0.9f) // 30 ms, just over the 20 ms minimum
        t.feed(200, 0f)
        assertEquals(1, t.count)
    }

    @Test
    fun closeKeepsAnOpenHit() {
        val t = trigger()
        t.feed(5, 0.5f)
        t.close()
        assertEquals(1, t.count)
        assertFalse(t.active)
        val s = t.segments().single()
        assertEquals(150L, s.endFrame) // 50 ms of audio + 100 ms tail, clamped to framesSeen
    }

    @Test
    fun tailMayRunPastTheAudioAndIsClampedWhenCutting() {
        val t = trigger()
        t.feed(5, 0.5f)
        t.close()
        val s = t.segments().single()
        // 50 ms of audio plus the 100 ms tail; Segmenter clamps this to the file length.
        assertEquals(150L, s.endFrame)
        assertTrue(s.endFrame > t.framesSeen)
    }

    @Test
    fun silentBlocksDoNotCountFramesTwice() {
        val t = trigger()
        t.feed(3, 0f)
        assertEquals(30L, t.framesSeen)
    }
}

package xyz.matthettich.resample.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WaveformTest {
    @Test
    fun minMaxPerColumnAndPeak() {
        // Stereo, 4 frames: column 0 has +0.5/-0.5, column 1 is silent apart from one loud right sample.
        val data = floatArrayOf(0.5f, 0.5f, -0.5f, -0.5f, 0f, 0f, 0f, 0.8f)
        val w = Waveform.of(data, 2, 2)
        assertEquals(2, w.columns)
        assertEquals(-0.5f, w.mins[0], 1e-6f)
        assertEquals(0.5f, w.maxs[0], 1e-6f)
        assertEquals(0.4f, w.maxs[1], 1e-6f)
        assertEquals(0.8f, w.peak, 1e-6f)
    }

    @Test
    fun silence() {
        assertTrue(Waveform.of(FloatArray(200), 2, 50).isSilent)
    }

    @Test
    fun moreColumnsThanFramesIsSafe() {
        val w = Waveform.of(floatArrayOf(0.1f, 0.2f), 2, 500)
        assertEquals(1, w.columns)
    }

    @Test
    fun emptyIsSafe() {
        val w = Waveform.of(FloatArray(0), 2, 100)
        assertEquals(1, w.columns)
        assertTrue(w.isSilent)
    }
}

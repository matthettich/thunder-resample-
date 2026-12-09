package xyz.matthettich.resample.audio

import org.junit.Assert.assertEquals
import org.junit.Test

class LevelsTest {
    @Test
    fun peaksPerChannel() {
        val out = FloatArray(2)
        Levels.peaks(floatArrayOf(0.1f, -0.9f, -0.5f, 0.2f), 4, 2, out)
        assertEquals(0.5f, out[0], 0f)
        assertEquals(0.9f, out[1], 0f)
    }

    @Test
    fun meterScale() {
        assertEquals(1f, Levels.meter(1f), 1e-4f)
        assertEquals(0f, Levels.meter(0f), 0f)
        assertEquals(0.5f, Levels.meter(0.0316228f), 1e-3f) // -30 dBFS
    }
}

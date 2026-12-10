package xyz.matthettich.resample.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class PitchTest {
    private val rate = 48000

    private fun sine(hz: Double, frames: Int = rate / 2): FloatArray =
        FloatArray(frames) { i -> 0.5f * sin(2 * PI * hz * i / rate).toFloat() }

    @Test
    fun findsConcertA() {
        val hz = Pitch.detectMono(sine(440.0), rate)
        assertTrue("got $hz", hz != null && kotlin.math.abs(hz - 440f) < 2f)
    }

    @Test
    fun findsBassA() {
        val hz = Pitch.detectMono(sine(110.0), rate)
        assertTrue("got $hz", hz != null && kotlin.math.abs(hz - 110f) < 2f)
    }

    @Test
    fun findsHighNote() {
        val hz = Pitch.detectMono(sine(880.0), rate)
        assertTrue("got $hz", hz != null && kotlin.math.abs(hz - 880f) < 4f)
    }

    @Test
    fun ignoresSilence() {
        assertNull(Pitch.detectMono(FloatArray(rate / 2), rate))
        assertNull(Pitch.detectMono(FloatArray(10), rate))
    }

    @Test
    fun analysisStartsAtTheLoudPart() {
        val frames = rate
        val padded = FloatArray(frames)
        val note = sine(220.0, frames / 2)
        System.arraycopy(note, 0, padded, frames / 2, note.size)
        val hz = Pitch.detectMono(padded, rate)
        assertTrue("got $hz", hz != null && kotlin.math.abs(hz - 220f) < 2f)
    }

    @Test
    fun stereoDetectionUsesTheMonoSum() {
        val left = sine(330.0)
        val stereo = FloatArray(left.size * 2)
        for (i in left.indices) {
            stereo[i * 2] = left[i]
            stereo[i * 2 + 1] = left[i]
        }
        val hz = Pitch.detect(stereo, 2, rate)
        assertTrue("got $hz", hz != null && kotlin.math.abs(hz - 330f) < 2f)
    }

    @Test
    fun noteNamesMatchEqualTemperament() {
        assertEquals("A4", Pitch.noteName(440f))
        assertEquals("A2", Pitch.noteName(110f))
        assertEquals("C4", Pitch.noteName(261.63f))
        assertEquals("C2", Pitch.noteName(65.41f))
        assertEquals("C#2", Pitch.noteName(69.3f))
        assertEquals("Cs2", Pitch.fileNameNote(69.3f))
        assertNull(Pitch.noteName(0f))
    }
}

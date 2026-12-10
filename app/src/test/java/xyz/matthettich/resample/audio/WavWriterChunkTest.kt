package xyz.matthettich.resample.audio

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/**
 * WavWriter converts in fixed-size pieces. A take is much longer than one piece, so this
 * checks that no piece boundary drops, repeats or shifts a sample.
 */
class WavWriterChunkTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val frames = 100_000
    // Amplitude 0.4 keeps the 16/24-bit rounding error under one LSB; the period (801) does
    // not divide a scratch piece, so a misaligned piece would show up as a wrong sample.
    private val signal = FloatArray(frames * 2) { i -> ((i % 801) - 400) / 1000f }

    private fun roundTrip(format: SampleFormat, tolerance: Float) {
        val f = tmp.newFile("chunk_${format.name}.wav")
        WavWriter(f, 48000, 2, format).use { w ->
            w.write(signal, 0, signal.size)
            assertEquals(frames.toLong(), w.framesWritten)
        }
        val (info, data) = WavReader.readAll(f)
        assertEquals(frames.toLong(), info.frames)
        assertEquals(2, info.channels)
        assertEquals(format, info.format)
        assertEquals(signal.size, data.size)
        for (i in signal.indices) assertEquals("sample $i", signal[i], data[i], tolerance)
    }

    @Test fun pcm16SpansPieces() = roundTrip(SampleFormat.PCM16, 1f / 32768f)

    @Test fun pcm24SpansPieces() = roundTrip(SampleFormat.PCM24, 1f / 8388608f)

    @Test fun float32SpansPieces() = roundTrip(SampleFormat.FLOAT32, 0f)
}

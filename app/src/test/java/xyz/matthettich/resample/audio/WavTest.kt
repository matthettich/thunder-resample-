package xyz.matthettich.resample.audio

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WavTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val signal = FloatArray(2 * 1000) { i -> ((i % 200) - 100) / 101f }

    private fun roundTrip(format: SampleFormat, tolerance: Float) {
        val f = tmp.newFile("t_${format.name}.wav")
        WavWriter(f, 48000, 2, format).use { w ->
            w.write(signal, 0, 600)
            w.write(signal, 600, signal.size - 600)
            assertEquals(1000L, w.framesWritten)
        }
        val (info, data) = WavReader.readAll(f)
        assertEquals(48000, info.sampleRate)
        assertEquals(2, info.channels)
        assertEquals(format, info.format)
        assertEquals(1000L, info.frames)
        for (i in signal.indices) assertEquals("sample $i", signal[i], data[i], tolerance)
    }

    @Test fun float32RoundTrip() = roundTrip(SampleFormat.FLOAT32, 0f)
    @Test fun pcm24RoundTrip() = roundTrip(SampleFormat.PCM24, 1f / 4_000_000f)
    @Test fun pcm16RoundTrip() = roundTrip(SampleFormat.PCM16, 1f / 16_000f)

    @Test
    fun headerSizesMatchFile() {
        for (format in SampleFormat.values()) {
            val f = tmp.newFile("h_${format.name}.wav")
            // Odd frame count with mono 24-bit gives an odd data size, exercising the pad byte.
            WavWriter(f, 44100, 1, format).use { it.write(signal, 0, 333) }
            val b = f.readBytes()
            val riff = java.nio.ByteBuffer.wrap(b, 4, 4).order(java.nio.ByteOrder.LITTLE_ENDIAN).int
            assertEquals("RIFF size for $format", b.size - 8, riff)
            assertEquals(333L, WavReader.info(f).frames)
        }
    }

    @Test
    fun clipsOutOfRangeForPcm() {
        val f = tmp.newFile("clip.wav")
        WavWriter(f, 48000, 1, SampleFormat.PCM16).use { it.write(floatArrayOf(2f, -2f), 0, 2) }
        val (_, d) = WavReader.readAll(f)
        assertEquals(32767 / 32768f, d[0], 0f)
        assertEquals(-32767 / 32768f, d[1], 0f)
    }

    @Test
    fun headerUpdateMidTakeLeavesReadableFile() {
        val f = tmp.newFile("partial.wav")
        val w = WavWriter(f, 48000, 2)
        w.write(signal, 0, 400)
        w.updateHeader()
        // Simulate a crash: never closed, but the patched header is already on disk.
        assertEquals(200L, WavReader.info(f).frames)
        w.close()
    }
}

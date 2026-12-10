package xyz.matthettich.resample.audio

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.util.Calendar

class WavExportTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private val signal = FloatArray(2 * 500) { i -> ((i % 200) - 100) / 101f }

    /** Export, read back, compare: the round trip PLAN.md M4 asks for. */
    private fun roundTrip(format: SampleFormat, mono: Boolean, tolerance: Float) {
        val f = tmp.newFile("export_${format.name}_$mono.wav")
        WavExport.write(f, signal, 2, 48000, format, mono)
        val (info, data) = WavReader.readAll(f)
        assertEquals(format, info.format)
        assertEquals(48000, info.sampleRate)
        assertEquals(if (mono) 1 else 2, info.channels)
        assertEquals(500L, info.frames)
        val expected = if (mono) Dsp.toMono(signal, 2) else signal
        assertEquals(expected.size, data.size)
        for (i in expected.indices) assertEquals("sample $i", expected[i], data[i], tolerance)
    }

    @Test fun export24Stereo() = roundTrip(SampleFormat.PCM24, mono = false, tolerance = 1f / 4_000_000f)

    @Test fun export16Mono() = roundTrip(SampleFormat.PCM16, mono = true, tolerance = 1f / 16_000f)

    @Test fun exportFloat32Stereo() = roundTrip(SampleFormat.FLOAT32, mono = false, tolerance = 0f)

    @Test fun exportFloat32Mono() = roundTrip(SampleFormat.FLOAT32, mono = true, tolerance = 0f)

    @Test
    fun shareTurnsAFloatTakeInto24Bit() {
        val take = tmp.newFile("take.wav")
        WavExport.write(take, signal, 2, 48000, SampleFormat.FLOAT32, mono = false)
        val (info, data) = WavReader.readAll(take)
        val dest = tmp.newFile("share.wav")
        val out = WavExport.share(dest, data, info.channels, info.sampleRate)
        assertEquals(SampleFormat.PCM24, out.format)
        assertEquals(2, out.channels)
        assertEquals(48000, out.sampleRate)

        // Read the shared file as an outside app would: PCM (tag 1), 24 bits, same audio.
        val (read, back) = WavReader.readAll(dest)
        assertEquals(SampleFormat.PCM24, read.format)
        assertEquals(24, read.format.bits)
        assertEquals(2, read.channels)
        assertEquals(500L, read.frames)
        assertEquals(data.size, back.size)
        for (i in data.indices) assertEquals("sample $i", data[i], back[i], 1f / 4_000_000f)
    }

    @Test
    fun shareKeepsAMonoTakeMono() {
        val take = tmp.newFile("mono.wav")
        WavExport.write(take, Dsp.toMono(signal, 2), 1, 44100, SampleFormat.PCM16, mono = false)
        val (info, data) = WavReader.readAll(take)
        val dest = tmp.newFile("share_mono.wav")
        WavExport.share(dest, data, info.channels, info.sampleRate)
        val (read, back) = WavReader.readAll(dest)
        assertEquals(1, read.channels)
        assertEquals(44100, read.sampleRate)
        assertEquals(SampleFormat.PCM24, read.format)
        assertEquals(500L, read.frames)
        for (i in data.indices) assertEquals("sample $i", data[i], back[i], 1f / 4_000_000f)
    }

    @Test
    fun monoSumHalvesThePeak() {
        val d = floatArrayOf(1f, 0f, 0f, 1f)
        val (out, ch) = WavExport.prepare(d, 2, mono = true)
        assertEquals(1, ch)
        assertArrayEquals(floatArrayOf(0.5f, 0.5f), out, 0f)
    }

    @Test
    fun keepsChannelsWhenNotMono() {
        val (out, ch) = WavExport.prepare(signal, 2, mono = false)
        assertEquals(2, ch)
        assertTrue(out === signal)
    }

    @Test
    fun namingExpandsEveryToken() {
        assertEquals(
            "bass_C2_03",
            WavExport.name("{name}_{note}_{n}", "bass", "C2", 3, "20261210_120000"),
        )
        assertEquals(
            "bass_20261210_120000",
            WavExport.name("{name}_{date}", "bass", null, 1, "20261210_120000"),
        )
    }

    @Test
    fun namingCollapsesAnEmptyNote() {
        assertEquals("bass_01", WavExport.name("{name}_{note}_{n}", "bass", null, 1, "x"))
        assertEquals("bass_01", WavExport.name("{name}_{note}_{n}", "bass", "", 1, "x"))
    }

    @Test
    fun namingKeepsPatternsWithOnlyTheIndex() {
        assertEquals("07", WavExport.name("{n}", "bass", null, 7, "x"))
        assertEquals("take", WavExport.name("{name}", "take", null, 1, "x"))
    }

    @Test
    fun namingStripsPathCharacters() {
        val n = WavExport.name("{name}/{n}", "a:b*c?", null, 1, "x")
        assertTrue(n, !n.contains("/") && !n.contains(":") && !n.contains("*") && !n.contains("?"))
    }

    @Test
    fun namingFallsBackWhenEverythingIsEmpty() {
        assertEquals("sample", WavExport.name("{note}", "x", null, 1, "x"))
    }

    @Test
    fun uniqueNameLeavesAFreeNameAlone() {
        assertEquals("bass_01.wav", WavExport.uniqueName("bass_01.wav", emptySet()))
        assertEquals("bass_01.wav", WavExport.uniqueName("bass_01.wav", setOf("other.wav")))
    }

    @Test
    fun uniqueNameAddsACounterBeforeTheExtension() {
        val taken = setOf("bass_01.wav")
        assertEquals("bass_01_2.wav", WavExport.uniqueName("bass_01.wav", taken))
        assertEquals(
            "bass_01_3.wav",
            WavExport.uniqueName("bass_01.wav", setOf("bass_01.wav", "bass_01_2.wav")),
        )
    }

    @Test
    fun uniqueNameKeepsDigitsInTheStem() {
        assertEquals("take_20261210_120000_2.wav", WavExport.uniqueName("take_20261210_120000.wav", setOf("take_20261210_120000.wav")))
    }

    @Test
    fun uniqueSetLeavesAFreeSetAlone() {
        val names = listOf("t_01.wav", "t_02.wav", "t_03.wav")
        assertEquals(names, WavExport.uniqueSet(names, emptySet()))
        assertEquals(names, WavExport.uniqueSet(names, setOf("other.wav")))
    }

    @Test
    fun uniqueSetMarksEveryChopWhenOneNameIsTaken() {
        // A single export of the same take already owns t_01.wav.
        assertEquals(
            listOf("t_01_2.wav", "t_02_2.wav", "t_03_2.wav"),
            WavExport.uniqueSet(listOf("t_01.wav", "t_02.wav", "t_03.wav"), setOf("t_01.wav")),
        )
    }

    @Test
    fun uniqueSetSkipsToTheNextFreeMarker() {
        assertEquals(
            listOf("t_01_3.wav", "t_02_3.wav"),
            WavExport.uniqueSet(
                listOf("t_01.wav", "t_02.wav"),
                setOf("t_01.wav", "t_01_2.wav", "t_02_2.wav"),
            ),
        )
    }

    @Test
    fun dateStampIsStableForATime() {
        // Built in the default zone, the same zone dateStamp formats in, so it holds on any machine.
        val cal = Calendar.getInstance()
        cal.clear()
        cal.set(2026, Calendar.MARCH, 4, 5, 6, 7)
        assertEquals("20260304_050607", WavExport.dateStamp(cal.time))
    }
}

package xyz.matthettich.resample.audio

import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SegmenterTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private fun source(frames: Int, channels: Int = 2): java.io.File {
        val f = tmp.newFile("master.wav")
        WavWriter(f, 48000, channels).use { w ->
            val data = FloatArray(frames * channels) { i -> ((i % 97) - 48) / 100f }
            w.write(data, 0, data.size)
        }
        return f
    }

    @Test
    fun writesOneFilePerSegment() {
        val src = source(4800)
        val dir = tmp.newFolder("out")
        val files = Segmenter.split(
            src,
            listOf(Segment(0, 1000), Segment(2000, 3000)),
            dir,
        ) { i -> "take_${i + 1}.wav" }
        assertEquals(listOf("take_1.wav", "take_2.wav"), files.map { it.name })
        assertEquals(1000L, WavReader.info(files[0]).frames)
        assertEquals(1000L, WavReader.info(files[1]).frames)
    }

    @Test
    fun samplesMatchTheSourceRange() {
        val src = source(4800)
        val (_, all) = WavReader.readAll(src)
        val dir = tmp.newFolder("out")
        val file = Segmenter.split(src, listOf(Segment(1200, 1800)), dir) { "a.wav" }.single()
        val (_, cut) = WavReader.readAll(file)
        assertEquals(600 * 2, cut.size)
        for (i in cut.indices) assertEquals(all[1200 * 2 + i], cut[i], 0f)
    }

    @Test
    fun clampsSegmentsPastTheEnd() {
        val src = source(1000)
        val dir = tmp.newFolder("out")
        val file = Segmenter.split(src, listOf(Segment(900, 5000)), dir) { "a.wav" }.single()
        assertEquals(100L, WavReader.info(file).frames)
    }

    @Test
    fun skipsEmptySegments() {
        val src = source(1000)
        val dir = tmp.newFolder("out")
        val files = Segmenter.split(src, listOf(Segment(500, 500), Segment(0, 100)), dir) { i -> "t$i.wav" }
        assertEquals(1, files.size)
        assertEquals("t1.wav", files.single().name)
    }

    @Test
    fun noSegmentsWritesNothing() {
        val src = source(1000)
        assertEquals(emptyList<java.io.File>(), Segmenter.split(src, emptyList(), tmp.newFolder("out")) { "x.wav" })
    }

    @Test
    fun writesChopsStraightFromMemory() {
        val data = FloatArray(1000 * 2) { i -> (i % 50) / 50f }
        val dir = tmp.newFolder("chops")
        val files = Segmenter.write(
            data, 2, 48000,
            listOf(Segment(0, 100), Segment(200, 400), Segment(500, 500)),
            dir,
        ) { i -> "c$i.wav" }
        // The empty third segment is skipped.
        assertEquals(listOf("c0.wav", "c1.wav"), files.map { it.name })
        assertEquals(100L, WavReader.info(files[0]).frames)
        assertEquals(200L, WavReader.info(files[1]).frames)
        val (_, cut) = WavReader.readAll(files[1])
        for (i in cut.indices) assertEquals(data[200 * 2 + i], cut[i], 0f)
    }

    @Test
    fun monoSourceStaysMono() {
        val src = source(2000, channels = 1)
        val dir = tmp.newFolder("out")
        val file = Segmenter.split(src, listOf(Segment(0, 500)), dir) { "m.wav" }.single()
        val info = WavReader.info(file)
        assertEquals(1, info.channels)
        assertEquals(500L, info.frames)
    }
}

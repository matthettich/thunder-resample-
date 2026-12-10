package xyz.matthettich.resample.audio

import java.io.File

/**
 * Cuts trigger-mode hits out of the continuous take into one WAV per hit
 * (PLAN.md §2: "Each hit becomes its own take").
 */
object Segmenter {

    /**
     * Writes [segments] of [src] into [dir] as 32-bit float WAVs (the app's internal
     * format; export converts later). Returns the files it wrote, in order.
     */
    fun split(src: File, segments: List<Segment>, dir: File, nameFor: (index: Int) -> String): List<File> {
        if (segments.isEmpty()) return emptyList()
        dir.mkdirs()
        val info = WavReader.info(src)
        val out = ArrayList<File>(segments.size)
        for ((i, seg) in segments.withIndex()) {
            val start = seg.startFrame.coerceIn(0, info.frames)
            val end = seg.endFrame.coerceIn(start, info.frames)
            if (end <= start) continue
            val (_, data) = WavReader.readRange(src, start, end)
            val file = File(dir, nameFor(i))
            WavWriter(file, info.sampleRate, info.channels).use { w ->
                if (data.isNotEmpty()) w.write(data, 0, data.size)
            }
            out.add(file)
        }
        return out
    }

    /**
     * Same, but from samples already in memory (the editor's chop preview). Writes the
     * app's internal 32-bit float WAV; export converts to 16/24/32f later.
     */
    fun write(
        data: FloatArray,
        channels: Int,
        sampleRate: Int,
        segments: List<Segment>,
        dir: File,
        nameFor: (index: Int) -> String,
    ): List<File> {
        dir.mkdirs()
        val total = Dsp.frames(data, channels).toLong()
        val out = ArrayList<File>(segments.size)
        for ((i, seg) in segments.withIndex()) {
            val start = seg.startFrame.coerceIn(0, total)
            val end = seg.endFrame.coerceIn(start, total)
            if (end <= start) continue
            val file = File(dir, nameFor(i))
            WavWriter(file, sampleRate, channels).use { w ->
                w.write(data, (start * channels).toInt(), ((end - start) * channels).toInt())
            }
            out.add(file)
        }
        return out
    }
}

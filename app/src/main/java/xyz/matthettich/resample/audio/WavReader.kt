package xyz.matthettich.resample.audio

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Reads the WAVs this app writes (PCM 16/24, float 32). Tolerates extra chunks. */
object WavReader {

    fun info(file: File): WavInfo = RandomAccessFile(file, "r").use { parse(it).first }

    /** Whole file as interleaved floats. Fine for takes of a few minutes. */
    fun readAll(file: File): Pair<WavInfo, FloatArray> = RandomAccessFile(file, "r").use { raf ->
        val (info, dataOffset) = parse(raf)
        val count = (info.frames * info.channels).toInt()
        val bytes = ByteArray(count * info.format.bytes)
        raf.seek(dataOffset)
        raf.readFully(bytes)
        info to decode(info.format, bytes, count)
    }

    /** Frames [startFrame, endFrame) as interleaved floats; used by trigger-mode splitting. */
    fun readRange(file: File, startFrame: Long, endFrame: Long): Pair<WavInfo, FloatArray> =
        RandomAccessFile(file, "r").use { raf ->
            val (info, dataOffset) = parse(raf)
            val from = startFrame.coerceIn(0, info.frames)
            val to = endFrame.coerceIn(from, info.frames)
            val frames = to - from
            val samples = (frames * info.channels).toInt()
            val bytes = ByteArray(samples * info.format.bytes)
            raf.seek(dataOffset + from * info.channels * info.format.bytes)
            raf.readFully(bytes)
            info to decode(info.format, bytes, samples)
        }

    private fun decode(format: SampleFormat, bytes: ByteArray, samples: Int): FloatArray {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        val out = FloatArray(samples)
        for (i in 0 until samples) {
            out[i] = when (format) {
                SampleFormat.FLOAT32 -> bb.float
                SampleFormat.PCM16 -> bb.short / 32768f
                SampleFormat.PCM24 -> {
                    val lo = bb.get().toInt() and 0xff
                    val mid = bb.get().toInt() and 0xff
                    val hi = bb.get().toInt() // sign-extends
                    ((hi shl 16) or (mid shl 8) or lo) / 8388608f
                }
            }
        }
        return out
    }

    private fun parse(raf: RandomAccessFile): Pair<WavInfo, Long> {
        val head = ByteArray(12)
        raf.readFully(head)
        require(String(head, 0, 4) == "RIFF" && String(head, 8, 4) == "WAVE") { "Not a WAV file" }
        var sampleRate = 0
        var channels = 0
        var bits = 0
        var formatTag = 0
        val chunk = ByteArray(8)
        while (raf.filePointer + 8 <= raf.length()) {
            raf.readFully(chunk)
            val id = String(chunk, 0, 4)
            val size = ByteBuffer.wrap(chunk, 4, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
            if (id == "fmt ") {
                val f = ByteArray(16)
                raf.readFully(f)
                val bb = ByteBuffer.wrap(f).order(ByteOrder.LITTLE_ENDIAN)
                formatTag = bb.short.toInt()
                channels = bb.short.toInt()
                sampleRate = bb.int
                bb.int
                bb.short
                bits = bb.short.toInt()
                raf.seek(raf.filePointer + size - 16 + (size % 2))
            } else if (id == "data") {
                val format = when {
                    formatTag == 3 && bits == 32 -> SampleFormat.FLOAT32
                    formatTag == 1 && bits == 16 -> SampleFormat.PCM16
                    formatTag == 1 && bits == 24 -> SampleFormat.PCM24
                    else -> throw IllegalArgumentException("Unsupported WAV: tag=$formatTag bits=$bits")
                }
                // A file cut short by a crash may claim less (or more) than is there.
                val avail = raf.length() - raf.filePointer
                val dataBytes = minOf(size, avail)
                val frames = dataBytes / (channels * format.bytes)
                return WavInfo(sampleRate, channels, format, frames) to raf.filePointer
            } else {
                raf.seek(raf.filePointer + size + (size % 2))
            }
        }
        throw IllegalArgumentException("No data chunk")
    }
}

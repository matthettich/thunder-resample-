package xyz.matthettich.resample.audio

import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Streams interleaved float samples to a WAV file. Sizes in the header are patched on
 * [updateHeader] (call it every couple of seconds) and on [close], so a crash mid-take
 * still leaves a playable file.
 */
class WavWriter(
    file: File,
    val sampleRate: Int,
    val channels: Int,
    val format: SampleFormat = SampleFormat.FLOAT32,
) : AutoCloseable {
    private val raf = RandomAccessFile(file, "rw")
    private val headerSize: Int
    private val scratch = ByteBuffer.allocate(SCRATCH_BYTES).order(ByteOrder.LITTLE_ENDIAN)
    private var dataBytes = 0L
    private var closed = false

    var framesWritten = 0L
        private set

    init {
        raf.setLength(0)
        val h = buildHeader(0)
        headerSize = h.size
        raf.write(h)
    }

    /**
     * Converts and writes in pieces of [SCRATCH_BYTES]. A whole take arrives in one call
     * from the editor, a GRAB or an export; one buffer the size of the call would double
     * the memory of a save (a 120 s GRAB is 46 MB of samples).
     */
    fun write(samples: FloatArray, offset: Int, count: Int) {
        check(!closed) { "closed" }
        val perPiece = SCRATCH_BYTES / format.bytes
        var pos = offset
        val end = offset + count
        while (pos < end) {
            val n = minOf(perPiece, end - pos)
            scratch.clear()
            for (i in pos until pos + n) {
                val s = samples[i]
                when (format) {
                    SampleFormat.FLOAT32 -> scratch.putFloat(s)
                    SampleFormat.PCM16 -> scratch.putShort(toInt(s, 32767).toShort())
                    SampleFormat.PCM24 -> {
                        val v = toInt(s, 8388607)
                        scratch.put((v and 0xff).toByte())
                        scratch.put(((v shr 8) and 0xff).toByte())
                        scratch.put(((v shr 16) and 0xff).toByte())
                    }
                }
            }
            val bytes = n * format.bytes
            raf.write(scratch.array(), 0, bytes)
            dataBytes += bytes
            pos += n
        }
        framesWritten = dataBytes / (format.bytes * channels)
    }

    fun updateHeader() {
        if (closed) return
        val pos = raf.filePointer
        raf.seek(0)
        raf.write(buildHeader(dataBytes))
        raf.seek(pos)
    }

    override fun close() {
        if (closed) return
        // RIFF chunks must be word aligned.
        if (dataBytes % 2 == 1L) raf.write(0)
        updateHeader()
        closed = true
        raf.close()
    }

    private companion object {
        // A multiple of 2, 3 and 4 bytes, so every format fills it with whole samples.
        const val SCRATCH_BYTES = 60 * 1024
    }

    private fun toInt(s: Float, max: Int): Int {
        val c = if (s > 1f) 1f else if (s < -1f) -1f else s
        return Math.round(c * max)
    }

    private fun buildHeader(data: Long): ByteArray {
        val float = format.isFloat
        val fmtSize = if (float) 18 else 16
        val factSize = if (float) 12 else 0
        val total = 12 + 8 + fmtSize + factSize + 8
        val b = ByteBuffer.allocate(total).order(ByteOrder.LITTLE_ENDIAN)
        val pad = data % 2
        b.put("RIFF".toByteArray())
        b.putInt((total - 8 + data + pad).coerceAtMost(0xFFFFFFFFL).toInt())
        b.put("WAVE".toByteArray())
        b.put("fmt ".toByteArray())
        b.putInt(fmtSize)
        b.putShort((if (float) 3 else 1).toShort())
        b.putShort(channels.toShort())
        b.putInt(sampleRate)
        b.putInt(sampleRate * channels * format.bytes)
        b.putShort((channels * format.bytes).toShort())
        b.putShort(format.bits.toShort())
        if (float) {
            b.putShort(0) // cbSize
            b.put("fact".toByteArray())
            b.putInt(4)
            b.putInt((data / (channels * format.bytes)).toInt())
        }
        b.put("data".toByteArray())
        b.putInt(data.coerceAtMost(0xFFFFFFFFL).toInt())
        return b.array()
    }
}

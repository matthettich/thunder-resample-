package xyz.matthettich.resample.audio

import java.util.concurrent.atomic.AtomicLong

/**
 * Lock-free single-producer / single-consumer ring of float samples.
 * The capture thread writes, the disk thread reads; neither ever blocks or allocates,
 * which is what keeps the audio read loop glitch-free.
 */
class RingBuffer(capacity: Int) {
    private val size: Int = Integer.highestOneBit(maxOf(2, capacity - 1)) shl 1
    private val mask = size - 1
    private val data = FloatArray(size)
    private val writePos = AtomicLong(0)
    private val readPos = AtomicLong(0)

    val capacity: Int get() = size

    fun available(): Int = (writePos.get() - readPos.get()).toInt()

    fun free(): Int = size - available()

    /** Writes up to [count] samples; returns how many fit. The rest are dropped by the caller. */
    fun write(src: FloatArray, offset: Int, count: Int): Int {
        val w = writePos.get()
        val n = minOf(count, size - (w - readPos.get()).toInt())
        if (n <= 0) return 0
        val start = (w and mask.toLong()).toInt()
        val first = minOf(n, size - start)
        System.arraycopy(src, offset, data, start, first)
        if (n > first) System.arraycopy(src, offset + first, data, 0, n - first)
        writePos.lazySet(w + n)
        return n
    }

    /** Reads up to [count] samples into [dst]; returns how many were read. */
    fun read(dst: FloatArray, offset: Int, count: Int): Int {
        val r = readPos.get()
        val n = minOf(count, (writePos.get() - r).toInt())
        if (n <= 0) return 0
        val start = (r and mask.toLong()).toInt()
        val first = minOf(n, size - start)
        System.arraycopy(data, start, dst, offset, first)
        if (n > first) System.arraycopy(data, 0, dst, offset + first, n - first)
        readPos.lazySet(r + n)
        return n
    }
}

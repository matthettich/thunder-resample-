package xyz.matthettich.resample.audio

import java.util.concurrent.atomic.AtomicLong

/**
 * Last-N-seconds buffer behind GRAB (PLAN.md §2).
 *
 * The capture thread only copies samples in with [write]; a GRAB copies them out from
 * another thread. Nothing is allocated or locked here, so the audio loop stays clean.
 * When the buffer is full the oldest samples are overwritten in place: a GRAB that runs
 * longer than the whole window could see its oldest samples change, but copying 120 s
 * takes a few milliseconds, so that cannot happen in practice.
 */
class RetroBuffer(frames: Int, private val channels: Int) {
    private val capacity = maxOf(1, frames)
    private val data = FloatArray(capacity * channels)
    private val writePos = AtomicLong(0)

    /** Frames that can still be grabbed (0 until the buffer first fills). */
    fun availableFrames(): Int {
        val w = writePos.get()
        return if (w >= capacity) capacity else w.toInt()
    }

    fun framesWritten(): Long = writePos.get()

    /** Writes [count] interleaved samples, keeping only the newest [capacity] frames. */
    fun write(src: FloatArray, offset: Int, count: Int) {
        if (count <= 0 || channels <= 0) return
        var frames = count / channels
        if (frames <= 0) return
        var srcIndex = offset
        var w = writePos.get()
        if (frames > capacity) {
            // A block bigger than the window: drop the oldest part, keep the tail.
            val drop = frames - capacity
            srcIndex += drop * channels
            frames = capacity
            w += drop
        }
        val dstFrame = (w % capacity).toInt()
        val first = minOf(frames, capacity - dstFrame)
        System.arraycopy(src, srcIndex, data, dstFrame * channels, first * channels)
        val rest = frames - first
        if (rest > 0) System.arraycopy(src, srcIndex + first * channels, data, 0, rest * channels)
        writePos.lazySet(w + frames)
    }

    /**
     * Copies up to [frames] newest frames into [dst], oldest first.
     * Returns the number of samples written. Called off the capture thread.
     */
    fun copyLast(frames: Int, dst: FloatArray): Int {
        if (frames <= 0 || channels <= 0) return 0
        val w = writePos.get()
        val have = if (w >= capacity) capacity else w.toInt()
        val n = minOf(frames, have)
        if (n <= 0) return 0
        val samples = n * channels
        require(dst.size >= samples) { "buffer too small: ${dst.size} < $samples" }
        val startFrame = ((w - n) % capacity).toInt()
        val first = minOf(n, capacity - startFrame)
        System.arraycopy(data, startFrame * channels, dst, 0, first * channels)
        val rest = n - first
        if (rest > 0) System.arraycopy(data, 0, dst, first * channels, rest * channels)
        return samples
    }
}

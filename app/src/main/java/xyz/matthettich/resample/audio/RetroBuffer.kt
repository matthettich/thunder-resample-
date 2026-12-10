package xyz.matthettich.resample.audio

import java.util.concurrent.atomic.AtomicLong

/**
 * Last-N-seconds buffer behind GRAB (PLAN.md §2).
 *
 * The capture thread only copies samples in with [write]; a GRAB copies them out from
 * another thread. Nothing is allocated or locked here, so the audio loop stays clean.
 *
 * The store is [guardFrames] longer than the window a GRAB may read. Without that slack
 * the oldest frame of a full-window GRAB is exactly where the capture thread writes
 * next, and a block landing mid-copy puts new audio at the start of the grab. With it,
 * the writer needs [guardFrames] of audio (100 ms by default) to reach the copied
 * region, and copying the largest window takes far less than that.
 */
class RetroBuffer(frames: Int, private val channels: Int, guardFrames: Int = 4800) {
    private val capacity = maxOf(1, frames)
    private val size = capacity + maxOf(0, guardFrames)
    private val data = FloatArray(size * channels)
    private val writePos = AtomicLong(0)

    /** Frames that can be grabbed right now (grows until the window is full). */
    fun availableFrames(): Int {
        val w = writePos.get()
        return if (w >= capacity) capacity else w.toInt()
    }

    fun framesWritten(): Long = writePos.get()

    /** Writes [count] interleaved samples, keeping only the newest frames. */
    fun write(src: FloatArray, offset: Int, count: Int) {
        if (count <= 0 || channels <= 0) return
        var frames = count / channels
        if (frames <= 0) return
        var srcIndex = offset
        var w = writePos.get()
        if (frames > size) {
            // A block bigger than the store: drop the oldest part, keep the tail.
            val drop = frames - size
            srcIndex += drop * channels
            frames = size
            w += drop
        }
        val dstFrame = (w % size).toInt()
        val first = minOf(frames, size - dstFrame)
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
        val startFrame = ((w - n) % size).toInt()
        val first = minOf(n, size - startFrame)
        System.arraycopy(data, startFrame * channels, dst, 0, first * channels)
        val rest = n - first
        if (rest > 0) System.arraycopy(data, 0, dst, first * channels, rest * channels)
        return samples
    }
}

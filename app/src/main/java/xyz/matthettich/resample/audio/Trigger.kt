package xyz.matthettich.resample.audio

import kotlin.math.pow

/** A hit found by [Trigger], in frames of the continuous take. */
data class Segment(val startFrame: Long, val endFrame: Long) {
    val frames: Long get() = endFrame - startFrame
}

/**
 * Threshold gate for trigger mode (PLAN.md §2): a segment opens when the block peak
 * crosses the threshold and closes after [holdMs] below it. The capture thread only
 * marks frame positions; files are cut afterwards, off the audio thread.
 *
 * [process] allocates nothing: marks live in preallocated arrays.
 */
class Trigger(
    private val sampleRate: Int,
    thresholdDb: Float = -50f,
    holdMs: Int = 1500,
    preRollMs: Int = 100,
) {
    companion object {
        /** Anything shorter than this is a click or a door slam, not a take. */
        private const val MIN_SEGMENT_MS = 20
        /** Kept after the last loud block so a note's release is not cut off. */
        private const val TAIL_MS = 100
        private const val MAX_SEGMENTS = 512
    }

    val threshold: Float = 10f.pow(thresholdDb / 20f).coerceIn(0f, 1f)

    private val holdFrames = sampleRate.toLong() * holdMs / 1000
    private val preRollFrames = sampleRate.toLong() * preRollMs / 1000
    private val minFrames = sampleRate.toLong() * MIN_SEGMENT_MS / 1000
    private val tailFrames = sampleRate.toLong() * TAIL_MS / 1000
    private val starts = LongArray(MAX_SEGMENTS)
    private val ends = LongArray(MAX_SEGMENTS)

    /** Hits kept so far; read by the UI, written by the capture thread. */
    @Volatile var count: Int = 0
        private set

    /** True between a hit and its auto-stop. */
    @Volatile var active: Boolean = false
        private set

    @Volatile var framesSeen: Long = 0
        private set

    private var open = false
    private var start = 0L
    private var firstLoud = 0L
    private var lastLoud = 0L

    /**
     * Called once per captured block. [peak] is the largest absolute sample in it,
     * [blockFrames] the number of frames.
     */
    fun process(peak: Float, blockFrames: Int) {
        if (blockFrames <= 0) return
        val before = framesSeen
        framesSeen = before + blockFrames
        if (!open) {
            if (peak >= threshold) {
                open = true
                active = true
                start = if (before > preRollFrames) before - preRollFrames else 0L
                firstLoud = before
                lastLoud = framesSeen
            }
            return
        }
        if (peak >= threshold) {
            lastLoud = framesSeen
        } else if (framesSeen - lastLoud >= holdFrames) {
            closeAt(lastLoud)
        }
    }

    /** Ends an open segment when capture stops. */
    fun close() {
        if (open) closeAt(lastLoud)
    }

    /** Hits so far. Allocates, so call it off the audio thread. */
    fun segments(): List<Segment> {
        val n = count
        return (0 until n).map { Segment(starts[it], ends[it]) }
    }

    private fun closeAt(loudEnd: Long) {
        open = false
        active = false
        // Measure only the loud part. The pre-roll and the tail are both longer than the
        // minimum, so counting either one would let every click through.
        if (loudEnd - firstLoud >= minFrames && count < MAX_SEGMENTS) {
            starts[count] = start
            // The tail can run past the captured audio; splitting clamps it to the file.
            ends[count] = loudEnd + tailFrames
            count++
        }
    }
}

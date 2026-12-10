package xyz.matthettich.resample.audio

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow

/**
 * Sample-domain edits for the take editor (PLAN.md §2). Every function is pure Kotlin on
 * interleaved float samples, so all of it runs (and is tested) on the JVM.
 */
object Dsp {

    /** Frames that fit in [data] for [channels]. */
    fun frames(data: FloatArray, channels: Int): Int = if (channels <= 0) 0 else data.size / channels

    /** Copies frames [startFrame, endFrame); frames outside the take are clamped. */
    fun trim(data: FloatArray, channels: Int, startFrame: Int, endFrame: Int): FloatArray {
        val total = frames(data, channels)
        val from = startFrame.coerceIn(0, total)
        val to = endFrame.coerceIn(from, total)
        return data.copyOfRange(from * channels, to * channels)
    }

    fun peak(data: FloatArray): Float {
        var p = 0f
        for (s in data) {
            val a = abs(s)
            if (a > p) p = a
        }
        return p
    }

    fun peakDb(data: FloatArray): Float = Levels.toDb(peak(data))

    /**
     * Fade over the first [ms] milliseconds. Raised-cosine so there is no click at either
     * end of the ramp.
     */
    fun fadeIn(data: FloatArray, channels: Int, sampleRate: Int, ms: Int) {
        val ramp = rampFrames(sampleRate, ms, frames(data, channels))
        for (f in 0 until ramp) {
            val g = 0.5f - 0.5f * cos(Math.PI * f / ramp).toFloat()
            for (c in 0 until channels) data[f * channels + c] *= g
        }
    }

    /** Fade over the last [ms] milliseconds. */
    fun fadeOut(data: FloatArray, channels: Int, sampleRate: Int, ms: Int) {
        val total = frames(data, channels)
        val ramp = rampFrames(sampleRate, ms, total)
        for (i in 0 until ramp) {
            val f = total - ramp + i
            // cos goes 1 → 0 over the ramp, mirrored from fadeIn.
            val g = 0.5f + 0.5f * cos(Math.PI * i / ramp).toFloat()
            for (c in 0 until channels) data[f * channels + c] *= g
        }
    }

    private fun rampFrames(sampleRate: Int, ms: Int, total: Int): Int {
        if (ms <= 0 || sampleRate <= 0) return 0
        return min(total.toLong(), sampleRate.toLong() * ms / 1000L).toInt().coerceAtLeast(0)
    }

    /**
     * Scales the whole take so its loudest sample sits at [targetDb] (default −0.3 dBFS).
     * Never boosts a take that already peaks louder. Returns the gain applied (linear).
     */
    fun normalize(data: FloatArray, targetDb: Float = -0.3f): Float {
        val p = peak(data)
        if (p <= 0f) return 1f
        val target = 10f.pow(targetDb / 20f)
        if (p >= target) return 1f
        val gain = target / p
        for (i in data.indices) data[i] *= gain
        return gain
    }

    /** Subtracts the mean of each channel, removing DC offset. */
    fun removeDc(data: FloatArray, channels: Int) {
        if (channels <= 0) return
        val total = frames(data, channels)
        if (total == 0) return
        val sums = DoubleArray(channels)
        for (f in 0 until total) for (c in 0 until channels) sums[c] += data[f * channels + c]
        val means = DoubleArray(channels) { sums[it] / total }
        for (f in 0 until total) for (c in 0 until channels) data[f * channels + c] -= means[c].toFloat()
    }

    /** Reverses the take frame by frame, so the channels stay together. */
    fun reverse(data: FloatArray, channels: Int) {
        val total = frames(data, channels)
        val tmp = FloatArray(channels)
        for (f in 0 until total / 2) {
            val other = total - 1 - f
            for (c in 0 until channels) {
                tmp[c] = data[f * channels + c]
                data[f * channels + c] = data[other * channels + c]
                data[other * channels + c] = tmp[c]
            }
        }
    }

    /**
     * Nearest frame at or before [frame] where the mono sum crosses zero, searched within
     * [window] frames. Returns [frame] when nothing is found. Trim handles use this to
     * avoid clicks.
     */
    fun nearestZeroCrossing(data: FloatArray, channels: Int, frame: Int, window: Int = 512): Int {
        val total = frames(data, channels)
        if (total < 2) return 0
        val start = frame.coerceIn(0, total - 1)
        val from = maxOf(1, start - window)
        for (f in start downTo from) {
            val prev = mono(data, channels, f - 1)
            val cur = mono(data, channels, f)
            if ((prev <= 0f && cur >= 0f) || (prev >= 0f && cur <= 0f)) return f
        }
        // Also look just after, so a handle at the very start still lands on a crossing.
        val to = min(total - 1, start + window)
        for (f in start + 1..to) {
            val prev = mono(data, channels, f - 1)
            val cur = mono(data, channels, f)
            if ((prev <= 0f && cur >= 0f) || (prev >= 0f && cur <= 0f)) return f
        }
        return start
    }

    fun mono(data: FloatArray, channels: Int, frame: Int): Float {
        var sum = 0f
        for (c in 0 until channels) sum += data[frame * channels + c]
        return sum / channels
    }

    /** Averages channels down to mono. */
    fun toMono(data: FloatArray, channels: Int): FloatArray {
        if (channels <= 1) return data.copyOf()
        val total = frames(data, channels)
        val out = FloatArray(total)
        for (f in 0 until total) out[f] = mono(data, channels, f)
        return out
    }

    /**
     * Splits on silence: windows whose peak is below [thresholdDb] separate takes.
     * [minGapMs] joins hits that are closer than the gap; [minLengthMs] drops scraps.
     */
    fun silenceChop(
        data: FloatArray,
        channels: Int,
        sampleRate: Int,
        thresholdDb: Float = -50f,
        minGapMs: Int = 250,
        minLengthMs: Int = 80,
        padMs: Int = 20,
    ): List<Segment> {
        val total = frames(data, channels)
        if (total <= 0) return emptyList()
        val threshold = 10f.pow(thresholdDb / 20f)
        val minGap = sampleRate.toLong() * minGapMs / 1000
        val minLength = sampleRate.toLong() * minLengthMs / 1000
        val pad = sampleRate.toLong() * padMs / 1000
        return scanSilence(data, channels, sampleRate, threshold, minGap, minLength, pad)
    }

    private fun scanSilence(
        data: FloatArray,
        channels: Int,
        sampleRate: Int,
        threshold: Float,
        minGap: Long,
        minLength: Long,
        pad: Long,
    ): List<Segment> {
        val total = frames(data, channels).toLong()
        val hop = maxOf(1, sampleRate / 100)
        val out = mutableListOf<Segment>()
        var start = -1L
        var lastLoud = -1L
        fun close() {
            if (start >= 0 && lastLoud > start) {
                val s = maxOf(0L, start - pad)
                val e = minOf(total, lastLoud + pad)
                if (e - s >= minLength) out.add(Segment(s, e))
            }
            start = -1
            lastLoud = -1
        }
        var from = 0
        while (from < total) {
            val to = minOf(total.toLong(), (from + hop).toLong()).toInt()
            var p = 0f
            for (f in from until to) for (c in 0 until channels) {
                val a = abs(data[f * channels + c])
                if (a > p) p = a
            }
            if (p >= threshold) {
                if (start < 0) start = from.toLong()
                lastLoud = to.toLong()
            } else if (start >= 0 && from - lastLoud > minGap) {
                close()
            }
            from += hop
        }
        close()
        return out
    }

    /**
     * Splits on transients: frames where the short-term energy jumps by [sensitivity]
     * times the running average start a new take. Good for drum loops and riffs.
     */
    fun transientChop(
        data: FloatArray,
        channels: Int,
        sampleRate: Int,
        sensitivity: Float = 2.5f,
        minGapMs: Int = 120,
        minLengthMs: Int = 60,
    ): List<Segment> {
        val total = frames(data, channels)
        if (total <= 0) return emptyList()
        val hop = maxOf(1, sampleRate / 100)
        val minGap = sampleRate.toLong() * minGapMs / 1000
        val minLength = sampleRate.toLong() * minLengthMs / 1000
        val energy = energyEnvelope(data, channels, hop)
        if (energy.isEmpty()) return emptyList()
        val onsets = mutableListOf(0L)
        var running = 0.0
        for (i in energy.indices) {
            val e = energy[i]
            val avg = if (i == 0) 0.0 else running / i
            if (i > 0 && e > 1e-9 && e > avg * sensitivity && (i.toLong() * hop - onsets.last()) >= minGap) {
                onsets.add(i.toLong() * hop)
            }
            running += e
        }
        val out = mutableListOf<Segment>()
        for (i in onsets.indices) {
            val start = onsets[i]
            val end = if (i + 1 < onsets.size) onsets[i + 1] else total.toLong()
            if (end - start >= minLength) out.add(Segment(start, end))
        }
        return out
    }

    private fun energyEnvelope(data: FloatArray, channels: Int, hop: Int): DoubleArray {
        val total = frames(data, channels)
        val n = (total + hop - 1) / hop
        val out = DoubleArray(n)
        for (w in 0 until n) {
            val from = w * hop
            val to = min(total, from + hop)
            var sum = 0.0
            for (f in from until to) {
                val m = mono(data, channels, f).toDouble()
                sum += m * m
            }
            out[w] = sum / maxOf(1, to - from)
        }
        return out
    }
}

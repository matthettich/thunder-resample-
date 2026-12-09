package xyz.matthettich.resample.audio

import kotlin.math.abs

/** Min/max overview of a take, one pair per screen column, channels mixed to mono. */
class Waveform(val mins: FloatArray, val maxs: FloatArray, val peak: Float) {
    val columns: Int get() = mins.size
    val isSilent: Boolean get() = peak == 0f

    companion object {
        fun of(data: FloatArray, channels: Int, columns: Int): Waveform {
            val frames = if (channels > 0) data.size / channels else 0
            val cols = maxOf(1, minOf(columns, maxOf(frames, 1)))
            val mins = FloatArray(cols)
            val maxs = FloatArray(cols)
            var peak = 0f
            for (c in 0 until cols) {
                val from = (c.toLong() * frames / cols).toInt()
                val to = maxOf(from + 1, ((c + 1).toLong() * frames / cols).toInt()).coerceAtMost(frames)
                var lo = 0f
                var hi = 0f
                for (f in from until to) {
                    var sum = 0f
                    for (ch in 0 until channels) {
                        val s = data[f * channels + ch]
                        if (abs(s) > peak) peak = abs(s)
                        sum += s
                    }
                    val m = sum / channels
                    if (m < lo) lo = m
                    if (m > hi) hi = m
                }
                mins[c] = lo
                maxs[c] = hi
            }
            return Waveform(mins, maxs, peak)
        }
    }
}

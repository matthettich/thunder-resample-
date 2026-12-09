package xyz.matthettich.resample.audio

import kotlin.math.abs
import kotlin.math.log10

object Levels {
    /** Peak of each channel of an interleaved block, written into [out] (size >= channels). */
    fun peaks(samples: FloatArray, count: Int, channels: Int, out: FloatArray) {
        for (c in 0 until channels) out[c] = 0f
        var i = 0
        while (i < count) {
            for (c in 0 until channels) {
                val a = abs(samples[i + c])
                if (a > out[c]) out[c] = a
            }
            i += channels
        }
    }

    fun toDb(linear: Float): Float = if (linear <= 1e-6f) -120f else 20f * log10(linear)

    /** Maps a linear peak to 0..1 on a -60..0 dBFS meter scale. */
    fun meter(linear: Float): Float = ((toDb(linear) + 60f) / 60f).coerceIn(0f, 1f)
}

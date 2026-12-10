package xyz.matthettich.resample.data

import java.util.Locale

/**
 * Disk-use maths for takes. Pure Kotlin, so the sizing is unit-tested on the JVM.
 *
 * A take is a 32-bit float WAV in app-private storage: 48 kHz stereo is about 22 MB per
 * minute. A full disk stops the writer mid-take, so REC is refused while the free space is
 * under [MIN_FREE_BYTES]: about nine minutes of audio plus room for the system.
 */
object Storage {
    const val BYTES_PER_SAMPLE = 4
    const val SAMPLE_RATE = 48_000
    const val CHANNELS = 2
    const val MB = 1024L * 1024
    const val MIN_FREE_BYTES = 200 * MB

    /** Bytes one minute of the app's own takes needs. */
    fun bytesPerMinute(sampleRate: Int = SAMPLE_RATE, channels: Int = CHANNELS): Long =
        sampleRate.toLong() * 60 * channels * BYTES_PER_SAMPLE

    /** Whole minutes that fit in [freeBytes]; 0 for a format that makes no sense. */
    fun minutesAvailable(freeBytes: Long, sampleRate: Int = SAMPLE_RATE, channels: Int = CHANNELS): Long {
        val perMinute = bytesPerMinute(sampleRate, channels)
        return if (perMinute <= 0) 0 else freeBytes / perMinute
    }

    /** "840 kB", "22.0 MB", "1.10 GB" for the takes list and the low-space message. */
    fun size(bytes: Long): String {
        val b = if (bytes < 0) 0 else bytes
        return when {
            b < 1024 -> "$b B"
            b < MB -> String.format(Locale.US, "%.0f kB", b / 1024.0)
            b < 1024 * MB -> String.format(Locale.US, "%.1f MB", b / MB.toDouble())
            else -> String.format(Locale.US, "%.2f GB", b / (1024.0 * MB))
        }
    }

    /** Why REC must not start with [freeBytes] left, or null when there is room. */
    fun refusal(freeBytes: Long): String? {
        if (freeBytes >= MIN_FREE_BYTES) return null
        return "Only ${size(freeBytes)} free. Recording needs at least ${size(MIN_FREE_BYTES)} " +
            "free; delete some takes and try again."
    }
}

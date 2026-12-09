package xyz.matthettich.resample.audio

enum class SampleFormat(val bits: Int, val isFloat: Boolean) {
    PCM16(16, false),
    PCM24(24, false),
    FLOAT32(32, true);

    val bytes: Int get() = bits / 8
}

data class WavInfo(
    val sampleRate: Int,
    val channels: Int,
    val format: SampleFormat,
    val frames: Long,
) {
    val durationMs: Long get() = if (sampleRate == 0) 0 else frames * 1000 / sampleRate
}

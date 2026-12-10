package xyz.matthettich.resample.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlin.math.PI
import kotlin.math.sin

/**
 * Two seconds of 440 Hz at -12 dBFS, explicitly capturable by anyone. Tap it while
 * recording: if the take shows the tone, capture works and a silent synth app is
 * blocking capture; if the tone is missing too, the capture path itself is broken.
 */
object TestTone {
    fun play() {
        Thread({
            val rate = 48000
            val data = FloatArray(rate * 2) { i ->
                val env = minOf(1f, i / 480f, (rate * 2 - i) / 480f) // 10 ms fades, no clicks
                0.25f * env * sin(2.0 * PI * 440.0 * i / rate).toFloat()
            }
            // Built inside the try: the builder throws on some devices, and this runs on a
            // plain thread where an escaped exception would take the whole app down.
            var track: AudioTrack? = null
            try {
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_ALL)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(rate)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                            .build()
                    )
                    .setBufferSizeInBytes(data.size * 4)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(data, 0, data.size, AudioTrack.WRITE_BLOCKING)
                track.play()
                Thread.sleep(2200)
                track.stop()
            } catch (_: Exception) {
                // Best effort: a missing test tone is not worth reporting.
            } finally {
                track?.release()
            }
        }, "resample-tone").start()
    }
}

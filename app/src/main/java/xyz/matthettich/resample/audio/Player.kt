package xyz.matthettich.resample.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.io.File

/**
 * Plays a take through AudioTrack so float WAVs play exactly as written
 * (MediaPlayer's WAV support for float varies by device).
 */
class Player {
    @Volatile private var thread: Thread? = null
    @Volatile private var playing = false

    val isPlaying: Boolean get() = playing

    fun play(file: File, onDone: () -> Unit) {
        stop()
        playing = true
        thread = Thread({
            var track: AudioTrack? = null
            try {
                val (info, data) = WavReader.readAll(file)
                val mask = if (info.channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
                val min = AudioTrack.getMinBufferSize(info.sampleRate, mask, AudioFormat.ENCODING_PCM_FLOAT)
                track = AudioTrack.Builder()
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            // The manifest sets allowAudioPlaybackCapture=false, so previews
                            // never end up inside a new take.
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                            .build()
                    )
                    .setAudioFormat(
                        AudioFormat.Builder()
                            .setSampleRate(info.sampleRate)
                            .setChannelMask(mask)
                            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                            .build()
                    )
                    .setBufferSizeInBytes(maxOf(min, 4096) * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build()
                track.play()
                var pos = 0
                val chunk = 4096
                while (playing && pos < data.size) {
                    val n = track.write(data, pos, minOf(chunk, data.size - pos), AudioTrack.WRITE_BLOCKING)
                    if (n <= 0) break
                    pos += n
                }
                if (playing) track.stop() else track.pause()
            } catch (_: Exception) {
            } finally {
                track?.release()
                playing = false
                onDone()
            }
        }, "resample-player").apply { start() }
    }

    fun stop() {
        playing = false
        thread?.join(500)
        thread = null
    }
}

package xyz.matthettich.resample.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.io.File

/**
 * Plays a take through AudioTrack so float WAVs play exactly as written
 * (MediaPlayer's float WAV support varies by device). Falls back to a 16-bit track
 * if the device won't open a float one. Errors are reported, never swallowed.
 */
class Player {
    @Volatile private var thread: Thread? = null
    @Volatile private var playing = false
    @Volatile private var track: AudioTrack? = null
    @Volatile private var totalFrames = 0L

    val isPlaying: Boolean get() = playing

    /** 0..1 position of the playhead, for the waveform. */
    fun progress(): Float {
        val t = track ?: return 0f
        val total = totalFrames
        if (total <= 0) return 0f
        return try {
            ((t.playbackHeadPosition.toLong() and 0xFFFFFFFFL).toFloat() / total).coerceIn(0f, 1f)
        } catch (_: IllegalStateException) {
            0f
        }
    }

    fun play(file: File, onDone: (error: String?) -> Unit) {
        stop()
        playing = true
        thread = Thread({
            var error: String? = null
            var t: AudioTrack? = null
            try {
                val (info, data) = WavReader.readAll(file)
                if (data.isEmpty()) throw IllegalStateException("Take is empty")
                totalFrames = info.frames
                val mask = if (info.channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
                t = build(info.sampleRate, mask, AudioFormat.ENCODING_PCM_FLOAT)
                if (t != null) {
                    track = t
                    t.play()
                    var pos = 0
                    while (playing && pos < data.size) {
                        val n = t.write(data, pos, minOf(4096, data.size - pos), AudioTrack.WRITE_BLOCKING)
                        if (n < 0) throw IllegalStateException("AudioTrack write error $n")
                        pos += n
                    }
                } else {
                    t = build(info.sampleRate, mask, AudioFormat.ENCODING_PCM_16BIT)
                        ?: throw IllegalStateException("Couldn't open audio output")
                    track = t
                    t.play()
                    val block = ShortArray(4096)
                    var pos = 0
                    while (playing && pos < data.size) {
                        val n = minOf(block.size, data.size - pos)
                        for (i in 0 until n) block[i] = (data[pos + i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                        val w = t.write(block, 0, n, AudioTrack.WRITE_BLOCKING)
                        if (w < 0) throw IllegalStateException("AudioTrack write error $w")
                        pos += w
                    }
                }
                if (playing) {
                    // stop() plays out what's buffered; wait for the head to reach the end.
                    t.stop()
                    val end = System.currentTimeMillis() + 2000
                    while (playing && progress() < 0.999f && System.currentTimeMillis() < end) Thread.sleep(20)
                } else {
                    t.pause()
                    t.flush()
                }
            } catch (e: Exception) {
                error = "Playback failed: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                track = null
                t?.release()
                playing = false
                onDone(error)
            }
        }, "resample-player").apply { start() }
    }

    fun stop() {
        playing = false
        thread?.join(500)
        thread = null
    }

    private fun build(rate: Int, mask: Int, encoding: Int): AudioTrack? = try {
        val min = AudioTrack.getMinBufferSize(rate, mask, encoding)
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    // Previews never end up inside a new take.
                    .setAllowedCapturePolicy(AudioAttributes.ALLOW_CAPTURE_BY_NONE)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(rate)
                    .setChannelMask(mask)
                    .setEncoding(encoding)
                    .build()
            )
            .setBufferSizeInBytes(maxOf(if (min > 0) min * 2 else 0, 16384))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        if (t.state == AudioTrack.STATE_INITIALIZED) t else { t.release(); null }
    } catch (_: Exception) {
        null
    }
}

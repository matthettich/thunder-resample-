package xyz.matthettich.resample.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.io.File

/**
 * Plays a take, or an in-memory slice of one, through AudioTrack so float WAVs play
 * exactly as written (MediaPlayer's float WAV support varies by device). Falls back to a
 * 16-bit track if the device won't open a float one. Errors are reported, never swallowed.
 */
class Player {
    @Volatile private var thread: Thread? = null
    @Volatile private var playing = false
    @Volatile private var track: AudioTrack? = null
    @Volatile private var totalFrames = 0L
    // The head keeps counting across loops, so a looping track must wrap it by the length.
    @Volatile private var looping = false

    val isPlaying: Boolean get() = playing

    /** 0..1 position of the playhead, for the waveform. */
    fun progress(): Float {
        val t = track ?: return 0f
        val total = totalFrames
        if (total <= 0) return 0f
        return try {
            var head = t.playbackHeadPosition.toLong() and 0xFFFFFFFFL
            if (looping) head %= total
            (head.toFloat() / total).coerceIn(0f, 1f)
        } catch (_: IllegalStateException) {
            0f
        }
    }

    /** Plays a whole take from disk. */
    fun play(file: File, onDone: (error: String?) -> Unit) {
        stop()
        playing = true
        thread = Thread({
            var error: String? = null
            try {
                val (info, data) = WavReader.readAll(file)
                if (data.isEmpty()) throw IllegalStateException("Take is empty")
                error = stream(data, info.channels, info.sampleRate, repeat = false)
            } catch (e: Exception) {
                error = "Playback failed: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                finish(error, onDone)
            }
        }, "resample-player").apply { start() }
    }

    /**
     * Plays interleaved float samples (editor preview). [repeat] loops until [stop];
     * otherwise playback finishes and reports.
     */
    fun playSamples(samples: FloatArray, channels: Int, sampleRate: Int, repeat: Boolean, onDone: (String?) -> Unit) {
        stop()
        playing = true
        thread = Thread({
            var error: String? = null
            try {
                if (samples.isEmpty()) throw IllegalStateException("Nothing to play")
                error = stream(samples, channels, sampleRate, repeat)
            } catch (e: Exception) {
                error = "Playback failed: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                finish(error, onDone)
            }
        }, "resample-player").apply { start() }
    }

    private fun finish(error: String?, onDone: (String?) -> Unit) {
        track = null
        playing = false
        onDone(error)
    }

    private fun stream(data: FloatArray, channels: Int, sampleRate: Int, repeat: Boolean): String? {
        // Set before the track is published, so progress() never pairs a track with stale length.
        totalFrames = if (channels > 0) (data.size / channels).toLong() else 0L
        looping = repeat
        val mask = if (channels == 1) AudioFormat.CHANNEL_OUT_MONO else AudioFormat.CHANNEL_OUT_STEREO
        var t = build(sampleRate, mask, AudioFormat.ENCODING_PCM_FLOAT)
        val floatTrack = t != null
        if (t == null) t = build(sampleRate, mask, AudioFormat.ENCODING_PCM_16BIT)
        if (t == null) return "Couldn't open audio output"
        track = t
        t.play()
        var error: String? = null
        try {
            var pos = 0
            if (floatTrack) {
                val block = 4096
                while (playing) {
                    val n = minOf(block, data.size - pos)
                    val w = t.write(data, pos, n, AudioTrack.WRITE_BLOCKING)
                    if (w < 0) return "AudioTrack write error $w"
                    pos += w
                    if (pos >= data.size) {
                        if (!repeat) break
                        pos = 0
                    }
                }
            } else {
                val block = ShortArray(4096)
                while (playing) {
                    val n = minOf(block.size, data.size - pos)
                    for (i in 0 until n) block[i] = (data[pos + i].coerceIn(-1f, 1f) * 32767f).toInt().toShort()
                    val w = t.write(block, 0, n, AudioTrack.WRITE_BLOCKING)
                    if (w < 0) return "AudioTrack write error $w"
                    pos += w
                    if (pos >= data.size) {
                        if (!repeat) break
                        pos = 0
                    }
                }
            }
            if (playing && !repeat) {
                // AudioTrack resets its playback head to zero in stop(), so progress() cannot
                // say when the queue has played out (polling it always waited the full 2 s).
                // Wait for the queued audio instead, then stop.
                val queued = if (t.bufferSizeInFrames > 0) t.bufferSizeInFrames else 0
                var waitMs = minOf(500L, queued * 1000L / sampleRate.coerceAtLeast(1))
                while (waitMs > 0 && playing) {
                    val step = minOf(20L, waitMs)
                    Thread.sleep(step)
                    waitMs -= step
                }
                t.stop()
            }
        } catch (_: IllegalStateException) {
            // Released by stop(); nothing to report.
        } finally {
            try {
                t.pause()
                t.flush()
            } catch (_: IllegalStateException) {
            }
            t.release()
        }
        return error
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

package xyz.matthettich.resample.capture

import android.annotation.SuppressLint
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.os.Process
import xyz.matthettich.resample.audio.RetroBuffer
import xyz.matthettich.resample.audio.RingBuffer
import xyz.matthettich.resample.audio.Trigger
import xyz.matthettich.resample.audio.WavWriter
import java.io.File
import kotlin.math.abs

/**
 * Records device playback (PLAN.md §4.5–4.7). Two threads:
 *  - capture: AudioRecord → RingBuffer. No allocation, locks, I/O or logging in its loop.
 *  - writer:  RingBuffer → WAV on disk, header patched every ~2 s.
 * The UI polls the @Volatile fields; nothing calls back out of the capture loop.
 */
class CaptureEngine(
    private val projection: MediaProjection,
    private val outFile: File,
    private val force16Bit: Boolean = false,
    /** Seconds kept for GRAB; the buffer is preallocated once, on the calling thread. */
    grabSeconds: Int = 60,
    /** Threshold gate in trigger mode, or null for plain REC. */
    val trigger: Trigger? = null,
) {
    companion object {
        const val SAMPLE_RATE = 48000
        const val CHANNELS = 2
        private const val BLOCK_FRAMES = 480 // 10 ms
        private const val HEADER_EVERY_MS = 2000L
        /** ~1 s of empty reads means the stream is dead, not just slow to start. */
        private const val MAX_EMPTY_READS = 100
    }

    @Volatile var peakL = 0f
    @Volatile var peakR = 0f
    @Volatile var clipped = false
    /** Loudest sample since start: tells "no data at all" apart from "data, but silent". */
    @Volatile var maxPeak = 0f
    @Volatile var reads = 0L
    @Volatile var framesCaptured = 0L
    @Volatile var silentFrames = 0L
    @Volatile var overruns = 0
    @Volatile var error: String? = null
    var usingFloat = true
        private set
    var sampleRate = SAMPLE_RATE
        private set

    @Volatile private var running = false
    private var record: AudioRecord? = null
    private var captureThread: Thread? = null
    private var writerThread: Thread? = null
    // 4 s of headroom for the disk thread.
    private val ring = RingBuffer(SAMPLE_RATE * CHANNELS * 4)
    // GRAB window (PLAN.md §2). Written by the capture thread, read by a GRAB thread.
    private val retro = RetroBuffer(grabSeconds.coerceIn(1, 120) * SAMPLE_RATE, CHANNELS)

    /** Throws IllegalStateException with a readable message if capture can't start. */
    fun start() {
        val rec = (if (force16Bit) null else buildRecord(AudioFormat.ENCODING_PCM_FLOAT))?.also { usingFloat = true }
            ?: buildRecord(AudioFormat.ENCODING_PCM_16BIT)?.also { usingFloat = false }
            ?: throw IllegalStateException("Couldn't open device audio capture")
        record = rec
        sampleRate = rec.sampleRate
        val writer = WavWriter(outFile, sampleRate, CHANNELS)
        running = true
        rec.startRecording()
        if (rec.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            running = false
            writer.close()
            rec.release()
            record = null
            throw IllegalStateException("Audio capture didn't start")
        }
        captureThread = Thread({ captureLoop(rec) }, "resample-capture").apply { start() }
        writerThread = Thread({ writerLoop(writer) }, "resample-writer").apply { start() }
    }

    fun stop() {
        if (!running && record == null) return
        running = false
        val rec = record
        record = null
        // Unblocks the capture thread's read(READ_BLOCKING).
        try { rec?.stop() } catch (_: IllegalStateException) { }
        val capture = captureThread
        captureThread = null
        capture?.join(1000)
        // The capture thread owns the trigger marks. Close an open hit only after that
        // thread has stopped, or a hit could be closed twice or read half-written.
        trigger?.close()
        val writer = writerThread
        writerThread = null
        writer?.join(3000)
        if (capture?.isAlive == true) {
            // Releasing the record under a blocked read throws on the capture thread.
            error = "Capture thread didn't stop; the audio device was left open"
        } else {
            rec?.release()
        }
    }

    @SuppressLint("MissingPermission") // RECORD_AUDIO is granted before the service starts.
    private fun buildRecord(encoding: Int): AudioRecord? = try {
        val config = AudioPlaybackCaptureConfiguration.Builder(projection)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .build()
        val format = AudioFormat.Builder()
            .setSampleRate(SAMPLE_RATE)
            .setChannelMask(AudioFormat.CHANNEL_IN_STEREO)
            .setEncoding(encoding)
            .build()
        val bytesPerFrame = CHANNELS * if (encoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else 2
        val min = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_STEREO, encoding)
        val size = maxOf(if (min > 0) min * 4 else 0, SAMPLE_RATE / 5 * bytesPerFrame)
        val r = AudioRecord.Builder()
            .setAudioFormat(format)
            .setBufferSizeInBytes(size)
            .setAudioPlaybackCaptureConfig(config)
            .build()
        if (r.state == AudioRecord.STATE_INITIALIZED) r else { r.release(); null }
    } catch (e: Exception) {
        null
    }

    private fun captureLoop(rec: AudioRecord) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
        val samples = BLOCK_FRAMES * CHANNELS
        val fbuf = FloatArray(samples)
        val sbuf = if (usingFloat) null else ShortArray(samples)
        var emptyReads = 0
        while (running) {
            // The catch only runs on failure, so the loop itself still allocates nothing.
            val n = try {
                if (sbuf == null) {
                    rec.read(fbuf, 0, samples, AudioRecord.READ_BLOCKING)
                } else {
                    rec.read(sbuf, 0, samples, AudioRecord.READ_BLOCKING)
                }
            } catch (e: Exception) {
                // A stopped or released record throws here; report it instead of dying
                // with an uncaught exception on the audio thread.
                if (running) error = "AudioRecord read failed: ${e.message}"
                break
            }
            if (n < 0) {
                if (running) error = "AudioRecord read error $n"
                break
            }
            if (n == 0) {
                // READ_BLOCKING should not return 0; a stream stuck like this would spin
                // at full speed on the urgent-audio thread.
                if (++emptyReads > MAX_EMPTY_READS) {
                    if (running) error = "No audio arrived from the capture stream"
                    break
                }
                continue
            }
            emptyReads = 0
            if (sbuf != null) {
                for (i in 0 until n) fbuf[i] = sbuf[i] / 32768f
            }
            var pl = 0f
            var pr = 0f
            var i = 0
            while (i + 1 < n) {
                val l = abs(fbuf[i]); if (l > pl) pl = l
                val r = abs(fbuf[i + 1]); if (r > pr) pr = r
                i += 2
            }
            reads++
            val m = if (pl > pr) pl else pr
            if (m > maxPeak) maxPeak = m
            if (pl > peakL) peakL = pl
            if (pr > peakR) peakR = pr
            if (pl >= 0.999f || pr >= 0.999f) clipped = true
            val frames = n / CHANNELS
            silentFrames = if (pl == 0f && pr == 0f) silentFrames + frames else 0
            retro.write(fbuf, 0, n)
            // The writer drops a block when the disk falls behind. The file then has a
            // hole, so the trigger counts only frames that reached the ring; otherwise
            // every later hit would be cut at the wrong place. A block of 0 is ignored.
            val taken = ring.write(fbuf, 0, n)
            if (taken < n) overruns++
            trigger?.process(m, taken / CHANNELS)
            framesCaptured += frames
        }
    }

    /**
     * Copies up to [frames] of the newest audio into [dst] for GRAB.
     * Allocation-free, so it is safe to call while the capture thread runs.
     */
    fun copyRetro(frames: Int, dst: FloatArray): Int = retro.copyLast(frames, dst)

    fun retroAvailableFrames(): Int = retro.availableFrames()

    private fun writerLoop(writer: WavWriter) {
        val buf = FloatArray(BLOCK_FRAMES * CHANNELS * 8)
        var lastHeader = System.currentTimeMillis()
        try {
            while (running || ring.available() > 0) {
                val n = ring.read(buf, 0, buf.size)
                if (n > 0) {
                    writer.write(buf, 0, n)
                } else {
                    Thread.sleep(5)
                }
                val now = System.currentTimeMillis()
                if (now - lastHeader >= HEADER_EVERY_MS) {
                    writer.updateHeader()
                    lastHeader = now
                }
            }
        } catch (e: Exception) {
            error = "Writing failed: ${e.message}"
            running = false
        } finally {
            try { writer.close() } catch (_: Exception) { }
        }
    }
}

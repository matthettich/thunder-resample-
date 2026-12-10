package xyz.matthettich.resample.capture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import xyz.matthettich.resample.MainActivity
import xyz.matthettich.resample.R
import xyz.matthettich.resample.audio.Levels
import xyz.matthettich.resample.audio.Segmenter
import xyz.matthettich.resample.audio.Trigger
import xyz.matthettich.resample.audio.WavExport
import xyz.matthettich.resample.audio.WavWriter
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Foreground service (type mediaProjection) that owns the MediaProjection and the
 * [CaptureEngine]. Order matters on Android 14+: startForeground() BEFORE getMediaProjection().
 *
 * Also owns the two things the capture thread must not do itself: GRAB copies (file I/O)
 * and cutting trigger-mode hits out of the continuous take.
 */
class CaptureService : Service() {

    companion object {
        private const val ACTION_START = "xyz.matthettich.resample.START"
        private const val ACTION_STOP = "xyz.matthettich.resample.STOP"
        private const val ACTION_GRAB = "xyz.matthettich.resample.GRAB"
        private const val EXTRA_RESULT_CODE = "resultCode"
        private const val EXTRA_DATA = "data"
        private const val EXTRA_16BIT = "force16"
        private const val EXTRA_MIRROR = "mirror"
        private const val EXTRA_TRIGGER = "trigger"
        private const val EXTRA_THRESHOLD_DB = "thresholdDb"
        private const val EXTRA_HOLD_MS = "holdMs"
        private const val EXTRA_GRAB_SECONDS = "grabSeconds"
        private const val CHANNEL_ID = "capture"
        private const val NOTIFICATION_ID = 1
        private const val POLL_MS = 50L

        private val _state = MutableStateFlow(CaptureState())
        val state: StateFlow<CaptureState> = _state

        fun takesDir(context: Context): File = File(context.filesDir, "takes").apply { mkdirs() }

        /** [data] is the single-use consent Intent; never keep or reuse it. */
        fun start(context: Context, resultCode: Int, data: Intent, options: CaptureOptions) {
            _state.value = _state.value.copy(status = CaptureStatus.STARTING, message = null)
            val i = Intent(context, CaptureService::class.java)
                .setAction(ACTION_START)
                .putExtra(EXTRA_RESULT_CODE, resultCode)
                .putExtra(EXTRA_DATA, data)
                .putExtra(EXTRA_16BIT, options.force16Bit)
                .putExtra(EXTRA_MIRROR, options.mirrorDisplay)
                .putExtra(EXTRA_TRIGGER, options.triggerMode)
                .putExtra(EXTRA_THRESHOLD_DB, options.thresholdDb)
                .putExtra(EXTRA_HOLD_MS, options.holdMs)
                .putExtra(EXTRA_GRAB_SECONDS, options.grabSeconds)
            ContextCompat.startForegroundService(context, i)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, CaptureService::class.java).setAction(ACTION_STOP))
        }

        /** Saves the retro buffer as a new take. Used by the GRAB button and the notification. */
        fun grab(context: Context) {
            try {
                context.startService(Intent(context, CaptureService::class.java).setAction(ACTION_GRAB))
            } catch (_: IllegalStateException) {
                // Service is gone (capture already stopped); nothing to grab.
            }
        }

        internal fun reportError(message: String) {
            _state.value = _state.value.copy(status = CaptureStatus.ERROR, message = message)
        }
    }

    private var projection: MediaProjection? = null
    private var engine: CaptureEngine? = null
    private var takeFile: File? = null
    private var mirror: VirtualDisplay? = null
    private var mirrorReader: ImageReader? = null
    private var startedAt = 0L
    private var triggerMode = false
    private var triggerHits = 0
    private var grabSeconds = 60
    private var grabInFlight = false
    private val handler = Handler(Looper.getMainLooper())
    // Main-thread only: this session is over. It blocks a second finish() (the projection's
    // onStop, a repeat STOP) and any START that would race the stop thread. The service is
    // stopped at the end of the teardown, so a new REC always gets a new instance.
    private var finished = false

    private val projectionCallback = object : MediaProjection.Callback() {
        // The user stopped sharing from the status-bar chip, or the system revoked it.
        override fun onStop() {
            handler.post { finish(null, note = "Screen sharing stopped. The take was saved.") }
        }
    }

    private val poller = object : Runnable {
        override fun run() {
            val e = engine ?: return
            val pl = e.peakL
            val pr = e.peakR
            e.peakL = 0f
            e.peakR = 0f
            val err = e.error
            if (err != null) {
                finish(err)
                return
            }
            val t = e.trigger
            _state.value = _state.value.copy(
                meterL = Levels.meter(pl),
                meterR = Levels.meter(pr),
                clipped = e.clipped,
                elapsedMs = e.framesCaptured * 1000 / e.sampleRate,
                silentMs = e.silentFrames * 1000 / e.sampleRate,
                overruns = e.overruns,
                triggerActive = t?.active ?: false,
                triggerHits = t?.count ?: triggerHits,
                debugInfo = "reads ${e.reads} · frames ${e.framesCaptured} · max " +
                    (if (e.maxPeak == 0f) "SILENT" else "%.1f dB".format(Levels.toDb(e.maxPeak))),
            )
            handler.postDelayed(this, POLL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> begin(intent)
            ACTION_STOP -> finish(null)
            ACTION_GRAB -> {
                if (engine != null) grab() else stopSelf()
            }
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun begin(intent: Intent) {
        if (engine != null) {
            // A second START while recording must not leave the UI on STARTING.
            _state.value = _state.value.copy(status = CaptureStatus.RECORDING, message = null)
            return
        }
        if (finished) {
            // The stop thread is still closing the take. Starting now would fight it for the
            // projection and the service. REC stays disabled until the stop ends, so this is
            // only a guard.
            _state.value = _state.value.copy(
                status = CaptureStatus.ERROR,
                message = "Still closing the last take. Tap REC again in a moment.",
            )
            // A service started with startForegroundService must post its notification
            // within 5 s, even on a path that stops at once.
            ServiceCompat.startForeground(
                this,
                NOTIFICATION_ID,
                buildNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
            stopSelf()
            return
        }
        // 1) Become a foreground service of type mediaProjection first…
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            buildNotification(),
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
        )
        val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
        val data = IntentCompat.getParcelableExtra(intent, EXTRA_DATA, Intent::class.java)
        if (data == null) {
            finish("Missing screen-capture consent")
            return
        }
        try {
            // 2) …then turn the consent into a MediaProjection.
            val mpm = getSystemService(MediaProjectionManager::class.java)
            val p = mpm.getMediaProjection(resultCode, data)
                ?: throw IllegalStateException("Capture permission was refused")
            p.registerCallback(projectionCallback, handler)
            projection = p
            val useMirror = intent.getBooleanExtra(EXTRA_MIRROR, false)
            if (useMirror) {
                // 2×2 and never read: it exists only so the projection is "in use" (Android 14
                // allows one createVirtualDisplay per projection; this is the one).
                val reader = ImageReader.newInstance(2, 2, PixelFormat.RGBA_8888, 2)
                mirrorReader = reader
                mirror = p.createVirtualDisplay(
                    "resample-mirror", 2, 2, resources.displayMetrics.densityDpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader.surface, null, handler,
                )
            }
            triggerMode = intent.getBooleanExtra(EXTRA_TRIGGER, false)
            grabSeconds = intent.getIntExtra(EXTRA_GRAB_SECONDS, 60).coerceIn(1, 120)
            val trigger = if (triggerMode) {
                Trigger(
                    CaptureEngine.SAMPLE_RATE,
                    thresholdDb = intent.getFloatExtra(EXTRA_THRESHOLD_DB, -50f),
                    holdMs = intent.getIntExtra(EXTRA_HOLD_MS, 1500),
                )
            } else {
                null
            }
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val dir = takesDir(this)
            // Stop then REC inside one second would reuse the previous name, and WavWriter
            // truncates on open. GRAB and chop names are resolved the same way.
            val file = File(dir, WavExport.uniqueName("take_$stamp.wav", dir.list()?.toSet().orEmpty()))
            val e = CaptureEngine(
                p, file,
                force16Bit = intent.getBooleanExtra(EXTRA_16BIT, false),
                grabSeconds = grabSeconds,
                trigger = trigger,
            )
            e.start()
            engine = e
            takeFile = file
            startedAt = System.currentTimeMillis()
            _state.value = CaptureState(
                status = CaptureStatus.RECORDING,
                usingFloat = e.usingFloat,
                formatInfo = (if (e.usingFloat) "float" else "16-bit") + " · ${e.sampleRate} Hz · mirror " +
                    (if (useMirror) "on" else "off"),
                triggerMode = triggerMode,
                grabSeconds = grabSeconds,
                recordingTake = file,
                lastTake = _state.value.lastTake,
                grabs = _state.value.grabs,
            )
            updateNotification()
            handler.post(poller)
        } catch (e: Exception) {
            finish(e.message ?: e.toString())
        }
    }

    /**
     * GRAB: copies the retro buffer into its own take. Runs on its own thread because it
     * does file I/O; the capture loop is untouched.
     */
    private fun grab() {
        val e = engine ?: return
        if (grabInFlight) return
        grabInFlight = true
        val seconds = grabSeconds
        val rate = e.sampleRate
        Thread({
            var message: String? = null
            var file: File? = null
            try {
                val frames = seconds * rate
                val buf = FloatArray(frames * CaptureEngine.CHANNELS)
                val n = e.copyRetro(frames, buf)
                if (n <= 0) {
                    message = "Nothing to grab yet."
                } else {
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                    val dir = takesDir(this)
                    // Second-resolution stamps collide on quick double grabs; never overwrite.
                    val f = File(dir, WavExport.uniqueName("take_${stamp}_grab.wav", dir.list()?.toSet().orEmpty()))
                    WavWriter(f, rate, CaptureEngine.CHANNELS).use { it.write(buf, 0, n) }
                    file = f
                    message = "Grabbed ${"%.1f".format(n / CaptureEngine.CHANNELS.toFloat() / rate)} s"
                }
            } catch (t: Exception) {
                message = "Grab failed: ${t.message}"
            }
            val saved = file
            handler.post {
                grabInFlight = false
                _state.value = _state.value.copy(
                    lastTake = saved ?: _state.value.lastTake,
                    grabs = _state.value.grabs + if (saved != null) 1 else 0,
                    message = message,
                )
                updateNotification()
            }
        }, "resample-grab").start()
    }

    /**
     * Stops cleanly; the WAV is closed (header patched) before the state flips to IDLE.
     * [CaptureEngine.stop] joins its two threads and can take up to 4 s, so the stop runs on
     * its own thread: on the main thread it would freeze the UI and risk an ANR.
     */
    private fun finish(error: String?, note: String? = null) {
        // One report per session: a second call must not replace the error (or the take) that
        // the first one reported.
        if (finished) return
        finished = true
        val file = takeFile
        val stopped = engine
        val trigger = stopped?.trigger
        handler.removeCallbacks(poller)
        // No GRAB can start from here on: onStartCommand only grabs while engine != null.
        engine = null
        takeFile = null
        Thread({
            // Joins the capture and writer threads, so the file and the trigger marks are
            // final once this returns.
            stopped?.stop()
            // A failure inside stop() (a stuck capture thread) reaches the UI only this way.
            val failure = error ?: stopped?.error
            handler.post {
                release()
                _state.value = _state.value.copy(
                    status = if (failure == null) CaptureStatus.IDLE else CaptureStatus.ERROR,
                    meterL = 0f,
                    meterR = 0f,
                    triggerActive = false,
                    // These count the session that just ended; kept, the recorder would show
                    // "disk fell behind" and the silence hint while idle.
                    overruns = 0,
                    silentMs = 0,
                    recordingTake = null,
                    lastTake = file ?: _state.value.lastTake,
                    message = failure ?: note,
                )
                if (failure == null && trigger != null && file != null && trigger.count > 0) {
                    splitTrigger(file, trigger)
                }
            }
        }, "resample-stop").start()
    }

    /** Cuts each trigger hit into its own take, off the main thread. */
    private fun splitTrigger(master: File, trigger: Trigger) {
        val segments = trigger.segments()
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        Thread({
            val written = try {
                val dir = takesDir(this)
                // Resolve as a set so existing takes are never overwritten.
                val names = WavExport.uniqueSet(
                    segments.indices.map { i -> "take_${stamp}_${"%02d".format(i + 1)}.wav" },
                    dir.list()?.toSet().orEmpty(),
                )
                Segmenter.split(master, segments, dir) { i -> names[i] }
            } catch (_: Exception) {
                emptyList()
            }
            if (written.isNotEmpty()) master.delete()
            handler.post {
                triggerHits = if (written.isNotEmpty()) written.size else trigger.count
                _state.value = _state.value.copy(
                    lastTake = written.lastOrNull() ?: _state.value.lastTake,
                    triggerHits = triggerHits,
                    message = if (written.isEmpty()) {
                        "Trigger: ${trigger.count} hit(s) couldn't be cut; the full take is kept."
                    } else {
                        "Trigger: ${written.size} take(s)."
                    },
                )
            }
        }, "resample-split").start()
    }

    /** Frees the projection, the mirror and the notification. Safe off the main thread. */
    private fun release() {
        mirror?.release()
        mirror = null
        mirrorReader?.close()
        mirrorReader = null
        projection?.let {
            it.unregisterCallback(projectionCallback)
            it.stop()
        }
        projection = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        // The stop thread keeps writing after the service object is gone; the process stays
        // alive while it runs, so the take still gets its header patched.
        if (engine != null) finish(null)
        super.onDestroy()
    }

    private fun updateNotification() {
        if (engine == null) return
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, buildNotification())
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.channel_capture), NotificationManager.IMPORTANCE_LOW)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE,
        )
        val stop = PendingIntent.getService(
            this, 1, Intent(this, CaptureService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE,
        )
        val grab = PendingIntent.getService(
            this, 2, Intent(this, CaptureService::class.java).setAction(ACTION_GRAB), PendingIntent.FLAG_IMMUTABLE,
        )
        val text = if (triggerMode) {
            getString(R.string.armed_detail, triggerHits)
        } else {
            getString(R.string.grab_detail, grabSeconds)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.recording))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.grab), grab)
            .addAction(0, getString(R.string.stop), stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }
}

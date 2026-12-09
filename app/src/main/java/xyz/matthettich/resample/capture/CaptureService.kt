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
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Foreground service (type mediaProjection) that owns the MediaProjection and the
 * [CaptureEngine]. Order matters on Android 14+: startForeground() BEFORE getMediaProjection().
 */
class CaptureService : Service() {

    companion object {
        private const val ACTION_START = "xyz.matthettich.resample.START"
        private const val ACTION_STOP = "xyz.matthettich.resample.STOP"
        private const val EXTRA_RESULT_CODE = "resultCode"
        private const val EXTRA_DATA = "data"
        private const val EXTRA_16BIT = "force16"
        private const val EXTRA_MIRROR = "mirror"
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
            ContextCompat.startForegroundService(context, i)
        }

        fun stop(context: Context) {
            context.startService(Intent(context, CaptureService::class.java).setAction(ACTION_STOP))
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
    private val handler = Handler(Looper.getMainLooper())

    private val projectionCallback = object : MediaProjection.Callback() {
        // The user stopped sharing from the status-bar chip, or the system revoked it.
        override fun onStop() {
            handler.post { finish(null) }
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
            _state.value = _state.value.copy(
                meterL = Levels.meter(pl),
                meterR = Levels.meter(pr),
                clipped = e.clipped,
                elapsedMs = e.framesCaptured * 1000 / e.sampleRate,
                silentMs = e.silentFrames * 1000 / e.sampleRate,
                overruns = e.overruns,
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
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun begin(intent: Intent) {
        if (engine != null) return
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
            fail("Missing screen-capture consent")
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
            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val file = File(takesDir(this), "take_$stamp.wav")
            val e = CaptureEngine(p, file, intent.getBooleanExtra(EXTRA_16BIT, false))
            e.start()
            engine = e
            takeFile = file
            startedAt = System.currentTimeMillis()
            _state.value = CaptureState(
                status = CaptureStatus.RECORDING,
                usingFloat = e.usingFloat,
                formatInfo = (if (e.usingFloat) "float" else "16-bit") + " · ${e.sampleRate} Hz · mirror " +
                    (if (useMirror) "on" else "off"),
                lastTake = _state.value.lastTake,
            )
            handler.post(poller)
        } catch (e: Exception) {
            fail(e.message ?: e.toString())
        }
    }

    private fun fail(message: String) {
        reportError(message)
        teardown()
    }

    /** Stops cleanly; the WAV is closed (header patched) before the state flips to IDLE. */
    private fun finish(error: String?) {
        val file = takeFile
        teardown()
        _state.value = _state.value.copy(
            status = if (error == null) CaptureStatus.IDLE else CaptureStatus.ERROR,
            meterL = 0f,
            meterR = 0f,
            lastTake = file ?: _state.value.lastTake,
            message = error,
        )
    }

    private fun teardown() {
        handler.removeCallbacks(poller)
        engine?.stop()
        engine = null
        takeFile = null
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
        if (engine != null) finish(null)
        super.onDestroy()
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
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.recording))
            .setContentText(getString(R.string.recording_detail))
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(0, getString(R.string.stop), stop)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }
}

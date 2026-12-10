package xyz.matthettich.resample

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.matthettich.resample.audio.TestTone
import xyz.matthettich.resample.audio.Waveform
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import xyz.matthettich.resample.audio.Player
import xyz.matthettich.resample.audio.WavReader
import xyz.matthettich.resample.capture.CaptureService
import xyz.matthettich.resample.capture.CaptureStatus
import xyz.matthettich.resample.data.Settings
import xyz.matthettich.resample.data.SettingsStore
import xyz.matthettich.resample.ui.RecorderScreen
import xyz.matthettich.resample.ui.ResampleTheme
import xyz.matthettich.resample.ui.TakeItem
import java.io.File

class MainActivity : ComponentActivity() {

    private val player = Player()
    private var takes by mutableStateOf(emptyList<TakeItem>())
    private var playing by mutableStateOf<File?>(null)
    private var selected by mutableStateOf<File?>(null)
    private var selectedWave by mutableStateOf<Waveform?>(null)
    private var playProgress by mutableFloatStateOf(0f)
    private var playerError by mutableStateOf<String?>(null)
    private var lastSeenTake: File? = null
    private var settings by mutableStateOf(Settings())
    private lateinit var settingsStore: SettingsStore

    // Step 2: consent result → foreground service (PLAN.md §4.3).
    private val projectionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == Activity.RESULT_OK && data != null) {
            CaptureService.start(this, r.resultCode, data, settings.toCaptureOptions())
        } else {
            CaptureService.reportError("Capture wasn't allowed. Tap REC and choose to share the entire screen.")
        }
    }

    // Step 1: runtime permissions before asking for projection consent.
    private val permissionLauncher = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res[Manifest.permission.RECORD_AUDIO] == true) {
            requestProjection()
        } else {
            CaptureService.reportError("RECORD_AUDIO is needed to capture device audio (no microphone is used).")
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        settingsStore = SettingsStore(this)
        settings = settingsStore.load()
        refreshTakes()
        // Open on the newest take so it's always easy to find (and delete).
        takes.firstOrNull()?.let { select(it.file) }
        setContent {
            ResampleTheme {
                val state by CaptureService.state.collectAsStateWithLifecycle()
                LaunchedEffect(state.status, state.lastTake, state.grabs) {
                    // GRABs land while recording, so refresh on those too.
                    if (state.status != CaptureStatus.RECORDING || state.grabs > 0) refreshTakes()
                    val newest = state.lastTake
                    if (state.status != CaptureStatus.RECORDING && newest != null &&
                        newest != lastSeenTake && newest.exists()
                    ) {
                        lastSeenTake = newest
                        select(newest)
                    }
                }
                LaunchedEffect(playing) {
                    while (playing != null) {
                        playProgress = player.progress()
                        delay(30)
                    }
                }
                RecorderScreen(
                    state = state,
                    takes = takes,
                    playing = playing,
                    selected = selected,
                    selectedWave = selectedWave,
                    playProgress = if (playing != null && playing == selected) playProgress else null,
                    playerError = playerError,
                    onSelect = ::select,
                    onRecord = ::startCapture,
                    onStop = { CaptureService.stop(this) },
                    onGrab = { CaptureService.grab(this) },
                    onPlay = ::togglePlay,
                    onShare = ::share,
                    onDelete = ::delete,
                    options = settings.toCaptureOptions(),
                    onTone = { TestTone.play() },
                    onOptions = { o ->
                        settings = settings.copy(
                            force16Bit = o.force16Bit,
                            mirrorDisplay = o.mirrorDisplay,
                            triggerMode = o.triggerMode,
                        )
                        settingsStore.save(settings)
                    },
                    modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing),
                )
            }
        }
    }

    private fun startCapture() {
        player.stop()
        playing = null
        val needed = buildList {
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
        }.filter { ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED }
        if (needed.isEmpty()) requestProjection() else permissionLauncher.launch(needed.toTypedArray())
    }

    private fun requestProjection() {
        val mpm = getSystemService(MediaProjectionManager::class.java)
        // Whole screen: single-app sharing may limit which audio is captured (PLAN.md R3).
        val intent = if (Build.VERSION.SDK_INT >= 34) {
            mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
        } else {
            mpm.createScreenCaptureIntent()
        }
        projectionLauncher.launch(intent)
    }

    private fun refreshTakes() {
        takes = CaptureService.takesDir(this)
            .listFiles { f -> f.extension == "wav" }
            .orEmpty()
            .sortedByDescending { it.name }
            .map { f -> TakeItem(f, runCatching { WavReader.info(f).durationMs }.getOrDefault(0L)) }
    }

    private fun select(f: File) {
        if (selected == f && selectedWave != null) return
        selected = f
        selectedWave = null
        lifecycleScope.launch {
            val w = withContext(Dispatchers.Default) {
                runCatching {
                    val (info, data) = WavReader.readAll(f)
                    Waveform.of(data, info.channels, 600)
                }.getOrNull()
            }
            if (selected == f) selectedWave = w
        }
    }

    private fun togglePlay(f: File) {
        if (playing == f) {
            player.stop()
            playing = null
            return
        }
        select(f)
        playerError = null
        playing = f
        player.play(f) { err ->
            runOnUiThread {
                if (playing == f) playing = null
                if (err != null) playerError = err
            }
        }
    }

    private fun share(f: File) {
        val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
        val send = Intent(Intent.ACTION_SEND)
            .setType("audio/wav")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(send, f.name))
    }

    private fun delete(f: File) {
        if (playing == f) {
            player.stop()
            playing = null
        }
        f.delete()
        refreshTakes()
        if (selected == f) {
            selected = null
            selectedWave = null
            takes.firstOrNull()?.let { select(it.file) }
        }
    }

    override fun onDestroy() {
        player.stop()
        super.onDestroy()
    }
}

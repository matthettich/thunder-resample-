package xyz.matthettich.resample

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import xyz.matthettich.resample.audio.Dsp
import xyz.matthettich.resample.audio.Pitch
import xyz.matthettich.resample.audio.Player
import xyz.matthettich.resample.audio.Segment
import xyz.matthettich.resample.audio.Segmenter
import xyz.matthettich.resample.audio.TestTone
import xyz.matthettich.resample.audio.WavExport
import xyz.matthettich.resample.audio.WavInfo
import xyz.matthettich.resample.audio.WavReader
import xyz.matthettich.resample.audio.WavWriter
import xyz.matthettich.resample.audio.Waveform
import xyz.matthettich.resample.capture.CaptureService
import xyz.matthettich.resample.capture.CaptureState
import xyz.matthettich.resample.capture.CaptureStatus
import xyz.matthettich.resample.data.Settings
import xyz.matthettich.resample.data.SettingsStore
import xyz.matthettich.resample.data.Storage
import xyz.matthettich.resample.export.Exporter
import xyz.matthettich.resample.ui.EditorActions
import xyz.matthettich.resample.ui.EditorScreen
import xyz.matthettich.resample.ui.ExportUi
import xyz.matthettich.resample.ui.RecorderScreen
import xyz.matthettich.resample.ui.ResampleTheme
import xyz.matthettich.resample.ui.SettingsScreen
import xyz.matthettich.resample.ui.Skin
import xyz.matthettich.resample.ui.SkinButton
import xyz.matthettich.resample.ui.TabBar
import xyz.matthettich.resample.ui.TakeItem
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.log10

class MainActivity : ComponentActivity() {

    private enum class Screen { RECORDER, EDITOR, SETTINGS }

    private val player = Player()
    private var settings by mutableStateOf(Settings())
    private lateinit var settingsStore: SettingsStore

    // Library.
    private var takes by mutableStateOf(emptyList<TakeItem>())
    private var playing by mutableStateOf<File?>(null)
    private var selected by mutableStateOf<File?>(null)
    private var selectedWave by mutableStateOf<Waveform?>(null)
    private var playProgress by mutableFloatStateOf(0f)
    private var playerError by mutableStateOf<String?>(null)
    private var lastSeenTake: File? = null
    private var shareBusy = false
    private var screen by mutableStateOf(Screen.RECORDER)
    private var showSettings by mutableStateOf(false)

    // Editor: the working copy lives in memory until SAVE writes it back.
    private var editFile by mutableStateOf<File?>(null)
    private var editInfo by mutableStateOf<WavInfo?>(null)
    private var editData by mutableStateOf<FloatArray?>(null)
    private var editRevision by mutableIntStateOf(0)
    private var editIn by mutableIntStateOf(0)
    private var editOut by mutableIntStateOf(0)
    private var editHandle by mutableIntStateOf(1)
    private var editZoom by mutableFloatStateOf(1f)
    private var editViewStart by mutableFloatStateOf(0f)
    private var editNote by mutableStateOf<String?>(null)
    private var editDirty by mutableStateOf(false)
    private var editStatus by mutableStateOf<String?>(null)
    private var editFadeMs by mutableIntStateOf(50)
    private var editZeroSnap by mutableStateOf(true)
    private var editPreview by mutableStateOf(false)
    private var editProgress by mutableFloatStateOf(0f)
    private var chop by mutableStateOf(emptyList<Segment>())
    private var chopKeep by mutableStateOf(emptyList<Boolean>())
    private var loadingEdit by mutableStateOf(false)
    private var exportStatus by mutableStateOf<String?>(null)

    // Step 2: consent result → foreground service (PLAN.md §4.3).
    private val projectionLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val data = r.data
        if (r.resultCode == Activity.RESULT_OK && data != null) {
            CaptureService.start(this, r.resultCode, data, settings.toCaptureOptions())
        } else {
            CaptureService.reportError("Capture wasn't allowed. Tap REC and choose to share the entire screen.")
        }
    }

    // M4: the sample folder (SAF). The permission is kept across restarts.
    private val folderLauncher = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) return@registerForActivityResult
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        runCatching { contentResolver.takePersistableUriPermission(uri, flags) }
        val name = Exporter.folderName(this, uri) ?: uri.lastPathSegment
        settings = settings.copy(exportTreeUri = uri.toString(), exportFolderName = name)
        settingsStore.save(settings)
        exportStatus = "Folder set: $name"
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
        // A folder picked before the display-name fix was stored as a document id ("primary:Export").
        lifecycleScope.launch {
            val uri = settings.exportTreeUri?.let { runCatching { Uri.parse(it) }.getOrNull() } ?: return@launch
            val name = withContext(Dispatchers.IO) { Exporter.folderName(this@MainActivity, uri) }
            if (name != null && name != settings.exportFolderName) {
                settings = settings.copy(exportFolderName = name)
                settingsStore.save(settings)
            }
        }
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
                LaunchedEffect(editPreview) {
                    while (editPreview) {
                        editProgress = player.progress()
                        delay(30)
                    }
                }
                AppContent(state)
            }
        }
    }

    private val versionName: String by lazy {
        runCatching { packageManager.getPackageInfo(packageName, 0).versionName ?: "?" }.getOrDefault("?")
    }

    @Composable
    private fun AppContent(state: CaptureState) {
        val data = editData
        val info = editInfo
        // Recomputing 1200 columns is cheap, and the editor needs a fresh view after each edit.
        val editorWave = remember(data, editRevision) {
            data?.let { Waveform.of(it, info?.channels ?: 2, 1200) }
        }
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(Skin.paper)
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            // Unfolded Fold gets two panes: library left, editor right (PLAN.md §2, Look).
            val wide = maxWidth >= 720.dp
            if (wide && !showSettings) {
                Column(Modifier.fillMaxSize()) {
                    WideHeader("Settings") { showSettings = true }
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(0.45f).fillMaxHeight()) { RecorderPane(state, showTitle = false) }
                        Box(Modifier.width(1.dp).fillMaxHeight().background(Skin.ink))
                        Box(Modifier.weight(0.55f).fillMaxHeight()) { EditorPane(editorWave) }
                    }
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    if (wide) {
                        WideHeader("SETTINGS") { showSettings = false }
                    } else {
                        TabBar(
                            items = listOf("Recorder", "Editor", "Settings"),
                            selected = when (screen) {
                                Screen.RECORDER -> 0
                                Screen.EDITOR -> 1
                                Screen.SETTINGS -> 2
                            },
                            onSelect = {
                                screen = when (it) {
                                    0 -> Screen.RECORDER
                                    1 -> Screen.EDITOR
                                    else -> Screen.SETTINGS
                                }
                            },
                        )
                    }
                    when {
                        wide || screen == Screen.SETTINGS -> SettingsScreen(
                            settings = settings,
                            onChange = { settings = it; settingsStore.save(settings) },
                            onTone = { TestTone.play() },
                            version = versionName,
                        )
                        screen == Screen.RECORDER -> RecorderPane(state)
                        else -> EditorPane(editorWave)
                    }
                }
            }
        }
    }

    @Composable
    private fun WideHeader(action: String, onAction: () -> Unit) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(Skin.panel2)
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                buildAnnotatedString {
                    append("THUNDER")
                    withStyle(SpanStyle(color = Skin.pink)) { append("+") }
                    append(" RESAMPLE")
                },
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.width(12.dp))
            Spacer(Modifier.weight(1f))
            SkinButton(action) { onAction() }
        }
    }

    @Composable
    private fun RecorderPane(state: CaptureState, showTitle: Boolean = true) {
        RecorderScreen(
            showTitle = showTitle,
                    state = state,
                    takes = takes,
                    playing = playing,
                    selected = selected,
                    selectedWave = selectedWave,
                    playProgress = if (playing != null && playing == selected) playProgress else null,
                    playerError = playerError,
                    onSelect = ::select,
                    onRecord = ::startCapture,
                    onStop = { CaptureService.stop(this@MainActivity) },
                    onGrab = { CaptureService.grab(this@MainActivity) },
                    onPlay = ::togglePlay,
                    onShare = ::share,
                    onDelete = ::delete,
            onEdit = ::openEditor,
            options = settings.toCaptureOptions(),
            onOptions = { o ->
                settings = settings.copy(triggerMode = o.triggerMode)
                settingsStore.save(settings)
            },
        )
    }

    @Composable
    private fun EditorPane(editorWave: Waveform?) {
        val data = editData
        val info = editInfo
        EditorScreen(
                    fileName = editFile?.name,
                    wave = editorWave,
                    frames = if (info != null && info.channels > 0) (data?.size ?: 0) / info.channels else 0,
                    sampleRate = info?.sampleRate ?: 48000,
                    channels = info?.channels ?: 2,
                    durationMs = if (info != null && info.channels > 0) {
                        Dsp.frames(data ?: FloatArray(0), info.channels).toLong() * 1000 / info.sampleRate
                    } else {
                        0
                    },
                    selIn = editIn,
                    selOut = editOut,
                    activeHandle = editHandle,
                    onSelection = ::setSelection,
                    onActiveHandle = { editHandle = it },
                    zoom = editZoom,
                    onZoom = { editZoom = it },
                    viewStart = editViewStart,
                    onViewStart = { editViewStart = it },
                    playhead = if (editPreview) editProgress else null,
                    playing = editPreview,
                    note = editNote,
                    dirty = editDirty,
                    status = if (loadingEdit) "Loading…" else editStatus,
                    fadeMs = editFadeMs,
                    onFadeMs = { editFadeMs = it },
                    zeroSnap = editZeroSnap,
                    onZeroSnap = { editZeroSnap = it },
                    chop = chop,
                    chopKeep = chopKeep,
                    onChopKeep = { i, keep ->
                        chopKeep = chopKeep.mapIndexed { idx, v -> if (idx == i) keep else v }
                    },
                    export = ExportUi(
                        format = settings.exportFormat,
                        mono = settings.exportMono,
                        folderName = settings.exportFolderName,
                        pattern = settings.namingPattern,
                        status = exportStatus,
                    ),
            actions = editorActions(),
        )
    }

    private fun editorActions() = EditorActions(
        onPreview = { preview(false) },
        onExportFormat = { f -> settings = settings.copy(exportFormat = f); settingsStore.save(settings) },
        onExportMono = { m -> settings = settings.copy(exportMono = m); settingsStore.save(settings) },
        onPattern = { p -> settings = settings.copy(namingPattern = p); settingsStore.save(settings) },
        onPickFolder = { folderLauncher.launch(null) },
        onExport = ::exportTake,
        onExportChops = ::exportChops,
        onLoop = { preview(true) },
        onStop = {
            player.stop()
            editPreview = false
        },
        onTrim = ::trimToSelection,
        onFadeIn = { editInPlace("FADE IN ${editFadeMs} ms") { d, ch, rate -> Dsp.fadeIn(d, ch, rate, editFadeMs) } },
        onFadeOut = { editInPlace("FADE OUT ${editFadeMs} ms") { d, ch, rate -> Dsp.fadeOut(d, ch, rate, editFadeMs) } },
        onNormalize = ::normalize,
        onDc = { editInPlace("DC removed") { d, ch, _ -> Dsp.removeDc(d, ch) } },
        onReverse = { editInPlace("REVERSED") { d, ch, _ -> Dsp.reverse(d, ch) } },
        onChopSilence = { chopBy(silence = true) },
        onChopTransient = { chopBy(silence = false) },
        onChopWrite = ::writeChops,
        onDetectNote = ::detectNote,
        onRenameNote = ::renameWithNote,
        onSave = ::saveEdit,
        onReload = { editFile?.let(::openEditor) },
    )

    // ---- capture ----

    private fun startCapture() {
        player.stop()
        playing = null
        // A full disk stops the writer mid-take, so check before the permissions and the
        // consent dialog: the user then sees why, not a take that breaks.
        val takesDir = CaptureService.takesDir(this)
        Storage.refusal(takesDir.usableSpace)?.let { why ->
            CaptureService.reportError(why)
            return
        }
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

    // ---- library ----

    private fun refreshTakes() {
        takes = CaptureService.takesDir(this)
            .listFiles { f -> f.extension == "wav" }
            .orEmpty()
            .sortedByDescending { it.name }
            .map { f ->
                TakeItem(f, runCatching { WavReader.info(f).durationMs }.getOrDefault(0L), f.length())
            }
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

    /**
     * Shares a 24-bit copy, not the take itself: some samplers reject 32-bit float WAVs.
     * The copy lives in the cache and is replaced on every share, so it cannot pile up.
     */
    private fun share(f: File) {
        if (shareBusy) return
        shareBusy = true
        playerError = "Preparing 24-bit share…"
        lifecycleScope.launch {
            val dir = File(cacheDir, "share")
            val copy = File(dir, f.name)
            val err = withContext(Dispatchers.IO) {
                runCatching {
                    dir.mkdirs()
                    dir.listFiles()?.forEach { it.delete() }
                    val (info, data) = WavReader.readAll(f)
                    val need = info.frames * info.channels * WavExport.SHARE_FORMAT.bytes
                    if (dir.usableSpace < need) {
                        throw IllegalStateException(
                            "Not enough space for the share copy (${Storage.size(need)} needed)"
                        )
                    }
                    WavExport.share(copy, data, info.channels, info.sampleRate)
                }.exceptionOrNull()
            }
            shareBusy = false
            if (err != null) {
                playerError = "Share failed: ${err.message ?: err.javaClass.simpleName}"
                return@launch
            }
            playerError = null
            val uri = FileProvider.getUriForFile(this@MainActivity, "$packageName.files", copy)
            val send = Intent(Intent.ACTION_SEND)
                .setType("audio/wav")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(send, f.name))
        }
    }

    private fun delete(f: File) {
        if (playing == f) {
            player.stop()
            playing = null
        }
        f.delete()
        refreshTakes()
        if (editFile == f) {
            editFile = null
            editInfo = null
            editData = null
            editDirty = false
            chop = emptyList()
            chopKeep = emptyList()
        }
        if (selected == f) {
            selected = null
            selectedWave = null
            takes.firstOrNull()?.let { select(it.file) }
        }
    }

    // ---- editor ----

    private fun openEditor(f: File) {
        player.stop()
        playing = null
        editPreview = false
        screen = Screen.EDITOR
        loadingEdit = true
        editStatus = null
        lifecycleScope.launch {
            val loaded = withContext(Dispatchers.IO) { runCatching { WavReader.readAll(f) } }
            loadingEdit = false
            val pair = loaded.getOrNull()
            if (pair == null) {
                editStatus = "Couldn't read ${f.name}: ${loaded.exceptionOrNull()?.message}"
                return@launch
            }
            editFile = f
            editInfo = pair.first
            editData = pair.second
            editIn = 0
            editOut = pair.first.frames.toInt().coerceAtLeast(0)
            editHandle = 1
            editZoom = 1f
            editViewStart = 0f
            editNote = null
            editDirty = false
            chop = emptyList()
            chopKeep = emptyList()
            editStatus = "${f.name} loaded"
            editRevision++
        }
    }

    private fun setSelection(a: Int, b: Int) {
        val info = editInfo ?: return
        val d = editData ?: return
        val total = Dsp.frames(d, info.channels)
        var start = a.coerceIn(0, total)
        var end = b.coerceIn(start, total)
        if (editZeroSnap) {
            start = Dsp.nearestZeroCrossing(d, info.channels, start)
            end = Dsp.nearestZeroCrossing(d, info.channels, end).coerceAtLeast(start)
        }
        editIn = start
        editOut = end
    }

    private inline fun editInPlace(label: String, block: (FloatArray, Int, Int) -> Unit) {
        val d = editData ?: return
        val info = editInfo ?: return
        block(d, info.channels, info.sampleRate)
        editDirty = true
        editStatus = label
        editRevision++
    }

    private fun trimToSelection() {
        val d = editData ?: return
        val info = editInfo ?: return
        if (editOut <= editIn) {
            editStatus = "Selection is empty."
            return
        }
        val cut = Dsp.trim(d, info.channels, editIn, editOut)
        editData = cut
        editIn = 0
        editOut = Dsp.frames(cut, info.channels)
        editDirty = true
        editStatus = "Trimmed to ${editOut} frames"
        editRevision++
    }

    private fun normalize() {
        val d = editData ?: return
        val before = Dsp.peak(d)
        if (before <= 0f) {
            editStatus = "Take is silent."
            return
        }
        val gain = Dsp.normalize(d, -0.3f)
        editDirty = true
        editRevision++
        editStatus = if (gain == 1f) {
            "Already at %.1f dBFS".format(Dsp.peakDb(d))
        } else {
            "Normalized to -0.3 dBFS (%+.1f dB)".format(20 * log10(gain.toDouble()))
        }
    }

    private fun chopBy(silence: Boolean) {
        val d = editData ?: return
        val info = editInfo ?: return
        editStatus = "Looking for chops…"
        val segs = if (silence) {
            Dsp.silenceChop(d, info.channels, info.sampleRate)
        } else {
            Dsp.transientChop(d, info.channels, info.sampleRate)
        }
        chop = segs
        chopKeep = List(segs.size) { true }
        editStatus = if (segs.isEmpty()) "No chops found. Try the other mode." else "${segs.size} chop(s)."
    }

    private fun writeChops() {
        // Snapshot on the main thread: edits mutate the live array in place.
        val d = editData?.copyOf() ?: return
        val info = editInfo ?: return
        val kept = chop.filterIndexed { i, _ -> chopKeep.getOrElse(i) { true } }
        if (kept.isEmpty()) return
        val base = editFile?.nameWithoutExtension ?: "take"
        editStatus = "Writing ${kept.size} take(s)…"
        lifecycleScope.launch {
            val files = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = CaptureService.takesDir(this@MainActivity)
                    // Resolve the set against existing takes so a second chop never overwrites the first.
                    val names = WavExport.uniqueSet(
                        kept.indices.map { i -> "${base}_${"%02d".format(i + 1)}.wav" },
                        dir.list()?.toSet().orEmpty(),
                    )
                    Segmenter.write(d, info.channels, info.sampleRate, kept, dir) { i -> names[i] }
                }.getOrNull()
            }
            if (files == null) {
                editStatus = "Writing chops failed."
                return@launch
            }
            refreshTakes()
            chop = emptyList()
            chopKeep = emptyList()
            editStatus = "Wrote ${files.size} take(s)."
        }
    }

    private fun detectNote() {
        val d = editData ?: return
        val info = editInfo ?: return
        editStatus = "Listening…"
        lifecycleScope.launch {
            val hz = withContext(Dispatchers.Default) {
                val slice = if (editOut > editIn) {
                    d.copyOfRange(editIn * info.channels, editOut * info.channels)
                } else {
                    d
                }
                Pitch.detect(slice, info.channels, info.sampleRate)
            }
            editNote = hz?.let { Pitch.fileNameNote(it) }
            editStatus = if (hz == null) "No clear pitch in the selection." else "%.1f Hz → %s".format(hz, editNote)
        }
    }

    private fun renameWithNote() {
        val f = editFile ?: return
        val note = editNote ?: return
        if (editDirty) {
            editStatus = "Save first, then rename."
            return
        }
        val base = f.nameWithoutExtension.replace(Regex("_[A-G]s?\\d$"), "")
        val target = File(f.parentDir(), "${base}_$note.wav")
        if (target.exists() && target != f) {
            editStatus = "${target.name} already exists."
            return
        }
        if (!f.renameTo(target)) {
            editStatus = "Rename failed."
            return
        }
        if (selected == f) selected = target
        editFile = target
        refreshTakes()
        editStatus = "Renamed to ${target.name}"
    }

    private fun saveEdit() {
        // Snapshot on the main thread so a concurrent edit can't land half-written.
        val d = editData?.copyOf() ?: return
        val info = editInfo ?: return
        val f = editFile ?: return
        editStatus = "Saving…"
        lifecycleScope.launch {
            val err = withContext(Dispatchers.IO) {
                runCatching {
                    // Write next to the take and swap, so a failed save cannot eat it.
                    val tmp = File(f.parentFile, f.name + ".tmp")
                    WavWriter(tmp, info.sampleRate, info.channels).use { w -> w.write(d, 0, d.size) }
                    Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING)
                }.exceptionOrNull()
            }
            if (err == null) {
                editDirty = false
                editStatus = "Saved ${f.name}"
                refreshTakes()
                if (selected == f) {
                    selectedWave = null
                    select(f)
                }
            } else {
                editStatus = "Save failed: ${err.message}"
            }
        }
    }

    // ---- export ----

    private fun exportTree(): Uri? = settings.exportTreeUri?.let { runCatching { Uri.parse(it) }.getOrNull() }

    private fun exportTake() {
        // Snapshot on the main thread so a concurrent edit can't land half-written.
        val d = editData?.copyOf() ?: return
        val info = editInfo ?: return
        val tree = exportTree()
        if (tree == null) {
            exportStatus = "Pick a folder first."
            return
        }
        val base = editFile?.nameWithoutExtension ?: "take"
        val name = WavExport.name(settings.namingPattern, base, editNote, 1, WavExport.dateStamp()) + ".wav"
        exportStatus = "Exporting…"
        lifecycleScope.launch {
            val res = withContext(Dispatchers.IO) {
                Exporter.write(this@MainActivity, tree, name) { tmp ->
                    WavExport.write(
                        tmp, d, info.channels, info.sampleRate,
                        settings.exportFormat, settings.exportMono,
                    )
                }
            }
            exportStatus = res.fold({ "Exported $it" }, { "Export failed: ${it.message}" })
        }
    }

    private fun exportChops() {
        // Snapshot on the main thread so a concurrent edit can't land half-written.
        val d = editData?.copyOf() ?: return
        val info = editInfo ?: return
        val tree = exportTree()
        if (tree == null) {
            exportStatus = "Pick a folder first."
            return
        }
        val kept = chop.filterIndexed { i, _ -> chopKeep.getOrElse(i) { true } }
        if (kept.isEmpty()) return
        val base = editFile?.nameWithoutExtension ?: "take"
        val stamp = WavExport.dateStamp()
        val total = Dsp.frames(d, info.channels).toLong()
        exportStatus = "Exporting ${kept.size} chop(s)…"
        lifecycleScope.launch {
            val (ok, error) = withContext(Dispatchers.IO) {
                // Resolve the whole set together so a taken name moves every chop, not just one.
                val names = WavExport.uniqueSet(
                    kept.mapIndexed { i, _ ->
                        WavExport.name(settings.namingPattern, base, editNote, i + 1, stamp) + ".wav"
                    },
                    Exporter.existingNames(this@MainActivity, tree),
                )
                var written = 0
                var firstError: String? = null
                kept.forEachIndexed { i, seg ->
                    val start = seg.startFrame.coerceIn(0, total)
                    val end = seg.endFrame.coerceIn(start, total)
                    if (end <= start) return@forEachIndexed
                    val slice = d.copyOfRange(
                        (start * info.channels).toInt(),
                        (end * info.channels).toInt(),
                    )
                    val name = names[i]
                    val res = Exporter.write(this@MainActivity, tree, name) { tmp ->
                        WavExport.write(
                            tmp, slice, info.channels, info.sampleRate,
                            settings.exportFormat, settings.exportMono,
                        )
                    }
                    if (res.isSuccess) written++ else firstError = firstError ?: res.exceptionOrNull()?.message
                }
                written to firstError
            }
            exportStatus = if (error != null) "Exported $ok, failed: $error" else "Exported $ok chop(s)"
        }
    }

    private fun preview(loop: Boolean) {
        val d = editData ?: return
        val info = editInfo ?: return
        val ch = info.channels
        val from = (editIn * ch).coerceIn(0, d.size)
        val to = (editOut * ch).coerceIn(from, d.size)
        if (to <= from) {
            editStatus = "Selection is empty."
            return
        }
        val slice = d.copyOfRange(from, to)
        editPreview = true
        editProgress = 0f
        player.playSamples(slice, ch, info.sampleRate, loop) { err ->
            runOnUiThread {
                editPreview = false
                if (err != null) editStatus = err
            }
        }
    }

    private fun File.parentDir(): File = parentFile ?: File("/")

    override fun onDestroy() {
        player.stop()
        super.onDestroy()
    }
}

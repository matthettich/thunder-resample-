package xyz.matthettich.resample.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import xyz.matthettich.resample.audio.SampleFormat
import xyz.matthettich.resample.audio.Segment
import xyz.matthettich.resample.audio.Waveform

/** Export settings shown in the editor (PLAN.md §2, Export). */
data class ExportUi(
    val format: SampleFormat,
    val mono: Boolean,
    val folderName: String?,
    val pattern: String,
    val status: String?,
)

/** Callbacks for the editor's buttons; kept in one class so the screen stays readable. */
data class EditorActions(
    val onPreview: () -> Unit,
    val onExportFormat: (SampleFormat) -> Unit,
    val onExportMono: (Boolean) -> Unit,
    val onPattern: (String) -> Unit,
    val onPickFolder: () -> Unit,
    val onExport: () -> Unit,
    val onExportChops: () -> Unit,
    val onLoop: () -> Unit,
    val onStop: () -> Unit,
    val onTrim: () -> Unit,
    val onFadeIn: () -> Unit,
    val onFadeOut: () -> Unit,
    val onNormalize: () -> Unit,
    val onDc: () -> Unit,
    val onReverse: () -> Unit,
    val onChopSilence: () -> Unit,
    val onChopTransient: () -> Unit,
    val onChopWrite: () -> Unit,
    val onDetectNote: () -> Unit,
    val onRenameNote: () -> Unit,
    val onSave: () -> Unit,
    val onReload: () -> Unit,
)

@Composable
fun EditorScreen(
    fileName: String?,
    wave: Waveform?,
    frames: Int,
    sampleRate: Int,
    channels: Int,
    durationMs: Long,
    selIn: Int,
    selOut: Int,
    activeHandle: Int,
    onSelection: (Int, Int) -> Unit,
    onActiveHandle: (Int) -> Unit,
    zoom: Float,
    onZoom: (Float) -> Unit,
    viewStart: Float,
    onViewStart: (Float) -> Unit,
    playhead: Float?,
    playing: Boolean,
    note: String?,
    dirty: Boolean,
    status: String?,
    fadeMs: Int,
    onFadeMs: (Int) -> Unit,
    zeroSnap: Boolean,
    onZeroSnap: (Boolean) -> Unit,
    chop: List<Segment>,
    chopKeep: List<Boolean>,
    onChopKeep: (Int, Boolean) -> Unit,
    export: ExportUi,
    actions: EditorActions,
    modifier: Modifier = Modifier,
) {
    if (fileName == null || frames <= 0) {
        Column(
            modifier
                .fillMaxSize()
                .background(Skin.paper)
                .padding(16.dp),
        ) {
            Text("EDITOR", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(12.dp))
            Text("Pick a take in RECORDER, then tap EDIT.", style = MaterialTheme.typography.bodyMedium)
        }
        return
    }

    Column(
        modifier
            .fillMaxSize()
            .background(Skin.paper)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(fileName, style = MaterialTheme.typography.titleMedium, maxLines = 1)
                Text(
                    "${formatMs(durationMs)} · ${frames} frames · ${sampleRate} Hz" +
                        (if (dirty) " · EDITED" else ""),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(note?.let { "NOTE $it" } ?: "", style = MaterialTheme.typography.labelLarge, color = Skin.green)
        }
        Spacer(Modifier.height(10.dp))

        WaveEditor(
            wave = wave,
            frames = frames,
            selIn = selIn,
            selOut = selOut,
            zoom = zoom,
            viewStart = viewStart,
            playhead = playhead,
            onSelection = onSelection,
            onZoom = onZoom,
            onViewStart = onViewStart,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "IN ${formatMs(framesToMs(selIn, sampleRate))} · OUT ${formatMs(framesToMs(selOut, sampleRate))} " +
                "· ${formatMs(framesToMs(selOut - selIn, sampleRate))}",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SkinButton(
                "IN",
                Modifier.weight(1f),
                fill = if (activeHandle == 0) Skin.pink else Skin.panel,
                onClick = { onActiveHandle(0) },
            )
            SkinButton(
                "OUT",
                Modifier.weight(1f),
                fill = if (activeHandle == 1) Skin.green else Skin.panel,
                textColor = if (activeHandle == 1) Skin.on else Skin.ink,
                onClick = { onActiveHandle(1) },
            )
            SkinButton(
                "ZERO-X",
                Modifier.weight(1f),
                fill = if (zeroSnap) Skin.green else Skin.panel,
                textColor = if (zeroSnap) Skin.on else Skin.ink,
            ) { onZeroSnap(!zeroSnap) }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            val step = sampleRate / 100              // 10 ms
            SkinButton("−10 ms", Modifier.weight(1f)) {
                // Earlier for both handles; IN and OUT stay ordered and inside the take.
                if (activeHandle == 0) onSelection(maxOf(0, selIn - step), selOut)
                else onSelection(selIn, maxOf(selIn, selOut - step))
            }
            SkinButton("+10 ms", Modifier.weight(1f)) {
                if (activeHandle == 0) onSelection(minOf(selOut, selIn + step), selOut)
                else onSelection(selIn, minOf(frames, selOut + step))
            }
            SkinButton("FIT", Modifier.weight(1f)) {
                onZoom(1f)
                onViewStart(0f)
            }
        }
        Spacer(Modifier.height(8.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SkinButton("▶ SEL", Modifier.weight(1f)) { actions.onPreview() }
            SkinButton("LOOP", Modifier.weight(1f), fill = if (playing) Skin.pink else Skin.panel) { actions.onLoop() }
            SkinButton("■", Modifier.weight(1f), fill = Skin.green, textColor = Skin.on) { actions.onStop() }
        }
        Spacer(Modifier.height(8.dp))

        SectionLabel("Trim and shape")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SkinButton("TRIM", Modifier.weight(1f), fill = Skin.pink) { actions.onTrim() }
            SkinButton("FADE IN", Modifier.weight(1f)) { actions.onFadeIn() }
            SkinButton("FADE OUT", Modifier.weight(1f)) { actions.onFadeOut() }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(10, 50, 100, 500).forEach { ms ->
                SkinButton(
                    "$ms",
                    Modifier.weight(1f),
                    fill = if (fadeMs == ms) Skin.green else Skin.panel,
                    textColor = if (fadeMs == ms) Skin.on else Skin.ink,
                ) { onFadeMs(ms) }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SkinButton("NORMALIZE", Modifier.weight(1f)) { actions.onNormalize() }
            SkinButton("DC", Modifier.weight(1f)) { actions.onDc() }
            SkinButton("REVERSE", Modifier.weight(1f)) { actions.onReverse() }
        }

        Spacer(Modifier.height(16.dp))
        SectionLabel("Auto-chop")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SkinButton("BY SILENCE", Modifier.weight(1f)) { actions.onChopSilence() }
            SkinButton("BY TRANSIENT", Modifier.weight(1f)) { actions.onChopTransient() }
        }
        Spacer(Modifier.height(6.dp))
        if (chop.isEmpty()) {
            Text("No chops yet.", style = MaterialTheme.typography.bodySmall)
        } else {
            Text(
                "${chop.size} chop(s) · untick any you don't want",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 4.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            chop.forEachIndexed { i, seg ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(if (chopKeep.getOrElse(i) { true }) Skin.panel else Skin.panel2)
                        .border(1.dp, Skin.ink)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "%02d".format(i + 1),
                        style = MaterialTheme.typography.labelMedium,
                        color = Skin.pink,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        "${formatMs(framesToMs(seg.startFrame, sampleRate))} – " +
                            "${formatMs(framesToMs(seg.endFrame, sampleRate))} " +
                            "(${formatMs(framesToMs(seg.frames, sampleRate))})",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    Spacer(Modifier.weight(1f))
                    SkinButton(
                        if (chopKeep.getOrElse(i) { true }) "KEEP" else "SKIP",
                        fill = if (chopKeep.getOrElse(i) { true }) Skin.green else Skin.panel,
                        textColor = if (chopKeep.getOrElse(i) { true }) Skin.on else Skin.ink,
                    ) { onChopKeep(i, !(chopKeep.getOrElse(i) { true })) }
                }
            }
        }
        if (chop.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            SkinButton(
                "WRITE ${chopKeep.count { it }} TAKE(S)",
                Modifier.fillMaxWidth(),
                fill = Skin.pink,
                enabled = chopKeep.any { it },
            ) { actions.onChopWrite() }
        }

        Spacer(Modifier.height(16.dp))
        SectionLabel("Pitch and name")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SkinButton("DETECT NOTE", Modifier.weight(1f)) { actions.onDetectNote() }
            SkinButton("NAME WITH NOTE", Modifier.weight(1f), enabled = note != null) { actions.onRenameNote() }
        }

        Spacer(Modifier.height(16.dp))
        SectionLabel("Export")
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f)) {
                Text("FOLDER", style = MaterialTheme.typography.labelMedium, color = Skin.ink2)
                Text(export.folderName ?: "not set", style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            SkinButton("CHOOSE", onClick = actions.onPickFolder)
        }
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SampleFormat.values().forEach { f ->
                SkinButton(
                    when (f) {
                        SampleFormat.PCM16 -> "16"
                        SampleFormat.PCM24 -> "24"
                        SampleFormat.FLOAT32 -> "32F"
                    },
                    Modifier.weight(1f),
                    fill = if (export.format == f) Skin.green else Skin.panel,
                    textColor = if (export.format == f) Skin.on else Skin.ink,
                ) { actions.onExportFormat(f) }
            }
            SkinButton(
                "MONO",
                Modifier.weight(1f),
                fill = if (export.mono) Skin.green else Skin.panel,
                textColor = if (export.mono) Skin.on else Skin.ink,
            ) { actions.onExportMono(!export.mono) }
        }
        Spacer(Modifier.height(6.dp))
        Text("NAME PATTERN · {name} {note} {n} {date}", style = MaterialTheme.typography.labelMedium, color = Skin.ink2)
        BasicTextField(
            value = export.pattern,
            onValueChange = actions.onPattern,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.merge(TextStyle(color = Skin.ink)),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Skin.pink),
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .background(Skin.panel)
                .border(1.dp, Skin.ink)
                .padding(horizontal = 8.dp, vertical = 10.dp),
        )
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SkinButton("EXPORT WAV", Modifier.weight(1f), fill = Skin.pink) { actions.onExport() }
            SkinButton(
                "EXPORT ${chopKeep.count { it }} CHOP(S)",
                Modifier.weight(1f),
                enabled = chop.isNotEmpty() && chopKeep.any { it },
            ) { actions.onExportChops() }
        }
        if (export.status != null) {
            Text(export.status, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }

        Spacer(Modifier.height(16.dp))
        SectionLabel("Keep changes")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SkinButton("SAVE", Modifier.weight(1f), fill = Skin.green, textColor = Skin.on, enabled = dirty) {
                actions.onSave()
            }
            SkinButton("RELOAD", Modifier.weight(1f), enabled = dirty) { actions.onReload() }
        }
        if (status != null) {
            Text(status, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

/**
 * Min/max waveform with a selection, pink IN / green OUT handles and a playhead.
 * Pinch zooms (1×..64×), two-finger drag pans, a tap moves the active handle.
 */
@Composable
private fun WaveEditor(
    wave: Waveform?,
    frames: Int,
    selIn: Int,
    selOut: Int,
    zoom: Float,
    viewStart: Float,
    playhead: Float?,
    onSelection: (Int, Int) -> Unit,
    onZoom: (Float) -> Unit,
    onViewStart: (Float) -> Unit,
) {
    val z = zoom.coerceIn(1f, 64f)
    val span = 1f / z
    val start = viewStart.coerceIn(0f, 1f - span)
    Box(
        Modifier
            .fillMaxWidth()
            .height(150.dp)
            .background(Skin.panel)
            .border(1.dp, Skin.ink)
            .pointerInput(frames, z, start, selIn, selOut) {
                detectTapGestures { offset ->
                    val frac = (start + (offset.x / size.width) * span).coerceIn(0f, 1f)
                    val frame = (frac * frames).toInt().coerceIn(0, frames)
                    // Snap to the nearer handle so a tap always does something useful.
                    if (kotlin.math.abs(frame - selIn) <= kotlin.math.abs(frame - selOut)) {
                        onSelection(frame, maxOf(frame, selOut))
                    } else {
                        onSelection(minOf(selIn, frame), frame)
                    }
                }
            }
            .pointerInput(frames, z, start) {
                detectTransformGestures { _, pan, zoomChange, _ ->
                    val newZoom = (z * zoomChange).coerceIn(1f, 64f)
                    onZoom(newZoom)
                    if (pan.x != 0f) {
                        val newSpan = 1f / newZoom
                        val delta = (pan.x / size.width) * newSpan
                        onViewStart((start - delta).coerceIn(0f, 1f - newSpan))
                    }
                }
            },
    ) {
        if (wave == null) {
            Text("…", style = MaterialTheme.typography.bodySmall, modifier = Modifier.align(Alignment.Center))
            return@Box
        }
        Canvas(Modifier.matchParentSize()) {
            val mid = size.height / 2f
            val half = size.height / 2f - 4f
            drawLine(Skin.dim, Offset(0f, mid), Offset(size.width, mid), 1f)
            val cols = wave.columns
            val fromCol = (start * cols).toInt().coerceIn(0, maxOf(0, cols - 1))
            val toCol = ((start + span) * cols).toInt().coerceIn(fromCol + 1, cols)
            val visible = toCol - fromCol
            val colW = size.width / maxOf(1, visible)
            for (i in fromCol until toCol) {
                val x = (i - fromCol) * colW + colW / 2f
                val top = mid - wave.maxs[i] * half
                val bottom = mid - wave.mins[i] * half
                drawLine(Skin.ink, Offset(x, top), Offset(x, maxOf(bottom, top + 1f)), maxOf(1f, colW))
            }
            // Selection tint.
            val inFrac = selIn.toFloat() / frames
            val outFrac = selOut.toFloat() / frames
            val xIn = ((inFrac - start) / span) * size.width
            val xOut = ((outFrac - start) / span) * size.width
            drawRect(Skin.green.copy(alpha = 0.10f), Offset(maxOf(0f, xIn), 0f), androidx.compose.ui.geometry.Size(
                maxOf(0f, minOf(size.width, xOut) - maxOf(0f, xIn)), size.height
            ))
            drawLine(Skin.pink, Offset(xIn, 0f), Offset(xIn, size.height), 3f)
            drawLine(Skin.green, Offset(xOut, 0f), Offset(xOut, size.height), 3f)
            if (playhead != null) {
                val px = ((playhead - start) / span) * size.width
                if (px in 0f..size.width) drawLine(Skin.pink.copy(alpha = 0.6f), Offset(px, 0f), Offset(px, size.height), 2f)
            }
        }
    }
}

private fun framesToMs(frames: Number, sampleRate: Int): Long =
    if (sampleRate <= 0) 0 else frames.toLong() * 1000 / sampleRate

private fun formatMs(ms: Long): String {
    val s = ms / 1000
    return "%02d:%02d.%03d".format(s / 60, s % 60, ms % 1000)
}

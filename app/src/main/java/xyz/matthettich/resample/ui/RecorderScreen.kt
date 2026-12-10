package xyz.matthettich.resample.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import xyz.matthettich.resample.audio.Levels
import xyz.matthettich.resample.audio.Waveform
import xyz.matthettich.resample.capture.CaptureOptions
import xyz.matthettich.resample.capture.CaptureState
import xyz.matthettich.resample.capture.CaptureStatus
import java.io.File

data class TakeItem(val file: File, val durationMs: Long)

@Composable
fun RecorderScreen(
    state: CaptureState,
    takes: List<TakeItem>,
    playing: File?,
    selected: File?,
    selectedWave: Waveform?,
    playProgress: Float?,
    playerError: String?,
    onSelect: (File) -> Unit,
    onRecord: () -> Unit,
    onStop: () -> Unit,
    onGrab: () -> Unit,
    onPlay: (File) -> Unit,
    onShare: (File) -> Unit,
    onDelete: (File) -> Unit,
    onEdit: (File) -> Unit,
    options: CaptureOptions,
    onOptions: (CaptureOptions) -> Unit,
    onTone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val recording = state.status == CaptureStatus.RECORDING
    Column(
        modifier
            .fillMaxSize()
            .background(Skin.paper)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text(
            buildAnnotatedString {
                append("THUNDER")
                withStyle(SpanStyle(color = Skin.pink)) { append("+") }
                append(" RESAMPLE")
            },
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(Modifier.height(16.dp))

        Column(
            Modifier
                .fillMaxWidth()
                .background(Skin.panel)
                .border(1.dp, Skin.ink)
                .padding(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(formatTime(state.elapsedMs), style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.weight(1f))
                Text(
                    when {
                        !recording -> when (state.status) {
                            CaptureStatus.STARTING -> "STARTING"
                            CaptureStatus.ERROR -> "ERROR"
                            else -> "READY"
                        }
                        state.triggerMode -> if (state.triggerActive) "● HIT" else "ARMED"
                        else -> "● REC"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    color = if (recording && (!state.triggerMode || state.triggerActive)) Skin.pink else Skin.ink2,
                )
            }
            Spacer(Modifier.height(10.dp))
            StereoMeter(state.meterL, state.meterR, state.clipped, Modifier.fillMaxWidth())
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SkinButton(
                    if (state.triggerMode) "Arm" else "Rec",
                    Modifier.weight(1f),
                    fill = if (recording) Skin.pink else Skin.panel,
                    enabled = state.status == CaptureStatus.IDLE || state.status == CaptureStatus.ERROR,
                    onClick = onRecord,
                )
                SkinButton(
                    "Stop",
                    Modifier.weight(1f),
                    fill = Skin.green,
                    textColor = Skin.on,
                    enabled = recording,
                    onClick = onStop,
                )
            }
            Spacer(Modifier.height(8.dp))
            SkinButton(
                "Grab ${state.grabSeconds} s",
                Modifier.fillMaxWidth(),
                fill = Skin.green,
                textColor = Skin.on,
                enabled = recording,
                onClick = onGrab,
            )
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val idle = !recording && state.status != CaptureStatus.STARTING
                SkinButton(
                    "Trigger",
                    Modifier.weight(1f),
                    fill = if (options.triggerMode) Skin.green else Skin.panel,
                    textColor = if (options.triggerMode) Skin.on else Skin.ink,
                    enabled = idle,
                ) { onOptions(options.copy(triggerMode = !options.triggerMode)) }
                SkinButton(
                    "16-bit",
                    Modifier.weight(1f),
                    fill = if (options.force16Bit) Skin.green else Skin.panel,
                    textColor = if (options.force16Bit) Skin.on else Skin.ink,
                    enabled = idle,
                ) { onOptions(options.copy(force16Bit = !options.force16Bit)) }
                SkinButton(
                    "Mirror",
                    Modifier.weight(1f),
                    fill = if (options.mirrorDisplay) Skin.green else Skin.panel,
                    textColor = if (options.mirrorDisplay) Skin.on else Skin.ink,
                    enabled = idle,
                ) { onOptions(options.copy(mirrorDisplay = !options.mirrorDisplay)) }
            }
            Spacer(Modifier.height(8.dp))
            SkinButton("Tone (self-test)", Modifier.fillMaxWidth(), onClick = onTone)
            if (recording) {
                Hint(state.formatInfo)
                Hint(state.debugInfo)
            }
            if (state.triggerMode && recording) {
                Hint(
                    "Trigger −50 dBFS, stops after 1.5 s of silence. Each hit becomes its own take " +
                        "when you stop. ${state.triggerHits} hit(s) so far."
                )
            }
            if (recording && state.silentMs > 3000) {
                Hint(
                    "Silence so far. Play something — if a synth app stays silent it may block capture. " +
                        "Check its audio settings: turn off low-latency / exclusive / AAudio, or choose " +
                        "OpenSL / compatibility mode."
                )
            }
            if (state.overruns > 0) Hint("Disk fell behind ${state.overruns}×; some audio was dropped.")
            if (!state.usingFloat && recording) Hint("Device gave 16-bit capture (float unavailable).")
            state.message?.let { Hint(it) }
        }

        if (selected != null) {
            Spacer(Modifier.height(16.dp))
            SectionLabel(selected.nameWithoutExtension)
            WaveformView(selectedWave, playProgress)
            val w = selectedWave
            if (w != null) {
                Hint(
                    if (w.isSilent) "SILENT — nothing was captured in this take."
                    else "PEAK %.1f dBFS".format(Levels.toDb(w.peak))
                )
            }
            playerError?.let { Hint(it) }
            Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SkinButton("${if (playing == selected) "■ Stop" else "▶ Play"}", Modifier.weight(1f)) { onPlay(selected) }
                SkinButton("Share", Modifier.weight(1f)) { onShare(selected) }
                SkinButton("Delete", Modifier.weight(1f)) { onDelete(selected) }
            }
            Spacer(Modifier.height(8.dp))
            SkinButton("Edit take", Modifier.fillMaxWidth(), fill = Skin.pink) { onEdit(selected) }
        }

        Spacer(Modifier.height(20.dp))
        SectionLabel("Takes")
        if (takes.isNotEmpty()) {
            Text(
                "${takes.size} take(s) · tap one to view",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        if (takes.isEmpty()) {
            Text("Nothing yet. Hit REC, then play a synth app.", style = MaterialTheme.typography.bodySmall)
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            takes.forEach { t ->
                TakeRow(t, t.file == playing, t.file == selected, onSelect, onPlay, onShare, onDelete)
            }
        }
    }
}

@Composable
private fun TakeRow(
    t: TakeItem,
    isPlaying: Boolean,
    isSelected: Boolean,
    onSelect: (File) -> Unit,
    onPlay: (File) -> Unit,
    onShare: (File) -> Unit,
    onDelete: (File) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (isSelected) Skin.panel2 else Skin.panel)
            .border(if (isSelected) 2.dp else 1.dp, Skin.ink)
            .clickable { onSelect(t.file) }
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(t.file.nameWithoutExtension, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
            Text(formatTime(t.durationMs), style = MaterialTheme.typography.bodySmall)
        }
        SkinButton(
            if (isPlaying) "■" else "▶",
            fill = if (isPlaying) Skin.pink else Skin.panel,
            onClick = { onPlay(t.file) },
        )
        SkinButton("Share", onClick = { onShare(t.file) })
        SkinButton("Del", onClick = { onDelete(t.file) })
    }
}

@Composable
private fun Hint(text: String) {
    Box(Modifier.padding(top = 10.dp)) {
        Text(text, style = MaterialTheme.typography.bodySmall)
    }
}

private fun formatTime(ms: Long): String {
    val s = ms / 1000
    return "%02d:%02d.%d".format(s / 60, s % 60, (ms % 1000) / 100)
}

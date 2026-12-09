package xyz.matthettich.resample.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import xyz.matthettich.resample.audio.Waveform

/** Ink min/max waveform on the panel, dim centre line, pink playhead. */
@Composable
fun WaveformView(wave: Waveform?, progress: Float?, modifier: Modifier = Modifier) {
    Box(
        modifier
            .fillMaxWidth()
            .height(120.dp)
            .background(Skin.panel)
            .border(1.dp, Skin.ink),
        contentAlignment = Alignment.Center,
    ) {
        if (wave == null) {
            Text("…", style = MaterialTheme.typography.bodySmall)
            return@Box
        }
        Canvas(Modifier.matchParentSize()) {
            val mid = size.height / 2f
            val half = size.height / 2f - 4f
            drawLine(Skin.dim, Offset(0f, mid), Offset(size.width, mid), 1f)
            val n = wave.columns
            val colW = size.width / n
            val stroke = maxOf(1f, colW)
            for (i in 0 until n) {
                val x = i * colW + colW / 2f
                val top = mid - wave.maxs[i] * half
                val bottom = mid - wave.mins[i] * half
                drawLine(Skin.ink, Offset(x, top), Offset(x, maxOf(bottom, top + 1f)), stroke)
            }
            if (progress != null) {
                val x = progress * size.width
                drawLine(Skin.pink, Offset(x, 0f), Offset(x, size.height), 3f)
            }
        }
    }
}

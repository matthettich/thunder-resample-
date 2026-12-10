package xyz.matthettich.resample.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Square, 1 px ink outline, uppercase label: Thunder Plus's pad-key look. */
@Composable
fun SkinButton(
    label: String,
    modifier: Modifier = Modifier,
    fill: Color = Skin.panel,
    textColor: Color = Skin.ink,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .background(if (enabled) fill else Skin.panel2)
            .border(1.dp, if (enabled) Skin.ink else Skin.dim)
            .clickable(enabled = enabled, onClick = onClick)
            // 8 dp keeps a long label like NORMALIZE on one line in a third of a 360 dp screen.
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label.uppercase(),
            style = MaterialTheme.typography.labelLarge,
            color = if (enabled) textColor else Skin.dim,
        )
    }
}

/** Horizontal L/R peak meter, -60..0 dBFS, green fill turning pink at the top. */
@Composable
fun StereoMeter(left: Float, right: Float, clipped: Boolean, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MeterBar("L", left, clipped)
        MeterBar("R", right, clipped)
    }
}

@Composable
private fun MeterBar(label: String, value: Float, clipped: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(16.dp))
        Box(
            Modifier
                .weight(1f)
                .height(14.dp)
                .background(Skin.panel)
                .border(1.dp, Skin.ink)
        ) {
            Box(
                Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(value.coerceIn(0f, 1f))
                    .padding(1.dp)
                    .background(if (value > 0.95f) Skin.pink else Skin.green)
            )
        }
        Box(
            Modifier
                .padding(start = 4.dp)
                .width(14.dp)
                .height(14.dp)
                .background(if (clipped) Skin.pink else Skin.panel)
                .border(1.dp, Skin.ink)
        )
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = Skin.ink2,
        modifier = modifier.padding(bottom = 6.dp),
    )
}

package xyz.matthettich.resample.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import xyz.matthettich.resample.data.Settings

/**
 * Capture settings, including the M1 self-test switches (TONE, 16-BIT, MIRROR) that used
 * to sit on the recorder (PLAN.md M5).
 */
@Composable
fun SettingsScreen(
    settings: Settings,
    onChange: (Settings) -> Unit,
    onTone: () -> Unit,
    version: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxSize()
            .background(Skin.paper)
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text("SETTINGS", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))

        SectionLabel("Capture")
        SkinButton("TONE (SELF-TEST)", Modifier.fillMaxWidth()) { onTone() }
        Hint(
            "Tap TONE while recording. If the take shows the tone, capture works and a silent " +
                "synth app is blocking it."
        )
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Choice("FLOAT", selected = !settings.force16Bit, modifier = Modifier.weight(1f)) {
                onChange(settings.copy(force16Bit = false))
            }
            Choice("16-BIT", selected = settings.force16Bit, modifier = Modifier.weight(1f)) {
                onChange(settings.copy(force16Bit = true))
            }
        }
        Hint("16-BIT forces 16-bit capture. Only use it if float capture stays silent on your phone.")
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Choice("MIRROR OFF", selected = !settings.mirrorDisplay, modifier = Modifier.weight(1f)) {
                onChange(settings.copy(mirrorDisplay = false))
            }
            Choice("MIRROR ON", selected = settings.mirrorDisplay, modifier = Modifier.weight(1f)) {
                onChange(settings.copy(mirrorDisplay = true))
            }
        }
        Hint("MIRROR is a workaround for phones that only feed capture with a display attached. Keep it off.")

        Spacer(Modifier.height(20.dp))
        SectionLabel("Retro grab")
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(30, 60, 120).forEach { s ->
                Choice("$s s", selected = settings.grabSeconds == s, modifier = Modifier.weight(1f)) {
                    onChange(settings.copy(grabSeconds = s))
                }
            }
        }
        Hint("How much audio GRAB keeps. 120 s needs about 46 MB of memory while armed.")

        Spacer(Modifier.height(20.dp))
        SectionLabel("Trigger")
        Text("Threshold", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(-60f, -50f, -40f).forEach { db ->
                Choice("%.0f dB".format(db), selected = settings.thresholdDb == db, modifier = Modifier.weight(1f)) {
                    onChange(settings.copy(thresholdDb = db))
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Text("Stop after", style = MaterialTheme.typography.bodySmall)
        Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(500, 1500, 3000).forEach { ms ->
                Choice("%.1f s".format(ms / 1000f), selected = settings.holdMs == ms, modifier = Modifier.weight(1f)) {
                    onChange(settings.copy(holdMs = ms))
                }
            }
        }
        Hint("A hit starts above the threshold and ends after this much silence. Each hit becomes its own take.")

        Spacer(Modifier.height(20.dp))
        SectionLabel("About")
        Column(
            Modifier
                .fillMaxWidth()
                .background(Skin.panel)
                .border(1.dp, Skin.ink)
                .padding(12.dp),
        ) {
            Text("THUNDER RESAMPLE $version", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            Text(
                "Records device audio through Android's playback capture. Takes stay in app storage " +
                    "until you export them to a folder.",
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    SkinButton(
        label,
        modifier,
        fill = if (selected) Skin.green else Skin.panel,
        textColor = if (selected) Skin.on else Skin.ink,
        onClick = onClick,
    )
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp))
}

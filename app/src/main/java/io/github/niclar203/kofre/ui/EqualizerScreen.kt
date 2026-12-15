package io.github.niclar203.kofre.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.niclar203.kofre.R
import io.github.niclar203.kofre.core.EqualizerSettings
import io.github.niclar203.kofre.player.EqualizerPreset
import io.github.niclar203.kofre.player.equalizerBands
import kotlin.math.roundToInt

/** Used by the settings screen, the music and the video panel. */
@Composable
fun EqualizerControls(eq: EqualizerSettings, modifier: Modifier = Modifier, onChange: (EqualizerSettings) -> Unit) {
    Column(modifier.verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Row(
            Modifier.fillMaxWidth().toggleable(eq.enabled, role = Role.Switch) { onChange(eq.copy(enabled = it)) }.heightIn(min = 56.dp).padding(horizontal = 24.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.equalizer), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(eq.enabled, null)
        }
        val current = EqualizerPreset.of(eq)
        ChipRow(Modifier.padding(vertical = 8.dp)) {
            EqualizerPreset.entries.forEach { p ->
                FilterChip(eq.enabled && current == p, { onChange(EqualizerSettings(true, p.preamp, p.bands)) }, { Text(stringResource(p.label)) })
            }
        }
        BandSlider(stringResource(R.string.eq_level), eq.preamp, 20f, eq.enabled) { onChange(eq.copy(preamp = it)) }
        equalizerBands.forEachIndexed { i, hz ->
            BandSlider(if (hz >= 1000) "${hz / 1000} kHz" else "$hz Hz", eq.bands[i], EqualizerSettings.LIMIT, eq.enabled) { v ->
                onChange(eq.copy(bands = eq.bands.toMutableList().also { it[i] = v }))
            }
        }
    }
}

@Composable
private fun BandSlider(label: String, value: Float, limit: Float, enabled: Boolean, onChange: (Float) -> Unit) {
    val shown = String.format(LocalConfiguration.current.locales[0], "%+.0f dB", value)
    Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        Text(label, Modifier.width(64.dp), style = MaterialTheme.typography.labelMedium)
        Slider(
            value, { onChange(it.roundToInt().toFloat()) }, Modifier.weight(1f).semantics { contentDescription = "$label $shown" },
            enabled = enabled, valueRange = -limit..limit,
        )
        Text(shown, Modifier.width(52.dp), style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.End)
    }
}

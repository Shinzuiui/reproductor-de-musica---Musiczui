package com.example.musiczui.ui.player.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.viewmodel.controllers.DspAndEqController

@Composable
internal fun DspPitchAndTempoSection(dsp: DspAndEqController) {
    val speed = dsp.speed
    val pitchSemiTones = dsp.pitchSemiTones
    val isVinylLinked = dsp.isVinylLinked
    val isFormantPreserved = dsp.isFormantPreserved
    val transientMode = dsp.transientMode

    // 1. Control de Velocidad
    DspSliderCard(
        title = "Velocidad",
        icon = Icons.Rounded.Speed,
        value = speed,
        displayValue = "${"%.2f".format(speed)}x",
        range = 0.5f..2.0f,
        defaultValue = 1.0f,
        step = 0.05f,
        accentColor = SpatialIce,
        onValueChange = dsp::updateSpeed
    )

    // 2. Control de Tono (Pitch) + Vinilo Sinc Puro / Voz Natural
    val pitchSign = if (pitchSemiTones > 0) "+" else ""
    DspSliderCard(
        title = "Tono (Pitch)",
        icon = Icons.Rounded.MusicNote,
        value = pitchSemiTones,
        displayValue = "$pitchSign${"%.2f".format(pitchSemiTones)} st",
        range = -12.0f..12.0f,
        defaultValue = 0.0f,
        step = 0.5f,
        accentColor = SpatialIce,
        onValueChange = dsp::updatePitch,
        contentBelow = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpatialPillChip(
                    label = "Modo Vinilo",
                    icon = Icons.Rounded.Album,
                    selected = isVinylLinked,
                    accentColor = SpatialFrostWhite,
                    onClick = dsp::toggleVinylLinked
                )
                SpatialPillChip(
                    label = "Voz Natural",
                    icon = Icons.Rounded.RecordVoiceOver,
                    selected = isFormantPreserved,
                    accentColor = SpatialFrostWhite,
                    onClick = dsp::toggleFormant
                )
            }
        }
    )

    // 3. Respuesta de Transitorios (Rubber Band R3 real windowing)
    SpatialGlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        containerColor = SpatialGlassSurfaceRaised
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.FlashOn,
                        contentDescription = null,
                        tint = SpatialIce,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Transitorios DSP",
                        style = MaterialTheme.typography.titleMedium,
                        color = SpatialTextPrimary
                    )
                }
                Text(
                    text = "32-BIT FLOAT",
                    style = MaterialTheme.typography.labelSmall,
                    color = SpatialIce
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SpatialPillChip(
                    label = "Crisp",
                    icon = Icons.Rounded.Bolt,
                    selected = transientMode == 0,
                    accentColor = SpatialIce,
                    modifier = Modifier.weight(1f),
                    onClick = { dsp.updateTransientMode(0) }
                )
                SpatialPillChip(
                    label = "Balance",
                    icon = Icons.Rounded.Balance,
                    selected = transientMode == 1,
                    accentColor = SpatialIce,
                    modifier = Modifier.weight(1f),
                    onClick = { dsp.updateTransientMode(1) }
                )
                SpatialPillChip(
                    label = "Suave",
                    icon = Icons.Rounded.Waves,
                    selected = transientMode == 2,
                    accentColor = SpatialIce,
                    modifier = Modifier.weight(1f),
                    onClick = { dsp.updateTransientMode(2) }
                )
            }
        }
    }
}

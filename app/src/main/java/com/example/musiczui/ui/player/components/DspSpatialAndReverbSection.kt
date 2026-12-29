package com.example.musiczui.ui.player.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.theme.MonospaceNumbers
import com.example.musiczui.ui.theme.SpatialAmber
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.viewmodel.controllers.DspAndEqController
import kotlin.math.roundToInt

@Composable
internal fun DspSpatialAndReverbSection(dsp: DspAndEqController) {
    var showReverbDetails by remember { mutableStateOf(false) }

    val spatialMode = dsp.spatialMode
    val spatialIntensity = dsp.spatialIntensity
    val reverbWet = dsp.reverbWet
    val reverbRoomSize = dsp.reverbRoomSize
    val reverbLowCutHz = dsp.reverbLowCutHz
    val reverbHighCutHz = dsp.reverbHighCutHz
    val reverbPreDelayMs = dsp.reverbPreDelayMs

    // 4. Audio Espacial 3D (Binaural / Mid-Side selectivo por frecuencia)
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
                        imageVector = Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = SpatialIce,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Audio Espacial 3D",
                        style = MaterialTheme.typography.titleMedium,
                        color = SpatialTextPrimary
                    )
                }
                Text(
                    text = when (spatialMode) {
                        1 -> "ESTUDIO"
                        2 -> "SALA KEMAR"
                        3 -> "HRTF KEMAR"
                        4 -> "8D KEMAR"
                        else -> "OFF"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (spatialMode != 0) SpatialIce else SpatialTextMuted
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SpatialPillChip(
                        label = "Off",
                        selected = spatialMode == 0,
                        accentColor = SpatialIce,
                        modifier = Modifier.weight(1f),
                        onClick = { dsp.updateSpatialMode(0) }
                    )
                    SpatialPillChip(
                        label = "Estudio",
                        selected = spatialMode == 1,
                        accentColor = SpatialIce,
                        modifier = Modifier.weight(1f),
                        onClick = { dsp.updateSpatialMode(1) }
                    )
                    SpatialPillChip(
                        label = "Sala 3D",
                        selected = spatialMode == 2,
                        accentColor = SpatialIce,
                        modifier = Modifier.weight(1f),
                        onClick = { dsp.updateSpatialMode(2) }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SpatialPillChip(
                        label = "HRTF",
                        selected = spatialMode == 3,
                        accentColor = SpatialIce,
                        modifier = Modifier.weight(1f),
                        onClick = { dsp.updateSpatialMode(3) }
                    )
                    SpatialPillChip(
                        label = "8D Orbital",
                        selected = spatialMode == 4,
                        accentColor = SpatialIce,
                        modifier = Modifier.weight(1f),
                        onClick = { dsp.updateSpatialMode(4) }
                    )
                }
            }

            AnimatedVisibility(visible = spatialMode != 0) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = when (spatialMode) {
                            1 -> "Anchura estéreo limpia (bajos mono <105 Hz)"
                            2 -> "Sala binaural MIT KEMAR ±35° con FFTConvolver"
                            3 -> "HRTF real medido MIT KEMAR ±45° (FFTConvolver)"
                            4 -> "Órbita 360° con HRTF real MIT KEMAR + halo"
                            else -> ""
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = SpatialTextMuted
                    )
                    CompactDspSliderRow(
                        label = "Intensidad 3D",
                        valueText = "${(spatialIntensity * 100f).roundToInt()}%",
                        value = spatialIntensity,
                        range = 0f..1f,
                        accentColor = SpatialIce,
                        onValueChange = dsp::updateSpatialIntensity
                    )
                }
            }
        }
    }

    // 5. Reverberación de Estudio Avanzada (Wet, Room, Low/High Cut, Pre-Delay)
    DspSliderCard(
        title = "Reverberación",
        icon = Icons.Rounded.SurroundSound,
        value = reverbWet,
        displayValue = "${(reverbWet * 100f).roundToInt()}%",
        range = 0.0f..1.0f,
        defaultValue = 0.0f,
        step = 0.05f,
        accentColor = SpatialAmber,
        onValueChange = dsp::updateReverb,
        contentBelow = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SpatialPillChip(
                        label = "Íntimo",
                        selected = reverbRoomSize in 0.20f..0.40f,
                        accentColor = SpatialAmber,
                        modifier = Modifier.weight(1f),
                        onClick = { dsp.applyReverbPreset(0.32f, 220f, 5200f, 8f) }
                    )
                    SpatialPillChip(
                        label = "Estudio",
                        selected = reverbRoomSize in 0.48f..0.60f && reverbHighCutHz >= 5800f,
                        accentColor = SpatialAmber,
                        modifier = Modifier.weight(1f),
                        onClick = { dsp.applyReverbPreset(0.54f, 160f, 6800f, 18f) }
                    )
                    SpatialPillChip(
                        label = "Slowed",
                        selected = reverbRoomSize in 0.68f..0.82f && reverbHighCutHz <= 5000f,
                        accentColor = SpatialAmber,
                        modifier = Modifier.weight(1f),
                        onClick = { dsp.applyReverbPreset(0.74f, 200f, 4200f, 28f) }
                    )
                    SpatialPillChip(
                        label = "Hall",
                        selected = reverbRoomSize >= 0.84f,
                        accentColor = SpatialAmber,
                        modifier = Modifier.weight(1f),
                        onClick = { dsp.applyReverbPreset(0.88f, 180f, 6000f, 38f) }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showReverbDetails = !showReverbDetails }
                        .padding(horizontal = 4.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Tune,
                            contentDescription = null,
                            tint = SpatialAmber,
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Ajustes finos (EQ / Sala)",
                            style = MaterialTheme.typography.labelLarge,
                            color = SpatialTextSecondary
                        )
                    }
                    Icon(
                        imageVector = if (showReverbDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (showReverbDetails) "Ocultar ajustes" else "Mostrar ajustes",
                        tint = SpatialTextMuted,
                        modifier = Modifier.size(18.dp)
                    )
                }

                AnimatedVisibility(visible = showReverbDetails) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HorizontalDivider(color = SpatialBorderSubtle.copy(alpha = 0.45f))
                        Spacer(modifier = Modifier.height(2.dp))
                        CompactDspSliderRow(
                            label = "Tamaño de sala",
                            valueText = "${(reverbRoomSize * 100f).roundToInt()}%",
                            value = reverbRoomSize,
                            range = 0.15f..0.92f,
                            accentColor = SpatialAmber,
                            onValueChange = { dsp.updateReverbAdvanced(roomSize = it) }
                        )
                        CompactDspSliderRow(
                            label = "Low Cut (limpia graves)",
                            valueText = "${reverbLowCutHz.roundToInt()} Hz",
                            value = reverbLowCutHz,
                            range = 20f..500f,
                            accentColor = SpatialAmber,
                            onValueChange = { dsp.updateReverbAdvanced(lowCutHz = it) }
                        )
                        CompactDspSliderRow(
                            label = "High Cut (calidez)",
                            valueText = "${"%.1f".format(reverbHighCutHz / 1000f)} kHz",
                            value = reverbHighCutHz,
                            range = 1500f..16000f,
                            accentColor = SpatialAmber,
                            onValueChange = { dsp.updateReverbAdvanced(highCutHz = it) }
                        )
                        CompactDspSliderRow(
                            label = "Pre-Delay (claridad vocal)",
                            valueText = "${reverbPreDelayMs.roundToInt()} ms",
                            value = reverbPreDelayMs,
                            range = 0f..80f,
                            accentColor = SpatialAmber,
                            onValueChange = { dsp.updateReverbAdvanced(preDelayMs = it) }
                        )
                    }
                }
            }
        }
    )
}

@Composable
internal fun CompactDspSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    onValueChange: (Float) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = SpatialTextSecondary
            )
            Text(
                text = valueText,
                style = MonospaceNumbers,
                color = accentColor
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = SpatialFrostWhite,
                activeTrackColor = accentColor,
                inactiveTrackColor = Color.White.copy(alpha = 0.14f)
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

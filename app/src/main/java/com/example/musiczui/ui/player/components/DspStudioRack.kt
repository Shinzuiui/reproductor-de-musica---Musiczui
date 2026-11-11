package com.example.musiczui.ui.player.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.example.musiczui.ui.theme.AmberStudio
import com.example.musiczui.ui.theme.CyanNeon

@Composable
fun DspStudioRack(
    speed: Float,
    pitchSemiTones: Float,
    reverbWet: Float,
    preAmpGainDb: Float,
    isVinylLinked: Boolean,
    isFormantPreserved: Boolean,
    transientMode: Int = 1,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onReverbChange: (Float) -> Unit,
    onPreAmpChange: (Float) -> Unit,
    onVinylLinkedToggle: () -> Unit,
    onFormantToggle: () -> Unit,
    onTransientModeChange: (Int) -> Unit = {},
    loopA: Long?,
    loopB: Long?,
    isLoopActive: Boolean,
    onSetLoopA: () -> Unit,
    onSetLoopB: () -> Unit,
    onToggleLoop: () -> Unit,
    onClearLoop: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Control de Velocidad (Tempo)
        DspSliderCard(
            title = "Velocidad",
            icon = "⚡",
            value = speed,
            displayValue = "${"%.2f".format(speed)}x",
            range = 0.5f..2.0f,
            defaultValue = 1.0f,
            step = 0.05f,
            accentColor = CyanNeon,
            onValueChange = onSpeedChange
        )

        // 2. Control de Tono (Pitch)
        val pitchSign = if (pitchSemiTones > 0) "+" else ""
        DspSliderCard(
            title = "Tono (Pitch)",
            icon = "🎵",
            value = pitchSemiTones,
            displayValue = "$pitchSign${"%.2f".format(pitchSemiTones)} st",
            range = -12.0f..12.0f,
            defaultValue = 0.0f,
            step = 0.5f,
            accentColor = CyanNeon,
            onValueChange = onPitchChange,
            contentBelow = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = isVinylLinked,
                        onClick = onVinylLinkedToggle,
                        label = { Text("🔗 Modo Vinilo") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                    FilterChip(
                        selected = isFormantPreserved,
                        onClick = onFormantToggle,
                        label = { Text("🎙️ Voz Natural") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    )
                }
            }
        )

        // 3. Respuesta de Transitorios (Motor Rubber Band R3)
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
            )
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "⚡ Transitorios (DSP)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "32-Bit Float NEON",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanNeon
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = transientMode == 0,
                        onClick = { onTransientModeChange(0) },
                        label = { Text("💥 Crisp") },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanNeon.copy(alpha = 0.25f),
                            selectedLabelColor = CyanNeon
                        )
                    )
                    FilterChip(
                        selected = transientMode == 1,
                        onClick = { onTransientModeChange(1) },
                        label = { Text("⚖️ Balance") },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanNeon.copy(alpha = 0.25f),
                            selectedLabelColor = CyanNeon
                        )
                    )
                    FilterChip(
                        selected = transientMode == 2,
                        onClick = { onTransientModeChange(2) },
                        label = { Text("🎻 Suave") },
                        modifier = Modifier.weight(1f),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = CyanNeon.copy(alpha = 0.25f),
                            selectedLabelColor = CyanNeon
                        )
                    )
                }
            }
        }

        // 4. Reverberación Acústica (Freeverb)
        DspSliderCard(
            title = "Reverberación",
            icon = "🌊",
            value = reverbWet,
            displayValue = "${(reverbWet * 100).toInt()}%",
            range = 0.0f..0.80f,
            defaultValue = 0.0f,
            step = 0.05f,
            accentColor = AmberStudio,
            onValueChange = onReverbChange
        )

        // 5. Ganancia Pre-Amp (Nativo 32-bit Float + Limitador Suave)
        val preAmpSign = if (preAmpGainDb > 0) "+" else ""
        val isHighGain = preAmpGainDb > 6.0f
        DspSliderCard(
            title = "Ganancia Pre-Amp",
            icon = "🎚️",
            value = preAmpGainDb,
            displayValue = "$preAmpSign${"%.1f".format(preAmpGainDb)} dB",
            range = -10.0f..10.0f,
            defaultValue = 0.0f,
            step = 0.5f,
            accentColor = if (isHighGain) MaterialTheme.colorScheme.error else CyanNeon,
            onValueChange = onPreAmpChange,
            warningText = if (isHighGain) "⚠️ Limitador suave de estudio activo: saturación analógica anti-clipeo." else null
        )

        // 6. Looper A-B
        LooperBar(
            loopA = loopA,
            loopB = loopB,
            isLoopActive = isLoopActive,
            onSetLoopA = onSetLoopA,
            onSetLoopB = onSetLoopB,
            onToggleLoop = onToggleLoop,
            onClearLoop = onClearLoop
        )
    }
}

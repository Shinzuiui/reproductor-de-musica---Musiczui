package com.example.musiczui.ui.player.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Balance
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.musiczui.data.CustomDspPreset
import com.example.musiczui.model.AudioOutputRoute
import com.example.musiczui.ui.components.SpatialDialog
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.theme.MonospaceNumbers
import com.example.musiczui.ui.theme.SpatialAmber
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialDanger
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialObsidian
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun DspStudioRack(
    speed: Float,
    pitchSemiTones: Float,
    reverbWet: Float,
    reverbRoomSize: Float = 0.55f,
    reverbLowCutHz: Float = 150f,
    reverbHighCutHz: Float = 6500f,
    reverbPreDelayMs: Float = 18f,
    spatialMode: Int = 0,
    spatialIntensity: Float = 0.65f,
    preAmpGainDb: Float,
    normalizationEnabled: Boolean = true,
    liveNormDbProvider: () -> Float = { 0f },
    crossfadeSeconds: Int = 0,
    currentOutputRoute: AudioOutputRoute = AudioOutputRoute.SPEAKER,
    autoRouteProfilesEnabled: Boolean = false,
    customPresets: List<CustomDspPreset> = emptyList(),
    isVinylLinked: Boolean,
    isFormantPreserved: Boolean,
    transientMode: Int = 1,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onReverbChange: (Float) -> Unit,
    onReverbRoomSizeChange: (Float) -> Unit = {},
    onReverbLowCutChange: (Float) -> Unit = {},
    onReverbHighCutChange: (Float) -> Unit = {},
    onReverbPreDelayChange: (Float) -> Unit = {},
    onApplyReverbPreset: (roomSize: Float, lowCutHz: Float, highCutHz: Float, preDelayMs: Float) -> Unit = { _, _, _, _ -> },
    onSpatialModeChange: (Int) -> Unit = {},
    onSpatialIntensityChange: (Float) -> Unit = {},
    onPreAmpChange: (Float) -> Unit,
    onToggleNormalization: () -> Unit = {},
    onCrossfadeSecondsChange: (Int) -> Unit = {},
    onToggleAutoRouteProfiles: () -> Unit = {},
    onSaveCustomPreset: (String) -> Unit = {},
    onApplyCustomPreset: (CustomDspPreset) -> Unit = {},
    onDeleteCustomPreset: (String) -> Unit = {},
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
    var showReverbDetails by remember { mutableStateOf(false) }
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var newPresetName by remember { mutableStateOf("") }
    var liveNormDb by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(normalizationEnabled) {
        if (!normalizationEnabled) {
            liveNormDb = 0f
            return@LaunchedEffect
        }
        while (true) {
            liveNormDb = liveNormDbProvider()
            delay(650L)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 0. Perfiles por salida de audio + Presets personalizados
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
                    val routeIcon = when (currentOutputRoute) {
                        AudioOutputRoute.BLUETOOTH -> Icons.Rounded.BluetoothAudio
                        AudioOutputRoute.WIRED -> Icons.Rounded.Headphones
                        AudioOutputRoute.SPEAKER -> Icons.Rounded.Speaker
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = routeIcon,
                            contentDescription = null,
                            tint = if (autoRouteProfilesEnabled) SpatialIce else SpatialTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text(
                                text = "Perfil por salida • ${currentOutputRoute.label}",
                                style = MaterialTheme.typography.titleSmall,
                                color = SpatialTextPrimary
                            )
                            Text(
                                text = if (autoRouteProfilesEnabled) {
                                    "Cambia DSP/EQ automático al conectar audífonos"
                                } else {
                                    "Guarda un ajuste distinto para altavoz, cable o BT"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = SpatialTextMuted
                            )
                        }
                    }
                    Switch(
                        checked = autoRouteProfilesEnabled,
                        onCheckedChange = { onToggleAutoRouteProfiles() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = SpatialObsidian,
                            checkedTrackColor = SpatialIce,
                            uncheckedThumbColor = SpatialTextSecondary,
                            uncheckedTrackColor = SpatialGlassSurfaceRaised
                        )
                    )
                }

                HorizontalDivider(color = SpatialBorderSubtle.copy(alpha = 0.45f))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SpatialPillChip(
                        label = "Guardar",
                        icon = Icons.Rounded.Add,
                        selected = false,
                        accentColor = SpatialIce,
                        onClick = {
                            newPresetName = ""
                            showSavePresetDialog = true
                        }
                    )
                    customPresets.forEach { preset ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            SpatialPillChip(
                                label = preset.name,
                                icon = Icons.Rounded.BookmarkBorder,
                                selected = false,
                                accentColor = SpatialFrostWhite,
                                onClick = { onApplyCustomPreset(preset) }
                            )
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Eliminar preset ${preset.name}",
                                tint = SpatialTextMuted,
                                modifier = Modifier
                                    .size(18.dp)
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onDeleteCustomPreset(preset.id) }
                            )
                        }
                    }
                }
            }
        }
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
            onValueChange = onSpeedChange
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
            onValueChange = onPitchChange,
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
                        onClick = onVinylLinkedToggle
                    )
                    SpatialPillChip(
                        label = "Voz Natural",
                        icon = Icons.Rounded.RecordVoiceOver,
                        selected = isFormantPreserved,
                        accentColor = SpatialFrostWhite,
                        onClick = onFormantToggle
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
                        onClick = { onTransientModeChange(0) }
                    )
                    SpatialPillChip(
                        label = "Balance",
                        icon = Icons.Rounded.Balance,
                        selected = transientMode == 1,
                        accentColor = SpatialIce,
                        modifier = Modifier.weight(1f),
                        onClick = { onTransientModeChange(1) }
                    )
                    SpatialPillChip(
                        label = "Suave",
                        icon = Icons.Rounded.Waves,
                        selected = transientMode == 2,
                        accentColor = SpatialIce,
                        modifier = Modifier.weight(1f),
                        onClick = { onTransientModeChange(2) }
                    )
                }
            }
        }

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
                            onClick = { onSpatialModeChange(0) }
                        )
                        SpatialPillChip(
                            label = "Estudio",
                            selected = spatialMode == 1,
                            accentColor = SpatialIce,
                            modifier = Modifier.weight(1f),
                            onClick = { onSpatialModeChange(1) }
                        )
                        SpatialPillChip(
                            label = "Sala 3D",
                            selected = spatialMode == 2,
                            accentColor = SpatialIce,
                            modifier = Modifier.weight(1f),
                            onClick = { onSpatialModeChange(2) }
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
                            onClick = { onSpatialModeChange(3) }
                        )
                        SpatialPillChip(
                            label = "8D Orbital",
                            selected = spatialMode == 4,
                            accentColor = SpatialIce,
                            modifier = Modifier.weight(1f),
                            onClick = { onSpatialModeChange(4) }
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
                            onValueChange = onSpatialIntensityChange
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
            onValueChange = onReverbChange,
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
                            onClick = { onApplyReverbPreset(0.32f, 220f, 5200f, 8f) }
                        )
                        SpatialPillChip(
                            label = "Estudio",
                            selected = reverbRoomSize in 0.48f..0.60f && reverbHighCutHz >= 5800f,
                            accentColor = SpatialAmber,
                            modifier = Modifier.weight(1f),
                            onClick = { onApplyReverbPreset(0.54f, 160f, 6800f, 18f) }
                        )
                        SpatialPillChip(
                            label = "Slowed",
                            selected = reverbRoomSize in 0.68f..0.82f && reverbHighCutHz <= 5000f,
                            accentColor = SpatialAmber,
                            modifier = Modifier.weight(1f),
                            onClick = { onApplyReverbPreset(0.74f, 200f, 4200f, 28f) }
                        )
                        SpatialPillChip(
                            label = "Hall",
                            selected = reverbRoomSize >= 0.84f,
                            accentColor = SpatialAmber,
                            modifier = Modifier.weight(1f),
                            onClick = { onApplyReverbPreset(0.88f, 180f, 6000f, 38f) }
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
                                onValueChange = onReverbRoomSizeChange
                            )
                            CompactDspSliderRow(
                                label = "Low Cut (limpia graves)",
                                valueText = "${reverbLowCutHz.roundToInt()} Hz",
                                value = reverbLowCutHz,
                                range = 20f..500f,
                                accentColor = SpatialAmber,
                                onValueChange = onReverbLowCutChange
                            )
                            CompactDspSliderRow(
                                label = "High Cut (calidez)",
                                valueText = "${"%.1f".format(reverbHighCutHz / 1000f)} kHz",
                                value = reverbHighCutHz,
                                range = 1500f..16000f,
                                accentColor = SpatialAmber,
                                onValueChange = onReverbHighCutChange
                            )
                            CompactDspSliderRow(
                                label = "Pre-Delay (claridad vocal)",
                                valueText = "${reverbPreDelayMs.roundToInt()} ms",
                                value = reverbPreDelayMs,
                                range = 0f..80f,
                                accentColor = SpatialAmber,
                                onValueChange = onReverbPreDelayChange
                            )
                        }
                    }
                }
            }
        )

        // 6. Ganancia Pre-Amp + Normalización automática de volumen
        val preAmpSign = if (preAmpGainDb > 0) "+" else ""
        val isHighGain = preAmpGainDb > 6.0f
        DspSliderCard(
            title = "Ganancia Pre-Amp",
            icon = Icons.Rounded.GraphicEq,
            value = preAmpGainDb,
            displayValue = "$preAmpSign${"%.1f".format(preAmpGainDb)} dB",
            range = -10.0f..10.0f,
            defaultValue = 0.0f,
            step = 0.5f,
            accentColor = if (isHighGain) SpatialDanger else SpatialFrostWhite,
            onValueChange = onPreAmpChange,
            warningText = if (isHighGain) {
                "Limitador suave de estudio activo: protección anti-clipeo"
            } else null,
            contentBelow = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = if (normalizationEnabled) SpatialIce else SpatialTextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                        Column {
                            Text(
                                text = "Normalización entre fuentes",
                                style = MaterialTheme.typography.labelLarge,
                                color = SpatialTextPrimary
                            )
                            Text(
                                text = if (normalizationEnabled) {
                                    val nSign = if (liveNormDb > 0.05f) "+" else ""
                                    "Empareja Local / YT / SC • Ajuste ${nSign}${"%.1f".format(liveNormDb)} dB"
                                } else {
                                    "Volumen original sin compensación"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (normalizationEnabled) SpatialIce.copy(alpha = 0.9f) else SpatialTextMuted
                            )
                        }
                    }
                    Switch(
                        checked = normalizationEnabled,
                        onCheckedChange = { onToggleNormalization() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = SpatialObsidian,
                            checkedTrackColor = SpatialIce,
                            uncheckedThumbColor = SpatialTextSecondary,
                            uncheckedTrackColor = SpatialGlassSurfaceRaised
                        )
                    )
                }
            }
        )

        // 6B. Crossfade configurable (transición suave equal-power)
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
                            imageVector = Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            tint = if (crossfadeSeconds > 0) SpatialIce else SpatialTextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Crossfade",
                            style = MaterialTheme.typography.titleMedium,
                            color = SpatialTextPrimary
                        )
                    }
                    Text(
                        text = if (crossfadeSeconds > 0) "${crossfadeSeconds} s" else "OFF",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (crossfadeSeconds > 0) SpatialIce else SpatialTextMuted
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(0 to "Off", 2 to "2 s", 4 to "4 s", 6 to "6 s", 8 to "8 s").forEach { (sec, label) ->
                        SpatialPillChip(
                            label = label,
                            selected = crossfadeSeconds == sec,
                            accentColor = SpatialIce,
                            modifier = Modifier.weight(1f),
                            onClick = { onCrossfadeSecondsChange(sec) }
                        )
                    }
                }
            }
        }

        // 7. Looper A-B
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

    if (showSavePresetDialog) {
        SpatialDialog(
            onDismissRequest = { showSavePresetDialog = false },
            title = "Guardar preset DSP",
            subtitle = "Guarda velocidad, tono, 3D, reverb, Pre-Amp y normalización",
            icon = Icons.Rounded.BookmarkBorder,
            content = {
                OutlinedTextField(
                    value = newPresetName,
                    onValueChange = { if (it.length <= 28) newPresetName = it },
                    singleLine = true,
                    placeholder = { Text("Ej: Audífonos Gym, Noche 3D") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            actions = {
                TextButton(onClick = { showSavePresetDialog = false }) {
                    Text("Cancelar", color = SpatialTextSecondary)
                }
                TextButton(
                    enabled = newPresetName.isNotBlank(),
                    onClick = {
                        onSaveCustomPreset(newPresetName)
                        showSavePresetDialog = false
                    }
                ) {
                    Text("Guardar", color = SpatialIce)
                }
            }
        )
    }
}

@Composable
private fun CompactDspSliderRow(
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

package com.example.musiczui.ui.player.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.BluetoothAudio
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.example.musiczui.model.AudioOutputRoute
import com.example.musiczui.ui.components.SpatialDialog
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialDanger
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialObsidian
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.viewmodel.controllers.DspAndEqController
import kotlinx.coroutines.delay

@Composable
internal fun DspRouteAndPresetsCard(dsp: DspAndEqController) {
    var showSavePresetDialog by remember { mutableStateOf(false) }
    var newPresetName by remember { mutableStateOf("") }

    val currentOutputRoute = dsp.currentOutputRoute
    val autoRouteProfilesEnabled = dsp.autoRouteProfilesEnabled
    val customPresets = dsp.customDspPresets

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
                    onCheckedChange = { dsp.toggleAutoRouteProfiles() },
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
                            onClick = { dsp.applyCustomDspPreset(preset) }
                        )
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Eliminar preset ${preset.name}",
                            tint = SpatialTextMuted,
                            modifier = Modifier
                                .size(18.dp)
                                .clip(RoundedCornerShape(50))
                                .clickable { dsp.deleteCustomDspPreset(preset.id) }
                        )
                    }
                }
            }
        }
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
                        dsp.saveCustomDspPreset(newPresetName)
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
internal fun DspPreAmpAndCrossfadeSection(
    dsp: DspAndEqController,
    liveNormDbProvider: () -> Float
) {
    val preAmpGainDb = dsp.preAmpGainDb
    val normalizationEnabled = dsp.normalizationEnabled
    val crossfadeSeconds = dsp.crossfadeSeconds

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
        onValueChange = dsp::updatePreAmpGain,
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
                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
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
                        LiveNormalizationCaption(
                            normalizationEnabled = normalizationEnabled,
                            liveNormDbProvider = liveNormDbProvider
                        )
                    }
                }
                Switch(
                    checked = normalizationEnabled,
                    onCheckedChange = { dsp.toggleNormalization() },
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
                        onClick = { dsp.updateCrossfadeSeconds(sec) }
                    )
                }
            }
        }
    }
}

@Composable
private fun LiveNormalizationCaption(
    normalizationEnabled: Boolean,
    liveNormDbProvider: () -> Float
) {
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

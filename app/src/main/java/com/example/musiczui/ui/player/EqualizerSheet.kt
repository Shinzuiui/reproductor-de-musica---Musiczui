package com.example.musiczui.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Speaker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.MonospaceNumbers
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialObsidian
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerSheet(
    onDismiss: () -> Unit,
    isEnabled: Boolean,
    frequencies: List<Int>,
    levels: List<Int>,
    minLevel: Int,
    maxLevel: Int,
    bassBoostStrength: Float,
    presets: List<String>,
    onToggleEnabled: (Boolean) -> Unit,
    onBandChange: (Int, Int) -> Unit,
    onBassBoostChange: (Float) -> Unit,
    onSelectPreset: (Int) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val style = LocalSpatialStyle.current

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = style.menuSurfaceColor,
        scrimColor = Color.Black.copy(alpha = 0.65f),
        shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 4.dp)
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f))
            )
        }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Equalizer,
                        contentDescription = null,
                        tint = if (isEnabled) SpatialIce else SpatialFrostWhite,
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "Ecualizador nativo",
                        style = MaterialTheme.typography.titleLarge,
                        color = SpatialTextPrimary
                    )
                }
                Switch(
                    checked = isEnabled,
                    onCheckedChange = onToggleEnabled,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = SpatialObsidian,
                        checkedTrackColor = SpatialIce,
                        uncheckedThumbColor = SpatialTextSecondary,
                        uncheckedTrackColor = SpatialGlassSurfaceRaised
                    )
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            if (presets.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presets.forEachIndexed { index, presetName ->
                        SpatialPillChip(
                            label = presetName,
                            selected = false,
                            enabled = isEnabled,
                            onClick = { onSelectPreset(index) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(14.dp))
            }

            // Realce de Graves (Bass Boost)
            SpatialGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                containerColor = SpatialGlassSurfaceRaised
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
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
                                imageVector = Icons.Rounded.Speaker,
                                contentDescription = null,
                                tint = if (isEnabled) SpatialIce else SpatialTextMuted,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Bass Boost",
                                style = MaterialTheme.typography.titleMedium,
                                color = SpatialTextPrimary
                            )
                        }
                        Text(
                            text = "${(bassBoostStrength * 100).toInt()}%",
                            style = MonospaceNumbers,
                            color = if (isEnabled) SpatialIce else SpatialTextMuted
                        )
                    }

                    Slider(
                        value = bassBoostStrength,
                        onValueChange = onBassBoostChange,
                        valueRange = 0f..1f,
                        enabled = isEnabled,
                        colors = SliderDefaults.colors(
                            thumbColor = SpatialIce,
                            activeTrackColor = SpatialIce,
                            inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                            disabledThumbColor = SpatialTextMuted.copy(alpha = 0.4f),
                            disabledActiveTrackColor = Color.White.copy(alpha = 0.12f)
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (frequencies.isEmpty()) {
                Text(
                    text = "No se detectaron bandas de ecualización en este dispositivo.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SpatialTextSecondary,
                    modifier = Modifier.padding(vertical = 8.dp)
                )
            } else {
                SpatialGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    containerColor = SpatialGlassSurfaceRaised
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        val safeMin = minLevel.toFloat()
                        val safeMax = maxLevel.toFloat().coerceAtLeast(safeMin + 1f)
                        frequencies.forEachIndexed { index, freqHz ->
                            val currentLevel = levels.getOrElse(index) { 0 }
                            val label = if (freqHz >= 1000) {
                                if (freqHz % 1000 == 0) "${freqHz / 1000} kHz" else "%.1f kHz".format(freqHz / 1000.0)
                            } else {
                                "$freqHz Hz"
                            }
                            val dbVal = "%.1f dB".format(currentLevel / 100.0)

                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        color = SpatialTextPrimary
                                    )
                                    Text(
                                        text = if (currentLevel > 0) "+$dbVal" else dbVal,
                                        style = MonospaceNumbers,
                                        color = if (isEnabled) SpatialIce else SpatialTextMuted
                                    )
                                }

                                Slider(
                                    value = currentLevel.toFloat().coerceIn(safeMin, safeMax),
                                    onValueChange = { onBandChange(index, it.toInt()) },
                                    valueRange = safeMin..safeMax,
                                    enabled = isEnabled,
                                    colors = SliderDefaults.colors(
                                        thumbColor = SpatialFrostWhite,
                                        activeTrackColor = SpatialFrostWhite,
                                        inactiveTrackColor = Color.White.copy(alpha = 0.16f),
                                        disabledThumbColor = SpatialTextMuted.copy(alpha = 0.4f),
                                        disabledActiveTrackColor = Color.White.copy(alpha = 0.12f)
                                    )
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(22.dp))
        }
    }
}

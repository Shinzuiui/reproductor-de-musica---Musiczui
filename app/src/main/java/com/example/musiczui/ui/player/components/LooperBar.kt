package com.example.musiczui.ui.player.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.theme.SpatialDanger
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.util.formatTimeMs

@Composable
fun LooperBar(
    loopA: Long?,
    loopB: Long?,
    isLoopActive: Boolean,
    onSetLoopA: () -> Unit,
    onSetLoopB: () -> Unit,
    onToggleLoop: () -> Unit,
    onClearLoop: () -> Unit,
    modifier: Modifier = Modifier
) {
    SpatialGlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        containerColor = SpatialGlassSurfaceRaised
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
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
                        imageVector = Icons.Rounded.Repeat,
                        contentDescription = null,
                        tint = if (isLoopActive) SpatialIce else SpatialFrostWhite,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Bucle A-B",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = SpatialTextPrimary
                    )
                }

                if (loopA != null || loopB != null) {
                    TextButton(onClick = onClearLoop) {
                        Text(
                            text = "Limpiar",
                            color = SpatialDanger,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpatialPillChip(
                    label = if (loopA != null) "A: ${formatTimeMs(loopA)}" else "Fijar A",
                    selected = loopA != null,
                    accentColor = SpatialIce,
                    modifier = Modifier.weight(1f),
                    onClick = onSetLoopA
                )

                SpatialPillChip(
                    label = if (loopB != null) "B: ${formatTimeMs(loopB)}" else "Fijar B",
                    selected = loopB != null,
                    accentColor = SpatialIce,
                    modifier = Modifier.weight(1f),
                    onClick = onSetLoopB
                )

                val canLoop = loopA != null && loopB != null && loopB > loopA
                SpatialPillChip(
                    label = if (isLoopActive) "Activo" else "Bucle",
                    selected = isLoopActive,
                    enabled = canLoop,
                    accentColor = SpatialFrostWhite,
                    onClick = onToggleLoop
                )
            }
        }
    }
}

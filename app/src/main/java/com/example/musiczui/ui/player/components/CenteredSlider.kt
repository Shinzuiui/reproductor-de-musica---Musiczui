package com.example.musiczui.ui.player.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.theme.MonospaceNumbers
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialDanger
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import kotlin.math.abs

@Composable
fun DspSliderCard(
    title: String,
    icon: ImageVector,
    value: Float,
    displayValue: String,
    range: ClosedFloatingPointRange<Float>,
    defaultValue: Float,
    step: Float? = null,
    accentColor: Color = SpatialFrostWhite,
    onValueChange: (Float) -> Unit,
    warningText: String? = null,
    contentBelow: (@Composable () -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    var lastHapticValue by remember { mutableFloatStateOf(value) }
    LaunchedEffect(value) {
        lastHapticValue = value
    }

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
                        imageVector = icon,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = SpatialTextPrimary
                    )
                }

                // Badge táctil: al tocarlo vuelve al valor por defecto
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.16f))
                        .border(1.dp, accentColor.copy(alpha = 0.35f), CircleShape)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onValueChange(defaultValue)
                        }
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = displayValue,
                        style = MonospaceNumbers,
                        color = accentColor
                    )
                    if (abs(value - defaultValue) > 0.01f) {
                        Icon(
                            imageVector = Icons.Rounded.Replay,
                            contentDescription = "Restablecer",
                            tint = accentColor.copy(alpha = 0.85f),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                if (step != null) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, SpatialBorderSubtle, CircleShape)
                            .clickable {
                                val nextVal = (value - step).coerceAtLeast(range.start)
                                onValueChange(nextVal)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Remove,
                            contentDescription = "Disminuir",
                            tint = SpatialTextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Slider(
                    value = value.coerceIn(range.start, range.endInclusive),
                    onValueChange = { newVal ->
                        if ((lastHapticValue < defaultValue && newVal >= defaultValue) ||
                            (lastHapticValue > defaultValue && newVal <= defaultValue)
                        ) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        lastHapticValue = newVal
                        onValueChange(newVal)
                    },
                    valueRange = range,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = accentColor,
                        activeTrackColor = accentColor,
                        inactiveTrackColor = Color.White.copy(alpha = 0.16f)
                    )
                )

                if (step != null) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .border(1.dp, SpatialBorderSubtle, CircleShape)
                            .clickable {
                                val nextVal = (value + step).coerceAtMost(range.endInclusive)
                                onValueChange(nextVal)
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Add,
                            contentDescription = "Aumentar",
                            tint = SpatialTextSecondary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            if (warningText != null) {
                Text(
                    text = warningText,
                    style = MaterialTheme.typography.labelMedium,
                    color = SpatialDanger,
                    modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                )
            }

            contentBelow?.invoke()
        }
    }
}

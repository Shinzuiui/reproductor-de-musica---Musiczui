package com.example.musiczui.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import com.example.musiczui.ui.components.SpatialActionButton
import com.example.musiczui.ui.components.SpatialDialog
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.theme.MonospaceNumbers
import com.example.musiczui.ui.theme.SpatialDanger
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurface
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary

@Composable
fun CacheSettingsDialog(
    cacheMaxMb: Int,
    cacheUsedMb: Float,
    offlineUsedMb: Float = 0f,
    onSetCacheMaxMb: (Int) -> Unit,
    onClearCache: () -> Unit,
    onClearOfflineDownloads: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var confirmClearOffline by remember { mutableStateOf(false) }
    val context = LocalContext.current

    fun checkBatteryUnrestricted(): Boolean = try {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        pm?.isIgnoringBatteryOptimizations(context.packageName) ?: true
    } catch (_: Exception) {
        true
    }

    var isBatteryUnrestricted by remember { mutableStateOf(checkBatteryUnrestricted()) }
    val lifecycleOwner = context as? LifecycleOwner
    DisposableEffect(lifecycleOwner) {
        if (lifecycleOwner == null) return@DisposableEffect onDispose {}
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                isBatteryUnrestricted = checkBatteryUnrestricted()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }
    val options = listOf(250, 500, 1000, 2000, 4000)

    SpatialDialog(
        onDismissRequest = onDismiss,
        title = "Caché de YouTube",
        subtitle = "Almacenamiento persistente sin conexión",
        icon = Icons.Rounded.Storage,
        content = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Guarda pistas de YouTube y SoundCloud en tu dispositivo para reproducirlas sin cortes incluso tras días sin conexión.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SpatialTextSecondary
                )

                Spacer(modifier = Modifier.height(14.dp))

                val progress = if (cacheMaxMb > 0) (cacheUsedMb / cacheMaxMb.toFloat()).coerceIn(0f, 1f) else 0f
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                    color = SpatialFrostWhite,
                    trackColor = Color.White.copy(alpha = 0.14f),
                    gapSize = 0.dp,
                    drawStopIndicator = {}
                )

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "%.1f MB usados".format(cacheUsedMb),
                        style = MonospaceNumbers,
                        color = SpatialTextSecondary
                    )
                    Text(
                        text = "Límite: ${if (cacheMaxMb >= 1000) "${cacheMaxMb / 1000} GB" else "$cacheMaxMb MB"}",
                        style = MonospaceNumbers,
                        fontWeight = FontWeight.Bold,
                        color = SpatialIce
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Tamaño máximo permitido",
                    style = MaterialTheme.typography.labelMedium,
                    color = SpatialTextMuted
                )

                Spacer(modifier = Modifier.height(8.dp))

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    options.forEach { mb ->
                        val label = when (mb) {
                            250 -> "250 MB (Ligero)"
                            500 -> "500 MB (Recomendado)"
                            1000 -> "1 GB (Amplio)"
                            2000 -> "2 GB (Colección grande)"
                            4000 -> "4 GB (Máximo)"
                            else -> "$mb MB"
                        }
                        val isSelected = cacheMaxMb == mb

                        SpatialGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            containerColor = if (isSelected) SpatialGlassSurfaceRaised else SpatialGlassSurface.copy(alpha = 0.05f),
                            selected = isSelected,
                            accentColor = SpatialIce,
                            onClick = { onSetCacheMaxMb(mb) }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    color = if (isSelected) SpatialFrostWhite else SpatialTextSecondary
                                )
                                RadioButton(
                                    selected = isSelected,
                                    onClick = { onSetCacheMaxMb(mb) },
                                    colors = RadioButtonDefaults.colors(
                                        selectedColor = SpatialIce,
                                        unselectedColor = SpatialTextMuted
                                    )
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                SpatialPillChip(
                    label = "Vaciar caché temporal",
                    icon = Icons.Rounded.DeleteOutline,
                    selected = false,
                    accentColor = SpatialDanger,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onClearCache
                )

                Spacer(modifier = Modifier.height(14.dp))

                SpatialGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    containerColor = SpatialGlassSurfaceRaised
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            androidx.compose.material3.Icon(
                                imageVector = Icons.Rounded.DownloadDone,
                                contentDescription = null,
                                tint = SpatialIce,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "Descargas internas de playlists",
                                style = MaterialTheme.typography.titleSmall,
                                color = SpatialTextPrimary
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "%.1f MB protegidos".format(offlineUsedMb),
                            style = MonospaceNumbers,
                            color = SpatialIce,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "No se borran al llenarse el caché ni dejan archivos visibles en tus carpetas de música.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SpatialTextSecondary
                        )
                        if (offlineUsedMb > 0.05f) {
                            Spacer(modifier = Modifier.height(10.dp))
                            SpatialPillChip(
                                label = "Eliminar todas las descargas",
                                icon = Icons.Rounded.DeleteOutline,
                                selected = false,
                                accentColor = SpatialDanger,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { confirmClearOffline = true }
                            )
                        }
                    }
                }

                if (!isBatteryUnrestricted) {
                    Spacer(modifier = Modifier.height(8.dp))
                    SpatialPillChip(
                        label = "Batería sin restricciones (2º plano)",
                        icon = Icons.Rounded.BatteryChargingFull,
                        selected = true,
                        accentColor = SpatialIce,
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            try {
                                val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                context.startActivity(intent)
                            } catch (_: Exception) {
                                try {
                                    val fallback = Intent(
                                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null)
                                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                    context.startActivity(fallback)
                                } catch (_: Exception) {}
                            }
                        }
                    )
                }
            }
        },
        actions = {
            SpatialActionButton(
                text = "Listo",
                primary = true,
                onClick = onDismiss
            )
        }
    )

    if (confirmClearOffline) {
        SpatialDialog(
            onDismissRequest = { confirmClearOffline = false },
            title = "¿Eliminar descargas?",
            subtitle = "Se borrarán las pistas descargadas de tus playlists (${"%.1f".format(offlineUsedMb)} MB).",
            icon = Icons.Rounded.DeleteOutline,
            content = {
                Text(
                    text = "Tus playlists y su lista de canciones seguirán intactas; solo tendrás que volver a descargarlas si quieres escucharlas sin internet.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SpatialTextSecondary
                )
            },
            actions = {
                TextButton(onClick = { confirmClearOffline = false }) {
                    Text("Cancelar", color = SpatialTextSecondary)
                }
                SpatialActionButton(
                    text = "Eliminar",
                    primary = true,
                    onClick = {
                        confirmClearOffline = false
                        onClearOfflineDownloads()
                    }
                )
            }
        )
    }
}

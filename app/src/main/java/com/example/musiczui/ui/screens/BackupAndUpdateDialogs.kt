package com.example.musiczui.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.musiczui.data.GitHubReleaseInfo
import com.example.musiczui.ui.components.SpatialActionButton
import com.example.musiczui.ui.components.SpatialDialog
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary

@Composable
fun BackupDialog(
    onDismiss: () -> Unit,
    onExportClick: () -> Unit,
    onImportClick: () -> Unit
) {
    SpatialDialog(
        onDismissRequest = onDismiss,
        title = "Backup JSON",
        subtitle = "Respalda playlists, favoritos, presets DSP, perfiles por salida, tema e historial",
        icon = Icons.Rounded.Backup,
        content = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SpatialGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    containerColor = SpatialGlassSurfaceRaised
                ) {
                    Text(
                        text = "Al importar, tus playlists y favoritos se fusionan sin borrar lo que ya tienes. Los ajustes de audio/DSP y presets se restauran desde el archivo.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SpatialTextSecondary,
                        modifier = Modifier.padding(12.dp)
                    )
                }
                SpatialActionButton(
                    text = "Exportar backup (.json)",
                    icon = Icons.Rounded.Download,
                    primary = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onExportClick
                )
                SpatialActionButton(
                    text = "Importar backup (.json)",
                    icon = Icons.Rounded.UploadFile,
                    primary = false,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onImportClick
                )
            }
        },
        actions = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar", color = SpatialTextSecondary)
            }
        }
    )
}

@Composable
fun UpdateCheckerDialog(
    currentVersion: String,
    isChecking: Boolean,
    errorMessage: String?,
    releaseInfo: GitHubReleaseInfo?,
    isDownloading: Boolean,
    downloadProgress: Float,
    onDismiss: () -> Unit,
    onCheckAgain: () -> Unit,
    onDownloadAndInstall: (GitHubReleaseInfo) -> Unit,
    onOpenReleasePage: (String) -> Unit
) {
    val style = LocalSpatialStyle.current

    SpatialDialog(
        onDismissRequest = onDismiss,
        title = "Actualizaciones",
        subtitle = "Versión instalada: $currentVersion • GitHub Releases",
        icon = Icons.Rounded.SystemUpdate,
        content = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                when {
                    isChecking -> {
                        Text(
                            text = "Comprobando última versión en GitHub...",
                            style = MaterialTheme.typography.bodySmall,
                            color = SpatialTextSecondary
                        )
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape),
                            color = style.accentColor,
                            trackColor = Color.White.copy(alpha = 0.14f)
                        )
                    }
                    errorMessage != null -> {
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = SpatialTextSecondary
                        )
                        SpatialActionButton(
                            text = "Reintentar",
                            icon = Icons.Rounded.Refresh,
                            primary = false,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = onCheckAgain
                        )
                    }
                    releaseInfo != null -> {
                        SpatialGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            containerColor = SpatialGlassSurfaceRaised
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (releaseInfo.isNewer) {
                                        "Nueva versión disponible: ${releaseInfo.tagName}"
                                    } else {
                                        "Ya tienes la última versión (${releaseInfo.tagName})"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (releaseInfo.isNewer) SpatialIce else SpatialTextPrimary
                                )
                                if (releaseInfo.releaseNotes.isNotBlank()) {
                                    Text(
                                        text = releaseInfo.releaseNotes,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SpatialTextSecondary,
                                        modifier = Modifier
                                            .heightIn(max = 160.dp)
                                            .verticalScroll(rememberScrollState())
                                    )
                                }
                            }
                        }

                        if (isDownloading) {
                            Text(
                                text = "Descargando APK... ${(downloadProgress * 100f).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = SpatialIce
                            )
                            LinearProgressIndicator(
                                progress = { downloadProgress.coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape),
                                color = SpatialIce,
                                trackColor = Color.White.copy(alpha = 0.14f)
                            )
                        } else if (releaseInfo.isNewer && !releaseInfo.apkDownloadUrl.isNullOrBlank()) {
                            SpatialActionButton(
                                text = "Descargar e instalar APK",
                                icon = Icons.Rounded.Download,
                                primary = true,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = { onDownloadAndInstall(releaseInfo) }
                            )
                        }

                        SpatialActionButton(
                            text = "Ver en GitHub",
                            icon = Icons.Rounded.OpenInBrowser,
                            primary = false,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { onOpenReleasePage(releaseInfo.htmlUrl) }
                        )
                    }
                }
            }
        },
        actions = {
            TextButton(onClick = onDismiss) {
                Text("Cerrar", color = SpatialTextSecondary)
            }
        }
    )
}

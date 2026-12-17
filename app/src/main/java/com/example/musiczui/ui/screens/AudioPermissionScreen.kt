package com.example.musiczui.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.musiczui.ui.components.SpatialActionButton
import com.example.musiczui.ui.components.SpatialAmbientBackdrop
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary

@Composable
fun AudioPermissionScreen(onPermissionGranted: () -> Unit) {
    var hasPermission by remember { mutableStateOf(false) }

    val audioPermissionKey = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    val permissionsToRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(
            Manifest.permission.READ_MEDIA_AUDIO,
            Manifest.permission.POST_NOTIFICATIONS
        )
    } else {
        arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val audioGranted = results[audioPermissionKey] == true
        hasPermission = audioGranted
        if (audioGranted) onPermissionGranted()
    }

    SpatialAmbientBackdrop(
        dominantColor = Color(0xFF282F48)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            SpatialGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(30.dp),
                containerColor = SpatialGlassSurfaceRaised
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 26.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    SpatialGlassSurface(
                        modifier = Modifier.size(72.dp),
                        shape = CircleShape,
                        containerColor = SpatialGlassSurfaceRaised
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.LibraryMusic,
                                contentDescription = null,
                                tint = SpatialFrostWhite,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Text(
                        text = if (hasPermission) "Listo para reproducir" else "Bienvenido a Musiczui",
                        style = MaterialTheme.typography.headlineSmall,
                        color = SpatialTextPrimary,
                        textAlign = TextAlign.Center
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Text(
                        text = if (hasPermission) {
                            "Acceso concedido. Cargando tu biblioteca..."
                        } else {
                            "Necesitamos acceso a tu música local y notificaciones para reproducir audio en segundo plano."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = SpatialTextSecondary,
                        textAlign = TextAlign.Center
                    )

                    if (!hasPermission) {
                        Spacer(modifier = Modifier.height(22.dp))
                        SpatialActionButton(
                            text = "Conceder permisos",
                            icon = Icons.Rounded.LibraryMusic,
                            primary = true,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = { permissionLauncher.launch(permissionsToRequest) }
                        )
                    }
                }
            }
        }
    }
}

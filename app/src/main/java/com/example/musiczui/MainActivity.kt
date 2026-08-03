package com.example.musiczui

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.musiczui.ui.theme.MusiczuiTheme
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.DisposableEffect
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.PlaybackParameters


class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MusiczuiTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Column(modifier = Modifier.padding(innerPadding)) {

                        // 1. Estados
                        var isPermissionGranted by remember { mutableStateOf(false) }
                        var songList by remember { mutableStateOf(emptyList<Song>()) }
                        // Nuevo estado para saber qué canción está sonando (si es null, estamos en la lista)
                        var selectedSong by remember { mutableStateOf<Song?>(null) }

                        val context = LocalContext.current

                        // 2. Control de flujo (La "Navegación")
                        if (!isPermissionGranted) {
                            AudioPermissionScreen(
                                onPermissionGranted = {
                                    isPermissionGranted = true
                                    songList = getLocalSongs(context)
                                }
                            )
                        } else if (selectedSong == null) {
                            // Si no hay canción seleccionada, mostramos la lista
                            SongListScreen(
                                songs = songList,
                                onSongSelected = { cancionElegida ->
                                    selectedSong = cancionElegida // Esto dispara el cambio de pantalla
                                }
                            )
                        } else {
                            // Si hay una canción seleccionada, mostramos el reproductor
                            // Usamos !! porque sabemos que no es null en este punto del if
                            PlayerScreen(
                                song = selectedSong!!,
                                onBack = {
                                    selectedSong = null // Al volver a null, regresamos a la lista
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AudioPermissionScreen(onPermissionGranted: () -> Unit) {
    // 1. Variable de estado que guarda si tenemos el permiso o no.
    var hasPermission by remember { mutableStateOf(false) }

    // 2. Evaluamos la versión de Android del dispositivo en tiempo real
    val permissionToRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }

    // 3. Preparamos el Launcher con su contrato y su callback
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted: Boolean ->
        hasPermission = isGranted
        if (isGranted) {
            // Si el usuario acepta, ejecutamos la función que pasamos por parámetro
            onPermissionGranted()
        }
    }

    // 4. La Interfaz de Usuario (UI)
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        if (hasPermission) {
            Text(text = "¡Permiso concedido! Listo para el siguiente paso.")
        } else {
            Text(text = "La app necesita acceso a tu música.")
            Button(onClick = {
                // Al hacer clic, lanzamos el pop-up del sistema
                permissionLauncher.launch(permissionToRequest)
            }) {
                Text(text = "Conceder Permiso")
            }
        }
    }
}

@Composable
fun SongListScreen(songs: List<Song>, onSongSelected: (Song) -> Unit) {
    LazyColumn(
        modifier = Modifier.fillMaxSize()
    ) {
        items(songs) { song ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp)
                    .clickable { onSongSelected(song) }, // ¡Hacemos la tarjeta interactiva!
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(text = song.title, style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                    Text(text = song.artist, style = androidx.compose.material3.MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }
}

@Composable
fun PlayerScreen(song: Song, onBack: () -> Unit) {
    val context = LocalContext.current

    // 1. Estados para los parámetros de audio (1f = 100% o velocidad normal)
    var speed by remember { mutableFloatStateOf(1f) }
    var pitch by remember { mutableFloatStateOf(1f) }

    // 2. Instanciamos ExoPlayer
    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            val mediaItem = MediaItem.fromUri(song.uri)
            setMediaItem(mediaItem)
            prepare()
            playWhenReady = true
        }
    }

    // 3. Liberamos la memoria al salir de la pantalla
    DisposableEffect(Unit) {
        onDispose {
            exoPlayer.release()
        }
    }

    // 4. Interfaz gráfica con Sliders
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(text = "Reproduciendo ahora:", style = androidx.compose.material3.MaterialTheme.typography.labelLarge)
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = song.title, style = androidx.compose.material3.MaterialTheme.typography.headlineMedium)
        Text(text = song.artist, style = androidx.compose.material3.MaterialTheme.typography.bodyLarge)

        Spacer(modifier = Modifier.height(32.dp))

        // --- SECCIÓN DE VELOCIDAD (TEMPO) ---
        // Formateamos el número para que muestre 2 decimales
        Text(text = "Velocidad: ${"%.2f".format(speed)}x")
        Slider(
            value = speed,
            onValueChange = { nuevoValor ->
                speed = nuevoValor
                // Aplicamos el cambio al ExoPlayer en tiempo real
                exoPlayer.playbackParameters = PlaybackParameters(speed, pitch)
            },
            valueRange = 0.5f..2.0f // Rango: de la mitad de lento al doble de rápido
        )

        Spacer(modifier = Modifier.height(16.dp))

        // --- SECCIÓN DE PITCH ---
        Text(text = "Pitch: ${"%.2f".format(pitch)}")
        Slider(
            value = pitch,
            onValueChange = { nuevoValor ->
                pitch = nuevoValor
                // Aplicamos el cambio al ExoPlayer
                exoPlayer.playbackParameters = PlaybackParameters(speed, pitch)
            },
            valueRange = 0.5f..2.0f // Mismo rango para el tono
        )

        Spacer(modifier = Modifier.height(32.dp))

        // Controles de la Fase 1
        Button(onClick = {
            if (exoPlayer.isPlaying) {
                exoPlayer.pause()
            } else {
                exoPlayer.play()
            }
        }) {
            Text("Play / Pause")
        }

        Spacer(modifier = Modifier.height(16.dp))

        Button(onClick = onBack) {
            Text("Volver a la lista")
        }
    }
}
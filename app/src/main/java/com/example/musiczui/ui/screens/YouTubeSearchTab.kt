package com.example.musiczui.ui.screens

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.musiczui.PlaybackService
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeSearchResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

private fun getFriendlyErrorMessage(context: Context, t: Throwable?): String {
    return YouTubeHelper.getFriendlyErrorMessage(t, context)
}

@Composable
fun YouTubeSearchTab(
    onPlayYouTubeWithQueue: (Song, List<YouTubeSearchResult>) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    recentSongs: List<YouTubeSearchResult> = emptyList(),
    cacheMaxMb: Int = 500,
    cacheUsedMb: Float = 0f,
    onSetCacheMaxMb: (Int) -> Unit = {},
    onClearCache: () -> Unit = {},
    onClearRecentSongs: () -> Unit = {},
    favoriteSongs: List<Song> = emptyList(),
    playlists: List<Playlist> = emptyList(),
    onAddSongToPlaylist: (String, Song) -> Unit = { _, _ -> },
    onCreatePlaylistAndAdd: (String, Song) -> Unit = { _, _ -> }
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    var showCacheDialog by remember { mutableStateOf(false) }
    var songToAddToPlaylist by remember { mutableStateOf<Song?>(null) }

    var ytQuery by remember { mutableStateOf("") }
    var isSearching by remember { mutableStateOf(false) }
    var isExtractingStream by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }

    var searchResults by remember { mutableStateOf(emptyList<YouTubeSearchResult>()) }
    var foundArtist by remember { mutableStateOf<YouTubeArtistResult?>(null) }
    val searchListState = rememberLazyListState()

    androidx.compose.runtime.LaunchedEffect(searchResults, foundArtist) {
        if (searchResults.isNotEmpty() || foundArtist != null) {
            searchListState.scrollToItem(0)
        }
    }

    // Estados de navegación del Artista
    var viewingArtist by remember { mutableStateOf<YouTubeArtistResult?>(null) }
    var artistTracks by remember { mutableStateOf(emptyList<YouTubeSearchResult>()) }
    var artistAlbums by remember { mutableStateOf(emptyList<YouTubeAlbumResult>()) }
    var isLoadingArtistDetails by remember { mutableStateOf(false) }
    var artistLoadJob by remember { mutableStateOf<Job?>(null) }

    // Estados de navegación de un Álbum seleccionado
    var viewingAlbum by remember { mutableStateOf<YouTubeAlbumResult?>(null) }
    var albumTracks by remember { mutableStateOf(emptyList<YouTubeSearchResult>()) }
    var isLoadingAlbumTracks by remember { mutableStateOf(false) }
    var albumLoadJob by remember { mutableStateOf<Job?>(null) }

    val recommendedGenres = remember {
        listOf(
            "🔥 Hits del Momento",
            "🎧 Lo-Fi Beats",
            "🎸 Rock Clásico",
            "🌃 Synthwave Retrowave",
            "🌴 Reggaeton Urbano",
            "☕ Acústico & Chill",
            "⚡ EDM & Dance",
            "🎹 Jazz & Soul",
            "🎌 Anime OST"
        )
    }

    val favoriteArtists = remember(favoriteSongs) {
        favoriteSongs.map { it.artist }
            .filter { it.isNotBlank() && it != "Varios" && it != "Desconocido" }
            .distinct()
            .take(6)
    }

    fun buildOfflineCachedSong(item: YouTubeSearchResult): Song = Song(
        id = item.url.hashCode().toLong(),
        title = item.title,
        artist = item.uploader,
        uri = Uri.parse(item.url),
        albumArtUri = item.thumbnailUrl?.let { Uri.parse(it) },
        sourceUrl = item.url
    )

    fun launchStreamExtraction(
        item: YouTubeSearchResult,
        fetchRelated: Boolean,
        loadingMessage: String = "Cargando audio...",
        onResolved: (Song, List<YouTubeSearchResult>) -> Unit
    ) {
        if (isExtractingStream) return
        val hasCached = PlaybackService.hasAnyCachedData(context, item.url)
        if (hasCached && !YouTubeHelper.isNetworkAvailable(context)) {
            onResolved(buildOfflineCachedSong(item), emptyList())
            return
        }

        isExtractingStream = true
        Toast.makeText(context, loadingMessage, Toast.LENGTH_SHORT).show()
        coroutineScope.launch {
            try {
                val res = YouTubeHelper.extractSongFromUrl(item.url, fetchRelated = fetchRelated)
                res.onSuccess { (song, related) ->
                    onResolved(song, related)
                }.onFailure { err ->
                    if (PlaybackService.hasAnyCachedData(context, item.url)) {
                        onResolved(buildOfflineCachedSong(item), emptyList())
                    } else {
                        Toast.makeText(context, getFriendlyErrorMessage(context, err), Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (PlaybackService.hasAnyCachedData(context, item.url)) {
                    onResolved(buildOfflineCachedSong(item), emptyList())
                } else {
                    Toast.makeText(context, getFriendlyErrorMessage(context, t), Toast.LENGTH_SHORT).show()
                }
            } finally {
                isExtractingStream = false
            }
        }
    }

    val performSearchOrExtract: () -> Unit = {
        val cleanInput = ytQuery.trim()
        if (cleanInput.isNotEmpty() && !isSearching && !isExtractingStream) {
            artistLoadJob?.cancel()
            albumLoadJob?.cancel()
            isLoadingArtistDetails = false
            isLoadingAlbumTracks = false
            viewingArtist = null
            viewingAlbum = null
            searchError = null

            if (cleanInput.contains("list=")) {
                isExtractingStream = true
                Toast.makeText(context, "Importando playlist...", Toast.LENGTH_SHORT).show()
                coroutineScope.launch {
                    try {
                        val playlistRes = YouTubeHelper.extractPlaylist(cleanInput)
                        if (playlistRes.isSuccess) {
                            val playlist = playlistRes.getOrThrow()
                            if (playlist.tracks.isNotEmpty()) {
                                val firstTrack = playlist.tracks.first()
                                val remainingTracks = playlist.tracks.drop(1)
                                val firstSongRes = YouTubeHelper.extractSongFromUrl(firstTrack.url, fetchRelated = false)
                                firstSongRes.onSuccess { (song, _) ->
                                    Toast.makeText(context, "▶ Lista: ${playlist.title}", Toast.LENGTH_SHORT).show()
                                    onPlayYouTubeWithQueue(song, remainingTracks)
                                }.onFailure { err ->
                                    Toast.makeText(context, getFriendlyErrorMessage(context, err), Toast.LENGTH_SHORT).show()
                                }
                            } else {
                                Toast.makeText(context, "Playlist vacía", Toast.LENGTH_SHORT).show()
                            }
                        } else {
                            val err = playlistRes.exceptionOrNull()
                            Toast.makeText(context, getFriendlyErrorMessage(context, err), Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Toast.makeText(context, getFriendlyErrorMessage(context, t), Toast.LENGTH_SHORT).show()
                    } finally {
                        isExtractingStream = false
                    }
                }
            } else if (cleanInput.startsWith("http://") || cleanInput.startsWith("https://") || cleanInput.contains("youtu.be")) {
                isExtractingStream = true
                coroutineScope.launch {
                    try {
                        val res = YouTubeHelper.extractSongFromUrl(cleanInput, fetchRelated = true)
                        res.onSuccess { (song, related) ->
                            onPlayYouTubeWithQueue(song, related)
                        }.onFailure { err ->
                            Toast.makeText(context, getFriendlyErrorMessage(context, err), Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        Toast.makeText(context, getFriendlyErrorMessage(context, t), Toast.LENGTH_SHORT).show()
                    } finally {
                        isExtractingStream = false
                    }
                }
            } else {
                isSearching = true
                foundArtist = null
                searchResults = emptyList()
                coroutineScope.launch {
                    try {
                        val res = YouTubeHelper.search(cleanInput)
                        res.onSuccess { response ->
                            foundArtist = response.artist
                            searchResults = response.songs
                            searchError = null
                            if (response.songs.isEmpty()) {
                                Toast.makeText(context, "No se encontraron canciones", Toast.LENGTH_SHORT).show()
                            }
                        }.onFailure { err ->
                            val msg = getFriendlyErrorMessage(context, err)
                            searchError = msg
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    } catch (e: CancellationException) {
                        throw e
                    } catch (t: Throwable) {
                        val msg = getFriendlyErrorMessage(context, t)
                        searchError = msg
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    } finally {
                        isSearching = false
                    }
                }
            }
        }
    }

    val extractAndAction: (YouTubeSearchResult, (Song) -> Unit) -> Unit = { item, action ->
        launchStreamExtraction(item, fetchRelated = false) { song, _ ->
            action(song)
        }
    }

    val extractAndAddToPlaylist: (YouTubeSearchResult) -> Unit = { item ->
        extractAndAction(item) { song ->
            songToAddToPlaylist = song
        }
    }

    val openArtistDiscography: (YouTubeArtistResult) -> Unit = { artist ->
        artistLoadJob?.cancel()
        albumLoadJob?.cancel()
        viewingArtist = artist
        viewingAlbum = null
        isLoadingArtistDetails = true
        isLoadingAlbumTracks = false
        artistTracks = emptyList()
        artistAlbums = emptyList()
        artistLoadJob = coroutineScope.launch {
            try {
                val res = YouTubeHelper.getArtistDetails(artist.name, artist.url)
                res.onSuccess { details ->
                    artistTracks = details.songs
                    artistAlbums = details.albums
                }.onFailure { err ->
                    Toast.makeText(context, getFriendlyErrorMessage(context, err), Toast.LENGTH_SHORT).show()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Toast.makeText(context, getFriendlyErrorMessage(context, t), Toast.LENGTH_SHORT).show()
            } finally {
                isLoadingArtistDetails = false
            }
        }
    }

    val openAlbumView: (YouTubeAlbumResult) -> Unit = { album ->
        albumLoadJob?.cancel()
        viewingAlbum = album
        isLoadingAlbumTracks = true
        albumTracks = emptyList()
        albumLoadJob = coroutineScope.launch {
            try {
                val res = YouTubeHelper.extractPlaylist(album.url, fallbackArtist = album.artist)
                res.onSuccess { playlist ->
                    albumTracks = playlist.tracks
                }.onFailure { err ->
                    Toast.makeText(context, getFriendlyErrorMessage(context, err), Toast.LENGTH_SHORT).show()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                Toast.makeText(context, getFriendlyErrorMessage(context, t), Toast.LENGTH_SHORT).show()
            } finally {
                isLoadingAlbumTracks = false
            }
        }
    }

    val currentAlbum = viewingAlbum
    val currentArtist = viewingArtist
    Column(modifier = Modifier.fillMaxSize()) {
        // --- MODO 1: VISTA DE UN ÁLBUM O EP SELECCIONADO ---
        if (currentAlbum != null) {

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = {
                    albumLoadJob?.cancel()
                    isLoadingAlbumTracks = false
                    viewingAlbum = null
                }) {
                    Text("← Volver a ${currentArtist?.name ?: "Artista"}", fontWeight = FontWeight.SemiBold)
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(140.dp)
                                .shadow(8.dp, RoundedCornerShape(12.dp))
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = currentAlbum.thumbnailUrl,
                                contentDescription = currentAlbum.title,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = currentAlbum.title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${currentAlbum.artist} • ${currentAlbum.trackCountText}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Spacer(modifier = Modifier.height(14.dp))

                        Button(
                            onClick = {
                                if (albumTracks.isNotEmpty()) {
                                    val first = albumTracks.first()
                                    val rest = albumTracks.drop(1)
                                    launchStreamExtraction(
                                        item = first,
                                        fetchRelated = false,
                                        loadingMessage = "Reproduciendo álbum..."
                                    ) { song, _ ->
                                        onPlayYouTubeWithQueue(song, rest)
                                    }
                                }
                            },
                            enabled = albumTracks.isNotEmpty() && !isExtractingStream,
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Text("▶ Reproducir álbum completo", fontWeight = FontWeight.Bold)
                        }

                        if (isLoadingAlbumTracks) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp)
                            )
                        }
                    }
                }

                itemsIndexed(
                    items = albumTracks,
                    key = { idx, item -> "alb_${item.url}_$idx" }
                ) { index, item ->
                    var menuExpanded by remember { mutableStateOf(false) }

                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 3.dp)
                            .clickable(enabled = !isExtractingStream) {
                                val remainingFromHere = albumTracks.drop(index + 1)
                                launchStreamExtraction(item = item, fetchRelated = false) { song, _ ->
                                    onPlayYouTubeWithQueue(song, remainingFromHere)
                                }
                            },
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "${index + 1}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.width(28.dp)
                            )

                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.durationText,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }

                            Box {
                                IconButton(onClick = { menuExpanded = true }) {
                                    Icon(imageVector = Icons.Default.MoreVert, contentDescription = "Opciones")
                                }
                                DropdownMenu(
                                    expanded = menuExpanded,
                                    onDismissRequest = { menuExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("⏭ Reproducir a continuación") },
                                        onClick = {
                                            menuExpanded = false
                                            extractAndAction(item, onPlayNext)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("➕ Agregar al final de la cola") },
                                        onClick = {
                                            menuExpanded = false
                                            extractAndAction(item, onAddToQueue)
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("📑 Agregar a playlist") },
                                        onClick = {
                                            menuExpanded = false
                                            extractAndAddToPlaylist(item)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
        // --- MODO 2: PERFIL DEL ARTISTA ---
        else if (currentArtist != null) {

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = {
                    artistLoadJob?.cancel()
                    albumLoadJob?.cancel()
                    isLoadingArtistDetails = false
                    isLoadingAlbumTracks = false
                    viewingArtist = null
                }) {
                    Text("← Volver a la búsqueda", fontWeight = FontWeight.SemiBold)
                }
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 96.dp)
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(108.dp)
                                .shadow(8.dp, CircleShape)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = currentArtist.thumbnailUrl,
                                contentDescription = currentArtist.name,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        Text(
                            text = currentArtist.name,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp)
                        ) {
                            Text(
                                text = "✓ Artista oficial • YouTube Music",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally)
                        ) {
                            Button(
                                onClick = {
                                    if (artistTracks.isNotEmpty()) {
                                        val first = artistTracks.first()
                                        val rest = artistTracks.drop(1)
                                        launchStreamExtraction(
                                            item = first,
                                            fetchRelated = false,
                                            loadingMessage = "Reproduciendo canciones..."
                                        ) { song, _ ->
                                            onPlayYouTubeWithQueue(song, rest)
                                        }
                                    }
                                },
                                enabled = artistTracks.isNotEmpty() && !isExtractingStream,
                                shape = RoundedCornerShape(18.dp)
                            ) {
                                Text("▶ Reproducir populares", fontWeight = FontWeight.Bold)
                            }

                            Button(
                                onClick = {
                                    if (artistTracks.isNotEmpty()) {
                                        val shuffled = artistTracks.shuffled()
                                        val first = shuffled.first()
                                        val rest = shuffled.drop(1)
                                        launchStreamExtraction(
                                            item = first,
                                            fetchRelated = false,
                                            loadingMessage = "🔀 Modo aleatorio..."
                                        ) { song, _ ->
                                            onPlayYouTubeWithQueue(song, rest)
                                        }
                                    }
                                },
                                enabled = artistTracks.isNotEmpty() && !isExtractingStream,
                                shape = RoundedCornerShape(18.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            ) {
                                Text("🔀 Aleatorio", fontWeight = FontWeight.SemiBold)
                            }
                        }

                        if (isLoadingArtistDetails) {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp)
                            )
                        }
                    }
                }

                // Carrusel de Álbumes
                if (artistAlbums.isNotEmpty()) {
                    item {
                        Column(modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp)) {
                            Text(
                                text = "Álbumes y EPs",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
                            )

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(artistAlbums, key = { "alb_card_${it.url}" }) { album ->
                                    Card(
                                        modifier = Modifier
                                            .width(135.dp)
                                            .clickable { openAlbumView(album) },
                                        shape = RoundedCornerShape(12.dp),
                                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(119.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AsyncImage(
                                                    model = album.thumbnailUrl,
                                                    contentDescription = album.title,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Crop
                                                )
                                            }

                                            Spacer(modifier = Modifier.height(6.dp))

                                            Text(
                                                text = album.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = album.trackCountText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Canciones populares
                if (artistTracks.isNotEmpty()) {
                    item {
                        Text(
                            text = "Canciones populares",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(start = 16.dp, top = 16.dp, bottom = 8.dp)
                        )
                    }

                    itemsIndexed(
                        items = artistTracks,
                        key = { idx, item -> "art_${item.url}_$idx" }
                    ) { index, item ->
                        var menuExpanded by remember { mutableStateOf(false) }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 3.dp)
                                .clickable(enabled = !isExtractingStream) {
                                    launchStreamExtraction(item = item, fetchRelated = true) { song, related ->
                                        onPlayYouTubeWithQueue(song, related)
                                    }
                                },
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${index + 1}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.width(24.dp)
                                )

                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = item.thumbnailUrl,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.durationText,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }

                                Box {
                                    IconButton(onClick = { menuExpanded = true }) {
                                        Icon(imageVector = Icons.Default.MoreVert, contentDescription = "Opciones")
                                    }

                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("⏭ Reproducir a continuación") },
                                            onClick = {
                                                menuExpanded = false
                                                extractAndAction(item, onPlayNext)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("➕ Agregar al final de la cola") },
                                            onClick = {
                                                menuExpanded = false
                                                extractAndAction(item, onAddToQueue)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("📑 Agregar a playlist") },
                                            onClick = {
                                                menuExpanded = false
                                                extractAndAddToPlaylist(item)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        // --- MODO 3: BUSCADOR GENERAL ---
        else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = ytQuery,
                    onValueChange = {
                        ytQuery = it
                        if (searchError != null) searchError = null
                    },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Canción, artista o playlist...") },
                    leadingIcon = { Text("🔴", fontSize = 15.sp, modifier = Modifier.padding(start = 6.dp)) },
                    trailingIcon = {
                        if (ytQuery.isNotEmpty()) {
                            IconButton(onClick = {
                                ytQuery = ""
                                searchError = null
                            }) {
                                Text("✕", fontWeight = FontWeight.Bold)
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp)
                )

                Spacer(modifier = Modifier.width(6.dp))

                Button(
                    onClick = performSearchOrExtract,
                    enabled = ytQuery.isNotBlank() && !isSearching && !isExtractingStream,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp)
                ) {
                    Text("Buscar")
                }

                Spacer(modifier = Modifier.width(4.dp))

                IconButton(
                    onClick = { showCacheDialog = true },
                    modifier = Modifier.size(44.dp)
                ) {
                    Text("💾", fontSize = 20.sp)
                }
            }

            if (isSearching || isExtractingStream) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            if (searchResults.isEmpty() && foundArtist == null && !isSearching) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 96.dp)
                ) {
                    searchError?.let { errorText ->
                        item {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
                                )
                            ) {
                                Column(modifier = Modifier.padding(14.dp)) {
                                    Text(
                                        text = "⚠️ $errorText",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onErrorContainer
                                    )
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = performSearchOrExtract,
                                            enabled = ytQuery.isNotBlank() && !isSearching && !isExtractingStream,
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Text("🔄 Reintentar")
                                        }
                                        TextButton(onClick = { searchError = null }) {
                                            Text("Cerrar")
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 1. Escuchadas recientemente en YouTube
                    if (recentSongs.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "🕒 Escuchadas recientemente",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                TextButton(onClick = onClearRecentSongs) {
                                    Text("Borrar", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }

                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(recentSongs, key = { "recent_${it.url}" }) { songItem ->
                                    Card(
                                        modifier = Modifier
                                            .width(135.dp)
                                            .clickable(enabled = !isExtractingStream) {
                                                launchStreamExtraction(item = songItem, fetchRelated = true) { song, related ->
                                                    onPlayYouTubeWithQueue(song, related)
                                                }
                                            },
                                        shape = RoundedCornerShape(12.dp),
                                        colors = CardDefaults.cardColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                        )
                                    ) {
                                        Column(modifier = Modifier.padding(8.dp)) {
                                            Box(
                                                modifier = Modifier
                                                    .size(119.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                AsyncImage(
                                                    model = songItem.thumbnailUrl,
                                                    contentDescription = songItem.title,
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentScale = ContentScale.Crop
                                                )
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(4.dp)
                                                        .size(28.dp)
                                                        .clip(CircleShape)
                                                        .background(Color.Black.copy(alpha = 0.65f)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text("▶", color = Color.White, fontSize = 11.sp)
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = songItem.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = songItem.uploader,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // 2. Recomendaciones de géneros populares
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)
                        ) {
                            Text(
                                text = "✨ Recomendado para explorar",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Toca cualquier categoría para buscar al instante:",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(recommendedGenres) { genre ->
                                AssistChip(
                                    onClick = {
                                        val clean = genre.substringAfter(" ")
                                        ytQuery = clean
                                        performSearchOrExtract()
                                    },
                                    label = { Text(genre, fontWeight = FontWeight.SemiBold) },
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }
                    }

                    // 3. Recomendaciones basadas en artistas favoritos
                    if (favoriteArtists.isNotEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 6.dp)
                            ) {
                                Text(
                                    text = "🎤 Según tus artistas favoritos",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 2.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(favoriteArtists) { artist ->
                                    FilterChip(
                                        selected = false,
                                        onClick = {
                                            ytQuery = artist
                                            performSearchOrExtract()
                                        },
                                        label = { Text("🎵 $artist", fontWeight = FontWeight.SemiBold) },
                                        shape = RoundedCornerShape(12.dp)
                                    )
                                }
                            }
                        }
                    }

                    // 4. Tarjeta informativa de YouTube Music
                    item {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 18.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            )
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("💡", fontSize = 20.sp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "YouTube Music Studio",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Reproduce música en streaming de alta calidad sin anuncios, con procesamiento C++ NEON a 32 bits y almacenamiento en caché inteligente ampliable.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            } else {
                LazyColumn(
                    state = searchListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 94.dp)
                ) {
                    foundArtist?.let { artistResult ->
                        item {
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp)
                                    .clickable { openArtistDiscography(artistResult) },
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        AsyncImage(
                                            model = artistResult.thumbnailUrl,
                                            contentDescription = artistResult.name,
                                            modifier = Modifier.fillMaxSize(),
                                            contentScale = ContentScale.Crop
                                        )
                                    }

                                    Spacer(modifier = Modifier.width(14.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = artistResult.name,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "Artista oficial • Toca para ver discografía",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    Text(
                                        text = "➔",
                                        fontSize = 18.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(end = 8.dp)
                                    )
                                }
                            }

                            Text(
                                text = "Canciones",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 4.dp)
                            )
                        }
                    }

                    itemsIndexed(
                        items = searchResults,
                        key = { idx, item -> "${item.url}_$idx" }
                    ) { _, item ->
                        var menuExpanded by remember { mutableStateOf(false) }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable(enabled = !isExtractingStream) {
                                    launchStreamExtraction(
                                        item = item,
                                        fetchRelated = true,
                                        loadingMessage = "Iniciando radio de YouTube..."
                                    ) { song, related ->
                                        onPlayYouTubeWithQueue(song, related)
                                    }
                                },
                            shape = RoundedCornerShape(12.dp),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(84.dp)
                                        .height(50.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = item.thumbnailUrl,
                                        contentDescription = null,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                    if (item.durationText.isNotEmpty()) {
                                        Surface(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(3.dp),
                                            color = Color.Black.copy(alpha = 0.75f),
                                            shape = RoundedCornerShape(4.dp)
                                        ) {
                                            Text(
                                                text = item.durationText,
                                                color = Color.White,
                                                fontSize = 9.sp,
                                                modifier = Modifier.padding(horizontal = 3.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.bodyLarge,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.uploader,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Box {
                                    IconButton(onClick = { menuExpanded = true }) {
                                        Icon(imageVector = Icons.Default.MoreVert, contentDescription = "Opciones")
                                    }

                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("⏭ Reproducir a continuación") },
                                            onClick = {
                                                menuExpanded = false
                                                extractAndAction(item, onPlayNext)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("➕ Agregar al final de la cola") },
                                            onClick = {
                                                menuExpanded = false
                                                extractAndAction(item, onAddToQueue)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("📑 Agregar a playlist") },
                                            onClick = {
                                                menuExpanded = false
                                                extractAndAddToPlaylist(item)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCacheDialog) {
        CacheSettingsDialog(
            cacheMaxMb = cacheMaxMb,
            cacheUsedMb = cacheUsedMb,
            onSetCacheMaxMb = onSetCacheMaxMb,
            onClearCache = onClearCache,
            onDismiss = { showCacheDialog = false }
        )
    }

    songToAddToPlaylist?.let { pendingSong ->
        AddToPlaylistDialog(
            song = pendingSong,
            playlists = playlists,
            onDismiss = { songToAddToPlaylist = null },
            onAddToPlaylist = onAddSongToPlaylist,
            onCreatePlaylistAndAdd = onCreatePlaylistAndAdd
        )
    }
}
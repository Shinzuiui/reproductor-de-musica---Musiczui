package com.example.musiczui.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SortByAlpha
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.SearchScope
import com.example.musiczui.model.Song
import com.example.musiczui.model.SortOrder
import com.example.musiczui.ui.components.SpatialActionButton
import com.example.musiczui.ui.components.SpatialDropdownItem
import com.example.musiczui.ui.components.SpatialGlassIconButton
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.components.SpatialSearchBar
import com.example.musiczui.ui.components.SpatialSectionHeader
import com.example.musiczui.ui.components.SpatialSongRowCard
import com.example.musiczui.ui.components.SpatialThemePickerButton
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderLight
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.ui.theme.SpatialThemeMode
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

private fun SortOrder.displayTitle(): String = when (this) {
    SortOrder.TITLE_ASC -> "A - Z"
    SortOrder.TITLE_DESC -> "Z - A"
    SortOrder.ARTIST -> "Artista"
    SortOrder.RECENT -> "Recientes"
}

private fun SortOrder.displayIcon() = when (this) {
    SortOrder.TITLE_ASC, SortOrder.TITLE_DESC -> Icons.Rounded.SortByAlpha
    SortOrder.ARTIST -> Icons.Rounded.Person
    SortOrder.RECENT -> Icons.Rounded.History
}

@Composable
fun SongListScreen(
    songs: List<Song>,
    favoriteSongs: List<Song> = emptyList(),
    isFavoritesMode: Boolean = false,
    currentPlayingSongId: Long?,
    playlists: List<Playlist> = emptyList(),
    selectedThemeMode: SpatialThemeMode = SpatialThemeMode.DYNAMIC_ARTWORK,
    onSelectThemeMode: (SpatialThemeMode) -> Unit = {},
    onOpenGlobalHistory: () -> Unit = {},
    onNavigateToLocal: () -> Unit = {},
    bottomContentPadding: Dp = 156.dp,
    onSongSelected: (Song, List<Song>) -> Unit,
    onShufflePlayAll: (List<Song>) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddSongToPlaylist: (String, Song) -> Unit = { _, _ -> },
    onCreatePlaylistAndAdd: (String, Song) -> Unit = { _, _ -> }
) {
    val style = LocalSpatialStyle.current
    var songToAddToPlaylist by remember { mutableStateOf<Song?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedSort by remember { mutableStateOf(SortOrder.TITLE_ASC) }
    var selectedScope by remember { mutableStateOf(SearchScope.ALL) }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    val sourceSongs = remember(isFavoritesMode, songs, favoriteSongs) {
        if (isFavoritesMode) favoriteSongs else songs
    }

    LaunchedEffect(isFavoritesMode) {
        searchQuery = ""
        listState.scrollToItem(0)
    }

    val filteredSongs = remember(searchQuery, sourceSongs, selectedSort, selectedScope) {
        val base = if (searchQuery.isBlank()) {
            sourceSongs
        } else {
            sourceSongs.filter { song ->
                when (selectedScope) {
                    SearchScope.ALL -> song.title.contains(searchQuery, ignoreCase = true) ||
                        song.artist.contains(searchQuery, ignoreCase = true)
                    SearchScope.TITLE -> song.title.contains(searchQuery, ignoreCase = true)
                    SearchScope.ARTIST -> song.artist.contains(searchQuery, ignoreCase = true)
                }
            }
        }

        when (selectedSort) {
            SortOrder.TITLE_ASC -> base.sortedBy { it.title.lowercase() }
            SortOrder.TITLE_DESC -> base.sortedByDescending { it.title.lowercase() }
            SortOrder.ARTIST -> base.sortedBy { it.artist.lowercase() }
            SortOrder.RECENT -> base.sortedByDescending { it.id }
        }
    }

    var isDraggingScrollbar by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var trackHeightPx by remember { mutableFloatStateOf(1f) }

    val totalItems = filteredSongs.size
    val currentScrollFraction by remember(totalItems, listState) {
        derivedStateOf {
            when {
                isDraggingScrollbar -> dragFraction
                totalItems > 1 -> (listState.firstVisibleItemIndex.toFloat() / (totalItems - 1).toFloat()).coerceIn(0f, 1f)
                else -> 0f
            }
        }
    }

    val currentBubbleChar by remember(filteredSongs, selectedSort) {
        derivedStateOf {
            if (filteredSongs.isEmpty()) ""
            else {
                val idx = (currentScrollFraction * (filteredSongs.size - 1)).roundToInt()
                    .coerceIn(0, filteredSongs.lastIndex)
                val targetSong = filteredSongs[idx]
                val referenceText = if (selectedSort == SortOrder.ARTIST) targetSong.artist else targetSong.title
                val firstChar = referenceText.trim().firstOrNull()?.uppercaseChar() ?: '#'
                if (firstChar.isLetter()) firstChar.toString() else "#"
            }
        }
    }

    val songItemKeys = remember(filteredSongs) {
        val seen = HashMap<String, Int>(filteredSongs.size)
        filteredSongs.map { song ->
            val base = "${song.id}_${song.uri}"
            val occ = seen[base] ?: 0
            seen[base] = occ + 1
            if (occ == 0) base else "${base}_$occ"
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        SpatialSectionHeader(
            eyebrow = if (isFavoritesMode) "Tu colección" else "Biblioteca local",
            title = if (isFavoritesMode) "Favoritos" else "Tu Música",
            subtitle = if (searchQuery.isNotBlank()) {
                "${filteredSongs.size} resultados de ${sourceSongs.size}"
            } else {
                "${sourceSongs.size} canciones disponibles"
            },
            actions = {
                SpatialGlassIconButton(
                    onClick = onOpenGlobalHistory,
                    icon = Icons.Rounded.History,
                    contentDescription = "Historial global",
                    size = 40.dp,
                    iconSize = 19.dp
                )
                if (filteredSongs.isNotEmpty()) {
                    SpatialGlassIconButton(
                        onClick = { onShufflePlayAll(filteredSongs) },
                        icon = Icons.Rounded.Shuffle,
                        contentDescription = "Reproducción aleatoria",
                        tint = SpatialFrostWhite
                    )
                }
                SpatialThemePickerButton(
                    selectedTheme = selectedThemeMode,
                    onSelectTheme = onSelectThemeMode
                )
            }
        )

        if (isFavoritesMode && favoriteSongs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 32.dp)
                    .padding(bottom = bottomContentPadding / 2),
                contentAlignment = Alignment.Center
            ) {
                SpatialGlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(28.dp),
                    containerColor = SpatialGlassSurfaceRaised
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        SpatialGlassSurface(
                            modifier = Modifier.size(64.dp),
                            shape = CircleShape,
                            containerColor = SpatialGlassSurfaceRaised
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.FavoriteBorder,
                                    contentDescription = null,
                                    tint = style.accentColor,
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Aún no tienes favoritas",
                            style = MaterialTheme.typography.titleLarge,
                            color = SpatialTextPrimary
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Toca el corazón en el reproductor para guardar cualquier canción local o de YouTube.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SpatialTextSecondary,
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(18.dp))
                        SpatialActionButton(
                            text = "Explorar biblioteca",
                            icon = Icons.Rounded.LibraryMusic,
                            primary = false,
                            onClick = onNavigateToLocal
                        )
                    }
                }
            }
        } else {
            SpatialSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "Buscar por ${selectedScope.label.lowercase()}...",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )

            AnimatedVisibility(visible = searchQuery.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "En:",
                        style = MaterialTheme.typography.labelMedium,
                        color = SpatialTextMuted
                    )
                    SearchScope.entries.forEach { scope ->
                        SpatialPillChip(
                            label = scope.label,
                            selected = selectedScope == scope,
                            onClick = { selectedScope = scope }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SortOrder.entries.forEach { sortOption ->
                    SpatialPillChip(
                        label = sortOption.displayTitle(),
                        icon = sortOption.displayIcon(),
                        selected = selectedSort == sortOption,
                        onClick = {
                            selectedSort = sortOption
                            coroutineScope.launch { listState.scrollToItem(0) }
                        }
                    )
                }
            }

            if (filteredSongs.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = bottomContentPadding / 2),
                    contentAlignment = Alignment.Center
                ) {
                    SpatialGlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(26.dp),
                        containerColor = SpatialGlassSurfaceRaised
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = if (searchQuery.isNotBlank()) Icons.Rounded.SearchOff else Icons.Rounded.LibraryMusic,
                                contentDescription = null,
                                tint = SpatialTextSecondary,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = if (searchQuery.isNotBlank()) {
                                    "Sin coincidencias"
                                } else {
                                    "No se encontró música local"
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = SpatialTextPrimary
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = if (searchQuery.isNotBlank()) {
                                    "Prueba con otro título o limpia el filtro actual."
                                } else {
                                    "Agrega archivos de audio al dispositivo o explora música en YouTube."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = SpatialTextSecondary,
                                textAlign = TextAlign.Center
                            )
                            if (searchQuery.isNotBlank()) {
                                Spacer(modifier = Modifier.height(14.dp))
                                SpatialActionButton(
                                    text = "Limpiar búsqueda",
                                    primary = false,
                                    onClick = { searchQuery = "" }
                                )
                            }
                        }
                    }
                }
            } else {
                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 14.dp,
                            end = if (filteredSongs.size > 8) 30.dp else 14.dp,
                            top = 2.dp,
                            bottom = bottomContentPadding
                        )
                    ) {
                        itemsIndexed(
                            items = filteredSongs,
                            key = { index, _ -> songItemKeys[index] }
                        ) { _, song ->
                            val isCurrentlyPlaying = song.id == currentPlayingSongId

                            SpatialSongRowCard(
                                title = song.title,
                                subtitle = song.artist,
                                artworkUri = song.albumArtUri,
                                isPlaying = isCurrentlyPlaying,
                                onClick = { onSongSelected(song, filteredSongs) },
                                menuContent = { dismissMenu ->
                                    SpatialDropdownItem(
                                        text = "Reproducir a continuación",
                                        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
                                        onClick = {
                                            dismissMenu()
                                            onPlayNext(song)
                                        }
                                    )
                                    SpatialDropdownItem(
                                        text = "Agregar al final de la cola",
                                        icon = Icons.AutoMirrored.Rounded.QueueMusic,
                                        onClick = {
                                            dismissMenu()
                                            onAddToQueue(song)
                                        }
                                    )
                                    SpatialDropdownItem(
                                        text = "Agregar a playlist",
                                        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                        onClick = {
                                            dismissMenu()
                                            songToAddToPlaylist = song
                                        }
                                    )
                                }
                            )
                        }
                    }

                    if (filteredSongs.size > 8) {
                        val thumbSizeDp = 42.dp
                        val density = LocalDensity.current
                        val thumbSizePx = with(density) { thumbSizeDp.toPx() }

                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .padding(top = 8.dp, bottom = bottomContentPadding, end = 3.dp)
                                .width(24.dp)
                                .onGloballyPositioned { coordinates ->
                                    trackHeightPx = coordinates.size.height.toFloat().coerceAtLeast(1f)
                                }
                                .pointerInput(filteredSongs.size) {
                                    detectTapGestures { offset ->
                                        val fraction = (offset.y / trackHeightPx).coerceIn(0f, 1f)
                                        dragFraction = fraction
                                        val targetIndex = (fraction * (filteredSongs.size - 1)).roundToInt()
                                            .coerceIn(0, filteredSongs.lastIndex)
                                        coroutineScope.launch {
                                            listState.scrollToItem(targetIndex)
                                        }
                                    }
                                }
                                .pointerInput(filteredSongs.size) {
                                    detectVerticalDragGestures(
                                        onDragStart = { offset ->
                                            isDraggingScrollbar = true
                                            val fraction = (offset.y / trackHeightPx).coerceIn(0f, 1f)
                                            dragFraction = fraction
                                            val targetIndex = (fraction * (filteredSongs.size - 1)).roundToInt()
                                                .coerceIn(0, filteredSongs.lastIndex)
                                            coroutineScope.launch {
                                                listState.scrollToItem(targetIndex)
                                            }
                                        },
                                        onVerticalDrag = { change, _ ->
                                            change.consume()
                                            val fraction = (change.position.y / trackHeightPx).coerceIn(0f, 1f)
                                            dragFraction = fraction
                                            val targetIndex = (fraction * (filteredSongs.size - 1)).roundToInt()
                                                .coerceIn(0, filteredSongs.lastIndex)
                                            coroutineScope.launch {
                                                listState.scrollToItem(targetIndex)
                                            }
                                        },
                                        onDragEnd = { isDraggingScrollbar = false },
                                        onDragCancel = { isDraggingScrollbar = false }
                                    )
                                }
                        ) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .width(3.dp)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(Color.White.copy(alpha = 0.12f))
                            )

                            val maxOffsetPx = (trackHeightPx - thumbSizePx).coerceAtLeast(0f)
                            val thumbOffsetY = (currentScrollFraction * maxOffsetPx).roundToInt()

                            Box(
                                modifier = Modifier
                                    .offset { IntOffset(x = 0, y = thumbOffsetY) }
                                    .align(Alignment.TopCenter)
                                    .width(if (isDraggingScrollbar) 10.dp else 6.dp)
                                    .height(thumbSizeDp)
                                    .clip(CircleShape)
                                    .background(
                                        if (isDraggingScrollbar) {
                                            SpatialFrostWhite
                                        } else {
                                            Color.White.copy(alpha = 0.55f)
                                        }
                                    )
                            )
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = isDraggingScrollbar && currentBubbleChar.isNotEmpty(),
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier.align(Alignment.Center)
                        ) {
                            SpatialGlassSurface(
                                modifier = Modifier
                                    .size(84.dp)
                                    .shadow(20.dp, CircleShape),
                                shape = CircleShape,
                                containerColor = style.dockSurfaceColor
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .border(
                                            1.dp,
                                            Brush.verticalGradient(listOf(SpatialBorderLight, Color.Transparent)),
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = currentBubbleChar,
                                        style = MaterialTheme.typography.displayMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = SpatialFrostWhite
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (songToAddToPlaylist != null) {
        AddToPlaylistDialog(
            song = songToAddToPlaylist!!,
            playlists = playlists,
            onDismiss = { songToAddToPlaylist = null },
            onAddToPlaylist = onAddSongToPlaylist,
            onCreatePlaylistAndAdd = onCreatePlaylistAndAdd
        )
    }
}

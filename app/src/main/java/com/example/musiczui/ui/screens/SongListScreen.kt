package com.example.musiczui.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.SearchScope
import com.example.musiczui.model.Song
import com.example.musiczui.model.SortOrder
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.theme.CyanNeon
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.runtime.LaunchedEffect

@Composable
fun SongListScreen(
    songs: List<Song>,
    favoriteSongs: List<Song> = emptyList(),
    currentPlayingSongId: Long?,
    onSongSelected: (Song, List<Song>) -> Unit,
    onPlayYouTubeWithQueue: (Song, List<YouTubeSearchResult>) -> Unit,
    onShufflePlayAll: (List<Song>) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    playlists: List<Playlist> = emptyList(),
    onCreatePlaylist: (String) -> Unit = {},
    onRenamePlaylist: (String, String) -> Unit = { _, _ -> },
    onDeletePlaylist: (String) -> Unit = {},
    onAddSongToPlaylist: (String, Song) -> Unit = { _, _ -> },
    onRemoveSongFromPlaylist: (String, Long) -> Unit = { _, _ -> },
    onImportYouTubePlaylist: (String, ((Boolean, String) -> Unit)?) -> Unit = { _, _ -> },
    recentYouTubeSongs: List<YouTubeSearchResult> = emptyList(),
    cacheMaxMb: Int = 500,
    cacheUsedMb: Float = 0f,
    onSetCacheMaxMb: (Int) -> Unit = {},
    onClearCache: () -> Unit = {},
    onClearRecentSongs: () -> Unit = {}
) {
    // 0 = Local, 1 = YouTube, 2 = Favoritos, 3 = Playlists
    var selectedTab by remember { mutableIntStateOf(0) }
    var songToAddToPlaylist by remember { mutableStateOf<Song?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    var selectedSort by remember { mutableStateOf(SortOrder.TITLE_ASC) }
    var selectedScope by remember { mutableStateOf(SearchScope.ALL) }

    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()

    // Cambia la lista base según la pestaña activa (Local o Favoritos)
    val sourceSongs = remember(selectedTab, songs, favoriteSongs) {
        if (selectedTab == 2) favoriteSongs else songs
    }

    // Reinicia el scroll y el buscador al cambiar de pestaña
    LaunchedEffect(selectedTab) {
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
    val currentScrollFraction = if (isDraggingScrollbar) {
        dragFraction
    } else if (totalItems > 1) {
        (listState.firstVisibleItemIndex.toFloat() / (totalItems - 1).toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    val currentBubbleChar = remember(currentScrollFraction, filteredSongs, selectedSort) {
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

    Column(modifier = Modifier.fillMaxSize()) {
        PrimaryTabRow(
            selectedTabIndex = selectedTab,
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.primary
        ) {
            Tab(
                selected = selectedTab == 0,
                onClick = { selectedTab = 0 },
                text = { Text("📁 Local (${songs.size})", fontWeight = FontWeight.SemiBold) }
            )
            Tab(
                selected = selectedTab == 1,
                onClick = { selectedTab = 1 },
                text = { Text("🔴 YouTube", fontWeight = FontWeight.SemiBold) }
            )
            Tab(
                selected = selectedTab == 2,
                onClick = { selectedTab = 2 },
                text = { Text("❤️ Favoritos (${favoriteSongs.size})", fontWeight = FontWeight.SemiBold) }
            )
            Tab(
                selected = selectedTab == 3,
                onClick = { selectedTab = 3 },
                text = { Text("📑 Playlists (${playlists.size})", fontWeight = FontWeight.SemiBold) }
            )
        }

        if (selectedTab == 1) {
            YouTubeSearchTab(
                onPlayYouTubeWithQueue = onPlayYouTubeWithQueue,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                recentSongs = recentYouTubeSongs,
                cacheMaxMb = cacheMaxMb,
                cacheUsedMb = cacheUsedMb,
                onSetCacheMaxMb = onSetCacheMaxMb,
                onClearCache = onClearCache,
                onClearRecentSongs = onClearRecentSongs,
                favoriteSongs = favoriteSongs,
                playlists = playlists,
                onAddSongToPlaylist = onAddSongToPlaylist,
                onCreatePlaylistAndAdd = { name, s ->
                    onCreatePlaylist(name)
                    coroutineScope.launch {
                        delay(120L)
                        playlists.firstOrNull { it.name == name }?.let {
                            onAddSongToPlaylist(it.id, s)
                        }
                    }
                }
            )
        } else if (selectedTab == 3) {
            PlaylistTabScreen(
                playlists = playlists,
                currentPlayingSongId = currentPlayingSongId,
                onSongSelected = onSongSelected,
                onShufflePlayAll = onShufflePlayAll,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                onCreatePlaylist = onCreatePlaylist,
                onRenamePlaylist = onRenamePlaylist,
                onDeletePlaylist = onDeletePlaylist,
                onRemoveSongFromPlaylist = onRemoveSongFromPlaylist,
                onImportYouTubePlaylist = onImportYouTubePlaylist
            )
        } else if (selectedTab == 2 && favoriteSongs.isEmpty()) {
            // Pantalla limpia cuando la pestaña Favoritos está vacía
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("🤍", fontSize = 48.sp)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Aún no tienes canciones favoritas",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Toca el corazón en cualquier canción (local o de YouTube) para verla aquí.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        } else {
            // Renderiza buscador, filtros y lista (sirve tanto para Local como para Favoritos)
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 6.dp),
                placeholder = { Text("Buscar por ${selectedScope.label.lowercase()}...") },
                leadingIcon = { Text("🔍", fontSize = 16.sp, modifier = Modifier.padding(start = 6.dp)) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Text("✕", fontWeight = FontWeight.Bold)
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp)
            )

            AnimatedVisibility(visible = searchQuery.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Buscar en:", style = MaterialTheme.typography.labelSmall)
                    SearchScope.entries.forEach { scope ->
                        FilterChip(
                            selected = selectedScope == scope,
                            onClick = { selectedScope = scope },
                            label = { Text(scope.label, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AssistChip(
                    onClick = { onShufflePlayAll(filteredSongs) },
                    label = { Text("🎲 Aleatorio (${filteredSongs.size})", fontWeight = FontWeight.SemiBold) }
                )

                SortOrder.entries.forEach { sortOption ->
                    FilterChip(
                        selected = selectedSort == sortOption,
                        onClick = {
                            selectedSort = sortOption
                            coroutineScope.launch { listState.scrollToItem(0) }
                        },
                        label = { Text(sortOption.label, style = MaterialTheme.typography.labelSmall) }
                    )
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 28.dp,
                        top = 2.dp,
                        bottom = 94.dp
                    )
                ) {
                    itemsIndexed(
                        items = filteredSongs,
                        key = { index, song -> "${song.id}_$index" }
                    ) { _, song ->
                        val isCurrentlyPlaying = song.id == currentPlayingSongId
                        var menuExpanded by remember { mutableStateOf(false) }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .then(
                                    if (isCurrentlyPlaying) Modifier.border(
                                        width = 1.dp,
                                        color = CyanNeon.copy(alpha = 0.5f),
                                        shape = RoundedCornerShape(14.dp)
                                    ) else Modifier
                                )
                                .clickable { onSongSelected(song, filteredSongs) },
                            shape = RoundedCornerShape(14.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isCurrentlyPlaying)
                                    CyanNeon.copy(alpha = 0.14f)
                                else
                                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(50.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surface),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(if (isCurrentlyPlaying) "🔊" else "🎵", fontSize = 20.sp)
                                    AsyncImage(
                                        model = song.albumArtUri,
                                        contentDescription = song.title,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = song.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = if (isCurrentlyPlaying) FontWeight.Bold else FontWeight.SemiBold,
                                        color = if (isCurrentlyPlaying)
                                            CyanNeon
                                        else
                                            MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = song.artist,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Box {
                                    IconButton(onClick = { menuExpanded = true }) {
                                        Icon(
                                            imageVector = Icons.Default.MoreVert,
                                            contentDescription = "Opciones de cola"
                                        )
                                    }

                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("⏭ Reproducir a continuación") },
                                            onClick = {
                                                menuExpanded = false
                                                onPlayNext(song)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("➕ Agregar al final de la cola") },
                                            onClick = {
                                                menuExpanded = false
                                                onAddToQueue(song)
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("📑 Agregar a playlist") },
                                            onClick = {
                                                menuExpanded = false
                                                songToAddToPlaylist = song
                                            }
                                        )
                                    }
                                }
                            }
                        }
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
                            .padding(top = 8.dp, bottom = 96.dp, end = 2.dp)
                            .width(26.dp)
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
                                .clip(RoundedCornerShape(2.dp))
                                .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.15f))
                        )

                        val maxOffsetPx = (trackHeightPx - thumbSizePx).coerceAtLeast(0f)
                        val thumbOffsetY = (currentScrollFraction * maxOffsetPx).roundToInt()

                        Box(
                            modifier = Modifier
                                .offset { IntOffset(x = 0, y = thumbOffsetY) }
                                .align(Alignment.TopCenter)
                                .width(if (isDraggingScrollbar) 12.dp else 8.dp)
                                .height(thumbSizeDp)
                                .clip(RoundedCornerShape(6.dp))
                                .background(
                                    if (isDraggingScrollbar)
                                        MaterialTheme.colorScheme.primary
                                    else
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                                )
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = isDraggingScrollbar && currentBubbleChar.isNotEmpty(),
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier.align(Alignment.Center)
                    ) {
                        Surface(
                            modifier = Modifier
                                .size(84.dp)
                                .shadow(12.dp, CircleShape),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = currentBubbleChar,
                                    style = MaterialTheme.typography.displayMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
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
            onCreatePlaylistAndAdd = { name, s ->
                onCreatePlaylist(name)
                coroutineScope.launch {
                    delay(120L)
                    playlists.firstOrNull { it.name == name }?.let {
                        onAddSongToPlaylist(it.id, s)
                    }
                }
            }
        )
    }
}
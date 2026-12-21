package com.example.musiczui.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material.icons.rounded.Whatshot
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.widget.Toast
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.musiczui.model.ArtistNewRelease
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeHomeFeed
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.components.ArtistNewReleaseBanner
import com.example.musiczui.ui.components.SpatialActionButton
import com.example.musiczui.ui.components.SpatialDialog
import com.example.musiczui.ui.components.SpatialDropdownItem
import com.example.musiczui.ui.components.SpatialDropdownMenu
import com.example.musiczui.ui.components.SpatialGlassIconButton
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.components.SpatialRightScrollbar
import com.example.musiczui.ui.components.SpatialScrollToTopButton
import com.example.musiczui.ui.components.SpatialSearchBar
import com.example.musiczui.ui.components.SpatialSectionHeader
import com.example.musiczui.ui.components.SpatialSongRowCard
import com.example.musiczui.ui.components.SpatialSquareMediaCard
import com.example.musiczui.ui.components.SpatialThemePickerButton
import com.example.musiczui.ui.components.spatialOuterGlow
import com.example.musiczui.util.toSong
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderLight
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialDanger
import com.example.musiczui.ui.theme.SpatialDangerContainer
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassRecessed
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialObsidian
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.ui.theme.SpatialThemeMode

private data class SoundCloudGenreShortcut(
    val label: String,
    val query: String,
    val icon: ImageVector
)

@Composable
private fun SoundCloudArtistCardRow(
    artists: List<YouTubeArtistResult>,
    keyPrefix: String,
    onOpenArtist: (YouTubeArtistResult) -> Unit
) {
    val style = LocalSpatialStyle.current
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(artists, key = { "${keyPrefix}_${it.url}" }) { relArtist ->
            SpatialGlassSurface(
                modifier = Modifier.width(102.dp),
                shape = RoundedCornerShape(18.dp),
                containerColor = style.menuSurfaceColor.copy(alpha = 0.68f),
                onClick = { onOpenArtist(relArtist) }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF1C1F2B))
                            .border(1.dp, SpatialBorderSubtle, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Person,
                            contentDescription = null,
                            tint = SpatialTextMuted,
                            modifier = Modifier.size(26.dp)
                        )
                        AsyncImage(
                            model = relArtist.thumbnailUrl,
                            contentDescription = relArtist.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = relArtist.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = SpatialTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                }
            }
        }
    }
}

@Composable
private fun SoundCloudTrackMenuItems(
    onPlayNextClick: () -> Unit,
    onAddToQueueClick: () -> Unit,
    onAddToPlaylistClick: () -> Unit
) {
    SpatialDropdownItem(
        text = "Reproducir a continuación",
        icon = Icons.AutoMirrored.Rounded.PlaylistPlay,
        onClick = onPlayNextClick
    )
    SpatialDropdownItem(
        text = "Agregar al final de la cola",
        icon = Icons.AutoMirrored.Rounded.QueueMusic,
        onClick = onAddToQueueClick
    )
    SpatialDropdownItem(
        text = "Agregar a playlist",
        icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
        onClick = onAddToPlaylistClick
    )
}

@Composable
fun SoundCloudSearchTab(
    scQuery: String,
    onScQueryChange: (String) -> Unit,
    isSearching: Boolean,
    isExtractingStream: Boolean,
    searchError: String?,
    onDismissSearchError: () -> Unit,
    searchResults: List<YouTubeSearchResult>,
    foundArtist: YouTubeArtistResult?,
    viewingArtist: YouTubeArtistResult?,
    artistTracks: List<YouTubeSearchResult>,
    artistAlbums: List<YouTubeAlbumResult>,
    artistPlaylists: List<YouTubeAlbumResult> = emptyList(),
    artistRepostTracks: List<YouTubeSearchResult> = emptyList(),
    artistRepostPlaylists: List<YouTubeAlbumResult> = emptyList(),
    artistRelatedArtists: List<YouTubeArtistResult> = emptyList(),
    artistNewRelease: ArtistNewRelease? = null,
    hasMoreReposts: Boolean = false,
    isLoadingMoreReposts: Boolean = false,
    onLoadMoreReposts: () -> Unit = {},
    onSearchOnYouTube: (String) -> Unit = {},
    isLoadingArtistDetails: Boolean,
    viewingAllArtistSongs: Boolean = false,
    allArtistSongs: List<YouTubeSearchResult> = emptyList(),
    isLoadingAllArtistSongs: Boolean = false,
    viewingAllArtistAlbums: Boolean = false,
    allArtistAlbums: List<YouTubeAlbumResult> = emptyList(),
    isLoadingAllArtistAlbums: Boolean = false,
    viewingAlbum: YouTubeAlbumResult?,
    albumTracks: List<YouTubeSearchResult>,
    isLoadingAlbumTracks: Boolean,
    onPerformSearchOrExtract: () -> Unit,
    canGoBackSearch: Boolean = false,
    onGoBackSearch: () -> Unit = {},
    onExtractItem: (YouTubeSearchResult, Boolean, String, (Song, List<YouTubeSearchResult>) -> Unit) -> Unit,
    onOpenArtist: (YouTubeArtistResult) -> Unit,
    onCloseArtist: () -> Unit,
    onOpenAllArtistSongs: () -> Unit = {},
    onCloseAllArtistSongs: () -> Unit = {},
    onOpenAllArtistAlbums: () -> Unit = {},
    onCloseAllArtistAlbums: () -> Unit = {},
    onOpenAlbum: (YouTubeAlbumResult) -> Unit,
    onCloseAlbum: () -> Unit,
    selectedThemeMode: SpatialThemeMode,
    onSelectThemeMode: (SpatialThemeMode) -> Unit,
    onPlayWithQueue: (Song, List<YouTubeSearchResult>) -> Unit,
    onPlayAlbumTrackWithQueue: (Song, List<YouTubeSearchResult>, List<YouTubeSearchResult>) -> Unit = { song, next, _ ->
        onPlayWithQueue(song, next)
    },
    isLoadingMoreSearch: Boolean = false,
    searchReachedEnd: Boolean = false,
    onLoadMoreSearchResults: () -> Unit = {},
    currentPlayingSongUrl: String? = null,
    activePlaybackOrigin: PlaybackOrigin? = null,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    recentSongs: List<YouTubeSearchResult> = emptyList(),
    homeFeed: YouTubeHomeFeed? = null,
    isLoadingHomeFeed: Boolean = false,
    homeFeedError: String? = null,
    onLoadHomeFeed: (Boolean) -> Unit = {},
    onClearRecentSongs: () -> Unit = {},
    onOpenGlobalHistory: () -> Unit = {},
    playlists: List<Playlist> = emptyList(),
    onAddSongToPlaylist: (String, Song) -> Unit = { _, _ -> },
    onCreatePlaylistAndAdd: (String, Song) -> Unit = { _, _ -> },
    savedAlbumUrls: Set<String> = emptySet(),
    onToggleSaveAlbum: (YouTubeAlbumResult) -> Unit = {},
    onAddSongsToPlaylist: (String, List<Song>) -> Unit = { _, _ -> },
    onCreatePlaylistAndAddSongs: (String, List<Song>) -> Unit = { _, _ -> },
    isTabVisible: Boolean = true,
    bottomContentPadding: Dp = 156.dp
) {
    val style = LocalSpatialStyle.current
    val context = LocalContext.current
    var showHistoryDialog by remember { mutableStateOf(false) }
    var songToAddToPlaylist by remember { mutableStateOf<Song?>(null) }
    var showAddAlbumToPlaylist by remember { mutableStateOf(false) }
    var allArtistSongsFilter by remember(viewingArtist?.url, viewingAllArtistSongs) { mutableStateOf("") }

    val searchListState = rememberLazyListState()
    val allArtistAlbumsListState = remember(viewingArtist?.url) { LazyListState() }
    val allArtistSongsListState = remember(viewingArtist?.url) { LazyListState() }
    val coroutineScope = rememberCoroutineScope()

    BackHandler(
        enabled = isTabVisible && (
            viewingAlbum != null ||
                viewingAllArtistAlbums ||
                viewingAllArtistSongs ||
                viewingArtist != null
            )
    ) {
        when {
            viewingAlbum != null -> onCloseAlbum()
            viewingAllArtistAlbums -> onCloseAllArtistAlbums()
            viewingAllArtistSongs -> onCloseAllArtistSongs()
            viewingArtist != null -> onCloseArtist()
        }
    }

    val firstSearchResultUrl = searchResults.firstOrNull()?.url
    LaunchedEffect(foundArtist?.url, firstSearchResultUrl) {
        if (firstSearchResultUrl != null || foundArtist != null) {
            searchListState.scrollToItem(0)
        }
    }

    val shouldLoadMoreSc by remember(searchListState, searchResults.size) {
        derivedStateOf {
            val total = searchListState.layoutInfo.totalItemsCount
            val last = searchListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && searchResults.isNotEmpty() && last >= total - 4
        }
    }

    LaunchedEffect(shouldLoadMoreSc, isLoadingMoreSearch, searchReachedEnd) {
        if (shouldLoadMoreSc && !isLoadingMoreSearch && !searchReachedEnd) {
            onLoadMoreSearchResults()
        }
    }

    LaunchedEffect(isTabVisible, recentSongs.size) {
        if (isTabVisible) {
            onLoadHomeFeed(false)
        }
    }

    val undergroundGenres = remember {
        listOf(
            SoundCloudGenreShortcut("Cloud Rap / Drain", "drain gang cloud rap", Icons.Rounded.Cloud),
            SoundCloudGenreShortcut("Hyperpop", "hyperpop underground", Icons.Rounded.Bolt),
            SoundCloudGenreShortcut("Phonk", "phonk underground drift", Icons.Rounded.Whatshot),
            SoundCloudGenreShortcut("Underground Trap", "underground trap type beat", Icons.Rounded.GraphicEq),
            SoundCloudGenreShortcut("Lo-Fi Beats", "lofi chill beat", Icons.Rounded.Headphones),
            SoundCloudGenreShortcut("House & Garage", "uk garage house mix", Icons.Rounded.AutoAwesome),
            SoundCloudGenreShortcut("Drum & Bass", "liquid drum and bass", Icons.Rounded.Speed),
            SoundCloudGenreShortcut("Ambient", "ambient electronic chill", Icons.Rounded.NightlightRound)
        )
    }

    val extractAndAction: (YouTubeSearchResult, (Song) -> Unit) -> Unit = { item, action ->
        onExtractItem(item, false, "Cargando audio...") { song, _ ->
            action(song)
        }
    }

    val extractAndAddToPlaylist: (YouTubeSearchResult) -> Unit = { item ->
        extractAndAction(item) { song ->
            songToAddToPlaylist = song
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        // --- MODO 1: VISTA DE SET / ÁLBUM ---
        if (viewingAlbum != null) {
            val playableAlbumTracks = remember(albumTracks) {
                albumTracks.filter { it.unavailableReason == null }
            }
            val unavailableCount = albumTracks.size - playableAlbumTracks.size
            val drmCount = remember(albumTracks) { albumTracks.count { it.unavailableReason == "DRM" } }
            val goPlusCount = remember(albumTracks) { albumTracks.count { it.unavailableReason == "Go+" } }
            val regionCount = remember(albumTracks) { albumTracks.count { it.unavailableReason == "Región" } }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpatialPillChip(
                    label = viewingArtist?.name ?: "Búsqueda",
                    icon = Icons.Rounded.ArrowBackIosNew,
                    selected = false,
                    onClick = onCloseAlbum
                )
                SpatialThemePickerButton(
                    selectedTheme = selectedThemeMode,
                    onSelectTheme = onSelectThemeMode
                )
            }

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = bottomContentPadding)
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(164.dp)
                                .shadow(22.dp, RoundedCornerShape(24.dp), spotColor = Color.Black.copy(alpha = 0.7f))
                                .clip(RoundedCornerShape(24.dp))
                                .background(SpatialGlassSurfaceRaised)
                                .border(
                                    1.dp,
                                    Brush.linearGradient(listOf(SpatialBorderLight, SpatialBorderSubtle)),
                                    RoundedCornerShape(24.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Album,
                                contentDescription = null,
                                tint = SpatialTextMuted,
                                modifier = Modifier.size(48.dp)
                            )
                            AsyncImage(
                                model = viewingAlbum.thumbnailUrl,
                                contentDescription = viewingAlbum.title,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Text(
                            text = viewingAlbum.title,
                            style = MaterialTheme.typography.headlineSmall,
                            color = SpatialTextPrimary,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "${viewingAlbum.artist} • ${viewingAlbum.trackCountText}",
                            style = MaterialTheme.typography.bodySmall,
                            color = SpatialTextSecondary
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        SpatialActionButton(
                            text = if (playableAlbumTracks.isNotEmpty() || albumTracks.isEmpty()) {
                                "Reproducir set"
                            } else {
                                "Solo en SoundCloud"
                            },
                            icon = Icons.Rounded.PlayArrow,
                            primary = true,
                            enabled = playableAlbumTracks.isNotEmpty() && !isExtractingStream,
                            modifier = Modifier.fillMaxWidth(0.75f),
                            onClick = {
                                if (playableAlbumTracks.isNotEmpty()) {
                                    val first = playableAlbumTracks.first()
                                    val rest = playableAlbumTracks.drop(1)
                                    onExtractItem(first, false, "Reproduciendo set...") { song, _ ->
                                        onPlayWithQueue(song, rest)
                                    }
                                }
                            }
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        val isAlbumSaved = viewingAlbum.url in savedAlbumUrls
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SpatialPillChip(
                                label = if (isAlbumSaved) "Guardado" else "Guardar",
                                icon = if (isAlbumSaved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkAdd,
                                selected = isAlbumSaved,
                                accentColor = style.accentColor,
                                onClick = { onToggleSaveAlbum(viewingAlbum) }
                            )
                            SpatialPillChip(
                                label = "A playlist",
                                icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                selected = false,
                                enabled = playableAlbumTracks.isNotEmpty(),
                                onClick = { showAddAlbumToPlaylist = true }
                            )
                        }

                        if (unavailableCount > 0 && !isLoadingAlbumTracks) {
                            val note = when {
                                playableAlbumTracks.isEmpty() && drmCount > 0 && goPlusCount == 0 && regionCount == 0 ->
                                    "Estas pistas usan cifrado DRM (FairPlay/Widevine). Gratis en la app oficial de SoundCloud, pero no reproducibles en apps externas."
                                playableAlbumTracks.isEmpty() && goPlusCount > 0 && drmCount == 0 && regionCount == 0 ->
                                    "Todas las pistas de este álbum son exclusivas de SoundCloud Go+ (solo preview de 30 s)."
                                playableAlbumTracks.isEmpty() && regionCount > 0 && drmCount == 0 && goPlusCount == 0 ->
                                    "Estas pistas no están disponibles en tu región."
                                else -> {
                                    val reasons = buildList {
                                        if (drmCount > 0) add("$drmCount DRM")
                                        if (goPlusCount > 0) add("$goPlusCount Go+")
                                        if (regionCount > 0) add("$regionCount región")
                                    }.joinToString(", ")
                                    if (playableAlbumTracks.isEmpty()) {
                                        "Sin pistas reproducibles en apps externas ($reasons)."
                                    } else {
                                        "$unavailableCount pista(s) bloqueada(s) ($reasons); se saltarán automáticamente al reproducir."
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            SpatialGlassSurface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                containerColor = style.menuSurfaceColor.copy(alpha = 0.90f),
                                borderWidth = 0.dp,
                                elevationShadow = 8.dp
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            Brush.horizontalGradient(
                                                colors = listOf(
                                                    style.accentColor.copy(alpha = 0.12f),
                                                    Color(0x1A0B0D14)
                                                )
                                            )
                                        )
                                        .border(
                                            width = 1.dp,
                                            brush = Brush.linearGradient(
                                                colors = listOf(
                                                    style.accentColor.copy(alpha = 0.40f),
                                                    SpatialBorderSubtle
                                                )
                                            ),
                                            shape = RoundedCornerShape(16.dp)
                                        )
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = style.accentColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = note,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SpatialTextPrimary.copy(alpha = 0.92f)
                                        )
                                    }
                                    if (playableAlbumTracks.isEmpty()) {
                                        SpatialPillChip(
                                            label = "Buscar álbum en YouTube",
                                            icon = Icons.Rounded.Search,
                                            selected = true,
                                            accentColor = style.accentColor,
                                            onClick = {
                                                onSearchOnYouTube("${viewingAlbum.artist} ${viewingAlbum.title}")
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (isLoadingAlbumTracks) {
                            Spacer(modifier = Modifier.height(14.dp))
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape),
                                color = style.accentColor,
                                trackColor = Color.White.copy(alpha = 0.14f)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }

                itemsIndexed(
                    items = albumTracks,
                    key = { idx, item -> "sc_alb_${item.url}_$idx" }
                ) { index, item ->
                    val blockedReason = item.unavailableReason
                    SpatialSongRowCard(
                        title = item.title,
                        subtitle = item.uploader.ifBlank { viewingAlbum.artist },
                        artworkUri = item.thumbnailUrl ?: viewingAlbum.thumbnailUrl,
                        isPlaying = currentPlayingSongUrl != null && currentPlayingSongUrl == item.url,
                        leadingIndex = index + 1,
                        trailingBadge = blockedReason ?: item.durationText,
                        modifier = if (blockedReason != null) Modifier.alpha(0.46f) else Modifier,
                        onClick = {
                            if (blockedReason != null) {
                                onSearchOnYouTube("${item.uploader.ifBlank { viewingAlbum.artist }} ${item.title}")
                            } else if (!isExtractingStream) {
                                val previousTracks = albumTracks
                                    .subList(0, index)
                                    .filter { it.unavailableReason == null }
                                val nextTracks = albumTracks
                                    .drop(index + 1)
                                    .filter { it.unavailableReason == null }
                                onExtractItem(item, false, "") { song, _ ->
                                    onPlayAlbumTrackWithQueue(song, nextTracks, previousTracks)
                                }
                            }
                        },
                        trailingContent = if (blockedReason != null) {
                            {
                                SpatialPillChip(
                                    label = "YT",
                                    icon = Icons.Rounded.Search,
                                    selected = false,
                                    accentColor = style.accentColor,
                                    onClick = {
                                        onSearchOnYouTube("${item.uploader.ifBlank { viewingAlbum.artist }} ${item.title}")
                                    }
                                )
                            }
                        } else {
                            null
                        },
                        menuContent = if (blockedReason == null) {
                            { dismissMenu ->
                                SoundCloudTrackMenuItems(
                                    onPlayNextClick = {
                                        dismissMenu()
                                        extractAndAction(item, onPlayNext)
                                    },
                                    onAddToQueueClick = {
                                        dismissMenu()
                                        extractAndAction(item, onAddToQueue)
                                    },
                                    onAddToPlaylistClick = {
                                        dismissMenu()
                                        extractAndAddToPlaylist(item)
                                    }
                                )
                            }
                        } else {
                            null
                        }
                    )
                }
            }
        }
        // --- MODO 2B: TODOS LOS SETS Y ÁLBUMES DEL ARTISTA ---
        else if (viewingArtist != null && viewingAllArtistAlbums) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpatialPillChip(
                    label = viewingArtist.name,
                    icon = Icons.Rounded.ArrowBackIosNew,
                    selected = false,
                    onClick = onCloseAllArtistAlbums
                )
                SpatialThemePickerButton(
                    selectedTheme = selectedThemeMode,
                    onSelectTheme = onSelectThemeMode
                )
            }

            LazyColumn(
                state = allArtistAlbumsListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = bottomContentPadding)
            ) {
                item {
                    Column(modifier = Modifier.padding(horizontal = 2.dp, vertical = 6.dp)) {
                        Text(
                            text = "Sets y Álbumes",
                            style = MaterialTheme.typography.headlineSmall,
                            color = SpatialTextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isLoadingAllArtistAlbums) {
                                "Cargando lanzamientos de SoundCloud..."
                            } else {
                                "${allArtistAlbums.size} sets y álbumes"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = SpatialTextSecondary
                        )
                        if (isLoadingAllArtistAlbums) {
                            Spacer(modifier = Modifier.height(10.dp))
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape),
                                color = style.accentColor,
                                trackColor = Color.White.copy(alpha = 0.14f)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }

                items(
                    items = allArtistAlbums.chunked(2),
                    key = { row -> "sc_all_alb_${row.first().url}" }
                ) { rowItems ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        for (album in rowItems) {
                            val isAlbumActive = activePlaybackOrigin?.kind == PlaybackOriginKind.SOUNDCLOUD_ALBUM &&
                                activePlaybackOrigin.album?.url == album.url
                            SpatialSquareMediaCard(
                                title = album.title,
                                subtitle = album.trackCountText,
                                artworkModel = album.thumbnailUrl,
                                fallbackIcon = Icons.Rounded.Album,
                                isActive = isAlbumActive,
                                modifier = Modifier.weight(1f),
                                onClick = { onOpenAlbum(album) }
                            )
                        }
                        if (rowItems.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        // --- MODO 2C: TODAS LAS CANCIONES DEL ARTISTA ---
        else if (viewingArtist != null && viewingAllArtistSongs) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpatialPillChip(
                    label = viewingArtist.name,
                    icon = Icons.Rounded.ArrowBackIosNew,
                    selected = false,
                    onClick = onCloseAllArtistSongs
                )
                SpatialThemePickerButton(
                    selectedTheme = selectedThemeMode,
                    onSelectTheme = onSelectThemeMode
                )
            }

            val filteredAllSongs = remember(allArtistSongs, allArtistSongsFilter) {
                val q = allArtistSongsFilter.trim()
                if (q.isEmpty()) allArtistSongs
                else allArtistSongs.filter {
                    it.title.contains(q, ignoreCase = true) ||
                        it.uploader.contains(q, ignoreCase = true)
                }
            }

            LazyColumn(
                state = allArtistSongsListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomContentPadding)
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "Todas las pistas",
                            style = MaterialTheme.typography.headlineSmall,
                            color = SpatialTextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isLoadingAllArtistSongs) {
                                "Cargando catálogo completo..."
                            } else if (allArtistSongsFilter.isNotBlank()) {
                                "${filteredAllSongs.size} de ${allArtistSongs.size} pistas"
                            } else {
                                "${allArtistSongs.size} pistas reproducibles"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = SpatialTextSecondary
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        SpatialSearchBar(
                            query = allArtistSongsFilter,
                            onQueryChange = { allArtistSongsFilter = it },
                            placeholder = "Filtrar en ${viewingArtist.name}...",
                            leadingIcon = Icons.Rounded.Search,
                            onSearchAction = {}
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SpatialActionButton(
                                text = "Reproducir",
                                icon = Icons.Rounded.PlayArrow,
                                primary = true,
                                enabled = filteredAllSongs.isNotEmpty() && !isExtractingStream,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (filteredAllSongs.isNotEmpty()) {
                                        val first = filteredAllSongs.first()
                                        val rest = filteredAllSongs.drop(1)
                                        onExtractItem(first, false, "Reproduciendo pistas...") { song, _ ->
                                            onPlayWithQueue(song, rest)
                                        }
                                    }
                                }
                            )
                            SpatialActionButton(
                                text = "Aleatorio",
                                icon = Icons.Rounded.Shuffle,
                                primary = false,
                                enabled = filteredAllSongs.isNotEmpty() && !isExtractingStream,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (filteredAllSongs.isNotEmpty()) {
                                        val shuffled = filteredAllSongs.shuffled()
                                        val first = shuffled.first()
                                        val rest = shuffled.drop(1)
                                        onExtractItem(first, false, "Reproduciendo aleatorio...") { song, _ ->
                                            onPlayWithQueue(song, rest)
                                        }
                                    }
                                }
                            )
                        }
                        if (isLoadingAllArtistSongs) {
                            Spacer(modifier = Modifier.height(12.dp))
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape),
                                color = style.accentColor,
                                trackColor = Color.White.copy(alpha = 0.14f)
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                    }
                }

                if (!isLoadingAllArtistSongs && filteredAllSongs.isEmpty()) {
                    item {
                        Text(
                            text = if (allArtistSongsFilter.isNotBlank()) {
                                "Sin coincidencias para \"$allArtistSongsFilter\"."
                            } else {
                                "No se encontraron pistas para este artista."
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = SpatialTextSecondary,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 20.dp)
                        )
                    }
                }

                itemsIndexed(
                    items = filteredAllSongs,
                    key = { idx, item -> "sc_all_song_${item.url}_$idx" }
                ) { index, item ->
                    SpatialSongRowCard(
                        title = item.title,
                        subtitle = item.uploader,
                        artworkUri = item.thumbnailUrl,
                        isPlaying = false,
                        leadingIndex = index + 1,
                        trailingBadge = item.durationText,
                        modifier = Modifier.padding(horizontal = 14.dp),
                        onClick = {
                            if (!isExtractingStream) {
                                val rest = filteredAllSongs.drop(index + 1)
                                onExtractItem(item, false, "Cargando audio...") { song, _ ->
                                    onPlayWithQueue(song, rest)
                                }
                            }
                        },
                        menuContent = { dismissMenu ->
                            SoundCloudTrackMenuItems(
                                onPlayNextClick = {
                                    dismissMenu()
                                    extractAndAction(item, onPlayNext)
                                },
                                onAddToQueueClick = {
                                    dismissMenu()
                                    extractAndAction(item, onAddToQueue)
                                },
                                onAddToPlaylistClick = {
                                    dismissMenu()
                                    extractAndAddToPlaylist(item)
                                }
                            )
                        }
                    )
                }
            }
        }
        // --- MODO 2: PERFIL DEL ARTISTA ---
        else if (viewingArtist != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpatialPillChip(
                    label = "Búsqueda",
                    icon = Icons.Rounded.ArrowBackIosNew,
                    selected = false,
                    onClick = onCloseArtist
                )
                SpatialThemePickerButton(
                    selectedTheme = selectedThemeMode,
                    onSelectTheme = onSelectThemeMode
                )
            }

            LazyColumn(
                state = allArtistSongsListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = bottomContentPadding)
            ) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(116.dp)
                                .shadow(20.dp, CircleShape, spotColor = Color.Black.copy(alpha = 0.7f))
                                .clip(CircleShape)
                                .background(SpatialGlassSurfaceRaised)
                                .border(
                                    1.5.dp,
                                    Brush.linearGradient(listOf(SpatialBorderLight, SpatialBorderSubtle)),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Person,
                                contentDescription = null,
                                tint = SpatialTextMuted,
                                modifier = Modifier.size(44.dp)
                            )
                            AsyncImage(
                                model = viewingArtist.thumbnailUrl,
                                contentDescription = viewingArtist.name,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = viewingArtist.name,
                            style = MaterialTheme.typography.headlineMedium,
                            color = SpatialTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        SpatialGlassSurface(
                            shape = CircleShape,
                            containerColor = SpatialGlassSurfaceRaised
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Verified,
                                    contentDescription = null,
                                    tint = style.accentColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = "Perfil • SoundCloud",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SpatialTextSecondary
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            SpatialActionButton(
                                text = "Populares",
                                icon = Icons.Rounded.PlayArrow,
                                primary = true,
                                enabled = artistTracks.isNotEmpty() && !isExtractingStream,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (artistTracks.isNotEmpty()) {
                                        val first = artistTracks.first()
                                        val rest = artistTracks.drop(1)
                                        onExtractItem(first, false, "Reproduciendo pistas...") { song, _ ->
                                            onPlayWithQueue(song, rest)
                                        }
                                    }
                                }
                            )
                            SpatialActionButton(
                                text = "Aleatorio",
                                icon = Icons.Rounded.Shuffle,
                                primary = false,
                                enabled = artistTracks.isNotEmpty() && !isExtractingStream,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    if (artistTracks.isNotEmpty()) {
                                        val shuffled = artistTracks.shuffled()
                                        val first = shuffled.first()
                                        val rest = shuffled.drop(1)
                                        onExtractItem(first, false, "Reproduciendo aleatorio...") { song, _ ->
                                            onPlayWithQueue(song, rest)
                                        }
                                    }
                                }
                            )
                        }

                        if (isLoadingArtistDetails) {
                            Spacer(modifier = Modifier.height(12.dp))
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(CircleShape),
                                color = style.accentColor,
                                trackColor = Color.White.copy(alpha = 0.14f)
                            )
                        }
                        artistNewRelease?.let { latest ->
                            Spacer(modifier = Modifier.height(14.dp))
                            ArtistNewReleaseBanner(
                                badgeTitle = latest.badgeTitle,
                                releaseTitle = latest.title,
                                thumbnailUrl = latest.thumbnailUrl,
                                onClick = {
                                    when {
                                        latest.targetAlbum != null -> onOpenAlbum(latest.targetAlbum)
                                        latest.targetSong != null && !isExtractingStream -> {
                                            onExtractItem(latest.targetSong, true, "Cargando nuevo lanzamiento...") { song, related ->
                                                onPlayWithQueue(song, related)
                                            }
                                        }
                                    }
                                }
                            )
                        }
                    }
                }

                if (artistAlbums.isNotEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 12.dp, bottom = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Álbumes y EPs",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = SpatialTextPrimary
                                )
                                TextButton(onClick = onOpenAllArtistAlbums) {
                                    Text(
                                        text = "Mostrar más",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = style.accentColor
                                    )
                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = "Ver todos los lanzamientos",
                                        tint = style.accentColor,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(artistAlbums.take(12), key = { "sc_alb_card_${it.url}" }) { album ->
                                    val isAlbumActive = activePlaybackOrigin?.kind == PlaybackOriginKind.SOUNDCLOUD_ALBUM &&
                                        activePlaybackOrigin.album?.url == album.url
                                    SpatialSquareMediaCard(
                                        title = album.title,
                                        subtitle = album.trackCountText,
                                        artworkModel = album.thumbnailUrl,
                                        fallbackIcon = Icons.Rounded.Album,
                                        isActive = isAlbumActive,
                                        modifier = Modifier.width(142.dp),
                                        onClick = { onOpenAlbum(album) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (artistTracks.isNotEmpty()) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 8.dp, top = 14.dp, bottom = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Canciones",
                                style = MaterialTheme.typography.titleLarge,
                                color = SpatialTextPrimary
                            )
                            TextButton(onClick = onOpenAllArtistSongs) {
                                Text(
                                    text = "Mostrar más",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = style.accentColor
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = "Ver todas las canciones",
                                    tint = style.accentColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }

                    itemsIndexed(
                        items = artistTracks,
                        key = { idx, item -> "sc_art_${item.url}_$idx" }
                    ) { index, item ->
                        SpatialSongRowCard(
                            title = item.title,
                            subtitle = item.uploader,
                            artworkUri = item.thumbnailUrl,
                            isPlaying = false,
                            leadingIndex = index + 1,
                            trailingBadge = item.durationText,
                            modifier = Modifier.padding(horizontal = 14.dp),
                            onClick = {
                                if (!isExtractingStream) {
                                    onExtractItem(item, true, "Cargando audio...") { song, related ->
                                        onPlayWithQueue(song, related)
                                    }
                                }
                            },
                            menuContent = { dismissMenu ->
                                SoundCloudTrackMenuItems(
                                    onPlayNextClick = {
                                        dismissMenu()
                                        extractAndAction(item, onPlayNext)
                                    },
                                    onAddToQueueClick = {
                                        dismissMenu()
                                        extractAndAction(item, onAddToQueue)
                                    },
                                    onAddToPlaylistClick = {
                                        dismissMenu()
                                        extractAndAddToPlaylist(item)
                                    }
                                )
                            }
                        )
                    }
                }

                if (artistPlaylists.isNotEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 18.dp, bottom = 4.dp)
                        ) {
                            Text(
                                text = "Listas y sets",
                                style = MaterialTheme.typography.titleLarge,
                                color = SpatialTextPrimary,
                                modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 8.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(artistPlaylists, key = { "sc_art_pl_${it.url}" }) { playlist ->
                                    SpatialSquareMediaCard(
                                        title = playlist.title,
                                        subtitle = playlist.trackCountText,
                                        artworkModel = playlist.thumbnailUrl,
                                        fallbackIcon = Icons.Rounded.Album,
                                        modifier = Modifier.width(142.dp),
                                        onClick = { onOpenAlbum(playlist) }
                                    )
                                }
                            }
                        }
                    }
                }

                if (artistRepostPlaylists.isNotEmpty() || artistRepostTracks.isNotEmpty()) {
                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 18.dp, top = 20.dp, bottom = 6.dp)
                        ) {
                            Text(
                                text = "Reposts",
                                style = MaterialTheme.typography.titleLarge,
                                color = SpatialTextPrimary
                            )
                            Text(
                                text = "Sets y pistas republicadas por ${viewingArtist.name}",
                                style = MaterialTheme.typography.bodySmall,
                                color = SpatialTextMuted
                            )
                        }
                    }

                    if (artistRepostPlaylists.isNotEmpty()) {
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                items(artistRepostPlaylists, key = { "sc_rep_pl_${it.url}" }) { repPlaylist ->
                                    SpatialSquareMediaCard(
                                        title = repPlaylist.title,
                                        subtitle = "${repPlaylist.artist} • ${repPlaylist.trackCountText}",
                                        artworkModel = repPlaylist.thumbnailUrl,
                                        fallbackIcon = Icons.Rounded.Album,
                                        modifier = Modifier.width(142.dp),
                                        onClick = { onOpenAlbum(repPlaylist) }
                                    )
                                }
                            }
                        }
                    }

                    itemsIndexed(
                        items = artistRepostTracks,
                        key = { idx, item -> "sc_rep_tr_${item.url}_$idx" }
                    ) { _, item ->
                        SpatialSongRowCard(
                            title = item.title,
                            subtitle = item.uploader,
                            artworkUri = item.thumbnailUrl,
                            isPlaying = false,
                            trailingBadge = item.durationText,
                            modifier = Modifier.padding(horizontal = 14.dp),
                            onClick = {
                                if (!isExtractingStream) {
                                    onExtractItem(item, true, "Cargando repost...") { song, related ->
                                        onPlayWithQueue(song, related)
                                    }
                                }
                            },
                            menuContent = { dismissMenu ->
                                SoundCloudTrackMenuItems(
                                    onPlayNextClick = {
                                        dismissMenu()
                                        extractAndAction(item, onPlayNext)
                                    },
                                    onAddToQueueClick = {
                                        dismissMenu()
                                        extractAndAction(item, onAddToQueue)
                                    },
                                    onAddToPlaylistClick = {
                                        dismissMenu()
                                        extractAndAddToPlaylist(item)
                                    }
                                )
                            }
                        )
                    }
                    if (hasMoreReposts || isLoadingMoreReposts) {
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                SpatialPillChip(
                                    label = if (isLoadingMoreReposts) "Cargando más..." else "Mostrar más reposts",
                                    icon = Icons.Rounded.ChevronRight,
                                    selected = false,
                                    enabled = !isLoadingMoreReposts,
                                    accentColor = style.accentColor,
                                    onClick = onLoadMoreReposts
                                )
                            }
                        }
                    }
                }

                if (artistRelatedArtists.isNotEmpty()) {
                    item {
                        Text(
                            text = "A los fans también les gusta",
                            style = MaterialTheme.typography.titleLarge,
                            color = SpatialTextPrimary,
                            modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 22.dp, bottom = 10.dp)
                        )
                    }
                    item {
                        SoundCloudArtistCardRow(
                            artists = artistRelatedArtists,
                            keyPrefix = "sc_art_rel",
                            onOpenArtist = onOpenArtist
                        )
                    }
                }
            }
        }
        // --- MODO 3: BUSCADOR, RECIENTES Y FEED PERSONALIZADO ---
        else {
            SpatialSectionHeader(
                eyebrow = "Underground & Indie",
                title = "SoundCloud",
                subtitle = "Pistas completas, sets y ondas reales",
                actions = {
                    SpatialGlassIconButton(
                        onClick = onOpenGlobalHistory,
                        icon = Icons.Rounded.History,
                        contentDescription = "Historial global",
                        size = 40.dp,
                        iconSize = 19.dp
                    )
                    SpatialThemePickerButton(
                        selectedTheme = selectedThemeMode,
                        onSelectTheme = onSelectThemeMode
                    )
                }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                SpatialSearchBar(
                    query = scQuery,
                    onQueryChange = onScQueryChange,
                    placeholder = "Canción, artista o set de SoundCloud...",
                    leadingIcon = Icons.Rounded.Search,
                    onSearchAction = onPerformSearchOrExtract,
                    modifier = Modifier.weight(1f)
                )

                val canBack = canGoBackSearch && !isSearching
                SpatialGlassIconButton(
                    onClick = onGoBackSearch,
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Retroceder en SoundCloud",
                    size = 44.dp,
                    iconSize = 19.dp,
                    enabled = canBack,
                    tint = if (canBack) SpatialTextPrimary else SpatialTextMuted.copy(alpha = 0.45f)
                )

                val canSearch = scQuery.isNotBlank() && !isSearching && !isExtractingStream
                SpatialGlassIconButton(
                    onClick = onPerformSearchOrExtract,
                    icon = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = "Buscar en SoundCloud",
                    size = 44.dp,
                    iconSize = 20.dp,
                    selected = canSearch,
                    enabled = canSearch,
                    tint = if (canSearch) SpatialObsidian else SpatialTextMuted,
                    containerColor = if (canSearch) SpatialFrostWhite else SpatialGlassSurfaceRaised
                )
            }

            if (isSearching || isExtractingStream) {
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 6.dp)
                        .clip(CircleShape),
                    color = style.accentColor,
                    trackColor = Color.White.copy(alpha = 0.14f)
                )
            }

            if (searchResults.isEmpty() && foundArtist == null && !isSearching) {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 6.dp, bottom = bottomContentPadding)
                ) {
                    searchError?.let { errorText ->
                        item {
                            SpatialGlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                shape = RoundedCornerShape(22.dp),
                                containerColor = SpatialDangerContainer,
                                accentColor = SpatialDanger,
                                selected = true
                            ) {
                                Column(modifier = Modifier.padding(16.dp)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.ErrorOutline,
                                            contentDescription = null,
                                            tint = SpatialDanger,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = errorText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = SpatialTextPrimary
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        SpatialPillChip(
                                            label = "Reintentar",
                                            icon = Icons.Rounded.Refresh,
                                            selected = false,
                                            enabled = scQuery.isNotBlank() && !isSearching && !isExtractingStream,
                                            onClick = onPerformSearchOrExtract
                                        )
                                        TextButton(onClick = onDismissSearchError) {
                                            Text("Cerrar", color = SpatialTextSecondary)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (recentSongs.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 12.dp, top = 10.dp, bottom = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = SpatialTextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = "Escuchadas recientemente",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = SpatialTextPrimary
                                    )
                                }
                                TextButton(onClick = onClearRecentSongs) {
                                    Text(
                                        text = "Borrar",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = SpatialTextMuted
                                    )
                                }
                            }
                        }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(recentSongs, key = { "sc_rec_${it.url}" }) { songItem ->
                                    SpatialSquareMediaCard(
                                        title = songItem.title,
                                        subtitle = songItem.uploader,
                                        artworkModel = songItem.thumbnailUrl,
                                        modifier = Modifier.width(138.dp),
                                        onClick = {
                                            if (!isExtractingStream) {
                                                onExtractItem(songItem, true, "Cargando audio...") { song, related ->
                                                    onPlayWithQueue(song, related)
                                                }
                                            }
                                        },
                                        overlayBadge = {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(8.dp)
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(style.dockSurfaceColor)
                                                    .border(1.dp, SpatialBorderSubtle, CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayArrow,
                                                    contentDescription = null,
                                                    tint = SpatialFrostWhite,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    // --- FEED PERSONALIZADO SOUNDCLOUD ---
                    val hasFeedContent = homeFeed != null && !homeFeed.isEmpty
                    if (hasFeedContent || isLoadingHomeFeed || homeFeedError != null) {
                        item {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 14.dp, top = 16.dp, bottom = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = style.accentColor,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Para ti",
                                            style = MaterialTheme.typography.titleLarge,
                                            color = SpatialTextPrimary
                                        )
                                    }
                                    Text(
                                        text = if (isLoadingHomeFeed) {
                                            "Buscando joyas underground según lo que escuchas..."
                                        } else {
                                            "Recomendaciones locales + SoundCloud"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SpatialTextMuted
                                    )
                                }
                                SpatialGlassIconButton(
                                    onClick = { onLoadHomeFeed(true) },
                                    icon = Icons.Rounded.Refresh,
                                    contentDescription = "Actualizar recomendaciones",
                                    size = 38.dp,
                                    iconSize = 18.dp,
                                    enabled = !isLoadingHomeFeed,
                                    tint = if (isLoadingHomeFeed) SpatialTextMuted else style.accentColor
                                )
                            }
                        }

                        if (isLoadingHomeFeed) {
                            item {
                                LinearProgressIndicator(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 18.dp, vertical = 6.dp)
                                        .clip(CircleShape),
                                    color = style.accentColor,
                                    trackColor = Color.White.copy(alpha = 0.14f)
                                )
                            }
                        }

                        if (!hasFeedContent && !isLoadingHomeFeed && homeFeedError != null) {
                            item {
                                SpatialGlassSurface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 8.dp),
                                    shape = RoundedCornerShape(18.dp),
                                    containerColor = SpatialGlassSurfaceRaised
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = homeFeedError,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = SpatialTextSecondary,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = { onLoadHomeFeed(true) }) {
                                            Text("Reintentar", color = style.accentColor)
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (homeFeed != null && homeFeed.quickPicks.isNotEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 6.dp)
                            ) {
                                Text(
                                    text = "Selección rápida",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = SpatialTextPrimary
                                )
                                Text(
                                    text = "Pistas similares a tus favoritas de SoundCloud",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SpatialTextMuted
                                )
                            }
                        }
                        item {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                items(homeFeed.quickPicks, key = { "sc_qp_${it.url}" }) { songItem ->
                                    SpatialSquareMediaCard(
                                        title = songItem.title,
                                        subtitle = songItem.uploader,
                                        artworkModel = songItem.thumbnailUrl,
                                        modifier = Modifier.width(138.dp),
                                        onClick = {
                                            if (!isExtractingStream) {
                                                onExtractItem(songItem, true, "Iniciando radio...") { song, related ->
                                                    onPlayWithQueue(song, related)
                                                }
                                            }
                                        },
                                        overlayBadge = {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .padding(8.dp)
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(style.dockSurfaceColor)
                                                    .border(1.dp, SpatialBorderSubtle, CircleShape),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.PlayArrow,
                                                    contentDescription = null,
                                                    tint = SpatialFrostWhite,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }

                    if (homeFeed != null &&
                        !homeFeed.becauseArtistName.isNullOrBlank() &&
                        (homeFeed.becauseArtistSongs.isNotEmpty() || homeFeed.relatedArtists.isNotEmpty())
                    ) {
                        val seedLabel = homeFeed.becauseArtistName
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 6.dp)
                            ) {
                                Text(
                                    text = "Porque escuchaste a $seedLabel",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = SpatialTextPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Nuevos artistas con estilo similar • sin $seedLabel",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = style.accentColor.copy(alpha = 0.9f)
                                )
                            }
                        }

                        if (homeFeed.becauseArtistSongs.isNotEmpty()) {
                            item {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    items(homeFeed.becauseArtistSongs, key = { "sc_bc_${it.url}" }) { songItem ->
                                        SpatialSquareMediaCard(
                                            title = songItem.title,
                                            subtitle = songItem.uploader,
                                            artworkModel = songItem.thumbnailUrl,
                                            modifier = Modifier.width(138.dp),
                                            onClick = {
                                                if (!isExtractingStream) {
                                                    onExtractItem(songItem, true, "Cargando descubrimiento...") { song, related ->
                                                        onPlayWithQueue(song, related)
                                                    }
                                                }
                                            },
                                            overlayBadge = {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .padding(8.dp)
                                                        .size(30.dp)
                                                        .clip(CircleShape)
                                                        .background(style.dockSurfaceColor)
                                                        .border(1.dp, SpatialBorderSubtle, CircleShape),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.PlayArrow,
                                                        contentDescription = null,
                                                        tint = SpatialFrostWhite,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        if (homeFeed.relatedArtists.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Artistas similares para descubrir",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = SpatialTextSecondary,
                                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp, bottom = 6.dp)
                                )
                            }
                            item {
                                SoundCloudArtistCardRow(
                                    artists = homeFeed.relatedArtists,
                                    keyPrefix = "sc_rel",
                                    onOpenArtist = onOpenArtist
                                )
                            }
                        }
                    }

                    if (homeFeed != null && homeFeed.moreForYou.isNotEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 6.dp)
                            ) {
                                Text(
                                    text = "Basado en tus gustos",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = SpatialTextPrimary
                                )
                                Text(
                                    text = "Descubrimientos variados de la escena underground",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = SpatialTextMuted
                                )
                            }
                        }
                        itemsIndexed(
                            items = homeFeed.moreForYou,
                            key = { idx, item -> "sc_mfy_${item.url}_$idx" }
                        ) { _, songItem ->
                            SpatialSongRowCard(
                                title = songItem.title,
                                subtitle = songItem.uploader,
                                artworkUri = songItem.thumbnailUrl,
                                isPlaying = false,
                                trailingBadge = songItem.durationText,
                                modifier = Modifier.padding(horizontal = 14.dp),
                                onClick = {
                                    if (!isExtractingStream) {
                                        onExtractItem(songItem, true, "Cargando audio...") { song, related ->
                                            onPlayWithQueue(song, related)
                                        }
                                    }
                                },
                                menuContent = { dismissMenu ->
                                    SoundCloudTrackMenuItems(
                                        onPlayNextClick = {
                                            dismissMenu()
                                            extractAndAction(songItem, onPlayNext)
                                        },
                                        onAddToQueueClick = {
                                            dismissMenu()
                                            extractAndAction(songItem, onAddToQueue)
                                        },
                                        onAddToPlaylistClick = {
                                            dismissMenu()
                                            extractAndAddToPlaylist(songItem)
                                        }
                                    )
                                }
                            )
                        }
                    }

                    item {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 8.dp)
                        ) {
                            Text(
                                text = "Explorar escena underground",
                                style = MaterialTheme.typography.titleMedium,
                                color = SpatialTextPrimary
                            )
                            Text(
                                text = "Toca un género para encontrar pistas completas al instante",
                                style = MaterialTheme.typography.bodySmall,
                                color = SpatialTextMuted
                            )
                        }
                    }

                    item {
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(undergroundGenres) { genre ->
                                SpatialPillChip(
                                    label = genre.label,
                                    icon = genre.icon,
                                    selected = false,
                                    onClick = {
                                        onScQueryChange(genre.query)
                                        onPerformSearchOrExtract()
                                    }
                                )
                            }
                        }
                    }

                    item {
                        SpatialGlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 20.dp),
                            shape = RoundedCornerShape(22.dp),
                            containerColor = SpatialGlassSurfaceRaised
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                SpatialGlassSurface(
                                    modifier = Modifier.size(40.dp),
                                    shape = CircleShape,
                                    containerColor = SpatialGlassSurfaceRaised
                                ) {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Rounded.GraphicEq,
                                            contentDescription = null,
                                            tint = style.accentColor,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Audio HLS 160k + Onda Real",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = SpatialTextPrimary
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "Pistas filtradas sin previews de 30 s ni DRM, y cada canción muestra su forma de onda real en el reproductor.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SpatialTextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            } else {
                val showScrollToTop by remember(searchListState) {
                    derivedStateOf { searchListState.firstVisibleItemIndex > 2 }
                }
                Box(modifier = Modifier.fillMaxSize()) {
                    LazyColumn(
                        state = searchListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(start = 14.dp, end = 22.dp, top = 6.dp, bottom = bottomContentPadding)
                    ) {
                    foundArtist?.let { artistResult ->
                        item {
                            SpatialGlassSurface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                shape = RoundedCornerShape(20.dp),
                                containerColor = SpatialGlassSurfaceRaised,
                                selected = true,
                                accentColor = style.accentColor,
                                onClick = { onOpenArtist(artistResult) }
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
                                            .background(Color(0xFF1C1F2B))
                                            .border(1.dp, SpatialBorderSubtle, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Person,
                                            contentDescription = null,
                                            tint = SpatialTextMuted,
                                            modifier = Modifier.size(26.dp)
                                        )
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
                                            color = SpatialTextPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Spacer(modifier = Modifier.height(2.dp))
                                        Text(
                                            text = "Artista en SoundCloud • Ver pistas y sets",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = style.accentColor
                                        )
                                    }

                                    Icon(
                                        imageVector = Icons.Rounded.ChevronRight,
                                        contentDescription = "Abrir artista",
                                        tint = style.accentColor,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }

                            Text(
                                text = "Pistas",
                                style = MaterialTheme.typography.titleMedium,
                                color = SpatialTextPrimary,
                                modifier = Modifier.padding(start = 4.dp, top = 10.dp, bottom = 6.dp)
                            )
                        }
                    }

                    itemsIndexed(
                        items = searchResults,
                        key = { idx, item -> "sc_sr_${item.url}_$idx" }
                    ) { _, item ->
                        var menuExpanded by remember { mutableStateOf(false) }
                        val isRowPlaying = currentPlayingSongUrl != null && currentPlayingSongUrl == item.url

                        SpatialGlassSurface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.5.dp)
                                .spatialOuterGlow(
                                    enabled = isRowPlaying,
                                    color = style.accentColor,
                                    cornerRadius = 18.dp,
                                    spread = 2.8.dp
                                ),
                            shape = RoundedCornerShape(18.dp),
                            containerColor = if (isRowPlaying) SpatialGlassSurfaceRaised.copy(alpha = 0.10f) else SpatialGlassSurfaceRaised.copy(alpha = 0.08f),
                            selected = isRowPlaying,
                            accentColor = style.accentColor,
                            borderWidth = if (isRowPlaying) 1.25.dp else 1.dp,
                            enabled = !isExtractingStream,
                            onClick = {
                                onExtractItem(item, true, "") { song, related ->
                                    onPlayWithQueue(song, related)
                                }
                            }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(52.dp)
                                        .clip(RoundedCornerShape(11.dp))
                                        .background(Color(0xFF1A1D27)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = item.thumbnailUrl,
                                        contentDescription = item.title,
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = ContentScale.Crop
                                    )
                                    if (item.durationText.isNotEmpty()) {
                                        Surface(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(2.dp),
                                            color = SpatialGlassRecessed,
                                            shape = CircleShape
                                        ) {
                                            Text(
                                                text = item.durationText,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = SpatialFrostWhite,
                                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = SpatialTextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = item.uploader,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = SpatialTextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                Box {
                                    IconButton(onClick = { menuExpanded = true }) {
                                        Icon(
                                            imageVector = Icons.Rounded.MoreVert,
                                            contentDescription = "Opciones",
                                            tint = SpatialTextSecondary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    SpatialDropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false }
                                    ) {
                                        SoundCloudTrackMenuItems(
                                            onPlayNextClick = {
                                                menuExpanded = false
                                                extractAndAction(item, onPlayNext)
                                            },
                                            onAddToQueueClick = {
                                                menuExpanded = false
                                                extractAndAction(item, onAddToQueue)
                                            },
                                            onAddToPlaylistClick = {
                                                menuExpanded = false
                                                extractAndAddToPlaylist(item)
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (isLoadingMoreSearch) {
                        item(key = "sc_search_loading_more") {
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 14.dp)
                                    .clip(CircleShape),
                                color = style.accentColor,
                                trackColor = Color.White.copy(alpha = 0.14f)
                            )
                        }
                    } else if (searchReachedEnd && searchResults.isNotEmpty()) {
                        item(key = "sc_search_end") {
                            Text(
                                text = "No se encontraron más resultados",
                                style = MaterialTheme.typography.bodySmall,
                                color = SpatialTextMuted,
                                textAlign = TextAlign.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp)
                            )
                        }
                    }
                    }

                    SpatialRightScrollbar(
                        listState = searchListState,
                        itemCount = searchResults.size + (if (foundArtist != null) 1 else 0),
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .padding(top = 8.dp, bottom = bottomContentPadding + 8.dp, end = 2.dp)
                    )

                    SpatialScrollToTopButton(
                        visible = showScrollToTop,
                        onClick = {
                            coroutineScope.launch {
                                searchListState.animateScrollToItem(0)
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = bottomContentPadding + 10.dp)
                    )
                }
            }
        }
    }

    if (showHistoryDialog) {
        SpatialDialog(
            onDismissRequest = { showHistoryDialog = false },
            title = "Historial de SoundCloud",
            subtitle = if (recentSongs.isEmpty()) "Sin reproducciones recientes" else "${recentSongs.size} pistas escuchadas",
            icon = Icons.Rounded.History,
            content = {
                if (recentSongs.isEmpty()) {
                    Text(
                        text = "Las pistas que escuches en SoundCloud aparecerán aquí para volver a reproducirlas rápido.",
                        style = MaterialTheme.typography.bodySmall,
                        color = SpatialTextSecondary
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(recentSongs, key = { "sc_dlg_hist_${it.url}" }) { item ->
                            SpatialSongRowCard(
                                title = item.title,
                                subtitle = item.uploader,
                                artworkUri = item.thumbnailUrl,
                                isPlaying = false,
                                onClick = {
                                    if (!isExtractingStream) {
                                        showHistoryDialog = false
                                        onExtractItem(item, true, "Cargando audio...") { song, related ->
                                            onPlayWithQueue(song, related)
                                        }
                                    }
                                },
                                menuContent = { dismissMenu ->
                                    SoundCloudTrackMenuItems(
                                        onPlayNextClick = {
                                            dismissMenu()
                                            extractAndAction(item, onPlayNext)
                                        },
                                        onAddToQueueClick = {
                                            dismissMenu()
                                            extractAndAction(item, onAddToQueue)
                                        },
                                        onAddToPlaylistClick = {
                                            dismissMenu()
                                            extractAndAddToPlaylist(item)
                                        }
                                    )
                                }
                            )
                        }
                    }
                }
            },
            actions = {
                if (recentSongs.isNotEmpty()) {
                    TextButton(onClick = onClearRecentSongs) {
                        Text("Limpiar", color = SpatialTextMuted)
                    }
                }
                TextButton(onClick = { showHistoryDialog = false }) {
                    Text("Cerrar", color = SpatialTextSecondary)
                }
            }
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

    if (showAddAlbumToPlaylist && viewingAlbum != null) {
        val playableSongs = remember(albumTracks) {
            albumTracks.filter { it.unavailableReason == null }.map { it.toSong() }
        }
        if (playableSongs.isNotEmpty()) {
            AddAlbumToPlaylistDialog(
                albumTitle = viewingAlbum.title,
                songs = playableSongs,
                playlists = playlists,
                onDismiss = { showAddAlbumToPlaylist = false },
                onAddSongsToPlaylist = onAddSongsToPlaylist,
                onCreatePlaylistAndAddSongs = onCreatePlaylistAndAddSongs
            )
        }
    }
}

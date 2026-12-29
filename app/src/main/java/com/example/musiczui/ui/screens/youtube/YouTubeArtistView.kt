package com.example.musiczui.ui.screens.youtube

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.musiczui.model.ArtistNewRelease
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.components.ArtistNewReleaseBanner
import com.example.musiczui.ui.components.SpatialActionButton
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.components.SpatialSongRowCard
import com.example.musiczui.ui.components.SpatialSquareMediaCard
import com.example.musiczui.ui.components.SpatialThemePickerButton
import com.example.musiczui.ui.screens.discovery.DiscoveryTrackMenuItems
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderLight
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.ui.theme.SpatialThemeMode

@Composable
internal fun YouTubeArtistView(
    viewingArtist: YouTubeArtistResult,
    artistTracks: List<YouTubeSearchResult>,
    artistAlbums: List<YouTubeAlbumResult>,
    artistSingles: List<YouTubeAlbumResult>,
    artistNewRelease: ArtistNewRelease?,
    isLoadingArtistDetails: Boolean,
    isExtractingStream: Boolean,
    activePlaybackOrigin: PlaybackOrigin?,
    selectedThemeMode: SpatialThemeMode,
    bottomContentPadding: Dp,
    onSelectThemeMode: (SpatialThemeMode) -> Unit,
    onCloseArtist: () -> Unit,
    onOpenAllArtistAlbums: () -> Unit,
    onOpenAllArtistSongs: () -> Unit,
    onOpenAlbum: (YouTubeAlbumResult) -> Unit,
    onExtractItem: (YouTubeSearchResult, Boolean, String, (Song, List<YouTubeSearchResult>) -> Unit) -> Unit,
    onPlayYouTubeWithQueue: (Song, List<YouTubeSearchResult>) -> Unit,
    onPlayNext: (YouTubeSearchResult) -> Unit,
    onAddToQueue: (YouTubeSearchResult) -> Unit,
    onAddToPlaylist: (YouTubeSearchResult) -> Unit
) {
    val style = LocalSpatialStyle.current
    val listState = remember(viewingArtist.url) { LazyListState() }
    val previewReleases = remember(artistAlbums, artistSingles) {
        (artistAlbums + artistSingles).distinctBy { it.url }.take(12)
    }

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
        state = listState,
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
                            text = "Artista oficial • YouTube Music",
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
                                onExtractItem(first, false, "Reproduciendo canciones...") { song, _ ->
                                    onPlayYouTubeWithQueue(song, rest)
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
                                    onPlayYouTubeWithQueue(song, rest)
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
                                        onPlayYouTubeWithQueue(song, related)
                                    }
                                }
                            }
                        }
                    )
                }
            }
        }

        if (previewReleases.isNotEmpty()) {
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
                                contentDescription = "Ver todos los álbumes y EPs",
                                tint = style.accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        items(previewReleases, key = { "alb_card_${it.url}" }) { album ->
                            val isAlbumActive = activePlaybackOrigin?.kind == PlaybackOriginKind.YOUTUBE_ALBUM &&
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
                        text = "Canciones populares",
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
                key = { idx, item -> "art_${item.url}_$idx" }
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
                                onPlayYouTubeWithQueue(song, related)
                            }
                        }
                    },
                    menuContent = { dismissMenu ->
                        DiscoveryTrackMenuItems(
                            onPlayNextClick = {
                                dismissMenu()
                                onPlayNext(item)
                            },
                            onAddToQueueClick = {
                                dismissMenu()
                                onAddToQueue(item)
                            },
                            onAddToPlaylistClick = {
                                dismissMenu()
                                onAddToPlaylist(item)
                            }
                        )
                    }
                )
            }
        }
    }
}

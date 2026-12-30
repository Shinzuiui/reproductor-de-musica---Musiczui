package com.example.musiczui.ui.screens.discovery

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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowBackIosNew
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.components.SpatialActionButton
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.components.SpatialSongRowCard
import com.example.musiczui.ui.components.SpatialThemePickerButton
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderLight
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.ui.theme.SpatialThemeMode

@Composable
fun DiscoveryAlbumDetailView(
    viewingAlbum: YouTubeAlbumResult,
    viewingArtistName: String?,
    albumTracks: List<YouTubeSearchResult>,
    isLoadingAlbumTracks: Boolean,
    isExtractingStream: Boolean,
    currentPlayingSongUrl: String?,
    isAlbumSaved: Boolean,
    selectedThemeMode: SpatialThemeMode,
    bottomContentPadding: Dp,
    onSelectThemeMode: (SpatialThemeMode) -> Unit,
    onCloseAlbum: () -> Unit,
    onToggleSaveAlbum: (YouTubeAlbumResult) -> Unit,
    onOpenAddAlbumToPlaylist: () -> Unit,
    onExtractItem: (YouTubeSearchResult, Boolean, String, (Song, List<YouTubeSearchResult>) -> Unit) -> Unit,
    onPlayWithQueue: (Song, List<YouTubeSearchResult>) -> Unit,
    onPlayAlbumTrackWithQueue: (Song, List<YouTubeSearchResult>, List<YouTubeSearchResult>) -> Unit,
    onPlayNext: (YouTubeSearchResult) -> Unit,
    onAddToQueue: (YouTubeSearchResult) -> Unit,
    onAddToPlaylist: (YouTubeSearchResult) -> Unit,
    playButtonText: String = "Reproducir álbum",
    unavailableOnlyButtonText: String = "Solo en SoundCloud",
    playLoadingMessage: String = "Reproduciendo álbum...",
    trackKeyPrefix: String = "alb",
    useTrackUploaderAsSubtitle: Boolean = false,
    onSearchUnavailableOnYouTube: ((String) -> Unit)? = null
) {
    val style = LocalSpatialStyle.current
    val supportsUnavailableBanner = onSearchUnavailableOnYouTube != null
    val playableAlbumTracks = remember(albumTracks, supportsUnavailableBanner) {
        if (supportsUnavailableBanner) albumTracks.filter { it.unavailableReason == null } else albumTracks
    }
    val unavailableCount = albumTracks.size - playableAlbumTracks.size
    val drmCount = remember(albumTracks, supportsUnavailableBanner) {
        if (supportsUnavailableBanner) albumTracks.count { it.unavailableReason == "DRM" } else 0
    }
    val goPlusCount = remember(albumTracks, supportsUnavailableBanner) {
        if (supportsUnavailableBanner) albumTracks.count { it.unavailableReason == "Go+" } else 0
    }
    val regionCount = remember(albumTracks, supportsUnavailableBanner) {
        if (supportsUnavailableBanner) albumTracks.count { it.unavailableReason == "Región" } else 0
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        SpatialPillChip(
            label = viewingArtistName ?: "Búsqueda",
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
                    text = if (!supportsUnavailableBanner || playableAlbumTracks.isNotEmpty() || albumTracks.isEmpty()) {
                        playButtonText
                    } else {
                        unavailableOnlyButtonText
                    },
                    icon = Icons.Rounded.PlayArrow,
                    primary = true,
                    enabled = playableAlbumTracks.isNotEmpty() && !isExtractingStream,
                    modifier = Modifier.fillMaxWidth(0.75f),
                    onClick = {
                        if (playableAlbumTracks.isNotEmpty()) {
                            val first = playableAlbumTracks.first()
                            val rest = playableAlbumTracks.drop(1)
                            onExtractItem(first, false, playLoadingMessage) { song, _ ->
                                onPlayWithQueue(song, rest)
                            }
                        }
                    }
                )

                Spacer(modifier = Modifier.height(10.dp))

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
                        onClick = onOpenAddAlbumToPlaylist
                    )
                }

                if (supportsUnavailableBanner && unavailableCount > 0 && !isLoadingAlbumTracks) {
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
                                        onSearchUnavailableOnYouTube("${viewingAlbum.artist} ${viewingAlbum.title}")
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
            key = { idx, item -> "${trackKeyPrefix}_${item.url}_$idx" }
        ) { index, item ->
            val blockedReason = if (supportsUnavailableBanner) item.unavailableReason else null
            SpatialSongRowCard(
                title = item.title,
                subtitle = if (useTrackUploaderAsSubtitle) {
                    item.uploader.ifBlank { viewingAlbum.artist }
                } else {
                    viewingAlbum.artist
                },
                artworkUri = item.thumbnailUrl ?: viewingAlbum.thumbnailUrl,
                isPlaying = currentPlayingSongUrl != null && currentPlayingSongUrl == item.url,
                leadingIndex = index + 1,
                trailingBadge = blockedReason ?: item.durationText,
                modifier = if (blockedReason != null) Modifier.alpha(0.46f) else Modifier,
                onClick = {
                    if (blockedReason != null && onSearchUnavailableOnYouTube != null) {
                        onSearchUnavailableOnYouTube("${item.uploader.ifBlank { viewingAlbum.artist }} ${item.title}")
                    } else if (!isExtractingStream) {
                        val previousTracks = if (supportsUnavailableBanner) {
                            albumTracks.subList(0, index).filter { it.unavailableReason == null }
                        } else {
                            albumTracks.subList(0, index).toList()
                        }
                        val nextTracks = if (supportsUnavailableBanner) {
                            albumTracks.drop(index + 1).filter { it.unavailableReason == null }
                        } else {
                            albumTracks.drop(index + 1)
                        }
                        onExtractItem(item, false, "") { song, _ ->
                            onPlayAlbumTrackWithQueue(song, nextTracks, previousTracks)
                        }
                    }
                },
                trailingContent = if (blockedReason != null && onSearchUnavailableOnYouTube != null) {
                    {
                        SpatialPillChip(
                            label = "YT",
                            icon = Icons.Rounded.Search,
                            selected = false,
                            accentColor = style.accentColor,
                            onClick = {
                                onSearchUnavailableOnYouTube("${item.uploader.ifBlank { viewingAlbum.artist }} ${item.title}")
                            }
                        )
                    }
                } else {
                    null
                },
                menuContent = if (blockedReason == null) {
                    { dismissMenu ->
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
                } else {
                    null
                }
            )
        }
    }
}

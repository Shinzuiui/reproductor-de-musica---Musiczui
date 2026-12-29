package com.example.musiczui.ui.screens.soundcloud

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Whatshot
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeHomeFeed
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.components.SpatialGlassIconButton
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.components.SpatialSongRowCard
import com.example.musiczui.ui.components.SpatialSquareMediaCard
import com.example.musiczui.ui.screens.discovery.DiscoveryArtistCardRow
import com.example.musiczui.ui.screens.discovery.DiscoveryGenreShortcut
import com.example.musiczui.ui.screens.discovery.DiscoverySearchErrorCard
import com.example.musiczui.ui.screens.discovery.DiscoveryTrackMenuItems
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary

@Composable
internal fun SoundCloudHomeFeedSection(
    scQuery: String,
    isSearching: Boolean,
    isExtractingStream: Boolean,
    searchError: String?,
    recentSongs: List<YouTubeSearchResult>,
    homeFeed: YouTubeHomeFeed?,
    isLoadingHomeFeed: Boolean,
    homeFeedError: String?,
    bottomContentPadding: Dp,
    onDismissSearchError: () -> Unit,
    onQueryAndSearch: (String) -> Unit,
    onPerformSearchOrExtract: () -> Unit,
    onClearRecentSongs: () -> Unit,
    onLoadHomeFeed: (Boolean) -> Unit,
    onOpenArtist: (YouTubeArtistResult) -> Unit,
    onExtractItem: (YouTubeSearchResult, Boolean, String, (Song, List<YouTubeSearchResult>) -> Unit) -> Unit,
    onPlayWithQueue: (Song, List<YouTubeSearchResult>) -> Unit,
    onPlayNext: (YouTubeSearchResult) -> Unit,
    onAddToQueue: (YouTubeSearchResult) -> Unit,
    onAddToPlaylist: (YouTubeSearchResult) -> Unit
) {
    val style = LocalSpatialStyle.current
    val undergroundGenres = remember {
        listOf(
            DiscoveryGenreShortcut("Cloud Rap / Drain", "drain gang cloud rap", Icons.Rounded.Cloud),
            DiscoveryGenreShortcut("Hyperpop", "hyperpop underground", Icons.Rounded.Bolt),
            DiscoveryGenreShortcut("Phonk", "phonk underground drift", Icons.Rounded.Whatshot),
            DiscoveryGenreShortcut("Underground Trap", "underground trap type beat", Icons.Rounded.GraphicEq),
            DiscoveryGenreShortcut("Lo-Fi Beats", "lofi chill beat", Icons.Rounded.Headphones),
            DiscoveryGenreShortcut("House & Garage", "uk garage house mix", Icons.Rounded.AutoAwesome),
            DiscoveryGenreShortcut("Drum & Bass", "liquid drum and bass", Icons.Rounded.Speed),
            DiscoveryGenreShortcut("Ambient", "ambient electronic chill", Icons.Rounded.NightlightRound)
        )
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = bottomContentPadding)
    ) {
        searchError?.let { errorText ->
            item {
                DiscoverySearchErrorCard(
                    errorText = errorText,
                    retryEnabled = scQuery.isNotBlank() && !isSearching && !isExtractingStream,
                    onRetry = onPerformSearchOrExtract,
                    onDismiss = onDismissSearchError
                )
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
                    DiscoveryArtistCardRow(
                        artists = homeFeed.relatedArtists,
                        keyPrefix = "sc_rel",
                        onOpenArtist = onOpenArtist,
                        cardWidth = 102.dp,
                        avatarSize = 66.dp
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
                        DiscoveryTrackMenuItems(
                            onPlayNextClick = {
                                dismissMenu()
                                onPlayNext(songItem)
                            },
                            onAddToQueueClick = {
                                dismissMenu()
                                onAddToQueue(songItem)
                            },
                            onAddToPlaylistClick = {
                                dismissMenu()
                                onAddToPlaylist(songItem)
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
                        onClick = { onQueryAndSearch(genre.query) }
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
}

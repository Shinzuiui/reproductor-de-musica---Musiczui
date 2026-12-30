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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalCafe
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.NightlightRound
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Piano
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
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
internal fun YouTubeHomeFeedSection(
    ytQuery: String,
    isSearching: Boolean,
    isExtractingStream: Boolean,
    searchError: String?,
    recentSongs: List<YouTubeSearchResult>,
    homeFeed: YouTubeHomeFeed?,
    isLoadingHomeFeed: Boolean,
    homeFeedError: String?,
    favoriteSongs: List<Song>,
    bottomContentPadding: Dp,
    onDismissSearchError: () -> Unit,
    onQueryAndSearch: (String) -> Unit,
    onPerformSearchOrExtract: () -> Unit,
    onClearRecentSongs: () -> Unit,
    onLoadHomeFeed: (Boolean) -> Unit,
    onOpenArtist: (YouTubeArtistResult) -> Unit,
    onExtractItem: (YouTubeSearchResult, Boolean, String, (Song, List<YouTubeSearchResult>) -> Unit) -> Unit,
    onPlayYouTubeWithQueue: (Song, List<YouTubeSearchResult>) -> Unit,
    onPlayNext: (YouTubeSearchResult) -> Unit,
    onAddToQueue: (YouTubeSearchResult) -> Unit,
    onAddToPlaylist: (YouTubeSearchResult) -> Unit
) {
    val style = LocalSpatialStyle.current
    val recommendedGenres = remember {
        listOf(
            DiscoveryGenreShortcut("Hits del momento", "Hits del Momento", Icons.Rounded.Whatshot),
            DiscoveryGenreShortcut("Lo-Fi Beats", "Lo-Fi Beats", Icons.Rounded.Headphones),
            DiscoveryGenreShortcut("Rock Clásico", "Rock Clásico", Icons.Rounded.MusicNote),
            DiscoveryGenreShortcut("Synthwave", "Synthwave Retrowave", Icons.Rounded.NightlightRound),
            DiscoveryGenreShortcut("Reggaeton", "Reggaeton Urbano", Icons.Rounded.GraphicEq),
            DiscoveryGenreShortcut("Acústico & Chill", "Acústico & Chill", Icons.Rounded.LocalCafe),
            DiscoveryGenreShortcut("EDM & Dance", "EDM & Dance", Icons.Rounded.Bolt),
            DiscoveryGenreShortcut("Jazz & Soul", "Jazz & Soul", Icons.Rounded.Piano),
            DiscoveryGenreShortcut("Anime OST", "Anime OST", Icons.Rounded.AutoAwesome)
        )
    }
    val favoriteArtists = remember(favoriteSongs) {
        favoriteSongs.map { it.artist }
            .filter { it.isNotBlank() && it != "Varios" && it != "Desconocido" }
            .distinct()
            .take(6)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = bottomContentPadding)
    ) {
        searchError?.let { errorText ->
            item {
                DiscoverySearchErrorCard(
                    errorText = errorText,
                    retryEnabled = ytQuery.isNotBlank() && !isSearching && !isExtractingStream,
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
                    items(recentSongs, key = { "recent_${it.url}" }) { songItem ->
                        SpatialSquareMediaCard(
                            title = songItem.title,
                            subtitle = songItem.uploader,
                            artworkModel = songItem.thumbnailUrl,
                            modifier = Modifier.width(138.dp),
                            onClick = {
                                if (!isExtractingStream) {
                                    onExtractItem(songItem, true, "Cargando audio...") { song, related ->
                                        onPlayYouTubeWithQueue(song, related)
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

        // --- FEED PERSONALIZADO (NIVEL 1 + 2 + DESCUBRIMIENTO SIN ARTISTA SEMILLA) ---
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
                                "Actualizando recomendaciones según lo que escuchas..."
                            } else {
                                "Recomendaciones locales + YouTube Music"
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
                        text = "Basado en tus canciones con mayor afinidad",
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
                    items(homeFeed.quickPicks, key = { "qp_${it.url}" }) { songItem ->
                        SpatialSquareMediaCard(
                            title = songItem.title,
                            subtitle = songItem.uploader,
                            artworkModel = songItem.thumbnailUrl,
                            modifier = Modifier.width(138.dp),
                            onClick = {
                                if (!isExtractingStream) {
                                    onExtractItem(songItem, true, "Iniciando radio...") { song, related ->
                                        onPlayYouTubeWithQueue(song, related)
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
            val seedArtistLabel = homeFeed.becauseArtistName
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 6.dp)
                ) {
                    Text(
                        text = "Porque escuchaste a $seedArtistLabel",
                        style = MaterialTheme.typography.titleMedium,
                        color = SpatialTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "Nuevos artistas con estilo similar • sin $seedArtistLabel",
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
                        items(homeFeed.becauseArtistSongs, key = { "bc_${it.url}" }) { songItem ->
                            SpatialSquareMediaCard(
                                title = songItem.title,
                                subtitle = songItem.uploader,
                                artworkModel = songItem.thumbnailUrl,
                                modifier = Modifier.width(138.dp),
                                onClick = {
                                    if (!isExtractingStream) {
                                        onExtractItem(songItem, true, "Cargando descubrimiento...") { song, related ->
                                            onPlayYouTubeWithQueue(song, related)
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
                        keyPrefix = "rel",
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
                        text = "Mezcla variada sin repetir canciones recientes",
                        style = MaterialTheme.typography.bodySmall,
                        color = SpatialTextMuted
                    )
                }
            }
            itemsIndexed(
                items = homeFeed.moreForYou,
                key = { idx, item -> "mfy_${item.url}_$idx" }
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
                                onPlayYouTubeWithQueue(song, related)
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
                    text = "Explorar por estilo",
                    style = MaterialTheme.typography.titleMedium,
                    color = SpatialTextPrimary
                )
                Text(
                    text = "Toca una categoría para iniciar radio al instante",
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
                items(recommendedGenres) { genre ->
                    SpatialPillChip(
                        label = genre.label,
                        icon = genre.icon,
                        selected = false,
                        onClick = { onQueryAndSearch(genre.query) }
                    )
                }
            }
        }

        if (favoriteArtists.isNotEmpty()) {
            item {
                Text(
                    text = "Tus artistas favoritos",
                    style = MaterialTheme.typography.titleMedium,
                    color = SpatialTextPrimary,
                    modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 8.dp)
                )
            }
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(favoriteArtists) { artist ->
                        SpatialPillChip(
                            label = artist,
                            icon = Icons.Rounded.Person,
                            selected = false,
                            onClick = { onQueryAndSearch(artist) }
                        )
                    }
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
                            text = "Motor Hi-Fi + Pre-búfer Continuo",
                            style = MaterialTheme.typography.titleSmall,
                            color = SpatialTextPrimary
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "Pre-carga inteligente de la siguiente pista y caché persistente para escuchar sin pausas ni cortes.",
                            style = MaterialTheme.typography.bodySmall,
                            color = SpatialTextSecondary
                        )
                    }
                }
            }
        }
    }
}

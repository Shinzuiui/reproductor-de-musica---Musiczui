package com.example.musiczui.viewmodel.controllers

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.musiczui.PlaybackService
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.SettingsDataStore
import com.example.musiczui.model.ArtistNewRelease
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeBrowseEndpoint
import com.example.musiczui.model.YouTubeHomeFeed
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.util.SpatialToastManager
import com.example.musiczui.util.cleanArtistDisplayName
import com.example.musiczui.util.toSong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

@Stable
class YouTubeBrowseController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settingsDataStore: SettingsDataStore,
    private val favoriteSongsProvider: () -> List<Song>,
    private val playlistsProvider: () -> List<Playlist>
) {
    // Estado persistente de la pestaña YouTube (sobrevive cambios de tab y segundo plano)
    var ytQuery by mutableStateOf(settingsDataStore.getSavedYtQuerySync())
        private set
    private var lastCompletedYtQuery: String = ytQuery
    private val ytSearchHistoryStack = mutableStateListOf<DiscoverySearchSnapshot>()
    val canGoBackInYouTubeSearch: Boolean
        get() = ytSearchHistoryStack.isNotEmpty() ||
            ytSearchResults.isNotEmpty() ||
            ytFoundArtist != null ||
            ytSearchError != null ||
            ytQuery.isNotBlank()
    var ytIsSearching by mutableStateOf(false)
        private set
    var ytIsExtractingStream by mutableStateOf(false)
        private set
    var ytSearchError by mutableStateOf<String?>(null)
        private set
    private var ytSearchContinuation: String? = null
    var ytIsLoadingMoreSearch by mutableStateOf(false)
        private set
    var ytSearchReachedEnd by mutableStateOf(false)
        private set
    private var ytLoadMoreJob: Job? = null
    var ytSearchResults by mutableStateOf(settingsDataStore.getSavedYtResultsSync())
        private set
    var ytFoundArtist by mutableStateOf(settingsDataStore.getSavedYtArtistSync())
        private set
    var ytViewingArtist by mutableStateOf<YouTubeArtistResult?>(null)
        private set
    var ytArtistTracks by mutableStateOf<List<YouTubeSearchResult>>(emptyList())
        private set
    var ytArtistAlbums by mutableStateOf<List<YouTubeAlbumResult>>(emptyList())
        private set
    var ytArtistSingles by mutableStateOf<List<YouTubeAlbumResult>>(emptyList())
        private set
    var ytArtistNewRelease by mutableStateOf<ArtistNewRelease?>(null)
        private set
    private var ytArtistSongsEndpoint: YouTubeBrowseEndpoint? = null
    private var ytArtistAlbumsEndpoint: YouTubeBrowseEndpoint? = null
    private var ytArtistSinglesEndpoint: YouTubeBrowseEndpoint? = null
    var ytViewingAllArtistSongs by mutableStateOf(false)
        private set
    var ytViewingAllArtistAlbums by mutableStateOf(false)
        private set
    var ytAllArtistSongs by mutableStateOf<List<YouTubeSearchResult>>(emptyList())
        private set
    var ytAllArtistAlbums by mutableStateOf<List<YouTubeAlbumResult>>(emptyList())
        private set
    var ytIsLoadingAllArtistSongs by mutableStateOf(false)
        private set
    var ytIsLoadingAllArtistAlbums by mutableStateOf(false)
        private set
    var ytIsLoadingArtistDetails by mutableStateOf(false)
        private set
    var ytViewingAlbum by mutableStateOf<YouTubeAlbumResult?>(null)
        private set
    var ytAlbumTracks by mutableStateOf<List<YouTubeSearchResult>>(emptyList())
        private set
    var ytIsLoadingAlbumTracks by mutableStateOf(false)
        private set
    var ytHomeFeed by mutableStateOf<YouTubeHomeFeed?>(settingsDataStore.getCachedHomeFeedSync())
        private set
    var ytIsLoadingHomeFeed by mutableStateOf(false)
        private set
    var ytHomeFeedError by mutableStateOf<String?>(null)
        private set

    // --- RECIENTES DE YOUTUBE ---
    val recentYouTubeSongs = mutableStateListOf<YouTubeSearchResult>()

    private var ytArtistLoadJob: Job? = null
    private var ytAlbumLoadJob: Job? = null
    private var ytAllSongsLoadJob: Job? = null
    private var ytAllAlbumsLoadJob: Job? = null
    private var ytHomeFeedJob: Job? = null

    fun start() {
        observeRecentYouTubeSongs()
    }

    private fun observeRecentYouTubeSongs() {
        scope.launch {
            settingsDataStore.recentYouTubeSongsFlow.collectLatest { list ->
                recentYouTubeSongs.clear()
                recentYouTubeSongs.addAll(list)
            }
        }
    }

    fun recordRecentYouTubeSong(yt: YouTubeSearchResult) {
        scope.launch {
            settingsDataStore.addRecentYouTubeSong(yt)
        }
    }

    fun clearRecentYouTubeSongs() {
        scope.launch {
            settingsDataStore.clearRecentYouTubeSongs()
            recentYouTubeSongs.clear()
        }
    }

    fun updateYtQuery(newQuery: String) {
        ytQuery = newQuery
        if (ytSearchError != null) ytSearchError = null
        settingsDataStore.saveYtQueryOnlySync(newQuery)
    }

    fun dismissYtSearchError() {
        ytSearchError = null
    }

    fun loadYouTubeHomeFeedIfNeeded(forceRefresh: Boolean = false) {
        if (ytIsLoadingHomeFeed && !forceRefresh) return

        val cacheTtlMs = 4L * 60L * 60L * 1000L
        val cached = ytHomeFeed
        if (!forceRefresh && cached != null && !cached.isEmpty) {
            val ageMs = System.currentTimeMillis() - cached.generatedAtMs
            if (ageMs in 0L..cacheTtlMs) return
        }

        val favoriteSongs = favoriteSongsProvider()
        val playlists = playlistsProvider()
        val recentVidIds = recentYouTubeSongs.mapNotNull { YouTubeHelper.extractVideoId(it.url) }
        val favVidIds = favoriteSongs.mapNotNull { YouTubeHelper.extractVideoId(it.sourceUrl) }
        val playlistVidIds = playlists.flatMap { it.songs }.mapNotNull { YouTubeHelper.extractVideoId(it.sourceUrl) }

        val seedPool = buildList {
            addAll(settingsDataStore.getTopAffinityVideoIds(10))
            addAll(recentVidIds.take(10))
            addAll(favVidIds.take(10))
            addAll(playlistVidIds.take(10))
        }.distinct()

        val candidateArtistPool = buildList {
            addAll(settingsDataStore.getTopAffinityArtists(15))
            favoriteSongs.forEach { extractCleanSeedArtist(it.artist)?.let(::add) }
            recentYouTubeSongs.forEach { extractCleanSeedArtist(it.uploader)?.let(::add) }
            playlists.forEach { pl ->
                pl.songs.take(15).forEach { extractCleanSeedArtist(it.artist)?.let(::add) }
            }
        }.distinctBy { it.lowercase() }

        if (seedPool.isEmpty() && candidateArtistPool.isEmpty()) return

        if (!YouTubeHelper.isNetworkAvailable(context)) {
            if (forceRefresh) {
                SpatialToastManager.show("No hay conexión a internet")
            }
            return
        }

        val seedVideoIds = if (forceRefresh && seedPool.size > 3) {
            seedPool.shuffled().take(3)
        } else {
            seedPool.take(3)
        }

        val recentSeeds = settingsDataStore.getRecentDiscoverySeeds().map { it.lowercase() }.toMutableSet()
        val currentFeatured = ytHomeFeed?.becauseArtistName?.lowercase()
        if (forceRefresh && currentFeatured != null) {
            recentSeeds.add(currentFeatured)
        }

        val notRecentlyFeatured = candidateArtistPool.filterNot { it.lowercase() in recentSeeds }
        val alreadyFeatured = candidateArtistPool.filter { it.lowercase() in recentSeeds }
        val discoveryCandidates = buildList {
            addAll(notRecentlyFeatured.take(8).shuffled())
            addAll(alreadyFeatured.filterNot { forceRefresh && it.lowercase() == currentFeatured }.reversed())
            if (currentFeatured != null) {
                candidateArtistPool.firstOrNull { it.lowercase() == currentFeatured }?.let(::add)
            }
        }.distinctBy { it.lowercase() }

        ytHomeFeedJob?.cancel()
        ytIsLoadingHomeFeed = true
        ytHomeFeedError = null
        ytHomeFeedJob = scope.launch {
            try {
                val res = YouTubeHelper.buildPersonalizedHomeFeed(
                    seedVideoIds = seedVideoIds,
                    discoveryArtistCandidates = discoveryCandidates,
                    recentlyExcludedVideoIds = recentVidIds.toSet(),
                    favoriteVideoIds = favVidIds.toSet()
                )
                res.onSuccess { feed ->
                    ytHomeFeed = feed
                    ytHomeFeedError = null
                    settingsDataStore.saveCachedHomeFeedSync(feed)
                    feed.becauseArtistName?.let { settingsDataStore.pushDiscoverySeed(it) }
                }.onFailure { err ->
                    val msg = YouTubeHelper.getFriendlyErrorMessage(err, context)
                    if (ytHomeFeed == null) {
                        ytHomeFeedError = msg
                    }
                    if (forceRefresh) {
                        SpatialToastManager.show(msg)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val msg = YouTubeHelper.getFriendlyErrorMessage(t, context)
                if (ytHomeFeed == null) {
                    ytHomeFeedError = msg
                }
                if (forceRefresh) {
                    SpatialToastManager.show(msg)
                }
            } finally {
                ytIsLoadingHomeFeed = false
            }
        }
    }

    fun launchYouTubeItemExtraction(
        item: YouTubeSearchResult,
        fetchRelated: Boolean,
        loadingMessage: String = "Cargando audio...",
        onResolved: (Song, List<YouTubeSearchResult>) -> Unit
    ) {
        if (ytIsExtractingStream) return
        val hasCached = PlaybackService.hasAnyCachedData(context, item.url)
        if (hasCached && !YouTubeHelper.isNetworkAvailable(context)) {
            onResolved(item.toSong(), emptyList())
            return
        }

        ytIsExtractingStream = true
        scope.launch {
            try {
                val res = YouTubeHelper.extractSongFromUrl(item.url, fetchRelated = fetchRelated)
                res.onSuccess { (song, related) ->
                    onResolved(song, related)
                }.onFailure { err ->
                    if (PlaybackService.hasAnyCachedData(context, item.url)) {
                        onResolved(item.toSong(), emptyList())
                    } else {
                        SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(err, context))
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (PlaybackService.hasAnyCachedData(context, item.url)) {
                    onResolved(item.toSong(), emptyList())
                } else {
                    SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
                }
            } finally {
                ytIsExtractingStream = false
            }
        }
    }

    private fun resetArtistSubViews() {
        ytAllSongsLoadJob?.cancel()
        ytAllAlbumsLoadJob?.cancel()
        ytIsLoadingAllArtistSongs = false
        ytIsLoadingAllArtistAlbums = false
        ytViewingAllArtistSongs = false
        ytViewingAllArtistAlbums = false
    }

    fun submitYouTubeSearchOrUrl(onPlayTrackWithQueue: (Song, List<YouTubeSearchResult>) -> Unit) {
        val cleanInput = ytQuery.trim()
        if (cleanInput.isEmpty() || ytIsSearching || ytIsExtractingStream) return

        ytArtistLoadJob?.cancel()
        ytAlbumLoadJob?.cancel()
        resetArtistSubViews()
        ytIsLoadingArtistDetails = false
        ytIsLoadingAlbumTracks = false
        ytViewingArtist = null
        ytViewingAlbum = null
        ytSearchError = null

        val albumBrowseId = YouTubeHelper.extractAlbumBrowseId(cleanInput)
        val isAlbumOrPlaylistUrl = albumBrowseId != null ||
            (cleanInput.contains("list=") && !cleanInput.contains("list=RD"))

        if (isAlbumOrPlaylistUrl) {
            openYouTubeAlbumFromUrl(cleanInput)
        } else if (cleanInput.startsWith("http://") || cleanInput.startsWith("https://") || cleanInput.contains("youtu.be")) {
            ytIsExtractingStream = true
            scope.launch {
                try {
                    val res = YouTubeHelper.extractSongFromUrl(cleanInput, fetchRelated = true)
                    res.onSuccess { (song, related) ->
                        onPlayTrackWithQueue(song, related)
                    }.onFailure { err ->
                        SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(err, context))
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
                } finally {
                    ytIsExtractingStream = false
                }
            }
        } else {
            val prevArtist = ytFoundArtist
            val prevResults = ytSearchResults
            if ((prevArtist != null || prevResults.isNotEmpty()) && !cleanInput.equals(lastCompletedYtQuery, ignoreCase = true)) {
                if (ytSearchHistoryStack.size >= 15) {
                    ytSearchHistoryStack.removeAt(0)
                }
                ytSearchHistoryStack.add(
                    DiscoverySearchSnapshot(
                        query = lastCompletedYtQuery,
                        artist = prevArtist,
                        results = prevResults
                    )
                )
            }
            ytIsSearching = true
            ytLoadMoreJob?.cancel()
            ytSearchContinuation = null
            ytIsLoadingMoreSearch = false
            ytSearchReachedEnd = false
            ytFoundArtist = null
            ytSearchResults = emptyList()
            scope.launch {
                try {
                    val res = YouTubeHelper.search(cleanInput)
                    res.onSuccess { response ->
                        lastCompletedYtQuery = cleanInput
                        ytFoundArtist = response.artist
                        ytSearchResults = response.songs
                        ytSearchContinuation = response.nextContinuation
                        ytSearchReachedEnd = response.nextContinuation.isNullOrBlank()
                        ytSearchError = null
                        settingsDataStore.saveYouTubeSearchStateSync(cleanInput, response.artist, response.songs)
                        if (response.songs.isEmpty()) {
                            SpatialToastManager.show("No se encontraron canciones")
                        }
                    }.onFailure { err ->
                        val msg = YouTubeHelper.getFriendlyErrorMessage(err, context)
                        ytSearchError = msg
                        SpatialToastManager.show(msg)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    val msg = YouTubeHelper.getFriendlyErrorMessage(t, context)
                    ytSearchError = msg
                    SpatialToastManager.show(msg)
                } finally {
                    ytIsSearching = false
                }
            }
        }
    }

    fun loadMoreYouTubeSearchResults() {
        val token = ytSearchContinuation
        if (token.isNullOrBlank() || ytIsLoadingMoreSearch || ytSearchReachedEnd || ytIsSearching) return
        val expectedQuery = lastCompletedYtQuery
        ytIsLoadingMoreSearch = true
        ytLoadMoreJob = scope.launch {
            try {
                val res = YouTubeHelper.searchMoreSongs(token)
                if (expectedQuery != lastCompletedYtQuery) return@launch
                res.onSuccess { (moreSongs, nextToken) ->
                    val existingUrls = ytSearchResults.mapTo(HashSet()) { it.url }
                    val uniqueNew = moreSongs.filter { existingUrls.add(it.url) }
                    if (uniqueNew.isEmpty()) {
                        ytSearchContinuation = null
                        ytSearchReachedEnd = true
                    } else {
                        ytSearchResults = ytSearchResults + uniqueNew
                        ytSearchContinuation = nextToken
                        ytSearchReachedEnd = nextToken.isNullOrBlank()
                    }
                }.onFailure {
                    ytSearchReachedEnd = true
                    ytSearchContinuation = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                ytSearchReachedEnd = true
                ytSearchContinuation = null
            } finally {
                if (expectedQuery == lastCompletedYtQuery) {
                    ytIsLoadingMoreSearch = false
                }
            }
        }
    }

    fun goBackInYouTubeSearch() {
        if (ytIsSearching) return
        ytLoadMoreJob?.cancel()
        ytSearchContinuation = null
        ytIsLoadingMoreSearch = false
        ytSearchReachedEnd = false
        ytSearchError = null
        if (ytSearchHistoryStack.isNotEmpty()) {
            val prev = ytSearchHistoryStack.removeAt(ytSearchHistoryStack.lastIndex)
            ytQuery = prev.query
            lastCompletedYtQuery = prev.query
            ytFoundArtist = prev.artist
            ytSearchResults = prev.results
            settingsDataStore.saveYouTubeSearchStateSync(prev.query, prev.artist, prev.results)
        } else {
            ytQuery = ""
            lastCompletedYtQuery = ""
            ytFoundArtist = null
            ytSearchResults = emptyList()
            settingsDataStore.saveYouTubeSearchStateSync("", null, emptyList())
        }
    }

    fun openYouTubeArtist(artist: YouTubeArtistResult) {
        ytArtistLoadJob?.cancel()
        ytAlbumLoadJob?.cancel()
        resetArtistSubViews()
        ytViewingArtist = artist
        ytViewingAlbum = null
        ytIsLoadingArtistDetails = true
        ytIsLoadingAlbumTracks = false
        ytArtistTracks = emptyList()
        ytArtistAlbums = emptyList()
        ytArtistSingles = emptyList()
        ytArtistNewRelease = null
        ytAllArtistSongs = emptyList()
        ytAllArtistAlbums = emptyList()
        ytArtistSongsEndpoint = null
        ytArtistAlbumsEndpoint = null
        ytArtistSinglesEndpoint = null
        ytArtistLoadJob = scope.launch {
            try {
                val res = YouTubeHelper.getArtistDetails(artist.name, artist.url)
                res.onSuccess { details ->
                    ytArtistTracks = details.songs
                    ytArtistAlbums = details.albums
                    ytArtistSingles = details.singles
                    ytArtistNewRelease = details.newRelease
                    ytArtistSongsEndpoint = details.songsEndpoint
                    ytArtistAlbumsEndpoint = details.albumsEndpoint
                    ytArtistSinglesEndpoint = details.singlesEndpoint
                }.onFailure { err ->
                    SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                ytIsLoadingArtistDetails = false
            }
        }
    }

    fun openArtistByName(rawArtistName: String, primaryArtist: String) {
        ytArtistLoadJob?.cancel()
        ytAlbumLoadJob?.cancel()
        resetArtistSubViews()
        ytViewingAlbum = null
        ytArtistTracks = emptyList()
        ytArtistAlbums = emptyList()
        ytArtistSingles = emptyList()
        ytArtistNewRelease = null
        ytAllArtistSongs = emptyList()
        ytAllArtistAlbums = emptyList()
        ytArtistSongsEndpoint = null
        ytArtistAlbumsEndpoint = null
        ytArtistSinglesEndpoint = null
        ytViewingArtist = YouTubeArtistResult(
            name = cleanArtistDisplayName(rawArtistName).ifBlank { primaryArtist },
            url = "",
            thumbnailUrl = null
        )
        ytIsLoadingArtistDetails = true

        ytArtistLoadJob = scope.launch {
            try {
                val resolved = YouTubeHelper.findArtistByName(primaryArtist)
                if (resolved != null) {
                    openYouTubeArtist(resolved)
                } else {
                    ytViewingArtist = null
                    ytIsLoadingArtistDetails = false
                    SpatialToastManager.show("No se encontró el perfil oficial de $primaryArtist")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                ytViewingArtist = null
                ytIsLoadingArtistDetails = false
                SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
            }
        }
    }

    fun closeYouTubeArtist() {
        ytArtistLoadJob?.cancel()
        ytAlbumLoadJob?.cancel()
        resetArtistSubViews()
        ytIsLoadingArtistDetails = false
        ytIsLoadingAlbumTracks = false
        ytViewingArtist = null
        ytArtistNewRelease = null
        ytAllArtistSongs = emptyList()
        ytAllArtistAlbums = emptyList()
        ytArtistSingles = emptyList()
        ytArtistSongsEndpoint = null
        ytArtistAlbumsEndpoint = null
        ytArtistSinglesEndpoint = null
    }

    fun openAllArtistSongs() {
        val artist = ytViewingArtist ?: return
        ytAllAlbumsLoadJob?.cancel()
        ytIsLoadingAllArtistAlbums = false
        ytViewingAllArtistAlbums = false
        ytViewingAllArtistSongs = true

        if (ytAllArtistSongs.isNotEmpty()) return

        val endpoint = ytArtistSongsEndpoint
        if (endpoint == null) {
            ytAllArtistSongs = ytArtistTracks
            return
        }

        ytAllSongsLoadJob?.cancel()
        ytIsLoadingAllArtistSongs = true
        ytAllSongsLoadJob = scope.launch {
            try {
                val res = YouTubeHelper.getAllArtistSongs(endpoint, fallbackArtist = artist.name)
                res.onSuccess { list ->
                    ytAllArtistSongs = if (list.isNotEmpty()) list else ytArtistTracks
                }.onFailure { err ->
                    if (ytAllArtistSongs.isEmpty()) {
                        ytAllArtistSongs = ytArtistTracks
                    }
                    SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (ytAllArtistSongs.isEmpty()) {
                    ytAllArtistSongs = ytArtistTracks
                }
                SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                ytIsLoadingAllArtistSongs = false
            }
        }
    }

    fun closeAllArtistSongs() {
        ytAllSongsLoadJob?.cancel()
        ytIsLoadingAllArtistSongs = false
        ytViewingAllArtistSongs = false
    }

    fun openAllArtistAlbums() {
        val artist = ytViewingArtist ?: return
        ytAllSongsLoadJob?.cancel()
        ytIsLoadingAllArtistSongs = false
        ytViewingAllArtistSongs = false
        ytViewingAllArtistAlbums = true

        if (ytAllArtistAlbums.isNotEmpty()) return

        if (ytArtistAlbumsEndpoint == null && ytArtistSinglesEndpoint == null) {
            ytAllArtistAlbums = (ytArtistAlbums + ytArtistSingles).distinctBy { it.url }
            return
        }

        ytAllAlbumsLoadJob?.cancel()
        ytIsLoadingAllArtistAlbums = true
        ytAllAlbumsLoadJob = scope.launch {
            try {
                val res = YouTubeHelper.getAllArtistAlbums(
                    initialAlbums = ytArtistAlbums,
                    initialSingles = ytArtistSingles,
                    albumsEndpoint = ytArtistAlbumsEndpoint,
                    singlesEndpoint = ytArtistSinglesEndpoint,
                    fallbackArtist = artist.name
                )
                res.onSuccess { list ->
                    ytAllArtistAlbums = list
                }.onFailure { err ->
                    ytAllArtistAlbums = (ytArtistAlbums + ytArtistSingles).distinctBy { it.url }
                    SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                ytAllArtistAlbums = (ytArtistAlbums + ytArtistSingles).distinctBy { it.url }
                SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                ytIsLoadingAllArtistAlbums = false
            }
        }
    }

    fun closeAllArtistAlbums() {
        ytAllAlbumsLoadJob?.cancel()
        ytIsLoadingAllArtistAlbums = false
        ytViewingAllArtistAlbums = false
    }

    private fun openYouTubeAlbumFromUrl(url: String) {
        ytAlbumLoadJob?.cancel()
        val placeholder = YouTubeAlbumResult(
            title = "Cargando álbum...",
            artist = "YouTube Music",
            url = url,
            thumbnailUrl = null,
            trackCountText = "Cargando pistas..."
        )
        ytViewingAlbum = placeholder
        ytIsLoadingAlbumTracks = true
        ytAlbumTracks = emptyList()
        ytAlbumLoadJob = scope.launch {
            try {
                val res = YouTubeHelper.extractPlaylist(url, fallbackArtist = "YouTube Music")
                res.onSuccess { playlist ->
                    if (playlist.tracks.isEmpty()) {
                        ytViewingAlbum = null
                        val msg = "Álbum o playlist sin canciones"
                        ytSearchError = msg
                        SpatialToastManager.show(msg)
                    } else {
                        ytViewingAlbum = placeholder.copy(
                            title = playlist.title.ifBlank { "Álbum / Playlist" },
                            artist = playlist.uploader.ifBlank { "YouTube Music" },
                            thumbnailUrl = playlist.bannerUrl ?: playlist.tracks.firstOrNull()?.thumbnailUrl,
                            trackCountText = "${playlist.tracks.size} canciones"
                        )
                        ytAlbumTracks = playlist.tracks
                    }
                }.onFailure { err ->
                    ytViewingAlbum = null
                    val msg = YouTubeHelper.getFriendlyErrorMessage(err, context)
                    ytSearchError = msg
                    SpatialToastManager.show(msg)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                ytViewingAlbum = null
                val msg = YouTubeHelper.getFriendlyErrorMessage(t, context)
                ytSearchError = msg
                SpatialToastManager.show(msg)
            } finally {
                ytIsLoadingAlbumTracks = false
            }
        }
    }

    fun openYouTubeAlbum(album: YouTubeAlbumResult) {
        ytAlbumLoadJob?.cancel()
        ytViewingAlbum = album
        ytIsLoadingAlbumTracks = true
        ytAlbumTracks = emptyList()
        ytAlbumLoadJob = scope.launch {
            try {
                val res = YouTubeHelper.extractPlaylist(album.url, fallbackArtist = album.artist)
                res.onSuccess { playlist ->
                    ytAlbumTracks = playlist.tracks
                    val countSuffix = if (playlist.tracks.isNotEmpty() && !album.trackCountText.contains("canci", ignoreCase = true)) {
                        "${album.trackCountText} • ${playlist.tracks.size} canciones"
                    } else if (playlist.tracks.isNotEmpty()) {
                        "${playlist.tracks.size} canciones"
                    } else {
                        album.trackCountText
                    }
                    ytViewingAlbum = album.copy(
                        title = playlist.title.takeIf { it.isNotBlank() && it != "Álbum" } ?: album.title,
                        artist = playlist.uploader.takeIf { it.isNotBlank() && it != "Varios" } ?: album.artist,
                        thumbnailUrl = album.thumbnailUrl ?: playlist.bannerUrl,
                        trackCountText = countSuffix
                    )
                }.onFailure { err ->
                    SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                ytIsLoadingAlbumTracks = false
            }
        }
    }

    fun closeYouTubeAlbum() {
        ytAlbumLoadJob?.cancel()
        ytIsLoadingAlbumTracks = false
        ytViewingAlbum = null
    }

    fun resetYouTubeToHome() {
        ytArtistLoadJob?.cancel()
        ytAlbumLoadJob?.cancel()
        resetArtistSubViews()
        ytIsLoadingArtistDetails = false
        ytIsLoadingAlbumTracks = false
        ytViewingArtist = null
        ytViewingAlbum = null
        ytSearchError = null
        ytAllArtistSongs = emptyList()
        ytAllArtistAlbums = emptyList()
        ytArtistSingles = emptyList()
        ytArtistSongsEndpoint = null
        ytArtistAlbumsEndpoint = null
        ytArtistSinglesEndpoint = null
        ytLoadMoreJob?.cancel()
        ytSearchContinuation = null
        ytIsLoadingMoreSearch = false
        ytSearchReachedEnd = false
        ytSearchHistoryStack.clear()
        ytQuery = ""
        lastCompletedYtQuery = ""
        ytFoundArtist = null
        ytSearchResults = emptyList()
        settingsDataStore.saveYouTubeSearchStateSync("", null, emptyList())
    }
}

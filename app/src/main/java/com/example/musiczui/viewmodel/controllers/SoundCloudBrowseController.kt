package com.example.musiczui.viewmodel.controllers

import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.musiczui.SoundCloudClient
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.NetworkClient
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Stable
class SoundCloudBrowseController(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settingsDataStore: SettingsDataStore,
    private val favoriteSongsProvider: () -> List<Song>,
    private val playlistsProvider: () -> List<Playlist>
) {
    // --- ESTADO PERSISTENTE DE LA PESTAÑA SOUNDCLOUD ---
    var scQuery by mutableStateOf(settingsDataStore.getSavedScQuerySync())
        private set
    private var lastCompletedScQuery: String = scQuery
    private val scSearchHistoryStack = mutableStateListOf<DiscoverySearchSnapshot>()
    val canGoBackInSoundCloudSearch: Boolean
        get() = scSearchHistoryStack.isNotEmpty() ||
            scSearchResults.isNotEmpty() ||
            scFoundArtist != null ||
            scSearchError != null ||
            scQuery.isNotBlank()
    var scIsSearching by mutableStateOf(false)
        private set
    var scIsExtractingStream by mutableStateOf(false)
        private set
    var scSearchError by mutableStateOf<String?>(null)
        private set
    private var scSearchNextHref: String? = null
    var scIsLoadingMoreSearch by mutableStateOf(false)
        private set
    var scSearchReachedEnd by mutableStateOf(false)
        private set
    private var scLoadMoreJob: Job? = null
    var scSearchResults by mutableStateOf(settingsDataStore.getSavedScResultsSync())
        private set
    var scFoundArtist by mutableStateOf(settingsDataStore.getSavedScArtistSync())
        private set
    var scViewingArtist by mutableStateOf<YouTubeArtistResult?>(null)
        private set
    var scArtistTracks by mutableStateOf<List<YouTubeSearchResult>>(emptyList())
        private set
    var scArtistAlbums by mutableStateOf<List<YouTubeAlbumResult>>(emptyList())
        private set
    var scArtistPlaylists by mutableStateOf<List<YouTubeAlbumResult>>(emptyList())
        private set
    var scArtistRepostTracks by mutableStateOf<List<YouTubeSearchResult>>(emptyList())
        private set
    var scArtistRepostPlaylists by mutableStateOf<List<YouTubeAlbumResult>>(emptyList())
        private set
    var scArtistRelatedArtists by mutableStateOf<List<YouTubeArtistResult>>(emptyList())
        private set
    var scArtistNewRelease by mutableStateOf<ArtistNewRelease?>(null)
        private set
    var scArtistRepostsNextHref by mutableStateOf<String?>(null)
        private set
    var scIsLoadingMoreReposts by mutableStateOf(false)
        private set
    private var scMoreRepostsJob: Job? = null
    private var scArtistSongsEndpoint: YouTubeBrowseEndpoint? = null
    private var scArtistAlbumsEndpoint: YouTubeBrowseEndpoint? = null
    var scViewingAllArtistSongs by mutableStateOf(false)
        private set
    var scViewingAllArtistAlbums by mutableStateOf(false)
        private set
    var scAllArtistSongs by mutableStateOf<List<YouTubeSearchResult>>(emptyList())
        private set
    var scAllArtistAlbums by mutableStateOf<List<YouTubeAlbumResult>>(emptyList())
        private set
    var scIsLoadingAllArtistSongs by mutableStateOf(false)
        private set
    var scIsLoadingAllArtistAlbums by mutableStateOf(false)
        private set
    var scIsLoadingArtistDetails by mutableStateOf(false)
        private set
    var scViewingAlbum by mutableStateOf<YouTubeAlbumResult?>(null)
        private set
    var scAlbumTracks by mutableStateOf<List<YouTubeSearchResult>>(emptyList())
        private set
    var scIsLoadingAlbumTracks by mutableStateOf(false)
        private set
    var scHomeFeed by mutableStateOf<YouTubeHomeFeed?>(settingsDataStore.getCachedScHomeFeedSync())
        private set
    var scIsLoadingHomeFeed by mutableStateOf(false)
        private set
    var scHomeFeedError by mutableStateOf<String?>(null)
        private set
    val recentSoundCloudSongs = mutableStateListOf<YouTubeSearchResult>().apply {
        addAll(settingsDataStore.getRecentSoundCloudSongsSync())
    }

    private var scArtistLoadJob: Job? = null
    private var scAlbumLoadJob: Job? = null
    private var scAllSongsLoadJob: Job? = null
    private var scAllAlbumsLoadJob: Job? = null
    private var scHomeFeedJob: Job? = null

    fun recordRecentSoundCloudSong(item: YouTubeSearchResult) {
        scope.launch(Dispatchers.IO) {
            val updated = settingsDataStore.addRecentSoundCloudSongSync(item)
            withContext(Dispatchers.Main) {
                recentSoundCloudSongs.clear()
                recentSoundCloudSongs.addAll(updated)
            }
        }
    }

    fun clearRecentSoundCloudSongs() {
        settingsDataStore.clearRecentSoundCloudSongsSync()
        recentSoundCloudSongs.clear()
    }

    fun updateScQuery(query: String) {
        scQuery = query
        settingsDataStore.saveScQueryOnlySync(query)
    }

    fun dismissScSearchError() {
        scSearchError = null
    }

    private fun resetScArtistSubViews() {
        scAllSongsLoadJob?.cancel()
        scAllAlbumsLoadJob?.cancel()
        scIsLoadingAllArtistSongs = false
        scIsLoadingAllArtistAlbums = false
        scViewingAllArtistSongs = false
        scViewingAllArtistAlbums = false
    }

    fun launchSoundCloudItemExtraction(
        item: YouTubeSearchResult,
        fetchRelated: Boolean,
        loadingMessage: String = "Cargando audio...",
        onResolved: (Song, List<YouTubeSearchResult>) -> Unit
    ) {
        if (scIsExtractingStream) return
        scIsExtractingStream = true
        scope.launch {
            try {
                val res = SoundCloudClient.extractSongFromUrl(item.url, fetchRelated = fetchRelated)
                res.onSuccess { (song, related) ->
                    onResolved(song, related)
                }.onFailure { err ->
                    SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                scIsExtractingStream = false
            }
        }
    }

    fun submitSoundCloudSearchOrUrl(onPlayTrackWithQueue: (Song, List<YouTubeSearchResult>) -> Unit) {
        val cleanInput = scQuery.trim()
        if (cleanInput.isEmpty() || scIsSearching || scIsExtractingStream) return

        scArtistLoadJob?.cancel()
        scAlbumLoadJob?.cancel()
        resetScArtistSubViews()
        scIsLoadingArtistDetails = false
        scIsLoadingAlbumTracks = false
        scViewingArtist = null
        scViewingAlbum = null
        scSearchError = null

        val isUrl = cleanInput.startsWith("http://") ||
            cleanInput.startsWith("https://") ||
            NetworkClient.isSoundCloudUrl(cleanInput)

        if (isUrl) {
            if (!NetworkClient.isSoundCloudUrl(cleanInput)) {
                SpatialToastManager.show("Pega un enlace válido de SoundCloud")
                return
            }
            scIsSearching = true
            scope.launch {
                try {
                    val isSet = SoundCloudClient.isPlaylistOrSetUrl(cleanInput)
                    if (isSet) {
                        scIsSearching = false
                        openSoundCloudAlbumFromUrl(cleanInput)
                    } else {
                        scIsSearching = false
                        scIsExtractingStream = true
                        val res = SoundCloudClient.extractSongFromUrl(cleanInput, fetchRelated = true)
                        res.onSuccess { (song, related) ->
                            onPlayTrackWithQueue(song, related)
                        }.onFailure { err ->
                            SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(err, context))
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
                } finally {
                    scIsSearching = false
                    scIsExtractingStream = false
                }
            }
        } else {
            val prevArtist = scFoundArtist
            val prevResults = scSearchResults
            if ((prevArtist != null || prevResults.isNotEmpty()) && !cleanInput.equals(lastCompletedScQuery, ignoreCase = true)) {
                if (scSearchHistoryStack.size >= 15) {
                    scSearchHistoryStack.removeAt(0)
                }
                scSearchHistoryStack.add(
                    DiscoverySearchSnapshot(
                        query = lastCompletedScQuery,
                        artist = prevArtist,
                        results = prevResults
                    )
                )
            }
            scIsSearching = true
            scLoadMoreJob?.cancel()
            scSearchNextHref = null
            scIsLoadingMoreSearch = false
            scSearchReachedEnd = false
            scFoundArtist = null
            scSearchResults = emptyList()
            scope.launch {
                try {
                    val res = SoundCloudClient.search(cleanInput)
                    res.onSuccess { response ->
                        lastCompletedScQuery = cleanInput
                        scFoundArtist = response.artist
                        scSearchResults = response.songs
                        scSearchNextHref = response.nextContinuation
                        scSearchReachedEnd = response.nextContinuation.isNullOrBlank()
                        scSearchError = null
                        settingsDataStore.saveSoundCloudSearchStateSync(cleanInput, response.artist, response.songs)
                        if (response.songs.isEmpty()) {
                            SpatialToastManager.show("No se encontraron pistas gratuitas reproducibles")
                        }
                    }.onFailure { err ->
                        val msg = YouTubeHelper.getFriendlyErrorMessage(err, context)
                        scSearchError = msg
                        SpatialToastManager.show(msg)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (t: Throwable) {
                    val msg = YouTubeHelper.getFriendlyErrorMessage(t, context)
                    scSearchError = msg
                    SpatialToastManager.show(msg)
                } finally {
                    scIsSearching = false
                }
            }
        }
    }

    fun loadMoreSoundCloudSearchResults() {
        val nextHref = scSearchNextHref
        if (nextHref.isNullOrBlank() || scIsLoadingMoreSearch || scSearchReachedEnd || scIsSearching) return
        val expectedQuery = lastCompletedScQuery
        scIsLoadingMoreSearch = true
        scLoadMoreJob = scope.launch {
            try {
                val res = SoundCloudClient.searchMoreTracks(nextHref, expectedQuery)
                if (expectedQuery != lastCompletedScQuery) return@launch
                res.onSuccess { (moreSongs, updatedNextHref) ->
                    val existingUrls = scSearchResults.mapTo(HashSet()) { it.url }
                    val uniqueNew = moreSongs.filter { existingUrls.add(it.url) }
                    if (uniqueNew.isEmpty()) {
                        scSearchNextHref = null
                        scSearchReachedEnd = true
                    } else {
                        scSearchResults = scSearchResults + uniqueNew
                        scSearchNextHref = updatedNextHref
                        scSearchReachedEnd = updatedNextHref.isNullOrBlank()
                    }
                }.onFailure {
                    scSearchReachedEnd = true
                    scSearchNextHref = null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                scSearchReachedEnd = true
                scSearchNextHref = null
            } finally {
                if (expectedQuery == lastCompletedScQuery) {
                    scIsLoadingMoreSearch = false
                }
            }
        }
    }

    fun goBackInSoundCloudSearch() {
        if (scIsSearching) return
        scLoadMoreJob?.cancel()
        scSearchNextHref = null
        scIsLoadingMoreSearch = false
        scSearchReachedEnd = false
        scSearchError = null
        if (scSearchHistoryStack.isNotEmpty()) {
            val prev = scSearchHistoryStack.removeAt(scSearchHistoryStack.lastIndex)
            scQuery = prev.query
            lastCompletedScQuery = prev.query
            scFoundArtist = prev.artist
            scSearchResults = prev.results
            settingsDataStore.saveSoundCloudSearchStateSync(prev.query, prev.artist, prev.results)
        } else {
            scQuery = ""
            lastCompletedScQuery = ""
            scFoundArtist = null
            scSearchResults = emptyList()
            settingsDataStore.saveSoundCloudSearchStateSync("", null, emptyList())
        }
    }

    fun openSoundCloudArtist(artist: YouTubeArtistResult) {
        scArtistLoadJob?.cancel()
        scAlbumLoadJob?.cancel()
        scMoreRepostsJob?.cancel()
        scIsLoadingMoreReposts = false
        resetScArtistSubViews()
        scViewingArtist = artist
        scViewingAlbum = null
        scIsLoadingArtistDetails = true
        scIsLoadingAlbumTracks = false
        scArtistTracks = emptyList()
        scArtistAlbums = emptyList()
        scArtistPlaylists = emptyList()
        scArtistRepostTracks = emptyList()
        scArtistRepostPlaylists = emptyList()
        scArtistRelatedArtists = emptyList()
        scArtistNewRelease = null
        scArtistRepostsNextHref = null
        scAllArtistSongs = emptyList()
        scAllArtistAlbums = emptyList()
        scArtistSongsEndpoint = null
        scArtistAlbumsEndpoint = null
        scArtistLoadJob = scope.launch {
            try {
                val res = SoundCloudClient.getArtistDetails(artist.name, artist.url)
                res.onSuccess { details ->
                    scArtistTracks = details.songs
                    scArtistAlbums = details.albums
                    scArtistPlaylists = details.playlists
                    scArtistRepostTracks = details.reposts
                    scArtistRepostPlaylists = details.repostedPlaylists
                    scArtistRelatedArtists = details.relatedArtists
                    scArtistNewRelease = details.newRelease
                    scArtistRepostsNextHref = details.repostsEndpoint?.params
                    scArtistSongsEndpoint = details.songsEndpoint
                    scArtistAlbumsEndpoint = details.albumsEndpoint
                }.onFailure { err ->
                    SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                scIsLoadingArtistDetails = false
            }
        }
    }

    fun openArtistByName(rawArtistName: String, primaryArtist: String) {
        scArtistLoadJob?.cancel()
        scAlbumLoadJob?.cancel()
        resetScArtistSubViews()
        scViewingAlbum = null
        scArtistTracks = emptyList()
        scArtistAlbums = emptyList()
        scArtistPlaylists = emptyList()
        scArtistRepostTracks = emptyList()
        scArtistRepostPlaylists = emptyList()
        scArtistRelatedArtists = emptyList()
        scAllArtistSongs = emptyList()
        scAllArtistAlbums = emptyList()
        scArtistSongsEndpoint = null
        scArtistAlbumsEndpoint = null
        scViewingArtist = YouTubeArtistResult(
            name = cleanArtistDisplayName(rawArtistName).ifBlank { primaryArtist },
            url = "",
            thumbnailUrl = null
        )
        scIsLoadingArtistDetails = true

        scArtistLoadJob = scope.launch {
            try {
                val resolved = SoundCloudClient.findArtistByName(primaryArtist)
                if (resolved != null) {
                    openSoundCloudArtist(resolved)
                } else {
                    scViewingArtist = null
                    scIsLoadingArtistDetails = false
                    SpatialToastManager.show("No se encontró el perfil de $primaryArtist en SoundCloud")
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                scViewingArtist = null
                scIsLoadingArtistDetails = false
                SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
            }
        }
    }

    fun loadMoreScArtistReposts() {
        val nextHref = scArtistRepostsNextHref ?: return
        val artistName = scViewingArtist?.name ?: "SoundCloud"
        if (scIsLoadingMoreReposts) return
        scIsLoadingMoreReposts = true
        scMoreRepostsJob?.cancel()
        scMoreRepostsJob = scope.launch {
            try {
                val res = SoundCloudClient.loadMoreArtistReposts(nextHref, artistName)
                res.onSuccess { (newTracks, newPlaylists, nextUrl) ->
                    if (newTracks.isNotEmpty()) {
                        val seen = scArtistRepostTracks.map { it.url }.toHashSet()
                        val addTracks = newTracks.filter { seen.add(it.url) }
                        scArtistRepostTracks = scArtistRepostTracks + addTracks
                    }
                    if (newPlaylists.isNotEmpty()) {
                        val seenPl = scArtistRepostPlaylists.map { it.url }.toHashSet()
                        val addPls = newPlaylists.filter { seenPl.add(it.url) }
                        scArtistRepostPlaylists = scArtistRepostPlaylists + addPls
                    }
                    scArtistRepostsNextHref = nextUrl
                }.onFailure { err ->
                    SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                scIsLoadingMoreReposts = false
            }
        }
    }

    fun closeSoundCloudArtist() {
        scArtistLoadJob?.cancel()
        scAlbumLoadJob?.cancel()
        scMoreRepostsJob?.cancel()
        scIsLoadingMoreReposts = false
        resetScArtistSubViews()
        scIsLoadingArtistDetails = false
        scIsLoadingAlbumTracks = false
        scViewingArtist = null
        scArtistTracks = emptyList()
        scArtistAlbums = emptyList()
        scArtistPlaylists = emptyList()
        scArtistRepostTracks = emptyList()
        scArtistRepostPlaylists = emptyList()
        scArtistRelatedArtists = emptyList()
        scArtistNewRelease = null
        scArtistRepostsNextHref = null
        scAllArtistSongs = emptyList()
        scAllArtistAlbums = emptyList()
        scArtistSongsEndpoint = null
        scArtistAlbumsEndpoint = null
    }

    fun openAllScArtistSongs() {
        val artist = scViewingArtist ?: return
        scAllAlbumsLoadJob?.cancel()
        scIsLoadingAllArtistAlbums = false
        scViewingAllArtistAlbums = false
        scViewingAllArtistSongs = true
        if (scAllArtistSongs.isNotEmpty()) return

        val endpoint = scArtistSongsEndpoint
        if (endpoint == null) {
            scAllArtistSongs = scArtistTracks
            return
        }
        scAllSongsLoadJob?.cancel()
        scIsLoadingAllArtistSongs = true
        scAllSongsLoadJob = scope.launch {
            try {
                val res = SoundCloudClient.getAllArtistSongs(endpoint, fallbackArtist = artist.name)
                res.onSuccess { list ->
                    scAllArtistSongs = if (list.isNotEmpty()) list else scArtistTracks
                }.onFailure { err ->
                    if (scAllArtistSongs.isEmpty()) scAllArtistSongs = scArtistTracks
                    SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                if (scAllArtistSongs.isEmpty()) scAllArtistSongs = scArtistTracks
                SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                scIsLoadingAllArtistSongs = false
            }
        }
    }

    fun closeAllScArtistSongs() {
        scAllSongsLoadJob?.cancel()
        scIsLoadingAllArtistSongs = false
        scViewingAllArtistSongs = false
    }

    fun openAllScArtistAlbums() {
        val artist = scViewingArtist ?: return
        scAllSongsLoadJob?.cancel()
        scIsLoadingAllArtistSongs = false
        scViewingAllArtistSongs = false
        scViewingAllArtistAlbums = true
        if (scAllArtistAlbums.isNotEmpty()) return

        val endpoint = scArtistAlbumsEndpoint
        if (endpoint == null) {
            scAllArtistAlbums = scArtistAlbums
            return
        }
        scAllAlbumsLoadJob?.cancel()
        scIsLoadingAllArtistAlbums = true
        scAllAlbumsLoadJob = scope.launch {
            try {
                val res = SoundCloudClient.getAllArtistAlbums(endpoint, scArtistAlbums, fallbackArtist = artist.name)
                res.onSuccess { list ->
                    scAllArtistAlbums = list
                }.onFailure { err ->
                    scAllArtistAlbums = scArtistAlbums
                    SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                scAllArtistAlbums = scArtistAlbums
                SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                scIsLoadingAllArtistAlbums = false
            }
        }
    }

    fun closeAllScArtistAlbums() {
        scAllAlbumsLoadJob?.cancel()
        scIsLoadingAllArtistAlbums = false
        scViewingAllArtistAlbums = false
    }

    private fun openSoundCloudAlbumFromUrl(url: String) {
        scAlbumLoadJob?.cancel()
        val placeholder = YouTubeAlbumResult(
            title = "Cargando set...",
            artist = "SoundCloud",
            url = url,
            thumbnailUrl = null,
            trackCountText = "Cargando pistas..."
        )
        scViewingAlbum = placeholder
        scIsLoadingAlbumTracks = true
        scAlbumTracks = emptyList()
        scAlbumLoadJob = scope.launch {
            try {
                val res = SoundCloudClient.extractPlaylist(
                    playlistUrl = url,
                    fallbackArtist = "SoundCloud",
                    includeUnavailable = true
                )
                res.onSuccess { playlist ->
                    val playableCount = playlist.tracks.count { it.unavailableReason == null }
                    val meta = if (playableCount < playlist.tracks.size) {
                        "$playableCount/${playlist.tracks.size} reproducibles"
                    } else {
                        "${playlist.tracks.size} canciones"
                    }
                    scViewingAlbum = placeholder.copy(
                        title = playlist.title,
                        artist = playlist.uploader,
                        thumbnailUrl = playlist.bannerUrl,
                        trackCountText = meta
                    )
                    scAlbumTracks = playlist.tracks
                }.onFailure { err ->
                    scViewingAlbum = null
                    val msg = YouTubeHelper.getFriendlyErrorMessage(err, context)
                    scSearchError = msg
                    SpatialToastManager.show(msg)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                scViewingAlbum = null
                val msg = YouTubeHelper.getFriendlyErrorMessage(t, context)
                scSearchError = msg
                SpatialToastManager.show(msg)
            } finally {
                scIsLoadingAlbumTracks = false
            }
        }
    }

    fun openSoundCloudAlbum(album: YouTubeAlbumResult) {
        scAlbumLoadJob?.cancel()
        scViewingAlbum = album
        scIsLoadingAlbumTracks = true
        scAlbumTracks = emptyList()
        scAlbumLoadJob = scope.launch {
            try {
                val res = SoundCloudClient.extractPlaylist(
                    playlistUrl = album.url,
                    fallbackArtist = album.artist,
                    includeUnavailable = true
                )
                res.onSuccess { playlist ->
                    val playableCount = playlist.tracks.count { it.unavailableReason == null }
                    val meta = if (playableCount < playlist.tracks.size) {
                        "$playableCount/${playlist.tracks.size} reproducibles"
                    } else {
                        "${playlist.tracks.size} canciones"
                    }
                    scAlbumTracks = playlist.tracks
                    scViewingAlbum = album.copy(
                        title = playlist.title.ifBlank { album.title },
                        artist = playlist.uploader.ifBlank { album.artist },
                        thumbnailUrl = album.thumbnailUrl ?: playlist.bannerUrl,
                        trackCountText = meta
                    )
                }.onFailure { err ->
                    scViewingAlbum = null
                    SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(err, context))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                scViewingAlbum = null
                SpatialToastManager.show(YouTubeHelper.getFriendlyErrorMessage(t, context))
            } finally {
                scIsLoadingAlbumTracks = false
            }
        }
    }

    fun closeSoundCloudAlbum() {
        scAlbumLoadJob?.cancel()
        scIsLoadingAlbumTracks = false
        scViewingAlbum = null
    }

    fun loadSoundCloudHomeFeedIfNeeded(forceRefresh: Boolean = false) {
        if (scIsLoadingHomeFeed && !forceRefresh) return

        val cacheTtlMs = 4L * 60L * 60L * 1000L
        val cached = scHomeFeed
        if (!forceRefresh && cached != null && !cached.isEmpty) {
            val ageMs = System.currentTimeMillis() - cached.generatedAtMs
            if (ageMs in 0L..cacheTtlMs) return
        }

        val favoriteSongs = favoriteSongsProvider()
        val playlists = playlistsProvider()
        val recentUrls = recentSoundCloudSongs.map { it.url }
        val favScSongs = favoriteSongs.filter { NetworkClient.isSoundCloudUrl(it.sourceUrl) }
        val favUrls = favScSongs.mapNotNull { it.sourceUrl }
        val plScSongs = playlists.flatMap { it.songs }.filter { NetworkClient.isSoundCloudUrl(it.sourceUrl) }
        val plUrls = plScSongs.mapNotNull { it.sourceUrl }

        val seedPool = buildList {
            addAll(settingsDataStore.getTopScAffinityTrackUrls(10))
            addAll(recentUrls.take(10))
            addAll(favUrls.take(10))
            addAll(plUrls.take(10))
        }.distinct()

        val candidateArtistPool = buildList {
            addAll(settingsDataStore.getTopScAffinityArtists(15))
            favScSongs.forEach { extractCleanSeedArtist(it.artist)?.let(::add) }
            recentSoundCloudSongs.forEach { extractCleanSeedArtist(it.uploader)?.let(::add) }
            plScSongs.take(20).forEach { extractCleanSeedArtist(it.artist)?.let(::add) }
        }.distinctBy { it.lowercase() }

        if (seedPool.isEmpty() && candidateArtistPool.isEmpty()) return

        if (!YouTubeHelper.isNetworkAvailable(context)) {
            if (forceRefresh) SpatialToastManager.show("No hay conexión a internet")
            return
        }

        val seedUrls = if (forceRefresh && seedPool.size > 3) {
            seedPool.shuffled().take(3)
        } else {
            seedPool.take(3)
        }

        val recentSeeds = settingsDataStore.getRecentScDiscoverySeeds().map { it.lowercase() }.toMutableSet()
        val currentFeatured = scHomeFeed?.becauseArtistName?.lowercase()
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

        scHomeFeedJob?.cancel()
        scIsLoadingHomeFeed = true
        scHomeFeedError = null
        scHomeFeedJob = scope.launch {
            try {
                val res = SoundCloudClient.buildPersonalizedHomeFeed(
                    seedTrackUrls = seedUrls,
                    discoveryArtistCandidates = discoveryCandidates,
                    recentlyExcludedUrls = recentUrls.toSet(),
                    favoriteUrls = favUrls.toSet()
                )
                res.onSuccess { feed ->
                    scHomeFeed = feed
                    scHomeFeedError = null
                    settingsDataStore.saveCachedScHomeFeedSync(feed)
                    feed.becauseArtistName?.let { settingsDataStore.pushScDiscoverySeed(it) }
                }.onFailure { err ->
                    val msg = YouTubeHelper.getFriendlyErrorMessage(err, context)
                    if (scHomeFeed == null) scHomeFeedError = msg
                    if (forceRefresh) SpatialToastManager.show(msg)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (t: Throwable) {
                val msg = YouTubeHelper.getFriendlyErrorMessage(t, context)
                if (scHomeFeed == null) scHomeFeedError = msg
                if (forceRefresh) SpatialToastManager.show(msg)
            } finally {
                scIsLoadingHomeFeed = false
            }
        }
    }

    fun resetSoundCloudToHome() {
        scArtistLoadJob?.cancel()
        scAlbumLoadJob?.cancel()
        resetScArtistSubViews()
        scIsLoadingArtistDetails = false
        scIsLoadingAlbumTracks = false
        scViewingArtist = null
        scViewingAlbum = null
        scSearchError = null
        scAllArtistSongs = emptyList()
        scAllArtistAlbums = emptyList()
        scArtistSongsEndpoint = null
        scArtistAlbumsEndpoint = null
        scLoadMoreJob?.cancel()
        scSearchNextHref = null
        scIsLoadingMoreSearch = false
        scSearchReachedEnd = false
        scSearchHistoryStack.clear()
        scQuery = ""
        lastCompletedScQuery = ""
        scFoundArtist = null
        scSearchResults = emptyList()
        settingsDataStore.saveSoundCloudSearchStateSync("", null, emptyList())
    }
}

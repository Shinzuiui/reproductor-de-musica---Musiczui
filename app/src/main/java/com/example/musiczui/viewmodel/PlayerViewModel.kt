package com.example.musiczui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.CustomDspPreset
import com.example.musiczui.data.GitHubReleaseInfo
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.data.SettingsDataStore
import com.example.musiczui.model.ArtistNewRelease
import com.example.musiczui.model.AudioOutputRoute
import com.example.musiczui.model.GlobalHistoryEntry
import com.example.musiczui.model.ListeningStats
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.PlaylistDownloadState
import com.example.musiczui.model.PlaylistSortMode
import com.example.musiczui.model.SavedAlbum
import com.example.musiczui.model.Song
import com.example.musiczui.model.WaveformData
import com.example.musiczui.model.YouTubeAlbumResult
import com.example.musiczui.model.YouTubeArtistResult
import com.example.musiczui.model.YouTubeHomeFeed
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.theme.ArtworkEffect
import com.example.musiczui.ui.theme.SpatialThemeMode
import com.example.musiczui.util.SpatialToastManager
import com.example.musiczui.util.extractPrimaryArtistName
import com.example.musiczui.viewmodel.controllers.AppMaintenanceController
import com.example.musiczui.viewmodel.controllers.DspAndEqController
import com.example.musiczui.viewmodel.controllers.LibraryController
import com.example.musiczui.viewmodel.controllers.PlaybackController
import com.example.musiczui.viewmodel.controllers.SoundCloudBrowseController
import com.example.musiczui.viewmodel.controllers.YouTubeBrowseController

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsDataStore = SettingsDataStore(context)

    private val context get() = getApplication<Application>()

    // Controladores de dominio (@Stable)
    val dsp: DspAndEqController = DspAndEqController(
        scope = viewModelScope,
        settingsDataStore = settingsDataStore,
        mediaControllerProvider = { playback.activeMediaController },
        isAbLoopActiveProvider = { playback.isLoopActive && playback.loopA != null && playback.loopB != null }
    )
    val maintenance: AppMaintenanceController = AppMaintenanceController(
        context = context,
        scope = viewModelScope,
        settingsDataStore = settingsDataStore,
        dspController = dsp,
        libraryProvider = { library },
        onPlayerSheetOpenChanged = { playback.refreshTickerAndMetering() }
    )
    val library: LibraryController = LibraryController(
        context = context,
        scope = viewModelScope,
        settingsDataStore = settingsDataStore,
        currentSongProvider = { playback.currentSong },
        onRefreshCacheSize = { maintenance.refreshCacheSize() },
        onOpenSavedAlbum = ::handleOpenSavedAlbum
    )
    val youtube: YouTubeBrowseController = YouTubeBrowseController(
        context = context,
        scope = viewModelScope,
        settingsDataStore = settingsDataStore,
        favoriteSongsProvider = { library.favoriteSongs },
        playlistsProvider = { library.playlists }
    )
    val soundcloud: SoundCloudBrowseController = SoundCloudBrowseController(
        context = context,
        scope = viewModelScope,
        settingsDataStore = settingsDataStore,
        favoriteSongsProvider = { library.favoriteSongs },
        playlistsProvider = { library.playlists }
    )
    val playback: PlaybackController = PlaybackController(
        context = context,
        scope = viewModelScope,
        settingsDataStore = settingsDataStore,
        isPlayerSheetOpenProvider = { maintenance.isPlayerSheetOpen },
        isExtractingRemoteStreamProvider = { youtube.ytIsExtractingStream || soundcloud.scIsExtractingStream },
        currentDspSpeedProvider = { dsp.speed },
        onApplyDspToHardware = { dsp.applyCurrentDspToHardware() },
        onCurrentSongChanged = { library.refreshCurrentSongFavorite(it) },
        onRecordGlobalHistory = { maintenance.recordGlobalHistory(it) },
        onRecordRecentRemoteSong = ::recordRecentRemoteSong,
        onRefreshCacheSize = { maintenance.refreshCacheSize() }
    )

    init {
        dsp.start()
        playback.start()
        library.start()
        youtube.start()
        maintenance.start()
    }

    override fun onCleared() {
        super.onCleared()
        playback.release()
    }

    private fun handleOpenSavedAlbum(saved: SavedAlbum) {
        val albumResult = saved.toYouTubeAlbumResult()
        if (saved.source == MusicSource.SOUNDCLOUD) {
            maintenance.updateSelectedTab(2)
            soundcloud.openSoundCloudAlbum(albumResult)
        } else {
            maintenance.updateSelectedTab(1)
            youtube.openYouTubeAlbum(albumResult)
        }
    }

    private fun recordRecentRemoteSong(item: YouTubeSearchResult) {
        if (NetworkClient.isSoundCloudUrl(item.url)) {
            soundcloud.recordRecentSoundCloudSong(item)
        } else {
            youtube.recordRecentYouTubeSong(item)
        }
    }

    // --- COORDINACIÓN ENTRE CONTROLADORES ---

    fun openArtistFromPlayer(rawArtistName: String) {
        val primaryArtist = extractPrimaryArtistName(rawArtistName)
        if (primaryArtist == null) {
            SpatialToastManager.show("No hay información oficial del artista")
            return
        }
        if (!YouTubeHelper.isNetworkAvailable(context)) {
            SpatialToastManager.show("No hay conexión a internet")
            return
        }

        val isFromSoundCloud = NetworkClient.isSoundCloudUrl(playback.currentSong?.sourceUrl)
        if (isFromSoundCloud) {
            maintenance.updatePlayerSheetOpen(false)
            maintenance.updateSelectedTab(2)
            soundcloud.openArtistByName(rawArtistName, primaryArtist)
            return
        }

        maintenance.updatePlayerSheetOpen(false)
        maintenance.updateSelectedTab(1)
        youtube.openArtistByName(rawArtistName, primaryArtist)
    }

    fun openPlaybackOrigin() {
        val origin = playback.playbackOrigin ?: run {
            val src = playback.currentSong?.sourceUrl
            val targetTab = when {
                NetworkClient.isSoundCloudUrl(src) -> 2
                !src.isNullOrBlank() -> 1
                else -> 0
            }
            maintenance.updatePlayerSheetOpen(false)
            maintenance.updateSelectedTab(targetTab)
            return
        }
        maintenance.updatePlayerSheetOpen(false)
        when (origin.kind) {
            PlaybackOriginKind.LOCAL -> maintenance.updateSelectedTab(0)
            PlaybackOriginKind.YOUTUBE_HOME,
            PlaybackOriginKind.YOUTUBE_SEARCH -> {
                maintenance.updateSelectedTab(1)
                youtube.closeYouTubeAlbum()
                youtube.closeYouTubeArtist()
            }
            PlaybackOriginKind.YOUTUBE_ARTIST -> {
                maintenance.updateSelectedTab(1)
                origin.artist?.let { art ->
                    if (youtube.ytViewingArtist?.url != art.url || youtube.ytViewingAlbum != null) {
                        youtube.openYouTubeArtist(art)
                    }
                }
            }
            PlaybackOriginKind.YOUTUBE_ALBUM -> {
                maintenance.updateSelectedTab(1)
                origin.album?.let { alb ->
                    if (youtube.ytViewingAlbum?.url != alb.url) {
                        youtube.openYouTubeAlbum(alb)
                    }
                }
            }
            PlaybackOriginKind.SOUNDCLOUD_HOME,
            PlaybackOriginKind.SOUNDCLOUD_SEARCH -> {
                maintenance.updateSelectedTab(2)
                soundcloud.closeSoundCloudAlbum()
                soundcloud.closeSoundCloudArtist()
            }
            PlaybackOriginKind.SOUNDCLOUD_ARTIST -> {
                maintenance.updateSelectedTab(2)
                origin.artist?.let { art ->
                    if (soundcloud.scViewingArtist?.url != art.url || soundcloud.scViewingAlbum != null) {
                        soundcloud.openSoundCloudArtist(art)
                    }
                }
            }
            PlaybackOriginKind.SOUNDCLOUD_ALBUM -> {
                maintenance.updateSelectedTab(2)
                origin.album?.let { alb ->
                    if (soundcloud.scViewingAlbum?.url != alb.url) {
                        soundcloud.openSoundCloudAlbum(alb)
                    }
                }
            }
            PlaybackOriginKind.PLAYLIST,
            PlaybackOriginKind.FAVORITES -> {
                maintenance.updateSelectedTab(3)
                library.updateSelectedPlaylistId(origin.playlistId)
            }
        }
    }

    fun searchTrackOnYouTubeFromSoundCloud(rawQuery: String) {
        val clean = rawQuery.trim()
        if (clean.isBlank()) return
        if (!YouTubeHelper.isYouTubeSupported) {
            SpatialToastManager.show("YouTube no disponible en esta versión")
            return
        }
        youtube.closeYouTubeAlbum()
        youtube.closeYouTubeArtist()
        maintenance.updateSelectedTab(1)
        youtube.updateYtQuery(clean)
        youtube.submitYouTubeSearchOrUrl { song, pending ->
            playback.updatePlaybackOrigin(PlaybackOrigin(PlaybackOriginKind.YOUTUBE_SEARCH, "YouTube"))
            playback.playYouTubeWithQueue(song, pending)
            maintenance.updatePlayerSheetOpen(true)
        }
    }

    // --- DELEGADOS TEMPORALES DE PROPIEDADES (eliminados en Etapa 8) ---

    // PlaybackController
    val sleepTimerRemainingSeconds: Long? get() = playback.sleepTimerRemainingSeconds
    val isSleepTimerAtEndOfSong: Boolean get() = playback.isSleepTimerAtEndOfSong
    val isSleepTimerActive: Boolean get() = playback.isSleepTimerActive
    val currentSong: Song? get() = playback.currentSong
    val isPlaying: Boolean get() = playback.isPlaying
    val currentPosition: Long get() = playback.currentPosition
    val totalDuration: Long get() = playback.totalDuration
    val queueList: SnapshotStateList<Song> get() = playback.queueList
    val currentQueueIndex: Int get() = playback.currentQueueIndex
    val isShuffleEnabled: Boolean get() = playback.isShuffleEnabled
    val repeatMode: Int get() = playback.repeatMode
    val pendingYouTubeQueue: SnapshotStateList<YouTubeSearchResult> get() = playback.pendingYouTubeQueue
    val pendingPreviousRemoteTracks: SnapshotStateList<YouTubeSearchResult> get() = playback.pendingPreviousRemoteTracks
    val hasPendingPreviousRemote: Boolean get() = playback.hasPendingPreviousRemote
    val isPlaybackBuffering: Boolean get() = playback.isPlaybackBuffering
    val isPlayButtonLoading: Boolean get() = playback.isPlayButtonLoading
    val loopA: Long? get() = playback.loopA
    val loopB: Long? get() = playback.loopB
    val isLoopActive: Boolean get() = playback.isLoopActive
    val liveAudioLevel: Float get() = playback.liveAudioLevel
    val playbackOrigin: PlaybackOrigin? get() = playback.playbackOrigin
    val currentWaveform: WaveformData? get() = playback.currentWaveform

    // DspAndEqController
    val speed: Float get() = dsp.speed
    val pitchSemiTones: Float get() = dsp.pitchSemiTones
    val reverbWet: Float get() = dsp.reverbWet
    val isVinylLinked: Boolean get() = dsp.isVinylLinked
    val isFormantPreserved: Boolean get() = dsp.isFormantPreserved
    val transientMode: Int get() = dsp.transientMode
    val reverbRoomSize: Float get() = dsp.reverbRoomSize
    val reverbLowCutHz: Float get() = dsp.reverbLowCutHz
    val reverbHighCutHz: Float get() = dsp.reverbHighCutHz
    val reverbPreDelayMs: Float get() = dsp.reverbPreDelayMs
    val spatialMode: Int get() = dsp.spatialMode
    val spatialIntensity: Float get() = dsp.spatialIntensity
    val normalizationEnabled: Boolean get() = dsp.normalizationEnabled
    val crossfadeSeconds: Int get() = dsp.crossfadeSeconds
    val autoRouteProfilesEnabled: Boolean get() = dsp.autoRouteProfilesEnabled
    val currentOutputRoute: AudioOutputRoute get() = dsp.currentOutputRoute
    val customDspPresets: SnapshotStateList<CustomDspPreset> get() = dsp.customDspPresets
    val isEqEnabled: Boolean get() = dsp.isEqEnabled
    val eqBandFrequencies: SnapshotStateList<Int> get() = dsp.eqBandFrequencies
    val eqBandLevels: SnapshotStateList<Int> get() = dsp.eqBandLevels
    val eqMinLevel: Int get() = dsp.eqMinLevel
    val eqMaxLevel: Int get() = dsp.eqMaxLevel
    val bassBoostStrength: Float get() = dsp.bassBoostStrength
    val eqPresets: SnapshotStateList<String> get() = dsp.eqPresets
    val preAmpGainDb: Float get() = dsp.preAmpGainDb

    // AppMaintenanceController
    val paletteCache: SnapshotStateMap<Long, Color> get() = maintenance.paletteCache
    val secondaryPaletteCache: SnapshotStateMap<Long, Color> get() = maintenance.secondaryPaletteCache
    val selectedTab: Int get() = maintenance.selectedTab
    val isPlayerSheetOpen: Boolean get() = maintenance.isPlayerSheetOpen
    val selectedThemeMode: SpatialThemeMode get() = maintenance.selectedThemeMode
    val waveformZoomLevel: Float get() = maintenance.waveformZoomLevel
    val artworkEffect: ArtworkEffect get() = maintenance.artworkEffect
    val globalHistory: SnapshotStateList<GlobalHistoryEntry> get() = maintenance.globalHistory
    val listeningStats: ListeningStats get() = maintenance.listeningStats
    val isCheckingUpdate: Boolean get() = maintenance.isCheckingUpdate
    val updateError: String? get() = maintenance.updateError
    val latestRelease: GitHubReleaseInfo? get() = maintenance.latestRelease
    val isDownloadingUpdate: Boolean get() = maintenance.isDownloadingUpdate
    val updateDownloadProgress: Float get() = maintenance.updateDownloadProgress
    val cacheSizeFormatted: String get() = maintenance.cacheSizeFormatted
    val cacheMaxMb: Int get() = maintenance.cacheMaxMb
    val cacheUsedMb: Float get() = maintenance.cacheUsedMb
    val offlineUsedMb: Float get() = maintenance.offlineUsedMb

    // LibraryController
    val selectedPlaylistId: String? get() = library.selectedPlaylistId
    val playlistPendingNewCounts: SnapshotStateMap<String, Int> get() = library.playlistPendingNewCounts
    val favoriteSongs: SnapshotStateList<Song> get() = library.favoriteSongs
    val isCurrentSongFavorite: Boolean get() = library.isCurrentSongFavorite
    val downloadState: PlaylistDownloadState get() = library.downloadState
    val playlists: SnapshotStateList<Playlist> get() = library.playlists
    val savedAlbums: SnapshotStateList<SavedAlbum> get() = library.savedAlbums
    val syncingPlaylistIds: Set<String> get() = library.syncingPlaylistIds

    // YouTubeBrowseController
    val ytQuery: String get() = youtube.ytQuery
    val canGoBackInYouTubeSearch: Boolean get() = youtube.canGoBackInYouTubeSearch
    val ytIsSearching: Boolean get() = youtube.ytIsSearching
    val ytIsExtractingStream: Boolean get() = youtube.ytIsExtractingStream
    val ytSearchError: String? get() = youtube.ytSearchError
    val ytIsLoadingMoreSearch: Boolean get() = youtube.ytIsLoadingMoreSearch
    val ytSearchReachedEnd: Boolean get() = youtube.ytSearchReachedEnd
    val ytSearchResults: List<YouTubeSearchResult> get() = youtube.ytSearchResults
    val ytFoundArtist: YouTubeArtistResult? get() = youtube.ytFoundArtist
    val ytViewingArtist: YouTubeArtistResult? get() = youtube.ytViewingArtist
    val ytArtistTracks: List<YouTubeSearchResult> get() = youtube.ytArtistTracks
    val ytArtistAlbums: List<YouTubeAlbumResult> get() = youtube.ytArtistAlbums
    val ytArtistSingles: List<YouTubeAlbumResult> get() = youtube.ytArtistSingles
    val ytArtistNewRelease: ArtistNewRelease? get() = youtube.ytArtistNewRelease
    val ytViewingAllArtistSongs: Boolean get() = youtube.ytViewingAllArtistSongs
    val ytViewingAllArtistAlbums: Boolean get() = youtube.ytViewingAllArtistAlbums
    val ytAllArtistSongs: List<YouTubeSearchResult> get() = youtube.ytAllArtistSongs
    val ytAllArtistAlbums: List<YouTubeAlbumResult> get() = youtube.ytAllArtistAlbums
    val ytIsLoadingAllArtistSongs: Boolean get() = youtube.ytIsLoadingAllArtistSongs
    val ytIsLoadingAllArtistAlbums: Boolean get() = youtube.ytIsLoadingAllArtistAlbums
    val ytIsLoadingArtistDetails: Boolean get() = youtube.ytIsLoadingArtistDetails
    val ytViewingAlbum: YouTubeAlbumResult? get() = youtube.ytViewingAlbum
    val ytAlbumTracks: List<YouTubeSearchResult> get() = youtube.ytAlbumTracks
    val ytIsLoadingAlbumTracks: Boolean get() = youtube.ytIsLoadingAlbumTracks
    val ytHomeFeed: YouTubeHomeFeed? get() = youtube.ytHomeFeed
    val ytIsLoadingHomeFeed: Boolean get() = youtube.ytIsLoadingHomeFeed
    val ytHomeFeedError: String? get() = youtube.ytHomeFeedError
    val recentYouTubeSongs: SnapshotStateList<YouTubeSearchResult> get() = youtube.recentYouTubeSongs

    // SoundCloudBrowseController
    val scQuery: String get() = soundcloud.scQuery
    val canGoBackInSoundCloudSearch: Boolean get() = soundcloud.canGoBackInSoundCloudSearch
    val scIsSearching: Boolean get() = soundcloud.scIsSearching
    val scIsExtractingStream: Boolean get() = soundcloud.scIsExtractingStream
    val scSearchError: String? get() = soundcloud.scSearchError
    val scIsLoadingMoreSearch: Boolean get() = soundcloud.scIsLoadingMoreSearch
    val scSearchReachedEnd: Boolean get() = soundcloud.scSearchReachedEnd
    val scSearchResults: List<YouTubeSearchResult> get() = soundcloud.scSearchResults
    val scFoundArtist: YouTubeArtistResult? get() = soundcloud.scFoundArtist
    val scViewingArtist: YouTubeArtistResult? get() = soundcloud.scViewingArtist
    val scArtistTracks: List<YouTubeSearchResult> get() = soundcloud.scArtistTracks
    val scArtistAlbums: List<YouTubeAlbumResult> get() = soundcloud.scArtistAlbums
    val scArtistPlaylists: List<YouTubeAlbumResult> get() = soundcloud.scArtistPlaylists
    val scArtistRepostTracks: List<YouTubeSearchResult> get() = soundcloud.scArtistRepostTracks
    val scArtistRepostPlaylists: List<YouTubeAlbumResult> get() = soundcloud.scArtistRepostPlaylists
    val scArtistRelatedArtists: List<YouTubeArtistResult> get() = soundcloud.scArtistRelatedArtists
    val scArtistNewRelease: ArtistNewRelease? get() = soundcloud.scArtistNewRelease
    val scArtistRepostsNextHref: String? get() = soundcloud.scArtistRepostsNextHref
    val scIsLoadingMoreReposts: Boolean get() = soundcloud.scIsLoadingMoreReposts
    val scViewingAllArtistSongs: Boolean get() = soundcloud.scViewingAllArtistSongs
    val scViewingAllArtistAlbums: Boolean get() = soundcloud.scViewingAllArtistAlbums
    val scAllArtistSongs: List<YouTubeSearchResult> get() = soundcloud.scAllArtistSongs
    val scAllArtistAlbums: List<YouTubeAlbumResult> get() = soundcloud.scAllArtistAlbums
    val scIsLoadingAllArtistSongs: Boolean get() = soundcloud.scIsLoadingAllArtistSongs
    val scIsLoadingAllArtistAlbums: Boolean get() = soundcloud.scIsLoadingAllArtistAlbums
    val scIsLoadingArtistDetails: Boolean get() = soundcloud.scIsLoadingArtistDetails
    val scViewingAlbum: YouTubeAlbumResult? get() = soundcloud.scViewingAlbum
    val scAlbumTracks: List<YouTubeSearchResult> get() = soundcloud.scAlbumTracks
    val scIsLoadingAlbumTracks: Boolean get() = soundcloud.scIsLoadingAlbumTracks
    val scHomeFeed: YouTubeHomeFeed? get() = soundcloud.scHomeFeed
    val scIsLoadingHomeFeed: Boolean get() = soundcloud.scIsLoadingHomeFeed
    val scHomeFeedError: String? get() = soundcloud.scHomeFeedError
    val recentSoundCloudSongs: SnapshotStateList<YouTubeSearchResult> get() = soundcloud.recentSoundCloudSongs

    // --- DELEGADOS TEMPORALES DE ACCIONES (eliminados en Etapa 8) ---

    // PlaybackController
    fun setUiForeground(foreground: Boolean): Unit = playback.setUiForeground(foreground)
    fun playShuffledQueue(queue: List<Song>): Unit = playback.playShuffledQueue(queue)
    fun playSongQueue(
        selectedSong: Song,
        queue: List<Song>,
        shuffleStart: Boolean = false,
        clearPendingYouTube: Boolean = true
    ): Unit = playback.playSongQueue(selectedSong, queue, shuffleStart, clearPendingYouTube)
    fun playYouTubeWithQueue(
        firstSong: Song,
        pendingTracks: List<YouTubeSearchResult>,
        previousTracks: List<YouTubeSearchResult> = emptyList(),
        shuffleAlbum: Boolean = false
    ): Unit = playback.playYouTubeWithQueue(firstSong, pendingTracks, previousTracks, shuffleAlbum)
    fun prefetchNextYouTubeTrack(): Unit = playback.prefetchNextYouTubeTrack()
    fun playPendingYouTubeTrack(pendingIndex: Int, autoAdvanceSkipLimit: Int = 0): Unit =
        playback.playPendingYouTubeTrack(pendingIndex, autoAdvanceSkipLimit)
    fun playNextInQueue(songToInsert: Song): Unit = playback.playNextInQueue(songToInsert)
    fun addToEndOfQueue(songToAdd: Song): Unit = playback.addToEndOfQueue(songToAdd)
    fun skipToQueueIndex(targetIndex: Int): Unit = playback.skipToQueueIndex(targetIndex)
    fun moveQueueItem(fromIndex: Int, toIndex: Int): Unit = playback.moveQueueItem(fromIndex, toIndex)
    fun movePendingYouTubeItem(fromIndex: Int, toIndex: Int): Unit = playback.movePendingYouTubeItem(fromIndex, toIndex)
    fun moveQueueItemToNext(fromIndex: Int): Unit = playback.moveQueueItemToNext(fromIndex)
    fun removeQueueItem(indexToRemove: Int): Unit = playback.removeQueueItem(indexToRemove)
    fun togglePlayPause(): Unit = playback.togglePlayPause()
    fun skipToNextTrack(): Unit = playback.skipToNextTrack()
    fun skipToPreviousTrack(): Unit = playback.skipToPreviousTrack()
    fun skipToPreviousTrackDirect(): Unit = playback.skipToPreviousTrackDirect()
    fun updatePlaybackOrigin(origin: PlaybackOrigin): Unit = playback.updatePlaybackOrigin(origin)
    fun seekTo(positionMs: Long): Unit = playback.seekTo(positionMs)
    fun toggleShuffle(): Unit = playback.toggleShuffle()
    fun toggleRepeat(): Unit = playback.toggleRepeat()
    fun setLoopA(): Unit = playback.setLoopA()
    fun setLoopB(): Unit = playback.setLoopB()
    fun toggleLoop(): Unit = playback.toggleLoop()
    fun clearLoop(): Unit = playback.clearLoop()
    fun setSleepTimer(minutes: Int): Unit = playback.setSleepTimer(minutes)
    fun setSleepTimerEndOfSong(): Unit = playback.setSleepTimerEndOfSong()
    fun cancelSleepTimer(): Unit = playback.cancelSleepTimer()

    // DspAndEqController
    fun updatePreAmpGain(newGainDb: Float): Unit = dsp.updatePreAmpGain(newGainDb)
    fun toggleNormalization(): Unit = dsp.toggleNormalization()
    fun updateCrossfadeSeconds(seconds: Int): Unit = dsp.updateCrossfadeSeconds(seconds)
    fun toggleAutoRouteProfiles(): Unit = dsp.toggleAutoRouteProfiles()
    fun saveCustomDspPreset(rawName: String): Unit = dsp.saveCustomDspPreset(rawName)
    fun applyCustomDspPreset(preset: CustomDspPreset): Unit = dsp.applyCustomDspPreset(preset)
    fun deleteCustomDspPreset(presetId: String): Unit = dsp.deleteCustomDspPreset(presetId)
    fun syncEqualizerFromHardware(): Unit = dsp.syncEqualizerFromHardware()
    fun setEqualizerEnabled(enabled: Boolean): Unit = dsp.setEqualizerEnabled(enabled)
    fun setBandLevel(bandIndex: Int, level: Int): Unit = dsp.setBandLevel(bandIndex, level)
    fun setBassBoost(strength: Float): Unit = dsp.setBassBoost(strength)
    fun applyEqPreset(presetIndex: Int): Unit = dsp.applyEqPreset(presetIndex)
    fun applyCurrentDspToHardware(): Unit = dsp.applyCurrentDspToHardware()
    fun updateTransientMode(mode: Int): Unit = dsp.updateTransientMode(mode)
    fun updateSpeed(newSpeed: Float): Unit = dsp.updateSpeed(newSpeed)
    fun updatePitch(newPitch: Float): Unit = dsp.updatePitch(newPitch)
    fun updateReverb(newReverb: Float): Unit = dsp.updateReverb(newReverb)
    fun updateReverbAdvanced(
        wet: Float = reverbWet,
        roomSize: Float = reverbRoomSize,
        lowCutHz: Float = reverbLowCutHz,
        highCutHz: Float = reverbHighCutHz,
        preDelayMs: Float = reverbPreDelayMs
    ): Unit = dsp.updateReverbAdvanced(
        wet = wet,
        roomSize = roomSize,
        lowCutHz = lowCutHz,
        highCutHz = highCutHz,
        preDelayMs = preDelayMs
    )
    fun applyReverbPreset(
        roomSize: Float,
        lowCutHz: Float,
        highCutHz: Float,
        preDelayMs: Float,
        wet: Float = reverbWet.takeIf { it > 0.05f } ?: 0.35f
    ): Unit = dsp.applyReverbPreset(
        roomSize = roomSize,
        lowCutHz = lowCutHz,
        highCutHz = highCutHz,
        preDelayMs = preDelayMs,
        wet = wet
    )
    fun updateSpatialMode(mode: Int): Unit = dsp.updateSpatialMode(mode)
    fun updateSpatialIntensity(intensity: Float): Unit = dsp.updateSpatialIntensity(intensity)
    fun toggleVinylLinked(): Unit = dsp.toggleVinylLinked()
    fun toggleFormant(): Unit = dsp.toggleFormant()
    fun applyPreset(newSpeed: Float, newPitch: Float, newReverb: Float): Unit =
        dsp.applyPreset(newSpeed, newPitch, newReverb)

    // AppMaintenanceController
    fun updateSelectedTab(index: Int): Unit = maintenance.updateSelectedTab(index)
    fun updatePlayerSheetOpen(open: Boolean): Unit = maintenance.updatePlayerSheetOpen(open)
    fun updateSpatialThemeMode(mode: SpatialThemeMode): Unit = maintenance.updateSpatialThemeMode(mode)
    fun updateArtworkEffect(effect: ArtworkEffect): Unit = maintenance.updateArtworkEffect(effect)
    fun updateWaveformZoomLevel(zoomLevel: Float): Unit = maintenance.updateWaveformZoomLevel(zoomLevel)
    fun recordGlobalHistory(song: Song): Unit = maintenance.recordGlobalHistory(song)
    fun clearGlobalHistory(): Unit = maintenance.clearGlobalHistory()
    fun refreshListeningStats(): Unit = maintenance.refreshListeningStats()
    fun resetListeningStats(): Unit = maintenance.resetListeningStats()
    fun exportBackupToUri(uri: Uri): Unit = maintenance.exportBackupToUri(uri)
    fun importBackupFromUri(uri: Uri): Unit = maintenance.importBackupFromUri(uri)
    fun checkForGitHubUpdate(): Unit = maintenance.checkForGitHubUpdate()
    fun downloadAndInstallUpdate(release: GitHubReleaseInfo): Unit = maintenance.downloadAndInstallUpdate(release)
    fun openReleasePage(url: String): Unit = maintenance.openReleasePage(url)
    fun refreshCacheSize(): Unit = maintenance.refreshCacheSize()
    fun updateCacheMaxMb(mb: Int): Unit = maintenance.updateCacheMaxMb(mb)
    fun clearYouTubeCache(): Unit = maintenance.clearYouTubeCache()

    // LibraryController
    fun updateSelectedPlaylistId(id: String?): Unit = library.updateSelectedPlaylistId(id)
    fun toggleFavorite(song: Song): Unit = library.toggleFavorite(song)
    fun clearAllOfflineDownloads(): Unit = library.clearAllOfflineDownloads()
    fun createPlaylist(name: String): Unit = library.createPlaylist(name)
    fun createPlaylistAndAddSong(name: String, song: Song): Unit = library.createPlaylistAndAddSong(name, song)
    fun renamePlaylist(id: String, newName: String): Unit = library.renamePlaylist(id, newName)
    fun removeFavoriteWithUndo(song: Song): Unit = library.removeFavoriteWithUndo(song)
    fun deletePlaylist(id: String): Unit = library.deletePlaylist(id)
    fun togglePinPlaylist(playlistId: String): Unit = library.togglePinPlaylist(playlistId)
    fun sortPlaylist(playlistId: String, mode: PlaylistSortMode): Unit = library.sortPlaylist(playlistId, mode)
    fun setPlaylistCustomArtwork(playlistId: String, sourceUri: Uri): Unit =
        library.setPlaylistCustomArtwork(playlistId, sourceUri)
    fun clearPlaylistCustomArtwork(playlistId: String): Unit = library.clearPlaylistCustomArtwork(playlistId)
    fun addSongsToPlaylist(playlistId: String, songs: List<Song>): Unit =
        library.addSongsToPlaylist(playlistId, songs)
    fun createPlaylistAndAddSongs(name: String, songs: List<Song>): Unit =
        library.createPlaylistAndAddSongs(name, songs)
    fun isAlbumSaved(url: String): Boolean = library.isAlbumSaved(url)
    fun toggleSaveAlbum(album: YouTubeAlbumResult, source: MusicSource): Unit =
        library.toggleSaveAlbum(album, source)
    fun togglePinSavedAlbum(url: String): Unit = library.togglePinSavedAlbum(url)
    fun removeSavedAlbum(url: String): Unit = library.removeSavedAlbum(url)
    fun openSavedAlbum(saved: SavedAlbum): Unit = library.openSavedAlbum(saved)
    fun addSongToPlaylist(playlistId: String, song: Song): Unit = library.addSongToPlaylist(playlistId, song)
    fun removeSongFromPlaylist(playlistId: String, songId: Long): Unit =
        library.removeSongFromPlaylist(playlistId, songId)
    fun movePlaylistSong(playlistId: String, fromIndex: Int, toIndex: Int): Unit =
        library.movePlaylistSong(playlistId, fromIndex, toIndex)
    fun restorePlaylistOrder(
        playlistId: String,
        originalSongs: List<Song>,
        originalCustomOrderKeys: List<String> = emptyList()
    ): Unit = library.restorePlaylistOrder(playlistId, originalSongs, originalCustomOrderKeys)
    fun downloadPlaylistOffline(playlistId: String): Unit = library.downloadPlaylistOffline(playlistId)
    fun cancelPlaylistDownload(playlistId: String): Unit = library.cancelPlaylistDownload(playlistId)
    fun removePlaylistOfflineDownload(playlistId: String): Unit =
        library.removePlaylistOfflineDownload(playlistId)
    fun importYouTubePlaylist(url: String, onComplete: ((Boolean, String) -> Unit)? = null): Unit =
        library.importYouTubePlaylist(url, onComplete)
    fun syncYouTubePlaylist(
        playlistId: String,
        overrideSourceUrl: String? = null,
        silent: Boolean = false,
        onComplete: ((Boolean, String) -> Unit)? = null
    ): Unit = library.syncYouTubePlaylist(playlistId, overrideSourceUrl, silent, onComplete)
    fun checkLinkedPlaylistForNewTracks(playlistId: String, force: Boolean = false): Unit =
        library.checkLinkedPlaylistForNewTracks(playlistId, force)

    // YouTubeBrowseController
    fun recordRecentYouTubeSong(yt: YouTubeSearchResult): Unit = youtube.recordRecentYouTubeSong(yt)
    fun clearRecentYouTubeSongs(): Unit = youtube.clearRecentYouTubeSongs()
    fun updateYtQuery(newQuery: String): Unit = youtube.updateYtQuery(newQuery)
    fun dismissYtSearchError(): Unit = youtube.dismissYtSearchError()
    fun loadYouTubeHomeFeedIfNeeded(forceRefresh: Boolean = false): Unit =
        youtube.loadYouTubeHomeFeedIfNeeded(forceRefresh)
    fun launchYouTubeItemExtraction(
        item: YouTubeSearchResult,
        fetchRelated: Boolean,
        loadingMessage: String = "Cargando audio...",
        onResolved: (Song, List<YouTubeSearchResult>) -> Unit
    ): Unit = youtube.launchYouTubeItemExtraction(item, fetchRelated, loadingMessage, onResolved)
    fun submitYouTubeSearchOrUrl(onPlayTrackWithQueue: (Song, List<YouTubeSearchResult>) -> Unit): Unit =
        youtube.submitYouTubeSearchOrUrl(onPlayTrackWithQueue)
    fun loadMoreYouTubeSearchResults(): Unit = youtube.loadMoreYouTubeSearchResults()
    fun goBackInYouTubeSearch(): Unit = youtube.goBackInYouTubeSearch()
    fun openYouTubeArtist(artist: YouTubeArtistResult): Unit = youtube.openYouTubeArtist(artist)
    fun closeYouTubeArtist(): Unit = youtube.closeYouTubeArtist()
    fun openAllArtistSongs(): Unit = youtube.openAllArtistSongs()
    fun closeAllArtistSongs(): Unit = youtube.closeAllArtistSongs()
    fun openAllArtistAlbums(): Unit = youtube.openAllArtistAlbums()
    fun closeAllArtistAlbums(): Unit = youtube.closeAllArtistAlbums()
    fun openYouTubeAlbum(album: YouTubeAlbumResult): Unit = youtube.openYouTubeAlbum(album)
    fun closeYouTubeAlbum(): Unit = youtube.closeYouTubeAlbum()
    fun resetYouTubeToHome(): Unit = youtube.resetYouTubeToHome()

    // SoundCloudBrowseController
    fun recordRecentSoundCloudSong(item: YouTubeSearchResult): Unit = soundcloud.recordRecentSoundCloudSong(item)
    fun clearRecentSoundCloudSongs(): Unit = soundcloud.clearRecentSoundCloudSongs()
    fun updateScQuery(query: String): Unit = soundcloud.updateScQuery(query)
    fun dismissScSearchError(): Unit = soundcloud.dismissScSearchError()
    fun launchSoundCloudItemExtraction(
        item: YouTubeSearchResult,
        fetchRelated: Boolean,
        loadingMessage: String = "Cargando audio...",
        onResolved: (Song, List<YouTubeSearchResult>) -> Unit
    ): Unit = soundcloud.launchSoundCloudItemExtraction(item, fetchRelated, loadingMessage, onResolved)
    fun submitSoundCloudSearchOrUrl(onPlayTrackWithQueue: (Song, List<YouTubeSearchResult>) -> Unit): Unit =
        soundcloud.submitSoundCloudSearchOrUrl(onPlayTrackWithQueue)
    fun loadMoreSoundCloudSearchResults(): Unit = soundcloud.loadMoreSoundCloudSearchResults()
    fun goBackInSoundCloudSearch(): Unit = soundcloud.goBackInSoundCloudSearch()
    fun openSoundCloudArtist(artist: YouTubeArtistResult): Unit = soundcloud.openSoundCloudArtist(artist)
    fun loadMoreScArtistReposts(): Unit = soundcloud.loadMoreScArtistReposts()
    fun closeSoundCloudArtist(): Unit = soundcloud.closeSoundCloudArtist()
    fun openAllScArtistSongs(): Unit = soundcloud.openAllScArtistSongs()
    fun closeAllScArtistSongs(): Unit = soundcloud.closeAllScArtistSongs()
    fun openAllScArtistAlbums(): Unit = soundcloud.openAllScArtistAlbums()
    fun closeAllScArtistAlbums(): Unit = soundcloud.closeAllScArtistAlbums()
    fun openSoundCloudAlbum(album: YouTubeAlbumResult): Unit = soundcloud.openSoundCloudAlbum(album)
    fun closeSoundCloudAlbum(): Unit = soundcloud.closeSoundCloudAlbum()
    fun loadSoundCloudHomeFeedIfNeeded(forceRefresh: Boolean = false): Unit =
        soundcloud.loadSoundCloudHomeFeedIfNeeded(forceRefresh)
    fun resetSoundCloudToHome(): Unit = soundcloud.resetSoundCloudToHome()
}

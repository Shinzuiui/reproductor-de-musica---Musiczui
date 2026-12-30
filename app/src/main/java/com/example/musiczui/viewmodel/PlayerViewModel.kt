package com.example.musiczui.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.musiczui.YouTubeHelper
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.data.SettingsDataStore
import com.example.musiczui.model.MusicSource
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.PlaybackOriginKind
import com.example.musiczui.model.SavedAlbum
import com.example.musiczui.model.YouTubeSearchResult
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
}

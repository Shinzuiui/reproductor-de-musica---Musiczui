package com.example.musiczui.ui.player

import android.net.Uri
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.example.musiczui.PlaybackService
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.model.Song
import com.example.musiczui.ui.components.SpatialAmbientBackdrop
import com.example.musiczui.ui.components.SpatialGlassIconButton
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.components.SpatialThemePickerButton
import com.example.musiczui.ui.player.components.ArtworkDeck
import com.example.musiczui.ui.player.components.DspStudioRack
import com.example.musiczui.ui.player.components.LyricsDeck
import com.example.musiczui.ui.player.components.PlayerTransportBar
import com.example.musiczui.ui.screens.AddToPlaylistDialog
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderFaint
import com.example.musiczui.ui.theme.SpatialBorderLight
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.util.formatTimeMs
import com.example.musiczui.viewmodel.controllers.AppMaintenanceController
import com.example.musiczui.viewmodel.controllers.DspAndEqController
import com.example.musiczui.viewmodel.controllers.LibraryController
import com.example.musiczui.viewmodel.controllers.PlaybackController

enum class PlayerViewTab {
    NOW_PLAYING,
    LYRICS,
    DSP_STUDIO,
    QUEUE
}

@Composable
fun FullPlayerContent(
    song: Song,
    playback: PlaybackController,
    dsp: DspAndEqController,
    library: LibraryController,
    maintenance: AppMaintenanceController,
    extractedPrimaryColor: Color,
    onOpenSleepTimer: () -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
    onDismiss: () -> Unit = {},
    onArtistClick: ((String) -> Unit)? = null,
    onOpenPlaybackOrigin: () -> Unit = {}
) {
    var selectedTab by remember { mutableStateOf(PlayerViewTab.NOW_PLAYING) }
    var songPendingPlaylistAdd by remember { mutableStateOf<Song?>(null) }
    val style = LocalSpatialStyle.current

    val effectiveGlowColor = if (style.usesArtworkBlend) extractedPrimaryColor else style.topGlow

    val blockUpwardSheetOverscroll = remember {
        object : NestedScrollConnection {
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                // Evita que el overscroll/rebote hacia arriba (< 0) escape hacia ModalBottomSheet
                return if (available.y < 0f) Offset(0f, available.y) else Offset.Zero
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                return if (available.y < 0f) Velocity(0f, available.y) else Velocity.Zero
            }
        }
    }

    SpatialAmbientBackdrop(
        dominantColor = effectiveGlowColor,
        artworkUri = song.albumArtUri,
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(blockUpwardSheetOverscroll)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .width(40.dp)
                    .height(4.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.28f))
            )

            Spacer(modifier = Modifier.height(6.dp))

            // Cabecera simétrica del reproductor: [Contraer] [Tema]  •  TÍTULO  •  [Timer] [EQ]
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SpatialGlassIconButton(
                        onClick = onDismiss,
                        icon = Icons.Rounded.KeyboardArrowDown,
                        contentDescription = "Contraer reproductor",
                        size = 40.dp,
                        iconSize = 22.dp
                    )

                    ThemePickerHeaderButton(maintenance = maintenance)
                }

                PlaybackOriginHeaderTitle(
                    song = song,
                    selectedTab = selectedTab,
                    playback = playback,
                    onOpenPlaybackOrigin = onOpenPlaybackOrigin,
                    modifier = Modifier.weight(1f)
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SleepTimerHeaderButton(
                        playback = playback,
                        accentColor = style.accentColor,
                        onOpenSleepTimer = onOpenSleepTimer
                    )

                    EqualizerHeaderButton(
                        dsp = dsp,
                        onOpenEqualizer = onOpenEqualizer
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            Crossfade(
                targetState = selectedTab,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                label = "PlayerTabTransition"
            ) { tab ->
                when (tab) {
                    PlayerViewTab.QUEUE -> {
                        PlayerQueueTabContent(
                            playback = playback,
                            onAddToPlaylist = { songPendingPlaylistAdd = it }
                        )
                    }

                    PlayerViewTab.LYRICS -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            LyricsDeck(
                                song = song,
                                positionProvider = { playback.currentPosition },
                                durationProvider = { playback.totalDuration },
                                dominantColor = effectiveGlowColor,
                                onSeek = playback::seekTo,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            )

                            Spacer(modifier = Modifier.height(12.dp))
                            PlayerTransportSlot(
                                song = song,
                                playback = playback,
                                dsp = dsp,
                                showWaveform = false
                            )
                        }
                    }

                    PlayerViewTab.NOW_PLAYING -> {
                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val hasRoomForCenteredCover = maxHeight >= 540.dp
                            if (hasRoomForCenteredCover) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    NowPlayingArtworkSlot(
                                        song = song,
                                        playback = playback,
                                        dsp = dsp,
                                        library = library,
                                        effectiveGlowColor = effectiveGlowColor,
                                        centerCoverInAvailableSpace = true,
                                        onAddToPlaylist = { songPendingPlaylistAdd = it },
                                        onArtistClick = onArtistClick,
                                        onOpenDspStudio = { selectedTab = PlayerViewTab.DSP_STUDIO },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                    )

                                    Spacer(modifier = Modifier.height(10.dp))
                                    PlayerTransportSlot(
                                        song = song,
                                        playback = playback,
                                        dsp = dsp,
                                        showWaveform = true
                                    )
                                }
                            } else {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .verticalScroll(
                                            state = rememberScrollState(),
                                            overscrollEffect = null
                                        ),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    NowPlayingArtworkSlot(
                                        song = song,
                                        playback = playback,
                                        dsp = dsp,
                                        library = library,
                                        effectiveGlowColor = effectiveGlowColor,
                                        centerCoverInAvailableSpace = false,
                                        onAddToPlaylist = { songPendingPlaylistAdd = it },
                                        onArtistClick = onArtistClick,
                                        onOpenDspStudio = { selectedTab = PlayerViewTab.DSP_STUDIO }
                                    )

                                    Spacer(modifier = Modifier.height(10.dp))
                                    PlayerTransportSlot(
                                        song = song,
                                        playback = playback,
                                        dsp = dsp,
                                        showWaveform = true
                                    )
                                }
                            }
                        }
                    }

                    PlayerViewTab.DSP_STUDIO -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .verticalScroll(
                                        state = rememberScrollState(),
                                        overscrollEffect = null
                                    )
                            ) {
                                DspStudioRack(
                                    dsp = dsp,
                                    playback = playback,
                                    liveNormDbProvider = {
                                        PlaybackService.preAmpProcessor?.liveNormCorrectionDb ?: 0f
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            PlayerTransportSlot(
                                song = song,
                                playback = playback,
                                dsp = dsp,
                                showWaveform = false
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            SpatialPlayerModeDockSlot(
                selectedTab = selectedTab,
                playback = playback,
                onSelect = { selectedTab = it },
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }
    }

    songPendingPlaylistAdd?.let { targetSong ->
        AddToPlaylistDialog(
            song = targetSong,
            playlists = library.playlists,
            onDismiss = { songPendingPlaylistAdd = null },
            onAddToPlaylist = library::addSongToPlaylist,
            onCreatePlaylistAndAdd = library::createPlaylistAndAddSong
        )
    }
}

@Composable
private fun ThemePickerHeaderButton(maintenance: AppMaintenanceController) {
    SpatialThemePickerButton(
        selectedTheme = maintenance.selectedThemeMode,
        onSelectTheme = maintenance::updateSpatialThemeMode
    )
}

@Composable
private fun PlaybackOriginHeaderTitle(
    song: Song,
    selectedTab: PlayerViewTab,
    playback: PlaybackController,
    onOpenPlaybackOrigin: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (selectedTab == PlayerViewTab.NOW_PLAYING) {
        val playbackOrigin = playback.playbackOrigin
        val originLabel = playbackOrigin?.label?.takeIf { it.isNotBlank() } ?: when {
            NetworkClient.isSoundCloudUrl(song.sourceUrl) -> "SoundCloud"
            !song.sourceUrl.isNullOrBlank() -> "YouTube"
            else -> "Música local"
        }
        Box(
            modifier = modifier
                .padding(horizontal = 6.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(onClick = onOpenPlaybackOrigin)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = buildAnnotatedString {
                    append("Reproduciendo ")
                    withStyle(
                        SpanStyle(
                            color = SpatialTextPrimary,
                            fontWeight = FontWeight.Bold
                        )
                    ) {
                        append(originLabel)
                    }
                },
                style = MaterialTheme.typography.labelSmall,
                color = SpatialTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        }
    } else {
        Text(
            text = when (selectedTab) {
                PlayerViewTab.LYRICS -> "LETRAS"
                PlayerViewTab.DSP_STUDIO -> "DSP STUDIO"
                PlayerViewTab.QUEUE -> "COLA"
                PlayerViewTab.NOW_PLAYING -> "REPRODUCIENDO"
            },
            style = MaterialTheme.typography.labelSmall,
            color = SpatialTextMuted,
            letterSpacing = 1.4.sp,
            textAlign = TextAlign.Center,
            modifier = modifier
        )
    }
}

@Composable
private fun SleepTimerHeaderButton(
    playback: PlaybackController,
    accentColor: Color,
    onOpenSleepTimer: () -> Unit
) {
    val sleepTimerRemainingSeconds = playback.sleepTimerRemainingSeconds
    val isSleepTimerAtEndOfSong = playback.isSleepTimerAtEndOfSong
    val isTimerActive = sleepTimerRemainingSeconds != null || isSleepTimerAtEndOfSong
    if (isTimerActive) {
        val timerLabel = when {
            sleepTimerRemainingSeconds != null -> formatTimeMs(sleepTimerRemainingSeconds * 1000L)
            else -> "Fin"
        }
        SpatialPillChip(
            label = timerLabel,
            icon = Icons.Rounded.Bedtime,
            selected = true,
            accentColor = accentColor,
            onClick = onOpenSleepTimer
        )
    } else {
        SpatialGlassIconButton(
            onClick = onOpenSleepTimer,
            icon = Icons.Rounded.Bedtime,
            contentDescription = "Temporizador de apagado",
            size = 40.dp,
            iconSize = 18.dp
        )
    }
}

@Composable
private fun EqualizerHeaderButton(
    dsp: DspAndEqController,
    onOpenEqualizer: () -> Unit
) {
    val isEqEnabled = dsp.isEqEnabled
    SpatialGlassIconButton(
        onClick = onOpenEqualizer,
        icon = Icons.Rounded.Equalizer,
        contentDescription = "Ecualizador nativo",
        size = 40.dp,
        iconSize = 19.dp,
        selected = isEqEnabled,
        tint = if (isEqEnabled) SpatialIce else SpatialFrostWhite
    )
}

@Composable
private fun PlayerQueueTabContent(
    playback: PlaybackController,
    onAddToPlaylist: (Song) -> Unit
) {
    QueueSheetView(
        queueList = playback.queueList,
        currentQueueIndex = playback.currentQueueIndex,
        pendingYouTubeQueue = playback.pendingYouTubeQueue,
        onSelectQueueIndex = playback::skipToQueueIndex,
        onSelectPendingTrack = { playback.playPendingYouTubeTrack(it) },
        onMoveQueueItem = playback::moveQueueItem,
        onMovePendingItem = playback::movePendingYouTubeItem,
        onAddToPlaylist = onAddToPlaylist,
        onRemoveItem = playback::removeQueueItem,
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
private fun NowPlayingArtworkSlot(
    song: Song,
    playback: PlaybackController,
    dsp: DspAndEqController,
    library: LibraryController,
    effectiveGlowColor: Color,
    centerCoverInAvailableSpace: Boolean,
    onAddToPlaylist: (Song) -> Unit,
    onArtistClick: ((String) -> Unit)?,
    onOpenDspStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val hasQueueNext by remember(playback) {
        derivedStateOf {
            val queueList = playback.queueList
            playback.currentQueueIndex + 1 in queueList.indices ||
                playback.pendingYouTubeQueue.isNotEmpty() ||
                (playback.repeatMode == Player.REPEAT_MODE_ALL && queueList.size > 1)
        }
    }
    val hasQueuePrevious by remember(playback) {
        derivedStateOf {
            playback.currentQueueIndex > 0 || playback.hasPendingPreviousRemote
        }
    }

    val nextArtworkUri: Uri? by remember(playback) {
        derivedStateOf {
            val queueList = playback.queueList
            val currentQueueIndex = playback.currentQueueIndex
            val pendingYouTubeQueue = playback.pendingYouTubeQueue
            queueList.getOrNull(currentQueueIndex + 1)?.albumArtUri
                ?: pendingYouTubeQueue.firstOrNull()?.thumbnailUrl?.let { Uri.parse(it) }
                ?: if (playback.repeatMode == Player.REPEAT_MODE_ALL && queueList.size > 1) {
                    queueList.firstOrNull()?.albumArtUri
                } else {
                    null
                }
        }
    }
    val previousArtworkUri: Uri? by remember(playback) {
        derivedStateOf {
            val currentQueueIndex = playback.currentQueueIndex
            if (currentQueueIndex > 0) playback.queueList.getOrNull(currentQueueIndex - 1)?.albumArtUri else null
        }
    }

    ArtworkDeck(
        song = song,
        isPlaying = playback.isPlaying,
        isFavorite = library.isCurrentSongFavorite,
        dominantColor = effectiveGlowColor,
        positionProvider = { playback.currentPosition },
        durationProvider = { playback.totalDuration },
        audioLevelProvider = { playback.liveAudioLevel },
        previousArtworkUri = previousArtworkUri,
        nextArtworkUri = nextArtworkUri,
        canSwipePrevious = hasQueuePrevious,
        canSwipeNext = hasQueueNext,
        centerCoverInAvailableSpace = centerCoverInAvailableSpace,
        onSwipePrevious = playback::skipToPreviousTrackDirect,
        onSwipeNext = playback::skipToNextTrack,
        onSeek = playback::seekTo,
        onAddToPlaylist = onAddToPlaylist,
        onToggleFavorite = library::toggleFavorite,
        onArtistClick = onArtistClick,
        onApplyPreset = dsp::applyPreset,
        onOpenDspStudio = onOpenDspStudio,
        modifier = modifier
    )
}

@Composable
private fun PlayerTransportSlot(
    song: Song,
    playback: PlaybackController,
    dsp: DspAndEqController,
    showWaveform: Boolean
) {
    val preferRealWaveformStyle = remember(song.id, song.sourceUrl, song.uri) {
        val scheme = song.uri.scheme?.lowercase() ?: ""
        NetworkClient.isSoundCloudUrl(song.sourceUrl) ||
            (song.sourceUrl.isNullOrBlank() && (scheme == "content" || scheme == "file"))
    }

    PlayerTransportBar(
        songId = song.id,
        realWaveform = playback.currentWaveform,
        preferRealWaveformStyle = preferRealWaveformStyle,
        isPlaying = playback.isPlaying,
        isLoading = playback.isPlayButtonLoading,
        positionProvider = { playback.currentPosition },
        durationProvider = { playback.totalDuration },
        speed = dsp.speed,
        isShuffleEnabled = playback.isShuffleEnabled,
        repeatMode = playback.repeatMode,
        audioLevelProvider = { playback.liveAudioLevel },
        showWaveform = showWaveform,
        onTogglePlay = playback::togglePlayPause,
        onPrevious = playback::skipToPreviousTrack,
        onNext = playback::skipToNextTrack,
        onSeek = playback::seekTo,
        onShuffleToggle = playback::toggleShuffle,
        onRepeatToggle = playback::toggleRepeat
    )
}

@Composable
private fun SpatialPlayerModeDockSlot(
    selectedTab: PlayerViewTab,
    playback: PlaybackController,
    onSelect: (PlayerViewTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val queueCount by remember(playback) {
        derivedStateOf { playback.queueList.size + playback.pendingYouTubeQueue.size }
    }
    SpatialPlayerModeDock(
        selectedTab = selectedTab,
        queueCount = queueCount,
        onSelect = onSelect,
        modifier = modifier
    )
}

private data class PlayerDockOption(
    val tab: PlayerViewTab,
    val label: String,
    val icon: ImageVector
)

@Composable
private fun SpatialPlayerModeDock(
    selectedTab: PlayerViewTab,
    queueCount: Int,
    onSelect: (PlayerViewTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val style = LocalSpatialStyle.current
    val options = remember(queueCount) {
        listOf(
            PlayerDockOption(PlayerViewTab.NOW_PLAYING, "Portada", Icons.Rounded.Album),
            PlayerDockOption(PlayerViewTab.LYRICS, "Letra", Icons.Rounded.FormatQuote),
            PlayerDockOption(PlayerViewTab.DSP_STUDIO, "DSP", Icons.Rounded.Tune),
            PlayerDockOption(
                PlayerViewTab.QUEUE,
                if (queueCount > 0) "Cola ($queueCount)" else "Cola",
                Icons.AutoMirrored.Rounded.QueueMusic
            )
        )
    }

    SpatialGlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = CircleShape,
        containerColor = style.dockSurfaceColor,
        elevationShadow = 16.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            options.forEach { option ->
                val isSelected = selectedTab == option.tab
                val fgColor by animateColorAsState(
                    targetValue = if (isSelected) SpatialFrostWhite else SpatialTextMuted,
                    animationSpec = tween(200),
                    label = "playerDockFg"
                )
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) Color.White.copy(alpha = 0.16f) else Color.Transparent,
                    animationSpec = tween(200),
                    label = "playerDockBg"
                )

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(bgColor)
                        .then(
                            if (isSelected) {
                                Modifier.border(
                                    width = 1.dp,
                                    brush = Brush.verticalGradient(listOf(SpatialBorderLight, SpatialBorderFaint)),
                                    shape = CircleShape
                                )
                            } else {
                                Modifier
                            }
                        )
                        .clickable { onSelect(option.tab) }
                        .padding(vertical = 9.dp, horizontal = 6.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = option.icon,
                        contentDescription = option.label,
                        tint = fgColor,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = fgColor,
                        letterSpacing = 0.1.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

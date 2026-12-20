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
import com.example.musiczui.data.NetworkClient
import com.example.musiczui.PlaybackService
import com.example.musiczui.data.CustomDspPreset
import com.example.musiczui.model.AudioOutputRoute
import com.example.musiczui.model.PlaybackOrigin
import com.example.musiczui.model.Playlist
import com.example.musiczui.model.Song
import com.example.musiczui.model.YouTubeSearchResult
import com.example.musiczui.ui.components.SpatialAmbientBackdrop
import com.example.musiczui.ui.components.SpatialGlassIconButton
import com.example.musiczui.ui.components.SpatialGlassSurface
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.components.SpatialThemePickerButton
import com.example.musiczui.ui.components.rememberArtworkPaletteColors
import com.example.musiczui.ui.player.components.ArtworkDeck
import com.example.musiczui.ui.player.components.DspStudioRack
import com.example.musiczui.ui.player.components.LyricsDeck
import com.example.musiczui.ui.player.components.PlayerTransportBar
import com.example.musiczui.ui.screens.AddToPlaylistDialog
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderFaint
import com.example.musiczui.ui.theme.SpatialBorderLight
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialThemeMode
import com.example.musiczui.util.formatTimeMs

enum class PlayerViewTab {
    NOW_PLAYING,
    LYRICS,
    DSP_STUDIO,
    QUEUE
}

@Composable
fun FullPlayerContent(
    song: Song,
    isPlaying: Boolean,
    isLoading: Boolean = false,
    hasPendingPreviousRemote: Boolean = false,
    positionProvider: () -> Long,
    durationProvider: () -> Long,
    isFavorite: Boolean = false,
    onToggleFavorite: (Song) -> Unit = {},
    speed: Float,
    pitchSemiTones: Float,
    reverbWet: Float,
    reverbRoomSize: Float = 0.55f,
    reverbLowCutHz: Float = 150f,
    reverbHighCutHz: Float = 6500f,
    reverbPreDelayMs: Float = 18f,
    spatialMode: Int = 0,
    spatialIntensity: Float = 0.65f,
    isVinylLinked: Boolean,
    isFormantPreserved: Boolean,
    transientMode: Int = 1,
    isShuffleEnabled: Boolean,
    repeatMode: Int,
    audioLevelProvider: () -> Float = { 0f },
    selectedThemeMode: SpatialThemeMode = LocalSpatialStyle.current.mode,
    onSelectThemeMode: (SpatialThemeMode) -> Unit = {},
    queueList: List<Song>,
    currentQueueIndex: Int,
    pendingYouTubeQueue: List<YouTubeSearchResult> = emptyList(),
    paletteCache: MutableMap<Long, Color>,
    onSpeedChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onReverbChange: (Float) -> Unit,
    onReverbRoomSizeChange: (Float) -> Unit = {},
    onReverbLowCutChange: (Float) -> Unit = {},
    onReverbHighCutChange: (Float) -> Unit = {},
    onReverbPreDelayChange: (Float) -> Unit = {},
    onApplyReverbPreset: (Float, Float, Float, Float) -> Unit = { _, _, _, _ -> },
    onSpatialModeChange: (Int) -> Unit = {},
    onSpatialIntensityChange: (Float) -> Unit = {},
    onVinylLinkedToggle: () -> Unit,
    onFormantToggle: () -> Unit,
    onTransientModeChange: (Int) -> Unit = {},
    onShuffleToggle: () -> Unit,
    onRepeatToggle: () -> Unit,
    onApplyPreset: (Float, Float, Float) -> Unit,
    onSelectQueueIndex: (Int) -> Unit,
    onSelectPendingTrack: (Int) -> Unit = {},
    onMoveQueueItem: (Int, Int) -> Unit,
    onMovePendingItem: (Int, Int) -> Unit = { _, _ -> },
    onRemoveQueueItem: (Int) -> Unit,
    loopA: Long?,
    loopB: Long?,
    isLoopActive: Boolean,
    onSetLoopA: () -> Unit,
    onSetLoopB: () -> Unit,
    onToggleLoop: () -> Unit,
    onClearLoop: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrevious: () -> Unit,
    onSwipePrevious: () -> Unit = onPrevious,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    sleepTimerRemainingSeconds: Long? = null,
    isSleepTimerAtEndOfSong: Boolean = false,
    isEqEnabled: Boolean = false,
    onOpenSleepTimer: () -> Unit = {},
    onOpenEqualizer: () -> Unit = {},
    onDismiss: () -> Unit = {},
    preAmpGainDb: Float = 0f,
    onPreAmpChange: (Float) -> Unit = {},
    normalizationEnabled: Boolean = true,
    onToggleNormalization: () -> Unit = {},
    crossfadeSeconds: Int = 0,
    onCrossfadeSecondsChange: (Int) -> Unit = {},
    currentOutputRoute: AudioOutputRoute = AudioOutputRoute.SPEAKER,
    autoRouteProfilesEnabled: Boolean = false,
    onToggleAutoRouteProfiles: () -> Unit = {},
    customPresets: List<CustomDspPreset> = emptyList(),
    onSaveCustomPreset: (String) -> Unit = {},
    onApplyCustomPreset: (CustomDspPreset) -> Unit = {},
    onDeleteCustomPreset: (String) -> Unit = {},
    playlists: List<Playlist> = emptyList(),
    onAddSongToPlaylist: (String, Song) -> Unit = { _, _ -> },
    onCreatePlaylistAndAdd: (String, Song) -> Unit = { _, _ -> },
    onArtistClick: ((String) -> Unit)? = null,
    playbackOrigin: PlaybackOrigin? = null,
    onOpenPlaybackOrigin: () -> Unit = {},
    realWaveformBars: FloatArray? = null
) {
    var selectedTab by remember { mutableStateOf(PlayerViewTab.NOW_PLAYING) }
    var songPendingPlaylistAdd by remember { mutableStateOf<Song?>(null) }
    val style = LocalSpatialStyle.current

    val (extractedPrimary, _) = rememberArtworkPaletteColors(
        songId = song.id,
        albumArtUri = song.albumArtUri,
        paletteCache = paletteCache
    )
    val effectiveGlowColor = if (style.usesArtworkBlend) extractedPrimary else style.topGlow

    val hasQueueNext = currentQueueIndex + 1 in queueList.indices ||
        pendingYouTubeQueue.isNotEmpty() ||
        (repeatMode == Player.REPEAT_MODE_ALL && queueList.size > 1)
    val hasQueuePrevious = currentQueueIndex > 0 || hasPendingPreviousRemote

    val nextArtworkUri: Uri? = remember(queueList.size, currentQueueIndex, pendingYouTubeQueue.size, repeatMode) {
        queueList.getOrNull(currentQueueIndex + 1)?.albumArtUri
            ?: pendingYouTubeQueue.firstOrNull()?.thumbnailUrl?.let { Uri.parse(it) }
            ?: if (repeatMode == Player.REPEAT_MODE_ALL && queueList.size > 1) queueList.firstOrNull()?.albumArtUri else null
    }
    val previousArtworkUri: Uri? = remember(queueList.size, currentQueueIndex) {
        if (currentQueueIndex > 0) queueList.getOrNull(currentQueueIndex - 1)?.albumArtUri else null
    }

    val preferRealWaveformStyle = remember(song.id, song.sourceUrl, song.uri) {
        val scheme = song.uri.scheme?.lowercase() ?: ""
        NetworkClient.isSoundCloudUrl(song.sourceUrl) ||
            (song.sourceUrl.isNullOrBlank() && (scheme == "content" || scheme == "file"))
    }

    val transportBar: @Composable (Boolean) -> Unit = { showWaveform ->
        PlayerTransportBar(
            songId = song.id,
            realWaveformBars = realWaveformBars,
            preferRealWaveformStyle = preferRealWaveformStyle,
            isPlaying = isPlaying,
            isLoading = isLoading,
            positionProvider = positionProvider,
            durationProvider = durationProvider,
            speed = speed,
            isShuffleEnabled = isShuffleEnabled,
            repeatMode = repeatMode,
            audioLevelProvider = audioLevelProvider,
            showWaveform = showWaveform,
            onTogglePlay = onTogglePlay,
            onPrevious = onPrevious,
            onNext = onNext,
            onSeek = onSeek,
            onShuffleToggle = onShuffleToggle,
            onRepeatToggle = onRepeatToggle
        )
    }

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

                    SpatialThemePickerButton(
                        selectedTheme = selectedThemeMode,
                        onSelectTheme = onSelectThemeMode
                    )
                }

                if (selectedTab == PlayerViewTab.NOW_PLAYING) {
                    val originLabel = playbackOrigin?.label?.takeIf { it.isNotBlank() } ?: when {
                        com.example.musiczui.data.NetworkClient.isSoundCloudUrl(song.sourceUrl) -> "SoundCloud"
                        !song.sourceUrl.isNullOrBlank() -> "YouTube"
                        else -> "Música local"
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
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
                        letterSpacing = 1.4.sp
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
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
                            accentColor = style.accentColor,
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
                        QueueSheetView(
                            queueList = queueList,
                            currentQueueIndex = currentQueueIndex,
                            pendingYouTubeQueue = pendingYouTubeQueue,
                            onSelectQueueIndex = onSelectQueueIndex,
                            onSelectPendingTrack = onSelectPendingTrack,
                            onMoveQueueItem = onMoveQueueItem,
                            onMovePendingItem = onMovePendingItem,
                            onAddToPlaylist = { songPendingPlaylistAdd = it },
                            onRemoveItem = onRemoveQueueItem,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    PlayerViewTab.LYRICS -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            LyricsDeck(
                                song = song,
                                currentPosition = positionProvider(),
                                totalDuration = durationProvider(),
                                dominantColor = effectiveGlowColor,
                                onSeek = onSeek,
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                            )

                            Spacer(modifier = Modifier.height(12.dp))
                            transportBar(false)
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
                                    ArtworkDeck(
                                        song = song,
                                        isPlaying = isPlaying,
                                        isFavorite = isFavorite,
                                        dominantColor = effectiveGlowColor,
                                        positionProvider = positionProvider,
                                        durationProvider = durationProvider,
                                        audioLevelProvider = audioLevelProvider,
                                        previousArtworkUri = previousArtworkUri,
                                        nextArtworkUri = nextArtworkUri,
                                        canSwipePrevious = hasQueuePrevious,
                                        canSwipeNext = hasQueueNext,
                                        centerCoverInAvailableSpace = true,
                                        onSwipePrevious = onSwipePrevious,
                                        onSwipeNext = onNext,
                                        onSeek = onSeek,
                                        onAddToPlaylist = { songPendingPlaylistAdd = it },
                                        onToggleFavorite = onToggleFavorite,
                                        onArtistClick = onArtistClick,
                                        onApplyPreset = onApplyPreset,
                                        onOpenDspStudio = { selectedTab = PlayerViewTab.DSP_STUDIO },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                    )

                                    Spacer(modifier = Modifier.height(10.dp))
                                    transportBar(true)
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
                                    ArtworkDeck(
                                        song = song,
                                        isPlaying = isPlaying,
                                        isFavorite = isFavorite,
                                        dominantColor = effectiveGlowColor,
                                        positionProvider = positionProvider,
                                        durationProvider = durationProvider,
                                        audioLevelProvider = audioLevelProvider,
                                        previousArtworkUri = previousArtworkUri,
                                        nextArtworkUri = nextArtworkUri,
                                        canSwipePrevious = hasQueuePrevious,
                                        canSwipeNext = hasQueueNext,
                                        centerCoverInAvailableSpace = false,
                                        onSwipePrevious = onSwipePrevious,
                                        onSwipeNext = onNext,
                                        onSeek = onSeek,
                                        onAddToPlaylist = { songPendingPlaylistAdd = it },
                                        onToggleFavorite = onToggleFavorite,
                                        onArtistClick = onArtistClick,
                                        onApplyPreset = onApplyPreset,
                                        onOpenDspStudio = { selectedTab = PlayerViewTab.DSP_STUDIO }
                                    )

                                    Spacer(modifier = Modifier.height(10.dp))
                                    transportBar(true)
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
                                    speed = speed,
                                    pitchSemiTones = pitchSemiTones,
                                    reverbWet = reverbWet,
                                    reverbRoomSize = reverbRoomSize,
                                    reverbLowCutHz = reverbLowCutHz,
                                    reverbHighCutHz = reverbHighCutHz,
                                    reverbPreDelayMs = reverbPreDelayMs,
                                    spatialMode = spatialMode,
                                    spatialIntensity = spatialIntensity,
                                    preAmpGainDb = preAmpGainDb,
                                    normalizationEnabled = normalizationEnabled,
                                    liveNormDbProvider = { PlaybackService.preAmpProcessor?.liveNormCorrectionDb ?: 0f },
                                    crossfadeSeconds = crossfadeSeconds,
                                    currentOutputRoute = currentOutputRoute,
                                    autoRouteProfilesEnabled = autoRouteProfilesEnabled,
                                    customPresets = customPresets,
                                    isVinylLinked = isVinylLinked,
                                    isFormantPreserved = isFormantPreserved,
                                    transientMode = transientMode,
                                    onSpeedChange = onSpeedChange,
                                    onPitchChange = onPitchChange,
                                    onReverbChange = onReverbChange,
                                    onReverbRoomSizeChange = onReverbRoomSizeChange,
                                    onReverbLowCutChange = onReverbLowCutChange,
                                    onReverbHighCutChange = onReverbHighCutChange,
                                    onReverbPreDelayChange = onReverbPreDelayChange,
                                    onApplyReverbPreset = onApplyReverbPreset,
                                    onSpatialModeChange = onSpatialModeChange,
                                    onSpatialIntensityChange = onSpatialIntensityChange,
                                    onPreAmpChange = onPreAmpChange,
                                    onToggleNormalization = onToggleNormalization,
                                    onCrossfadeSecondsChange = onCrossfadeSecondsChange,
                                    onToggleAutoRouteProfiles = onToggleAutoRouteProfiles,
                                    onSaveCustomPreset = onSaveCustomPreset,
                                    onApplyCustomPreset = onApplyCustomPreset,
                                    onDeleteCustomPreset = onDeleteCustomPreset,
                                    onVinylLinkedToggle = onVinylLinkedToggle,
                                    onFormantToggle = onFormantToggle,
                                    onTransientModeChange = onTransientModeChange,
                                    loopA = loopA,
                                    loopB = loopB,
                                    isLoopActive = isLoopActive,
                                    onSetLoopA = onSetLoopA,
                                    onSetLoopB = onSetLoopB,
                                    onToggleLoop = onToggleLoop,
                                    onClearLoop = onClearLoop
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))
                            transportBar(false)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            SpatialPlayerModeDock(
                selectedTab = selectedTab,
                queueCount = queueList.size + pendingYouTubeQueue.size,
                onSelect = { selectedTab = it },
                modifier = Modifier.padding(bottom = 12.dp)
            )
        }
    }

    songPendingPlaylistAdd?.let { targetSong ->
        AddToPlaylistDialog(
            song = targetSong,
            playlists = playlists,
            onDismiss = { songPendingPlaylistAdd = null },
            onAddToPlaylist = onAddSongToPlaylist,
            onCreatePlaylistAndAdd = onCreatePlaylistAndAdd
        )
    }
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

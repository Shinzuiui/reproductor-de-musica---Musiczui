package com.example.musiczui.ui.player.components

import android.net.Uri
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.musiczui.model.Song
import com.example.musiczui.util.cleanArtistDisplayName
import com.example.musiczui.util.extractPrimaryArtistName
import com.example.musiczui.ui.components.SpatialGlassIconButton
import com.example.musiczui.ui.components.SpatialPillChip
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialAmber
import com.example.musiczui.ui.theme.SpatialBorderLight
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialRose
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

@Composable
fun ArtworkDeck(
    song: Song,
    isPlaying: Boolean,
    isFavorite: Boolean,
    dominantColor: Color,
    positionProvider: () -> Long = { 0L },
    durationProvider: () -> Long = { 0L },
    audioLevelProvider: () -> Float = { 0f },
    previousArtworkUri: Uri? = null,
    nextArtworkUri: Uri? = null,
    canSwipePrevious: Boolean = false,
    canSwipeNext: Boolean = false,
    centerCoverInAvailableSpace: Boolean = false,
    onSwipePrevious: () -> Unit = {},
    onSwipeNext: () -> Unit = {},
    onSeek: (Long) -> Unit = {},
    onAddToPlaylist: (Song) -> Unit = {},
    onToggleFavorite: (Song) -> Unit,
    onArtistClick: ((String) -> Unit)? = null,
    onApplyPreset: (Float, Float, Float) -> Unit,
    onOpenDspStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val style = LocalSpatialStyle.current
    val artworkEffect = com.example.musiczui.ui.theme.LocalSpatialArtworkEffectConfig.current.effect
    val positionProviderState by rememberUpdatedState(positionProvider)
    val durationProviderState by rememberUpdatedState(durationProvider)
    val onSeekState by rememberUpdatedState(onSeek)
    val canPrevState by rememberUpdatedState(canSwipePrevious)
    val canNextState by rememberUpdatedState(canSwipeNext)
    val onSwipePrevState by rememberUpdatedState(onSwipePrevious)
    val onSwipeNextState by rememberUpdatedState(onSwipeNext)

    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    var seekJob by remember { mutableStateOf<Job?>(null) }
    var seekSide by remember { mutableStateOf<String?>(null) }
    var tapStreak by remember { mutableIntStateOf(0) }
    var showSeekFlash by remember { mutableStateOf(false) }
    var baseSeekPosition by remember { mutableStateOf<Long?>(null) }
    var lastTapTime by remember { mutableStateOf(0L) }
    var lastTapSide by remember { mutableStateOf<String?>(null) }

    val dragOffsetX = remember(song.id) { Animatable(0f) }
    var containerWidthPx by remember { mutableFloatStateOf(1f) }

    LaunchedEffect(song.id) {
        dragOffsetX.snapTo(0f)
        seekJob?.cancel()
        seekJob = null
        showSeekFlash = false
        tapStreak = 0
        seekSide = null
        baseSeekPosition = null
        lastTapTime = 0L
        lastTapSide = null
    }

    val coverScale by animateFloatAsState(
        targetValue = if (isPlaying) 1.0f else 0.92f,
        animationSpec = tween(durationMillis = 360),
        label = "coverScale"
    )

    val coverCard: @Composable () -> Unit = {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.83f)
                .aspectRatio(1f)
                .onSizeChanged { containerWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .scale(coverScale)
                .pointerInput(song.id) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            val cur = dragOffsetX.value
                            val dampedDelta = when {
                                cur + dragAmount < 0f && !canNextState -> dragAmount * 0.22f
                                cur + dragAmount > 0f && !canPrevState -> dragAmount * 0.22f
                                else -> dragAmount
                            }
                            val nextVal = (cur + dampedDelta).coerceIn(-containerWidthPx, containerWidthPx)
                            coroutineScope.launch {
                                dragOffsetX.snapTo(nextVal)
                            }
                        },
                        onDragEnd = {
                            val currentOffset = dragOffsetX.value
                            val threshold = containerWidthPx * 0.25f
                            coroutineScope.launch {
                                when {
                                    currentOffset < -threshold && canNextState -> {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        dragOffsetX.animateTo(-containerWidthPx * 1.05f, tween(140))
                                        onSwipeNextState()
                                        delay(260L)
                                        dragOffsetX.animateTo(
                                            0f,
                                            spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMedium)
                                        )
                                    }
                                    currentOffset > threshold && canPrevState -> {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        dragOffsetX.animateTo(containerWidthPx * 1.05f, tween(140))
                                        onSwipePrevState()
                                        delay(260L)
                                        dragOffsetX.animateTo(
                                            0f,
                                            spring(dampingRatio = 0.80f, stiffness = Spring.StiffnessMedium)
                                        )
                                    }
                                    else -> {
                                        dragOffsetX.animateTo(
                                            0f,
                                            spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)
                                        )
                                    }
                                }
                            }
                        },
                        onDragCancel = {
                            coroutineScope.launch {
                                dragOffsetX.animateTo(
                                    0f,
                                    spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium)
                                )
                            }
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            val offset = dragOffsetX.value
            val dragFrac = (abs(offset) / containerWidthPx).coerceIn(0f, 1f)

            ArtworkEffectLayer(
                effect = artworkEffect,
                isPlaying = isPlaying,
                audioLevelProvider = audioLevelProvider,
                color = dominantColor,
                accent = style.accentColor
            )

            val peekingUri = when {
                offset < -8f && canSwipeNext -> nextArtworkUri
                offset > 8f && canSwipePrevious -> previousArtworkUri
                else -> null
            }
            if (peekingUri != null) {
                val peekScale = 0.86f + 0.14f * dragFrac
                val peekAlpha = (0.30f + 0.70f * dragFrac).coerceIn(0f, 1f)
                Surface(
                    modifier = Modifier
                        .fillMaxSize()
                        .scale(peekScale)
                        .alpha(peekAlpha)
                        .clip(RoundedCornerShape(26.dp))
                        .border(
                            width = 1.dp,
                            brush = Brush.linearGradient(listOf(SpatialBorderLight, SpatialBorderSubtle)),
                            shape = RoundedCornerShape(26.dp)
                        ),
                    shape = RoundedCornerShape(26.dp),
                    color = SpatialGlassSurfaceRaised
                ) {
                    AsyncImage(
                        model = peekingUri,
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxSize(0.92f)
                    .graphicsLayer {
                        translationX = offset
                        alpha = 1f - dragFrac * 0.2f
                    }
                    .shadow(
                        elevation = 36.dp,
                        shape = RoundedCornerShape(30.dp),
                        ambientColor = dominantColor,
                        spotColor = dominantColor
                    )
                    .background(dominantColor.copy(alpha = 0.30f), RoundedCornerShape(30.dp))
            )

            val context = LocalContext.current
            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = offset
                        rotationZ = (offset / containerWidthPx) * 6f
                        val activeScale = 1f - dragFrac * 0.06f
                        scaleX = activeScale
                        scaleY = activeScale
                    }
                    .clip(RoundedCornerShape(26.dp))
                    .border(
                        width = 1.dp,
                        brush = Brush.linearGradient(listOf(SpatialBorderLight, SpatialBorderSubtle)),
                        shape = RoundedCornerShape(26.dp)
                    )
                    .pointerInput(song.id) {
                        detectTapGestures(
                            onTap = { tapOffset ->
                                val isLeft = tapOffset.x < size.width / 2f
                                val side = if (isLeft) "left" else "right"
                                val now = System.currentTimeMillis()

                                val isFlashActive = showSeekFlash && seekSide == side
                                val isDoubleTap = !showSeekFlash && lastTapSide == side && (now - lastTapTime) <= 380L

                                if (isFlashActive || isDoubleTap) {
                                    seekJob?.cancel()

                                    val base = if (isFlashActive && baseSeekPosition != null) {
                                        tapStreak++
                                        baseSeekPosition!!
                                    } else {
                                        seekSide = side
                                        tapStreak = 1
                                        val current = positionProviderState()
                                        baseSeekPosition = current
                                        current
                                    }

                                    val sec = when (tapStreak) {
                                        1 -> 5
                                        2 -> 10
                                        3 -> 20
                                        else -> 20 + (tapStreak - 3) * 10
                                    }

                                    val deltaSec = if (isLeft) -sec else sec
                                    showSeekFlash = true
                                    lastTapTime = now
                                    lastTapSide = side
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

                                    val total = durationProviderState()
                                    val maxDuration = if (total > 0L) total else Long.MAX_VALUE
                                    val targetMs = (base + deltaSec * 1000L).coerceIn(0L, maxDuration)
                                    onSeekState(targetMs)

                                    seekJob = coroutineScope.launch {
                                        delay(420L)
                                        showSeekFlash = false
                                        tapStreak = 0
                                        seekSide = null
                                        baseSeekPosition = null
                                        lastTapTime = 0L
                                        lastTapSide = null
                                    }
                                } else {
                                    if (showSeekFlash) {
                                        seekJob?.cancel()
                                        showSeekFlash = false
                                        tapStreak = 0
                                        seekSide = null
                                        baseSeekPosition = null
                                    }
                                    lastTapTime = now
                                    lastTapSide = side
                                }
                            }
                        )
                    },
                shape = RoundedCornerShape(26.dp),
                color = SpatialGlassSurfaceRaised
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        tint = SpatialTextMuted,
                        modifier = Modifier.size(56.dp)
                    )
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(song.albumArtUri)
                            .crossfade(300)
                            .build(),
                        contentDescription = song.title,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )

                    androidx.compose.animation.AnimatedVisibility(
                        visible = showSeekFlash,
                        enter = fadeIn(tween(90)),
                        exit = fadeOut(tween(360)),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        val isLeft = seekSide == "left"
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val cx = if (isLeft) 0f else size.width
                            val cy = size.height / 2f
                            val radius = maxOf(size.width, size.height) * 0.72f
                            drawRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        SpatialFrostWhite.copy(alpha = 0.34f),
                                        style.accentColor.copy(alpha = 0.16f),
                                        Color.Transparent
                                    ),
                                    center = Offset(cx, cy),
                                    radius = radius
                                )
                            )
                        }
                    }
                }
            }
        }
    }

    val metadataRow: @Composable (Modifier) -> Unit = { rowModifier ->
        Row(
            modifier = rowModifier,
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = song.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = SpatialTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                val displayArtist = cleanArtistDisplayName(song.artist).ifBlank { song.artist }
                val canOpenArtist = onArtistClick != null && extractPrimaryArtistName(song.artist) != null
                Row(
                    modifier = if (canOpenArtist) {
                        Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onArtistClick?.invoke(displayArtist) }
                            .padding(end = 4.dp, top = 1.dp, bottom = 1.dp)
                    } else {
                        Modifier
                    },
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = displayArtist,
                        style = MaterialTheme.typography.bodyLarge,
                        color = SpatialTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (canOpenArtist) {
                        Icon(
                            imageVector = Icons.Rounded.ChevronRight,
                            contentDescription = "Ver discografía de $displayArtist",
                            tint = SpatialTextMuted,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.size(10.dp))

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SpatialGlassIconButton(
                    onClick = { onAddToPlaylist(song) },
                    icon = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    contentDescription = "Agregar a playlist",
                    size = 44.dp,
                    iconSize = 22.dp,
                    tint = SpatialTextSecondary
                )

                SpatialGlassIconButton(
                    onClick = { onToggleFavorite(song) },
                    icon = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = if (isFavorite) "Quitar de favoritos" else "Guardar en favoritos",
                    size = 44.dp,
                    iconSize = 22.dp,
                    selected = isFavorite,
                    tint = if (isFavorite) SpatialRose else SpatialTextSecondary
                )
            }
        }
    }

    var lastTappedPresetKey by remember { mutableStateOf<String?>(null) }
    var presetGlowTrigger by remember { mutableIntStateOf(0) }
    val presetGlowAnim = remember { Animatable(0f) }

    LaunchedEffect(presetGlowTrigger) {
        if (presetGlowTrigger == 0) return@LaunchedEffect
        presetGlowAnim.snapTo(1f)
        presetGlowAnim.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 1000, easing = FastOutSlowInEasing)
        )
    }

    val firePresetGlow: (String) -> Unit = { key ->
        lastTappedPresetKey = key
        presetGlowTrigger++
    }

    val presetsRow: @Composable (Modifier) -> Unit = { rowModifier ->
        Row(
            modifier = rowModifier
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            GlowingPresetChip(
                label = "Original",
                glowColor = style.accentColor,
                glowAlpha = if (lastTappedPresetKey == "original") presetGlowAnim.value else 0f,
                onClick = {
                    firePresetGlow("original")
                    onApplyPreset(1.0f, 0f, 0f)
                }
            )
            GlowingPresetChip(
                label = "Nightcore",
                icon = Icons.Rounded.Bolt,
                accentColor = SpatialIce,
                glowColor = SpatialIce,
                glowAlpha = if (lastTappedPresetKey == "nightcore") presetGlowAnim.value else 0f,
                onClick = {
                    firePresetGlow("nightcore")
                    onApplyPreset(1.15f, 2.0f, 0f)
                }
            )
            GlowingPresetChip(
                label = "Slowed + Reverb",
                icon = Icons.Rounded.Waves,
                accentColor = SpatialAmber,
                glowColor = SpatialAmber,
                glowAlpha = if (lastTappedPresetKey == "slowed") presetGlowAnim.value else 0f,
                onClick = {
                    firePresetGlow("slowed")
                    onApplyPreset(0.85f, -2.0f, 0.35f)
                }
            )
            GlowingPresetChip(
                label = "432 Hz",
                icon = Icons.Rounded.AutoAwesome,
                glowColor = style.accentColor,
                glowAlpha = if (lastTappedPresetKey == "432hz") presetGlowAnim.value else 0f,
                onClick = {
                    firePresetGlow("432hz")
                    onApplyPreset(1.0f, -0.32f, 0f)
                }
            )
            GlowingPresetChip(
                label = "DSP Studio",
                icon = Icons.Rounded.Tune,
                glowColor = style.accentColor,
                glowAlpha = if (lastTappedPresetKey == "dsp") presetGlowAnim.value else 0f,
                onClick = {
                    firePresetGlow("dsp")
                    onOpenDspStudio()
                }
            )
        }
    }

    if (centerCoverInAvailableSpace) {
        Box(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = 113.dp),
                contentAlignment = Alignment.Center
            ) {
                coverCard()
            }

            metadataRow(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp, bottom = 70.dp)
            )

            presetsRow(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            )
        }
    } else {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .padding(vertical = 2.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                coverCard()
            }
            Spacer(modifier = Modifier.height(6.dp))
            metadataRow(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            )
            Spacer(modifier = Modifier.height(15.dp))
            presetsRow(Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun GlowingPresetChip(
    label: String,
    glowColor: Color,
    glowAlpha: Float,
    onClick: () -> Unit,
    icon: ImageVector? = null,
    accentColor: Color = SpatialFrostWhite
) {
    SpatialPillChip(
        label = label,
        icon = icon,
        selected = false,
        accentColor = accentColor,
        onClick = onClick,
        modifier = Modifier.drawBehind {
            if (glowAlpha > 0.01f) {
                val outerPad = 5.dp.toPx()
                val midPad = 2.5.dp.toPx()
                val pillRadius = size.height / 2f
                drawRoundRect(
                    color = glowColor.copy(alpha = glowAlpha * 0.20f),
                    topLeft = Offset(-outerPad, -outerPad),
                    size = Size(size.width + outerPad * 2f, size.height + outerPad * 2f),
                    cornerRadius = CornerRadius(pillRadius + outerPad, pillRadius + outerPad)
                )
                drawRoundRect(
                    color = glowColor.copy(alpha = glowAlpha * 0.34f),
                    topLeft = Offset(-midPad, -midPad),
                    size = Size(size.width + midPad * 2f, size.height + midPad * 2f),
                    cornerRadius = CornerRadius(pillRadius + midPad, pillRadius + midPad)
                )
                drawRoundRect(
                    color = glowColor.copy(alpha = glowAlpha * 0.16f),
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = CornerRadius(pillRadius, pillRadius)
                )
                drawRoundRect(
                    color = glowColor.copy(alpha = glowAlpha * 0.92f),
                    topLeft = Offset.Zero,
                    size = size,
                    cornerRadius = CornerRadius(pillRadius, pillRadius),
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }
        }
    )
}

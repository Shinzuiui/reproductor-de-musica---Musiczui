package com.example.musiczui.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.LruCache
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Adjust
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.zIndex
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.example.musiczui.util.SpatialToastManager
import com.example.musiczui.ui.theme.SpatialDanger
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.palette.graphics.Palette
import coil.Coil
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.ArtworkEffect
import com.example.musiczui.ui.theme.LocalSpatialArtworkEffectConfig
import com.example.musiczui.ui.theme.SpatialBorderActive
import com.example.musiczui.ui.theme.SpatialBorderFaint
import com.example.musiczui.ui.theme.SpatialBorderLight
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialCanvasDark
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassActive
import com.example.musiczui.ui.theme.SpatialGlassDock
import com.example.musiczui.ui.theme.SpatialGlassRecessed
import com.example.musiczui.ui.theme.SpatialGlassSheet
import com.example.musiczui.ui.theme.SpatialGlassSurface
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialObsidian
import com.example.musiczui.ui.theme.SpatialRose
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.ui.theme.SpatialThemeMode
import com.example.musiczui.ui.theme.resolveSpatialStyle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun boostAmbientColor(rgb: Int): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(rgb, hsv)
    if (hsv[1] > 0.06f) {
        hsv[1] = hsv[1].coerceIn(0.42f, 0.82f)
    }
    hsv[2] = hsv[2].coerceIn(0.42f, 0.78f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

/**
 * Extrae y cachea el par de colores dominante y secundario de una carátula,
 * elevando tonos oscuros para que la fusión con el fondo sea siempre luminosa y viva.
 */
@Composable
fun rememberArtworkPaletteColors(
    songId: Long?,
    albumArtUri: Uri?,
    paletteCache: MutableMap<Long, Color>,
    secondaryPaletteCache: MutableMap<Long, Color>? = null,
    defaultPrimary: Color = SpatialThemeMode.DYNAMIC_ARTWORK.topColor,
    defaultSecondary: Color = SpatialThemeMode.DYNAMIC_ARTWORK.midColor
): Pair<Color, Color> {
    val context = LocalContext.current
    // Mantener vivos los últimos colores válidos al cambiar de pista para evitar destellos negros
    var colors by remember {
        val p = if (songId != null) paletteCache[songId] ?: defaultPrimary else defaultPrimary
        val s = if (songId != null) secondaryPaletteCache?.get(songId) ?: defaultSecondary else defaultSecondary
        mutableStateOf(p to s)
    }

    LaunchedEffect(songId, albumArtUri) {
        if (songId == null) {
            colors = defaultPrimary to defaultSecondary
            return@LaunchedEffect
        }
        val cachedPrimary = paletteCache[songId]
        val cachedSecondary = secondaryPaletteCache?.get(songId)
        if (cachedPrimary != null && (secondaryPaletteCache == null || cachedSecondary != null)) {
            colors = cachedPrimary to (cachedSecondary ?: defaultSecondary)
            return@LaunchedEffect
        }
        if (albumArtUri == null) {
            colors = defaultPrimary to defaultSecondary
            return@LaunchedEffect
        }

        val extracted = withContext(Dispatchers.IO) {
            try {
                val loader = Coil.imageLoader(context)
                val req = ImageRequest.Builder(context)
                    .data(albumArtUri)
                    .size(256)
                    .allowHardware(false)
                    .build()
                val drawable = loader.execute(req).drawable
                if (drawable is BitmapDrawable && !drawable.bitmap.isRecycled) {
                    val palette = Palette.from(drawable.bitmap).generate()
                    val primaryInt = palette.vibrantSwatch?.rgb
                        ?: palette.lightVibrantSwatch?.rgb
                        ?: palette.darkVibrantSwatch?.rgb
                        ?: palette.dominantSwatch?.rgb
                        ?: palette.mutedSwatch?.rgb
                    val secondaryInt = palette.lightVibrantSwatch?.rgb
                        ?: palette.darkVibrantSwatch?.rgb
                        ?: palette.vibrantSwatch?.rgb
                        ?: palette.dominantSwatch?.rgb
                        ?: palette.mutedSwatch?.rgb
                        ?: primaryInt
                    if (primaryInt != null) {
                        boostAmbientColor(primaryInt) to boostAmbientColor(secondaryInt ?: primaryInt)
                    } else null
                } else {
                    null
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        }
        if (extracted != null) {
            if (paletteCache.size >= 150) {
                paletteCache.keys.firstOrNull()?.let {
                    paletteCache.remove(it)
                    secondaryPaletteCache?.remove(it)
                }
            }
            paletteCache[songId] = extracted.first
            secondaryPaletteCache?.set(songId, extracted.second)
            colors = extracted
        }
    }

    return colors
}

@Composable
fun rememberDominantArtworkColor(
    songId: Long?,
    albumArtUri: Uri?,
    paletteCache: MutableMap<Long, Color>,
    defaultColor: Color = SpatialThemeMode.DYNAMIC_ARTWORK.topColor
): Color = rememberArtworkPaletteColors(
    songId = songId,
    albumArtUri = albumArtUri,
    paletteCache = paletteCache,
    defaultPrimary = defaultColor
).first

private val ambientBackdropCache = LruCache<Uri, ImageBitmap>(12)

private fun fastBlurAmbientBitmap(
    source: Bitmap,
    targetSize: Int = 72,
    radius: Int = 6,
    passes: Int = 3
): ImageBitmap? {
    if (source.isRecycled || source.width <= 0 || source.height <= 0) return null
    val maxDim = maxOf(source.width, source.height).coerceAtLeast(1)
    val w = ((source.width.toFloat() / maxDim) * targetSize).toInt().coerceIn(8, targetSize)
    val h = ((source.height.toFloat() / maxDim) * targetSize).toInt().coerceIn(8, targetSize)

    var scaled: Bitmap? = null
    var argb: Bitmap? = null
    return try {
        scaled = if (source.width == w && source.height == h) source else {
            Bitmap.createScaledBitmap(source, w, h, true)
        }
        argb = if (scaled.config == Bitmap.Config.ARGB_8888) scaled else {
            scaled.copy(Bitmap.Config.ARGB_8888, false)
        }
        val safeArgb = argb ?: return null
        val pix = IntArray(w * h)
        val tmp = IntArray(w * h)
        safeArgb.getPixels(pix, 0, w, 0, 0, w, h)

        val window = radius * 2 + 1
        val halfWindow = window / 2

        repeat(passes) {
            for (y in 0 until h) {
                val rowOffset = y * w
                var sumA = 0
                var sumR = 0
                var sumG = 0
                var sumB = 0
                for (dx in -radius..radius) {
                    val c = pix[rowOffset + dx.coerceIn(0, w - 1)]
                    sumA += (c ushr 24) and 0xFF
                    sumR += (c ushr 16) and 0xFF
                    sumG += (c ushr 8) and 0xFF
                    sumB += c and 0xFF
                }
                for (x in 0 until w) {
                    val a = (sumA + halfWindow) / window
                    val r = (sumR + halfWindow) / window
                    val g = (sumG + halfWindow) / window
                    val b = (sumB + halfWindow) / window
                    tmp[rowOffset + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    if (x + 1 < w) {
                        val addIdx = rowOffset + (x + radius + 1).coerceIn(0, w - 1)
                        val remIdx = rowOffset + (x - radius).coerceIn(0, w - 1)
                        val addC = pix[addIdx]
                        val remC = pix[remIdx]
                        sumA += ((addC ushr 24) and 0xFF) - ((remC ushr 24) and 0xFF)
                        sumR += ((addC ushr 16) and 0xFF) - ((remC ushr 16) and 0xFF)
                        sumG += ((addC ushr 8) and 0xFF) - ((remC ushr 8) and 0xFF)
                        sumB += (addC and 0xFF) - (remC and 0xFF)
                    }
                }
            }

            for (x in 0 until w) {
                var sumA = 0
                var sumR = 0
                var sumG = 0
                var sumB = 0
                for (dy in -radius..radius) {
                    val c = tmp[dy.coerceIn(0, h - 1) * w + x]
                    sumA += (c ushr 24) and 0xFF
                    sumR += (c ushr 16) and 0xFF
                    sumG += (c ushr 8) and 0xFF
                    sumB += c and 0xFF
                }
                for (y in 0 until h) {
                    val a = (sumA + halfWindow) / window
                    val r = (sumR + halfWindow) / window
                    val g = (sumG + halfWindow) / window
                    val b = (sumB + halfWindow) / window
                    pix[y * w + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    if (y + 1 < h) {
                        val addIdx = (y + radius + 1).coerceIn(0, h - 1) * w + x
                        val remIdx = (y - radius).coerceIn(0, h - 1) * w + x
                        val addC = tmp[addIdx]
                        val remC = tmp[remIdx]
                        sumA += ((addC ushr 24) and 0xFF) - ((remC ushr 24) and 0xFF)
                        sumR += ((addC ushr 16) and 0xFF) - ((remC ushr 16) and 0xFF)
                        sumG += ((addC ushr 8) and 0xFF) - ((remC ushr 8) and 0xFF)
                        sumB += (addC and 0xFF) - (remC and 0xFF)
                    }
                }
            }
        }

        val outBitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        outBitmap.setPixels(pix, 0, w, 0, 0, w, h)
        outBitmap.asImageBitmap()
    } finally {
        if (argb != null && argb !== source && argb !== scaled && !argb.isRecycled) {
            argb.recycle()
        }
        if (scaled != null && scaled !== source && !scaled.isRecycled) {
            scaled.recycle()
        }
    }
}

/**
 * Fondo ambiental espacial estilo visionOS / Apple Music.
 * Proyecta degradados fluidos del tema elegido o funde la carátula activa detrás de las superficies de cristal.
 */
@Composable
fun SpatialAmbientBackdrop(
    dominantColor: Color? = null,
    artworkUri: Uri? = null,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val style = LocalSpatialStyle.current
    val resolvedTop by animateColorAsState(
        targetValue = dominantColor?.takeIf { style.usesArtworkBlend } ?: style.topGlow,
        animationSpec = tween(durationMillis = 700),
        label = "ambientTop"
    )
    val resolvedMid by animateColorAsState(
        targetValue = style.midGlow,
        animationSpec = tween(durationMillis = 700),
        label = "ambientMid"
    )
    val resolvedBottom by animateColorAsState(
        targetValue = style.bottomBase,
        animationSpec = tween(durationMillis = 700),
        label = "ambientBottom"
    )

    val context = LocalContext.current
    var settledBackdrop by remember {
        mutableStateOf<Pair<Uri, ImageBitmap>?>(
            if (style.usesArtworkBlend && artworkUri != null) {
                ambientBackdropCache.get(artworkUri)?.let { artworkUri to it }
            } else null
        )
    }

    LaunchedEffect(style.usesArtworkBlend, artworkUri) {
        if (!style.usesArtworkBlend || artworkUri == null) {
            settledBackdrop = null
            return@LaunchedEffect
        }
        if (settledBackdrop?.first == artworkUri) return@LaunchedEffect
        ambientBackdropCache.get(artworkUri)?.let { cached ->
            settledBackdrop = artworkUri to cached
            return@LaunchedEffect
        }

        val loadedBitmap = withContext(Dispatchers.IO) {
            try {
                val loader = Coil.imageLoader(context)
                val req = ImageRequest.Builder(context)
                    .data(artworkUri)
                    .size(256)
                    .allowHardware(false)
                    .build()
                val drawable = loader.execute(req).drawable
                val bmp = (drawable as? BitmapDrawable)?.bitmap
                if (bmp != null && !bmp.isRecycled) {
                    fastBlurAmbientBitmap(bmp)?.also { blurred ->
                        ambientBackdropCache.put(artworkUri, blurred)
                    }
                } else null
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                null
            }
        }
        if (loadedBitmap != null) {
            settledBackdrop = artworkUri to loadedBitmap
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.linearGradient(
                    colors = listOf(resolvedTop, resolvedMid, resolvedBottom)
                )
            )
    ) {
        if (style.usesArtworkBlend) {
            Crossfade(
                targetState = settledBackdrop,
                animationSpec = tween(durationMillis = 650),
                label = "AmbientArtworkCrossfade"
            ) { target ->
                if (target != null) {
                    Image(
                        bitmap = target.second,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Medium,
                        modifier = Modifier
                            .fillMaxSize()
                            .scale(1.35f)
                            .alpha(0.56f)
                    )
                }
            }
        }

        // Halo superior colorido para fusionar el tema / portada con el fondo
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            resolvedTop.copy(alpha = 0.66f),
                            resolvedMid.copy(alpha = 0.34f),
                            Color.Transparent
                        )
                    )
                )
        )

        // Velo suave en la zona inferior para asegurar legibilidad sin apagar el color arriba
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.09f),
                            resolvedBottom.copy(alpha = 0.34f),
                            resolvedBottom.copy(alpha = 0.68f)
                        )
                    )
                )
        )

        content()
    }
}

/**
 * Contenedor de vidrio esmerilado espacial con reflejo especular superior y presión táctil física.
 */
@Composable
fun SpatialGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    containerColor: Color = SpatialGlassSurface,
    selected: Boolean = false,
    accentColor: Color = SpatialFrostWhite,
    borderWidth: Dp = 1.dp,
    elevationShadow: Dp = 0.dp,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (onClick != null && isPressed && enabled) 0.985f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "glassPressScale"
    )

    val topTint = if (selected) {
        accentColor.copy(alpha = 0.20f)
    } else {
        containerColor.copy(alpha = (containerColor.alpha + 0.04f).coerceAtMost(1f))
    }
    val bottomTint = if (selected) {
        accentColor.copy(alpha = 0.09f)
    } else {
        containerColor
    }

    val rimBrush = if (selected) {
        Brush.linearGradient(
            colors = listOf(
                accentColor.copy(alpha = 0.55f),
                SpatialBorderSubtle,
                accentColor.copy(alpha = 0.22f)
            )
        )
    } else {
        Brush.linearGradient(
            colors = listOf(
                SpatialBorderLight,
                SpatialBorderFaint,
                SpatialBorderSubtle
            )
        )
    }

    Box(
        modifier = modifier
            .scale(pressScale)
            .then(
                if (elevationShadow > 0.dp) {
                    Modifier.shadow(
                        elevation = elevationShadow,
                        shape = shape,
                        ambientColor = Color.Black.copy(alpha = 0.65f),
                        spotColor = Color.Black.copy(alpha = 0.65f)
                    )
                } else {
                    Modifier
                }
            )
            .clip(shape)
            .background(
                Brush.verticalGradient(colors = listOf(topTint, bottomTint))
            )
            .border(
                width = borderWidth,
                brush = rimBrush,
                shape = shape
            )
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        enabled = enabled,
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick
                    )
                } else {
                    Modifier
                }
            ),
        content = content
    )
}

/**
 * Cápsula interactiva de vidrio (filtros, categorías, presets, acciones secundarias).
 */
@Composable
fun SpatialPillChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    accentColor: Color = SpatialFrostWhite
) {
    val contentColor = when {
        !enabled -> SpatialTextMuted.copy(alpha = 0.5f)
        selected && accentColor == SpatialFrostWhite -> SpatialObsidian
        selected -> accentColor
        else -> SpatialTextSecondary
    }
    val fillBrush = when {
        !enabled -> Brush.horizontalGradient(
            listOf(SpatialGlassSurface.copy(alpha = 0.04f), SpatialGlassSurface.copy(alpha = 0.04f))
        )
        selected && accentColor == SpatialFrostWhite -> Brush.horizontalGradient(
            listOf(Color.White.copy(alpha = 0.94f), Color.White.copy(alpha = 0.84f))
        )
        selected -> Brush.horizontalGradient(
            listOf(accentColor.copy(alpha = 0.24f), accentColor.copy(alpha = 0.14f))
        )
        else -> Brush.horizontalGradient(
            listOf(SpatialGlassSurface, SpatialGlassSurface.copy(alpha = 0.05f))
        )
    }
    val borderBrush = if (selected) {
        Brush.linearGradient(listOf(accentColor.copy(alpha = 0.7f), accentColor.copy(alpha = 0.25f)))
    } else {
        Brush.linearGradient(listOf(SpatialBorderSubtle, SpatialBorderFaint))
    }

    Row(
        modifier = modifier
            .height(34.dp)
            .clip(CircleShape)
            .background(fillBrush)
            .border(1.dp, borderBrush, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(15.dp)
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = contentColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Botón de acción luminoso (blanco esmerilado visionOS) o secundario de vidrio.
 */
@Composable
fun SpatialActionButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    primary: Boolean = true,
    enabled: Boolean = true
) {
    val bgBrush = when {
        !enabled -> Brush.horizontalGradient(
            listOf(Color.White.copy(alpha = 0.07f), Color.White.copy(alpha = 0.05f))
        )
        primary -> Brush.horizontalGradient(
            listOf(Color.White.copy(alpha = 0.96f), Color.White.copy(alpha = 0.86f))
        )
        else -> Brush.horizontalGradient(
            listOf(SpatialGlassSurfaceRaised, SpatialGlassSurface)
        )
    }
    val fgColor = when {
        !enabled -> SpatialTextMuted
        primary -> SpatialObsidian
        else -> SpatialTextPrimary
    }
    val borderColor = if (primary && enabled) SpatialBorderActive else SpatialBorderSubtle

    Row(
        modifier = modifier
            .height(42.dp)
            .clip(CircleShape)
            .background(bgBrush)
            .border(1.dp, borderColor, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fgColor,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = fgColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Botón circular de cristal translúcido para cabeceras y docks de herramientas.
 */
@Composable
fun SpatialGlassIconButton(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    iconSize: Dp = 20.dp,
    selected: Boolean = false,
    enabled: Boolean = true,
    tint: Color = if (selected) SpatialFrostWhite else SpatialTextSecondary,
    containerColor: Color = if (selected) SpatialGlassActive else SpatialGlassSurfaceRaised
) {
    SpatialGlassSurface(
        modifier = modifier.size(size),
        shape = CircleShape,
        containerColor = containerColor,
        selected = selected,
        enabled = enabled,
        onClick = onClick
    ) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (enabled) tint else SpatialTextMuted,
                modifier = Modifier.size(iconSize)
            )
        }
    }
}

/**
 * Cabecera espacial inspirada en Original 1X (eyebrow + título grande + subtítulo + acciones circulares).
 */
@Composable
fun SpatialSectionHeader(
    title: String,
    subtitle: String,
    modifier: Modifier = Modifier,
    eyebrow: String? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (!eyebrow.isNullOrBlank()) {
                Text(
                    text = eyebrow.uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = SpatialTextMuted
                )
                Spacer(modifier = Modifier.height(2.dp))
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium,
                color = SpatialTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = SpatialTextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            content = actions
        )
    }
}

/**
 * Barra de búsqueda encapsulada en vidrio hundido (estilo "Search in Albums" de Original 1X).
 */
@Composable
fun SpatialSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector = Icons.Rounded.Search,
    onSearchAction: (() -> Unit)? = null,
    trailingAction: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(CircleShape)
            .background(SpatialGlassRecessed)
            .background(SpatialGlassSurface.copy(alpha = 0.06f))
            .border(
                width = 1.dp,
                brush = Brush.verticalGradient(listOf(SpatialBorderSubtle, SpatialBorderFaint)),
                shape = CircleShape
            )
            .padding(start = 14.dp, end = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = leadingIcon,
            contentDescription = null,
            tint = SpatialTextMuted,
            modifier = Modifier.size(19.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Box(
            modifier = Modifier.weight(1f),
            contentAlignment = Alignment.CenterStart
        ) {
            if (query.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SpatialTextMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = SpatialTextPrimary),
                cursorBrush = SolidColor(SpatialFrostWhite),
                keyboardOptions = KeyboardOptions(
                    imeAction = if (onSearchAction != null) ImeAction.Search else ImeAction.Done
                ),
                keyboardActions = KeyboardActions(
                    onSearch = { onSearchAction?.invoke() }
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            IconButton(
                onClick = { onQueryChange("") },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Limpiar búsqueda",
                    tint = SpatialTextSecondary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
        trailingAction?.invoke()
    }
}

fun Modifier.spatialOuterGlow(
    enabled: Boolean,
    color: Color,
    cornerRadius: Dp = 18.dp,
    spread: Dp = 3.dp
): Modifier = if (!enabled) this else this.drawBehind {
    val radiusPx = cornerRadius.toPx()
    val innerPath = Path().apply {
        addRoundRect(
            RoundRect(
                left = 0f,
                top = 0f,
                right = size.width,
                bottom = size.height,
                cornerRadius = CornerRadius(radiusPx, radiusPx)
            )
        )
    }
    clipPath(innerPath, clipOp = ClipOp.Difference) {
        val outerPad = spread.toPx()
        val innerPad = outerPad * 0.48f
        drawRoundRect(
            color = color.copy(alpha = 0.22f),
            topLeft = Offset(-outerPad, -outerPad),
            size = Size(size.width + outerPad * 2f, size.height + outerPad * 2f),
            cornerRadius = CornerRadius(radiusPx + outerPad, radiusPx + outerPad)
        )
        drawRoundRect(
            color = color.copy(alpha = 0.48f),
            topLeft = Offset(-innerPad, -innerPad),
            size = Size(size.width + innerPad * 2f, size.height + innerPad * 2f),
            cornerRadius = CornerRadius(radiusPx + innerPad, radiusPx + innerPad)
        )
    }
}

/**
 * Tarjeta de carátula cuadrada estilo Apple Music Spatial Grid (Original 1X).
 */
@Composable
fun SpatialSquareMediaCard(
    title: String,
    subtitle: String,
    artworkModel: Any?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    fallbackIcon: ImageVector = Icons.Rounded.MusicNote,
    overlayBadge: (@Composable BoxScope.() -> Unit)? = null,
    trailingControl: (@Composable () -> Unit)? = null,
    isActive: Boolean = false
) {
    val style = LocalSpatialStyle.current
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.97f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "squareCardPress"
    )

    Column(
        modifier = modifier
            .scale(pressScale)
            .clip(RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .spatialOuterGlow(
                    enabled = isActive,
                    color = style.accentColor,
                    cornerRadius = 18.dp,
                    spread = 3.5.dp
                )
                .then(
                    if (!isActive) {
                        Modifier.shadow(10.dp, RoundedCornerShape(18.dp), spotColor = Color.Black.copy(alpha = 0.6f))
                    } else {
                        Modifier
                    }
                )
                .clip(RoundedCornerShape(18.dp))
                .background(SpatialGlassSurfaceRaised)
                .border(
                    width = if (isActive) 1.6.dp else 1.dp,
                    brush = Brush.linearGradient(
                        if (isActive) {
                            listOf(style.accentColor, style.accentColor.copy(alpha = 0.55f))
                        } else {
                            listOf(SpatialBorderLight, SpatialBorderFaint)
                        }
                    ),
                    shape = RoundedCornerShape(18.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = fallbackIcon,
                contentDescription = null,
                tint = SpatialTextMuted,
                modifier = Modifier.size(34.dp)
            )
            if (artworkModel != null) {
                AsyncImage(
                    model = artworkModel,
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
            overlayBadge?.invoke(this)
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = if (isActive) style.accentColor else SpatialTextPrimary,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = SpatialTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            trailingControl?.invoke()
        }
    }
}

/**
 * Fila reutilizable de canción con vidrio translúcido, indicador de reproducción y menú contextual.
 */
@Composable
fun SpatialSongRowCard(
    title: String,
    subtitle: String,
    artworkUri: Any?,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIndex: Int? = null,
    trailingBadge: String? = null,
    isOfflineDownloaded: Boolean = false,
    trailingContent: (@Composable () -> Unit)? = null,
    menuContent: (@Composable (dismissMenu: () -> Unit) -> Unit)? = null
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val style = LocalSpatialStyle.current

    SpatialGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 3.5.dp)
            .spatialOuterGlow(
                enabled = isPlaying,
                color = style.accentColor,
                cornerRadius = 18.dp,
                spread = 2.8.dp
            ),
        shape = RoundedCornerShape(18.dp),
        containerColor = if (isPlaying) SpatialGlassSurface.copy(alpha = 0.10f) else SpatialGlassSurface.copy(alpha = 0.06f),
        selected = isPlaying,
        accentColor = if (isPlaying) style.accentColor else SpatialFrostWhite,
        borderWidth = if (isPlaying) 1.25.dp else 1.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (leadingIndex != null) {
                Text(
                    text = leadingIndex.toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isPlaying) SpatialRose else SpatialTextMuted,
                    fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Medium,
                    modifier = Modifier.width(26.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF1A1D27)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = SpatialTextMuted,
                    modifier = Modifier.size(20.dp)
                )
                AsyncImage(
                    model = artworkUri,
                    contentDescription = title,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                if (isPlaying) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.45f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = "Reproduciendo",
                            tint = SpatialRose,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (isPlaying) SpatialRose else SpatialTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    if (isOfflineDownloaded) {
                        Icon(
                            imageVector = Icons.Rounded.DownloadDone,
                            contentDescription = "Disponible sin conexión",
                            tint = SpatialIce,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = SpatialTextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (!trailingBadge.isNullOrBlank()) {
                Surface(
                    shape = CircleShape,
                    color = SpatialGlassRecessed,
                    modifier = Modifier.padding(end = 4.dp)
                ) {
                    Text(
                        text = trailingBadge,
                        style = MaterialTheme.typography.labelSmall,
                        color = SpatialTextSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            if (menuContent != null) {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Opciones",
                            tint = SpatialTextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    SpatialDropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false }
                    ) {
                        menuContent { menuExpanded = false }
                    }
                }
            } else {
                Spacer(modifier = Modifier.width(8.dp))
            }

            trailingContent?.invoke()
        }
    }
}

@Composable
fun SpatialDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    val style = LocalSpatialStyle.current
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = RoundedCornerShape(20.dp),
        containerColor = style.menuSurfaceColor,
        border = BorderStroke(1.dp, style.menuBorderColor),
        tonalElevation = 12.dp,
        content = content
    )
}

/**
 * Selector rápido de tema/fondo en menú desplegable teñido con el estilo activo.
 */
@Composable
fun SpatialThemePickerButton(
    selectedTheme: SpatialThemeMode,
    onSelectTheme: (SpatialThemeMode) -> Unit,
    modifier: Modifier = Modifier
) {
    var expanded by remember { mutableStateOf(false) }
    val style = LocalSpatialStyle.current
    val artworkEffectConfig = LocalSpatialArtworkEffectConfig.current

    Box(modifier = modifier) {
        SpatialGlassIconButton(
            onClick = { expanded = true },
            icon = Icons.Rounded.Palette,
            contentDescription = "Cambiar tema y fondo",
            tint = style.accentColor
        )

        SpatialDropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false }
        ) {
            Text(
                text = "TEMA Y FONDO",
                style = MaterialTheme.typography.labelSmall,
                color = SpatialTextMuted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
            SpatialThemeMode.entries.forEach { themeOption ->
                val isSelected = themeOption == selectedTheme
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = themeOption.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isSelected) SpatialFrostWhite else SpatialTextSecondary
                            )
                            Text(
                                text = themeOption.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = SpatialTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    leadingIcon = {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.linearGradient(
                                        listOf(themeOption.topColor, themeOption.accentColor)
                                    )
                                )
                                .border(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) SpatialFrostWhite else SpatialBorderSubtle,
                                    shape = CircleShape
                                )
                        )
                    },
                    trailingIcon = {
                        if (isSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = style.accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        onSelectTheme(themeOption)
                    }
                )
            }

            HorizontalDivider(
                color = SpatialBorderSubtle,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
            Text(
                text = "EFECTO DE CARÁTULA",
                style = MaterialTheme.typography.labelSmall,
                color = SpatialTextMuted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
            )
            ArtworkEffect.entries.forEach { effectOption ->
                val isEffectSelected = effectOption == artworkEffectConfig.effect
                DropdownMenuItem(
                    text = {
                        Column {
                            Text(
                                text = effectOption.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (isEffectSelected) FontWeight.Bold else FontWeight.Medium,
                                color = if (isEffectSelected) SpatialFrostWhite else SpatialTextSecondary
                            )
                            Text(
                                text = effectOption.subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = SpatialTextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = when (effectOption) {
                                ArtworkEffect.NONE -> Icons.Rounded.Block
                                ArtworkEffect.AURA -> Icons.Rounded.BlurOn
                                ArtworkEffect.CLOUDS -> Icons.Rounded.Cloud
                                ArtworkEffect.PARTICLES -> Icons.Rounded.AutoAwesome
                                ArtworkEffect.PULSES -> Icons.Rounded.Adjust
                            },
                            contentDescription = null,
                            tint = if (isEffectSelected) style.accentColor else SpatialTextMuted,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    trailingIcon = {
                        if (isEffectSelected) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = style.accentColor,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    },
                    onClick = {
                        expanded = false
                        artworkEffectConfig.onSelectEffect(effectOption)
                    }
                )
            }
        }
    }
}

@Composable
fun SpatialDropdownItem(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    enabled: Boolean = true,
    tint: Color = SpatialTextPrimary
) {
    DropdownMenuItem(
        text = {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = if (enabled) tint else SpatialTextMuted
            )
        },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (enabled) tint else SpatialTextMuted,
                modifier = Modifier.size(18.dp)
            )
        },
        enabled = enabled,
        onClick = onClick
    )
}

val YouTubeBrandIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "YouTubeBrandIcon",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = SolidColor(Color.White),
            pathFillType = PathFillType.EvenOdd
        ) {
            // Contorno redondeado oficial de YouTube
            moveTo(21.58f, 7.19f)
            curveTo(21.35f, 6.32f, 20.68f, 5.65f, 19.81f, 5.42f)
            curveTo(18.25f, 5.0f, 12.0f, 5.0f, 12.0f, 5.0f)
            curveTo(12.0f, 5.0f, 5.75f, 5.0f, 4.19f, 5.42f)
            curveTo(3.32f, 5.65f, 2.65f, 6.32f, 2.42f, 7.19f)
            curveTo(2.0f, 8.75f, 2.0f, 12.0f, 2.0f, 12.0f)
            curveTo(2.0f, 12.0f, 2.0f, 15.25f, 2.42f, 16.81f)
            curveTo(2.65f, 17.68f, 3.32f, 18.35f, 4.19f, 18.58f)
            curveTo(5.75f, 19.0f, 12.0f, 19.0f, 12.0f, 19.0f)
            curveTo(12.0f, 19.0f, 18.25f, 19.0f, 19.81f, 18.58f)
            curveTo(20.68f, 18.35f, 21.35f, 17.68f, 21.58f, 16.81f)
            curveTo(22.0f, 15.25f, 22.0f, 12.0f, 22.0f, 12.0f)
            curveTo(22.0f, 12.0f, 22.0f, 8.75f, 21.58f, 7.19f)
            close()
            // Recorte del triángulo de reproducción central
            moveTo(10.0f, 15.0f)
            lineTo(15.2f, 12.0f)
            lineTo(10.0f, 9.0f)
            close()
        }
    }.build()
}

val SoundCloudBrandIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "SoundCloudBrandIcon",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(fill = SolidColor(Color.White)) {
            // Nube derecha característica de SoundCloud
            moveTo(11.6f, 17.2f)
            lineTo(18.8f, 17.2f)
            curveTo(20.85f, 17.2f, 22.5f, 15.55f, 22.5f, 13.5f)
            curveTo(22.5f, 11.65f, 21.12f, 10.12f, 19.32f, 9.86f)
            curveTo(18.82f, 7.32f, 16.58f, 5.4f, 13.9f, 5.4f)
            curveTo(13.02f, 5.4f, 12.18f, 5.61f, 11.44f, 5.99f)
            curveTo(11.12f, 6.15f, 10.92f, 6.48f, 10.92f, 6.84f)
            lineTo(10.92f, 16.52f)
            curveTo(10.92f, 16.9f, 11.22f, 17.2f, 11.6f, 17.2f)
            close()
            // Barra 4 (más cercana a la nube)
            moveTo(8.55f, 7.9f)
            lineTo(9.35f, 7.9f)
            curveTo(9.65f, 7.9f, 9.9f, 8.15f, 9.9f, 8.45f)
            lineTo(9.9f, 16.65f)
            curveTo(9.9f, 16.95f, 9.65f, 17.2f, 9.35f, 17.2f)
            lineTo(8.55f, 17.2f)
            curveTo(8.25f, 17.2f, 8.0f, 16.95f, 8.0f, 16.65f)
            lineTo(8.0f, 8.45f)
            curveTo(8.0f, 8.15f, 8.25f, 7.9f, 8.55f, 7.9f)
            close()
            // Barra 3
            moveTo(5.95f, 9.9f)
            lineTo(6.75f, 9.9f)
            curveTo(7.05f, 9.9f, 7.3f, 10.15f, 7.3f, 10.45f)
            lineTo(7.3f, 16.65f)
            curveTo(7.3f, 16.95f, 7.05f, 17.2f, 6.75f, 17.2f)
            lineTo(5.95f, 17.2f)
            curveTo(5.65f, 17.2f, 5.4f, 16.95f, 5.4f, 16.65f)
            lineTo(5.4f, 10.45f)
            curveTo(5.4f, 10.15f, 5.65f, 9.9f, 5.95f, 9.9f)
            close()
            // Barra 2
            moveTo(3.45f, 11.4f)
            lineTo(4.15f, 11.4f)
            curveTo(4.45f, 11.4f, 4.7f, 11.65f, 4.7f, 11.95f)
            lineTo(4.7f, 16.65f)
            curveTo(4.7f, 16.95f, 4.45f, 17.2f, 4.15f, 17.2f)
            lineTo(3.45f, 17.2f)
            curveTo(3.15f, 17.2f, 2.9f, 16.95f, 2.9f, 16.65f)
            lineTo(2.9f, 11.95f)
            curveTo(2.9f, 11.65f, 3.15f, 11.4f, 3.45f, 11.4f)
            close()
            // Barra 1 (izquierda)
            moveTo(1.55f, 13.0f)
            lineTo(2.15f, 13.0f)
            curveTo(2.4f, 13.0f, 2.6f, 13.2f, 2.6f, 13.45f)
            lineTo(2.6f, 16.65f)
            curveTo(2.6f, 16.95f, 2.38f, 17.2f, 2.08f, 17.2f)
            lineTo(1.55f, 17.2f)
            curveTo(1.25f, 17.2f, 1.0f, 16.95f, 1.0f, 16.65f)
            lineTo(1.0f, 13.55f)
            curveTo(1.0f, 13.25f, 1.25f, 13.0f, 1.55f, 13.0f)
            close()
        }
    }.build()
}

data class SpatialNavItem(
    val index: Int,
    val label: String,
    val icon: ImageVector
)

/**
 * Cápsula flotante inferior de navegación minimalista (solo íconos).
 */
@Composable
fun SpatialBottomNavDock(
    items: List<SpatialNavItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val style = LocalSpatialStyle.current
    SpatialGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 22.dp),
        shape = CircleShape,
        containerColor = style.dockSurfaceColor,
        elevationShadow = 20.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { item ->
                val isSelected = item.index == selectedIndex
                val fgColor by animateColorAsState(
                    targetValue = if (isSelected) SpatialFrostWhite else Color(0xB8F8FAFC),
                    animationSpec = tween(220),
                    label = "navFg"
                )
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) Color.White.copy(alpha = 0.22f) else Color.Transparent,
                    animationSpec = tween(220),
                    label = "navBg"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(CircleShape)
                        .background(bgColor)
                        .then(
                            if (isSelected) {
                                Modifier.border(
                                    width = 1.dp,
                                    brush = Brush.verticalGradient(
                                        listOf(SpatialBorderLight, SpatialBorderFaint)
                                    ),
                                    shape = CircleShape
                                )
                            } else {
                                Modifier
                            }
                        )
                        .clickable { onSelect(item.index) }
                        .padding(vertical = 11.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = fgColor,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

/**
 * Diálogo modal con cristal ahumado espacial y borde especular, unificado en toda la app.
 */
@Composable
fun SpatialDialog(
    onDismissRequest: () -> Unit,
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    content: @Composable ColumnScope.() -> Unit,
    actions: @Composable RowScope.() -> Unit
) {
    val style = LocalSpatialStyle.current
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        SpatialGlassSurface(
            modifier = Modifier
                .fillMaxWidth(0.90f)
                .widthIn(max = 420.dp),
            shape = RoundedCornerShape(28.dp),
            containerColor = style.menuSurfaceColor,
            elevationShadow = 28.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 20.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (icon != null) {
                        SpatialGlassSurface(
                            modifier = Modifier.size(36.dp),
                            shape = CircleShape,
                            containerColor = SpatialGlassSurfaceRaised
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = SpatialFrostWhite,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleLarge,
                            color = SpatialTextPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!subtitle.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = SpatialTextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                content()
                Spacer(modifier = Modifier.height(18.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.End),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions
                )
            }
        }
    }
}

/**
 * Campo de texto empotrado en cristal ahumado para diálogos.
 */
@Composable
fun SpatialInputField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    label: String? = null,
    enabled: Boolean = true
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = label?.let { { Text(it) } },
        placeholder = { Text(placeholder, color = SpatialTextMuted) },
        singleLine = true,
        enabled = enabled,
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = SpatialGlassRecessed,
            unfocusedContainerColor = SpatialGlassRecessed,
            disabledContainerColor = SpatialGlassRecessed.copy(alpha = 0.25f),
            focusedBorderColor = SpatialBorderActive,
            unfocusedBorderColor = SpatialBorderSubtle,
            focusedTextColor = SpatialTextPrimary,
            unfocusedTextColor = SpatialTextPrimary,
            focusedLabelColor = SpatialTextSecondary,
            unfocusedLabelColor = SpatialTextMuted,
            cursorColor = SpatialFrostWhite
        )
    )
}

/**
 * Contenedor estándar para tarjetas de vidrio en ajustes / DSP Studio / diálogos.
 */
@Composable
fun SpatialPanelCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    SpatialGlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        containerColor = SpatialGlassSurfaceRaised
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}

/**
 * Estado compartido para arrastrar y reordenar elementos verticalmente dentro de una LazyColumn.
 */
class SpatialDragReorderState(val listState: LazyListState) {
    var draggingIndex by mutableStateOf<Int?>(null)
    var dragOffsetY by mutableFloatStateOf(0f)

    fun reset() {
        draggingIndex = null
        dragOffsetY = 0f
    }
}

@Composable
fun rememberSpatialDragReorderState(
    listState: LazyListState,
    vararg keys: Any?
): SpatialDragReorderState = remember(listState, *keys) {
    SpatialDragReorderState(listState)
}

fun Modifier.spatialReorderItemGraphics(
    isDragging: Boolean,
    dragOffsetY: Float
): Modifier = this
    .zIndex(if (isDragging) 1f else 0f)
    .graphicsLayer {
        translationY = if (isDragging) dragOffsetY else 0f
        val scale = if (isDragging) 1.02f else 1f
        scaleX = scale
        scaleY = scale
    }

/**
 * Asa de arrastre reutilizable para reordenar elementos en cola o playlists con retroalimentación háptica.
 */
@Composable
fun SpatialReorderDragHandle(
    state: SpatialDragReorderState,
    itemKey: Any,
    index: Int,
    itemCount: Int,
    headerOffset: Int = 0,
    handleSize: Dp = 32.dp,
    onMove: (from: Int, to: Int) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val liveIndex by rememberUpdatedState(index)
    val latestCount by rememberUpdatedState(itemCount)
    val latestHeaderOffset by rememberUpdatedState(headerOffset)
    val latestOnMove by rememberUpdatedState(onMove)
    val isDragging = state.draggingIndex == index

    Box(
        modifier = Modifier
            .size(handleSize)
            .pointerInput(itemKey) {
                detectVerticalDragGestures(
                    onDragStart = {
                        state.draggingIndex = liveIndex
                        state.dragOffsetY = 0f
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        state.dragOffsetY += dragAmount
                        val cur = state.draggingIndex ?: return@detectVerticalDragGestures
                        val offset = latestHeaderOffset
                        val visible = state.listState.layoutInfo.visibleItemsInfo
                        val curInfo = visible.firstOrNull { it.index == cur + offset }
                            ?: return@detectVerticalDragGestures
                        val draggedCenter = curInfo.offset + state.dragOffsetY + curInfo.size / 2f

                        val nextInfo = if (cur + 1 < latestCount) {
                            visible.firstOrNull { it.index == cur + 1 + offset }
                        } else null
                        val prevInfo = if (cur - 1 >= 0) {
                            visible.firstOrNull { it.index == cur - 1 + offset }
                        } else null

                        if (nextInfo != null && draggedCenter > nextInfo.offset + nextInfo.size / 2f) {
                            latestOnMove(cur, cur + 1)
                            state.draggingIndex = cur + 1
                            state.dragOffsetY -= (nextInfo.offset - curInfo.offset).toFloat()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        } else if (prevInfo != null && draggedCenter < prevInfo.offset + prevInfo.size / 2f) {
                            latestOnMove(cur, cur - 1)
                            state.draggingIndex = cur - 1
                            state.dragOffsetY -= (prevInfo.offset - curInfo.offset).toFloat()
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    },
                    onDragEnd = { state.reset() },
                    onDragCancel = { state.reset() }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Rounded.DragHandle,
            contentDescription = "Arrastrar para reordenar",
            tint = if (isDragging) {
                SpatialFrostWhite.copy(alpha = 0.90f)
            } else {
                SpatialTextMuted.copy(alpha = 0.42f)
            },
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun ArtistNewReleaseBanner(
    badgeTitle: String,
    releaseTitle: String,
    thumbnailUrl: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val style = LocalSpatialStyle.current
    val shape = RoundedCornerShape(18.dp)
    SpatialGlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = shape,
        containerColor = style.menuSurfaceColor.copy(alpha = 0.90f),
        borderWidth = 0.dp,
        elevationShadow = 10.dp,
        onClick = onClick
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(
                            style.accentColor.copy(alpha = 0.14f),
                            Color(0x1A0B0D14)
                        )
                    )
                )
                .border(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            style.accentColor.copy(alpha = 0.45f),
                            SpatialBorderSubtle,
                            SpatialBorderFaint
                        )
                    ),
                    shape = shape
                )
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1A1D27))
                    .border(1.dp, style.accentColor.copy(alpha = 0.30f), RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Album,
                    contentDescription = null,
                    tint = SpatialTextMuted,
                    modifier = Modifier.size(24.dp)
                )
                AsyncImage(
                    model = thumbnailUrl,
                    contentDescription = releaseTitle,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = badgeTitle,
                    style = MaterialTheme.typography.titleSmall,
                    color = SpatialTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = releaseTitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = SpatialTextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = "Abrir nuevo lanzamiento",
                tint = style.accentColor,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
fun SpatialToastHost(modifier: Modifier = Modifier) {
    val event by SpatialToastManager.events.collectAsState()
    val style = LocalSpatialStyle.current

    LaunchedEffect(event?.id) {
        val current = event ?: return@LaunchedEffect
        delay(current.durationMs)
        SpatialToastManager.dismiss(current.id)
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(top = 12.dp, start = 20.dp, end = 20.dp)
            .zIndex(50f),
        contentAlignment = Alignment.TopCenter
    ) {
        AnimatedVisibility(
            visible = event != null,
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { -it / 2 } + scaleIn(tween(220), initialScale = 0.94f),
            exit = fadeOut(tween(160)) + slideOutVertically(tween(180)) { -it / 2 } + scaleOut(tween(160), targetScale = 0.96f)
        ) {
            val active = event ?: return@AnimatedVisibility
            val borderAccent = if (active.isError) SpatialDanger else style.accentColor
            SpatialGlassSurface(
                shape = CircleShape,
                containerColor = style.menuSurfaceColor.copy(alpha = 0.94f),
                borderWidth = 0.dp,
                elevationShadow = 16.dp,
                onClick = { SpatialToastManager.dismiss(active.id) }
            ) {
                Row(
                    modifier = Modifier
                        .background(
                            Brush.horizontalGradient(
                                listOf(
                                    borderAccent.copy(alpha = 0.16f),
                                    Color(0x140A0C12)
                                )
                            )
                        )
                        .border(
                            width = 1.dp,
                            brush = Brush.linearGradient(
                                listOf(
                                    borderAccent.copy(alpha = 0.55f),
                                    SpatialBorderSubtle
                                )
                            ),
                            shape = CircleShape
                        )
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(9.dp)
                ) {
                    Icon(
                        imageVector = if (active.isError) Icons.Rounded.ErrorOutline else Icons.Rounded.Info,
                        contentDescription = null,
                        tint = borderAccent,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = active.message,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = SpatialTextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (!active.actionLabel.isNullOrBlank() && active.onAction != null) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(borderAccent.copy(alpha = 0.22f))
                                .border(1.dp, borderAccent.copy(alpha = 0.50f), CircleShape)
                                .clickable {
                                    SpatialToastManager.dismiss(active.id)
                                    active.onAction.invoke()
                                }
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text(
                                text = active.actionLabel,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = borderAccent,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SpatialRightScrollbar(
    listState: LazyListState,
    itemCount: Int,
    modifier: Modifier = Modifier
) {
    if (itemCount < 6) return
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current
    val thumbSizeDp = 52.dp
    val thumbSizePx = with(density) { thumbSizeDp.toPx() }
    var trackHeightPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val scrollFraction by remember(listState, itemCount) {
        derivedStateOf {
            if (itemCount <= 1) 0f
            else (listState.firstVisibleItemIndex.toFloat() / (itemCount - 1).toFloat()).coerceIn(0f, 1f)
        }
    }
    val activeFraction = if (isDragging) dragFraction else scrollFraction

    Box(
        modifier = modifier
            .width(24.dp)
            .fillMaxHeight()
            .onSizeChanged { trackHeightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(itemCount) {
                detectTapGestures { offset ->
                    val frac = (offset.y / trackHeightPx).coerceIn(0f, 1f)
                    dragFraction = frac
                    val idx = (frac * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
                    coroutineScope.launch { listState.scrollToItem(idx) }
                }
            }
            .pointerInput(itemCount) {
                detectVerticalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        val frac = (offset.y / trackHeightPx).coerceIn(0f, 1f)
                        dragFraction = frac
                        val idx = (frac * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
                        coroutineScope.launch { listState.scrollToItem(idx) }
                    },
                    onVerticalDrag = { change, _ ->
                        change.consume()
                        val frac = (change.position.y / trackHeightPx).coerceIn(0f, 1f)
                        dragFraction = frac
                        val idx = (frac * (itemCount - 1)).roundToInt().coerceIn(0, itemCount - 1)
                        coroutineScope.launch { listState.scrollToItem(idx) }
                    },
                    onDragEnd = { isDragging = false },
                    onDragCancel = { isDragging = false }
                )
            }
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.Center)
                .width(3.dp)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.12f))
        )
        val maxOffsetPx = (trackHeightPx - thumbSizePx).coerceAtLeast(0f)
        val thumbOffsetY = (activeFraction * maxOffsetPx).roundToInt()
        Box(
            modifier = Modifier
                .offset { IntOffset(x = 0, y = thumbOffsetY) }
                .align(Alignment.TopCenter)
                .width(if (isDragging) 10.dp else 6.dp)
                .height(thumbSizeDp)
                .clip(CircleShape)
                .background(if (isDragging) SpatialFrostWhite else Color.White.copy(alpha = 0.55f))
        )
    }
}

@Composable
fun SpatialScrollToTopButton(
    visible: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + scaleIn(tween(180), initialScale = 0.85f),
        exit = fadeOut(tween(150)) + scaleOut(tween(150), targetScale = 0.85f),
        modifier = modifier
    ) {
        Surface(
            onClick = onClick,
            modifier = Modifier
                .size(44.dp)
                .shadow(14.dp, CircleShape, spotColor = Color.Black.copy(alpha = 0.7f)),
            shape = CircleShape,
            color = SpatialFrostWhite
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.ArrowUpward,
                    contentDescription = "Subir al inicio",
                    tint = SpatialObsidian,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

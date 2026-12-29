package com.example.musiczui.ui.components

import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.LruCache
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.palette.graphics.Palette
import coil.Coil
import coil.request.ImageRequest
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialThemeMode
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

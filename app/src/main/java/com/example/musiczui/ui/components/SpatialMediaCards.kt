package com.example.musiczui.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DownloadDone
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderFaint
import com.example.musiczui.ui.theme.SpatialBorderLight
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassRecessed
import com.example.musiczui.ui.theme.SpatialGlassSurface
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialIce
import com.example.musiczui.ui.theme.SpatialRose
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary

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

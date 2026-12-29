package com.example.musiczui.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Adjust
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.musiczui.ui.theme.ArtworkEffect
import com.example.musiczui.ui.theme.LocalSpatialArtworkEffectConfig
import com.example.musiczui.ui.theme.LocalSpatialStyle
import com.example.musiczui.ui.theme.SpatialBorderActive
import com.example.musiczui.ui.theme.SpatialBorderFaint
import com.example.musiczui.ui.theme.SpatialBorderSubtle
import com.example.musiczui.ui.theme.SpatialFrostWhite
import com.example.musiczui.ui.theme.SpatialGlassRecessed
import com.example.musiczui.ui.theme.SpatialGlassSurface
import com.example.musiczui.ui.theme.SpatialGlassSurfaceRaised
import com.example.musiczui.ui.theme.SpatialTextMuted
import com.example.musiczui.ui.theme.SpatialTextPrimary
import com.example.musiczui.ui.theme.SpatialTextSecondary
import com.example.musiczui.ui.theme.SpatialThemeMode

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

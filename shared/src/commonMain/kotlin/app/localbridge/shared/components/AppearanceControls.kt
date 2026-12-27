package app.localbridge.shared.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.localbridge.shared.design.LobbyPaletteCollection
import app.localbridge.shared.design.LobbyThemeDefinition
import app.localbridge.shared.design.ThemeMode
import app.localbridge.shared.design.lobbyPressable
import app.localbridge.shared.design.withPalette
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.CaretRight
import com.adamglin.phosphoricons.bold.Check

/**
 * Compact settings summary row. Shows the current selection as a labeled value
 * and opens the dedicated modal picker instead of rendering every option inline.
 */
@Composable
fun AppearanceSummaryRow(
    label: String,
    value: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    subtitle: String? = null,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f }
            .lobbyPressable(shape = shape, enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        trailing?.invoke(this)
        Icon(
            imageVector = PhosphorIcons.Bold.CaretRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp)
        )
    }
}

/**
 * Reusable Settings picker modal sheet. Keeps the sheet open when selecting options so live
 * changes are reflected immediately, and closes when pressing Back or the header Back button.
 */
@Composable
fun SettingsPickerSheet(
    title: String,
    icon: ImageVector,
    subtitle: String? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    maxListHeight: Dp = 440.dp,
    onDismissRequest: () -> Unit,
    preview: (@Composable ColumnScope.() -> Unit)? = null,
    footer: (@Composable ColumnScope.() -> Unit)? = null,
    optionsContent: @Composable ColumnScope.() -> Unit
) {
    LobbySheet(onDismissRequest = onDismissRequest) {
        SheetHeader(
            title = title,
            icon = icon,
            accent = accent,
            subtitle = subtitle,
            trailing = { SheetBackButton() }
        )
        preview?.invoke(this)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = maxListHeight)
                .verticalScroll(rememberScrollState())
                .selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(4.dp),
            content = optionsContent
        )
        footer?.invoke(this)
    }
}

/** Split light/dark preview tile reflecting a theme's resolved background and accent tokens. */
@Composable
fun ThemePreviewTile(
    theme: LobbyThemeDefinition,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp
) {
    val shape = RoundedCornerShape(size * 0.28f)
    Row(
        modifier = modifier
            .size(size)
            .clip(shape)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), shape)
    ) {
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(theme.lightColors.background),
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.size(size * 0.28f).clip(CircleShape).background(theme.lightColors.primary))
        }
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .background(theme.darkColors.background),
            contentAlignment = Alignment.Center
        ) {
            Box(Modifier.size(size * 0.28f).clip(CircleShape).background(theme.darkColors.primary))
        }
    }
}

/** Seed colors shown for a palette collection, or the active theme's colors for theme default. */
fun paletteSwatchColors(
    palette: LobbyPaletteCollection?,
    theme: LobbyThemeDefinition
): List<Color> = if (palette == null) {
    listOf(
        theme.lightColors.primary,
        theme.lightColors.secondary,
        theme.darkColors.primary,
        theme.darkColors.background
    )
} else {
    listOf(palette.lightSeed, palette.jewelSeed, palette.darkSeed, palette.baseSeed)
}

/** Compact 2x2 color-dot tile used for palette summaries and picker rows. */
@Composable
fun PaletteSwatchTile(
    colors: List<Color>,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp
) {
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f), shape),
        contentAlignment = Alignment.Center
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(size * 0.06f)) {
            colors.take(4).chunked(2).forEach { rowColors ->
                Row(horizontalArrangement = Arrangement.spacedBy(size * 0.06f)) {
                    rowColors.forEach { color ->
                        Box(
                            modifier = Modifier
                                .size(size * 0.24f)
                                .clip(CircleShape)
                                .background(color)
                                .border(0.5.dp, Color.Black.copy(alpha = 0.16f), CircleShape)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ThemePickerRow(
    theme: LobbyThemeDefinition,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    paletteId: String? = null
) {
    AppearanceOptionRow(
        title = theme.name,
        subtitle = theme.subtitle,
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        leading = { ThemePreviewTile(theme = theme.withPalette(paletteId), size = 40.dp) },
        badge = if (theme.sourceFormat != "builtin") "Custom" else null
    )
}

@Composable
fun PalettePickerRow(
    palette: LobbyPaletteCollection?,
    theme: LobbyThemeDefinition,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppearanceOptionRow(
        title = palette?.name ?: "Theme default",
        subtitle = palette?.subtitle ?: "Uses ${theme.name} colors",
        selected = selected,
        onClick = onClick,
        modifier = modifier,
        leading = { PaletteSwatchTile(colors = paletteSwatchColors(palette, theme), size = 40.dp) }
    )
}

@Composable
fun ThemeModePickerRow(
    mode: ThemeMode,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    AppearanceOptionRow(
        title = mode.title,
        subtitle = mode.subtitle,
        selected = selected,
        onClick = onClick,
        modifier = modifier
    )
}

@Composable
fun AppearanceOptionRow(
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leading: (@Composable () -> Unit)? = null,
    badge: String? = null,
    enabled: Boolean = true
) {
    val shape = RoundedCornerShape(14.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer { alpha = if (enabled) 1f else 0.5f }
            .clip(shape)
            .background(
                color = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else Color.Transparent,
                shape = shape
            )
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.RadioButton,
                onClick = onClick
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (leading != null) {
            leading()
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (badge != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                            .padding(horizontal = 5.dp, vertical = 1.dp)
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = PhosphorIcons.Bold.Check,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(12.dp)
                )
            }
        } else {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f), CircleShape)
            )
        }
    }
}

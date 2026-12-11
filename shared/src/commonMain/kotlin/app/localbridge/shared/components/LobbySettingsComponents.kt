package app.localbridge.shared.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.SectionLabel
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LobbyChipStyle
import app.localbridge.shared.design.LobbySliderStyle
import app.localbridge.shared.design.LobbySwitchStyle
import app.localbridge.shared.design.LocalAnimationMode
import app.localbridge.shared.design.LocalLobbyMotion
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.design.lobbyPressable
import app.localbridge.shared.design.lobbyReveal
import app.localbridge.shared.design.tonal
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.ArrowLeft
import com.adamglin.phosphoricons.bold.CaretRight
import com.adamglin.phosphoricons.bold.Check
import com.adamglin.phosphoricons.bold.X

@Composable
private fun isDarkSurface(): Boolean =
    MaterialTheme.colorScheme.surface.luminance() < 0.5f || isSystemInDarkTheme() && MaterialTheme.colorScheme.background.luminance() < 0.5f

@Composable
fun TonalIconChip(
    icon: ImageVector,
    accent: Color = MaterialTheme.colorScheme.primary,
    sizeDp: Int = 44,
    modifier: Modifier = Modifier
) {
    val pair = tonal(
        accent = accent,
        dark = isDarkSurface(),
        surfaceBase = MaterialTheme.colorScheme.surfaceContainer,
        onSurfaceBase = MaterialTheme.colorScheme.onSurface
    )
    val spec = LocalLobbyThemeSpec.current
    val cornerFactor = (spec.shapes.smallDp / 14f).coerceIn(0.35f, 1.15f)
    Box(
        modifier = modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape((sizeDp * 0.34f * cornerFactor).dp))
            .background(pair.container),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = pair.content,
            modifier = Modifier.size((sizeDp * 0.5f).dp)
        )
    }
}

@Composable
fun SettingsRow(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    trailingMeta: String? = null,
    trailing: (@Composable RowScope.() -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val rowMod = if (onClick != null) {
        modifier.fillMaxWidth().lobbyPressable(shape = RoundedCornerShape(4.dp), onClick = onClick)
    } else {
        modifier.fillMaxWidth()
    }
    Row(
        modifier = rowMod.padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (icon != null) {
            TonalIconChip(icon = icon, accent = accent, sizeDp = 42)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (!trailingMeta.isNullOrBlank()) {
            Text(
                trailingMeta,
                style = MaterialTheme.typography.labelMedium,
                color = accent
            )
        }
        if (trailing != null) {
            trailing()
        } else if (onClick != null) {
            Icon(
                imageVector = PhosphorIcons.Bold.CaretRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
fun SettingsToggle(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector? = null,
    accent: Color = MaterialTheme.colorScheme.primary,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .lobbyPressable(shape = RoundedCornerShape(4.dp), enabled = enabled) {
                onCheckedChange(!checked)
            }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (icon != null) {
            TonalIconChip(icon = icon, accent = accent, sizeDp = 42)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        LobbySwitch(checked = checked, onCheckedChange = onCheckedChange, enabled = enabled)
    }
}

@Composable
fun LobbySwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val spec = LocalLobbyThemeSpec.current
    val motion = LocalLobbyMotion.current
    when (spec.components.switchStyle) {
        LobbySwitchStyle.MATERIAL -> {
            Switch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = onCheckedChange,
                modifier = modifier,
                colors = SwitchDefaults.colors(
                    uncheckedThumbColor = if (spec.isDark) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.secondary,
                    uncheckedIconColor = MaterialTheme.colorScheme.surface,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    uncheckedBorderColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (spec.isDark) 0.50f else 0.55f)
                ),
                thumbContent = {
                    Icon(
                        imageVector = if (checked) PhosphorIcons.Bold.Check else PhosphorIcons.Bold.X,
                        contentDescription = null,
                        modifier = Modifier.size(SwitchDefaults.IconSize)
                    )
                }
            )
        }
        LobbySwitchStyle.CUPERTINO -> {
            val onTrack = MaterialTheme.colorScheme.tertiary
            val offTrack = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (spec.isDark) 0.28f else 0.24f)
            val trackColor by animateColorAsState(
                targetValue = if (checked) onTrack else offTrack,
                animationSpec = motion.defaultEffectsColor,
                label = "iosSwitchTrack"
            )
            val thumbOffset by animateDpAsState(
                targetValue = if (checked) 20.dp else 0.dp,
                animationSpec = motion.fastSpatialDp,
                label = "iosSwitchThumb"
            )
            Box(
                modifier = modifier
                    .size(width = 51.dp, height = 31.dp)
                    .clip(CircleShape)
                    .background(trackColor.copy(alpha = if (enabled) 1f else 0.45f))
                    .clickable(
                        enabled = enabled,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onCheckedChange(!checked) }
                    .padding(2.dp)
            ) {
                Box(
                    modifier = Modifier
                        .offset(x = thumbOffset)
                        .size(27.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                )
            }
        }
        LobbySwitchStyle.FLUENT -> {
            val trackW = spec.dimensions.switchWidthDp.dp
            val trackH = spec.dimensions.switchHeightDp.dp
            val thumbSize = (spec.dimensions.switchHeightDp - 10f).coerceAtLeast(12f).dp
            val travel = (spec.dimensions.switchWidthDp - spec.dimensions.switchHeightDp).coerceAtLeast(14f).dp
            val trackBg by animateColorAsState(
                targetValue = if (checked) MaterialTheme.colorScheme.primary else Color.Transparent,
                animationSpec = motion.defaultEffectsColor,
                label = "fluentSwitchTrack"
            )
            val borderColor by animateColorAsState(
                targetValue = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                animationSpec = motion.defaultEffectsColor,
                label = "fluentSwitchBorder"
            )
            val thumbOffset by animateDpAsState(
                targetValue = if (checked) travel else 0.dp,
                animationSpec = motion.fastSpatialDp,
                label = "fluentSwitchThumb"
            )
            Box(
                modifier = modifier
                    .size(width = trackW, height = trackH)
                    .clip(CircleShape)
                    .background(trackBg.copy(alpha = if (enabled) 1f else 0.45f))
                    .border(1.25.dp, borderColor.copy(alpha = if (enabled) 1f else 0.45f), CircleShape)
                    .clickable(
                        enabled = enabled,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onCheckedChange(!checked) }
                    .padding(horizontal = 5.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(
                    modifier = Modifier
                        .offset(x = thumbOffset)
                        .size(thumbSize)
                        .clip(CircleShape)
                        .background(if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                )
            }
        }
    }
}

@Composable
fun LobbyFilterChip(
    selected: Boolean,
    onClick: () -> Unit,
    label: String,
    modifier: Modifier = Modifier
) {
    val spec = LocalLobbyThemeSpec.current
    val shape = RoundedCornerShape(spec.shapes.chipRadiusDp.dp)
    when (spec.components.chipStyle) {
        LobbyChipStyle.TONAL_PILL, LobbyChipStyle.FROSTED_GLASS -> {
            val isTonal = spec.components.chipStyle == LobbyChipStyle.TONAL_PILL
            val baseBg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
            val textColor = when {
                selected && isTonal -> MaterialTheme.colorScheme.onPrimaryContainer
                selected -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            if (!spec.isGlass && isTonal) {
                FilterChip(
                    selected = selected,
                    onClick = onClick,
                    shape = shape,
                    label = { Text(label, maxLines = 1) },
                    modifier = modifier
                )
            } else {
                Surface(
                    modifier = modifier
                        .lobbyPressable(shape = shape, onClick = onClick)
                        .lobbyGlassSurface(
                            shape = shape,
                            spec = spec,
                            baseColor = baseBg,
                            fillAlpha = if (selected) spec.elevatedFillAlpha else spec.cardFillAlpha,
                            strokeWidthDp = 0.85f
                        ),
                    shape = shape,
                    color = Color.Transparent,
                    contentColor = textColor
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = textColor,
                            maxLines = 1
                        )
                    }
                }
            }
        }
        LobbyChipStyle.FLUENT_OUTLINE -> {
            val bg = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow
            val stroke = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
            Surface(
                modifier = modifier.lobbyPressable(shape = shape, onClick = onClick),
                shape = shape,
                color = bg,
                border = BorderStroke(if (selected) 1.5.dp else 1.dp, stroke),
                contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
fun SettingsSelectable(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val motion = LocalLobbyMotion.current
    val spec = LocalLobbyThemeSpec.current
    val baseR = spec.shapes.groupOuterRadiusDp
    val selectedR = if (spec.motion.cornerMorphOnSelect) (baseR + 8f).coerceAtMost(28f) else baseR
    val radius by animateDpAsState(
        targetValue = if (selected) selectedR.dp else baseR.dp,
        animationSpec = motion.fastSpatialDp,
        label = "selectableRadius"
    )
    val bg by animateColorAsState(
        targetValue = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = motion.defaultEffectsColor,
        label = "selectableBg"
    )
    val shape = RoundedCornerShape(radius)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .lobbyPressable(shape = shape, onClick = onClick)
            .let {
                if (spec.isGlass || spec.hasBorderStroke) {
                    it.lobbyGlassSurface(shape, spec, bg, fillAlpha = if (selected) spec.elevatedFillAlpha else spec.cardFillAlpha)
                } else it
            },
        shape = shape,
        color = if (spec.isGlass || spec.hasBorderStroke) Color.Transparent else bg,
        contentColor = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (selected) {
                Icon(
                    imageVector = PhosphorIcons.Bold.Check,
                    contentDescription = "Selected",
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/** Theme-independent slider reading colors and track style from [LocalLobbyThemeSpec]. */
@Composable
fun LobbySlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    steps: Int = 0,
    onValueChangeFinished: (() -> Unit)? = null,
    accentOverride: Color? = null,
    modifier: Modifier = Modifier
) {
    val spec = LocalLobbyThemeSpec.current
    val activeColor = accentOverride ?: MaterialTheme.colorScheme.primary
    val colors = when (spec.components.sliderStyle) {
        LobbySliderStyle.CUPERTINO -> SliderDefaults.colors(
            thumbColor = Color.White,
            activeTrackColor = activeColor,
            inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
        )
        LobbySliderStyle.FLUENT -> SliderDefaults.colors(
            thumbColor = activeColor,
            activeTrackColor = activeColor,
            inactiveTrackColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.7f)
        )
        LobbySliderStyle.MATERIAL -> SliderDefaults.colors(
            thumbColor = activeColor,
            activeTrackColor = activeColor,
            inactiveTrackColor = activeColor.copy(alpha = 0.24f)
        )
    }
    Slider(
        value = value.coerceIn(valueRange.start, valueRange.endInclusive),
        onValueChange = onValueChange,
        valueRange = valueRange,
        steps = steps,
        onValueChangeFinished = onValueChangeFinished,
        colors = colors,
        modifier = modifier
    )
}

@Composable
fun SettingsSlider(
    title: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    steps: Int = 0,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
            Text(valueLabel, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
        }
        LobbySlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            steps = steps,
            onValueChangeFinished = onValueChangeFinished
        )
    }
}

@Composable
fun SettingsInfoCard(
    title: String,
    body: String,
    icon: ImageVector,
    accent: Color = MaterialTheme.colorScheme.primary,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val pair = tonal(
        accent = accent,
        dark = isDarkSurface(),
        surfaceBase = MaterialTheme.colorScheme.surfaceContainer,
        onSurfaceBase = MaterialTheme.colorScheme.onSurface
    )
    val spec = LocalLobbyThemeSpec.current
    val infoShape = RoundedCornerShape(spec.shapes.cardRadiusDp.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .let {
                if (spec.isGlass || spec.hasBorderStroke) {
                    it.lobbyGlassSurface(infoShape, spec, pair.container, fillAlpha = spec.elevatedFillAlpha)
                } else it
            },
        shape = infoShape,
        color = if (spec.isGlass || spec.hasBorderStroke) Color.Transparent else pair.container,
        contentColor = pair.content
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Icon(icon, contentDescription = null, tint = pair.content, modifier = Modifier.size(20.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = pair.content)
                Text(body, style = MaterialTheme.typography.bodySmall, color = pair.content.copy(alpha = 0.85f))
                if (!actionLabel.isNullOrBlank() && onAction != null) {
                    TextButton(onClick = onAction) {
                        Text(actionLabel, color = pair.content, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

@Composable
fun QuickToggleTile(
    title: String,
    checked: Boolean,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mode = LocalAnimationMode.current
    val motion = LocalLobbyMotion.current
    val spec = LocalLobbyThemeSpec.current
    val baseTileR = spec.shapes.groupOuterRadiusDp
    val radius by animateDpAsState(
        targetValue = if (checked && spec.motion.cornerMorphOnSelect) (baseTileR + 14f).coerceAtMost(36f).dp else baseTileR.dp,
        animationSpec = motion.fastSpatialDp,
        label = "tileRadius"
    )
    val bg by animateColorAsState(
        targetValue = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        animationSpec = motion.defaultEffectsColor,
        label = "tileBg"
    )
    val fg = if (checked) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
    val iconScale = remember { Animatable(1f) }
    LaunchedEffect(checked) {
        if (mode == AnimationMode.FULL) {
            iconScale.snapTo(0.6f)
            iconScale.animateTo(1f, motion.fastSpatial)
        } else {
            iconScale.snapTo(1f)
        }
    }
    val shape = RoundedCornerShape(radius)
    Surface(
        modifier = modifier
            .height(76.dp)
            .lobbyPressable(shape = shape, onClick = onClick)
            .let {
                if (spec.isGlass || spec.hasBorderStroke) it.lobbyGlassSurface(shape, spec, bg, fillAlpha = if (checked) 0.90f else spec.cardFillAlpha) else it
            },
        shape = shape,
        color = if (spec.isGlass || spec.hasBorderStroke) Color.Transparent else bg
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(22.dp)
            )
            Text(title, style = MaterialTheme.typography.labelLarge, color = fg, maxLines = 2)
        }
    }
}

@Composable
fun SettingsHubTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    badgeText: String? = null,
    tileShape: LobbyExpressiveShape = LobbyExpressiveShape.FLOWER_6,
    compact: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    extraContent: (@Composable ColumnScope.() -> Unit)? = null
) {
    val pair = tonal(
        accent = accent,
        dark = isDarkSurface()
    )
    val mode = LocalAnimationMode.current
    val rotation = if (mode == AnimationMode.FULL) {
        val inf = rememberInfiniteTransition(label = "hubShape")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(24000, easing = LinearEasing), RepeatMode.Restart),
            label = "hubRot"
        ).value
    } else 0f

    val spec = LocalLobbyThemeSpec.current
    val cardCorner = spec.shapes.cardRadiusDp.coerceAtLeast(24f).dp
    val shape = RoundedCornerShape(cardCorner)
    val iconShape: Shape = tileShape.toComposeShape()
    val cornerSize = if (compact) 118.dp else 156.dp
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .lobbyPressable(shape = shape, onClick = onClick)
            .let {
                if (spec.isGlass || spec.hasBorderStroke) {
                    it.lobbyGlassSurface(
                        shape = shape,
                        spec = spec,
                        baseColor = pair.container,
                        fillAlpha = 0.90f,
                        frostedTint = accent,
                        frostedTintStrength = 0.14f
                    )
                } else it
            },
        shape = shape,
        color = if (spec.isGlass || spec.hasBorderStroke) Color.Transparent else pair.container,
        contentColor = pair.content
    ) {
        Box(Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .size(cornerSize)
                    .align(Alignment.BottomEnd)
                    .offset(28.dp, 28.dp)
                    .graphicsLayer { rotationZ = rotation }
                    .background(pair.content.copy(alpha = 0.12f), iconShape)
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (compact) 15.dp else 18.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(pair.content.copy(alpha = 0.16f), iconShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = pair.content,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    if (!badgeText.isNullOrBlank()) {
                        Surface(
                            shape = CircleShape,
                            color = pair.content,
                            contentColor = pair.container
                        ) {
                            Text(
                                badgeText,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
                                color = pair.container,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        title,
                        style = if (compact) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = pair.content,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (subtitle.isNotBlank() && extraContent == null) {
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = pair.content.copy(alpha = 0.84f),
                            maxLines = if (compact) 1 else 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    extraContent?.invoke(this)
                }
            }
        }
    }
}

@Composable
fun SettingsCategoryPage(
    title: String,
    subtitle: String,
    eyebrow: String,
    icon: ImageVector,
    accent: Color,
    onBack: () -> Unit,
    tileShape: LobbyExpressiveShape = LobbyExpressiveShape.FLOWER_6,
    footerTip: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit
) {
    val pair = tonal(
        accent = accent,
        dark = isDarkSurface()
    )
    val spec = LocalLobbyThemeSpec.current
    val mode = LocalAnimationMode.current
    val slowSpin = if (mode == AnimationMode.FULL) {
        val inf = rememberInfiniteTransition(label = "catHero")
        inf.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(40000, easing = LinearEasing), RepeatMode.Restart),
            label = "catRot"
        ).value
    } else 0f
    val heroComposeShape = tileShape.toComposeShape()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(spec.shapes.cardRadiusDp.dp))
                .background(Brush.verticalGradient(listOf(pair.container.copy(alpha = 0.82f), pair.container.copy(alpha = 0.18f))))
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            Canvas(Modifier.matchParentSize()) {
                val cornerCenter = Offset(size.width * 0.90f, size.height * 0.22f)
                rotate(slowSpin, pivot = cornerCenter) {
                    drawPath(
                        path = tileShape.buildPath(cornerCenter, 118.dp.toPx()),
                        color = pair.content.copy(alpha = 0.09f)
                    )
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val backShape = CircleShape
                    val backBg = MaterialTheme.colorScheme.surface.copy(alpha = 0.62f)
                    Surface(
                        modifier = Modifier
                            .lobbyPressable(shape = backShape, onClick = onBack)
                            .let {
                                if (spec.isGlass || spec.hasBorderStroke) {
                                    it.lobbyGlassSurface(backShape, spec, backBg, fillAlpha = 0.68f)
                                } else {
                                    it
                                }
                            },
                        shape = backShape,
                        color = if (spec.isGlass || spec.hasBorderStroke) Color.Transparent else backBg,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = PhosphorIcons.Bold.ArrowLeft,
                                contentDescription = "Back",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(14.dp)
                            )
                            Text("Back", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    if (eyebrow.isNotBlank()) {
                        SectionLabel(eyebrow)
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier.size(58.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer { rotationZ = -slowSpin * 1.5f }
                                .background(pair.content.copy(alpha = 0.18f), heroComposeShape)
                        )
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = pair.content,
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        if (subtitle.isNotBlank()) {
                            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .lobbyReveal(1, key = title),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            content()
            if (!footerTip.isNullOrBlank()) {
                Text(
                    footerTip,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

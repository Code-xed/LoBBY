package app.localbridge.shared.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LobbyInputStyle
import app.localbridge.shared.design.LobbySpinnerStyle
import app.localbridge.shared.design.LocalAnimationMode
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.design.rememberLobbyClock
import app.localbridge.shared.screens.QueuedSendFileUi
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.Image
import com.adamglin.phosphoricons.bold.MusicNote
import com.adamglin.phosphoricons.bold.VideoCamera
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Action button driven entirely by [LocalLobbyThemeSpec] with dense frosted glass glaze,
 * top specular bevel highlight, height, elevation, and border tokens.
 */
@Composable
fun LobbyPrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    loading: Boolean = false,
    enabled: Boolean = true,
    compact: Boolean = false,
    fullWidth: Boolean = !compact
) {
    val spec = LocalLobbyThemeSpec.current
    val btnShape = RoundedCornerShape(spec.shapes.buttonRadiusDp.dp)
    val primary = MaterialTheme.colorScheme.primary
    val topFrost = lerp(primary, Color.White, if (spec.isDark) 0.14f else 0.18f)
    val bottomDepth = lerp(primary, Color.Black, if (spec.isDark) 0.14f else 0.08f)
    val rimTop = Color.White.copy(alpha = if (spec.isDark) 0.36f else 0.55f)
    val rimBottom = Color.White.copy(alpha = 0.08f)
    val targetHeight = if (compact) spec.dimensions.compactButtonHeightDp.dp else spec.dimensions.primaryButtonHeightDp.dp

    Button(
        onClick = onClick,
        enabled = enabled && !loading,
        shape = btnShape,
        elevation = ButtonDefaults.buttonElevation(
            defaultElevation = if (spec.isGlass) 0.dp else spec.shadows.buttonElevationDp.dp,
            pressedElevation = 0.dp
        ),
        colors = if (spec.isGlass) {
            ButtonDefaults.buttonColors(
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                disabledContainerColor = Color.Transparent,
                disabledContentColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.45f)
            )
        } else {
            ButtonDefaults.buttonColors()
        },
        contentPadding = PaddingValues(horizontal = if (compact) 14.dp else 20.dp),
        modifier = modifier
            .let { if (fullWidth) it.fillMaxWidth() else it }
            .height(targetHeight)
            .let {
                if (spec.isGlass) {
                    val alpha = if (enabled && !loading) 0.94f else 0.46f
                    it
                        .background(
                            brush = Brush.verticalGradient(
                                0.0f to topFrost.copy(alpha = alpha),
                                0.52f to primary.copy(alpha = alpha),
                                1.0f to bottomDepth.copy(alpha = alpha)
                            ),
                            shape = btnShape
                        )
                        .border(
                            width = 0.9.dp,
                            brush = Brush.verticalGradient(listOf(rimTop, rimBottom)),
                            shape = btnShape
                        )
                } else it
            }
    ) {
        if (loading) {
            LobbyLoadingBlob(size = 20.dp, color = MaterialTheme.colorScheme.onPrimary)
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(if (compact) 17.dp else 20.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(
            text = text,
            style = if (compact) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1
        )
    }
}

/**
 * Theme-independent secondary frosted glass button whose corner geometry, dense frosted backing,
 * specular border, and height adapt cleanly to Material Frosted, Apple Glass, Fluent UI, or custom themes.
 */
@Composable
fun LobbyOutlinedButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    destructive: Boolean = false,
    contentPadding: PaddingValues = ButtonDefaults.ContentPadding,
    content: @Composable RowScope.() -> Unit
) {
    val spec = LocalLobbyThemeSpec.current
    val shape = RoundedCornerShape(spec.shapes.buttonRadiusDp.dp)
    val fg = if (destructive) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    val borderColor = if (destructive) {
        MaterialTheme.colorScheme.error.copy(alpha = 0.55f)
    } else if (spec.hasBorderStroke) {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.85f)
    } else {
        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f)
    }
    val frostBase = if (destructive) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.surfaceContainerHigh
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        shape = shape,
        border = BorderStroke(1.dp, borderColor),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = if (spec.isGlass) frostBase.copy(alpha = 0.72f) else frostBase.copy(alpha = 0.55f),
            contentColor = fg
        ),
        contentPadding = contentPadding,
        modifier = modifier.defaultMinSize(minHeight = spec.dimensions.compactButtonHeightDp.dp),
        content = content
    )
}

/**
 * Theme-independent text field honoring [LobbyInputStyle] (`OUTLINED`, `FILLED_PILL`,
 * or `FLUENT_UNDERLINE`), corner radius, min height, and border thickness tokens.
 */
@Composable
fun LobbyTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: (@Composable () -> Unit)? = null,
    placeholder: (@Composable () -> Unit)? = null,
    supportingText: (@Composable () -> Unit)? = null,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    singleLine: Boolean = true,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    isError: Boolean = false,
    enabled: Boolean = true,
    visualTransformation: VisualTransformation = VisualTransformation.None
) {
    val spec = LocalLobbyThemeSpec.current
    val shape = RoundedCornerShape(spec.shapes.inputRadiusDp.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val focused by interactionSource.collectIsFocusedAsState()
    val containerColor = when (spec.components.inputStyle) {
        LobbyInputStyle.FILLED_PILL -> MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (spec.isGlass) 0.72f else 1f)
        LobbyInputStyle.FLUENT_UNDERLINE -> MaterialTheme.colorScheme.surfaceContainerLow
        LobbyInputStyle.OUTLINED -> Color.Transparent
    }
    val unfocusedBorder = when (spec.components.inputStyle) {
        LobbyInputStyle.FILLED_PILL -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.outline
    }
    val focusColor = spec.colors.focusRing

    Box(modifier = modifier) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            enabled = enabled,
            label = label,
            placeholder = placeholder,
            supportingText = supportingText,
            leadingIcon = leadingIcon,
            trailingIcon = trailingIcon,
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            isError = isError,
            interactionSource = interactionSource,
            shape = shape,
            visualTransformation = visualTransformation,
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = containerColor,
                unfocusedContainerColor = containerColor,
                focusedBorderColor = if (spec.components.inputStyle == LobbyInputStyle.FLUENT_UNDERLINE) MaterialTheme.colorScheme.outline else focusColor,
                unfocusedBorderColor = unfocusedBorder
            ),
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = spec.dimensions.inputMinHeightDp.dp)
        )
        if (spec.components.inputStyle == LobbyInputStyle.FLUENT_UNDERLINE) {
            val barColor = when {
                isError -> MaterialTheme.colorScheme.error
                focused -> focusColor
                else -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = (spec.shapes.inputRadiusDp * 0.4f).dp)
                    .height(if (focused) spec.borders.inputFocusedStrokeDp.dp else 1.dp)
                    .background(barColor)
            )
        }
    }
}

/**
 * Theme-independent dialog wrapper configuring corner radii, surface translucency,
 * tonal elevation, and backdrop scrim from [LocalLobbyThemeSpec].
 */
@Composable
fun LobbyDialog(
    onDismissRequest: () -> Unit,
    confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    dismissButton: (@Composable () -> Unit)? = null,
    icon: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null,
    text: (@Composable () -> Unit)? = null
) {
    val spec = LocalLobbyThemeSpec.current
    val container = MaterialTheme.colorScheme.surfaceContainerLow.let {
        if (spec.surfaces.translucentSurfaces) it.copy(alpha = spec.surfaces.dialogFillAlpha) else it
    }
    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = confirmButton,
        dismissButton = dismissButton,
        icon = icon,
        title = title,
        text = text,
        shape = RoundedCornerShape(spec.shapes.dialogRadiusDp.dp),
        containerColor = container,
        titleContentColor = MaterialTheme.colorScheme.onSurface,
        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        tonalElevation = spec.shadows.dialogElevationDp.dp,
        modifier = modifier
    )
}

/**
 * Progress spinner rendered in Material morphing blob, Apple Cupertino ticks,
 * or Fluent UI crisp sweep ring according to [LobbySpinnerStyle].
 */
@Composable
fun LobbyLoadingBlob(
    size: Dp = 44.dp,
    color: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier
) {
    val clock by rememberLobbyClock()
    val spec = LocalLobbyThemeSpec.current
    val mode = LocalAnimationMode.current

    when (spec.components.spinnerStyle) {
        LobbySpinnerStyle.CUPERTINO_TICKS -> {
            val activeTick = if (mode == AnimationMode.FULL) ((clock * 12f).toInt() % 12) else 0
            Canvas(modifier.size(size)) {
                val cx = this.size.width / 2f
                val cy = this.size.height / 2f
                val outerR = this.size.minDimension * 0.44f
                val innerR = this.size.minDimension * 0.22f
                val strokeW = (this.size.minDimension * 0.085f).coerceAtLeast(1.5f)
                for (i in 0 until 12) {
                    val angle = (i * 30f - 90f) * (PI.toFloat() / 180f)
                    val dist = (i - activeTick + 12) % 12
                    val alpha = 0.20f + 0.80f * (dist / 11f)
                    drawLine(
                        color = color.copy(alpha = alpha),
                        start = Offset(cx + innerR * cos(angle), cy + innerR * sin(angle)),
                        end = Offset(cx + outerR * cos(angle), cy + outerR * sin(angle)),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
        LobbySpinnerStyle.FLUENT_RING -> {
            val startAngle = if (mode == AnimationMode.FULL) ((clock * 280f) % 360f) else 0f
            Canvas(modifier.size(size)) {
                val strokeW = (this.size.minDimension * 0.11f).coerceAtLeast(2f)
                drawCircle(
                    color = color.copy(alpha = 0.18f),
                    radius = (this.size.minDimension - strokeW) * 0.44f,
                    style = Stroke(width = strokeW)
                )
                drawArc(
                    color = color,
                    startAngle = startAngle,
                    sweepAngle = 95f,
                    useCenter = false,
                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                )
            }
        }
        LobbySpinnerStyle.MORPH_BLOB -> {
            val t = clock * (2f * PI.toFloat() / 1.4f)
            Canvas(modifier.size(size)) {
                val cx = this.size.width / 2f
                val cy = this.size.height / 2f
                val baseR = this.size.minDimension * 0.36f
                val path = Path()
                val steps = 64
                for (i in 0..steps) {
                    val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
                    val radius = baseR * (1f + 0.12f * sin(3f * theta + t) + 0.06f * sin(5f * theta - 1.3f * t))
                    val x = cx + radius * cos(theta)
                    val y = cy + radius * sin(theta)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                drawPath(path = path, color = color)
            }
        }
    }
}

/**
 * Centered empty state with a 96 dp illustration slot and 64 dp vertical padding.
 */
@Composable
fun LobbyEmptyState(
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    illustration: @Composable () -> Unit = { LobbyLoadingBlob(size = 72.dp, color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)) }
) {
    val spec = LocalLobbyThemeSpec.current
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 64.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(96.dp)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(spec.shapes.cardRadiusDp.dp)),
            contentAlignment = Alignment.Center
        ) {
            illustration()
        }
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, textAlign = TextAlign.Center)
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}

/**
 * Overlapping stack of up to 3 file MIME tiles with an optional `+N` overflow badge.
 */
@Composable
fun FilePreviewStack(
    files: List<QueuedSendFileUi>,
    modifier: Modifier = Modifier,
    thumbnailLoader: (suspend (QueuedSendFileUi) -> ImageBitmap?)? = null
) {
    val spec = LocalLobbyThemeSpec.current
    val tileShape = RoundedCornerShape(spec.shapes.mediumDp.dp)
    val visible = files.take(3)
    val overflow = (files.size - visible.size).coerceAtLeast(0)
    val tileSize = 46.dp
    val step = 16.dp
    val stackWidth = tileSize + step * (visible.size - 1).coerceAtLeast(0)
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .width(stackWidth)
                .height(tileSize)
        ) {
            visible.forEachIndexed { index, file ->
                val thumb by produceState<ImageBitmap?>(initialValue = null, key1 = file.id, key2 = file.name) {
                    value = if (thumbnailLoader != null && file.id.isNotBlank()) {
                        thumbnailLoader(file)
                    } else null
                }
                val icon = when {
                    file.mimeType.startsWith("audio/") || file.name.endsWith(".mp3", true) || file.name.endsWith(".flac", true) || file.name.endsWith(".wav", true) -> PhosphorIcons.Bold.MusicNote
                    file.mimeType.startsWith("image/") -> PhosphorIcons.Bold.Image
                    file.mimeType.startsWith("video/") -> PhosphorIcons.Bold.VideoCamera
                    else -> PhosphorIcons.Bold.File
                }
                Surface(
                    shape = tileShape,
                    color = when (index) {
                        0 -> MaterialTheme.colorScheme.primaryContainer
                        1 -> MaterialTheme.colorScheme.secondaryContainer
                        else -> MaterialTheme.colorScheme.tertiaryContainer
                    },
                    modifier = Modifier
                        .offset(x = step * index)
                        .size(tileSize)
                ) {
                    val bmp = thumb
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = file.name,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(tileSize)
                                .clip(tileShape)
                        )
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = icon,
                                contentDescription = file.name,
                                tint = when (index) {
                                    0 -> MaterialTheme.colorScheme.onPrimaryContainer
                                    1 -> MaterialTheme.colorScheme.onSecondaryContainer
                                    else -> MaterialTheme.colorScheme.onTertiaryContainer
                                },
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
        }
        if (overflow > 0) {
            Spacer(Modifier.width(8.dp))
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                Text(
                    "+$overflow",
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

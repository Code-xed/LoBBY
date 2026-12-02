package app.localbridge.shared.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LocalAnimationMode
import app.localbridge.shared.design.LocalLobbyMotion
import app.localbridge.shared.design.rememberLobbyClock
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.bold.Check
import com.adamglin.phosphoricons.bold.X
import com.adamglin.phosphoricons.fill.ShieldCheck
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Connection & transfer state rendered directly on [DeviceAvatarV2]. */
sealed interface AvatarState {
    data object Idle : AvatarState
    data object Selected : AvatarState
    data object Connecting : AvatarState
    data object Waiting : AvatarState
    data class Transferring(val progress: Float) : AvatarState
    data object Done : AvatarState
    data object Error : AvatarState
}

/**
 * Extended expressive device avatar with platform badge, trusted shield,
 * incoming ripple (I5), and animated connection/progress ring (C9 / C15).
 */
@Composable
fun DeviceAvatarV2(
    name: String,
    trusted: Boolean,
    platform: DevicePlatform = DevicePlatform.UNKNOWN,
    size: Dp = 56.dp,
    state: AvatarState = AvatarState.Idle,
    resolving: Boolean = false,
    showIncomingRipple: Boolean = false,
    modifier: Modifier = Modifier
) {
    val mode = LocalAnimationMode.current
    val motion = LocalLobbyMotion.current
    val clock by rememberLobbyClock()

    val clean = name.removePrefix("LoBBY-").ifBlank { "L" }
    val letter = clean.first().uppercaseChar().toString()
    val palette = listOf(
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onSurface,
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    )
    val (bg, fg) = palette[abs(clean.hashCode()) % palette.size]

    val isActiveRing = state is AvatarState.Connecting || state is AvatarState.Waiting || state is AvatarState.Transferring
    val isRound = state is AvatarState.Selected || isActiveRing
    val cornerRadius by animateDpAsState(
        targetValue = if (isRound) size / 2f else (size * 0.27f),
        animationSpec = motion.fastSpatialDp,
        label = "avatarCorner"
    )
    val insetFraction by animateFloatAsState(
        targetValue = if (isActiveRing) 0.86f else 1f,
        animationSpec = motion.fastSpatial,
        label = "avatarInset"
    )
    val ringColor by animateColorAsState(
        targetValue = when (state) {
            AvatarState.Waiting, AvatarState.Done -> MaterialTheme.colorScheme.tertiary
            AvatarState.Error -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.primary
        },
        animationSpec = motion.defaultEffectsColor,
        label = "avatarRingColor"
    )

    val stateLabel = when (state) {
        AvatarState.Idle -> "idle"
        AvatarState.Selected -> "selected"
        AvatarState.Connecting -> "connecting"
        AvatarState.Waiting -> "awaiting approval"
        is AvatarState.Transferring -> "transferring ${(state.progress.coerceIn(0f, 1f) * 100).toInt()}%"
        AvatarState.Done -> "complete"
        AvatarState.Error -> "error"
    }
    val trustLabel = if (trusted) "trusted" else "untrusted"
    val surfaceColor = MaterialTheme.colorScheme.surface

    Box(
        modifier = modifier
            .size(size)
            .semantics {
                contentDescription = "$clean, ${platform.label}, $trustLabel, $stateLabel"
            },
        contentAlignment = Alignment.Center
    ) {
        if (showIncomingRipple && mode == AnimationMode.FULL) {
            val tertiary = MaterialTheme.colorScheme.tertiary
            Canvas(Modifier.fillMaxSize()) {
                val p = (clock / 2.4f) % 1f
                val r = (this.size.minDimension * 0.5f) * (1f + 0.8f * p)
                drawCircle(
                    color = tertiary.copy(alpha = (1f - p) * 0.4f),
                    radius = r,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }

        if (state != AvatarState.Idle) {
            WavyRingProgress(
                state = state,
                color = ringColor,
                clockSeconds = clock,
                animated = mode == AnimationMode.FULL,
                modifier = Modifier.fillMaxSize()
            )
        }

        val tileSize = size * insetFraction
        val identiconHash = remember(clean) { fnv1aHash(clean) }
        Box(
            modifier = Modifier
                .size(tileSize)
                .clip(RoundedCornerShape(cornerRadius))
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(tileSize * 0.22f)
            ) {
                val cell = this.size.minDimension / 5f
                val corner = CornerRadius(cell * 0.25f, cell * 0.25f)
                val gap = cell * 0.14f
                val drawSize = (cell - gap).coerceAtLeast(1f)
                val ox = (this.size.width - cell * 5f) / 2f + gap / 2f
                val oy = (this.size.height - cell * 5f) / 2f + gap / 2f
                for (row in 0 until 5) {
                    for (col in 0 until 3) {
                        val bitIdx = row * 3 + col
                        val active = ((identiconHash ushr bitIdx) and 1u) == 1u
                        if (active) {
                            val top = oy + row * cell
                            drawRoundRect(
                                color = fg,
                                topLeft = Offset(ox + col * cell, top),
                                size = Size(drawSize, drawSize),
                                cornerRadius = corner
                            )
                            val mirrorCol = 4 - col
                            if (mirrorCol != col) {
                                drawRoundRect(
                                    color = fg,
                                    topLeft = Offset(ox + mirrorCol * cell, top),
                                    size = Size(drawSize, drawSize),
                                    cornerRadius = corner
                                )
                            }
                        }
                    }
                }
            }
        }

        if (platform != DevicePlatform.UNKNOWN) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .size(18.dp)
                    .background(surfaceColor, CircleShape)
                    .padding(2.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                PlatformGlyph(
                    platform = platform,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(10.dp)
                )
            }
        }

        when {
            state == AvatarState.Done -> {
                StatusCornerBadge(
                    bg = MaterialTheme.colorScheme.tertiary,
                    cutout = surfaceColor,
                    modifier = Modifier.align(Alignment.BottomEnd)
                ) {
                    Icon(PhosphorIcons.Bold.Check, contentDescription = null, tint = MaterialTheme.colorScheme.onTertiary, modifier = Modifier.size(11.dp))
                }
            }
            state == AvatarState.Error -> {
                StatusCornerBadge(
                    bg = MaterialTheme.colorScheme.error,
                    cutout = surfaceColor,
                    modifier = Modifier.align(Alignment.BottomEnd)
                ) {
                    Icon(PhosphorIcons.Bold.X, contentDescription = null, tint = MaterialTheme.colorScheme.onError, modifier = Modifier.size(11.dp))
                }
            }
            trusted -> {
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .size(18.dp)
                        .background(surfaceColor, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(PhosphorIcons.Fill.ShieldCheck, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(14.dp))
                }
            }
            resolving -> {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(10.dp)
                        .border(2.dp, MaterialTheme.colorScheme.tertiary, CircleShape)
                        .background(surfaceColor, CircleShape)
                )
            }
        }
    }
}

@Composable
private fun StatusCornerBadge(
    bg: Color,
    cutout: Color,
    modifier: Modifier = Modifier,
    icon: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .size(20.dp)
            .background(cutout, CircleShape)
            .padding(2.dp)
            .background(bg, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        icon()
    }
}

/**
 * Draw-phase circular/wavy progress ring around [DeviceAvatarV2].
 */
@Composable
fun WavyRingProgress(
    state: AvatarState,
    color: Color,
    clockSeconds: Float,
    animated: Boolean,
    modifier: Modifier = Modifier
) {
    Canvas(modifier) {
        val strokeWidth = 3.dp.toPx()
        val radius = (this.size.minDimension - strokeWidth) / 2f
        val cx = this.size.width / 2f
        val cy = this.size.height / 2f

        when (state) {
            AvatarState.Selected -> {
                drawCircle(color = color, radius = radius, style = Stroke(width = 2.dp.toPx()))
            }
            AvatarState.Connecting -> {
                val startAngle = if (animated) (clockSeconds / 1.4f * 360f) % 360f else -90f
                drawArc(
                    color = color,
                    startAngle = startAngle,
                    sweepAngle = 90f,
                    useCenter = false,
                    topLeft = Offset(cx - radius, cy - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width = strokeWidth, cap = StrokeCap.Round)
                )
            }
            AvatarState.Waiting -> {
                val alpha = if (animated) {
                    0.5f + 0.5f * (0.5f + 0.5f * sin(clockSeconds * (2f * PI.toFloat() / 1.6f)))
                } else 0.8f
                drawCircle(color = color.copy(alpha = alpha), radius = radius, style = Stroke(width = strokeWidth))
            }
            is AvatarState.Transferring -> {
                val fraction = state.progress.coerceIn(0f, 1f)
                drawCircle(color = color.copy(alpha = 0.2f), radius = radius, style = Stroke(width = strokeWidth))
                if (fraction > 0.005f) {
                    val amplitude = if (animated) 2.2.dp.toPx() else 0f
                    val phase = clockSeconds * 5f
                    val path = Path()
                    val steps = (72 * fraction).toInt().coerceAtLeast(8)
                    val totalAngle = 2f * PI.toFloat() * fraction
                    for (i in 0..steps) {
                        val theta = -PI.toFloat() / 2f + (i.toFloat() / steps) * totalAngle
                        val r = radius + amplitude * sin(8f * theta + phase)
                        val x = cx + r * cos(theta)
                        val y = cy + r * sin(theta)
                        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                    }
                    drawPath(path = path, color = color, style = Stroke(width = strokeWidth, cap = StrokeCap.Round))
                }
            }
            AvatarState.Done, AvatarState.Error -> {
                drawCircle(color = color, radius = radius, style = Stroke(width = strokeWidth))
            }
            AvatarState.Idle -> Unit
        }
    }
}

@Composable
private fun PlatformGlyph(
    platform: DevicePlatform,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier) {
        val stroke = 1.4.dp.toPx()
        when (platform) {
            DevicePlatform.ANDROID, DevicePlatform.IOS -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(size.width * 0.22f, size.height * 0.08f),
                    size = Size(size.width * 0.56f, size.height * 0.84f),
                    cornerRadius = CornerRadius(1.8.dp.toPx()),
                    style = Stroke(width = stroke)
                )
            }
            DevicePlatform.WINDOWS, DevicePlatform.LINUX, DevicePlatform.MACOS -> {
                drawRoundRect(
                    color = tint,
                    topLeft = Offset(size.width * 0.1f, size.height * 0.16f),
                    size = Size(size.width * 0.8f, size.height * 0.52f),
                    cornerRadius = CornerRadius(1.5.dp.toPx()),
                    style = Stroke(width = stroke)
                )
                drawLine(
                    color = tint,
                    start = Offset(size.width * 0.05f, size.height * 0.82f),
                    end = Offset(size.width * 0.95f, size.height * 0.82f),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
            DevicePlatform.UNKNOWN -> {
                drawCircle(color = tint, radius = size.minDimension * 0.25f)
            }
        }
    }
}

private fun fnv1aHash(key: String): UInt {
    var hash = 0x811c9dc5u
    for (ch in key) {
        hash = hash xor ch.code.toUInt()
        hash *= 0x01000193u
    }
    // Ensure at least 5 active half-grid bits so short/unusual names never look empty
    return if ((hash and 0x7FFFu).countOneBits() < 5) hash or 0x52A5u else hash
}

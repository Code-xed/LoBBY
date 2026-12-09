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
import androidx.compose.ui.graphics.Brush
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
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LocalAnimationMode
import app.localbridge.shared.design.LocalLobbyMotion
import app.localbridge.shared.design.rememberLobbyClock
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Alien
import com.adamglin.phosphoricons.bold.AndroidLogo
import com.adamglin.phosphoricons.bold.AppleLogo
import com.adamglin.phosphoricons.bold.Cat
import com.adamglin.phosphoricons.bold.Check
import com.adamglin.phosphoricons.bold.DeviceTablet
import com.adamglin.phosphoricons.bold.Devices
import com.adamglin.phosphoricons.bold.Ghost
import com.adamglin.phosphoricons.bold.Laptop
import com.adamglin.phosphoricons.bold.LinuxLogo
import com.adamglin.phosphoricons.bold.Planet
import com.adamglin.phosphoricons.bold.Robot
import com.adamglin.phosphoricons.bold.ShieldCheck
import com.adamglin.phosphoricons.bold.Sparkle
import com.adamglin.phosphoricons.bold.User
import com.adamglin.phosphoricons.bold.WindowsLogo
import com.adamglin.phosphoricons.bold.X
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
    ringColorOverride: Color? = null,
    avatarId: String = ProfileAvatarPreset.SIGIL.id,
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
        targetValue = when {
            ringColorOverride != null && state !is AvatarState.Done && state !is AvatarState.Error -> ringColorOverride
            state == AvatarState.Waiting || state == AvatarState.Done -> MaterialTheme.colorScheme.tertiary
            state == AvatarState.Error -> MaterialTheme.colorScheme.error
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
        val sigilColors = remember(clean, identiconHash) { deriveSigilPalette(identiconHash) }
        val avatarPreset = remember(avatarId) { ProfileAvatarPreset.fromId(avatarId) }
        Box(
            modifier = Modifier
                .size(tileSize)
                .clip(RoundedCornerShape(cornerRadius))
                .background(
                    Brush.radialGradient(
                        colors = listOf(sigilColors.bgTop, sigilColors.bgBottom)
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = this.size.width
                val h = this.size.height
                val cx = w / 2f
                val cy = h / 2f
                val minD = this.size.minDimension

                // Subtle orbital telemetry ring + 4 cardinal ticks
                drawCircle(
                    color = sigilColors.primary.copy(alpha = 0.22f),
                    radius = minD * 0.41f,
                    center = Offset(cx, cy),
                    style = Stroke(width = (minD * 0.025f).coerceAtLeast(1f))
                )
                val tickR1 = minD * 0.43f
                val tickR2 = minD * 0.48f
                val tickStroke = (minD * 0.025f).coerceAtLeast(1f)
                drawLine(sigilColors.accent.copy(alpha = 0.35f), Offset(cx, cy - tickR1), Offset(cx, cy - tickR2), tickStroke, StrokeCap.Round)
                drawLine(sigilColors.accent.copy(alpha = 0.35f), Offset(cx, cy + tickR1), Offset(cx, cy + tickR2), tickStroke, StrokeCap.Round)
                drawLine(sigilColors.accent.copy(alpha = 0.35f), Offset(cx - tickR1, cy), Offset(cx - tickR2, cy), tickStroke, StrokeCap.Round)
                drawLine(sigilColors.accent.copy(alpha = 0.35f), Offset(cx + tickR1, cy), Offset(cx + tickR2, cy), tickStroke, StrokeCap.Round)

                // Top-left diagonal glass sheen
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.14f), Color.Transparent),
                        center = Offset(w * 0.24f, h * 0.22f),
                        radius = minD * 0.55f
                    ),
                    radius = minD * 0.55f,
                    center = Offset(w * 0.24f, h * 0.22f)
                )

                if (avatarPreset == ProfileAvatarPreset.SIGIL) {
                    // 5x5 Symmetric Space-Bot / Telemetry Sigil
                    val gridSize = minD * 0.58f
                    val cell = gridSize / 5f
                    val corner = CornerRadius(cell * 0.34f, cell * 0.34f)
                    val gap = cell * 0.15f
                    val drawSize = (cell - gap).coerceAtLeast(1f)
                    val ox = (w - gridSize) / 2f + gap / 2f
                    val oy = (h - gridSize) / 2f + gap / 2f

                    for (row in 0 until 5) {
                        for (col in 0 until 3) {
                            val bitIdx = row * 3 + col
                            val isVisor = (row == 1 && col == 1)
                            val isCore = (row == 2 && col == 2)
                            val active = isVisor || isCore || (((identiconHash shr bitIdx) and 1u) == 1u)
                            if (active) {
                                val cellColor = when {
                                    isVisor -> sigilColors.visor
                                    isCore || (((identiconHash shr (bitIdx + 15)) and 1u) == 1u) -> sigilColors.accent
                                    else -> sigilColors.primary
                                }
                                val top = oy + row * cell
                                drawRoundRect(
                                    color = cellColor,
                                    topLeft = Offset(ox + col * cell, top),
                                    size = Size(drawSize, drawSize),
                                    cornerRadius = corner
                                )
                                val mirrorCol = 4 - col
                                if (mirrorCol != col) {
                                    drawRoundRect(
                                        color = cellColor,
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
            if (avatarPreset != ProfileAvatarPreset.SIGIL) {
                val avatarIcon = when (avatarPreset) {
                    ProfileAvatarPreset.USER -> PhosphorIcons.Bold.User
                    ProfileAvatarPreset.ROBOT -> PhosphorIcons.Bold.Robot
                    ProfileAvatarPreset.CAT -> PhosphorIcons.Bold.Cat
                    ProfileAvatarPreset.GHOST -> PhosphorIcons.Bold.Ghost
                    ProfileAvatarPreset.ALIEN -> PhosphorIcons.Bold.Alien
                    ProfileAvatarPreset.PLANET -> PhosphorIcons.Bold.Planet
                    ProfileAvatarPreset.SPARKLE -> PhosphorIcons.Bold.Sparkle
                    ProfileAvatarPreset.SIGIL -> PhosphorIcons.Bold.Sparkle
                }
                Icon(
                    imageVector = avatarIcon,
                    contentDescription = null,
                    tint = sigilColors.visor,
                    modifier = Modifier.size(tileSize * 0.48f)
                )
            }
        }

        if (platform != DevicePlatform.UNKNOWN) {
            val badgeSize = if (size >= 44.dp) 20.dp else 16.dp
            val glyphSize = if (size >= 44.dp) 12.dp else 9.dp
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .size(badgeSize)
                    .background(surfaceColor, CircleShape)
                    .padding(2.dp)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                PlatformGlyph(
                    platform = platform,
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(glyphSize)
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
                    Icon(PhosphorIcons.Bold.ShieldCheck, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary, modifier = Modifier.size(14.dp))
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
    val icon = when (platform) {
        DevicePlatform.ANDROID -> PhosphorIcons.Bold.AndroidLogo
        DevicePlatform.IOS -> PhosphorIcons.Bold.AppleLogo
        DevicePlatform.TABLET -> PhosphorIcons.Bold.DeviceTablet
        DevicePlatform.WINDOWS -> PhosphorIcons.Bold.WindowsLogo
        DevicePlatform.LINUX -> PhosphorIcons.Bold.LinuxLogo
        DevicePlatform.MACOS -> PhosphorIcons.Bold.Laptop
        DevicePlatform.UNKNOWN -> PhosphorIcons.Bold.Devices
    }
    Icon(
        imageVector = icon,
        contentDescription = platform.label,
        tint = tint,
        modifier = modifier
    )
}

fun deviceSigilPrimaryColor(name: String): Color {
    val clean = name.removePrefix("LoBBY-").ifBlank { "L" }
    return deriveSigilPalette(fnv1aHash(clean)).primary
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

private data class SigilPalette(
    val bgTop: Color,
    val bgBottom: Color,
    val primary: Color,
    val accent: Color,
    val visor: Color
)

private fun deriveSigilPalette(hash: UInt): SigilPalette {
    val hue = (hash % 360u).toFloat()
    val accentHue = (hue + 48f + ((hash shr 9) % 45u).toFloat()) % 360f
    return SigilPalette(
        bgTop = hslColor(hue, 0.36f, 0.21f),
        bgBottom = hslColor(hue, 0.42f, 0.12f),
        primary = hslColor(hue, 0.78f, 0.70f),
        accent = hslColor(accentHue, 0.84f, 0.74f),
        visor = Color(0xFFF4FAFF)
    )
}

private fun hslColor(hDeg: Float, s: Float, l: Float): Color {
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((hDeg / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r1, g1, b1) = when {
        hDeg < 60f -> Triple(c, x, 0f)
        hDeg < 120f -> Triple(x, c, 0f)
        hDeg < 180f -> Triple(0f, c, x)
        hDeg < 240f -> Triple(0f, x, c)
        hDeg < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    return Color(
        red = (r1 + m).coerceIn(0f, 1f),
        green = (g1 + m).coerceIn(0f, 1f),
        blue = (b1 + m).coerceIn(0f, 1f),
        alpha = 1f
    )
}

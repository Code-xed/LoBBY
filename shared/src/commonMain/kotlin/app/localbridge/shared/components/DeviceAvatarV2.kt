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
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.ProfileAvatarColorPreset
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
    avatarColorId: String = "auto",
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
        val themePrimary = MaterialTheme.colorScheme.primary
        val themeTertiary = MaterialTheme.colorScheme.tertiary
        val sigilColors = remember(clean, identiconHash, avatarColorId, themePrimary, themeTertiary) {
            deriveSigilPalette(identiconHash, avatarColorId, themePrimary, themeTertiary)
        }
        val avatarPreset = remember(avatarId) { ProfileAvatarPreset.fromId(avatarId) }
        Box(
            modifier = Modifier
                .size(tileSize)
                .clip(RoundedCornerShape(cornerRadius))
                .background(
                    Brush.linearGradient(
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

                // Soft aurora ambient bloom
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(sigilColors.accent.copy(alpha = 0.28f), Color.Transparent),
                        center = Offset(w * 0.78f, h * 0.76f),
                        radius = minD * 0.65f
                    ),
                    radius = minD * 0.65f,
                    center = Offset(w * 0.78f, h * 0.76f)
                )

                // Top-left specular glass sheen
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.22f), Color.Transparent),
                        center = Offset(w * 0.22f, h * 0.20f),
                        radius = minD * 0.56f
                    ),
                    radius = minD * 0.56f,
                    center = Offset(w * 0.22f, h * 0.20f)
                )

                if (avatarPreset == ProfileAvatarPreset.SIGIL) {
                    // Fresh Boring-Avatars / Bauhaus + Cryptographic Radial Crest Sigil
                    val outerRingR = minD * 0.37f
                    val ringStroke = (minD * 0.055f).coerceAtLeast(1.5f)
                    val startRot = ((identiconHash and 0xFFu).toFloat() / 255f) * 360f
                    val arcSpan = 105f + ((identiconHash shr 8) % 55u).toFloat()

                    // Asymmetric orbital arcs
                    drawArc(
                        color = sigilColors.primary.copy(alpha = 0.85f),
                        startAngle = startRot,
                        sweepAngle = arcSpan,
                        useCenter = false,
                        topLeft = Offset(cx - outerRingR, cy - outerRingR),
                        size = Size(outerRingR * 2f, outerRingR * 2f),
                        style = Stroke(width = ringStroke, cap = StrokeCap.Round)
                    )
                    drawArc(
                        color = sigilColors.accent.copy(alpha = 0.85f),
                        startAngle = startRot + 180f,
                        sweepAngle = arcSpan * 0.78f,
                        useCenter = false,
                        topLeft = Offset(cx - outerRingR, cy - outerRingR),
                        size = Size(outerRingR * 2f, outerRingR * 2f),
                        style = Stroke(width = ringStroke, cap = StrokeCap.Round)
                    )

                    // Rotated Bauhaus polygon core (4, 5, or 6 sides)
                    val sides = 4 + ((identiconHash shr 14) % 3u).toInt()
                    val polyRadius = minD * 0.24f
                    val polyPath = Path().apply {
                        val step = (2.0 * PI) / sides
                        for (i in 0 until sides) {
                            val angle = i * step - PI / 2.0
                            val px = cx + (polyRadius * cos(angle)).toFloat()
                            val py = cy + (polyRadius * sin(angle)).toFloat()
                            if (i == 0) moveTo(px, py) else lineTo(px, py)
                        }
                        close()
                    }
                    val coreTilt = (((identiconHash shr 18) % 4u).toFloat() * 15f)
                    rotate(degrees = coreTilt, pivot = Offset(cx, cy)) {
                        drawPath(
                            path = polyPath,
                            color = sigilColors.primary.copy(alpha = 0.24f)
                        )
                        drawPath(
                            path = polyPath,
                            color = sigilColors.visor.copy(alpha = 0.92f),
                            style = Stroke(width = (minD * 0.042f).coerceAtLeast(1.2f), cap = StrokeCap.Round)
                        )
                    }

                    // Beam-inspired friendly visor / expressive node pair or core dot
                    val variant = ((identiconHash shr 22) % 3u).toInt()
                    when (variant) {
                        0 -> {
                            // Twin expressive visor eyes
                            val eyeOffsetX = minD * 0.075f
                            val eyeR = (minD * 0.048f).coerceAtLeast(1.4f)
                            drawCircle(sigilColors.visor, radius = eyeR, center = Offset(cx - eyeOffsetX, cy))
                            drawCircle(sigilColors.visor, radius = eyeR, center = Offset(cx + eyeOffsetX, cy))
                        }
                        1 -> {
                            // Horizontal Beam visor bar
                            val barW = minD * 0.22f
                            val barH = (minD * 0.068f).coerceAtLeast(2f)
                            drawRoundRect(
                                color = sigilColors.visor,
                                topLeft = Offset(cx - barW / 2f, cy - barH / 2f),
                                size = Size(barW, barH),
                                cornerRadius = CornerRadius(barH / 2f, barH / 2f)
                            )
                        }
                        else -> {
                            // Concentric beacon core + satellite node
                            drawCircle(sigilColors.accent, radius = (minD * 0.075f).coerceAtLeast(2f), center = Offset(cx, cy))
                            drawCircle(sigilColors.visor, radius = (minD * 0.036f).coerceAtLeast(1.2f), center = Offset(cx, cy))
                        }
                    }
                } else {
                    // Subtle frosted inner disc behind Phosphor avatar icon
                    drawCircle(
                        color = Color.White.copy(alpha = 0.14f),
                        radius = minD * 0.34f,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = Color.White.copy(alpha = 0.26f),
                        radius = minD * 0.34f,
                        center = Offset(cx, cy),
                        style = Stroke(width = (minD * 0.025f).coerceAtLeast(1f))
                    )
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
                    modifier = Modifier.size(tileSize * 0.44f)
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

fun profileAvatarSwatchColor(
    colorId: String,
    themePrimary: Color
): Color = when (ProfileAvatarColorPreset.fromId(colorId)) {
    ProfileAvatarColorPreset.ACCENT -> themePrimary
    ProfileAvatarColorPreset.OCEAN -> Color(0xFF38BDF8)
    ProfileAvatarColorPreset.AURORA -> Color(0xFF34D399)
    ProfileAvatarColorPreset.SUNSET -> Color(0xFFFB923C)
    ProfileAvatarColorPreset.ROSE -> Color(0xFFFB7185)
    ProfileAvatarColorPreset.VIOLET -> Color(0xFFC084FC)
    ProfileAvatarColorPreset.MINT -> Color(0xFF2DD4BF)
}

private fun deriveSigilPalette(
    hash: UInt,
    avatarColorId: String = "auto",
    themePrimary: Color = Color(0xFF38BDF8),
    themeTertiary: Color = Color(0xFF818CF8)
): SigilPalette {
    val ocean = SigilPalette(Color(0xFF0C4A6E), Color(0xFF1E3A8A), Color(0xFF38BDF8), Color(0xFF60A5FA), Color(0xFFF0F9FF))
    val aurora = SigilPalette(Color(0xFF064E3B), Color(0xFF0F766E), Color(0xFF34D399), Color(0xFF2DD4BF), Color(0xFFF0FDFA))
    val sunset = SigilPalette(Color(0xFF7C2D12), Color(0xFF9A3412), Color(0xFFFB923C), Color(0xFFFBBF24), Color(0xFFFFFBEB))
    val rose = SigilPalette(Color(0xFF881337), Color(0xFF9F1239), Color(0xFFFB7185), Color(0xFFFDA4AF), Color(0xFFFFF1F2))
    val violet = SigilPalette(Color(0xFF4C1D95), Color(0xFF831843), Color(0xFFC084FC), Color(0xFFF472B6), Color(0xFFFDF2F8))
    val mint = SigilPalette(Color(0xFF134E4A), Color(0xFF1E293B), Color(0xFF2DD4BF), Color(0xFFA7F3D0), Color(0xFFF8FAFC))

    if (avatarColorId.equals(ProfileAvatarColorPreset.ACCENT.id, ignoreCase = true)) {
        val deepBase = Color(0xFF0B1020)
        return SigilPalette(
            bgTop = lerp(deepBase, themePrimary, 0.34f),
            bgBottom = lerp(deepBase, themeTertiary, 0.42f),
            primary = lerp(themePrimary, Color.White, 0.28f),
            accent = lerp(themeTertiary, Color.White, 0.32f),
            visor = Color(0xFFF8FAFC)
        )
    }

    return when (avatarColorId.lowercase()) {
        ProfileAvatarColorPreset.OCEAN.id -> ocean
        ProfileAvatarColorPreset.AURORA.id -> aurora
        ProfileAvatarColorPreset.SUNSET.id -> sunset
        ProfileAvatarColorPreset.ROSE.id -> rose
        ProfileAvatarColorPreset.VIOLET.id -> violet
        ProfileAvatarColorPreset.MINT.id -> mint
        else -> {
            val curated = listOf(ocean, aurora, sunset, rose, violet, mint)
            curated[(hash % curated.size.toUInt()).toInt()]
        }
    }
}

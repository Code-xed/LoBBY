package app.localbridge.shared

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.contentColorFor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LobbyDockStyle
import app.localbridge.shared.design.LobbyFontChoice
import app.localbridge.shared.design.LobbyMotion
import app.localbridge.shared.design.LobbyProgressStyle
import app.localbridge.shared.design.LobbyThemeBackdrop
import app.localbridge.shared.design.LobbyThemeDefinition
import app.localbridge.shared.design.LobbyThemePack
import app.localbridge.shared.design.LobbyThemeRegistry
import app.localbridge.shared.design.LocalAnimationMode
import app.localbridge.shared.design.LocalAppActive
import app.localbridge.shared.design.LocalLobbyMotion
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.LocalMotionOptions
import app.localbridge.shared.design.MotionOptions
import app.localbridge.shared.design.ObsidianDarkColors
import app.localbridge.shared.design.ObsidianLightColors
import app.localbridge.shared.design.PlatformSystemBarsSync
import app.localbridge.shared.home.CircuitFlashSettings
import app.localbridge.shared.design.ThemeMode
import app.localbridge.shared.design.ThemeRevealHost
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.design.rememberPlatformDynamicScheme
import app.localbridge.shared.feedback.FeedbackPort
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.feedback.NoOpFeedbackPort
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.resources.Res
import app.localbridge.shared.resources.jetbrains_mono_medium
import app.localbridge.shared.resources.jetbrains_mono_regular
import app.localbridge.shared.resources.manrope_wght
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.Regular
import com.adamglin.phosphoricons.bold.Broadcast
import com.adamglin.phosphoricons.bold.CaretDown
import com.adamglin.phosphoricons.bold.PaperPlaneTilt
import com.adamglin.phosphoricons.fill.Gear
import com.adamglin.phosphoricons.fill.House
import com.adamglin.phosphoricons.fill.ShieldCheck
import com.adamglin.phosphoricons.regular.Gear
import com.adamglin.phosphoricons.regular.House
import com.adamglin.phosphoricons.regular.PaperPlaneTilt
import org.jetbrains.compose.resources.Font
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@Composable
fun ManropeFamily(): FontFamily = FontFamily(
    Font(resource = Res.font.manrope_wght, weight = FontWeight.Normal),
    Font(resource = Res.font.manrope_wght, weight = FontWeight.Medium),
    Font(resource = Res.font.manrope_wght, weight = FontWeight.SemiBold),
    Font(resource = Res.font.manrope_wght, weight = FontWeight.Bold)
)

@Composable
fun JetBrainsMonoFamily(): FontFamily = FontFamily(
    Font(resource = Res.font.jetbrains_mono_regular, weight = FontWeight.Normal),
    Font(resource = Res.font.jetbrains_mono_medium, weight = FontWeight.Medium)
)

@Composable
fun LobbyExpressiveTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    themePack: LobbyThemePack = LobbyThemePack.OBSIDIAN,
    themeDefinition: LobbyThemeDefinition? = null,
    dynamicColor: Boolean = false,
    animationMode: AnimationMode = AnimationMode.FULL,
    motionOptions: MotionOptions = MotionOptions(),
    appActive: Boolean = true,
    themeTriggerOffset: Offset? = null,
    feedbackPort: FeedbackPort = NoOpFeedbackPort,
    radarStyle: RadarStyle = RadarStyle.POND_RADAR,
    circuitFlashSettings: CircuitFlashSettings = CircuitFlashSettings(),
    matchRadarAccent: Boolean = true,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val dark = when (themeMode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val resolvedDef = themeDefinition ?: LobbyThemeRegistry.resolveDefinition(themePack.id)
    val dynamicScheme = if (dynamicColor) rememberPlatformDynamicScheme(dark) else null
    val baseScheme = LobbyThemeRegistry.resolveColorScheme(resolvedDef, dark, dynamicScheme)
    val colorScheme = remember(baseScheme, matchRadarAccent, radarStyle, circuitFlashSettings) {
        if (matchRadarAccent) {
            LobbyThemeRegistry.deriveRadarAccentColorScheme(baseScheme, radarStyle, circuitFlashSettings)
        } else {
            baseScheme
        }
    }
    val effectiveDark = colorScheme.background.luminance() < 0.42f
    val baseColors = if (dark) resolvedDef.darkColors else resolvedDef.lightColors
    val activeColors = remember(baseColors, colorScheme, matchRadarAccent, dynamicColor) {
        val adaptAccents = matchRadarAccent || dynamicColor
        baseColors.copy(
            primary = colorScheme.primary,
            onPrimary = colorScheme.onPrimary,
            primaryContainer = colorScheme.primaryContainer,
            onPrimaryContainer = colorScheme.onPrimaryContainer,
            secondary = colorScheme.secondary,
            onSecondary = colorScheme.onSecondary,
            secondaryContainer = colorScheme.secondaryContainer,
            onSecondaryContainer = colorScheme.onSecondaryContainer,
            tertiary = colorScheme.tertiary,
            onTertiary = colorScheme.onTertiary,
            tertiaryContainer = colorScheme.tertiaryContainer,
            onTertiaryContainer = colorScheme.onTertiaryContainer,
            outlineVariant = colorScheme.outlineVariant,
            focusRing = if (adaptAccents) colorScheme.primary else baseColors.focusRing,
            link = if (adaptAccents) colorScheme.primary else baseColors.link
        )
    }
    val themeSpec = remember(resolvedDef, effectiveDark, activeColors) {
        LobbyThemeRegistry.resolveSpec(resolvedDef, effectiveDark, activeColors)
    }
    val motion = remember(resolvedDef, animationMode) { LobbyMotion.forDefinition(resolvedDef, animationMode) }

    PlatformSystemBarsSync(effectiveDark)

    val manrope = ManropeFamily()
    val mono = JetBrainsMonoFamily()
    val bodyFamily = when (resolvedDef.typography.fontChoice) {
        LobbyFontChoice.MANROPE -> manrope
        LobbyFontChoice.MONO -> mono
        LobbyFontChoice.SYSTEM_SANS, LobbyFontChoice.ROUNDED -> FontFamily.SansSerif
    }
    val typography = remember(bodyFamily, resolvedDef.typography) {
        resolvedDef.typography.toTypography(bodyFamily)
    }
    val themeShapes = remember(resolvedDef.shapes) {
        resolvedDef.shapes.toMaterialShapes()
    }

    CompositionLocalProvider(
        LocalAnimationMode provides animationMode,
        LocalLobbyMotion provides motion,
        LocalLobbyThemeSpec provides themeSpec,
        LocalMotionOptions provides motionOptions,
        LocalAppActive provides appActive,
        LocalFeedback provides feedbackPort
    ) {
        ThemeRevealHost(
            themeKey = Triple(dark, dynamicColor, resolvedDef.id),
            triggerOffset = themeTriggerOffset,
            animationMode = if (motionOptions.fxThemeReveal) animationMode else AnimationMode.OFF
        ) {
            MaterialTheme(
                colorScheme = colorScheme,
                shapes = themeShapes,
                typography = typography
            ) {
                LobbyThemeBackdrop {
                    content()
                }
            }
        }
    }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontFamily = ManropeFamily(),
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 1.2.sp,
        modifier = modifier
    )
}

@Composable
fun ExpressiveBeacon(active: Boolean, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val transition = rememberInfiniteTransition(label = "beacon")
    val pulse by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pulse"
    )
    val iconScale by animateFloatAsState(
        targetValue = if (active) 1.08f else 0.92f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "beaconScale"
    )
    Box(modifier.size(20.dp), contentAlignment = Alignment.Center) {
        if (active) {
            Canvas(Modifier.size(20.dp)) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val ringRadius = (size.minDimension * 0.25f) + (size.minDimension * 0.25f) * pulse
                drawCircle(
                    color = primary.copy(alpha = (1f - pulse) * 0.45f),
                    radius = ringRadius,
                    center = center
                )
            }
        }
        Icon(
            imageVector = PhosphorIcons.Bold.Broadcast,
            contentDescription = null,
            tint = if (active) primary else muted.copy(alpha = 0.7f),
            modifier = Modifier
                .size(14.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                }
        )
    }
}

@Composable
fun StatusPill(active: Boolean, activeText: String, idleText: String) {
    val spec = LocalLobbyThemeSpec.current
    val bg by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "pillBg"
    )
    val fg by animateColorAsState(
        targetValue = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "pillFg"
    )
    Surface(
        modifier = Modifier.let { if (spec.isGlass) it.lobbyGlassSurface(CircleShape, spec, bg) else it },
        shape = CircleShape,
        color = if (spec.isGlass) Color.Transparent else bg,
        contentColor = fg
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ExpressiveBeacon(active = active)
            Text(
                text = if (active) activeText else idleText,
                color = fg,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.6.sp
            )
        }
    }
}

@Composable
fun BouncyCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    enabled: Boolean = true,
    selected: Boolean = false,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerLow,
    cornerRadius: Dp? = null,
    shape: Shape? = null,
    border: BorderStroke? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val mode = LocalAnimationMode.current
    val motion = LocalLobbyMotion.current
    val spec = LocalLobbyThemeSpec.current
    val feedback = LocalFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val effectiveBaseRadius = cornerRadius ?: spec.shapes.cardRadiusDp.dp
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null && enabled && mode == AnimationMode.FULL) spec.motion.pressScale else 1f,
        animationSpec = motion.fastSpatial,
        label = "cardScale"
    )
    val morphedRadius by animateDpAsState(
        targetValue = when {
            !spec.motion.cornerMorphOnSelect -> effectiveBaseRadius
            mode == AnimationMode.OFF -> if (selected) (effectiveBaseRadius + 4.dp) else effectiveBaseRadius
            pressed && onClick != null && enabled && mode == AnimationMode.FULL -> (effectiveBaseRadius - 7.dp).coerceAtLeast(8.dp)
            selected -> (effectiveBaseRadius + 4.dp)
            else -> effectiveBaseRadius
        },
        animationSpec = motion.fastSpatialDp,
        label = "cardCornerMorph"
    )
    val animatedColor by animateColorAsState(
        targetValue = containerColor,
        animationSpec = motion.defaultEffectsColor,
        label = "cardBg"
    )
    val clickableModifier = if (onClick != null) {
        Modifier.clickable(
            interactionSource = interactionSource,
            indication = null,
            enabled = enabled,
            onClick = {
                feedback.selection()
                onClick()
            }
        )
    } else Modifier

    val cardShape = shape ?: RoundedCornerShape(morphedRadius)
    val useStyledSurface = spec.isGlass || spec.hasBorderStroke
    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .then(clickableModifier)
            .let { if (useStyledSurface) it.lobbyGlassSurface(cardShape, spec, animatedColor) else it },
        color = if (useStyledSurface) Color.Transparent else animatedColor,
        contentColor = MaterialTheme.colorScheme.contentColorFor(animatedColor).takeOrElse { MaterialTheme.colorScheme.onSurface },
        shape = cardShape,
        border = if (useStyledSurface) null else border,
        tonalElevation = if (useStyledSurface) 0.dp else if (selected) 3.dp else spec.shadows.cardElevationDp.dp
    ) {
        Column(content = content)
    }
}

@Composable
fun ExpressiveProgressBar(
    progress: Float,
    style: ProgressBarStyle = ProgressBarStyle.WORMY_LINE,
    modifier: Modifier = Modifier,
    colorOverride: Color? = null
) {
    val spec = LocalLobbyThemeSpec.current
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "progressFill"
    )
    if (spec.components.progressStyle == LobbyProgressStyle.FLUENT) {
        val primary = colorOverride ?: MaterialTheme.colorScheme.primary
        val track = MaterialTheme.colorScheme.surfaceVariant
        val hDp = spec.dimensions.progressHeightDp.coerceIn(3f, 8f)
        val cornerPx = spec.shapes.progressRadiusDp.coerceAtMost(4f)
        Canvas(modifier.fillMaxWidth().height(hDp.dp)) {
            val cr = CornerRadius(cornerPx.dp.toPx(), cornerPx.dp.toPx())
            drawRoundRect(color = track, size = size, cornerRadius = cr)
            val fillW = (size.width * animatedProgress).coerceIn(0f, size.width)
            if (fillW > 1f) {
                drawRoundRect(color = primary, size = Size(fillW, size.height), cornerRadius = cr)
            }
        }
        return
    }
    if (spec.components.progressStyle == LobbyProgressStyle.CUPERTINO && style == ProgressBarStyle.SMOOTH_PILL) {
        val primary = colorOverride ?: MaterialTheme.colorScheme.primary
        val track = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (spec.isDark) 0.45f else 0.70f)
        Canvas(modifier.fillMaxWidth().height(8.dp)) {
            val midY = size.height / 2f
            val stroke = 6.dp.toPx()
            drawLine(track, Offset(0f, midY), Offset(size.width, midY), stroke, StrokeCap.Round)
            val fillX = size.width * animatedProgress
            if (fillX > 2f) {
                drawLine(
                    color = primary,
                    start = Offset(0f, midY),
                    end = Offset(fillX, midY),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }
        }
        return
    }
    when (style) {
        ProgressBarStyle.WORMY_LINE -> WavyProgressBar(progress = animatedProgress, modifier = modifier, colorOverride = colorOverride)
        ProgressBarStyle.SMOOTH_PILL -> {
            val primary = colorOverride ?: MaterialTheme.colorScheme.primary
            val track = MaterialTheme.colorScheme.surfaceVariant
            Canvas(modifier.fillMaxWidth().height(10.dp)) {
                val midY = size.height / 2f
                val stroke = 7.dp.toPx()
                drawLine(track, Offset(0f, midY), Offset(size.width, midY), stroke, StrokeCap.Round)
                val fillX = size.width * animatedProgress
                if (fillX > 2f) {
                    drawLine(primary, Offset(0f, midY), Offset(fillX, midY), stroke, StrokeCap.Round)
                }
            }
        }
        ProgressBarStyle.SEGMENTED -> {
            val primary = colorOverride ?: MaterialTheme.colorScheme.primary
            val track = MaterialTheme.colorScheme.surfaceVariant
            Canvas(modifier.fillMaxWidth().height(10.dp)) {
                val segments = 16
                val gap = 4.dp.toPx()
                val segWidth = (size.width - gap * (segments - 1)) / segments
                val filledCount = (animatedProgress * segments).toInt()
                val corner = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                for (i in 0 until segments) {
                    val left = i * (segWidth + gap)
                    val color = if (i < filledCount || (animatedProgress >= 0.995f)) primary else track
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(left, 1.dp.toPx()),
                        size = Size(segWidth, size.height - 2.dp.toPx()),
                        cornerRadius = corner
                    )
                }
            }
        }
        ProgressBarStyle.PULSE_TRACK -> {
            val primary = colorOverride ?: MaterialTheme.colorScheme.primary
            val track = MaterialTheme.colorScheme.surfaceVariant
            val transition = rememberInfiniteTransition(label = "pulseTrack")
            val pulse by transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Restart),
                label = "pulseRadius"
            )
            Canvas(modifier.fillMaxWidth().height(14.dp)) {
                val midY = size.height / 2f
                val stroke = 5.dp.toPx()
                drawLine(track, Offset(0f, midY), Offset(size.width, midY), stroke, StrokeCap.Round)
                val fillX = (size.width * animatedProgress).coerceIn(0f, size.width)
                if (fillX > 2f) {
                    drawLine(primary, Offset(0f, midY), Offset(fillX, midY), stroke, StrokeCap.Round)
                }
                if (animatedProgress in 0.01f..0.99f) {
                    drawCircle(
                        color = primary.copy(alpha = (1f - pulse) * 0.45f),
                        radius = 4.dp.toPx() + 5.dp.toPx() * pulse,
                        center = Offset(fillX, midY)
                    )
                    drawCircle(color = primary, radius = 4.dp.toPx(), center = Offset(fillX, midY))
                }
            }
        }
    }
}

@Composable
fun WavyProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    colorOverride: Color? = null
) {
    val clamped = progress.coerceIn(0f, 1f)
    val primary = colorOverride ?: MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val transition = rememberInfiniteTransition(label = "wave")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )

    Canvas(modifier.fillMaxWidth().height(12.dp)) {
        val midY = size.height / 2f
        val strokeWidth = 4.dp.toPx()
        val fillX = size.width * clamped

        if (fillX < size.width) {
            drawLine(
                color = track,
                start = Offset(fillX, midY),
                end = Offset(size.width, midY),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round
            )
        }

        if (fillX > 2f) {
            val amplitude = if (clamped >= 0.995f) 0f else 2.5.dp.toPx()
            val wavelength = 22.dp.toPx()
            val path = Path()
            val step = 3.dp.toPx()
            var x = 0f
            path.moveTo(0f, midY + amplitude * sin(phase))
            while (x < fillX) {
                x = (x + step).coerceAtMost(fillX)
                val y = midY + amplitude * sin((x / wavelength) * (2f * PI.toFloat()) + phase)
                path.lineTo(x, y)
            }
            drawPath(
                path = path,
                color = primary,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )
        }
    }
}

@Composable
fun DeviceAvatar(name: String, trusted: Boolean, modifier: Modifier = Modifier) {
    val clean = name.removePrefix("LoBBY-").ifBlank { "L" }
    val palette = listOf(
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer,
        MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer,
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onSurface
    )
    val (bg, fg) = palette[abs(clean.hashCode()) % palette.size]
    Box(modifier.size(42.dp)) {
        Box(
            Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = clean.first().uppercase(),
                color = fg,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp
            )
        }
        if (trusted) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = PhosphorIcons.Fill.ShieldCheck,
                    contentDescription = "Trusted",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

@Composable
fun ReactiveIconPill(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.primary,
    contentColor: Color = MaterialTheme.colorScheme.onPrimary,
    enabled: Boolean = true
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.94f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "pillScale"
    )
    val iconRotation by animateFloatAsState(
        targetValue = if (pressed && enabled) -10f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "pillIconRot"
    )
    Surface(
        shape = CircleShape,
        color = if (enabled) containerColor else containerColor.copy(alpha = 0.5f),
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(CircleShape)
            .clickable(interactionSource = interactionSource, indication = null, enabled = enabled, onClick = onClick)
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { rotationZ = iconRotation }
            )
            Spacer(Modifier.width(8.dp))
            Text(label, color = contentColor, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1)
        }
    }
}

@Composable
fun SettingsAccordion(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    badge: (@Composable () -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val rotation by animateFloatAsState(
        targetValue = if (expanded) 180f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "accordionCaret"
    )
    BouncyCard(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 18.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(title, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                    Text(subtitle, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, maxLines = 2)
                }
                if (badge != null) badge()
                Icon(
                    imageVector = PhosphorIcons.Bold.CaretDown,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(16.dp)
                        .graphicsLayer { rotationZ = rotation }
                )
            }
            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut()
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 18.dp, end = 18.dp, bottom = 18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    content = content
                )
            }
        }
    }
}

@Composable
fun ExpressiveNavBar(
    currentPage: String,
    inboxBadgeCount: Int,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    data class NavTab(
        val id: String,
        val label: String?,
        val contentDescription: String,
        val regularIcon: ImageVector,
        val activeIcon: ImageVector
    )

    val feedback = LocalFeedback.current
    val items = listOf(
        NavTab("home", "Home", "Home", PhosphorIcons.Regular.House, PhosphorIcons.Fill.House),
        NavTab("send", null, "Transfer and Files", PhosphorIcons.Regular.PaperPlaneTilt, PhosphorIcons.Bold.PaperPlaneTilt),
        NavTab("settings", "Settings", "Settings", PhosphorIcons.Regular.Gear, PhosphorIcons.Fill.Gear)
    )
    val spec = LocalLobbyThemeSpec.current
    val navShape = RoundedCornerShape(spec.shapes.dockRadiusDp.dp)
    val dockStyle = spec.components.dockStyle
    val isTranslucentDock = spec.isGlass || spec.hasBorderStroke
    val hPad = spec.dimensions.dockHorizontalPaddingDp.dp
    val vPad = spec.dimensions.dockBottomPaddingDp.dp
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = hPad, vertical = vPad)
            .let {
                if (isTranslucentDock) {
                    it.lobbyGlassSurface(
                        shape = navShape,
                        spec = spec,
                        baseColor = MaterialTheme.colorScheme.surfaceContainer,
                        fillAlpha = spec.dockFillAlpha
                    )
                } else it
            },
        shape = navShape,
        color = if (isTranslucentDock) Color.Transparent else MaterialTheme.colorScheme.surfaceContainer.copy(alpha = spec.dockFillAlpha),
        contentColor = MaterialTheme.colorScheme.onSurface,
        tonalElevation = if (isTranslucentDock) 0.dp else spec.shadows.dockElevationDp.dp,
        shadowElevation = if (spec.isGlass && spec.shadows.dockElevationDp <= 0f) 0.dp else spec.shadows.dockElevationDp.dp,
        border = if (isTranslucentDock) null else BorderStroke(spec.borders.dockStrokeDp.dp, MaterialTheme.colorScheme.primary.copy(alpha = spec.borders.dockBorderAlpha))
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items.forEach { tab ->
                val isCenterTab = tab.label == null
                val selected = when (tab.id) {
                    "home" -> currentPage == "home" || currentPage == "inbox"
                    "send" -> currentPage == "send"
                    "settings" -> currentPage == "settings" || currentPage == "about" || currentPage == "help"
                    else -> currentPage == tab.id
                }
                val interactionSource = remember { MutableInteractionSource() }
                val pressed by interactionSource.collectIsPressedAsState()
                val pillColor by animateColorAsState(
                    targetValue = when {
                        dockStyle == LobbyDockStyle.IOS_FROSTED_BAR && (isCenterTab || selected) ->
                            MaterialTheme.colorScheme.primary.copy(alpha = if (selected) 0.22f else 0.12f)
                        dockStyle == LobbyDockStyle.IOS_FROSTED_BAR -> Color.Transparent
                        dockStyle == LobbyDockStyle.FLUENT_DOCK && (isCenterTab || selected) ->
                            if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh
                        dockStyle == LobbyDockStyle.FLUENT_DOCK -> Color.Transparent
                        isCenterTab && selected -> MaterialTheme.colorScheme.primary
                        isCenterTab -> MaterialTheme.colorScheme.primaryContainer
                        selected -> MaterialTheme.colorScheme.primary
                        else -> Color.Transparent
                    },
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                    label = "navPill"
                )
                val contentColor by animateColorAsState(
                    targetValue = when {
                        dockStyle == LobbyDockStyle.IOS_FROSTED_BAR && (isCenterTab || selected) -> MaterialTheme.colorScheme.primary
                        dockStyle == LobbyDockStyle.IOS_FROSTED_BAR -> MaterialTheme.colorScheme.onSurfaceVariant
                        dockStyle == LobbyDockStyle.FLUENT_DOCK && selected -> MaterialTheme.colorScheme.primary
                        dockStyle == LobbyDockStyle.FLUENT_DOCK && isCenterTab -> MaterialTheme.colorScheme.onSurface
                        dockStyle == LobbyDockStyle.FLUENT_DOCK -> MaterialTheme.colorScheme.onSurfaceVariant
                        isCenterTab && selected -> MaterialTheme.colorScheme.onPrimary
                        isCenterTab -> MaterialTheme.colorScheme.onPrimaryContainer
                        selected -> MaterialTheme.colorScheme.onPrimary
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "navContent"
                )
                val itemScale by animateFloatAsState(
                    targetValue = when {
                        pressed -> spec.motion.pressScale
                        dockStyle == LobbyDockStyle.EXPRESSIVE_PILL && isCenterTab -> 1.06f
                        selected -> 1.02f
                        else -> 1f
                    },
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                    label = "navScale"
                )
                val iconScale by animateFloatAsState(
                    targetValue = if (selected || isCenterTab) 1.12f else 1f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioHighBouncy, stiffness = Spring.StiffnessMediumLow),
                    label = "navIconScale"
                )
                val tabShape = RoundedCornerShape((if (isCenterTab) spec.shapes.dockCenterRadiusDp else spec.shapes.dockItemRadiusDp).dp)
                val centerLiftDp = if (isCenterTab && dockStyle == LobbyDockStyle.EXPRESSIVE_PILL) spec.dimensions.dockCenterLiftDp else 0f
                Surface(
                    shape = tabShape,
                    color = pillColor,
                    contentColor = contentColor,
                    shadowElevation = if (dockStyle == LobbyDockStyle.EXPRESSIVE_PILL && isCenterTab) 8.dp else 0.dp,
                    border = when {
                        dockStyle == LobbyDockStyle.IOS_FROSTED_BAR && (selected || isCenterTab) -> BorderStroke(0.75.dp, MaterialTheme.colorScheme.primary.copy(alpha = if (selected) 0.42f else 0.28f))
                        dockStyle == LobbyDockStyle.FLUENT_DOCK && (selected || isCenterTab) -> BorderStroke(1.dp, if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline)
                        dockStyle == LobbyDockStyle.EXPRESSIVE_PILL && isCenterTab -> BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
                        else -> null
                    },
                    modifier = Modifier
                        .weight(if (isCenterTab) 1.15f else 1f)
                        .graphicsLayer {
                            scaleX = itemScale
                            scaleY = itemScale
                            if (centerLiftDp > 0f) translationY = -centerLiftDp.dp.toPx()
                        }
                        .clip(tabShape)
                        .clickable(interactionSource = interactionSource, indication = null) {
                            feedback.selection()
                            onSelect(tab.id)
                        }
                ) {
                    Column(
                        Modifier.padding(
                            horizontal = 12.dp,
                            vertical = if (isCenterTab) 15.dp else 9.dp
                        ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = if (selected || isCenterTab) tab.activeIcon else tab.regularIcon,
                            contentDescription = tab.contentDescription,
                            tint = contentColor,
                            modifier = Modifier
                                .size(if (isCenterTab) 28.dp else 21.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                }
                        )
                        if (tab.label != null) {
                            Text(
                                text = tab.label,
                                color = contentColor,
                                fontSize = 10.sp,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }
            }
        }
    }
}

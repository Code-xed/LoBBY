package app.localbridge.shared.design

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import app.localbridge.shared.RadarStyle
import app.localbridge.shared.design.presets.LobbyBuiltInThemes
import app.localbridge.shared.home.CircuitFlashSettings

/** Legacy two-value pack enum kept for backwards compatibility; delegates to [LobbyBuiltInThemes]. */
enum class LobbyThemePack(val id: String, val title: String, val subtitle: String) {
    OBSIDIAN(
        id = LobbyBuiltInThemes.ID_MATERIAL_3,
        title = LobbyBuiltInThemes.Material3.name,
        subtitle = LobbyBuiltInThemes.Material3.subtitle
    ),
    IOS_GLASS(
        id = LobbyBuiltInThemes.ID_APPLE_GLASS,
        title = LobbyBuiltInThemes.AppleGlass.name,
        subtitle = LobbyBuiltInThemes.AppleGlass.subtitle
    )
}

/**
 * Resolved runtime design spec exposed via [LocalLobbyThemeSpec] to every UI primitive.
 * All component shapes, borders, surfaces, shadows, typography, dimensions, motion, and
 * variant renderers read directly from these tokens rather than switching on theme names.
 */
@Immutable
data class LobbyThemeSpec(
    val themeId: String,
    val family: LobbyDesignFamily,
    val isDark: Boolean,
    val shapes: LobbyShapeTokens,
    val borders: LobbyBorderTokens,
    val surfaces: LobbySurfaceTokens,
    val shadows: LobbyShadowTokens,
    val dimensions: LobbyDimensionTokens,
    val typography: LobbyTypographyTokens,
    val motion: LobbyMotionTokens,
    val components: LobbyComponentTokens,
    val specularBorderTop: Color,
    val specularBorderBottom: Color,
    val specularWashTop: Color,
    val specularWashBottom: Color,
    val colors: LobbyColorTokens = LobbyColorTokens.fromColorScheme(ObsidianDarkColors)
) {
    val isGlass: Boolean get() = surfaces.translucentSurfaces
    val cardFillAlpha: Float get() = surfaces.cardFillAlpha
    val elevatedFillAlpha: Float get() = surfaces.elevatedFillAlpha
    val dockFillAlpha: Float get() = surfaces.dockFillAlpha
    val sheetFillAlpha: Float get() = surfaces.sheetFillAlpha
    val glassStrokeWidthDp: Float get() = borders.cardStrokeDp
    val cardRadiusDp: Float get() = shapes.cardRadiusDp
    val switchStyle: LobbySwitchStyle get() = components.switchStyle
    val spinnerStyle: LobbySpinnerStyle get() = components.spinnerStyle
    val progressStyle: LobbyProgressStyle get() = components.progressStyle
    val dockStyle: LobbyDockStyle get() = components.dockStyle
    val useCupertinoSpinner: Boolean get() = components.spinnerStyle == LobbySpinnerStyle.CUPERTINO_TICKS
    val useCupertinoProgress: Boolean get() = components.progressStyle == LobbyProgressStyle.CUPERTINO
    val hasBorderStroke: Boolean get() = borders.cardStrokeDp > 0f
}

val LocalLobbyThemeSpec = compositionLocalOf {
    LobbyThemeRegistry.resolveSpec(LobbyBuiltInThemes.Material3, isDark = true)
}

object LobbyThemeRegistry {
    val builtInThemes: List<LobbyThemeDefinition> = LobbyBuiltInThemes.all

    fun allThemes(customThemes: List<LobbyThemeDefinition> = emptyList()): List<LobbyThemeDefinition> =
        builtInThemes + customThemes

    fun resolveDefinition(
        themeId: String?,
        customThemes: List<LobbyThemeDefinition> = emptyList()
    ): LobbyThemeDefinition {
        val canonicalId = LobbyBuiltInThemes.migrateLegacyId(themeId)
        return allThemes(customThemes).firstOrNull { it.id == canonicalId } ?: LobbyBuiltInThemes.Material3
    }

    fun resolveColorScheme(
        definition: LobbyThemeDefinition,
        isDark: Boolean,
        dynamicScheme: ColorScheme?
    ): ColorScheme {
        if (dynamicScheme != null) return dynamicScheme
        val tokens = if (isDark) definition.darkColors else definition.lightColors
        val effectiveDark = isDark || tokens.background.luminance() < 0.42f
        return tokens.toColorScheme(effectiveDark)
    }

    fun resolveColorScheme(
        pack: LobbyThemePack,
        isDark: Boolean,
        dynamicScheme: ColorScheme?
    ): ColorScheme = resolveColorScheme(resolveDefinition(pack.id), isDark, dynamicScheme)

    /**
     * Derives an app-wide [ColorScheme] accented by the active radar's configured colors
     * (when [RadarStyle.CIRCUIT_FLASH] is active), applying consistently across Home,
     * Transfers, Settings, and the floating navigation pill.
     */
    fun deriveRadarAccentColorScheme(
        base: ColorScheme,
        radarStyle: RadarStyle,
        circuitFlashSettings: CircuitFlashSettings
    ): ColorScheme {
        if (radarStyle != RadarStyle.CIRCUIT_FLASH) return base
        val signal = CircuitFlashSettings.parseHexColorOrNull(circuitFlashSettings.signalHex) ?: return base
        val accent = CircuitFlashSettings.parseHexColorOrNull(circuitFlashSettings.accentHex) ?: signal
        val isLightBg = base.surface.luminance() > 0.5f
        val primary = if (isLightBg && signal.luminance() > 0.55f) lerp(signal, Color(0xFF0A141C), 0.38f) else signal
        val tertiary = if (isLightBg && accent.luminance() > 0.55f) lerp(accent, Color(0xFF0A141C), 0.35f) else accent
        val secondary = lerp(primary, tertiary, 0.5f)
        val onPrimary = if (primary.luminance() > 0.52f) Color(0xFF081216) else Color.White
        val onSecondary = if (secondary.luminance() > 0.52f) Color(0xFF081216) else Color.White
        val onTertiary = if (tertiary.luminance() > 0.52f) Color(0xFF081216) else Color.White
        val onContainer = if (isLightBg) Color(0xFF0A141C) else Color(0xFFF2FAFF)
        val primaryContainer = lerp(base.surfaceContainerHigh, primary, if (isLightBg) 0.25f else 0.30f)
        val secondaryContainer = lerp(base.surfaceContainerHigh, secondary, if (isLightBg) 0.24f else 0.28f)
        val tertiaryContainer = lerp(base.surfaceContainerHigh, tertiary, if (isLightBg) 0.24f else 0.28f)
        return base.copy(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onContainer
        )
    }

    fun resolveSpec(
        definition: LobbyThemeDefinition,
        isDark: Boolean,
        activeColors: LobbyColorTokens? = null
    ): LobbyThemeSpec {
        val b = definition.borders
        val colors = activeColors ?: if (isDark) definition.darkColors else definition.lightColors
        val effectiveDark = isDark || colors.background.luminance() < 0.42f
        val specularTop = if (b.specularTopAlpha > 0.001f) {
            Color.White.copy(alpha = if (effectiveDark) b.specularTopAlpha else (b.specularTopAlpha * 4.2f).coerceIn(0f, 0.92f))
        } else {
            colors.outline.copy(alpha = b.cardBorderAlpha)
        }
        val specularBottom = if (b.specularTopAlpha > 0.001f) {
            val bottomAlpha = b.specularBottomAlpha.coerceIn(0.03f, 0.16f)
            if (effectiveDark) {
                colors.outline.copy(alpha = bottomAlpha)
            } else {
                colors.outline.copy(alpha = (bottomAlpha * 1.4f).coerceAtMost(0.22f))
            }
        } else {
            colors.outline.copy(alpha = b.cardBorderAlpha)
        }
        val washTop = if (b.subtleWashTopAlpha > 0.001f) {
            Color.White.copy(alpha = if (effectiveDark) b.subtleWashTopAlpha else (b.subtleWashTopAlpha * 3.5f).coerceAtMost(0.45f))
        } else {
            Color.Transparent
        }
        val washBottom = if (b.subtleWashTopAlpha > 0.001f) {
            if (effectiveDark) Color.Black.copy(alpha = 0.03f) else colors.outline.copy(alpha = 0.03f)
        } else {
            Color.Transparent
        }
        return LobbyThemeSpec(
            themeId = definition.id,
            family = definition.family,
            isDark = effectiveDark,
            shapes = definition.shapes,
            borders = definition.borders,
            surfaces = definition.surfaces,
            shadows = definition.shadows,
            dimensions = definition.dimensions,
            typography = definition.typography,
            motion = definition.motion,
            components = definition.components,
            specularBorderTop = specularTop,
            specularBorderBottom = specularBottom,
            specularWashTop = washTop,
            specularWashBottom = washBottom,
            colors = colors
        )
    }

    fun resolveSpec(pack: LobbyThemePack, isDark: Boolean): LobbyThemeSpec =
        resolveSpec(resolveDefinition(pack.id), isDark)
}

/**
 * Applies dense frosted glass fill (diffused satin finish rather than see-through transparency),
 * vertical bevel sheen, and asymmetric top-lit specular border.
 */
fun Modifier.lobbyGlassSurface(
    shape: Shape,
    spec: LobbyThemeSpec,
    baseColor: Color,
    fillAlpha: Float = spec.cardFillAlpha,
    strokeWidthDp: Float = spec.borders.cardStrokeDp,
    frostedTint: Color = spec.colors.primary,
    frostedTintStrength: Float? = null
): Modifier {
    val resolvedTintStrength = (frostedTintStrength ?: spec.surfaces.glassTintStrength).coerceIn(0f, 0.25f)
    val withFill = if (spec.surfaces.translucentSurfaces) {
        val denseAlpha = fillAlpha.coerceIn(0.76f, 0.96f)
        val tintedBase = lerp(baseColor, frostedTint, resolvedTintStrength)
        this
            .background(tintedBase.copy(alpha = denseAlpha), shape)
            .let {
                if (spec.specularWashTop.alpha > 0.001f || spec.specularWashBottom.alpha > 0.001f) {
                    it.background(
                        brush = Brush.verticalGradient(
                            0.0f to spec.specularWashTop,
                            0.45f to Color.Transparent,
                            1.0f to spec.specularWashBottom
                        ),
                        shape = shape
                    )
                } else it
            }
    } else {
        this.background(baseColor, shape)
    }
    return if (strokeWidthDp > 0f) {
        withFill.border(
            border = BorderStroke(
                width = strokeWidthDp.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(spec.specularBorderTop, spec.specularBorderBottom)
                )
            ),
            shape = shape
        )
    } else {
        withFill
    }
}

/**
 * Root backdrop rendered behind UI surfaces, adding soft atmospheric radial light washes
 * so frosted surfaces catch subtle tonal depth without flat background voids.
 */
@Composable
fun LobbyThemeBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val spec = LocalLobbyThemeSpec.current
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val secondary = MaterialTheme.colorScheme.secondary
    val bg = MaterialTheme.colorScheme.background

    Box(modifier = modifier.fillMaxSize().background(bg)) {
        if (spec.surfaces.ambientBackdropGlow) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primary.copy(alpha = if (spec.isDark) 0.14f else 0.12f),
                            primary.copy(alpha = if (spec.isDark) 0.04f else 0.03f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.18f, h * 0.12f),
                        radius = size.maxDimension * 0.68f
                    ),
                    radius = size.maxDimension * 0.68f,
                    center = Offset(w * 0.18f, h * 0.12f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            tertiary.copy(alpha = if (spec.isDark) 0.09f else 0.08f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.88f, h * 0.42f),
                        radius = size.maxDimension * 0.56f
                    ),
                    radius = size.maxDimension * 0.56f,
                    center = Offset(w * 0.88f, h * 0.42f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            secondary.copy(alpha = if (spec.isDark) 0.11f else 0.09f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.45f, h * 0.90f),
                        radius = size.maxDimension * 0.62f
                    ),
                    radius = size.maxDimension * 0.62f,
                    center = Offset(w * 0.45f, h * 0.90f)
                )
            }
        }
        content()
    }
}

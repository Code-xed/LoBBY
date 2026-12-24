package app.localbridge.shared.design

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * High-level design language family controlling component geometry, surface depth,
 * and renderer behavior independently of color values.
 */
enum class LobbyDesignFamily(val title: String) {
    MATERIAL_3("Material 3"),
    APPLE_GLASS("Apple Liquid Glass"),
    IOS_GLASSMORPHISM("iOS Glassmorphism"),
    FLUENT_UI("Fluent UI"),
    CUSTOM("Custom");

    /** Glass-based families that map to the legacy `IOS_GLASS` compatibility pack. */
    val isGlassFamily: Boolean
        get() = this == APPLE_GLASS || this == IOS_GLASSMORPHISM
}

enum class LobbySwitchStyle { MATERIAL, CUPERTINO, FLUENT }
enum class LobbySpinnerStyle { MORPH_BLOB, CUPERTINO_TICKS, FLUENT_RING }
enum class LobbyProgressStyle { MATERIAL, CUPERTINO, FLUENT }
enum class LobbyDockStyle { EXPRESSIVE_PILL, IOS_FROSTED_BAR, FLUENT_DOCK }
enum class LobbyInputStyle { OUTLINED, FILLED_PILL, FLUENT_UNDERLINE }
enum class LobbySliderStyle { MATERIAL, CUPERTINO, FLUENT }
enum class LobbyChipStyle { TONAL_PILL, FROSTED_GLASS, FLUENT_OUTLINE }
enum class LobbyFontChoice { MANROPE, SYSTEM_SANS, ROUNDED, MONO }

@Immutable
data class LobbyColorTokens(
    val background: Color,
    val onBackground: Color,
    val surface: Color,
    val onSurface: Color,
    val surfaceVariant: Color,
    val onSurfaceVariant: Color,
    val surfaceContainerLow: Color,
    val surfaceContainer: Color,
    val surfaceContainerHigh: Color,
    val surfaceContainerHighest: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val onSecondary: Color,
    val secondaryContainer: Color,
    val onSecondaryContainer: Color,
    val tertiary: Color,
    val onTertiary: Color,
    val tertiaryContainer: Color,
    val onTertiaryContainer: Color,
    val outline: Color,
    val error: Color,
    val onError: Color,
    val success: Color = tertiary,
    val warning: Color = Color(0xFFFFB74D),
    val info: Color = primary,
    val outlineVariant: Color = outline.copy(alpha = 0.5f),
    val focusRing: Color = primary,
    val link: Color = primary,
    val inverseSurface: Color = onSurface,
    val inverseOnSurface: Color = surface,
    val skeleton: Color = surfaceVariant,
    val successContainer: Color = lerp(surfaceContainer, success, 0.22f),
    val warningContainer: Color = lerp(surfaceContainer, warning, 0.22f),
    val errorContainer: Color = lerp(surfaceContainer, error, 0.22f),
    val infoContainer: Color = lerp(surfaceContainer, info, 0.22f),
    val brandGradientStart: Color = primary,
    val brandGradientEnd: Color = tertiary,
    val brandGlow: Color = primary.copy(alpha = 0.22f),
    val scrim: Color = Color.Black.copy(alpha = 0.48f)
) {
    fun toColorScheme(isDark: Boolean): ColorScheme = if (isDark) {
        darkColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest,
            outline = outline,
            outlineVariant = outlineVariant,
            error = error,
            onError = onError,
            errorContainer = errorContainer,
            inverseSurface = inverseSurface,
            inverseOnSurface = inverseOnSurface,
            scrim = scrim
        )
    } else {
        lightColorScheme(
            primary = primary,
            onPrimary = onPrimary,
            primaryContainer = primaryContainer,
            onPrimaryContainer = onPrimaryContainer,
            secondary = secondary,
            onSecondary = onSecondary,
            secondaryContainer = secondaryContainer,
            onSecondaryContainer = onSecondaryContainer,
            tertiary = tertiary,
            onTertiary = onTertiary,
            tertiaryContainer = tertiaryContainer,
            onTertiaryContainer = onTertiaryContainer,
            background = background,
            onBackground = onBackground,
            surface = surface,
            onSurface = onSurface,
            surfaceVariant = surfaceVariant,
            onSurfaceVariant = onSurfaceVariant,
            surfaceContainerLow = surfaceContainerLow,
            surfaceContainer = surfaceContainer,
            surfaceContainerHigh = surfaceContainerHigh,
            surfaceContainerHighest = surfaceContainerHighest,
            outline = outline,
            outlineVariant = outlineVariant,
            error = error,
            onError = onError,
            errorContainer = errorContainer,
            inverseSurface = inverseSurface,
            inverseOnSurface = inverseOnSurface,
            scrim = scrim
        )
    }

    companion object {
        fun fromColorScheme(scheme: ColorScheme): LobbyColorTokens = LobbyColorTokens(
            background = scheme.background,
            onBackground = scheme.onBackground,
            surface = scheme.surface,
            onSurface = scheme.onSurface,
            surfaceVariant = scheme.surfaceVariant,
            onSurfaceVariant = scheme.onSurfaceVariant,
            surfaceContainerLow = scheme.surfaceContainerLow,
            surfaceContainer = scheme.surfaceContainer,
            surfaceContainerHigh = scheme.surfaceContainerHigh,
            surfaceContainerHighest = scheme.surfaceContainerHighest,
            primary = scheme.primary,
            onPrimary = scheme.onPrimary,
            primaryContainer = scheme.primaryContainer,
            onPrimaryContainer = scheme.onPrimaryContainer,
            secondary = scheme.secondary,
            onSecondary = scheme.onSecondary,
            secondaryContainer = scheme.secondaryContainer,
            onSecondaryContainer = scheme.onSecondaryContainer,
            tertiary = scheme.tertiary,
            onTertiary = scheme.onTertiary,
            tertiaryContainer = scheme.tertiaryContainer,
            onTertiaryContainer = scheme.onTertiaryContainer,
            outline = scheme.outline,
            error = scheme.error,
            onError = scheme.onError,
            outlineVariant = scheme.outlineVariant,
            inverseSurface = scheme.inverseSurface,
            inverseOnSurface = scheme.inverseOnSurface,
            errorContainer = scheme.errorContainer,
            scrim = scheme.scrim
        )

        fun deriveContainerPair(baseSurface: Color, accent: Color, isDark: Boolean): Pair<Color, Color> {
            val container = lerp(baseSurface, accent, if (isDark) 0.26f else 0.16f)
            val content = if (container.luminance() > 0.45f) {
                lerp(accent, Color(0xFF0A141C), 0.72f)
            } else {
                lerp(accent, Color.White, 0.78f)
            }
            return container to content
        }
    }
}

@Immutable
data class LobbyShapeTokens(
    val smallDp: Float = 14f,
    val mediumDp: Float = 20f,
    val largeDp: Float = 26f,
    val extraLargeDp: Float = 32f,
    val buttonRadiusDp: Float = 999f,
    val cardRadiusDp: Float = 28f,
    val groupOuterRadiusDp: Float = 20f,
    val groupInnerRadiusDp: Float = 4f,
    val inputRadiusDp: Float = 16f,
    val chipRadiusDp: Float = 999f,
    val dialogRadiusDp: Float = 28f,
    val sheetTopRadiusDp: Float = 28f,
    val dockRadiusDp: Float = 34f,
    val dockItemRadiusDp: Float = 24f,
    val dockCenterRadiusDp: Float = 28f,
    val progressRadiusDp: Float = 999f
) {
    fun toMaterialShapes(): Shapes = Shapes(
        small = RoundedCornerShape(smallDp.dp),
        medium = RoundedCornerShape(mediumDp.dp),
        large = RoundedCornerShape(largeDp.dp),
        extraLarge = RoundedCornerShape(extraLargeDp.dp)
    )
}

@Immutable
data class LobbyBorderTokens(
    val cardStrokeDp: Float = 0f,
    val cardBorderAlpha: Float = 0.14f,
    val inputStrokeDp: Float = 1f,
    val inputFocusedStrokeDp: Float = 2f,
    val dockStrokeDp: Float = 1f,
    val dockBorderAlpha: Float = 0.24f,
    val dialogStrokeDp: Float = 0f,
    val specularTopAlpha: Float = 0f,
    val specularBottomAlpha: Float = 0f,
    val subtleWashTopAlpha: Float = 0f
)

@Immutable
data class LobbySurfaceTokens(
    val translucentSurfaces: Boolean = false,
    val cardFillAlpha: Float = 1f,
    val elevatedFillAlpha: Float = 1f,
    val dockFillAlpha: Float = 0.88f,
    val sheetFillAlpha: Float = 1f,
    val dialogFillAlpha: Float = 1f,
    val scrimAlpha: Float = 0.48f,
    val ambientBackdropGlow: Boolean = false,
    val itemSpacingDp: Float = 2f,
    /** Primary/accent tint blended into frosted glass fills; kept low so text contrast stays stable. */
    val glassTintStrength: Float = 0.04f
)

@Immutable
data class LobbyShadowTokens(
    val cardElevationDp: Float = 0f,
    val buttonElevationDp: Float = 0f,
    val dockElevationDp: Float = 12f,
    val dialogElevationDp: Float = 6f,
    val sheetElevationDp: Float = 8f
)

@Immutable
data class LobbyDimensionTokens(
    val primaryButtonHeightDp: Float = 56f,
    val compactButtonHeightDp: Float = 40f,
    val inputMinHeightDp: Float = 52f,
    val progressHeightDp: Float = 10f,
    val switchWidthDp: Float = 52f,
    val switchHeightDp: Float = 32f,
    val cardHorizontalPaddingDp: Float = 16f,
    val cardVerticalPaddingDp: Float = 14f,
    val dockHorizontalPaddingDp: Float = 24f,
    val dockBottomPaddingDp: Float = 28f,
    val dockCenterLiftDp: Float = 7f
)

@Immutable
data class LobbyTypographyTokens(
    val fontChoice: LobbyFontChoice = LobbyFontChoice.MANROPE,
    val scaleFactor: Float = 1f,
    val headingBoldness: Int = 700,
    val letterSpacingTightSp: Float = -0.3f
) {
    fun toTypography(bodyFamily: FontFamily): Typography {
        val s = scaleFactor.coerceIn(0.85f, 1.2f)
        val headingWeight = when {
            headingBoldness >= 750 -> FontWeight.ExtraBold
            headingBoldness >= 650 -> FontWeight.Bold
            else -> FontWeight.SemiBold
        }
        return Typography(
            headlineLarge = TextStyle(fontFamily = bodyFamily, fontWeight = headingWeight, fontSize = (32f * s).sp, lineHeight = (38f * s).sp, letterSpacing = letterSpacingTightSp.sp),
            headlineMedium = TextStyle(fontFamily = bodyFamily, fontWeight = headingWeight, fontSize = (26f * s).sp, lineHeight = (32f * s).sp, letterSpacing = (letterSpacingTightSp * 0.5f).sp),
            titleLarge = TextStyle(fontFamily = bodyFamily, fontWeight = headingWeight, fontSize = (22f * s).sp, lineHeight = (28f * s).sp),
            titleMedium = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.SemiBold, fontSize = (16f * s).sp, lineHeight = (22f * s).sp),
            titleSmall = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.SemiBold, fontSize = (14f * s).sp, lineHeight = (20f * s).sp),
            bodyLarge = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.Normal, fontSize = (16f * s).sp, lineHeight = (24f * s).sp),
            bodyMedium = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.Normal, fontSize = (14f * s).sp, lineHeight = (20f * s).sp),
            bodySmall = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.Normal, fontSize = (12f * s).sp, lineHeight = (16f * s).sp),
            labelLarge = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.SemiBold, fontSize = (14f * s).sp, lineHeight = (20f * s).sp),
            labelMedium = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.SemiBold, fontSize = (12f * s).sp, lineHeight = (16f * s).sp),
            labelSmall = TextStyle(fontFamily = bodyFamily, fontWeight = FontWeight.SemiBold, fontSize = (11f * s).sp, lineHeight = (14f * s).sp)
        )
    }
}

@Immutable
data class LobbyMotionTokens(
    val spatialDamping: Float = 0.72f,
    val spatialStiffness: Float = 460f,
    val fastSpatialStiffness: Float = 800f,
    val slowSpatialStiffness: Float = 220f,
    val useTweenEffects: Boolean = false,
    val effectDurationMs: Int = 180,
    val pressScale: Float = 0.96f,
    val cornerMorphOnSelect: Boolean = true
)

@Immutable
data class LobbyComponentTokens(
    val switchStyle: LobbySwitchStyle = LobbySwitchStyle.MATERIAL,
    val spinnerStyle: LobbySpinnerStyle = LobbySpinnerStyle.MORPH_BLOB,
    val progressStyle: LobbyProgressStyle = LobbyProgressStyle.MATERIAL,
    val dockStyle: LobbyDockStyle = LobbyDockStyle.EXPRESSIVE_PILL,
    val inputStyle: LobbyInputStyle = LobbyInputStyle.OUTLINED,
    val sliderStyle: LobbySliderStyle = LobbySliderStyle.MATERIAL,
    val chipStyle: LobbyChipStyle = LobbyChipStyle.TONAL_PILL
)

/**
 * Complete theme definition encompassing colors plus structural shapes, borders,
 * surfaces, elevation shadows, dimensions, typography, motion, and component behaviors.
 */
@Immutable
data class LobbyThemeDefinition(
    val id: String,
    val name: String,
    val subtitle: String,
    val family: LobbyDesignFamily = LobbyDesignFamily.MATERIAL_3,
    val lightColors: LobbyColorTokens,
    val darkColors: LobbyColorTokens,
    val shapes: LobbyShapeTokens = LobbyShapeTokens(),
    val borders: LobbyBorderTokens = LobbyBorderTokens(),
    val surfaces: LobbySurfaceTokens = LobbySurfaceTokens(),
    val shadows: LobbyShadowTokens = LobbyShadowTokens(),
    val dimensions: LobbyDimensionTokens = LobbyDimensionTokens(),
    val typography: LobbyTypographyTokens = LobbyTypographyTokens(),
    val motion: LobbyMotionTokens = LobbyMotionTokens(),
    val components: LobbyComponentTokens = LobbyComponentTokens(),
    val sourceFormat: String = "builtin"
)

/** Helper converting a single base corner radius token into harmonious component radii. */
fun LobbyShapeTokens.scaledFromBase(baseDp: Float): LobbyShapeTokens {
    val clamped = baseDp.coerceIn(0f, 36f)
    return copy(
        smallDp = (clamped * 0.7f).coerceAtLeast(2f),
        mediumDp = clamped,
        largeDp = (clamped * 1.3f).coerceIn(4f, 32f),
        extraLargeDp = (clamped * 1.6f).coerceIn(6f, 36f),
        buttonRadiusDp = if (clamped >= 18f) 999f else clamped,
        cardRadiusDp = (clamped * 1.15f).coerceIn(4f, 28f),
        groupOuterRadiusDp = clamped.coerceIn(4f, 24f),
        groupInnerRadiusDp = if (clamped <= 6f) 2f else 4f,
        inputRadiusDp = clamped.coerceIn(4f, 18f),
        chipRadiusDp = if (clamped >= 16f) 999f else (clamped * 0.85f).coerceAtLeast(4f),
        dialogRadiusDp = (clamped * 1.25f).coerceIn(8f, 28f),
        sheetTopRadiusDp = (clamped * 1.35f).coerceIn(8f, 28f),
        dockRadiusDp = if (clamped >= 16f) 34f else (clamped * 1.35f).coerceIn(8f, 28f),
        dockItemRadiusDp = if (clamped >= 16f) 24f else clamped.coerceIn(4f, 20f),
        dockCenterRadiusDp = if (clamped >= 16f) 28f else (clamped * 1.15f).coerceIn(6f, 24f),
        progressRadiusDp = if (clamped >= 10f) 999f else 2f
    )
}

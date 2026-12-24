package app.localbridge.shared.design.presets

import androidx.compose.ui.graphics.Color
import app.localbridge.shared.design.LobbyBorderTokens
import app.localbridge.shared.design.LobbyChipStyle
import app.localbridge.shared.design.LobbyColorTokens
import app.localbridge.shared.design.LobbyComponentTokens
import app.localbridge.shared.design.LobbyDesignFamily
import app.localbridge.shared.design.LobbyDimensionTokens
import app.localbridge.shared.design.LobbyDockStyle
import app.localbridge.shared.design.LobbyFontChoice
import app.localbridge.shared.design.LobbyInputStyle
import app.localbridge.shared.design.LobbyMotionTokens
import app.localbridge.shared.design.LobbyProgressStyle
import app.localbridge.shared.design.LobbyShadowTokens
import app.localbridge.shared.design.LobbyShapeTokens
import app.localbridge.shared.design.LobbySliderStyle
import app.localbridge.shared.design.LobbySpinnerStyle
import app.localbridge.shared.design.LobbySurfaceTokens
import app.localbridge.shared.design.LobbySwitchStyle
import app.localbridge.shared.design.LobbyThemeDefinition
import app.localbridge.shared.design.LobbyTypographyTokens
import app.localbridge.shared.design.ObsidianDarkColors
import app.localbridge.shared.design.ObsidianLightColors

/**
 * Built-in theme definitions covering Material 3, Apple iOS / Liquid Glass,
 * iOS Glassmorphism, and Fluent UI. Each preset customizes shapes, borders, surfaces,
 * shadows, dimensions, typography, motion, and component renderers — not just colors.
 */
object LobbyBuiltInThemes {
    const val ID_MATERIAL_3 = "material3"
    const val ID_APPLE_GLASS = "apple_glass"
    const val ID_IOS_GLASSMORPHISM = "ios_glassmorphism"
    const val ID_FLUENT_UI = "fluent_ui"

    val Material3 = LobbyThemeDefinition(
        id = ID_MATERIAL_3,
        name = "Material 3",
        subtitle = "Warm stone light & AMOLED dark",
        family = LobbyDesignFamily.MATERIAL_3,
        lightColors = LobbyColorTokens(
            background = Color(0xFFEFEEE9),
            onBackground = Color(0xFF242321),
            surface = Color(0xFFF4F3EE),
            onSurface = Color(0xFF242321),
            surfaceVariant = Color(0xFFE5E4DE),
            onSurfaceVariant = Color(0xFF696963),
            surfaceContainerLow = Color(0xFFF6F5F0),
            surfaceContainer = Color(0xFFF9F8F4),
            surfaceContainerHigh = Color(0xFFE5E4DE),
            surfaceContainerHighest = Color(0xFFE2E0D9),
            primary = Color(0xFF4565D5),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFDFE5F8),
            onPrimaryContainer = Color(0xFF242321),
            secondary = Color(0xFF626B7C),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFE5E4DE),
            onSecondaryContainer = Color(0xFF242321),
            tertiary = Color(0xFF287E64),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFD5EBE3),
            onTertiaryContainer = Color(0xFF15251B),
            outline = Color(0xFFD5D3CB),
            outlineVariant = Color(0xFFE4E2DB),
            error = Color(0xFFB44747),
            onError = Color(0xFFFFFFFF),
            success = Color(0xFF287E64),
            warning = Color(0xFFA8752F),
            info = Color(0xFF4565D5),
            focusRing = Color(0xFF4565D5),
            link = Color(0xFF3D59B8),
            skeleton = Color(0xFFE2E0D9)
        ),
        darkColors = LobbyColorTokens(
            background = Color(0xFF000000),
            onBackground = Color(0xFFFFFFFF),
            surface = Color(0xFF060606),
            onSurface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFF242424),
            onSurfaceVariant = Color(0xFFB0B0B0),
            surfaceContainerLow = Color(0xFF121212),
            surfaceContainer = Color(0xFF1C1C1C),
            surfaceContainerHigh = Color(0xFF282828),
            surfaceContainerHighest = Color(0xFF363636),
            primary = Color(0xFFD0BCFF),
            onPrimary = Color(0xFF211A2D),
            primaryContainer = Color(0xFF4F378B),
            onPrimaryContainer = Color(0xFFFFFFFF),
            secondary = Color(0xFFCAC4D0),
            onSecondary = Color(0xFF332F38),
            secondaryContainer = Color(0xFF242424),
            onSecondaryContainer = Color(0xFFFFFFFF),
            tertiary = Color(0xFFA8D5BA),
            onTertiary = Color(0xFF15251B),
            tertiaryContainer = Color(0xFF1E3A2A),
            onTertiaryContainer = Color(0xFFA8D5BA),
            outline = Color(0xFF383838),
            outlineVariant = Color(0xFF262626),
            error = Color(0xFFF2B8B5),
            onError = Color(0xFF442927),
            success = Color(0xFFA8D5BA),
            warning = Color(0xFFF2C078),
            info = Color(0xFFD0BCFF),
            focusRing = Color(0xFFD0BCFF),
            link = Color(0xFFD0BCFF),
            skeleton = Color(0xFF363636)
        ),
        shapes = LobbyShapeTokens(
            smallDp = 14f,
            mediumDp = 20f,
            largeDp = 28f,
            extraLargeDp = 32f,
            buttonRadiusDp = 999f,
            cardRadiusDp = 28f,
            groupOuterRadiusDp = 22f,
            groupInnerRadiusDp = 4f,
            inputRadiusDp = 18f,
            chipRadiusDp = 999f,
            dialogRadiusDp = 28f,
            sheetTopRadiusDp = 28f,
            dockRadiusDp = 34f,
            dockItemRadiusDp = 26f,
            dockCenterRadiusDp = 26f,
            progressRadiusDp = 999f
        ),
        borders = LobbyBorderTokens(
            cardStrokeDp = 0.85f,
            cardBorderAlpha = 0.24f,
            inputStrokeDp = 1f,
            inputFocusedStrokeDp = 1.75f,
            dockStrokeDp = 1f,
            dockBorderAlpha = 0.30f,
            dialogStrokeDp = 0.85f,
            specularTopAlpha = 0.20f,
            specularBottomAlpha = 0.06f,
            subtleWashTopAlpha = 0.08f
        ),
        surfaces = LobbySurfaceTokens(
            translucentSurfaces = true,
            cardFillAlpha = 0.86f,
            elevatedFillAlpha = 0.92f,
            dockFillAlpha = 0.88f,
            sheetFillAlpha = 0.94f,
            dialogFillAlpha = 0.94f,
            scrimAlpha = 0.48f,
            ambientBackdropGlow = true,
            itemSpacingDp = 2f
        ),
        shadows = LobbyShadowTokens(
            cardElevationDp = 0f,
            buttonElevationDp = 0f,
            dockElevationDp = 0f,
            dialogElevationDp = 4f,
            sheetElevationDp = 6f
        ),
        dimensions = LobbyDimensionTokens(
            primaryButtonHeightDp = 56f,
            compactButtonHeightDp = 40f,
            inputMinHeightDp = 54f,
            progressHeightDp = 10f,
            dockCenterLiftDp = 7f
        ),
        typography = LobbyTypographyTokens(
            fontChoice = LobbyFontChoice.MANROPE,
            scaleFactor = 1f,
            headingBoldness = 700
        ),
        motion = LobbyMotionTokens(
            spatialDamping = 0.68f,
            spatialStiffness = 380f,
            fastSpatialStiffness = 800f,
            slowSpatialStiffness = 200f,
            useTweenEffects = false,
            pressScale = 0.96f,
            cornerMorphOnSelect = true
        ),
        components = LobbyComponentTokens(
            switchStyle = LobbySwitchStyle.MATERIAL,
            spinnerStyle = LobbySpinnerStyle.MORPH_BLOB,
            progressStyle = LobbyProgressStyle.MATERIAL,
            dockStyle = LobbyDockStyle.EXPRESSIVE_PILL,
            inputStyle = LobbyInputStyle.OUTLINED,
            sliderStyle = LobbySliderStyle.MATERIAL,
            chipStyle = LobbyChipStyle.TONAL_PILL
        )
    )

    val AppleGlass = LobbyThemeDefinition(
        id = ID_APPLE_GLASS,
        name = "Apple Liquid Glass",
        subtitle = "Frosted translucent glass & squircle corners",
        family = LobbyDesignFamily.APPLE_GLASS,
        lightColors = LobbyColorTokens(
            background = Color(0xFFF2F2F7),
            onBackground = Color(0xFF000000),
            surface = Color(0xFFFAFAFC),
            onSurface = Color(0xFF000000),
            surfaceVariant = Color(0xFFE5E5EA),
            onSurfaceVariant = Color(0xFF54545E),
            surfaceContainerLow = Color(0xFFFAFAFC),
            surfaceContainer = Color(0xFFFFFFFF),
            surfaceContainerHigh = Color(0xFFF0F0F5),
            surfaceContainerHighest = Color(0xFFE5E5EA),
            primary = Color(0xFF007AFF),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFD9EBFF),
            onPrimaryContainer = Color(0xFF002452),
            secondary = Color(0xFF32ADE6),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFD6F1FD),
            onSecondaryContainer = Color(0xFF062C42),
            tertiary = Color(0xFF34C759),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFD1F7DB),
            onTertiaryContainer = Color(0xFF063614),
            outline = Color(0xFFC6C6CE),
            error = Color(0xFFFF3B30),
            onError = Color(0xFFFFFFFF)
        ),
        darkColors = LobbyColorTokens(
            background = Color(0xFF0A0A0E),
            onBackground = Color(0xFFFFFFFF),
            surface = Color(0xFF141418),
            onSurface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFF282832),
            onSurfaceVariant = Color(0xFFAEAEB8),
            surfaceContainerLow = Color(0xFF16161C),
            surfaceContainer = Color(0xFF1C1C22),
            surfaceContainerHigh = Color(0xFF26262E),
            surfaceContainerHighest = Color(0xFF32323C),
            primary = Color(0xFF0A84FF),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFF17365D),
            onPrimaryContainer = Color(0xFFD6EAFF),
            secondary = Color(0xFF5AC8FA),
            onSecondary = Color(0xFF002438),
            secondaryContainer = Color(0xFF1C354A),
            onSecondaryContainer = Color(0xFFD1F1FF),
            tertiary = Color(0xFF30D158),
            onTertiary = Color(0xFF00290E),
            tertiaryContainer = Color(0xFF133A23),
            onTertiaryContainer = Color(0xFFC5F9D4),
            outline = Color(0xFF3E3E4A),
            error = Color(0xFFFF453A),
            onError = Color(0xFFFFFFFF)
        ),
        shapes = LobbyShapeTokens(
            smallDp = 12f,
            mediumDp = 16f,
            largeDp = 22f,
            extraLargeDp = 28f,
            buttonRadiusDp = 16f,
            cardRadiusDp = 20f,
            groupOuterRadiusDp = 20f,
            groupInnerRadiusDp = 2f,
            inputRadiusDp = 14f,
            chipRadiusDp = 14f,
            dialogRadiusDp = 26f,
            sheetTopRadiusDp = 26f,
            dockRadiusDp = 34f,
            dockItemRadiusDp = 24f,
            dockCenterRadiusDp = 28f,
            progressRadiusDp = 999f
        ),
        borders = LobbyBorderTokens(
            cardStrokeDp = 0.85f,
            cardBorderAlpha = 0.26f,
            inputStrokeDp = 0.85f,
            inputFocusedStrokeDp = 1.5f,
            dockStrokeDp = 0.85f,
            dockBorderAlpha = 0.34f,
            dialogStrokeDp = 0.85f,
            specularTopAlpha = 0.34f,
            specularBottomAlpha = 0.08f,
            subtleWashTopAlpha = 0.10f
        ),
        surfaces = LobbySurfaceTokens(
            translucentSurfaces = true,
            cardFillAlpha = 0.78f,
            elevatedFillAlpha = 0.86f,
            dockFillAlpha = 0.82f,
            sheetFillAlpha = 0.90f,
            dialogFillAlpha = 0.90f,
            scrimAlpha = 0.44f,
            ambientBackdropGlow = true,
            itemSpacingDp = 1.5f,
            glassTintStrength = 0.03f
        ),
        shadows = LobbyShadowTokens(
            cardElevationDp = 0f,
            buttonElevationDp = 0f,
            dockElevationDp = 0f,
            dialogElevationDp = 4f,
            sheetElevationDp = 4f
        ),
        dimensions = LobbyDimensionTokens(
            primaryButtonHeightDp = 52f,
            compactButtonHeightDp = 38f,
            inputMinHeightDp = 48f,
            progressHeightDp = 8f,
            dockCenterLiftDp = 0f
        ),
        typography = LobbyTypographyTokens(
            fontChoice = LobbyFontChoice.ROUNDED,
            scaleFactor = 1f,
            headingBoldness = 700,
            letterSpacingTightSp = -0.5f
        ),
        motion = LobbyMotionTokens(
            spatialDamping = 0.86f,
            spatialStiffness = 420f,
            fastSpatialStiffness = 640f,
            slowSpatialStiffness = 240f,
            useTweenEffects = true,
            effectDurationMs = 220,
            pressScale = 0.97f,
            cornerMorphOnSelect = false
        ),
        components = LobbyComponentTokens(
            switchStyle = LobbySwitchStyle.CUPERTINO,
            spinnerStyle = LobbySpinnerStyle.CUPERTINO_TICKS,
            progressStyle = LobbyProgressStyle.CUPERTINO,
            dockStyle = LobbyDockStyle.IOS_FROSTED_BAR,
            inputStyle = LobbyInputStyle.FILLED_PILL,
            sliderStyle = LobbySliderStyle.CUPERTINO,
            chipStyle = LobbyChipStyle.FROSTED_GLASS
        )
    )

    /**
     * Production-oriented iOS-style glassmorphism preset guided by Apple HIG Materials
     * and Liquid Glass accessibility guidance: regular-variant frosted density (never
     * near-clear over arbitrary content), layered specular rims and top sheen, WCAG AA
     * contrast tokens (>= 4.5:1 text pairs), and >= 44 dp compact touch targets.
     * The palette uses iOS indigo/cyan/mint accents on mist light and midnight dark
     * surfaces, with pill actions, concentric radii, and quiet high-damping springs.
     */
    val IosGlassmorphism = LobbyThemeDefinition(
        id = ID_IOS_GLASSMORPHISM,
        name = "iOS Glassmorphism",
        subtitle = "Layered frosted glass, pill controls & specular light",
        family = LobbyDesignFamily.IOS_GLASSMORPHISM,
        lightColors = LobbyColorTokens(
            background = Color(0xFFEEF3FB),
            onBackground = Color(0xFF0B1320),
            surface = Color(0xFFF7FAFF),
            onSurface = Color(0xFF0B1320),
            surfaceVariant = Color(0xFFE3EBF6),
            onSurfaceVariant = Color(0xFF4B5B76),
            surfaceContainerLow = Color(0xFFFCFDFF),
            surfaceContainer = Color(0xFFF7FAFF),
            surfaceContainerHigh = Color(0xFFEDF2FA),
            surfaceContainerHighest = Color(0xFFE1E8F4),
            primary = Color(0xFF5856D6),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFE5E4FF),
            onPrimaryContainer = Color(0xFF1B1A66),
            secondary = Color(0xFF0E7490),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFD3EEF6),
            onSecondaryContainer = Color(0xFF06333F),
            tertiary = Color(0xFF087F6D),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFCCF3E8),
            onTertiaryContainer = Color(0xFF033B32),
            outline = Color(0xFF6F7F9B),
            outlineVariant = Color(0xFFCBD7E8),
            error = Color(0xFFC0262D),
            onError = Color(0xFFFFFFFF),
            success = Color(0xFF087F6D),
            warning = Color(0xFF8A5A00),
            info = Color(0xFF5856D6),
            focusRing = Color(0xFF5856D6),
            link = Color(0xFF4A48BF),
            inverseSurface = Color(0xFF0F1729),
            inverseOnSurface = Color(0xFFF7FAFF),
            skeleton = Color(0xFFDCE5F2),
            scrim = Color(0xFF0B1320).copy(alpha = 0.48f)
        ),
        darkColors = LobbyColorTokens(
            background = Color(0xFF0A0E1A),
            onBackground = Color(0xFFE8EEFF),
            surface = Color(0xFF101624),
            onSurface = Color(0xFFE8EEFF),
            surfaceVariant = Color(0xFF1A2438),
            onSurfaceVariant = Color(0xFFA9B8D6),
            surfaceContainerLow = Color(0xFF121A2A),
            surfaceContainer = Color(0xFF151E30),
            surfaceContainerHigh = Color(0xFF1D283D),
            surfaceContainerHighest = Color(0xFF26334B),
            primary = Color(0xFFA9B8FF),
            onPrimary = Color(0xFF0A0E1A),
            primaryContainer = Color(0xFF2C3277),
            onPrimaryContainer = Color(0xFFE2E5FF),
            secondary = Color(0xFF64D2FF),
            onSecondary = Color(0xFF04303F),
            secondaryContainer = Color(0xFF123B4D),
            onSecondaryContainer = Color(0xFFCFF4FF),
            tertiary = Color(0xFF5EE6BA),
            onTertiary = Color(0xFF00281B),
            tertiaryContainer = Color(0xFF123D32),
            onTertiaryContainer = Color(0xFFC8F9E8),
            outline = Color(0xFF6C82AE),
            outlineVariant = Color(0xFF26344D),
            error = Color(0xFFFF8A9A),
            onError = Color(0xFF3A0008),
            success = Color(0xFF5EE6BA),
            warning = Color(0xFFFFD27A),
            info = Color(0xFFA9B8FF),
            focusRing = Color(0xFFA9B8FF),
            link = Color(0xFFA9B8FF),
            inverseSurface = Color(0xFFE8EEFF),
            inverseOnSurface = Color(0xFF0A0E1A),
            skeleton = Color(0xFF26334B),
            scrim = Color(0xFF02060F).copy(alpha = 0.56f)
        ),
        shapes = LobbyShapeTokens(
            smallDp = 14f,
            mediumDp = 20f,
            largeDp = 26f,
            extraLargeDp = 32f,
            buttonRadiusDp = 999f,
            cardRadiusDp = 26f,
            groupOuterRadiusDp = 24f,
            groupInnerRadiusDp = 4f,
            inputRadiusDp = 18f,
            chipRadiusDp = 999f,
            dialogRadiusDp = 30f,
            sheetTopRadiusDp = 32f,
            dockRadiusDp = 36f,
            dockItemRadiusDp = 26f,
            dockCenterRadiusDp = 30f,
            progressRadiusDp = 999f
        ),
        borders = LobbyBorderTokens(
            cardStrokeDp = 0.9f,
            cardBorderAlpha = 0.30f,
            inputStrokeDp = 1f,
            inputFocusedStrokeDp = 1.75f,
            dockStrokeDp = 0.9f,
            dockBorderAlpha = 0.38f,
            dialogStrokeDp = 0.9f,
            specularTopAlpha = 0.40f,
            specularBottomAlpha = 0.09f,
            subtleWashTopAlpha = 0.11f
        ),
        surfaces = LobbySurfaceTokens(
            translucentSurfaces = true,
            cardFillAlpha = 0.82f,
            elevatedFillAlpha = 0.90f,
            dockFillAlpha = 0.86f,
            sheetFillAlpha = 0.94f,
            dialogFillAlpha = 0.94f,
            scrimAlpha = 0.44f,
            ambientBackdropGlow = true,
            itemSpacingDp = 2f,
            glassTintStrength = 0.06f
        ),
        shadows = LobbyShadowTokens(
            cardElevationDp = 0f,
            buttonElevationDp = 0f,
            dockElevationDp = 8f,
            dialogElevationDp = 4f,
            sheetElevationDp = 4f
        ),
        dimensions = LobbyDimensionTokens(
            primaryButtonHeightDp = 52f,
            compactButtonHeightDp = 44f,
            inputMinHeightDp = 50f,
            progressHeightDp = 8f,
            switchWidthDp = 52f,
            switchHeightDp = 32f,
            cardHorizontalPaddingDp = 16f,
            cardVerticalPaddingDp = 14f,
            dockHorizontalPaddingDp = 24f,
            dockBottomPaddingDp = 28f,
            dockCenterLiftDp = 0f
        ),
        typography = LobbyTypographyTokens(
            fontChoice = LobbyFontChoice.ROUNDED,
            scaleFactor = 1f,
            headingBoldness = 700,
            letterSpacingTightSp = -0.4f
        ),
        motion = LobbyMotionTokens(
            spatialDamping = 0.88f,
            spatialStiffness = 440f,
            fastSpatialStiffness = 660f,
            slowSpatialStiffness = 260f,
            useTweenEffects = true,
            effectDurationMs = 200,
            pressScale = 0.97f,
            cornerMorphOnSelect = false
        ),
        components = LobbyComponentTokens(
            switchStyle = LobbySwitchStyle.CUPERTINO,
            spinnerStyle = LobbySpinnerStyle.CUPERTINO_TICKS,
            progressStyle = LobbyProgressStyle.CUPERTINO,
            dockStyle = LobbyDockStyle.IOS_FROSTED_BAR,
            inputStyle = LobbyInputStyle.FILLED_PILL,
            sliderStyle = LobbySliderStyle.CUPERTINO,
            chipStyle = LobbyChipStyle.FROSTED_GLASS
        )
    )

    val FluentUi = LobbyThemeDefinition(
        id = ID_FLUENT_UI,
        name = "Fluent UI",
        subtitle = "Mica surfaces, 6 dp corners & crisp strokes",
        family = LobbyDesignFamily.FLUENT_UI,
        lightColors = LobbyColorTokens(
            background = Color(0xFFF3F3F3),
            onBackground = Color(0xFF1A1A1A),
            surface = Color(0xFFFAFAFA),
            onSurface = Color(0xFF1A1A1A),
            surfaceVariant = Color(0xFFEBEBEB),
            onSurfaceVariant = Color(0xFF5C5C5C),
            surfaceContainerLow = Color(0xFFFFFFFF),
            surfaceContainer = Color(0xFFF9F9F9),
            surfaceContainerHigh = Color(0xFFF0F0F0),
            surfaceContainerHighest = Color(0xFFE5E5E5),
            primary = Color(0xFF0067C0),
            onPrimary = Color(0xFFFFFFFF),
            primaryContainer = Color(0xFFD6E9FA),
            onPrimaryContainer = Color(0xFF00284E),
            secondary = Color(0xFF0F6CBD),
            onSecondary = Color(0xFFFFFFFF),
            secondaryContainer = Color(0xFFE3EEF9),
            onSecondaryContainer = Color(0xFF093156),
            tertiary = Color(0xFF107C10),
            onTertiary = Color(0xFFFFFFFF),
            tertiaryContainer = Color(0xFFDDF3DD),
            onTertiaryContainer = Color(0xFF073B07),
            outline = Color(0xFFD1D1D1),
            error = Color(0xFFC42B1C),
            onError = Color(0xFFFFFFFF)
        ),
        darkColors = LobbyColorTokens(
            background = Color(0xFF141414),
            onBackground = Color(0xFFF3F3F3),
            surface = Color(0xFF1F1F1F),
            onSurface = Color(0xFFF3F3F3),
            surfaceVariant = Color(0xFF2B2B2B),
            onSurfaceVariant = Color(0xFFB3B3B3),
            surfaceContainerLow = Color(0xFF1C1C1C),
            surfaceContainer = Color(0xFF242424),
            surfaceContainerHigh = Color(0xFF2D2D2D),
            surfaceContainerHighest = Color(0xFF383838),
            primary = Color(0xFF4CC2FF),
            onPrimary = Color(0xFF001E30),
            primaryContainer = Color(0xFF0B3B56),
            onPrimaryContainer = Color(0xFFCDEEFF),
            secondary = Color(0xFF60CDFF),
            onSecondary = Color(0xFF002235),
            secondaryContainer = Color(0xFF1B3A4B),
            onSecondaryContainer = Color(0xFFD6F2FF),
            tertiary = Color(0xFF6CCB5F),
            onTertiary = Color(0xFF032A06),
            tertiaryContainer = Color(0xFF183C1A),
            onTertiaryContainer = Color(0xFFC9F5C7),
            outline = Color(0xFF3D3D3D),
            error = Color(0xFFFF99A4),
            onError = Color(0xFF3E050D)
        ),
        shapes = LobbyShapeTokens(
            smallDp = 4f,
            mediumDp = 8f,
            largeDp = 12f,
            extraLargeDp = 16f,
            buttonRadiusDp = 6f,
            cardRadiusDp = 8f,
            groupOuterRadiusDp = 8f,
            groupInnerRadiusDp = 2f,
            inputRadiusDp = 6f,
            chipRadiusDp = 6f,
            dialogRadiusDp = 12f,
            sheetTopRadiusDp = 12f,
            dockRadiusDp = 12f,
            dockItemRadiusDp = 8f,
            dockCenterRadiusDp = 8f,
            progressRadiusDp = 2f
        ),
        borders = LobbyBorderTokens(
            cardStrokeDp = 1f,
            cardBorderAlpha = 0.85f,
            inputStrokeDp = 1f,
            inputFocusedStrokeDp = 2f,
            dockStrokeDp = 1f,
            dockBorderAlpha = 0.85f,
            dialogStrokeDp = 1f,
            specularTopAlpha = 0.14f,
            specularBottomAlpha = 0.04f,
            subtleWashTopAlpha = 0.03f
        ),
        surfaces = LobbySurfaceTokens(
            translucentSurfaces = true,
            cardFillAlpha = 0.88f,
            elevatedFillAlpha = 0.94f,
            dockFillAlpha = 0.92f,
            sheetFillAlpha = 0.96f,
            dialogFillAlpha = 0.96f,
            scrimAlpha = 0.40f,
            ambientBackdropGlow = false,
            itemSpacingDp = 1f
        ),
        shadows = LobbyShadowTokens(
            cardElevationDp = 1f,
            buttonElevationDp = 1f,
            dockElevationDp = 8f,
            dialogElevationDp = 16f,
            sheetElevationDp = 12f
        ),
        dimensions = LobbyDimensionTokens(
            primaryButtonHeightDp = 44f,
            compactButtonHeightDp = 34f,
            inputMinHeightDp = 44f,
            progressHeightDp = 4f,
            switchWidthDp = 44f,
            switchHeightDp = 24f,
            dockCenterLiftDp = 0f
        ),
        typography = LobbyTypographyTokens(
            fontChoice = LobbyFontChoice.SYSTEM_SANS,
            scaleFactor = 0.98f,
            headingBoldness = 600,
            letterSpacingTightSp = -0.1f
        ),
        motion = LobbyMotionTokens(
            spatialDamping = 0.95f,
            spatialStiffness = 700f,
            fastSpatialStiffness = 1100f,
            slowSpatialStiffness = 460f,
            useTweenEffects = true,
            effectDurationMs = 140,
            pressScale = 0.985f,
            cornerMorphOnSelect = false
        ),
        components = LobbyComponentTokens(
            switchStyle = LobbySwitchStyle.FLUENT,
            spinnerStyle = LobbySpinnerStyle.FLUENT_RING,
            progressStyle = LobbyProgressStyle.FLUENT,
            dockStyle = LobbyDockStyle.FLUENT_DOCK,
            inputStyle = LobbyInputStyle.FLUENT_UNDERLINE,
            sliderStyle = LobbySliderStyle.FLUENT,
            chipStyle = LobbyChipStyle.FLUENT_OUTLINE
        )
    )

    val all: List<LobbyThemeDefinition> = listOf(Material3, AppleGlass, IosGlassmorphism, FluentUi)

    fun byFamily(family: LobbyDesignFamily): LobbyThemeDefinition = when (family) {
        LobbyDesignFamily.MATERIAL_3, LobbyDesignFamily.CUSTOM -> Material3
        LobbyDesignFamily.APPLE_GLASS -> AppleGlass
        LobbyDesignFamily.IOS_GLASSMORPHISM -> IosGlassmorphism
        LobbyDesignFamily.FLUENT_UI -> FluentUi
    }

    /** Maps legacy `LobbyThemePack` names (`OBSIDIAN`, `IOS_GLASS`) to canonical preset IDs. */
    fun migrateLegacyId(raw: String?): String = when (raw?.trim()?.uppercase()) {
        null, "", "OBSIDIAN", "MATERIAL3", "MATERIAL_3" -> ID_MATERIAL_3
        "IOS_GLASS", "APPLE_GLASS" -> ID_APPLE_GLASS
        "IOS_GLASSMORPHISM", "GLASSMORPHISM" -> ID_IOS_GLASSMORPHISM
        "FLUENT", "FLUENT_UI" -> ID_FLUENT_UI
        else -> raw.trim()
    }
}

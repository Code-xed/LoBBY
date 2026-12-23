package app.localbridge.shared.design

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * A four-seed color collection that derives complete light and dark [LobbyColorTokens].
 * The four seeds follow the same roles across every collection: the light-mode accent,
 * the dark-mode accent, the jewel/secondary accent, and the deep base tint.
 *
 * Colors are derived deterministically in sRGB so contrast stays predictable across
 * platforms, including iOS targets in `commonMain`.
 */
@Immutable
data class LobbyPaletteCollection(
    val id: String,
    val name: String,
    val subtitle: String,
    val lightSeed: Color,
    val darkSeed: Color,
    val jewelSeed: Color,
    val baseSeed: Color,
    val lightColors: LobbyColorTokens = deriveLightColors(lightSeed, jewelSeed, baseSeed),
    val darkColors: LobbyColorTokens = deriveDarkColors(darkSeed, jewelSeed, baseSeed)
)

/**
 * Curated LoBBY color collections. A collection can recolor any built-in or custom theme
 * without changing its design family, shapes, glass surfaces, motion, or component styles.
 * Contrast floors are covered by tests: text pairs >= 4.5:1 and outline pairs >= 3:1.
 */
object LobbyPaletteCollections {
    const val ID_THEME_DEFAULT = "theme_default"

    val Signal = LobbyPaletteCollection(
        id = "signal",
        name = "Lobby Signal",
        subtitle = "Mint signal on deep pine",
        lightSeed = Color(0xFF006B5B),
        darkSeed = Color(0xFF55F2D0),
        jewelSeed = Color(0xFF12B5A0),
        baseSeed = Color(0xFF07332D)
    )

    val Cobalt = LobbyPaletteCollection(
        id = "cobalt",
        name = "Cobalt",
        subtitle = "Electric blue on midnight",
        lightSeed = Color(0xFF1E4FD7),
        darkSeed = Color(0xFF8FB7FF),
        jewelSeed = Color(0xFF3F7BF2),
        baseSeed = Color(0xFF0D1F4D)
    )

    val Orchid = LobbyPaletteCollection(
        id = "orchid",
        name = "Orchid",
        subtitle = "Violet bloom over plum",
        lightSeed = Color(0xFF7326C9),
        darkSeed = Color(0xFFDFA9FF),
        jewelSeed = Color(0xFFA855F7),
        baseSeed = Color(0xFF2E1152)
    )

    val Crimson = LobbyPaletteCollection(
        id = "crimson",
        name = "Crimson",
        subtitle = "Rose and wine",
        lightSeed = Color(0xFFA51D48),
        darkSeed = Color(0xFFFF93AF),
        jewelSeed = Color(0xFFE24B73),
        baseSeed = Color(0xFF4A1024)
    )

    val Amber = LobbyPaletteCollection(
        id = "amber",
        name = "Amber",
        subtitle = "Warm honey on charcoal",
        lightSeed = Color(0xFF995000),
        darkSeed = Color(0xFFFFC57D),
        jewelSeed = Color(0xFFF28B2D),
        baseSeed = Color(0xFF3C1F08)
    )

    val Evergreen = LobbyPaletteCollection(
        id = "evergreen",
        name = "Evergreen",
        subtitle = "Leafy green on forest shade",
        lightSeed = Color(0xFF2E6E1E),
        darkSeed = Color(0xFFA6E073),
        jewelSeed = Color(0xFF5FAF3D),
        baseSeed = Color(0xFF17310F)
    )

    val Lagoon = LobbyPaletteCollection(
        id = "lagoon",
        name = "Lagoon",
        subtitle = "Tropical cyan on deep water",
        lightSeed = Color(0xFF006A80),
        darkSeed = Color(0xFF52E1F2),
        jewelSeed = Color(0xFF0DBCD5),
        baseSeed = Color(0xFF05333F)
    )

    val Terracotta = LobbyPaletteCollection(
        id = "terracotta",
        name = "Terracotta",
        subtitle = "Sun-baked clay and rose",
        lightSeed = Color(0xFFA13D20),
        darkSeed = Color(0xFFFFAC90),
        jewelSeed = Color(0xFFEF6F4F),
        baseSeed = Color(0xFF421A0F)
    )

    val all: List<LobbyPaletteCollection> = listOf(
        Signal,
        Cobalt,
        Orchid,
        Crimson,
        Amber,
        Evergreen,
        Lagoon,
        Terracotta
    )

    fun byId(id: String?): LobbyPaletteCollection? {
        val normalized = id?.trim()?.lowercase().orEmpty()
        if (normalized.isEmpty() || normalized == ID_THEME_DEFAULT) return null
        return all.firstOrNull { it.id == normalized }
    }

    fun normalizeId(id: String?): String = byId(id)?.id ?: ID_THEME_DEFAULT

    fun displayName(id: String?): String = byId(id)?.name ?: "Theme default"

    fun paletteColors(paletteId: String?, isDark: Boolean): LobbyColorTokens? =
        byId(paletteId)?.let { if (isDark) it.darkColors else it.lightColors }
}

/** Returns a copy of this theme with the selected palette colors, or the original for theme default. */
fun LobbyThemeDefinition.withPalette(paletteId: String?): LobbyThemeDefinition {
    val palette = LobbyPaletteCollections.byId(paletteId) ?: return this
    return copy(lightColors = palette.lightColors, darkColors = palette.darkColors)
}

private fun paletteInk(): Color = Color(0xFF081216)
private fun paletteWhite(): Color = Color(0xFFFFFFFF)

private fun mix(a: Color, b: Color, fraction: Float): Color = Color(
    red = a.red + (b.red - a.red) * fraction,
    green = a.green + (b.green - a.green) * fraction,
    blue = a.blue + (b.blue - a.blue) * fraction,
    alpha = 1f
)

private fun contrastRatio(a: Color, b: Color): Float {
    val first = a.luminance()
    val second = b.luminance()
    return (maxOf(first, second) + 0.05f) / (minOf(first, second) + 0.05f)
}

private fun bestForeground(background: Color): Color =
    if (contrastRatio(paletteInk(), background) >= contrastRatio(paletteWhite(), background)) {
        paletteInk()
    } else {
        paletteWhite()
    }

private fun deriveLightColors(
    lightSeed: Color,
    jewelSeed: Color,
    baseSeed: Color
): LobbyColorTokens {
    val background = mix(paletteWhite(), jewelSeed, 0.065f)
    val surface = mix(paletteWhite(), jewelSeed, 0.025f)
    val onBackground = mix(baseSeed, Color.Black, 0.12f)
    val surfaceVariant = mix(paletteWhite(), jewelSeed, 0.10f)
    val surfaceContainerHigh = mix(paletteWhite(), jewelSeed, 0.075f)
    val surfaceContainerHighest = mix(paletteWhite(), jewelSeed, 0.13f)
    val primary = lightSeed
    val secondary = jewelSeed
    val tertiary = mix(jewelSeed, baseSeed, 0.50f)
    val primaryContainer = mix(surface, primary, 0.16f)
    val secondaryContainer = mix(surface, secondary, 0.16f)
    val tertiaryContainer = mix(surface, tertiary, 0.16f)
    val error = Color(0xFFB42318)
    val success = Color(0xFF087F6D)
    val warning = Color(0xFF8A5A00)
    return LobbyColorTokens(
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onBackground,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = mix(baseSeed, paletteWhite(), 0.13f),
        surfaceContainerLow = surface,
        surfaceContainer = surface,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        primary = primary,
        onPrimary = bestForeground(primary),
        primaryContainer = primaryContainer,
        onPrimaryContainer = bestForeground(primaryContainer),
        secondary = secondary,
        onSecondary = bestForeground(secondary),
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = bestForeground(secondaryContainer),
        tertiary = tertiary,
        onTertiary = bestForeground(tertiary),
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = bestForeground(tertiaryContainer),
        outline = mix(paletteWhite(), baseSeed, 0.56f),
        error = error,
        onError = bestForeground(error),
        success = success,
        warning = warning,
        info = primary,
        outlineVariant = mix(surface, baseSeed, 0.20f),
        focusRing = primary,
        link = primary,
        inverseSurface = onBackground,
        inverseOnSurface = surface,
        skeleton = mix(surface, onBackground, 0.10f)
    )
}

private fun deriveDarkColors(
    darkSeed: Color,
    jewelSeed: Color,
    baseSeed: Color
): LobbyColorTokens {
    val background = mix(Color.Black, baseSeed, 0.47f)
    val surface = mix(baseSeed, Color.Black, 0.14f)
    val onBackground = mix(paletteWhite(), baseSeed, 0.07f)
    val surfaceVariant = mix(surface, darkSeed, 0.12f)
    val surfaceContainerLow = mix(surface, Color.Black, 0.08f)
    val surfaceContainerHigh = mix(surface, darkSeed, 0.08f)
    val surfaceContainerHighest = mix(surface, darkSeed, 0.15f)
    val primary = darkSeed
    val secondary = jewelSeed
    val tertiary = mix(jewelSeed, darkSeed, 0.35f)
    val primaryContainer = mix(surface, primary, 0.24f)
    val secondaryContainer = mix(surface, secondary, 0.24f)
    val tertiaryContainer = mix(surface, tertiary, 0.24f)
    val error = Color(0xFFFF8A9A)
    val success = Color(0xFF5EE6BA)
    val warning = Color(0xFFFFD27A)
    return LobbyColorTokens(
        background = background,
        onBackground = onBackground,
        surface = surface,
        onSurface = onBackground,
        surfaceVariant = surfaceVariant,
        onSurfaceVariant = mix(paletteWhite(), baseSeed, 0.30f),
        surfaceContainerLow = surfaceContainerLow,
        surfaceContainer = surface,
        surfaceContainerHigh = surfaceContainerHigh,
        surfaceContainerHighest = surfaceContainerHighest,
        primary = primary,
        onPrimary = bestForeground(primary),
        primaryContainer = primaryContainer,
        onPrimaryContainer = bestForeground(primaryContainer),
        secondary = secondary,
        onSecondary = bestForeground(secondary),
        secondaryContainer = secondaryContainer,
        onSecondaryContainer = bestForeground(secondaryContainer),
        tertiary = tertiary,
        onTertiary = bestForeground(tertiary),
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = bestForeground(tertiaryContainer),
        outline = mix(baseSeed, darkSeed, 0.68f),
        error = error,
        onError = bestForeground(error),
        success = success,
        warning = warning,
        info = primary,
        outlineVariant = mix(surface, darkSeed, 0.20f),
        focusRing = primary,
        link = primary,
        inverseSurface = onBackground,
        inverseOnSurface = surface,
        skeleton = mix(surface, onBackground, 0.12f)
    )
}

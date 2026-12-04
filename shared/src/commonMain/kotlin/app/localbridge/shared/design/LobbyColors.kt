package app.localbridge.shared.design

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/** User-selectable theme mode. */
enum class ThemeMode(val title: String, val subtitle: String) {
    SYSTEM("System", "Follow device appearance"),
    LIGHT("Light", "Clean daylight surfaces"),
    DARK("Dark", "Obsidian low-glare surfaces")
}

/** Tonal container + legible foreground pair derived from an accent hue. */
data class TonalPair(
    val container: Color,
    val content: Color
)

val ObsidianDarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFF5B7CFA),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF283A7A),
    onPrimaryContainer = Color(0xFFDCE4FF),
    secondary = Color(0xFF8C9EFF),
    onSecondary = Color(0xFF0E1638),
    secondaryContainer = Color(0xFF1F273B),
    onSecondaryContainer = Color(0xFFD2DBFA),
    tertiary = Color(0xFF4CD4A9),
    onTertiary = Color(0xFF03291D),
    tertiaryContainer = Color(0xFF14382F),
    onTertiaryContainer = Color(0xFFBDF5E1),
    background = Color(0xFF0B0D12),
    onBackground = Color(0xFFF1F4FA),
    surface = Color(0xFF131720),
    onSurface = Color(0xFFF1F4FA),
    surfaceVariant = Color(0xFF1E2433),
    onSurfaceVariant = Color(0xFF93A0B8),
    surfaceContainerLow = Color(0xFF131720),
    surfaceContainer = Color(0xFF191F2C),
    surfaceContainerHigh = Color(0xFF222A3A),
    outline = Color(0xFF1F2736),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF3D0609)
)

val ObsidianLightColors: ColorScheme = lightColorScheme(
    primary = Color(0xFF3F5FE0),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDCE4FF),
    onPrimaryContainer = Color(0xFF0E1D56),
    secondary = Color(0xFF56607A),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFDDE3F2),
    onSecondaryContainer = Color(0xFF161E30),
    tertiary = Color(0xFF0E9F6E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC8F7E5),
    onTertiaryContainer = Color(0xFF033825),
    background = Color(0xFFF6F7FB),
    onBackground = Color(0xFF111520),
    surface = Color(0xFFF6F7FB),
    onSurface = Color(0xFF111520),
    surfaceVariant = Color(0xFFE7EAF3),
    onSurfaceVariant = Color(0xFF4A5368),
    surfaceContainerLow = Color(0xFFEEF1F8),
    surfaceContainer = Color(0xFFE7EBF4),
    surfaceContainerHigh = Color(0xFFDFE4F0),
    surfaceContainerHighest = Color(0xFFD7DDEB),
    outline = Color(0xFFCCD2DF),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF)
)

/**
 * Derives an accessible tonal container and content pair from an arbitrary accent color,
 * blending with the active surface base when provided.
 */
fun tonal(
    accent: Color,
    dark: Boolean,
    surfaceBase: Color = if (dark) Color(0xFF191F2C) else Color.White,
    onSurfaceBase: Color = if (dark) Color.White else Color(0xFF111520)
): TonalPair = if (dark) {
    TonalPair(
        container = lerp(surfaceBase, accent, 0.24f),
        content = lerp(accent, onSurfaceBase, 0.68f)
    )
} else {
    TonalPair(
        container = lerp(surfaceBase, accent, 0.16f),
        content = lerp(accent, onSurfaceBase, 0.42f)
    )
}

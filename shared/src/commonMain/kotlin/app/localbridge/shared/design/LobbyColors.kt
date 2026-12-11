package app.localbridge.shared.design

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import kotlin.math.abs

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
    primary = Color(0xFF6B8BFF),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFF263B7A),
    onPrimaryContainer = Color(0xFFE0E8FF),
    secondary = Color(0xFF8CA4FF),
    onSecondary = Color(0xFF0E1638),
    secondaryContainer = Color(0xFF212B44),
    onSecondaryContainer = Color(0xFFD6E0FF),
    tertiary = Color(0xFF3EDAA8),
    onTertiary = Color(0xFF03291D),
    tertiaryContainer = Color(0xFF14382F),
    onTertiaryContainer = Color(0xFFBDF5E1),
    background = Color(0xFF0A0D14),
    onBackground = Color(0xFFF3F6FC),
    surface = Color(0xFF121621),
    onSurface = Color(0xFFF3F6FC),
    surfaceVariant = Color(0xFF1E2536),
    onSurfaceVariant = Color(0xFF9BA8C4),
    surfaceContainerLow = Color(0xFF161B28),
    surfaceContainer = Color(0xFF1B2232),
    surfaceContainerHigh = Color(0xFF232C40),
    surfaceContainerHighest = Color(0xFF2B364E),
    outline = Color(0xFF2C364E),
    outlineVariant = Color(0xFF21293C),
    error = Color(0xFFFF6B6B),
    onError = Color(0xFF3D0609)
)

val ObsidianLightColors: ColorScheme = lightColorScheme(
    primary = Color(0xFF3B63F5),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFDFE7FF),
    onPrimaryContainer = Color(0xFF0E2163),
    secondary = Color(0xFF566382),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE4E9F6),
    onSecondaryContainer = Color(0xFF182138),
    tertiary = Color(0xFF0E9F6E),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC8F7E5),
    onTertiaryContainer = Color(0xFF033825),
    background = Color(0xFFEEF2F9),
    onBackground = Color(0xFF101522),
    surface = Color(0xFFF7F9FD),
    onSurface = Color(0xFF101522),
    surfaceVariant = Color(0xFFE6EBF5),
    onSurfaceVariant = Color(0xFF4F5972),
    surfaceContainerLow = Color(0xFFFAFBFD),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFF2F5FC),
    surfaceContainerHighest = Color(0xFFE7ECF7),
    outline = Color(0xFFD0D9EC),
    outlineVariant = Color(0xFFE2E8F5),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF)
)

private fun rgbToHsl(color: Color): FloatArray {
    val r = color.red
    val g = color.green
    val b = color.blue
    val maxC = maxOf(r, g, b)
    val minC = minOf(r, g, b)
    val delta = maxC - minC
    val l = (maxC + minC) / 2f
    val s = if (delta == 0f) 0f else delta / (1f - abs(2f * l - 1f))
    val h = when {
        delta == 0f -> 0f
        maxC == r -> 60f * (((g - b) / delta) % 6f)
        maxC == g -> 60f * (((b - r) / delta) + 2f)
        else -> 60f * (((r - g) / delta) + 4f)
    }.let { if (it < 0f) it + 360f else it }
    return floatArrayOf(h, s.coerceIn(0f, 1f), l.coerceIn(0f, 1f))
}

/**
 * Derives a vibrant HSL tonal container and foreground pair from an accent hue
 * so category tiles and icon chips stay saturated without washing out.
 */
fun tonal(
    accent: Color,
    dark: Boolean,
    surfaceBase: Color = if (dark) Color(0xFF191F2C) else Color.White,
    onSurfaceBase: Color = if (dark) Color.White else Color(0xFF111520)
): TonalPair {
    val (h, s, _) = rgbToHsl(accent)
    return if (dark) {
        TonalPair(
            container = Color.hsl(
                hue = h,
                saturation = (s * 0.80f).coerceIn(0.45f, 0.85f),
                lightness = 0.27f
            ),
            content = Color.hsl(
                hue = h,
                saturation = s.coerceAtMost(0.88f),
                lightness = 0.86f
            )
        )
    } else {
        TonalPair(
            container = Color.hsl(
                hue = h,
                saturation = (s * 0.78f).coerceIn(0.45f, 0.82f),
                lightness = 0.83f
            ),
            content = Color.hsl(
                hue = h,
                saturation = s.coerceAtMost(0.88f),
                lightness = 0.26f
            )
        )
    }
}

package app.localbridge.shared.design

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp

/**
 * Standardized extensible theme pack registry so multiple full-system
 * visual themes (surfaces, specular borders, spinners, progress bars, and
 * motion curves) can be installed and switched uniformly across LoBBY.
 */
enum class LobbyThemePack(val id: String, val title: String, val subtitle: String) {
    OBSIDIAN(
        id = "obsidian",
        title = "Obsidian Material",
        subtitle = "Expressive tonal surfaces, springs, and organic blobs"
    ),
    IOS_GLASS(
        id = "ios_glass",
        title = "iOS Frosted Glass",
        subtitle = "Translucent frosted glass, specular edges, Cupertino spinner & fluid motion"
    )
}

@Immutable
data class LobbyThemeSpec(
    val pack: LobbyThemePack,
    val isDark: Boolean,
    val isGlass: Boolean,
    val cardFillAlpha: Float,
    val elevatedFillAlpha: Float,
    val dockFillAlpha: Float,
    val sheetFillAlpha: Float,
    val specularBorderTop: Color,
    val specularBorderBottom: Color,
    val specularWashTop: Color,
    val specularWashBottom: Color,
    val glassStrokeWidthDp: Float,
    val useCupertinoSpinner: Boolean,
    val useCupertinoProgress: Boolean
)

val LocalLobbyThemeSpec = compositionLocalOf {
    LobbyThemeRegistry.resolveSpec(LobbyThemePack.OBSIDIAN, isDark = true)
}

val IosGlassDarkColors: ColorScheme = darkColorScheme(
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
    background = Color(0xFF060913),
    onBackground = Color(0xFFF5F7FC),
    surface = Color(0xFF0B101E),
    onSurface = Color(0xFFF5F7FC),
    surfaceVariant = Color(0xFF202A42),
    onSurfaceVariant = Color(0xFFA7B4CE),
    surfaceContainerLow = Color(0xFF121A2C),
    surfaceContainer = Color(0xFF182238),
    surfaceContainerHigh = Color(0xFF222E49),
    surfaceContainerHighest = Color(0xFF2B3958),
    outline = Color(0xFF47577A),
    error = Color(0xFFFF453A),
    onError = Color(0xFFFFFFFF)
)

val IosGlassLightColors: ColorScheme = lightColorScheme(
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
    background = Color(0xFFEAF0FA),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF2F6FC),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFDCE5F4),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLow = Color(0xFFF7FAFF),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFE9F0FA),
    surfaceContainerHighest = Color(0xFFDCE5F4),
    outline = Color(0xFFC4D1E6),
    error = Color(0xFFFF3B30),
    onError = Color(0xFFFFFFFF)
)

object LobbyThemeRegistry {
    fun resolveColorScheme(
        pack: LobbyThemePack,
        isDark: Boolean,
        dynamicScheme: ColorScheme?
    ): ColorScheme {
        if (dynamicScheme != null) return dynamicScheme
        return when (pack) {
            LobbyThemePack.OBSIDIAN -> if (isDark) ObsidianDarkColors else ObsidianLightColors
            LobbyThemePack.IOS_GLASS -> if (isDark) IosGlassDarkColors else IosGlassLightColors
        }
    }

    fun resolveSpec(pack: LobbyThemePack, isDark: Boolean): LobbyThemeSpec = when (pack) {
        LobbyThemePack.OBSIDIAN -> LobbyThemeSpec(
            pack = pack,
            isDark = isDark,
            isGlass = false,
            cardFillAlpha = 1f,
            elevatedFillAlpha = 1f,
            dockFillAlpha = 0.86f,
            sheetFillAlpha = 1f,
            specularBorderTop = Color.Transparent,
            specularBorderBottom = Color.Transparent,
            specularWashTop = Color.Transparent,
            specularWashBottom = Color.Transparent,
            glassStrokeWidthDp = 0f,
            useCupertinoSpinner = false,
            useCupertinoProgress = false
        )
        LobbyThemePack.IOS_GLASS -> if (isDark) {
            LobbyThemeSpec(
                pack = pack,
                isDark = true,
                isGlass = true,
                cardFillAlpha = 0.48f,
                elevatedFillAlpha = 0.62f,
                dockFillAlpha = 0.56f,
                sheetFillAlpha = 0.80f,
                specularBorderTop = Color.White.copy(alpha = 0.28f),
                specularBorderBottom = Color.White.copy(alpha = 0.05f),
                specularWashTop = Color.White.copy(alpha = 0.11f),
                specularWashBottom = Color.White.copy(alpha = 0.01f),
                glassStrokeWidthDp = 0.85f,
                useCupertinoSpinner = true,
                useCupertinoProgress = true
            )
        } else {
            LobbyThemeSpec(
                pack = pack,
                isDark = false,
                isGlass = true,
                cardFillAlpha = 0.62f,
                elevatedFillAlpha = 0.76f,
                dockFillAlpha = 0.68f,
                sheetFillAlpha = 0.88f,
                specularBorderTop = Color.White.copy(alpha = 0.85f),
                specularBorderBottom = Color(0xFF94A3B8).copy(alpha = 0.20f),
                specularWashTop = Color.White.copy(alpha = 0.50f),
                specularWashBottom = Color.White.copy(alpha = 0.14f),
                glassStrokeWidthDp = 0.9f,
                useCupertinoSpinner = true,
                useCupertinoProgress = true
            )
        }
    }
}

/**
 * Applies either a flat Material tonal background (Obsidian) or an authentic iOS frosted-glass
 * surface (translucent base + top-to-bottom specular wash + 1px hairline specular gradient border).
 */
fun Modifier.lobbyGlassSurface(
    shape: Shape,
    spec: LobbyThemeSpec,
    baseColor: Color,
    fillAlpha: Float = spec.cardFillAlpha
): Modifier {
    if (!spec.isGlass) {
        return this.background(baseColor, shape)
    }
    return this
        .background(baseColor.copy(alpha = fillAlpha), shape)
        .background(
            brush = Brush.verticalGradient(
                colors = listOf(spec.specularWashTop, spec.specularWashBottom)
            ),
            shape = shape
        )
        .border(
            border = BorderStroke(
                width = spec.glassStrokeWidthDp.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(spec.specularBorderTop, spec.specularBorderBottom)
                )
            ),
            shape = shape
        )
}

/**
 * Root backdrop rendered behind UI surfaces when [LobbyThemePack.IOS_GLASS] is active,
 * giving translucent frosted glass cards depth and color refraction.
 */
@Composable
fun LobbyThemeBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val spec = LocalLobbyThemeSpec.current
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val bg = MaterialTheme.colorScheme.background

    Box(modifier = modifier.fillMaxSize().background(bg)) {
        if (spec.isGlass) {
            Canvas(Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primary.copy(alpha = if (spec.isDark) 0.24f else 0.18f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.16f, h * 0.12f),
                        radius = size.maxDimension * 0.52f
                    ),
                    radius = size.maxDimension * 0.52f,
                    center = Offset(w * 0.16f, h * 0.12f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            secondary.copy(alpha = if (spec.isDark) 0.20f else 0.16f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.88f, h * 0.34f),
                        radius = size.maxDimension * 0.46f
                    ),
                    radius = size.maxDimension * 0.46f,
                    center = Offset(w * 0.88f, h * 0.34f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            tertiary.copy(alpha = if (spec.isDark) 0.16f else 0.13f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.32f, h * 0.86f),
                        radius = size.maxDimension * 0.48f
                    ),
                    radius = size.maxDimension * 0.48f,
                    center = Offset(w * 0.32f, h * 0.86f)
                )
            }
        }
        content()
    }
}

package app.localbridge.shared.design

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset

@Composable
actual fun rememberPlatformIsDebugBuild(): Boolean = false

@Composable
actual fun rememberPlatformDynamicScheme(dark: Boolean): ColorScheme? = null

@Composable
actual fun PlatformSystemBarsSync(dark: Boolean) = Unit

@Composable
actual fun ThemeRevealHost(
    themeKey: Any,
    triggerOffset: Offset?,
    animationMode: AnimationMode,
    content: @Composable () -> Unit
) {
    val spec = if (animationMode == AnimationMode.FULL) tween<Float>(200) else snap()
    Crossfade(targetState = themeKey, animationSpec = spec, label = "desktopThemeReveal") {
        content()
    }
}

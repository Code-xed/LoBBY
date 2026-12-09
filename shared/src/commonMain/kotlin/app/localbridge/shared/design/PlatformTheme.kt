package app.localbridge.shared.design

import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Offset

/** Returns a platform dynamic ColorScheme (Material You on Android 12+), or null. */
@Composable
expect fun rememberPlatformDynamicScheme(dark: Boolean): ColorScheme?

/** Syncs platform system bar icon appearance with the resolved light/dark theme. */
@Composable
expect fun PlatformSystemBarsSync(dark: Boolean)

/** Returns true when running in a debuggable build (used to gate developer/UI testing tools). */
@Composable
expect fun rememberPlatformIsDebugBuild(): Boolean

/**
 * Animates theme changes: circular reveal from [triggerOffset] on Android,
 * 200 ms crossfade on desktop/iOS, or instant when [animationMode] != FULL.
 */
@Composable
expect fun ThemeRevealHost(
    themeKey: Any,
    triggerOffset: Offset?,
    animationMode: AnimationMode,
    content: @Composable () -> Unit
)

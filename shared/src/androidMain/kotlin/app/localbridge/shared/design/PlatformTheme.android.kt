package app.localbridge.shared.design

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import kotlin.math.hypot

@Composable
actual fun rememberPlatformIsDebugBuild(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }
}

@Composable
actual fun rememberPlatformDynamicScheme(dark: Boolean): ColorScheme? {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
    val context = LocalContext.current
    return remember(context, dark) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
}

@Composable
actual fun PlatformSystemBarsSync(dark: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = remember(view) { view.context.findActivity()?.window } ?: return
    SideEffect {
        val controller = WindowCompat.getInsetsController(window, view)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

@Composable
actual fun ThemeRevealHost(
    themeKey: Any,
    triggerOffset: Offset?,
    animationMode: AnimationMode,
    content: @Composable () -> Unit
) {
    val view = LocalView.current
    val motion = LocalLobbyMotion.current
    var previousThemeKey by remember { mutableStateOf(themeKey) }
    var snapshot by remember { mutableStateOf<ImageBitmap?>(null) }
    val progress = remember { Animatable(1f) }

    if (previousThemeKey != themeKey) {
        if (animationMode == AnimationMode.FULL && view.width > 0 && view.height > 0) {
            snapshot = runCatching {
                val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                val canvas = AndroidCanvas(bmp)
                view.draw(canvas)
                bmp.asImageBitmap()
            }.getOrNull()
        }
        previousThemeKey = themeKey
    }

    LaunchedEffect(themeKey, snapshot) {
        val currentSnapshot = snapshot ?: return@LaunchedEffect
        if (animationMode != AnimationMode.FULL) {
            snapshot = null
            return@LaunchedEffect
        }
        progress.snapTo(0f)
        progress.animateTo(1f, animationSpec = motion.slowEffects)
        if (snapshot === currentSnapshot) {
            snapshot = null
        }
    }

    Box(Modifier.fillMaxSize()) {
        content()
        val overlay = snapshot
        if (overlay != null) {
            Canvas(Modifier.fillMaxSize()) {
                val center = triggerOffset ?: Offset(size.width / 2f, size.height / 2f)
                val maxRadius = hypot(size.width, size.height) * 1.05f
                val holeRadius = maxRadius * progress.value.coerceIn(0f, 1f)
                if (holeRadius <= 1f) {
                    drawImage(overlay)
                } else {
                    val outer = Path().apply { addRect(Rect(0f, 0f, size.width, size.height)) }
                    val inner = Path().apply {
                        addOval(
                            Rect(
                                left = center.x - holeRadius,
                                top = center.y - holeRadius,
                                right = center.x + holeRadius,
                                bottom = center.y + holeRadius
                            )
                        )
                    }
                    val mask = Path().apply { op(outer, inner, PathOperation.Difference) }
                    clipPath(mask) {
                        drawImage(overlay)
                    }
                }
            }
        }
    }
}

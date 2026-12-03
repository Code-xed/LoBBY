package app.localbridge.shared.design

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp

/** User-selectable animation level across all LoBBY surfaces. */
enum class AnimationMode(val title: String, val subtitle: String) {
    FULL("Full", "Expressive springs, radar rings, and droplet physics"),
    REDUCED("Reduced", "Gentle fades without scale, travel, or ambient loops"),
    OFF("Off", "Instant transitions with no motion")
}

data class MotionOptions(
    val fxAmbient: Boolean = true,
    val fxDroplet: Boolean = true,
    val fxThemeReveal: Boolean = true
)

val LocalMotionOptions = compositionLocalOf { MotionOptions() }

/**
 * Role-based motion tokens modeled after M3 Expressive spatial vs. effects specs.
 */
data class LobbyMotion(
    val fastSpatial: FiniteAnimationSpec<Float>,
    val defaultSpatial: FiniteAnimationSpec<Float>,
    val slowSpatial: FiniteAnimationSpec<Float>,
    val fastSpatialDp: FiniteAnimationSpec<Dp>,
    val defaultSpatialDp: FiniteAnimationSpec<Dp>,
    val fastEffects: FiniteAnimationSpec<Float>,
    val defaultEffects: FiniteAnimationSpec<Float>,
    val slowEffects: FiniteAnimationSpec<Float>,
    val defaultEffectsColor: FiniteAnimationSpec<Color>
) {
    companion object {
        val Full = LobbyMotion(
            fastSpatial = spring(dampingRatio = 0.6f, stiffness = 800f),
            defaultSpatial = spring(dampingRatio = 0.8f, stiffness = 380f),
            slowSpatial = spring(dampingRatio = 0.8f, stiffness = 200f),
            fastSpatialDp = spring(dampingRatio = 0.6f, stiffness = 800f),
            defaultSpatialDp = spring(dampingRatio = 0.8f, stiffness = 380f),
            fastEffects = spring(dampingRatio = 1.0f, stiffness = 3800f),
            defaultEffects = spring(dampingRatio = 1.0f, stiffness = 1600f),
            slowEffects = spring(dampingRatio = 1.0f, stiffness = 800f),
            defaultEffectsColor = spring(dampingRatio = 1.0f, stiffness = 1600f)
        )

        val Reduced = LobbyMotion(
            fastSpatial = snap(),
            defaultSpatial = snap(),
            slowSpatial = snap(),
            fastSpatialDp = snap(),
            defaultSpatialDp = snap(),
            fastEffects = tween(durationMillis = 120),
            defaultEffects = tween(durationMillis = 160),
            slowEffects = tween(durationMillis = 220),
            defaultEffectsColor = tween(durationMillis = 160)
        )

        val Off = LobbyMotion(
            fastSpatial = snap(),
            defaultSpatial = snap(),
            slowSpatial = snap(),
            fastSpatialDp = snap(),
            defaultSpatialDp = snap(),
            fastEffects = snap(),
            defaultEffects = snap(),
            slowEffects = snap(),
            defaultEffectsColor = snap()
        )

        fun forMode(mode: AnimationMode): LobbyMotion = when (mode) {
            AnimationMode.FULL -> Full
            AnimationMode.REDUCED -> Reduced
            AnimationMode.OFF -> Off
        }

        val IosGlass = LobbyMotion(
            fastSpatial = spring(dampingRatio = 0.85f, stiffness = 640f),
            defaultSpatial = spring(dampingRatio = 0.86f, stiffness = 420f),
            slowSpatial = spring(dampingRatio = 0.90f, stiffness = 240f),
            fastSpatialDp = spring(dampingRatio = 0.85f, stiffness = 640f),
            defaultSpatialDp = spring(dampingRatio = 0.86f, stiffness = 420f),
            fastEffects = tween(durationMillis = 150),
            defaultEffects = tween(durationMillis = 240),
            slowEffects = tween(durationMillis = 340),
            defaultEffectsColor = tween(durationMillis = 220)
        )

        fun forPack(pack: LobbyThemePack, mode: AnimationMode): LobbyMotion = when (mode) {
            AnimationMode.FULL -> if (pack == LobbyThemePack.IOS_GLASS) IosGlass else Full
            AnimationMode.REDUCED -> Reduced
            AnimationMode.OFF -> Off
        }

        /** Builds role-based [LobbyMotion] animation specs dynamically from theme motion tokens. */
        fun forDefinition(definition: LobbyThemeDefinition, mode: AnimationMode): LobbyMotion = when (mode) {
            AnimationMode.REDUCED -> Reduced
            AnimationMode.OFF -> Off
            AnimationMode.FULL -> {
                val m = definition.motion
                val damping = m.spatialDamping.coerceIn(0.4f, 1.2f)
                val fastEff: FiniteAnimationSpec<Float> = if (m.useTweenEffects) {
                    tween(durationMillis = (m.effectDurationMs * 0.7f).toInt().coerceIn(60, 400))
                } else {
                    spring(dampingRatio = 1.0f, stiffness = 3800f)
                }
                val defaultEff: FiniteAnimationSpec<Float> = if (m.useTweenEffects) {
                    tween(durationMillis = m.effectDurationMs.coerceIn(80, 600))
                } else {
                    spring(dampingRatio = 1.0f, stiffness = 1600f)
                }
                val slowEff: FiniteAnimationSpec<Float> = if (m.useTweenEffects) {
                    tween(durationMillis = (m.effectDurationMs * 1.45f).toInt().coerceIn(120, 800))
                } else {
                    spring(dampingRatio = 1.0f, stiffness = 800f)
                }
                val colorEff: FiniteAnimationSpec<Color> = if (m.useTweenEffects) {
                    tween(durationMillis = m.effectDurationMs.coerceIn(80, 500))
                } else {
                    spring(dampingRatio = 1.0f, stiffness = 1600f)
                }
                LobbyMotion(
                    fastSpatial = spring(dampingRatio = damping, stiffness = m.fastSpatialStiffness.coerceIn(200f, 1600f)),
                    defaultSpatial = spring(dampingRatio = damping, stiffness = m.spatialStiffness.coerceIn(150f, 1200f)),
                    slowSpatial = spring(dampingRatio = damping, stiffness = m.slowSpatialStiffness.coerceIn(100f, 800f)),
                    fastSpatialDp = spring(dampingRatio = damping, stiffness = m.fastSpatialStiffness.coerceIn(200f, 1600f)),
                    defaultSpatialDp = spring(dampingRatio = damping, stiffness = m.spatialStiffness.coerceIn(150f, 1200f)),
                    fastEffects = fastEff,
                    defaultEffects = defaultEff,
                    slowEffects = slowEff,
                    defaultEffectsColor = colorEff
                )
            }
        }
    }
}

val LocalAnimationMode = compositionLocalOf { AnimationMode.FULL }
val LocalLobbyMotion = compositionLocalOf { LobbyMotion.Full }
val LocalAppActive = compositionLocalOf { true }

/** Helper to pick a snap spec when animations are off or reduced for spatial movement. */
fun <T> AnimationSpec<T>.orSnap(enabled: Boolean): AnimationSpec<T> =
    if (enabled) this else snap()

/**
 * Shared frame clock in seconds for draw-phase ambient animations (radar rings,
 * idle pond breathing, wavy progress). Pauses when inactive or when mode != FULL.
 */
@Composable
fun rememberLobbyClock(): State<Float> {
    val active = LocalAppActive.current
    val mode = LocalAnimationMode.current
    val elapsed = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(active, mode) {
        if (!active || mode != AnimationMode.FULL) return@LaunchedEffect
        var lastNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                if (lastNanos != 0L) {
                    val deltaSeconds = ((frameNanos - lastNanos).coerceAtLeast(0L)) / 1_000_000_000f
                    elapsed.floatValue += deltaSeconds.coerceAtMost(0.1f)
                }
                lastNanos = frameNanos
            }
        }
    }
    return elapsed
}

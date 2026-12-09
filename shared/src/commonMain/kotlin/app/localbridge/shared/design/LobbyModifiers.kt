package app.localbridge.shared.design

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.localbridge.shared.feedback.LocalFeedback
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Spring-driven press squash (`0.96f` scale) with clip and Material ripple,
 * honoring [LocalAnimationMode] and [LocalLobbyMotion].
 */
fun Modifier.lobbyPressable(
    shape: Shape? = null,
    enabled: Boolean = true,
    onClick: () -> Unit
): Modifier = composed {
    val mode = LocalAnimationMode.current
    val motion = LocalLobbyMotion.current
    val spec = LocalLobbyThemeSpec.current
    val feedback = LocalFeedback.current
    val currentOnClick by rememberUpdatedState(onClick)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val effectiveShape = shape ?: RoundedCornerShape(spec.shapes.cardRadiusDp.dp)

    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled && mode == AnimationMode.FULL) spec.motion.pressScale else 1f,
        animationSpec = motion.fastSpatial,
        label = "lobbyPressScale"
    )

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clip(effectiveShape)
        .clickable(
            interactionSource = interactionSource,
            indication = LocalIndication.current,
            enabled = enabled,
            onClick = {
                feedback.selection()
                currentOnClick()
            }
        )
}

/**
 * Staggered entrance reveal for the first 9 items (`index in 0..8`) using
 * `slowSpatial` spring and 45 ms stagger, played once per [key].
 */
fun Modifier.lobbyReveal(
    index: Int,
    key: Any? = Unit
): Modifier = composed {
    val mode = LocalAnimationMode.current
    val motion = LocalLobbyMotion.current

    if (index > 8 || mode != AnimationMode.FULL) {
        return@composed this
    }

    var revealed by rememberSaveable(key, index) { mutableStateOf(false) }
    val alpha = remember { Animatable(if (revealed) 1f else 0f) }
    val offsetY = remember { Animatable(if (revealed) 0f else 1f) }

    LaunchedEffect(key, index) {
        if (revealed) {
            alpha.snapTo(1f)
            offsetY.snapTo(0f)
            return@LaunchedEffect
        }
        delay(index * 45L)
        launch { alpha.animateTo(1f, motion.defaultEffects) }
        launch { offsetY.animateTo(0f, motion.slowSpatial) }
        revealed = true
    }

    this.graphicsLayer {
        this.alpha = alpha.value
        translationY = offsetY.value * 28.dp.toPx()
    }
}

/**
 * Animates corner radius between resting/selected/pressed states using `fastSpatialDp`.
 */
@Composable
fun rememberLobbyCornerRadius(
    baseRadius: Dp,
    pressed: Boolean,
    selected: Boolean,
    pressedDelta: Dp = (-7).dp,
    selectedDelta: Dp = 4.dp,
    minRadius: Dp = 12.dp
): Dp {
    val mode = LocalAnimationMode.current
    val motion = LocalLobbyMotion.current
    val target = when {
        mode == AnimationMode.OFF -> if (selected) baseRadius + selectedDelta else baseRadius
        pressed -> (baseRadius + pressedDelta).coerceAtLeast(minRadius)
        selected -> baseRadius + selectedDelta
        else -> baseRadius
    }
    val animated by animateDpAsState(
        targetValue = target,
        animationSpec = motion.fastSpatialDp,
        label = "lobbyCornerMorph"
    )
    return animated
}

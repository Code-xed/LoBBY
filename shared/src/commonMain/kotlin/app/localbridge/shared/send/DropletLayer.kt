package app.localbridge.shared.send

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LocalAnimationMode
import app.localbridge.shared.design.LocalMotionOptions
import app.localbridge.shared.feedback.FeedbackPort
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.feedback.NoOpFeedbackPort
import app.localbridge.shared.feedback.SoundEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * Tracks root-space centers for named UI anchors so [DropletLayer] can animate
 * between composables on the same screen or across route transitions.
 */
@Stable
class AnchorRegistry {
    private val centers = mutableStateMapOf<Any, Offset>()

    fun update(key: Any, center: Offset) {
        centers[key] = center
    }

    fun get(key: Any): Offset? = centers[key]
}

val LocalAnchorRegistry = compositionLocalOf<AnchorRegistry?> { null }
val LocalDropletController = compositionLocalOf<DropletController?> { null }

fun Modifier.lobbyAnchor(key: Any): Modifier = composed {
    val registry = LocalAnchorRegistry.current
    if (registry == null) {
        this
    } else {
        this.onGloballyPositioned { coords ->
            registry.update(key, coords.boundsInRoot().center)
        }
    }
}

enum class DropletStage {
    IDLE,
    FORMING,
    DETACHING,
    TRAVELING,
    IMPACT,
    CONNECTING,
    FAILED,
    CANCELLED
}

@Stable
class DropletController(
    private val scope: CoroutineScope,
    private val registry: AnchorRegistry,
    private val feedback: FeedbackPort = NoOpFeedbackPort
) {
    var stage by mutableStateOf(DropletStage.IDLE)
        private set

    val formProgress = Animatable(0f)
    val travelProgress = Animatable(0f)
    val impactProgress = Animatable(0f)
    val ripple0 = Animatable(0f)
    val ripple1 = Animatable(0f)
    val ripple2 = Animatable(0f)
    val fractureProgress = Animatable(0f)

    var sourcePos by mutableStateOf(Offset.Zero)
        private set
    var targetPos by mutableStateOf(Offset.Zero)
        private set
    var phaseSeed by mutableStateOf(0f)
        private set

    private var activeJob: Job? = null
    var fullDropletEnabled: Boolean = true

    fun launch(
        sourceKey: Any,
        targetKey: Any,
        seedKey: String,
        mode: AnimationMode
    ) {
        val resolvedMode = if (mode == AnimationMode.FULL && !fullDropletEnabled) AnimationMode.REDUCED else mode
        activeJob?.cancel()
        val s = registry.get(sourceKey)
        val t = registry.get(targetKey)
        if (s == null || t == null || resolvedMode == AnimationMode.OFF) {
            stage = DropletStage.IDLE
            return
        }
        sourcePos = s
        targetPos = t
        phaseSeed = (abs(seedKey.hashCode()) % 360) * (PI.toFloat() / 180f)

        activeJob = scope.launch {
            formProgress.snapTo(0f)
            travelProgress.snapTo(0f)
            impactProgress.snapTo(0f)
            ripple0.snapTo(0f)
            ripple1.snapTo(0f)
            ripple2.snapTo(0f)
            fractureProgress.snapTo(0f)

            if (resolvedMode == AnimationMode.REDUCED) {
                stage = DropletStage.IMPACT
                impactProgress.animateTo(1f, tween(200))
                stage = DropletStage.IDLE
                return@launch
            }

            // P1: Form (0..260 ms)
            stage = DropletStage.FORMING
            feedback.playSound(SoundEvent.DROP_FORM)
            formProgress.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 900f))

            // P2: Detach (80 ms)
            stage = DropletStage.DETACHING
            delay(80L)

            // P3: Travel
            stage = DropletStage.TRAVELING
            val dist = hypot(t.x - s.x, t.y - s.y)
            val travelMs = (420f + 0.15f * dist).toInt().coerceIn(480, 800)
            travelProgress.animateTo(1f, tween(durationMillis = travelMs, easing = LinearEasing))

            // P4 & P5: Impact + Wobbly Ripples
            stage = DropletStage.IMPACT
            feedback.playHaptic(HapticEvent.MEDIUM)
            feedback.playSound(SoundEvent.DROP_IMPACT)
            launch { impactProgress.animateTo(1f, tween(140, easing = FastOutSlowInEasing)) }
            launch { ripple0.animateTo(1f, tween(820, easing = FastOutSlowInEasing)) }
            launch {
                delay(130L)
                ripple1.animateTo(1f, tween(820, easing = FastOutSlowInEasing))
            }
            launch {
                delay(260L)
                ripple2.animateTo(1f, tween(820, easing = FastOutSlowInEasing))
            }
            delay(1080L)
            stage = DropletStage.CONNECTING
            delay(200L)
            stage = DropletStage.IDLE
        }
    }

    fun fail() {
        activeJob?.cancel()
        feedback.playHaptic(HapticEvent.ERROR)
        feedback.playSound(SoundEvent.ERROR)
        activeJob = scope.launch {
            stage = DropletStage.FAILED
            fractureProgress.snapTo(0f)
            fractureProgress.animateTo(1f, tween(450, easing = FastOutSlowInEasing))
            stage = DropletStage.IDLE
        }
    }

    fun cancel() {
        activeJob?.cancel()
        feedback.playHaptic(HapticEvent.LIGHT)
        stage = DropletStage.CANCELLED
        activeJob = scope.launch {
            delay(160L)
            stage = DropletStage.IDLE
        }
    }
}

/**
 * Root-level overlay hosting [AnchorRegistry], [DropletController], and the draw-phase
 * water-droplet + wobbly-ripple Canvas (C11 / A-08).
 */
@Composable
fun DropletLayer(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val registry = remember { AnchorRegistry() }
    val scope = rememberCoroutineScope()
    val feedback = LocalFeedback.current
    val motionOptions = LocalMotionOptions.current
    val controller = remember(scope, registry, feedback) { DropletController(scope, registry, feedback) }
    controller.fullDropletEnabled = motionOptions.fxDroplet
    val primary = MaterialTheme.colorScheme.primary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val errorColor = MaterialTheme.colorScheme.error
    val reusablePath = remember { Path() }

    CompositionLocalProvider(
        LocalAnchorRegistry provides registry,
        LocalDropletController provides controller
    ) {
        Box(modifier = modifier.fillMaxSize()) {
            content()
            if (controller.stage != DropletStage.IDLE) {
                Canvas(Modifier.fillMaxSize()) {
                    val s = controller.sourcePos
                    val t = controller.targetPos
                    val dx = t.x - s.x
                    val dy = t.y - s.y
                    val dist = hypot(dx, dy).coerceAtLeast(1f)
                    val nx = -dy / dist
                    val ny = dx / dist
                    val lift = min(0.35f * dist, 140.dp.toPx()).coerceAtLeast(40.dp.toPx())
                    val control = Offset((s.x + t.x) / 2f + nx * lift, (s.y + t.y) / 2f - abs(ny) * lift)

                    when (controller.stage) {
                        DropletStage.FORMING, DropletStage.DETACHING -> {
                            val r = 14.dp.toPx() * controller.formProgress.value
                            drawCircle(color = primary, radius = r, center = s)
                            drawCircle(
                                color = Color.White.copy(alpha = 0.35f),
                                radius = r * 0.35f,
                                center = Offset(s.x - r * 0.25f, s.y - r * 0.25f)
                            )
                        }
                        DropletStage.TRAVELING -> {
                            val rawT = controller.travelProgress.value
                            val u = 0.65f * rawT * rawT + 0.35f * rawT
                            val pos = quadBezier(s, control, t, u)
                            val radius = 14.dp.toPx() - 3.dp.toPx() * u

                            // Trail dots (L3)
                            listOf(0.04f to 0.5f, 0.08f to 0.3f, 0.12f to 0.15f).forEach { (dt, alpha) ->
                                val tu = (u - dt).coerceAtLeast(0f)
                                val trailPos = quadBezier(s, control, t, tu)
                                drawCircle(color = primary.copy(alpha = alpha), radius = radius * 0.45f, center = trailPos)
                            }
                            drawCircle(color = primary, radius = radius, center = pos)
                            drawCircle(
                                color = Color.White.copy(alpha = 0.35f),
                                radius = radius * 0.35f,
                                center = Offset(pos.x - radius * 0.25f, pos.y - radius * 0.25f)
                            )
                        }
                        DropletStage.IMPACT, DropletStage.CONNECTING -> {
                            val imp = controller.impactProgress.value
                            // L0 water wash
                            drawCircle(
                                brush = Brush.radialGradient(
                                    colors = listOf(primaryContainer.copy(alpha = 0.18f * (1f - imp * 0.4f)), Color.Transparent),
                                    center = t,
                                    radius = 96.dp.toPx()
                                ),
                                radius = 96.dp.toPx(),
                                center = t
                            )
                            // Impact flash
                            if (imp < 1f) {
                                drawCircle(
                                    color = primary.copy(alpha = 0.45f * (1f - imp)),
                                    radius = 34.dp.toPx() * imp,
                                    center = t
                                )
                            }
                            // L1 three wobbly ripples
                            val maxOffsets = listOf(72.dp.toPx(), 96.dp.toPx(), 120.dp.toPx())
                            val progressList = listOf(controller.ripple0.value, controller.ripple1.value, controller.ripple2.value)
                            progressList.forEachIndexed { idx, rp ->
                                if (rp > 0f && rp < 1f) {
                                    val baseR = 28.dp.toPx() + maxOffsets[idx] * rp
                                    val amp = 0.035f * (1f - rp)
                                    val strokeW = (3f - 2.25f * rp).dp.toPx()
                                    reusablePath.rewind()
                                    val steps = 48
                                    for (i in 0..steps) {
                                        val theta = (i.toFloat() / steps) * (2f * PI.toFloat())
                                        val r = baseR * (1f + amp * sin(5f * theta + controller.phaseSeed + idx))
                                        val x = t.x + r * cos(theta)
                                        val y = t.y + r * sin(theta)
                                        if (i == 0) reusablePath.moveTo(x, y) else reusablePath.lineTo(x, y)
                                    }
                                    reusablePath.close()
                                    drawPath(
                                        path = reusablePath,
                                        color = primary.copy(alpha = 0.55f * (1f - rp)),
                                        style = Stroke(width = strokeW)
                                    )
                                }
                            }
                        }
                        DropletStage.FAILED -> {
                            val fp = controller.fractureProgress.value
                            val gravity = 64.dp.toPx()
                            listOf(-14.dp.toPx(), 0f, 14.dp.toPx()).forEachIndexed { idx, xOff ->
                                val staggered = (fp - idx * 0.1f).coerceIn(0f, 1f)
                                drawCircle(
                                    color = errorColor.copy(alpha = 1f - staggered),
                                    radius = 5.dp.toPx(),
                                    center = Offset(t.x + xOff, t.y + 24.dp.toPx() + gravity * staggered)
                                )
                            }
                        }
                        DropletStage.IDLE, DropletStage.CANCELLED -> Unit
                    }
                }
            }
        }
    }
}

private fun quadBezier(p0: Offset, p1: Offset, p2: Offset, t: Float): Offset {
    val inv = 1f - t
    return Offset(
        x = inv * inv * p0.x + 2f * inv * t * p1.x + t * t * p2.x,
        y = inv * inv * p0.y + 2f * inv * t * p1.y + t * t * p2.y
    )
}

package app.localbridge.shared.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.JetBrainsMonoFamily
import app.localbridge.shared.components.AvatarState
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LocalAnimationMode
import app.localbridge.shared.design.LocalLobbyMotion
import app.localbridge.shared.design.lobbyPressable
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.feedback.SoundEvent
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Circuit Flash discovery radar: faithful Compose Multiplatform port of the ReactBits
 * CircuitFlash renderer (FBM domain-warped dot-matrix field, Poisson twinkles & directional
 * signal traces with morphing bars, radial intro scan sweep, spring-damped target reticle,
 * stateful tracking points, sector regions, and collision-free HUD labels) integrated with
 * LoBBY's live peer nodes.
 */
@Composable
fun CircuitFlashRadar(
    localDeviceName: String,
    discoveryState: DiscoveryUiState,
    devices: List<DiscoveredDevice>,
    selectedDevice: DiscoveredDevice?,
    isTrustedDevice: (DiscoveredDevice) -> Boolean,
    onSelectDevice: (DiscoveredDevice) -> Unit,
    onOpenOverflowSheet: () -> Unit,
    modifier: Modifier = Modifier
) {
    val mode = LocalAnimationMode.current
    val motion = LocalLobbyMotion.current
    val feedback = LocalFeedback.current
    val monoFamily = JetBrainsMonoFamily()
    val textMeasurer = rememberTextMeasurer()

    var stalledAfterTimeout by remember { mutableStateOf(false) }
    LaunchedEffect(discoveryState, devices.size) {
        if (discoveryState is DiscoveryUiState.Scanning && devices.isEmpty()) {
            stalledAfterTimeout = false
            delay(8000L)
            stalledAfterTimeout = true
        } else {
            stalledAfterTimeout = false
        }
    }

    val effectiveState = if (discoveryState is DiscoveryUiState.Scanning && devices.isEmpty() && stalledAfterTimeout) {
        DiscoveryUiState.Stalled
    } else {
        discoveryState
    }

    val isRadarActive = effectiveState is DiscoveryUiState.Starting ||
        effectiveState is DiscoveryUiState.Scanning ||
        effectiveState == DiscoveryUiState.Stalled

    val scanEnergy by animateFloatAsState(
        targetValue = if (isRadarActive) 1f else 0f,
        animationSpec = tween(durationMillis = if (mode == AnimationMode.OFF) 0 else 550, easing = FastOutSlowInEasing),
        label = "circuitScanEnergy"
    )

    val visibleDevices = devices.take(6)
    val overflowCount = (devices.size - visibleDevices.size).coerceAtLeast(0)

    val signalColor = Color(0xFF96E4CB)
    val accentColor = Color(0xFF88E7EA)
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLow

    val config = remember(surfaceBg, isRadarActive, mode) {
        if (!isRadarActive) {
            CircuitFlashConfig.fromPreset(CircuitPreset.Signal, backgroundColor = surfaceBg).copy(
                cellSizeDp = 9f,
                cellAspect = 1.33f,
                coverage = 0.58f,
                brightness = 0.14f,
                grid = 0.25f,
                signals = 0f,
                twinkle = 0f,
                glow = 0f,
                rays = 0f,
                points = 0,
                labels = 0,
                regions = false,
                status = false,
                showTarget = false,
                drift = 0f,
                speed = 0f,
                intro = false,
                paused = true,
                interactive = false
            )
        } else {
            CircuitFlashConfig.fromPreset(CircuitPreset.Signal, backgroundColor = surfaceBg).copy(
                cellSizeDp = 9f,
                cellAspect = 1.33f,
                coverage = 0.66f,
                brightness = 1f,
                signals = 1.15f,
                twinkle = 1f,
                points = 20,
                labels = 6,
                regions = true,
                status = true,
                showTarget = true,
                intro = mode == AnimationMode.FULL,
                paused = mode == AnimationMode.OFF
            )
        }
    }

    val engine = remember { CircuitFlashEngine() }
    var frameTick by remember { mutableIntStateOf(0) }
    var wasActive by remember { mutableStateOf(isRadarActive) }

    LaunchedEffect(isRadarActive, mode) {
        if (isRadarActive && !wasActive && mode == AnimationMode.FULL) {
            engine.triggerIntro(config)
        } else if (!isRadarActive && wasActive) {
            engine.setDormant()
            frameTick++
        }
        wasActive = isRadarActive
    }

    LaunchedEffect(mode, config) {
        if (mode == AnimationMode.OFF) {
            engine.step(0f, animate = false, config = config)
            frameTick++
            return@LaunchedEffect
        }
        var lastNanos = 0L
        while (true) {
            withFrameNanos { nanos ->
                val dt = if (lastNanos == 0L) 1f / 60f else ((nanos - lastNanos) / 1_000_000_000f)
                lastNanos = nanos
                val animMultiplier = if (mode == AnimationMode.REDUCED) 0.4f else 1f
                engine.step(dt * animMultiplier, animate = true, config = config)
                frameTick++
            }
        }
    }

    val hudTextStyle = remember(monoFamily) {
        TextStyle(
            fontFamily = monoFamily,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
            letterSpacing = 1.sp
        )
    }

    val nodeCenters = remember { mutableStateOf<List<Offset>>(emptyList()) }
    val trackingPath = remember { Path() }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(330.dp)
            .clip(RoundedCornerShape(30.dp)),
        shape = RoundedCornerShape(30.dp),
        color = surfaceBg
    ) {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(30.dp))) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(config) {
                        detectTapGestures { tapOffset ->
                            engine.flash(tapOffset.x, tapOffset.y, config)
                            feedback.playHaptic(HapticEvent.LIGHT)
                        }
                    }
            ) {
                // Read frameTick so Canvas invalidates each frame
                val tick = frameTick
                if (tick >= 0) {
                    engine.updateLayoutAndConfig(size.width, size.height, density, config)
                    engine.draw(this, textMeasurer, hudTextStyle, config)
                }

                // Live LoBBY peer node rays & corner-bracket tracking locks
                val cx = size.width / 2f
                val cy = size.height / 2f
                val center = Offset(cx, cy)

                if (visibleDevices.isNotEmpty() || scanEnergy > 0.05f) {
                    drawTrackingBox(
                        path = trackingPath,
                        center = center,
                        halfW = 40.dp.toPx(),
                        halfH = 44.dp.toPx(),
                        bracketLen = 10.dp.toPx(),
                        color = accentColor.copy(alpha = 0.28f + 0.55f * scanEnergy),
                        strokeWidth = 1.5.dp.toPx()
                    )
                }

                nodeCenters.value.forEach { target ->
                    drawLine(
                        color = signalColor.copy(alpha = 0.48f * scanEnergy),
                        start = center,
                        end = target,
                        strokeWidth = 1.4.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    drawTrackingBox(
                        path = trackingPath,
                        center = target,
                        halfW = 34.dp.toPx(),
                        halfH = 38.dp.toPx(),
                        bracketLen = 8.dp.toPx(),
                        color = signalColor.copy(alpha = 0.85f * scanEnergy),
                        strokeWidth = 1.5.dp.toPx()
                    )
                }
            }

            Layout(
                content = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DeviceAvatarV2(
                            name = localDeviceName,
                            trusted = true,
                            platform = DevicePlatform.ANDROID,
                            size = 64.dp,
                            state = if (isRadarActive) AvatarState.Selected else AvatarState.Idle
                        )
                        Text(
                            "You",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    visibleDevices.forEach { device ->
                        val isTrusted = isTrustedDevice(device)
                        val isSelected = selectedDevice?.baseUrl == device.baseUrl
                        val dimAlpha by animateFloatAsState(
                            targetValue = if (selectedDevice != null && !isSelected) 0.6f else 1f,
                            animationSpec = motion.fastEffects,
                            label = "circuitNodeDim"
                        )
                        AnimatedVisibility(
                            visible = true,
                            enter = scaleIn(motion.fastSpatial) + fadeIn(motion.defaultEffects),
                            exit = scaleOut(motion.fastSpatial) + fadeOut(motion.fastEffects)
                        ) {
                            Column(
                                modifier = Modifier
                                    .graphicsLayer { alpha = dimAlpha }
                                    .lobbyPressable(shape = RoundedCornerShape(16.dp)) {
                                        feedback.playHaptic(HapticEvent.SELECTION)
                                        feedback.playSound(SoundEvent.DEVICE_SELECT)
                                        onSelectDevice(device)
                                    }
                                    .padding(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                DeviceAvatarV2(
                                    name = device.name,
                                    trusted = isTrusted,
                                    platform = device.platform,
                                    size = 50.dp,
                                    state = if (isSelected) AvatarState.Selected else AvatarState.Idle
                                )
                                Text(
                                    text = device.name.removePrefix("LoBBY-"),
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = device.host.substringAfterLast('.').let { "NODE .$it" },
                                    fontFamily = monoFamily,
                                    fontSize = 9.sp,
                                    color = signalColor.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }

                    if (overflowCount > 0) {
                        Surface(
                            modifier = Modifier
                                .size(48.dp)
                                .lobbyPressable(shape = CircleShape, onClick = onOpenOverflowSheet),
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    "+$overflowCount",
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }
            ) { measurables, constraints ->
                val loose = constraints.copy(minWidth = 0, minHeight = 0)
                val placeables = measurables.map { it.measure(loose) }
                val width = constraints.maxWidth
                val height = constraints.maxHeight
                val cx = width / 2f
                val cy = height / 2f
                val maxOrbitR = (minOf(width, height) / 2f) * 0.78f
                val anchors = mutableListOf<Offset>()

                layout(width, height) {
                    placeables.firstOrNull()?.let { centerPlaceable ->
                        centerPlaceable.placeRelative(
                            x = (cx - centerPlaceable.width / 2f).roundToInt(),
                            y = (cy - centerPlaceable.height / 2f).roundToInt()
                        )
                    }

                    val usedAngles = mutableListOf<Float>()
                    visibleDevices.forEachIndexed { idx, device ->
                        val p = placeables.getOrNull(idx + 1) ?: return@forEachIndexed
                        val trusted = isTrustedDevice(device)
                        val orbitR = maxOrbitR * if (trusted) 0.56f else 0.86f
                        val key = device.deviceId ?: device.name
                        var angleDeg = (abs(key.hashCode()) % 360).toFloat()
                        while (usedAngles.any { abs(it - angleDeg) < 42f }) {
                            angleDeg = (angleDeg + 48f) % 360f
                        }
                        usedAngles.add(angleDeg)
                        val rad = angleDeg * (PI.toFloat() / 180f)
                        val px = (cx + orbitR * cos(rad) - p.width / 2f).roundToInt().coerceIn(8, (width - p.width - 8).coerceAtLeast(8))
                        val py = (cy + orbitR * sin(rad) - p.height / 2f).roundToInt().coerceIn(8, (height - p.height - 8).coerceAtLeast(8))
                        anchors.add(Offset(px + p.width / 2f, py + p.height / 2f))
                        p.placeRelative(x = px, y = py)
                    }
                    if (nodeCenters.value != anchors) {
                        nodeCenters.value = anchors
                    }

                    if (overflowCount > 0) {
                        placeables.lastOrNull()?.let { overflowPlaceable ->
                            overflowPlaceable.placeRelative(
                                x = width - overflowPlaceable.width - 16,
                                y = height - overflowPlaceable.height - 16
                            )
                        }
                    }
                }
            }

            val caption = when (effectiveState) {
                DiscoveryUiState.Off -> "Subspace array offline · Tap Turn on"
                DiscoveryUiState.Starting -> "Calibrating subspace telemetry…"
                is DiscoveryUiState.Scanning -> if (devices.isEmpty()) "Sweeping local sector…" else "${devices.size} beacon(s) locked in sector"
                DiscoveryUiState.Stalled -> "Deep-space sweep active… verify both nodes share the same frequency"
                is DiscoveryUiState.Error -> effectiveState.reason
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 12.dp),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f)
            ) {
                AnimatedContent(
                    targetState = caption,
                    transitionSpec = { fadeIn(motion.fastEffects) togetherWith fadeOut(motion.fastEffects) },
                    label = "circuitCaption"
                ) { labelText ->
                    Text(
                        text = labelText,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

private fun DrawScope.drawTrackingBox(
    path: Path,
    center: Offset,
    halfW: Float,
    halfH: Float,
    bracketLen: Float,
    color: Color,
    strokeWidth: Float
) {
    val l = center.x - halfW
    val r = center.x + halfW
    val t = center.y - halfH
    val b = center.y + halfH
    path.reset()
    path.moveTo(l, t + bracketLen); path.lineTo(l, t); path.lineTo(l + bracketLen, t)
    path.moveTo(r - bracketLen, t); path.lineTo(r, t); path.lineTo(r, t + bracketLen)
    path.moveTo(r, b - bracketLen); path.lineTo(r, b); path.lineTo(r - bracketLen, b)
    path.moveTo(l + bracketLen, b); path.lineTo(l, b); path.lineTo(l, b - bracketLen)
    drawPath(path = path, color = color, style = Stroke(width = strokeWidth, cap = StrokeCap.Square))
}

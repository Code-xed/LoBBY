package app.localbridge.shared.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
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
import app.localbridge.shared.design.rememberLobbyClock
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
 * Circuit Flash alternate discovery radar: twinkling dot-matrix field (~9 px cell, 1.33 aspect,
 * ~0.66 coverage), corner-bracket tracking boxes, signal rays, and live monospace coordinates.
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
    val clock by rememberLobbyClock()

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
    val introFlash = remember { Animatable(1f) }
    var wasActive by remember { mutableStateOf(isRadarActive) }
    LaunchedEffect(isRadarActive) {
        if (isRadarActive && !wasActive && mode == AnimationMode.FULL) {
            introFlash.snapTo(0f)
            introFlash.animateTo(1f, tween(durationMillis = 520, easing = FastOutSlowInEasing))
        }
        wasActive = isRadarActive
    }

    val visibleDevices = devices.take(6)
    val overflowCount = (devices.size - visibleDevices.size).coerceAtLeast(0)

    val signalColor = Color(0xFF96E4CB)
    val accentColor = Color(0xFF88E7EA)
    val primary = MaterialTheme.colorScheme.primary
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLow

    val nodeCenters = remember { mutableStateOf<List<Offset>>(emptyList()) }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(330.dp),
        shape = RoundedCornerShape(30.dp),
        color = surfaceBg
    ) {
        Box(Modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxSize()) {
                val cx = size.width / 2f
                val cy = size.height / 2f
                val center = Offset(cx, cy)
                val maxR = size.minDimension * 0.45f

                // 1. Dot-matrix field (9 dp cell, 1.33 aspect, ~0.66 coverage)
                val cellW = 10.dp.toPx()
                val cellH = cellW * 1.33f
                val cols = (size.width / cellW).toInt()
                val rows = (size.height / cellH).toInt()
                for (r in 1 until rows) {
                    val y = r * cellH
                    for (c in 1 until cols) {
                        val x = c * cellW
                        val hash = ((c * 73856093) xor (r * 19349663)) and 0xFF
                        if (hash > 168) continue // ~66% coverage
                        val twinkle = if (mode == AnimationMode.FULL) {
                            0.45f + 0.55f * (0.5f + 0.5f * sin(clock * (1.8f + (hash % 7) * 0.35f) + hash))
                        } else 0.7f
                        val dotColor = if (hash % 5 == 0) accentColor else signalColor
                        val baseAlpha = 0.08f + 0.22f * scanEnergy
                        drawCircle(
                            color = dotColor.copy(alpha = baseAlpha * twinkle),
                            radius = 1.3.dp.toPx(),
                            center = Offset(x, y)
                        )
                    }
                }

                // 2. Central radial ambient glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            signalColor.copy(alpha = 0.05f + 0.14f * scanEnergy),
                            Color.Transparent
                        ),
                        center = center,
                        radius = maxR * 1.15f
                    ),
                    radius = maxR * 1.15f,
                    center = center
                )

                // 3. Scanning rays radiating across the dot-matrix field
                if (scanEnergy > 0.01f) {
                    val rayCount = 6
                    for (i in 0 until rayCount) {
                        val baseAngle = (i * (2f * PI.toFloat() / rayCount)) + if (mode == AnimationMode.FULL) clock * 0.35f else 0f
                        val end = Offset(cx + cos(baseAngle) * maxR, cy + sin(baseAngle) * maxR)
                        drawLine(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    accentColor.copy(alpha = 0.32f * scanEnergy),
                                    Color.Transparent
                                ),
                                start = center,
                                end = end
                            ),
                            start = center,
                            end = end,
                            strokeWidth = 1.3.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }

                // 4. Corner-bracket tracking box around center ("You")
                drawTrackingBox(
                    center = center,
                    halfW = 40.dp.toPx(),
                    halfH = 44.dp.toPx(),
                    bracketLen = 10.dp.toPx(),
                    color = accentColor.copy(alpha = 0.35f + 0.55f * scanEnergy),
                    strokeWidth = 1.6.dp.toPx()
                )

                // 5. Locked rays + corner-bracket tracking boxes on live peer nodes
                nodeCenters.value.forEachIndexed { idx, target ->
                    drawLine(
                        color = signalColor.copy(alpha = 0.5f * scanEnergy),
                        start = center,
                        end = target,
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                    if (mode == AnimationMode.FULL && scanEnergy > 0.05f) {
                        val t = ((clock * 1.1f) + idx * 0.27f) % 1f
                        val pulsePos = Offset(cx + (target.x - cx) * t, cy + (target.y - cy) * t)
                        drawCircle(color = accentColor.copy(alpha = 0.95f * scanEnergy), radius = 3.dp.toPx(), center = pulsePos)
                    }
                    drawTrackingBox(
                        center = target,
                        halfW = 34.dp.toPx(),
                        halfH = 38.dp.toPx(),
                        bracketLen = 8.dp.toPx(),
                        color = signalColor.copy(alpha = 0.85f * scanEnergy),
                        strokeWidth = 1.6.dp.toPx()
                    )
                }

                // 6. Intro flash ring on Turn On
                val flash = introFlash.value
                if (flash < 0.99f && mode == AnimationMode.FULL) {
                    drawCircle(
                        color = primary.copy(alpha = (1f - flash) * 0.45f),
                        radius = maxR * (0.2f + 0.8f * flash),
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
            }

            // Live coordinate HUD top-left
            val coordX = if (mode == AnimationMode.FULL && isRadarActive) ((120 + 60 * sin(clock * 0.9f)).roundToInt()) else 120
            val coordY = if (mode == AnimationMode.FULL && isRadarActive) ((240 + 40 * cos(clock * 0.7f)).roundToInt()) else 240
            Text(
                text = if (isRadarActive) "XY $coordX.$coordY · LOCK ${visibleDevices.size}" else "IDLE · 000.000",
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                fontFamily = JetBrainsMonoFamily(),
                fontSize = 10.sp,
                color = signalColor.copy(alpha = if (isRadarActive) 0.85f else 0.45f)
            )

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
                                    fontFamily = JetBrainsMonoFamily(),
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
                DiscoveryUiState.Off -> "Tap Turn on to activate Circuit Flash"
                DiscoveryUiState.Starting -> "Locking signals…"
                is DiscoveryUiState.Scanning -> if (devices.isEmpty()) "Scanning dot-matrix field…" else "${devices.size} target(s) locked"
                DiscoveryUiState.Stalled -> "Still scanning… ensure both devices share the same network"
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
    val path = Path().apply {
        // Top-left
        moveTo(l, t + bracketLen); lineTo(l, t); lineTo(l + bracketLen, t)
        // Top-right
        moveTo(r - bracketLen, t); lineTo(r, t); lineTo(r, t + bracketLen)
        // Bottom-right
        moveTo(r, b - bracketLen); lineTo(r, b); lineTo(r - bracketLen, b)
        // Bottom-left
        moveTo(l + bracketLen, b); lineTo(l, b); lineTo(l, b - bracketLen)
    }
    drawPath(path = path, color = color, style = Stroke(width = strokeWidth, cap = StrokeCap.Square))
}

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
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.DiscoveredDevice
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
 * Alternate discovery radar modeled after Circuit Flash: orthogonal/45-degree PCB traces,
 * glowing via pads, and animated energy pulses radiating from this device to nearby peers.
 * Tapping any node inside the circuit selects it directly.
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

    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val outline = MaterialTheme.colorScheme.outline
    val surfaceBg = MaterialTheme.colorScheme.surfaceContainerLow

    // Remember calculated node centers (normalized 0..1) so PCB traces connect to exact nodes
    val nodeAnchors = remember { mutableStateOf<List<Offset>>(emptyList()) }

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
                val maxR = size.minDimension * 0.44f

                // Subtle PCB radial core glow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primary.copy(alpha = 0.06f + 0.14f * scanEnergy),
                            Color.Transparent
                        ),
                        center = center,
                        radius = maxR * 1.1f
                    ),
                    radius = maxR * 1.1f,
                    center = center
                )

                // Ambient background bus lines (8 directions with 45-degree doglegs)
                val traceCount = 8
                for (i in 0 until traceCount) {
                    val angle = i * (2f * PI.toFloat() / traceCount)
                    val inner = Offset(cx + cos(angle) * (maxR * 0.28f), cy + sin(angle) * (maxR * 0.28f))
                    val knee = Offset(cx + cos(angle) * (maxR * 0.56f), cy + sin(angle) * (maxR * 0.56f))
                    val bendAngle = angle + if (i % 2 == 0) 0.22f else -0.22f
                    val outer = Offset(cx + cos(bendAngle) * (maxR * 0.96f), cy + sin(bendAngle) * (maxR * 0.96f))

                    val tracePath = Path().apply {
                        moveTo(inner.x, inner.y)
                        lineTo(knee.x, knee.y)
                        lineTo(outer.x, outer.y)
                    }
                    drawPath(
                        path = tracePath,
                        color = outline.copy(alpha = 0.28f + 0.22f * scanEnergy),
                        style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    // Via pad at outer end
                    drawCircle(
                        color = outline.copy(alpha = 0.35f + 0.25f * scanEnergy),
                        radius = 3.dp.toPx(),
                        center = outer,
                        style = Stroke(width = 1.4.dp.toPx())
                    )

                    if (scanEnergy > 0.01f && mode == AnimationMode.FULL) {
                        val pulseT = ((clock * 0.85f) + (i * 0.17f)) % 1f
                        val p = if (pulseT < 0.45f) {
                            val u = pulseT / 0.45f
                            Offset(inner.x + (knee.x - inner.x) * u, inner.y + (knee.y - inner.y) * u)
                        } else {
                            val u = (pulseT - 0.45f) / 0.55f
                            Offset(knee.x + (outer.x - knee.x) * u, knee.y + (outer.y - knee.y) * u)
                        }
                        val flashColor = if (effectiveState == DiscoveryUiState.Stalled && i % 2 == 0) tertiary else primary
                        drawCircle(
                            color = flashColor.copy(alpha = 0.25f * scanEnergy),
                            radius = 7.dp.toPx(),
                            center = p
                        )
                        drawCircle(
                            color = flashColor.copy(alpha = 0.95f * scanEnergy),
                            radius = 2.6.dp.toPx(),
                            center = p
                        )
                    }
                }

                // Bright direct traces + pulses to live discovered device nodes
                nodeAnchors.value.forEachIndexed { idx, target ->
                    val mid = Offset((cx + target.x) / 2f, cy + (target.y - cy) * 0.25f)
                    val path = Path().apply {
                        moveTo(cx, cy)
                        lineTo(mid.x, mid.y)
                        lineTo(target.x, target.y)
                    }
                    drawPath(
                        path = path,
                        color = tertiary.copy(alpha = 0.55f * scanEnergy),
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    )
                    if (mode == AnimationMode.FULL && scanEnergy > 0.05f) {
                        val t = ((clock * 1.15f) + idx * 0.23f) % 1f
                        val pulsePos = if (t < 0.5f) {
                            val u = t * 2f
                            Offset(cx + (mid.x - cx) * u, cy + (mid.y - cy) * u)
                        } else {
                            val u = (t - 0.5f) * 2f
                            Offset(mid.x + (target.x - mid.x) * u, mid.y + (target.y - mid.y) * u)
                        }
                        drawCircle(color = tertiary.copy(alpha = 0.95f * scanEnergy), radius = 3.2.dp.toPx(), center = pulsePos)
                    }
                }

                // Intro flash pulse on Turn On
                val flash = introFlash.value
                if (flash < 0.99f && mode == AnimationMode.FULL) {
                    drawCircle(
                        color = primary.copy(alpha = (1f - flash) * 0.5f),
                        radius = maxR * (0.18f + 0.8f * flash),
                        center = center,
                        style = Stroke(width = 2.5.dp.toPx())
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
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                DeviceAvatarV2(
                                    name = device.name,
                                    trusted = isTrusted,
                                    platform = device.platform,
                                    size = 52.dp,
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
                    if (nodeAnchors.value != anchors) {
                        nodeAnchors.value = anchors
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
                DiscoveryUiState.Off -> "Tap Turn on to energize circuit"
                DiscoveryUiState.Starting -> "Energizing local discovery…"
                is DiscoveryUiState.Scanning -> if (devices.isEmpty()) "Circuit scanning local Wi-Fi or hotspot…" else "${devices.size} nearby node(s)"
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

package app.localbridge.shared.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.DiscoveryTransportMode
import app.localbridge.shared.radarTag
import app.localbridge.shared.components.AvatarState
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LocalAnimationMode
import app.localbridge.shared.design.LocalLobbyMotion
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.LocalMotionOptions
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.design.lobbyPressable
import app.localbridge.shared.design.rememberLobbyClock
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.feedback.SoundEvent
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Power
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/** Explicit discovery state driving [PondRadar] illustrations (I1, I2, I3). */
sealed interface DiscoveryUiState {
    data object Off : DiscoveryUiState
    data object Starting : DiscoveryUiState
    data class Scanning(val count: Int) : DiscoveryUiState
    data object Stalled : DiscoveryUiState
    data class Error(val reason: String) : DiscoveryUiState
}

/**
 * Discovery-centered Pond Radar hero (C10, I1, I2, I3) displaying this device at the
 * center and up to 6 deterministic nearby device nodes on inner (trusted) and outer orbits.
 */
@Composable
fun PondRadar(
    localDeviceName: String,
    discoveryState: DiscoveryUiState,
    devices: List<DiscoveredDevice>,
    selectedDevice: DiscoveredDevice?,
    isTrustedDevice: (DiscoveredDevice) -> Boolean,
    onSelectDevice: (DiscoveredDevice) -> Unit,
    onOpenOverflowSheet: () -> Unit,
    transportMode: DiscoveryTransportMode = DiscoveryTransportMode.LAN_MDNS,
    serverStatus: String = "",
    running: Boolean = false,
    onToggleServer: () -> Unit = {},
    localAvatarId: String = "sigil",
    localAvatarColorId: String = "accent",
    localPlatform: DevicePlatform = DevicePlatform.ANDROID,
    modifier: Modifier = Modifier
) {
    val rawMode = LocalAnimationMode.current
    val motionOptions = LocalMotionOptions.current
    val mode = if (rawMode == AnimationMode.FULL && !motionOptions.fxAmbient) AnimationMode.REDUCED else rawMode
    val motion = LocalLobbyMotion.current
    val feedback = LocalFeedback.current
    val clock by rememberLobbyClock()

    var stalledAfterTimeout by remember { mutableStateOf(false) }
    LaunchedEffect(transportMode, discoveryState, devices.size) {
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
        label = "pondScanEnergy"
    )
    val introSplash = remember { Animatable(1f) }
    var wasRadarActive by remember { mutableStateOf(isRadarActive) }
    LaunchedEffect(isRadarActive) {
        if (isRadarActive && !wasRadarActive && mode == AnimationMode.FULL) {
            introSplash.snapTo(0f)
            introSplash.animateTo(1f, tween(durationMillis = 520, easing = FastOutSlowInEasing))
        }
        wasRadarActive = isRadarActive
    }

    val visibleDevices = devices.take(6)
    val overflowCount = (devices.size - visibleDevices.size).coerceAtLeast(0)

    val primary = MaterialTheme.colorScheme.primary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val tertiary = MaterialTheme.colorScheme.tertiary
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    val themeSpec = LocalLobbyThemeSpec.current
    val radarBg = MaterialTheme.colorScheme.surfaceContainerLow
    val radarShape = RoundedCornerShape(themeSpec.shapes.cardRadiusDp.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .height(410.dp)
            .clip(radarShape)
            .let {
                if (themeSpec.isGlass) {
                    it.lobbyGlassSurface(
                        shape = radarShape,
                        spec = themeSpec,
                        baseColor = radarBg,
                        fillAlpha = themeSpec.cardFillAlpha
                    )
                } else it
            },
        shape = radarShape,
        color = if (themeSpec.isGlass) Color.Transparent else radarBg,
        contentColor = MaterialTheme.colorScheme.onSurface
    ) {
        Box(Modifier.fillMaxSize()) {
            Canvas(Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height * 0.44f)
                val maxR = size.minDimension * 0.43f

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryContainer.copy(alpha = 0.14f + 0.10f * scanEnergy),
                            primaryContainer.copy(alpha = 0.04f + 0.05f * scanEnergy),
                            Color.Transparent
                        ),
                        center = center,
                        radius = maxR * (0.95f + 0.22f * scanEnergy)
                    ),
                    radius = maxR * (0.95f + 0.22f * scanEnergy),
                    center = center
                )

                // Idle pond breathing ring (extro / off state)
                val idleAlpha = (1f - scanEnergy) * 0.18f
                if (idleAlpha > 0.005f) {
                    val breath = if (mode == AnimationMode.FULL) {
                        1f + 0.04f * sin(clock * (2f * PI.toFloat() / 3f))
                    } else 1f
                    drawCircle(
                        color = muted.copy(alpha = idleAlpha),
                        radius = maxR * 0.52f * breath,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }

                // Intro splash ring when transitioning Off -> Scanning
                val splashVal = introSplash.value
                if (splashVal < 0.99f && mode == AnimationMode.FULL) {
                    drawCircle(
                        color = primary.copy(alpha = (1f - splashVal) * 0.45f),
                        radius = maxR * (0.18f + 0.72f * splashVal),
                        center = center,
                        style = Stroke(width = (3f - 1.5f * splashVal).dp.toPx())
                    )
                }

                // Active scanning rings (fade/scale smoothly during intro & extro)
                if (scanEnergy > 0.01f) {
                    if (mode == AnimationMode.FULL) {
                        for (i in 0 until 3) {
                            val phase = ((clock / 1.8f) + i / 3f) % 1f
                            val r = maxR * (0.22f + 0.78f * phase) * (0.7f + 0.3f * scanEnergy)
                            val alpha = (1f - phase) * 0.35f * scanEnergy
                            val ringColor = if (effectiveState == DiscoveryUiState.Stalled && i == 2) tertiary else primary
                            drawCircle(
                                color = ringColor.copy(alpha = alpha),
                                radius = r,
                                center = center,
                                style = Stroke(width = 2.dp.toPx())
                            )
                        }
                    } else {
                        drawCircle(
                            color = primary.copy(alpha = 0.22f * scanEnergy),
                            radius = maxR * 0.55f,
                            center = center,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                        drawCircle(
                            color = primary.copy(alpha = 0.14f * scanEnergy),
                            radius = maxR * 0.85f,
                            center = center,
                            style = Stroke(width = 1.5.dp.toPx())
                        )
                    }
                }

                if (effectiveState is DiscoveryUiState.Error) {
                    drawCircle(
                        color = muted.copy(alpha = 0.18f),
                        radius = maxR * 0.65f,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx())
                    )
                }
            }

            // Center ("You") + orbiting device nodes positioned via deterministic angles
            Layout(
                content = {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        DeviceAvatarV2(
                            name = localDeviceName,
                            trusted = true,
                            platform = localPlatform,
                            size = 64.dp,
                            avatarId = localAvatarId,
                            avatarColorId = localAvatarColorId,
                            state = if (effectiveState is DiscoveryUiState.Scanning || effectiveState is DiscoveryUiState.Starting) {
                                AvatarState.Selected
                            } else AvatarState.Idle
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
                        val isSelected = selectedDevice != null &&
                            selectedDevice.host == device.host &&
                            selectedDevice.port == device.port &&
                            selectedDevice.deviceId == device.deviceId
                        val dimAlpha by animateFloatAsState(
                            targetValue = if (selectedDevice != null && !isSelected) 0.6f else 1f,
                            animationSpec = motion.fastEffects,
                            label = "nodeDim"
                        )
                        AnimatedVisibility(
                            visible = true,
                            enter = scaleIn(motion.fastSpatial) + fadeIn(motion.defaultEffects),
                            exit = scaleOut(motion.fastSpatial) + fadeOut(motion.fastEffects)
                        ) {
                            Column(
                                modifier = Modifier
                                    .widthIn(max = 92.dp)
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
                                    size = 48.dp,
                                    avatarId = device.avatarId,
                                    avatarColorId = device.avatarColorId,
                                    state = if (isSelected) AvatarState.Selected else AvatarState.Idle
                                )
                                Text(
                                    text = device.name.removePrefix("LoBBY-"),
                                    fontSize = 11.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = transportMode.radarTag(),
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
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
                val cy = height * 0.44f
                val edgePad = 12.dp.toPx()
                val bottomReserve = 78.dp.toPx()
                val centerPlaceable = placeables.firstOrNull()
                val centerHalf = centerPlaceable?.let { maxOf(it.width, it.height) / 2f } ?: 40.dp.toPx()

                layout(width, height) {
                    // Place center avatar ("You")
                    centerPlaceable?.placeRelative(
                        x = (cx - centerPlaceable.width / 2f).roundToInt(),
                        y = (cy - centerPlaceable.height / 2f).roundToInt()
                    )

                    // Place visible device nodes deterministically with clearance from center and peers
                    val usedAngles = mutableListOf<Float>()
                    val maxOrbitR = (minOf(width, height) / 2f) * 0.80f
                    visibleDevices.forEachIndexed { idx, device ->
                        val p = placeables.getOrNull(idx + 1) ?: return@forEachIndexed
                        val peerHalf = maxOf(p.width, p.height) / 2f
                        val minSafeR = centerHalf + peerHalf + 12.dp.toPx()
                        val maxSafeX = (width / 2f - p.width / 2f - edgePad).coerceAtLeast(minSafeR)
                        val maxSafeY = (minOf(cy - p.height / 2f - edgePad, height - bottomReserve - cy - p.height / 2f))
                            .coerceAtLeast(minSafeR)
                        val trusted = isTrustedDevice(device)
                        val targetR = maxOf(minSafeR, maxOrbitR * if (trusted) 0.78f else 0.94f)
                        val key = device.deviceId ?: device.name
                        var angleDeg = (abs(key.hashCode()) % 360).toFloat()
                        var guard = 0
                        while (guard < 12 && usedAngles.any {
                                val diff = abs(it - angleDeg) % 360f
                                minOf(diff, 360f - diff) < 52f
                            }
                        ) {
                            angleDeg = (angleDeg + 56f) % 360f
                            guard++
                        }
                        usedAngles.add(angleDeg)
                        val rad = angleDeg * (PI.toFloat() / 180f)
                        val rx = targetR.coerceAtMost(maxSafeX)
                        val ry = targetR.coerceAtMost(maxSafeY)
                        val nx = cx + rx * cos(rad) - p.width / 2f
                        val ny = cy + ry * sin(rad) - p.height / 2f
                        val padInt = edgePad.roundToInt()
                        val maxBottomY = (height - p.height - bottomReserve.roundToInt()).coerceAtLeast(padInt)
                        p.placeRelative(
                            x = nx.roundToInt().coerceIn(padInt, (width - p.width - padInt).coerceAtLeast(padInt)),
                            y = ny.roundToInt().coerceIn(padInt, maxBottomY)
                        )
                    }

                    if (overflowCount > 0) {
                        placeables.lastOrNull()?.let { overflowPlaceable ->
                            overflowPlaceable.placeRelative(
                                x = width - overflowPlaceable.width - 16,
                                y = 16
                            )
                        }
                    }
                }
            }

            // Bottom integrated stats pill + icon-only Power toggle
            val caption = resolveRadarCaption(
                state = effectiveState,
                transportMode = transportMode,
                serverStatus = serverStatus,
                deviceCount = devices.size,
                circuitTheme = false
            )
            RadarStatsAndPowerRow(
                caption = caption,
                running = running,
                onToggleServer = {
                    feedback.playHaptic(HapticEvent.MEDIUM)
                    onToggleServer()
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 14.dp)
            )
        }
    }
}

@Composable
internal fun RadarStatsAndPowerRow(
    caption: String,
    running: Boolean,
    onToggleServer: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spec = LocalLobbyThemeSpec.current
    val motion = LocalLobbyMotion.current
    val mode = LocalAnimationMode.current

    val pulseInf = rememberInfiniteTransition(label = "radarPowerPulse")
    val pulse by pulseInf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "radarPowerRing"
    )

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            modifier = Modifier
                .weight(1f)
                .let {
                    if (spec.isGlass) {
                        it.lobbyGlassSurface(
                            shape = CircleShape,
                            spec = spec,
                            baseColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            fillAlpha = 0.88f,
                            strokeWidthDp = 0.85f
                        )
                    } else it
                },
            shape = CircleShape,
            color = if (spec.isGlass) Color.Transparent else MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant
        ) {
            AnimatedContent(
                targetState = caption,
                transitionSpec = { fadeIn(motion.fastEffects) togetherWith fadeOut(motion.fastEffects) },
                label = "radarCaption"
            ) { labelText ->
                Text(
                    text = labelText,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        val glowRingColor = MaterialTheme.colorScheme.tertiary

        Box(
            modifier = Modifier.size(50.dp),
            contentAlignment = Alignment.Center
        ) {
            if (running && mode == AnimationMode.FULL) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCircle(
                        color = glowRingColor.copy(alpha = (1f - pulse) * 0.45f),
                        radius = size.minDimension * (0.36f + 0.16f * pulse),
                        center = Offset(size.width / 2f, size.height / 2f)
                    )
                }
            }
            val btnBg = if (running) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
            val btnFg = if (running) MaterialTheme.colorScheme.onTertiary else MaterialTheme.colorScheme.onPrimary
            val btnTop = lerp(btnBg, Color.White, 0.16f)
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .lobbyPressable(shape = CircleShape, onClick = onToggleServer)
                    .background(
                        brush = Brush.verticalGradient(listOf(btnTop, btnBg)),
                        shape = CircleShape
                    )
                    .let {
                        if (spec.isGlass) {
                            it.border(
                                width = 0.9.dp,
                                brush = Brush.verticalGradient(
                                    listOf(
                                        Color.White.copy(alpha = if (spec.isDark) 0.36f else 0.55f),
                                        Color.White.copy(alpha = 0.08f)
                                    )
                                ),
                                shape = CircleShape
                            )
                        } else it
                    },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = PhosphorIcons.Bold.Power,
                    contentDescription = if (running) "Turn off LoBBY" else "Turn on LoBBY",
                    tint = btnFg,
                    modifier = Modifier.size(21.dp)
                )
            }
        }
    }
}

internal fun resolveRadarCaption(
    state: DiscoveryUiState,
    transportMode: DiscoveryTransportMode,
    serverStatus: String,
    deviceCount: Int,
    circuitTheme: Boolean
): String {
    if (state is DiscoveryUiState.Error) return state.reason
    val trimmed = serverStatus.trim()
    val hasActionableNotice = trimmed.isNotBlank() && (
        trimmed.contains("fail", ignoreCase = true) ||
            trimmed.contains("denied", ignoreCase = true) ||
            trimmed.contains("error", ignoreCase = true) ||
            trimmed.contains("unavailable", ignoreCase = true) ||
            trimmed.contains("connecting", ignoreCase = true) ||
            trimmed.contains("copied", ignoreCase = true) ||
            trimmed.contains("paired", ignoreCase = true) ||
            trimmed.contains("accepted", ignoreCase = true) ||
            trimmed.contains("declined", ignoreCase = true)
        )
    if (hasActionableNotice) return trimmed

    val direct = transportMode == DiscoveryTransportMode.WIFI_DIRECT
    val remoteP2p = transportMode == DiscoveryTransportMode.REMOTE_P2P
    if (remoteP2p) {
        return if (circuitTheme) {
            when (state) {
                DiscoveryUiState.Off -> "P2P array offline · Tap Turn on"
                DiscoveryUiState.Starting -> "Opening direct P2P channel…"
                is DiscoveryUiState.Scanning -> if (deviceCount == 0) {
                    "No paired P2P peers yet · Invite below"
                } else {
                    "$deviceCount paired P2P ${if (deviceCount == 1) "beacon" else "beacons"} ready"
                }
                DiscoveryUiState.Stalled -> "Awaiting direct P2P peer…"
                is DiscoveryUiState.Error -> state.reason
            }
        } else {
            when (state) {
                DiscoveryUiState.Off -> "P2P pond at rest · Tap Turn on"
                DiscoveryUiState.Starting -> "Opening direct P2P ripples…"
                is DiscoveryUiState.Scanning -> if (deviceCount == 0) {
                    "No paired P2P peers yet · Invite below"
                } else {
                    "$deviceCount paired P2P ${if (deviceCount == 1) "peer" else "peers"} ready"
                }
                DiscoveryUiState.Stalled -> "Awaiting direct P2P peer…"
                is DiscoveryUiState.Error -> state.reason
            }
        }
    }
    return if (circuitTheme) {
        when (state) {
            DiscoveryUiState.Off -> if (direct) "Direct beam offline · Tap Turn on" else "Subspace array offline · Tap Turn on"
            DiscoveryUiState.Starting -> if (direct) "Charging direct beam link…" else "Warming up subspace array…"
            is DiscoveryUiState.Scanning -> if (deviceCount == 0) {
                if (direct) "Sweeping nearby for direct link…" else "Sweeping home Wi-Fi sector…"
            } else {
                if (direct) "$deviceCount direct ${if (deviceCount == 1) "beacon" else "beacons"} locked"
                else "$deviceCount ${if (deviceCount == 1) "beacon" else "beacons"} locked nearby"
            }
            DiscoveryUiState.Stalled -> if (direct) "Deep-space direct sweep… bring devices closer" else "Deep-space sweep… check both share one Wi-Fi"
            is DiscoveryUiState.Error -> state.reason
        }
    } else {
        when (state) {
            DiscoveryUiState.Off -> if (direct) "Still water · Turn on for direct waves" else "Pond at rest · Tap Turn on"
            DiscoveryUiState.Starting -> if (direct) "Sending out direct ripples…" else "Waking up the pond…"
            is DiscoveryUiState.Scanning -> if (deviceCount == 0) {
                if (direct) "Listening for direct waves nearby…" else "Rippling across your Wi-Fi pond…"
            } else {
                if (deviceCount == 1) {
                    if (direct) "1 direct ripple nearby" else "1 device floating nearby"
                } else {
                    if (direct) "$deviceCount direct ripples nearby" else "$deviceCount devices floating nearby"
                }
            }
            DiscoveryUiState.Stalled -> if (direct) "Calm surface… bring both devices closer" else "Wide ripples… check both share one Wi-Fi"
            is DiscoveryUiState.Error -> state.reason
        }
    }
}

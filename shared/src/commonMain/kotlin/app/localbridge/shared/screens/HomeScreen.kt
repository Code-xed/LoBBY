package app.localbridge.shared.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.DiscoveryTransportMode
import app.localbridge.shared.ExpressiveProgressBar
import app.localbridge.shared.JetBrainsMonoFamily
import app.localbridge.shared.ManropeFamily
import app.localbridge.shared.ProgressBarStyle
import app.localbridge.shared.RadarStyle
import app.localbridge.shared.SectionLabel
import app.localbridge.shared.StatusPill
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.WifiCapabilityInfo
import app.localbridge.shared.WifiLinkNegotiation
import app.localbridge.shared.components.AvatarState
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.LobbySheet
import app.localbridge.shared.components.LobbySwitch
import app.localbridge.shared.components.SettingsInfoCard
import app.localbridge.shared.components.deviceSigilPrimaryColor
import app.localbridge.shared.brand.LobbyBrandConfig
import app.localbridge.shared.brand.LobbyDitheredLogo
import app.localbridge.shared.brand.LobbyStaticLogoMark
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.components.LocalSheetClose
import app.localbridge.shared.components.SheetHeader
import app.localbridge.shared.design.lobbyPressable
import app.localbridge.shared.design.lobbyReveal
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.feedback.SoundEvent
import app.localbridge.shared.formatDuration
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.formatSpeed
import app.localbridge.shared.home.CircuitFlashRadar
import app.localbridge.shared.home.CircuitFlashSettings
import app.localbridge.shared.home.DiscoveryUiState
import app.localbridge.shared.home.PondRadar
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.bold.ArrowRight
import com.adamglin.phosphoricons.bold.Broadcast
import com.adamglin.phosphoricons.bold.Copy
import com.adamglin.phosphoricons.bold.PaperPlaneTilt
import com.adamglin.phosphoricons.bold.Power
import com.adamglin.phosphoricons.bold.QrCode
import com.adamglin.phosphoricons.bold.Tray
import com.adamglin.phosphoricons.fill.ShieldCheck

/**
 * Discovery-centered Home screen (S1 / S2) powered by [PondRadar] and grouped sections.
 */
@Composable
fun HomeScreen(
    running: Boolean,
    status: String,
    url: String?,
    pairingRequests: List<PairingRequestUi>,
    incomingTransfers: List<IncomingTransferUi>,
    nearbyDevices: List<DiscoveredDevice>,
    isTrustedDevice: (DiscoveredDevice) -> Boolean,
    progressBarStyle: ProgressBarStyle,
    historyEntries: List<TransferHistoryEntry>,
    hasUnseenHistory: Boolean,
    onDecidePairing: (nonce: String, accept: Boolean) -> Unit,
    onDecideTransfer: (id: String, accept: Boolean) -> Unit,
    onOpenUrl: (String) -> Unit,
    onShowQr: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onToggleServer: () -> Unit,
    onSelectDevice: (DiscoveredDevice) -> Unit,
    onOpenHistory: () -> Unit,
    localDeviceName: String = "This device",
    selectedDevice: DiscoveredDevice? = null,
    formatTimestamp: (Long) -> String = { "" },
    radarStyle: RadarStyle = RadarStyle.POND_RADAR,
    circuitFlashSettings: CircuitFlashSettings = CircuitFlashSettings(),
    localWifiCapability: WifiCapabilityInfo? = null,
    autoAdaptWifiLink: Boolean = true,
    onOpenHotspotSettings: () -> Unit = {},
    transportMode: DiscoveryTransportMode = DiscoveryTransportMode.LAN_MDNS,
    onSelectTransportMode: (DiscoveryTransportMode) -> Unit = {},
    webdavEnabled: Boolean = false,
    onToggleWebdav: (Boolean) -> Unit = {},
    onUseWebdavFallback: () -> Unit = {},
    brandConfig: LobbyBrandConfig = LobbyBrandConfig(),
    pairingInProgress: Boolean = false,
    onPairDevice: (DiscoveredDevice) -> Unit = {}
) {
    val feedback = LocalFeedback.current
    var showDeviceListSheet by remember { mutableStateOf(false) }
    var activePeerSheetDevice by remember { mutableStateOf<DiscoveredDevice?>(null) }

    val discoveryState = remember(running, nearbyDevices.size, status) {
        when {
            !running && (status.contains("failed", ignoreCase = true) || status.contains("denied", ignoreCase = true)) ->
                DiscoveryUiState.Error(status)
            !running -> DiscoveryUiState.Off
            nearbyDevices.isEmpty() && status.startsWith("Starting", ignoreCase = true) -> DiscoveryUiState.Starting
            else -> DiscoveryUiState.Scanning(nearbyDevices.size)
        }
    }

    val baseScheme = MaterialTheme.colorScheme
    val homeScheme = remember(radarStyle, circuitFlashSettings, baseScheme) {
        if (radarStyle == RadarStyle.CIRCUIT_FLASH) {
            deriveCircuitFlashHomeScheme(baseScheme, circuitFlashSettings)
        } else {
            baseScheme
        }
    }

    MaterialTheme(colorScheme = homeScheme) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {

    Row(
        Modifier
            .fillMaxWidth()
            .lobbyReveal(0, key = "homeHeader"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (brandConfig.dither.enabled) {
                LobbyDitheredLogo(
                    config = brandConfig,
                    gridSizeOverride = 36,
                    interactive = true,
                    modifier = Modifier.height(30.dp)
                )
            } else {
                LobbyStaticLogoMark(
                    config = brandConfig,
                    modifier = Modifier.height(30.dp)
                )
            }
            Text(
                "LoBBY",
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-1.2).sp,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        StatusPill(active = running, activeText = "LIVE", idleText = "IDLE")
    }

    // Needs attention: pairing requests
    AnimatedVisibility(visible = pairingRequests.isNotEmpty()) {
        LobbySection(title = "Pairing requests", accent = MaterialTheme.colorScheme.primary) {
            pairingRequests.forEachIndexed { index, request ->
                LobbyGroupItem(index = index, count = pairingRequests.size) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(request.name, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Verification code: ${request.code} · Compare this code with the sender before accepting.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(onClick = { onDecidePairing(request.nonce, true) }, modifier = Modifier.weight(1f), shape = CircleShape) {
                                Text("Accept & trust")
                            }
                            OutlinedButton(onClick = { onDecidePairing(request.nonce, false) }, modifier = Modifier.weight(1f), shape = CircleShape) {
                                Text("Decline")
                            }
                        }
                    }
                }
            }
        }
    }

    // Needs attention: incoming transfers
    AnimatedVisibility(visible = incomingTransfers.isNotEmpty()) {
        LobbySection(title = "Incoming transfers", accent = MaterialTheme.colorScheme.tertiary) {
            incomingTransfers.forEachIndexed { index, request ->
                LobbyGroupItem(index = index, count = incomingTransfers.size) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val senderColor = deviceSigilPrimaryColor(request.senderName)
                            val avatarState = when (request.status) {
                                "pending" -> AvatarState.Waiting
                                "completed" -> AvatarState.Done
                                "failed", "declined" -> AvatarState.Error
                                else -> {
                                    val frac = if (request.totalBytes > 0L) (request.receivedBytes.toFloat() / request.totalBytes).coerceIn(0f, 1f) else 0f
                                    AvatarState.Transferring(frac)
                                }
                            }
                            DeviceAvatarV2(
                                name = request.senderName,
                                trusted = true,
                                size = 48.dp,
                                state = avatarState,
                                showIncomingRipple = request.status == "pending",
                                ringColorOverride = senderColor
                            )
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(request.senderName, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${request.files.size} file(s) · ${formatFileSize(request.totalBytes)}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontSize = 12.sp
                                )
                            }
                        }
                        Text(request.files.joinToString(" · ") { it.name }, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, maxLines = 2)
                        if (request.status == "pending") {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = { onDecideTransfer(request.id, true) }, modifier = Modifier.weight(1f), shape = CircleShape) {
                                    Text("Accept")
                                }
                                OutlinedButton(onClick = { onDecideTransfer(request.id, false) }, modifier = Modifier.weight(1f), shape = CircleShape) {
                                    Text("Decline")
                                }
                            }
                        } else {
                            val senderColor = deviceSigilPrimaryColor(request.senderName)
                            val receivedFraction =
                                if (request.totalBytes > 0L) (request.receivedBytes.toFloat() / request.totalBytes).coerceIn(0f, 1f) else 0f
                            Text(
                                "${request.status.replaceFirstChar { it.uppercase() }} · ${formatFileSize(request.receivedBytes)} / ${formatFileSize(request.totalBytes)}",
                                color = senderColor,
                                fontFamily = JetBrainsMonoFamily(),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            ExpressiveProgressBar(
                                progress = receivedFraction,
                                style = progressBarStyle,
                                colorOverride = senderColor
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(
                                    formatSpeed(request.speedBytesPerSecond),
                                    color = senderColor,
                                    fontFamily = JetBrainsMonoFamily(),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                                Text(
                                    request.etaSeconds?.let { "${formatDuration(it)} left" } ?: "Calculating ETA…",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = JetBrainsMonoFamily(),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                            request.files.forEachIndexed { fileIndex, file ->
                                val fileReceived = request.fileReceivedBytes.getOrNull(fileIndex) ?: 0L
                                val fileFraction = if (file.size > 0L) {
                                    (fileReceived.toFloat() / file.size).coerceIn(0f, 1f)
                                } else if (request.status == "receiving") 0f else 1f
                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text(
                                            file.name,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontFamily = ManropeFamily(),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            "${(fileFraction * 100).toInt()}% · ${formatFileSize(fileReceived)} / ${formatFileSize(file.size)}",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontFamily = JetBrainsMonoFamily(),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                    ExpressiveProgressBar(progress = fileFraction, style = progressBarStyle)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Pond Radar hero + list toggle
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .lobbyReveal(1, key = "homeRadar"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionLabel("NEARBY RADAR")
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = CircleShape,
                    color = if (transportMode == DiscoveryTransportMode.WIFI_DIRECT) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier.lobbyPressable(shape = CircleShape) {
                        val next = if (transportMode == DiscoveryTransportMode.LAN_MDNS) {
                            DiscoveryTransportMode.WIFI_DIRECT
                        } else {
                            DiscoveryTransportMode.LAN_MDNS
                        }
                        onSelectTransportMode(next)
                    }
                ) {
                    Text(
                        text = if (transportMode == DiscoveryTransportMode.WIFI_DIRECT) "Wi-Fi Direct 5G" else "LAN Wi-Fi",
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (transportMode == DiscoveryTransportMode.WIFI_DIRECT) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                TextButton(onClick = { showDeviceListSheet = true }) {
                    Text(if (nearbyDevices.isEmpty()) "List view" else "List (${nearbyDevices.size})")
                }
            }
        }
        if (radarStyle == RadarStyle.CIRCUIT_FLASH) {
            CircuitFlashRadar(
                localDeviceName = localDeviceName,
                discoveryState = discoveryState,
                devices = if (running) nearbyDevices else emptyList(),
                selectedDevice = selectedDevice,
                isTrustedDevice = isTrustedDevice,
                onSelectDevice = { activePeerSheetDevice = it },
                onOpenOverflowSheet = { showDeviceListSheet = true },
                settings = circuitFlashSettings,
                transportMode = transportMode,
                serverStatus = status
            )
        } else {
            PondRadar(
                localDeviceName = localDeviceName,
                discoveryState = discoveryState,
                devices = if (running) nearbyDevices else emptyList(),
                selectedDevice = selectedDevice,
                isTrustedDevice = isTrustedDevice,
                onSelectDevice = { activePeerSheetDevice = it },
                onOpenOverflowSheet = { showDeviceListSheet = true },
                transportMode = transportMode,
                serverStatus = status
            )
        }
    }

    val linkNegotiation = remember(running, autoAdaptWifiLink, localWifiCapability, selectedDevice, nearbyDevices) {
        if (!running || !autoAdaptWifiLink) null
        else {
            val peerCap = (selectedDevice ?: nearbyDevices.firstOrNull { it.wifiCapability != null })?.wifiCapability
            WifiLinkNegotiation.negotiate(localWifiCapability, peerCap)
        }
    }
    if (linkNegotiation?.isSuboptimalOn24Ghz == true) {
        SettingsInfoCard(
            title = "Faster ${linkNegotiation.mutualLabel} link available",
            body = "Both devices support ${linkNegotiation.mutualLabel}, but the active link is 2.4 GHz" +
                (if (linkNegotiation.linkSpeedMbps > 0) " (${linkNegotiation.linkSpeedMbps} Mbps)" else "") +
                ". Switch Hotspot to 5 GHz for faster transfers, then revert when finished.",
            icon = PhosphorIcons.Bold.QrCode,
            accent = Color(0xFFFFB74D),
            actionLabel = "Hotspot",
            onAction = onOpenHotspotSettings
        )
    }

    // Bespoke Turn on / Live LoBBY power hero control
    LobbyPowerHeroControl(
        running = running,
        url = url,
        onClick = {
            feedback.playHaptic(HapticEvent.MEDIUM)
            onToggleServer()
        },
        modifier = Modifier
            .fillMaxWidth()
            .lobbyReveal(2, key = "homeActions")
    )

    // Recent strip (last 3 entries + See all)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .lobbyReveal(3, key = "homeRecent"),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("RECENT TRANSFERS")
                if (hasUnseenHistory) {
                    Box(Modifier.size(8.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                }
            }
            TextButton(onClick = onOpenHistory) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text("See all", fontWeight = FontWeight.SemiBold)
                    Icon(
                        imageVector = PhosphorIcons.Bold.ArrowRight,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
        val recent = historyEntries.take(3)
        if (recent.isEmpty()) {
            LobbySection {
                LobbyGroupItem(index = 0, count = 1, onClick = onOpenHistory) {
                    Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Icon(PhosphorIcons.Bold.Tray, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Text("No transfers yet · View history", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    }
                }
            }
        } else {
            LobbySection {
                recent.forEachIndexed { index, entry ->
                    LobbyGroupItem(index = index, count = recent.size, onClick = onOpenHistory) {
                        Row(
                            Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(entry.name, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium, maxLines = 1)
                                Text(
                                    "${entry.sender} · ${formatFileSize(entry.size)}",
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    fontFamily = JetBrainsMonoFamily(),
                                    fontSize = 11.sp
                                )
                            }
                            Text(
                                formatTimestamp(entry.timestamp).ifBlank { entry.status },
                                color = MaterialTheme.colorScheme.primary,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }

    // Consolidated WebDAV & Browser QR access card
    val homeThemeSpec = LocalLobbyThemeSpec.current
    val webdavCardShape = RoundedCornerShape(if (homeThemeSpec.isGlass) 20.dp else 18.dp)
    Box(Modifier.lobbyReveal(4, key = "homeBrowser")) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .let {
                    if (homeThemeSpec.isGlass) {
                        it.lobbyGlassSurface(webdavCardShape, homeThemeSpec, MaterialTheme.colorScheme.surfaceContainerLow)
                    } else it
                },
            shape = webdavCardShape,
            color = if (homeThemeSpec.isGlass) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerLow,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text("WebDAV & Browser access", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            when {
                                !webdavEnabled -> "Off · Tap to share via browser or WebDAV"
                                url != null -> url
                                else -> "Turn on LoBBY above for local browser link"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    LobbySwitch(checked = webdavEnabled, onCheckedChange = onToggleWebdav)
                }

                AnimatedVisibility(
                    visible = !webdavEnabled,
                    modifier = Modifier.align(Alignment.Start)
                ) {
                    TextButton(
                        onClick = {
                            feedback.selection()
                            onUseWebdavFallback()
                        }
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text("Having problems transferring? Use WebDAV mode instead", fontSize = 12.sp)
                            Icon(
                                imageVector = PhosphorIcons.Bold.ArrowRight,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = webdavEnabled) {
                    if (url != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                url,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(14.dp))
                                    .clickable { onOpenUrl(url) }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                color = MaterialTheme.colorScheme.primary,
                                fontFamily = JetBrainsMonoFamily(),
                                fontWeight = FontWeight.Normal,
                                textDecoration = TextDecoration.Underline
                            )
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(onClick = { feedback.selection(); onShowQr() }, modifier = Modifier.weight(1f), shape = CircleShape) {
                                    Icon(PhosphorIcons.Bold.QrCode, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("QR code")
                                }
                                OutlinedButton(onClick = { feedback.selection(); onCopyUrl(url) }, modifier = Modifier.weight(1f), shape = CircleShape) {
                                    Icon(PhosphorIcons.Bold.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy link")
                                }
                            }
                        }
                    } else {
                        Text(
                            "Turn on LoBBY above to generate a local HTTP address and QR code.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }

    if (showDeviceListSheet) {
        LobbySheet(onDismissRequest = { showDeviceListSheet = false }) {
            val closeSheet = LocalSheetClose.current
            SheetHeader(
                title = "Nearby devices",
                subtitle = if (nearbyDevices.isEmpty()) "Waiting for devices on the same network" else "${nearbyDevices.size} device(s) discovered",
                icon = PhosphorIcons.Bold.Broadcast
            )
            if (nearbyDevices.isEmpty()) {
                Text(
                    "Turn on LoBBY on another device connected to the same Wi-Fi or hotspot.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            } else {
                LobbySection {
                    nearbyDevices.forEachIndexed { index, device ->
                        val trusted = isTrustedDevice(device)
                        LobbyGroupItem(
                            index = index,
                            count = nearbyDevices.size,
                            selected = selectedDevice?.baseUrl == device.baseUrl,
                            onClick = {
                                closeSheet()
                                activePeerSheetDevice = device
                            }
                        ) {
                            Row(
                                Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                DeviceAvatarV2(
                                    name = device.name,
                                    trusted = trusted,
                                    platform = device.platform,
                                    size = 46.dp,
                                    state = if (selectedDevice?.baseUrl == device.baseUrl) AvatarState.Selected else AvatarState.Idle
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(device.name.removePrefix("LoBBY-"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                    Text(
                                        "${device.platform.label} · ${device.host}:${device.port}",
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontFamily = JetBrainsMonoFamily(),
                                        fontSize = 11.sp
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(if (trusted) "Send" else "Options", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    Icon(
                                        imageVector = PhosphorIcons.Bold.ArrowRight,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    activePeerSheetDevice?.let { peer ->
        val trusted = isTrustedDevice(peer)
        val isWifiDirectPending = peer.host.startsWith("p2p://")
        LobbySheet(onDismissRequest = { activePeerSheetDevice = null }) {
            val closeSheet = LocalSheetClose.current
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                DeviceAvatarV2(
                    name = peer.name,
                    trusted = trusted,
                    platform = peer.platform,
                    size = 56.dp,
                    state = if (selectedDevice?.baseUrl == peer.baseUrl) AvatarState.Selected else AvatarState.Idle
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        peer.name.removePrefix("LoBBY-"),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        if (isWifiDirectPending) "Wi-Fi Direct peer · ${peer.platform.label}"
                        else "${peer.platform.label} · ${peer.host}:${peer.port}",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = JetBrainsMonoFamily(),
                        fontSize = 12.sp
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = if (trusted) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = if (trusted) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                ) {
                    Text(
                        text = if (trusted) "Paired" else "Unpaired",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            if (isWifiDirectPending) {
                LobbyPrimaryButton(
                    text = "Connect Wi-Fi Direct",
                    icon = PhosphorIcons.Bold.Broadcast,
                    onClick = {
                        closeSheet()
                        onSelectDevice(peer)
                    }
                )
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!trusted) {
                        OutlinedButton(
                            onClick = {
                                feedback.selection()
                                closeSheet()
                                onPairDevice(peer)
                            },
                            enabled = !pairingInProgress,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(PhosphorIcons.Fill.ShieldCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (pairingInProgress) "Pairing…" else "Pair device",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    LobbyPrimaryButton(
                        text = "Send files",
                        icon = PhosphorIcons.Bold.PaperPlaneTilt,
                        onClick = {
                            closeSheet()
                            onSelectDevice(peer)
                        }
                    )
                }
            }
        }
    }
    }
    }
}

@Composable
private fun LobbyPowerHeroControl(
    running: Boolean,
    url: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val spec = LocalLobbyThemeSpec.current
    val shapeRadius by animateDpAsState(
        targetValue = when {
            spec.isGlass -> 22.dp
            running -> 28.dp
            else -> 22.dp
        },
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "powerRadius"
    )
    val cardShape = RoundedCornerShape(shapeRadius)
    val baseColor by animateColorAsState(
        targetValue = if (running) MaterialTheme.colorScheme.tertiaryContainer else MaterialTheme.colorScheme.primary,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "powerBg"
    )
    val fgColor by animateColorAsState(
        targetValue = if (running) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onPrimary,
        animationSpec = tween(320, easing = FastOutSlowInEasing),
        label = "powerFg"
    )
    val accentGlow = if (running) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onPrimary
    val iconScale by animateFloatAsState(
        targetValue = if (running) 1.08f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
        label = "powerIconScale"
    )

    val inf = rememberInfiniteTransition(label = "powerHero")
    val pulse by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "powerRing"
    )
    val shimmer by inf.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "powerShimmer"
    )

    Surface(
        modifier = modifier
            .height(74.dp)
            .lobbyPressable(shape = cardShape, onClick = onClick)
            .let {
                if (spec.isGlass) {
                    it.lobbyGlassSurface(
                        shape = cardShape,
                        spec = spec,
                        baseColor = baseColor,
                        fillAlpha = if (running) 0.78f else 0.88f
                    )
                } else it
            },
        shape = cardShape,
        color = if (spec.isGlass) Color.Transparent else baseColor,
        contentColor = fgColor,
        border = if (!spec.isGlass && running) BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)) else null
    ) {
        Box(Modifier.clip(cardShape)) {
            Canvas(Modifier.matchParentSize()) {
                if (running) {
                    val beamX = size.width * shimmer
                    drawRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color.Transparent,
                                accentGlow.copy(alpha = 0.14f),
                                Color.Transparent
                            ),
                            startX = beamX - size.width * 0.28f,
                            endX = beamX + size.width * 0.28f
                        )
                    )
                } else {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color.White.copy(alpha = 0.14f),
                                Color.Transparent
                            ),
                            start = Offset.Zero,
                            end = Offset(size.width * 0.65f, size.height)
                        )
                    )
                }
            }

            Row(
                modifier = Modifier
                    .matchParentSize()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(Modifier.size(46.dp), contentAlignment = Alignment.Center) {
                    if (running) {
                        Canvas(Modifier.matchParentSize()) {
                            val center = Offset(size.width / 2f, size.height / 2f)
                            drawCircle(
                                color = accentGlow.copy(alpha = (1f - pulse) * 0.42f),
                                radius = size.minDimension * (0.28f + 0.24f * pulse),
                                center = center
                            )
                        }
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (running) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.24f) else fgColor.copy(alpha = 0.18f),
                        contentColor = fgColor,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (running) PhosphorIcons.Bold.Broadcast else PhosphorIcons.Bold.Power,
                                contentDescription = null,
                                tint = fgColor,
                                modifier = Modifier
                                    .size(20.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    }
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = if (running) "LoBBY is Live" else "Turn on LoBBY",
                        color = fgColor,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = when {
                            running && url != null -> "$url · Tap to stop"
                            running -> "Discoverable nearby · Tap to stop"
                            else -> "Broadcast availability & receive files"
                        },
                        color = fgColor.copy(alpha = 0.80f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = CircleShape,
                    color = if (running) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f) else fgColor.copy(alpha = 0.18f),
                    contentColor = fgColor
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        if (running) {
                            Box(
                                Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.tertiary)
                            )
                            Text(
                                text = "STOP",
                                color = fgColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp
                            )
                        } else {
                            Text(
                                text = "GO",
                                color = fgColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                letterSpacing = 0.6.sp
                            )
                            Icon(
                                imageVector = PhosphorIcons.Bold.ArrowRight,
                                contentDescription = null,
                                tint = fgColor,
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun deriveCircuitFlashHomeScheme(
    base: ColorScheme,
    settings: CircuitFlashSettings
): ColorScheme {
    val signal = CircuitFlashSettings.parseHexColorOrNull(settings.signalHex) ?: return base
    val accent = CircuitFlashSettings.parseHexColorOrNull(settings.accentHex) ?: signal
    val isLightBg = base.surface.luminance() > 0.5f
    val primary = if (isLightBg && signal.luminance() > 0.55f) lerp(signal, Color(0xFF0A141C), 0.38f) else signal
    val tertiary = if (isLightBg && accent.luminance() > 0.55f) lerp(accent, Color(0xFF0A141C), 0.35f) else accent
    val onPrimary = if (primary.luminance() > 0.52f) Color(0xFF081216) else Color.White
    val onTertiary = if (tertiary.luminance() > 0.52f) Color(0xFF081216) else Color.White
    val primaryContainer = lerp(base.surfaceContainerHigh, primary, if (isLightBg) 0.25f else 0.30f)
    val tertiaryContainer = lerp(base.surfaceContainerHigh, tertiary, if (isLightBg) 0.24f else 0.28f)
    return base.copy(
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = if (isLightBg) Color(0xFF0A141C) else Color(0xFFF2FAFF),
        secondary = lerp(primary, tertiary, 0.5f),
        tertiary = tertiary,
        onTertiary = onTertiary,
        tertiaryContainer = tertiaryContainer,
        onTertiaryContainer = if (isLightBg) Color(0xFF0A141C) else Color(0xFFF2FAFF)
    )
}

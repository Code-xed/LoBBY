package app.localbridge.shared.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.DiscoveryTransportMode
import app.localbridge.shared.RemoteP2pHomeController
import app.localbridge.shared.RemoteP2pHomePanel
import app.localbridge.shared.RemoteP2pModeBar
import app.localbridge.shared.UnavailableRemoteP2pHomeController
import app.localbridge.shared.IncomingTransferInfo
import app.localbridge.shared.JetBrainsMonoFamily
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
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.LobbySheet
import app.localbridge.shared.components.LobbySwitch
import app.localbridge.shared.components.SettingsInfoCard
import app.localbridge.shared.brand.LobbyActiveLogoMark
import app.localbridge.shared.brand.LobbyBrandConfig
import app.localbridge.shared.history.HistoryFileCard
import app.localbridge.shared.receive.IncomingTransferCard
import app.localbridge.shared.design.LocalLobbyThemeSpec
import app.localbridge.shared.design.lobbyGlassSurface
import app.localbridge.shared.components.LocalSheetClose
import app.localbridge.shared.components.SheetHeader
import app.localbridge.shared.design.lobbyPressable
import app.localbridge.shared.design.lobbyReveal
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.home.CircuitFlashRadar
import app.localbridge.shared.home.CircuitFlashSettings
import app.localbridge.shared.home.DiscoveryUiState
import app.localbridge.shared.home.PondRadar
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.ArrowRight
import com.adamglin.phosphoricons.bold.Copy
import com.adamglin.phosphoricons.bold.PaperPlaneTilt
import com.adamglin.phosphoricons.bold.QrCode
import com.adamglin.phosphoricons.bold.ShieldCheck
import com.adamglin.phosphoricons.bold.Tray
import com.adamglin.phosphoricons.bold.Users
import com.adamglin.phosphoricons.bold.WifiHigh

/**
 * Discovery-centered Home screen (S1 / S2) powered by [PondRadar] and grouped sections.
 */
@Composable
fun HomeScreen(
    running: Boolean,
    status: String,
    url: String?,
    pairingRequests: List<PairingRequestUi>,
    incomingTransfers: List<IncomingTransferInfo>,
    nearbyDevices: List<DiscoveredDevice>,
    isTrustedDevice: (DiscoveredDevice) -> Boolean,
    progressBarStyle: ProgressBarStyle,
    historyEntries: List<TransferHistoryEntry>,
    hasUnseenHistory: Boolean,
    onDecidePairing: (nonce: String, accept: Boolean) -> Unit,
    onDecideTransfer: (id: String, accept: Boolean) -> Unit,
    onSetTransferPaused: (id: String, pause: Boolean) -> Unit = { _, _ -> },
    onOpenUrl: (String) -> Unit,
    onShowQr: () -> Unit,
    onCopyUrl: (String) -> Unit,
    onToggleServer: () -> Unit,
    onSelectDevice: (DiscoveredDevice) -> Unit,
    onOpenHistory: () -> Unit,
    localDeviceName: String = "This device",
    localAvatarId: String = "sigil",
    localAvatarColorId: String = "accent",
    localPlatform: DevicePlatform = DevicePlatform.ANDROID,
    selectedDevice: DiscoveredDevice? = null,
    formatTimestamp: (Long) -> String = { "" },
    radarStyle: RadarStyle = RadarStyle.CIRCUIT_FLASH,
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
    customLogoBitmap: ImageBitmap? = null,
    pairingInProgress: Boolean = false,
    onPairDevice: (DiscoveredDevice) -> Unit = {},
    onSelectHistoryEntry: (TransferHistoryEntry) -> Unit = {},
    onOpenHistoryEntry: (TransferHistoryEntry, share: Boolean) -> Unit = { _, _ -> },
    onDeleteHistoryEntry: (TransferHistoryEntry) -> Unit = {},
    remoteP2pController: RemoteP2pHomeController = UnavailableRemoteP2pHomeController,
    onCopyRemoteP2pText: (label: String, value: String) -> Unit = { _, _ -> },
    onPasteRemoteP2pClipboard: () -> String? = { null },
    onShareRemoteP2pText: (title: String, value: String) -> Unit = { _, _ -> },
    onShowRemoteP2pQr: (title: String, subtitle: String, token: String, shareText: String) -> Unit = { _, _, _, _ -> },
    onRemoteP2pPeerPaired: (String) -> Unit = {},
    onEditRemoteP2pPeer: (peerId: String, currentName: String, currentAddrs: List<String>) -> Unit = { _, _, _ -> }
) {
    val feedback = LocalFeedback.current
    val sheetScope = rememberCoroutineScope()
    var showDeviceListSheet by remember { mutableStateOf(false) }
    var activePeerSheetDevice by remember { mutableStateOf<DiscoveredDevice?>(null) }
    val remoteP2pActive = remoteP2pController.available &&
        transportMode == DiscoveryTransportMode.REMOTE_P2P
    val remoteP2pDevices = remember(remoteP2pController.available, remoteP2pController.state.trustedPeers) {
        if (remoteP2pController.available) {
            remoteP2pController.state.trustedPeers.map { it.toDiscoveredDevice() }
        } else {
            emptyList()
        }
    }
    val radarRunning = if (remoteP2pActive) remoteP2pController.state.running else running
    val radarStatus = if (remoteP2pActive) remoteP2pController.state.status else status
    val radarDevices = remember(transportMode, remoteP2pActive, remoteP2pDevices, nearbyDevices) {
        when {
            remoteP2pActive -> remoteP2pDevices
            transportMode == DiscoveryTransportMode.WIFI_DIRECT ->
                nearbyDevices.filter { it.host.startsWith("p2p://") }
            else ->
                nearbyDevices.filter {
                    !it.host.startsWith("remotep2p://") && !it.host.startsWith("p2p://")
                }
        }
    }
    val radarSelectedDevice = selectedDevice?.takeIf { sel ->
        radarDevices.any { it.host == sel.host && it.port == sel.port && it.deviceId == sel.deviceId }
    }
    androidx.compose.runtime.LaunchedEffect(transportMode) {
        activePeerSheetDevice = null
    }
    val radarToggle: () -> Unit = if (remoteP2pActive) {
        { sheetScope.launch { remoteP2pController.toggleNode() } }
    } else {
        onToggleServer
    }

    val discoveryState = remember(radarRunning, radarDevices.size, radarStatus, remoteP2pActive, remoteP2pController.state.startingOrStopping) {
        when {
            remoteP2pActive && remoteP2pController.state.startingOrStopping -> DiscoveryUiState.Starting
            !radarRunning && (radarStatus.contains("failed", ignoreCase = true) || radarStatus.contains("denied", ignoreCase = true)) ->
                DiscoveryUiState.Error(radarStatus)
            !radarRunning -> DiscoveryUiState.Off
            radarDevices.isEmpty() && radarStatus.startsWith("Starting", ignoreCase = true) -> DiscoveryUiState.Starting
            else -> DiscoveryUiState.Scanning(radarDevices.size)
        }
    }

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
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            LobbyActiveLogoMark(
                config = brandConfig,
                customLogoBitmap = customLogoBitmap,
                gridSizeOverride = 36,
                interactive = true,
                customCornerRadiusDp = 9,
                modifier = Modifier.height(31.dp)
            )
            Text(
                "oBBY",
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.8).sp,
                color = MaterialTheme.colorScheme.onBackground
            )
        }
        StatusPill(
            active = if (remoteP2pActive) remoteP2pController.state.running else running,
            activeText = "LIVE",
            idleText = "IDLE"
        )
    }

    // Needs attention: pairing requests
    AnimatedVisibility(visible = pairingRequests.isNotEmpty()) {
        LobbySection(title = "Pairing requests", accent = MaterialTheme.colorScheme.primary) {
            pairingRequests.forEachIndexed { index, request ->
                LobbyGroupItem(index = index, count = pairingRequests.size) {
                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(request.name, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Code ${request.code} · Match on sender before accepting",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            LobbyPrimaryButton(
                                text = "Accept & trust",
                                compact = true,
                                modifier = Modifier.weight(1f),
                                onClick = { onDecidePairing(request.nonce, true) }
                            )
                            LobbyOutlinedButton(
                                onClick = { onDecidePairing(request.nonce, false) },
                                destructive = true,
                                modifier = Modifier.weight(1f)
                            ) {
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
                    IncomingTransferCard(
                        request = request,
                        progressBarStyle = progressBarStyle,
                        onDecideTransfer = onDecideTransfer,
                        onTogglePause = onSetTransferPaused,
                        onPreviewFile = { file ->
                            historyEntries.firstOrNull { it.name == file.name }?.let { onOpenHistoryEntry(it, false) }
                        },
                        onShareFile = { file ->
                            historyEntries.firstOrNull { it.name == file.name }?.let { onOpenHistoryEntry(it, true) }
                        },
                        onDeleteFile = { file ->
                            historyEntries.firstOrNull { it.name == file.name }?.let { onDeleteHistoryEntry(it) }
                        }
                    )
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
        if (remoteP2pController.available) {
            RemoteP2pModeBar(
                selected = transportMode,
                onSelect = onSelectTransportMode
            )
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            SectionLabel(
                when {
                    remoteP2pActive -> "DIRECT P2P RADAR"
                    transportMode == DiscoveryTransportMode.WIFI_DIRECT -> "WI-FI DIRECT RADAR"
                    else -> "LAN RADAR"
                }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (!remoteP2pController.available) {
                    val homeChipSpec = LocalLobbyThemeSpec.current
                    val chipBase = if (transportMode == DiscoveryTransportMode.WIFI_DIRECT) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (homeChipSpec.isGlass) Color.Transparent else chipBase,
                        modifier = Modifier
                            .lobbyPressable(shape = CircleShape) {
                                val next = if (transportMode == DiscoveryTransportMode.LAN_MDNS) {
                                    DiscoveryTransportMode.WIFI_DIRECT
                                } else {
                                    DiscoveryTransportMode.LAN_MDNS
                                }
                                onSelectTransportMode(next)
                            }
                            .let {
                                if (homeChipSpec.isGlass) it.lobbyGlassSurface(CircleShape, homeChipSpec, chipBase, fillAlpha = 0.86f, strokeWidthDp = 0.85f) else it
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
                }
                TextButton(onClick = { showDeviceListSheet = true }) {
                    Text(if (radarDevices.isEmpty()) "List view" else "List (${radarDevices.size})")
                }
            }
        }
        if (radarStyle == RadarStyle.CIRCUIT_FLASH) {
            CircuitFlashRadar(
                localDeviceName = localDeviceName,
                discoveryState = discoveryState,
                devices = if (radarRunning) radarDevices else emptyList(),
                selectedDevice = radarSelectedDevice,
                isTrustedDevice = { it.host.startsWith("remotep2p://") || isTrustedDevice(it) },
                onSelectDevice = { activePeerSheetDevice = it },
                onOpenOverflowSheet = { showDeviceListSheet = true },
                settings = circuitFlashSettings,
                transportMode = transportMode,
                serverStatus = radarStatus,
                running = radarRunning,
                onToggleServer = radarToggle,
                localAvatarId = localAvatarId,
                localAvatarColorId = localAvatarColorId,
                localPlatform = localPlatform
            )
        } else {
            PondRadar(
                localDeviceName = localDeviceName,
                discoveryState = discoveryState,
                devices = if (radarRunning) radarDevices else emptyList(),
                selectedDevice = radarSelectedDevice,
                isTrustedDevice = { it.host.startsWith("remotep2p://") || isTrustedDevice(it) },
                onSelectDevice = { activePeerSheetDevice = it },
                onOpenOverflowSheet = { showDeviceListSheet = true },
                transportMode = transportMode,
                serverStatus = radarStatus,
                running = radarRunning,
                onToggleServer = radarToggle,
                localAvatarId = localAvatarId,
                localAvatarColorId = localAvatarColorId,
                localPlatform = localPlatform
            )
        }
        if (remoteP2pActive) {
            RemoteP2pHomePanel(
                controller = remoteP2pController,
                progressBarStyle = progressBarStyle,
                onCopyText = onCopyRemoteP2pText,
                onPasteClipboard = onPasteRemoteP2pClipboard,
                onShareText = onShareRemoteP2pText,
                onShowQrToken = onShowRemoteP2pQr,
                onPeerPaired = onRemoteP2pPeerPaired,
                showActiveTransferCard = false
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
            body = "Connected on 2.4 GHz" +
                (if (linkNegotiation.linkSpeedMbps > 0) " (${linkNegotiation.linkSpeedMbps} Mbps)" else "") +
                ". Switch Hotspot to 5 GHz for faster transfers.",
            icon = PhosphorIcons.Bold.WifiHigh,
            accent = Color(0xFFFFB74D),
            actionLabel = "Hotspot",
            onAction = onOpenHotspotSettings
        )
    }

    // Unified recent transfers card (up to 4 compact entries + View all)
    val recent = historyEntries.take(4)
    LobbySection(
        title = "Recent transfers",
        accent = MaterialTheme.colorScheme.primary,
        modifier = Modifier.lobbyReveal(3, key = "homeRecent")
    ) {
        if (recent.isEmpty()) {
            LobbyGroupItem(index = 0, count = 1, onClick = onOpenHistory) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(PhosphorIcons.Bold.Tray, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Text(
                        "No transfers yet",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp,
                        modifier = Modifier.weight(1f)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text("View all", color = MaterialTheme.colorScheme.primary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Icon(PhosphorIcons.Bold.ArrowRight, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
                    }
                }
            }
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                recent.forEach { entry ->
                    HistoryFileCard(
                        entry = entry,
                        timestampText = formatTimestamp(entry.timestamp),
                        onClick = { onSelectHistoryEntry(entry) }
                    )
                }
                LobbyGroupItem(index = 0, count = 1, onClick = onOpenHistory) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                "View all",
                                color = MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (hasUnseenHistory) {
                                Box(Modifier.size(7.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                "${historyEntries.size}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = JetBrainsMonoFamily(),
                                fontSize = 12.sp
                            )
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

    // Consolidated WebDAV & Browser QR access card (LAN / Wi-Fi Direct only; redundant in Direct P2P)
    if (!remoteP2pActive) {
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
                                !webdavEnabled -> "Off"
                                url != null -> url
                                running -> "Starting browser sharing…"
                                else -> "Turn on LoBBY to start browser sharing"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    LobbySwitch(checked = webdavEnabled, onCheckedChange = onToggleWebdav)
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
                                LobbyOutlinedButton(onClick = { feedback.selection(); onShowQr() }, modifier = Modifier.weight(1f)) {
                                    Icon(PhosphorIcons.Bold.QrCode, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("QR code")
                                }
                                LobbyOutlinedButton(onClick = { feedback.selection(); onCopyUrl(url) }, modifier = Modifier.weight(1f)) {
                                    Icon(PhosphorIcons.Bold.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy link")
                                }
                            }
                        }
                    } else {
                        Text(
                            "Turn on LoBBY to start browser sharing.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }
    }
    }

    if (showDeviceListSheet) {
        LobbySheet(onDismissRequest = { showDeviceListSheet = false }) {
            val closeSheet = LocalSheetClose.current
            SheetHeader(
                title = if (remoteP2pActive) "Paired P2P devices" else "Nearby devices",
                subtitle = if (radarDevices.isEmpty()) "None found" else "${radarDevices.size} found",
                icon = PhosphorIcons.Bold.Users
            )
            if (radarDevices.isEmpty()) {
                Text(
                    if (remoteP2pActive) "Invite a device below to add it to your Direct P2P radar."
                    else "Turn on LoBBY on another device on the same Wi-Fi or hotspot.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 13.sp
                )
            } else {
                LobbySection {
                    radarDevices.forEachIndexed { index, device ->
                        val trusted = device.host.startsWith("remotep2p://") || isTrustedDevice(device)
                        val isSelected = selectedDevice != null && (
                            (selectedDevice.deviceId != null && selectedDevice.deviceId == device.deviceId) ||
                                (selectedDevice.host == device.host && selectedDevice.port == device.port)
                            )
                        LobbyGroupItem(
                            index = index,
                            count = radarDevices.size,
                            selected = isSelected,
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
                                    avatarId = device.avatarId,
                                    avatarColorId = device.avatarColorId,
                                    state = if (isSelected) AvatarState.Selected else AvatarState.Idle
                                )
                                Column(Modifier.weight(1f)) {
                                    Text(device.name.removePrefix("LoBBY-"), fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                                    Text(
                                        when {
                                            device.host.startsWith("remotep2p://") -> "Direct P2P · paired"
                                            device.host.startsWith("p2p://") -> "Wi-Fi Direct · ${device.platform.label}"
                                            else -> "${device.platform.label} · ${device.host}:${device.port}"
                                        },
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
        val isRemoteP2pPeer = peer.host.startsWith("remotep2p://")
        val trusted = isRemoteP2pPeer || isTrustedDevice(peer)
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
                    avatarId = peer.avatarId,
                    avatarColorId = peer.avatarColorId,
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
                        when {
                            isRemoteP2pPeer -> "Direct P2P peer · Relay-free QUIC"
                            isWifiDirectPending -> "Wi-Fi Direct peer · ${peer.platform.label}"
                            else -> "${peer.platform.label} · ${peer.host}:${peer.port}"
                        },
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

            if (isRemoteP2pPeer) {
                val rawPeerId = peer.host.removePrefix("remotep2p://")
                val p2pMeta = remoteP2pController.state.trustedPeers.firstOrNull { it.peerId == rawPeerId }
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LobbyPrimaryButton(
                        text = "Send files",
                        icon = PhosphorIcons.Bold.PaperPlaneTilt,
                        onClick = {
                            closeSheet()
                            onSelectDevice(peer)
                        }
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LobbyOutlinedButton(
                            onClick = {
                                feedback.selection()
                                closeSheet()
                                sheetScope.launch { remoteP2pController.pingPeer(rawPeerId) }
                            },
                            enabled = remoteP2pController.state.running,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Ping", fontWeight = FontWeight.SemiBold)
                        }
                        LobbyOutlinedButton(
                            onClick = {
                                feedback.selection()
                                closeSheet()
                                sheetScope.launch { remoteP2pController.diagnosePeer(rawPeerId) }
                            },
                            enabled = remoteP2pController.state.running,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Diagnose", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        LobbyOutlinedButton(
                            onClick = {
                                feedback.selection()
                                closeSheet()
                                onEditRemoteP2pPeer(
                                    rawPeerId,
                                    p2pMeta?.effectiveName ?: peer.name,
                                    p2pMeta?.knownAddrs.orEmpty()
                                )
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Edit", fontWeight = FontWeight.SemiBold)
                        }
                        LobbyOutlinedButton(
                            onClick = {
                                feedback.selection()
                                closeSheet()
                                sheetScope.launch { remoteP2pController.revokePeer(rawPeerId) }
                            },
                            destructive = true,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Remove", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else if (isWifiDirectPending) {
                LobbyPrimaryButton(
                    text = "Connect Wi-Fi Direct",
                    icon = PhosphorIcons.Bold.WifiHigh,
                    onClick = {
                        closeSheet()
                        onSelectDevice(peer)
                    }
                )
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (!trusted) {
                        LobbyOutlinedButton(
                            onClick = {
                                feedback.selection()
                                closeSheet()
                                onPairDevice(peer)
                            },
                            enabled = !pairingInProgress,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                        ) {
                            Icon(PhosphorIcons.Bold.ShieldCheck, contentDescription = null, modifier = Modifier.size(18.dp))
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

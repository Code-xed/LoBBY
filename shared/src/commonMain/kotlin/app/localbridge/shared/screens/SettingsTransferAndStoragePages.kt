package app.localbridge.shared.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.DiscoveryTransportMode
import app.localbridge.shared.ExpressiveProgressBar
import app.localbridge.shared.JetBrainsMonoFamily
import app.localbridge.shared.ProgressBarStyle
import app.localbridge.shared.RemoteP2pDiagnosticsProvider
import app.localbridge.shared.RemoteP2pDiagnosticsSection
import app.localbridge.shared.RemoteP2pHomeController
import app.localbridge.shared.StorageSpaceInfo
import app.localbridge.shared.TransferProfile
import app.localbridge.shared.TransferTuning
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.UnavailableRemoteP2pDiagnosticsProvider
import app.localbridge.shared.UnavailableRemoteP2pHomeController
import app.localbridge.shared.WebdavInterfaceInfo
import app.localbridge.shared.WifiCapabilityInfo
import app.localbridge.shared.buildRemoteP2pPairUrl
import app.localbridge.shared.home.WebdavSecuritySettings
import app.localbridge.shared.components.AppearanceOptionRow
import app.localbridge.shared.components.AppearanceSummaryRow
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.components.LobbyExpressiveShape
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.LobbyTextField
import app.localbridge.shared.components.SettingsCategoryPage
import app.localbridge.shared.components.SettingsInfoCard
import app.localbridge.shared.components.SettingsPickerSheet
import app.localbridge.shared.components.SettingsRow
import app.localbridge.shared.components.SettingsSlider
import app.localbridge.shared.components.SettingsToggle
import app.localbridge.shared.formatFileSize
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Broadcast
import com.adamglin.phosphoricons.bold.Browsers
import com.adamglin.phosphoricons.bold.Code
import com.adamglin.phosphoricons.bold.Devices
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.Gauge
import com.adamglin.phosphoricons.bold.Globe
import com.adamglin.phosphoricons.bold.HardDrives
import com.adamglin.phosphoricons.bold.Lightning
import com.adamglin.phosphoricons.bold.Lock
import com.adamglin.phosphoricons.bold.Power
import com.adamglin.phosphoricons.bold.ShieldCheck
import com.adamglin.phosphoricons.bold.Sliders
import com.adamglin.phosphoricons.bold.WifiHigh
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun SettingsPerformancePage(
    performanceProfile: TransferProfile,
    performanceTuning: TransferTuning,
    onSelectProfile: (TransferProfile) -> Unit,
    onUpdateTuning: (TransferTuning) -> Unit,
    onToggleAdaptive: (Boolean) -> Unit,
    onToggleAutoBenchmark: (Boolean) -> Unit,
    nearbyDevices: List<DiscoveredDevice>,
    isTrustedDevice: (DiscoveredDevice) -> Boolean,
    benchmarkLoopback: Boolean,
    benchmarkDevice: DiscoveredDevice?,
    benchmarkPayloadMiB: Int,
    benchmarkFileName: String?,
    benchmarkFileSize: Long?,
    benchmarkRunning: Boolean,
    benchmarkStatus: String,
    latestBenchmarkHeadline: String?,
    recentBenchmarkHeadlines: List<String>,
    progressBarStyle: ProgressBarStyle,
    onSelectBenchmarkLoopback: () -> Unit,
    onSelectBenchmarkDevice: (DiscoveredDevice) -> Unit,
    onSelectBenchmarkSizeMiB: (Int) -> Unit,
    onPickBenchmarkFile: () -> Unit,
    onClearBenchmarkFile: () -> Unit,
    onRunBenchmark: () -> Unit,
    onCancelBenchmark: () -> Unit,
    onOpenDiagnostics: (() -> Unit)? = null,
    onBack: () -> Unit
) {
    var showProfilePicker by remember { mutableStateOf(false) }
    var showBenchmarkTargetPicker by remember { mutableStateOf(false) }
    var showPayloadSizePicker by remember { mutableStateOf(false) }

    val activeProfileSummary = if (performanceProfile == TransferProfile.CUSTOM) {
        "${performanceTuning.maxConnections} conn · ${performanceTuning.maxParallelFiles} files · ${performanceTuning.chunkSizeMiB} MiB"
    } else {
        val preset = TransferTuning.preset(performanceProfile)
        "${preset.maxConnections} conn · ${preset.maxParallelFiles} files · ${preset.chunkSizeMiB} MiB"
    }
    val benchmarkTargetLabel = when {
        benchmarkLoopback -> "This device (Loopback)"
        benchmarkDevice != null -> benchmarkDevice.name.removePrefix("LoBBY-")
        else -> "Select target device"
    }
    val benchmarkTargetSubtitle = when {
        benchmarkLoopback -> "127.0.0.1 · Local speed benchmark"
        benchmarkDevice != null -> "${benchmarkDevice.host}:${benchmarkDevice.port} · " +
            if (isTrustedDevice(benchmarkDevice)) "Paired" else "Pair in Transfers first"
        else -> "Choose a nearby or paired peer"
    }

    SettingsCategoryPage(
        title = "Transfer performance",
        subtitle = "",
        eyebrow = "ENGINE",
        icon = PhosphorIcons.Bold.Gauge,
        accent = Color(0xFF14B8A6),
        tileShape = LobbyExpressiveShape.COOKIE_7,
        onBack = onBack
    ) {
        LobbySection(title = "Speed profile", accent = Color(0xFF78909C)) {
            LobbyGroupItem(index = 0, count = 1) {
                AppearanceSummaryRow(
                    label = "Speed profile",
                    value = performanceProfile.title,
                    subtitle = activeProfileSummary,
                    onClick = { showProfilePicker = true }
                )
            }
        }

        if (performanceProfile == TransferProfile.CUSTOM) {
            LobbySection(title = "Custom limits", accent = Color(0xFF78909C)) {
                LobbyGroupItem(index = 0, count = 5) {
                    SettingsSlider(
                        title = "Maximum simultaneous files",
                        valueLabel = "${performanceTuning.maxParallelFiles}",
                        value = performanceTuning.maxParallelFiles.toFloat(),
                        valueRange = 1f..8f,
                        steps = 6,
                        onValueChange = { onUpdateTuning(performanceTuning.copy(maxParallelFiles = it.toInt()).normalized()) }
                    )
                }
                LobbyGroupItem(index = 1, count = 5) {
                    SettingsSlider(
                        title = "Connections per file",
                        valueLabel = "${performanceTuning.connectionsPerFile}",
                        value = performanceTuning.connectionsPerFile.toFloat(),
                        valueRange = 1f..8f,
                        steps = 6,
                        onValueChange = { onUpdateTuning(performanceTuning.copy(connectionsPerFile = it.toInt()).normalized()) }
                    )
                }
                LobbyGroupItem(index = 2, count = 5) {
                    SettingsSlider(
                        title = "Maximum total connections",
                        valueLabel = "${performanceTuning.maxConnections}",
                        value = performanceTuning.maxConnections.toFloat(),
                        valueRange = 1f..24f,
                        steps = 22,
                        onValueChange = { onUpdateTuning(performanceTuning.copy(maxConnections = it.toInt()).normalized()) }
                    )
                }
                LobbyGroupItem(index = 3, count = 5) {
                    SettingsSlider(
                        title = "Chunk size",
                        valueLabel = "${performanceTuning.chunkSizeMiB} MiB",
                        value = performanceTuning.chunkSizeMiB.toFloat(),
                        valueRange = 1f..32f,
                        steps = 30,
                        onValueChange = { onUpdateTuning(performanceTuning.copy(chunkSizeMiB = it.toInt()).normalized()) }
                    )
                }
                LobbyGroupItem(index = 4, count = 5) {
                    SettingsSlider(
                        title = "Per-worker buffer",
                        valueLabel = "${performanceTuning.bufferKiB} KiB",
                        value = performanceTuning.bufferKiB.toFloat(),
                        valueRange = 64f..1024f,
                        steps = 14,
                        onValueChange = { onUpdateTuning(performanceTuning.copy(bufferKiB = it.toInt()).normalized()) }
                    )
                }
            }
        }

        LobbySection(title = "Optimization", accent = Color(0xFF78909C)) {
            LobbyGroupItem(index = 0, count = 2) {
                SettingsToggle(
                    title = "Adaptive optimization",
                    subtitle = "Adjust worker concurrency automatically",
                    checked = performanceTuning.adaptive,
                    onCheckedChange = onToggleAdaptive
                )
            }
            LobbyGroupItem(index = 1, count = 2) {
                SettingsToggle(
                    title = "Use saved benchmark profiles",
                    subtitle = "Reuse measured settings per paired device",
                    checked = performanceTuning.automaticBenchmark,
                    onCheckedChange = onToggleAutoBenchmark
                )
            }
        }

        val benchmarkPeerTrusted = benchmarkLoopback || (benchmarkDevice?.let(isTrustedDevice) == true)
        LobbySection(title = "Benchmark target", accent = Color(0xFF78909C)) {
            LobbyGroupItem(index = 0, count = 1) {
                AppearanceSummaryRow(
                    label = "Target device",
                    value = benchmarkTargetLabel,
                    subtitle = benchmarkTargetSubtitle,
                    enabled = !benchmarkRunning,
                    onClick = { showBenchmarkTargetPicker = true }
                )
            }
        }

        LobbySection(title = "Benchmark payload", accent = Color(0xFF78909C)) {
            LobbyGroupItem(index = 0, count = 2) {
                AppearanceSummaryRow(
                    label = "Generated test size",
                    value = if (benchmarkFileName != null) "Custom file active" else "$benchmarkPayloadMiB MiB",
                    subtitle = if (benchmarkFileName != null) {
                        "Tap to switch back to synthetic MiB payload"
                    } else {
                        "In-memory throughput sample size"
                    },
                    enabled = !benchmarkRunning,
                    onClick = { showPayloadSizePicker = true }
                )
            }
            LobbyGroupItem(index = 1, count = 2) {
                SettingsRow(
                    title = benchmarkFileName ?: "Use a custom file",
                    subtitle = if (benchmarkFileName != null && benchmarkFileSize != null) {
                        "${formatFileSize(benchmarkFileSize)} · Capped at 16 MiB/chunk"
                    } else {
                        "Pick a real file to benchmark storage & transfer together"
                    },
                    icon = PhosphorIcons.Bold.File,
                    accent = Color(0xFF78909C),
                    trailing = if (benchmarkFileName != null) {
                        {
                            TextButton(enabled = !benchmarkRunning, onClick = onClearBenchmarkFile) {
                                Text("Reset")
                            }
                        }
                    } else null,
                    onClick = if (!benchmarkRunning) onPickBenchmarkFile else null
                )
            }
        }

        LobbySection(title = "Throughput test", accent = Color(0xFF78909C)) {
            val diagRowCount = if (onOpenDiagnostics != null) 1 else 0
            val benchGroupCount = (if (recentBenchmarkHeadlines.isEmpty()) 1 else 2) + diagRowCount
            LobbyGroupItem(index = 0, count = benchGroupCount) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    LobbyPrimaryButton(
                        text = if (benchmarkRunning) "Benchmarking…" else if (benchmarkLoopback) "Run loopback benchmark" else "Run network + storage benchmark",
                        icon = PhosphorIcons.Bold.Lightning,
                        loading = benchmarkRunning,
                        enabled = !benchmarkRunning && (benchmarkLoopback || (benchmarkDevice != null && benchmarkPeerTrusted)),
                        onClick = onRunBenchmark
                    )
                    if (benchmarkRunning) {
                        ExpressiveProgressBar(progress = 0.6f, style = progressBarStyle)
                        LobbyOutlinedButton(onClick = onCancelBenchmark, destructive = true, modifier = Modifier.fillMaxWidth()) {
                            Text("Cancel benchmark")
                        }
                    }
                    Text(benchmarkStatus, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    latestBenchmarkHeadline?.let { headline ->
                        Text(headline, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                }
            }
            if (recentBenchmarkHeadlines.isNotEmpty()) {
                LobbyGroupItem(index = 1, count = benchGroupCount) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Recent results", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                        recentBenchmarkHeadlines.forEach { headline ->
                            Text(
                                headline,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontFamily = JetBrainsMonoFamily(),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
            if (onOpenDiagnostics != null) {
                LobbyGroupItem(index = if (recentBenchmarkHeadlines.isEmpty()) 1 else 2, count = benchGroupCount) {
                    SettingsRow(
                        title = "Protocol self-test & logs",
                        subtitle = "Verify HTTP/WebDAV loopback handshake",
                        icon = PhosphorIcons.Bold.ShieldCheck,
                        accent = Color(0xFF64B5F6),
                        onClick = onOpenDiagnostics
                    )
                }
            }
        }
    }

    if (showProfilePicker) {
        SettingsPickerSheet(
            title = "Speed profile",
            icon = PhosphorIcons.Bold.Gauge,
            subtitle = "Limits act as ceilings; the scheduler may use fewer workers.",
            accent = Color(0xFF14B8A6),
            onDismissRequest = { showProfilePicker = false }
        ) {
            TransferProfile.values().forEach { preset ->
                val subtitle = if (preset == TransferProfile.CUSTOM) {
                    "Your saved custom sliders"
                } else {
                    val p = TransferTuning.preset(preset)
                    "${p.maxConnections} conn · ${p.maxParallelFiles} files · ${p.chunkSizeMiB} MiB chunks · ${p.bufferKiB} KiB"
                }
                AppearanceOptionRow(
                    title = preset.title,
                    subtitle = subtitle,
                    selected = performanceProfile == preset,
                    onClick = { onSelectProfile(preset) }
                )
            }
        }
    }

    if (showBenchmarkTargetPicker) {
        SettingsPickerSheet(
            title = "Benchmark target",
            icon = PhosphorIcons.Bold.Devices,
            subtitle = "Choose loopback or a paired peer for throughput testing.",
            accent = Color(0xFF14B8A6),
            onDismissRequest = { showBenchmarkTargetPicker = false }
        ) {
            AppearanceOptionRow(
                title = "This device (Loopback throughput)",
                subtitle = "127.0.0.1 · Local speed benchmark",
                selected = benchmarkLoopback,
                onClick = onSelectBenchmarkLoopback
            )
            nearbyDevices.forEach { peer ->
                val trusted = isTrustedDevice(peer)
                AppearanceOptionRow(
                    title = peer.name.removePrefix("LoBBY-"),
                    subtitle = "${peer.host}:${peer.port}",
                    selected = !benchmarkLoopback && benchmarkDevice?.baseUrl == peer.baseUrl,
                    onClick = { onSelectBenchmarkDevice(peer) },
                    badge = if (trusted) "Paired" else "Pair first",
                    leading = {
                        DeviceAvatarV2(
                            name = peer.name,
                            trusted = trusted,
                            platform = peer.platform,
                            size = 38.dp,
                            avatarId = peer.avatarId,
                            avatarColorId = peer.avatarColorId
                        )
                    }
                )
            }
        }
    }

    if (showPayloadSizePicker) {
        SettingsPickerSheet(
            title = "Generated test size",
            icon = PhosphorIcons.Bold.Lightning,
            subtitle = "Selecting a size replaces any custom benchmark file.",
            accent = Color(0xFF14B8A6),
            onDismissRequest = { showPayloadSizePicker = false }
        ) {
            listOf(1, 4, 8, 16).forEach { sizeMiB ->
                AppearanceOptionRow(
                    title = "$sizeMiB MiB",
                    subtitle = when (sizeMiB) {
                        1 -> "Quick latency check"
                        8 -> "Balanced multi-chunk sample"
                        16 -> "Sustained throughput test"
                        else -> "Standard benchmark payload"
                    },
                    selected = benchmarkFileName == null && benchmarkPayloadMiB == sizeMiB,
                    badge = if (sizeMiB == 8) "Default" else null,
                    onClick = { onSelectBenchmarkSizeMiB(sizeMiB) }
                )
            }
        }
    }
}

@Composable
internal fun SettingsTrustPage(
    receiveWithoutConfirmation: Boolean,
    autoAcceptTrusted: Boolean,
    trustedPeers: List<TrustedPeerInfo>,
    onToggleReceiveWithoutConfirmation: (Boolean) -> Unit,
    onToggleAutoAcceptTrusted: (Boolean) -> Unit,
    onRenamePeer: (TrustedPeerInfo) -> Unit,
    onRevokePeer: (TrustedPeerInfo) -> Unit,
    onRevokeAllPeers: () -> Unit,
    onBack: () -> Unit,
    remoteP2pController: RemoteP2pHomeController = UnavailableRemoteP2pHomeController,
    remoteP2pDiagnostics: RemoteP2pDiagnosticsProvider = UnavailableRemoteP2pDiagnosticsProvider,
    onCopyText: (label: String, value: String) -> Unit = { _, _ -> },
    onPasteClipboard: () -> String? = { null },
    onShareText: (title: String, value: String) -> Unit = { _, _ -> },
    onShowQrToken: (title: String, subtitle: String, token: String, shareText: String) -> Unit = { _, _, _, _ -> },
    onCopyLogs: (String) -> Unit = {}
) {
    SettingsCategoryPage(
        title = "Receiving & device trust",
        subtitle = "",
        eyebrow = "SECURITY",
        icon = PhosphorIcons.Bold.ShieldCheck,
        accent = Color(0xFF22C55E),
        tileShape = LobbyExpressiveShape.COOKIE_4,
        onBack = onBack
    ) {
        LobbySection(title = "Acceptance policy", accent = Color(0xFF5B7CFA)) {
            LobbyGroupItem(index = 0, count = 2) {
                SettingsToggle(
                    title = "Receive without confirmation",
                    subtitle = "Auto-accept from anyone on your network",
                    checked = receiveWithoutConfirmation,
                    onCheckedChange = onToggleReceiveWithoutConfirmation
                )
            }
            LobbyGroupItem(index = 1, count = 2) {
                SettingsToggle(
                    title = "Auto-accept trusted devices",
                    subtitle = "Skip prompts for paired devices",
                    checked = autoAcceptTrusted,
                    onCheckedChange = onToggleAutoAcceptTrusted
                )
            }
        }
        if (receiveWithoutConfirmation) {
            SettingsInfoCard(
                title = "Open network warning",
                body = "Anyone on your network can send you files without asking.",
                icon = PhosphorIcons.Bold.Lock,
                accent = Color(0xFFFFB74D)
            )
        }
        LobbySection(title = "Paired devices (${trustedPeers.size})", accent = Color(0xFF5B7CFA)) {
            if (trustedPeers.isEmpty()) {
                LobbyGroupItem(index = 0, count = 1) {
                    Text(
                        "No paired devices yet. Pair from the Transfer screen.",
                        modifier = Modifier.padding(16.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                }
            } else {
                trustedPeers.forEachIndexed { index, peer ->
                    val isDirectP2p = peer.deviceId.startsWith("remotep2p:")
                    LobbyGroupItem(index = index, count = trustedPeers.size) {
                        Row(
                            Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            DeviceAvatarV2(
                                name = peer.name,
                                trusted = true,
                                size = 40.dp,
                                avatarId = peer.avatarId,
                                avatarColorId = peer.avatarColorId
                            )
                            Column(Modifier.weight(1f)) {
                                Text(peer.name, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
                                if (isDirectP2p) {
                                    Text(
                                        text = "Direct P2P · ${peer.deviceId.removePrefix("remotep2p:")}",
                                        color = Color(0xFF38BDF8),
                                        fontFamily = JetBrainsMonoFamily(),
                                        fontSize = 10.sp
                                    )
                                } else {
                                    Text(
                                        text = peer.deviceId,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontFamily = JetBrainsMonoFamily(),
                                        fontSize = 10.sp
                                    )
                                }
                            }
                            TextButton(onClick = { onRenamePeer(peer) }) { Text("Rename") }
                            TextButton(onClick = { onRevokePeer(peer) }) { Text("Revoke") }
                        }
                    }
                }
            }
        }
        if (remoteP2pController.available) {
            SettingsDirectP2pSection(
                controller = remoteP2pController,
                onCopyText = onCopyText,
                onPasteClipboard = onPasteClipboard,
                onShareText = onShareText,
                onShowQrToken = onShowQrToken
            )
        }
        RemoteP2pDiagnosticsSection(
            provider = remoteP2pDiagnostics,
            onCopyLogs = onCopyLogs
        )
        if (trustedPeers.size > 1) {
            LobbyOutlinedButton(onClick = onRevokeAllPeers, destructive = true, modifier = Modifier.fillMaxWidth()) {
                Text("Revoke all trusted devices")
            }
        }
    }
}

@Composable
private fun SettingsDirectP2pSection(
    controller: RemoteP2pHomeController,
    onCopyText: (label: String, value: String) -> Unit,
    onPasteClipboard: () -> String?,
    onShareText: (title: String, value: String) -> Unit,
    onShowQrToken: (title: String, subtitle: String, token: String, shareText: String) -> Unit
) {
    if (!controller.available) return
    val scope = rememberCoroutineScope()
    val state = controller.state
    var inviteInput by remember { mutableStateOf("") }

    LaunchedEffect(controller.available, state.running) {
        while (controller.available && state.running) {
            controller.refreshPeers()
            delay(1000)
        }
    }

    LobbySection(title = "Direct P2P", accent = Color(0xFF38BDF8)) {
        LobbyGroupItem(index = 0, count = 2) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = state.lastError ?: state.status,
                    color = if (state.lastError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Medium
                )
                if (state.peerId.isNotBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = state.peerId,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontFamily = JetBrainsMonoFamily(),
                            fontSize = 11.sp,
                            maxLines = 1,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { onCopyText("Peer ID", state.peerId) }) { Text("Copy ID") }
                    }
                }
                LobbyPrimaryButton(
                    text = if (state.running) "Stop Direct P2P node" else "Start Direct P2P node",
                    loading = state.startingOrStopping,
                    enabled = !state.startingOrStopping,
                    onClick = { scope.launch { controller.toggleNode() } }
                )
            }
        }
        LobbyGroupItem(index = 1, count = 2) {
            SettingsToggle(
                title = "Internet discovery (DHT & UPnP)",
                subtitle = if (state.running) "Restart node to apply changes" else "Resolve paired peers across networks",
                checked = state.internetDiscoveryEnabled,
                onCheckedChange = { controller.setInternetDiscovery(it) },
                icon = PhosphorIcons.Bold.Globe,
                accent = Color(0xFF38BDF8)
            )
        }
    }

    LobbySection(title = "Pair a Direct P2P device", accent = Color(0xFF64B5F6)) {
        LobbyGroupItem(index = 0, count = 1) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                LobbyPrimaryButton(
                    text = "Share invite link",
                    enabled = state.running && !state.startingOrStopping,
                    onClick = {
                        scope.launch {
                            val token = controller.createInvitation()
                            if (!token.isNullOrBlank()) {
                                val link = buildRemoteP2pPairUrl(token)
                                onShareText(
                                    "LoBBY P2P invite",
                                    "Join me on LoBBY Direct P2P:\n$link\n\nCode:\n$token"
                                )
                            }
                        }
                    }
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LobbyOutlinedButton(
                        enabled = state.running || state.lastInvitation.isNotBlank(),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            scope.launch {
                                val token = state.lastInvitation.ifBlank {
                                    controller.createInvitation().orEmpty()
                                }
                                if (token.isNotBlank()) {
                                    onCopyText("Invite link", buildRemoteP2pPairUrl(token))
                                }
                            }
                        }
                    ) { Text("Copy link") }
                    LobbyOutlinedButton(
                        enabled = state.running,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            scope.launch {
                                val token = state.lastInvitation.ifBlank {
                                    controller.createInvitation().orEmpty()
                                }
                                if (token.isNotBlank()) {
                                    val link = buildRemoteP2pPairUrl(token)
                                    onShowQrToken(
                                        "Pair with LoBBY P2P",
                                        "Waiting for peer · single-use (10 min)",
                                        token,
                                        "Join me on LoBBY Direct P2P:\n$link\n\nCode:\n$token"
                                    )
                                }
                            }
                        }
                    ) { Text("QR code") }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LobbyTextField(
                        value = inviteInput,
                        onValueChange = { inviteInput = it },
                        label = { Text("Paste invite link or code") },
                        placeholder = { Text("https://… or lobby-pair-v1:…") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = {
                        onPasteClipboard()?.trim()?.takeIf { it.isNotEmpty() }?.let { inviteInput = it }
                    }) { Text("Paste") }
                }
                if (inviteInput.isNotBlank()) {
                    LobbyPrimaryButton(
                        text = "Pair now",
                        enabled = state.running,
                        onClick = {
                            val raw = inviteInput.trim()
                            scope.launch {
                                controller.acceptInvitation(raw)
                                inviteInput = ""
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
internal fun SettingsStoragePage(
    running: Boolean,
    allFilesSupported: Boolean,
    allFilesMode: Boolean,
    allFilesGranted: Boolean,
    allFilesPathDisplay: String,
    safPathDisplay: String,
    sharePath: String,
    webdavServeFolderDisplay: String,
    hasCustomWebdavServeFolder: Boolean,
    webdavInterfaces: List<WebdavInterfaceInfo>,
    selectedWebdavInterface: String,
    webdavEnabled: Boolean,
    sitePathDisplay: String,
    storageSpaceInfo: StorageSpaceInfo?,
    onToggleAllFilesMode: (Boolean) -> Unit,
    onManageAllFiles: () -> Unit,
    onBrowseAllFilesFolder: () -> Unit,
    onChooseSafFolder: () -> Unit,
    onSharePathChange: (String) -> Unit,
    onChooseWebdavServeFolder: () -> Unit,
    onResetWebdavServeFolder: () -> Unit,
    onSelectWebdavInterface: (String) -> Unit,
    onOpenWebviewPreview: () -> Unit,
    onToggleWebdav: (Boolean) -> Unit,
    webdavSecurity: WebdavSecuritySettings = WebdavSecuritySettings(),
    webdavHttpsActive: Boolean = false,
    webdavHttpsPort: Int? = null,
    onUpdateWebdavSecurity: (WebdavSecuritySettings) -> Unit = {},
    onPickWebdavCertificate: () -> Unit = {},
    onClearWebdavCertificate: () -> Unit = {},
    onChooseWebsiteFolder: () -> Unit,
    onBack: () -> Unit
) {
    var showWebdavThemePicker by remember { mutableStateOf(false) }
    val activeWebdavTheme = webdavInterfaces.firstOrNull { it.id == selectedWebdavInterface }

    SettingsCategoryPage(
        title = "Storage & WebDAV UI",
        subtitle = "",
        eyebrow = "STORAGE",
        icon = PhosphorIcons.Bold.HardDrives,
        accent = Color(0xFFF97316),
        tileShape = LobbyExpressiveShape.SUNNY,
        onBack = onBack,
        footerTip = "Turn off sharing to change folder settings."
    ) {
        LobbySection(title = "Shared folder", accent = Color(0xFF7C8CFF)) {
            val folderCount = if (allFilesMode && allFilesGranted) 4 else 3
            LobbyGroupItem(index = 0, count = folderCount) {
                SettingsToggle(
                    title = "All Files Access (Android 11+)",
                    subtitle = "Direct folder access without SAF",
                    checked = allFilesMode,
                    enabled = allFilesSupported && !running,
                    onCheckedChange = onToggleAllFilesMode
                )
            }
            if (allFilesMode) {
                LobbyGroupItem(index = 1, count = folderCount) {
                    SettingsRow(
                        title = if (allFilesGranted) "Browse internal storage" else "Grant All Files Access",
                        subtitle = allFilesPathDisplay,
                        icon = PhosphorIcons.Bold.HardDrives,
                        accent = Color(0xFF7C8CFF),
                        onClick = if (!running) onManageAllFiles else null
                    )
                }
                if (allFilesGranted) {
                    LobbyGroupItem(index = 2, count = folderCount) {
                        SettingsRow(
                            title = "Change shared folder",
                            subtitle = "Pick where received files are saved",
                            icon = PhosphorIcons.Bold.FolderOpen,
                            accent = Color(0xFF7C8CFF),
                            onClick = if (!running) onBrowseAllFilesFolder else null
                        )
                    }
                }
            } else {
                LobbyGroupItem(index = 1, count = folderCount) {
                    SettingsRow(
                        title = "Choose shared folder (SAF)",
                        subtitle = safPathDisplay,
                        icon = PhosphorIcons.Bold.FolderOpen,
                        accent = Color(0xFF7C8CFF),
                        onClick = if (!running) onChooseSafFolder else null
                    )
                }
            }
            LobbyGroupItem(index = folderCount - 1, count = folderCount) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LobbyTextField(
                        value = sharePath,
                        onValueChange = onSharePathChange,
                        enabled = !running,
                        singleLine = true,
                        label = { Text("Share URL path") },
                        supportingText = { Text("Example: /files") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }

        LobbySection(title = "WebDAV web interface", accent = Color(0xFF7C8CFF)) {
            LobbyGroupItem(index = 0, count = 3) {
                SettingsRow(
                    title = "WebDAV serve folder",
                    subtitle = webdavServeFolderDisplay,
                    icon = PhosphorIcons.Bold.Browsers,
                    accent = Color(0xFF7C8CFF),
                    trailing = if (hasCustomWebdavServeFolder) {
                        {
                            TextButton(enabled = !running, onClick = onResetWebdavServeFolder) {
                                Text("Reset")
                            }
                        }
                    } else null,
                    onClick = if (!running) onChooseWebdavServeFolder else null
                )
            }
            LobbyGroupItem(index = 1, count = 3) {
                AppearanceSummaryRow(
                    label = "Browser theme",
                    value = activeWebdavTheme?.name ?: if (webdavInterfaces.isEmpty()) "Default" else selectedWebdavInterface,
                    subtitle = activeWebdavTheme?.id ?: if (webdavInterfaces.isEmpty()) "No custom themes found; using default" else null,
                    enabled = webdavInterfaces.isNotEmpty(),
                    onClick = { showWebdavThemePicker = true }
                )
            }
            LobbyGroupItem(index = 2, count = 3) {
                SettingsRow(
                    title = "Preview in WebView",
                    subtitle = "Open the active browser UI in-app",
                    icon = PhosphorIcons.Bold.Globe,
                    accent = Color(0xFF7C8CFF),
                    onClick = onOpenWebviewPreview
                )
            }
        }

        LobbySection(title = "WebDAV browser safeguard", accent = Color(0xFF7C8CFF)) {
            LobbyGroupItem(index = 0, count = 1) {
                SettingsToggle(
                    title = "WebDAV browser mode",
                    subtitle = "Serve files to browsers and WebDAV clients on the local network",
                    checked = webdavEnabled,
                    onCheckedChange = onToggleWebdav
                )
            }
        }

        LobbySection(title = "WebDAV sign-in", accent = Color(0xFF7C8CFF)) {
            val authRows = if (webdavSecurity.requireAuth) 2 else 1
            LobbyGroupItem(index = 0, count = authRows) {
                SettingsToggle(
                    title = "Require sign-in",
                    subtitle = "HTTP Basic auth for browsers and WebDAV clients",
                    checked = webdavSecurity.requireAuth,
                    enabled = !running,
                    onCheckedChange = {
                        onUpdateWebdavSecurity(webdavSecurity.copy(requireAuth = it))
                    }
                )
            }
            if (webdavSecurity.requireAuth) {
                LobbyGroupItem(index = 1, count = authRows) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        LobbyTextField(
                            value = webdavSecurity.username,
                            onValueChange = {
                                onUpdateWebdavSecurity(webdavSecurity.copy(username = it))
                            },
                            enabled = !running,
                            singleLine = true,
                            label = { Text("Username") },
                            modifier = Modifier.fillMaxWidth()
                        )
                        LobbyTextField(
                            value = webdavSecurity.password,
                            onValueChange = {
                                onUpdateWebdavSecurity(webdavSecurity.copy(password = it))
                            },
                            enabled = !running,
                            singleLine = true,
                            label = { Text("Password") },
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (!webdavSecurity.authConfigured) {
                            Text(
                                "Enter both a username and a password before starting sharing.",
                                color = MaterialTheme.colorScheme.error,
                                fontSize = 12.sp
                            )
                        }
                    }
                }
            }
        }

        LobbySection(title = "WebDAV HTTPS", accent = Color(0xFF7C8CFF)) {
            LobbyGroupItem(index = 0, count = 3) {
                SettingsToggle(
                    title = "Serve WebDAV over HTTPS",
                    subtitle = "Uses your own PKCS#12 (.p12/.pfx) certificate",
                    checked = webdavSecurity.httpsEnabled,
                    enabled = !running && webdavSecurity.certificateLabel != null,
                    onCheckedChange = {
                        onUpdateWebdavSecurity(webdavSecurity.copy(httpsEnabled = it))
                    }
                )
            }
            LobbyGroupItem(index = 1, count = 3) {
                SettingsRow(
                    title = "Certificate",
                    subtitle = webdavSecurity.certificateLabel ?: "No .p12 certificate selected",
                    icon = PhosphorIcons.Bold.ShieldCheck,
                    accent = Color(0xFF7C8CFF),
                    trailing = if (webdavSecurity.certificateLabel != null) {
                        {
                            TextButton(enabled = !running, onClick = onClearWebdavCertificate) {
                                Text("Remove")
                            }
                        }
                    } else null,
                    onClick = if (!running) onPickWebdavCertificate else null
                )
            }
            LobbyGroupItem(index = 2, count = 3) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    LobbyTextField(
                        value = webdavSecurity.certificatePassword,
                        onValueChange = {
                            onUpdateWebdavSecurity(webdavSecurity.copy(certificatePassword = it))
                        },
                        enabled = !running && webdavSecurity.httpsEnabled,
                        singleLine = true,
                        label = { Text("Certificate password") },
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (webdavSecurity.httpsEnabled) {
                        Text(
                            if (webdavHttpsActive) {
                                "HTTPS listener active${webdavHttpsPort?.let { " on port $it" } ?: ""}."
                            } else {
                                "Not active yet. Restart sharing to apply. WebDAV stays off if the certificate cannot be read."
                            },
                            color = if (webdavHttpsActive) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                    }
                    Text(
                        "Native LoBBY transfers always stay on the encrypted LAN protocol; these options only affect the browser/WebDAV endpoint.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 11.sp
                    )
                }
            }
        }

        LobbySection(title = "Pluggable website", accent = Color(0xFF7C8CFF)) {
            LobbyGroupItem(index = 0, count = 1) {
                SettingsRow(
                    title = "Choose website folder",
                    subtitle = sitePathDisplay,
                    icon = PhosphorIcons.Bold.Code,
                    accent = Color(0xFF7C8CFF),
                    onClick = if (!running) onChooseWebsiteFolder else null
                )
            }
        }

        if (storageSpaceInfo != null) {
            val usedBytes = (storageSpaceInfo.totalBytes - storageSpaceInfo.freeBytes).coerceAtLeast(0L)
            LobbySection(title = "Storage information", accent = Color(0xFF7C8CFF)) {
                LobbyGroupItem(index = 0, count = 1) {
                    SettingsRow(
                        title = "${formatFileSize(storageSpaceInfo.freeBytes)} available",
                        subtitle = "${formatFileSize(usedBytes)} used of ${formatFileSize(storageSpaceInfo.totalBytes)}",
                        icon = PhosphorIcons.Bold.HardDrives,
                        accent = Color(0xFF7C8CFF)
                    )
                }
            }
        }
    }

    if (showWebdavThemePicker && webdavInterfaces.isNotEmpty()) {
        SettingsPickerSheet(
            title = "Browser theme",
            icon = PhosphorIcons.Bold.Browsers,
            subtitle = "Choose the web UI served to browsers and WebDAV clients.",
            accent = Color(0xFF7C8CFF),
            onDismissRequest = { showWebdavThemePicker = false }
        ) {
            webdavInterfaces.forEach { option ->
                AppearanceOptionRow(
                    title = option.name,
                    subtitle = option.id,
                    selected = selectedWebdavInterface == option.id,
                    onClick = { onSelectWebdavInterface(option.id) }
                )
            }
        }
    }
}

@Composable
internal fun SettingsDiscoveryPage(
    transportMode: DiscoveryTransportMode,
    running: Boolean,
    touchToShareAvailable: Boolean,
    touchToShareEnabled: Boolean,
    autoAdaptWifiLink: Boolean,
    localWifiCapability: WifiCapabilityInfo?,
    autoStopMinutes: Int,
    onSelectTransportMode: (DiscoveryTransportMode) -> Unit,
    onToggleServer: () -> Unit,
    onToggleTouchToShare: (Boolean) -> Unit,
    onToggleAutoAdaptWifiLink: (Boolean) -> Unit,
    onSelectAutoStopMinutes: (Int) -> Unit,
    onOpenHotspotSettings: () -> Unit,
    onBack: () -> Unit
) {
    var showTransportPicker by remember { mutableStateOf(false) }
    var showAutoOffPicker by remember { mutableStateOf(false) }

    SettingsCategoryPage(
        title = "Discovery",
        subtitle = "",
        eyebrow = "NETWORK",
        icon = PhosphorIcons.Bold.Broadcast,
        accent = Color(0xFF38BDF8),
        tileShape = LobbyExpressiveShape.COOKIE_10,
        onBack = onBack
    ) {
        LobbySection(title = "Transport mode", accent = Color(0xFF26A69A)) {
            LobbyGroupItem(index = 0, count = 1) {
                AppearanceSummaryRow(
                    label = "Transport mode",
                    value = transportMode.title,
                    subtitle = transportMode.subtitle,
                    onClick = { showTransportPicker = true }
                )
            }
        }
        LobbySection(title = "Visibility", accent = Color(0xFF26A69A)) {
            val visCount = if (touchToShareAvailable) 2 else 1
            LobbyGroupItem(index = 0, count = visCount) {
                SettingsToggle(
                    title = "Visible to nearby devices",
                    subtitle = "Advertise this device on your local network",
                    checked = running,
                    onCheckedChange = { onToggleServer() }
                )
            }
            if (touchToShareAvailable) {
                LobbyGroupItem(index = 1, count = visCount) {
                    SettingsToggle(
                        title = "Touch to share",
                        subtitle = "Hold two LoBBY devices together to start",
                        checked = touchToShareEnabled,
                        onCheckedChange = onToggleTouchToShare
                    )
                }
            }
        }
        LobbySection(title = "Auto-off", accent = Color(0xFF26A69A)) {
            LobbyGroupItem(index = 0, count = 1) {
                AppearanceSummaryRow(
                    label = "Inactivity timer",
                    value = if (autoStopMinutes == 0) "Never" else "After $autoStopMinutes min",
                    subtitle = "Counts native transfers, WebDAV, and browser requests. Active transfers postpone shutdown.",
                    onClick = { showAutoOffPicker = true }
                )
            }
        }
        LobbySection(title = "Wi-Fi speed tips", accent = Color(0xFF26A69A)) {
            LobbyGroupItem(index = 0, count = 3) {
                SettingsToggle(
                    title = "Advise faster Wi-Fi band",
                    subtitle = "Suggest 5 GHz or Wi-Fi 6 when available",
                    checked = autoAdaptWifiLink,
                    onCheckedChange = onToggleAutoAdaptWifiLink
                )
            }
            LobbyGroupItem(index = 1, count = 3) {
                SettingsRow(
                    title = "Local Wi-Fi hardware",
                    subtitle = localWifiCapability?.summaryLabel ?: "Probing Wi-Fi radio…",
                    icon = PhosphorIcons.Bold.WifiHigh,
                    accent = Color(0xFF26A69A)
                )
            }
            LobbyGroupItem(index = 2, count = 3) {
                SettingsRow(
                    title = "Hotspot settings",
                    subtitle = "Switch between 2.4 GHz and 5 GHz",
                    icon = PhosphorIcons.Bold.Sliders,
                    accent = Color(0xFF26A69A),
                    onClick = onOpenHotspotSettings
                )
            }
        }
    }

    if (showTransportPicker) {
        SettingsPickerSheet(
            title = "Transport mode",
            icon = PhosphorIcons.Bold.Broadcast,
            subtitle = "Choose how LoBBY discovers and connects to devices.",
            accent = Color(0xFF38BDF8),
            onDismissRequest = { showTransportPicker = false }
        ) {
            DiscoveryTransportMode.values().forEach { mode ->
                AppearanceOptionRow(
                    title = mode.title,
                    subtitle = mode.subtitle,
                    selected = transportMode == mode,
                    onClick = { onSelectTransportMode(mode) }
                )
            }
        }
    }

    if (showAutoOffPicker) {
        SettingsPickerSheet(
            title = "Auto-off timer",
            icon = PhosphorIcons.Bold.Power,
            subtitle = "Stop sharing after a period without native transfers or WebDAV/browser traffic.",
            accent = Color(0xFF26A69A),
            onDismissRequest = { showAutoOffPicker = false }
        ) {
            listOf(0, 5, 15, 30, 60).forEach { minutes ->
                AppearanceOptionRow(
                    title = if (minutes == 0) "Never" else "After $minutes min",
                    subtitle = when (minutes) {
                        0 -> "Keep LoBBY visible until you stop it"
                        else -> "Counts native transfers, WebDAV, and browser requests"
                    },
                    selected = autoStopMinutes == minutes,
                    badge = if (minutes == 15) "Recommended" else null,
                    onClick = { onSelectAutoStopMinutes(minutes) }
                )
            }
        }
    }
}

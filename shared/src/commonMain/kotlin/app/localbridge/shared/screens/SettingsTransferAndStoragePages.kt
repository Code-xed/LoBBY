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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.DiscoveryTransportMode
import app.localbridge.shared.ExpressiveProgressBar
import app.localbridge.shared.JetBrainsMonoFamily
import app.localbridge.shared.PerformanceProfileSelector
import app.localbridge.shared.ProgressBarStyle
import app.localbridge.shared.StorageSpaceInfo
import app.localbridge.shared.TransferProfile
import app.localbridge.shared.TransferTuning
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.WebdavInterfaceInfo
import app.localbridge.shared.WifiCapabilityInfo
import app.localbridge.shared.components.LobbyFilterChip
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.LobbyTextField
import app.localbridge.shared.components.SettingsCategoryPage
import app.localbridge.shared.components.SettingsInfoCard
import app.localbridge.shared.components.SettingsRow
import app.localbridge.shared.components.SettingsSelectable
import app.localbridge.shared.components.SettingsSlider
import app.localbridge.shared.components.SettingsToggle
import app.localbridge.shared.formatFileSize
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Broadcast
import com.adamglin.phosphoricons.bold.Browsers
import com.adamglin.phosphoricons.bold.Code
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.Gauge
import com.adamglin.phosphoricons.bold.Globe
import com.adamglin.phosphoricons.bold.HardDrives
import com.adamglin.phosphoricons.bold.Lightning
import com.adamglin.phosphoricons.bold.Lock
import com.adamglin.phosphoricons.bold.ShieldCheck
import com.adamglin.phosphoricons.bold.Sliders
import com.adamglin.phosphoricons.bold.Users
import com.adamglin.phosphoricons.bold.WifiHigh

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
    onBack: () -> Unit
) {
    SettingsCategoryPage(
        title = "Transfer performance",
        subtitle = "Speed profiles, parallel worker limits, and live pair throughput benchmarking.",
        eyebrow = "ENGINE",
        icon = PhosphorIcons.Bold.Gauge,
        accent = Color(0xFF78909C),
        onBack = onBack
    ) {
        LobbySection(title = "Speed profile", accent = Color(0xFF78909C)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Choose a speed profile or customize parallel file & chunk connections. No artificial bandwidth cap.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 12.sp
                )
                PerformanceProfileSelector(selectedProfile = performanceProfile, onSelectProfile = onSelectProfile)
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
                    subtitle = "Dynamically adjust worker concurrency during transfers.",
                    checked = performanceTuning.adaptive,
                    onCheckedChange = onToggleAdaptive
                )
            }
            LobbyGroupItem(index = 1, count = 2) {
                SettingsToggle(
                    title = "Use saved pair benchmark profiles",
                    subtitle = "Reuse optimal connection counts measured for each paired device.",
                    checked = performanceTuning.automaticBenchmark,
                    onCheckedChange = onToggleAutoBenchmark
                )
            }
        }

        val benchmarkPeerTrusted = benchmarkLoopback || (benchmarkDevice?.let(isTrustedDevice) == true)
        LobbySection(title = "Benchmark target", accent = Color(0xFF78909C)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsSelectable(
                    title = "This device (Loopback)",
                    subtitle = "127.0.0.1 · Local storage & crypto pipeline",
                    selected = benchmarkLoopback,
                    onClick = onSelectBenchmarkLoopback
                )
                nearbyDevices.forEach { peer ->
                    val trusted = isTrustedDevice(peer)
                    SettingsSelectable(
                        title = peer.name.removePrefix("LoBBY-"),
                        subtitle = if (trusted) "${peer.host}:${peer.port} · Paired" else "${peer.host}:${peer.port} · Pair in Send first",
                        selected = !benchmarkLoopback && benchmarkDevice?.baseUrl == peer.baseUrl,
                        onClick = { onSelectBenchmarkDevice(peer) }
                    )
                }
            }
        }

        LobbySection(title = "Benchmark payload", accent = Color(0xFF78909C)) {
            LobbyGroupItem(index = 0, count = 2) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Generated test size", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1, 4, 8, 16).forEach { sizeMiB ->
                            LobbyFilterChip(
                                selected = benchmarkFileName == null && benchmarkPayloadMiB == sizeMiB,
                                onClick = { onSelectBenchmarkSizeMiB(sizeMiB) },
                                label = "${sizeMiB} MiB",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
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
            LobbyGroupItem(index = 0, count = if (recentBenchmarkHeadlines.isEmpty()) 1 else 2) {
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
                LobbyGroupItem(index = 1, count = 2) {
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
    onBack: () -> Unit
) {
    SettingsCategoryPage(
        title = "Receiving & device trust",
        subtitle = "Control incoming confirmation prompts and manage paired devices.",
        eyebrow = "SECURITY",
        icon = PhosphorIcons.Bold.ShieldCheck,
        accent = Color(0xFF5B7CFA),
        onBack = onBack
    ) {
        LobbySection(title = "Acceptance policy", accent = Color(0xFF5B7CFA)) {
            LobbyGroupItem(index = 0, count = 2) {
                SettingsToggle(
                    title = "Receive without confirmation",
                    subtitle = "Automatically accept transfers from any device on your local network.",
                    checked = receiveWithoutConfirmation,
                    onCheckedChange = onToggleReceiveWithoutConfirmation
                )
            }
            LobbyGroupItem(index = 1, count = 2) {
                SettingsToggle(
                    title = "Automatically accept trusted devices",
                    subtitle = "Skip confirmation prompts only for explicitly paired devices.",
                    checked = autoAcceptTrusted,
                    onCheckedChange = onToggleAutoAcceptTrusted
                )
            }
        }
        if (receiveWithoutConfirmation) {
            SettingsInfoCard(
                title = "Open network warning",
                body = "Anyone on your local network may send files automatically while this is enabled.",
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
                    LobbyGroupItem(index = index, count = trustedPeers.size) {
                        Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(peer.name, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
                                Text(peer.deviceId, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMonoFamily(), fontSize = 10.sp)
                            }
                            TextButton(onClick = { onRenamePeer(peer) }) { Text("Rename") }
                            TextButton(onClick = { onRevokePeer(peer) }) { Text("Revoke") }
                        }
                    }
                }
            }
        }
        if (trustedPeers.size > 1) {
            LobbyOutlinedButton(onClick = onRevokeAllPeers, destructive = true, modifier = Modifier.fillMaxWidth()) {
                Text("Revoke all trusted devices")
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
    onChooseWebsiteFolder: () -> Unit,
    onBack: () -> Unit
) {
    SettingsCategoryPage(
        title = "Storage & WebDAV UI",
        subtitle = "Shared folder mode, HTTP share path, bundled WebDAV UI selector, and pluggable website.",
        eyebrow = "STORAGE",
        icon = PhosphorIcons.Bold.HardDrives,
        accent = Color(0xFF7C8CFF),
        onBack = onBack,
        footerTip = "Stop sharing before changing storage or server settings."
    ) {
        LobbySection(title = "Shared folder", accent = Color(0xFF7C8CFF)) {
            val folderCount = if (allFilesMode && allFilesGranted) 4 else 3
            LobbyGroupItem(index = 0, count = folderCount) {
                SettingsToggle(
                    title = "All Files Access (Android 11+)",
                    subtitle = "Direct folder access without SAF picker limits.",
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
                            subtitle = "Select which directory is served and receives files.",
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
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Select which bundled WebDAV web interface is served to browsers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (webdavInterfaces.isNotEmpty()) {
                        webdavInterfaces.forEach { option ->
                            SettingsSelectable(
                                title = option.name,
                                subtitle = option.id,
                                selected = selectedWebdavInterface == option.id,
                                onClick = { onSelectWebdavInterface(option.id) }
                            )
                        }
                    } else {
                        Text("No bundled interfaces found in interfaces.json; using fallback.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                }
            }
            LobbyGroupItem(index = 2, count = 3) {
                SettingsRow(
                    title = "Preview WebDAV UI in WebView",
                    subtitle = "Test the active browser interface directly inside LoBBY.",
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
                    subtitle = "Disabled by default to prevent accidental browser file serving when LoBBY is turned on.",
                    checked = webdavEnabled,
                    onCheckedChange = onToggleWebdav
                )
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
}

@Composable
internal fun SettingsDiscoveryPage(
    transportMode: DiscoveryTransportMode,
    running: Boolean,
    touchToShareAvailable: Boolean,
    touchToShareEnabled: Boolean,
    autoAdaptWifiLink: Boolean,
    localWifiCapability: WifiCapabilityInfo?,
    onSelectTransportMode: (DiscoveryTransportMode) -> Unit,
    onToggleServer: () -> Unit,
    onToggleTouchToShare: (Boolean) -> Unit,
    onToggleAutoAdaptWifiLink: (Boolean) -> Unit,
    onOpenHotspotSettings: () -> Unit,
    onBack: () -> Unit
) {
    SettingsCategoryPage(
        title = "Discovery",
        subtitle = "Nearby mDNS visibility, platform identity, and touch-to-share.",
        eyebrow = "NETWORK",
        icon = PhosphorIcons.Bold.Broadcast,
        accent = Color(0xFF26A69A),
        onBack = onBack
    ) {
        LobbySection(title = "Transport mode", accent = Color(0xFF26A69A)) {
            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DiscoveryTransportMode.values().forEach { mode ->
                    SettingsSelectable(
                        title = mode.title,
                        subtitle = mode.subtitle,
                        selected = transportMode == mode,
                        onClick = { onSelectTransportMode(mode) }
                    )
                }
            }
        }
        LobbySection(title = "Visibility", accent = Color(0xFF26A69A)) {
            LobbyGroupItem(index = 0, count = if (touchToShareAvailable) 3 else 2) {
                SettingsToggle(
                    title = "Visible to nearby devices",
                    subtitle = "Mirrors the active LoBBY discovery and receiving server state.",
                    checked = running,
                    onCheckedChange = { onToggleServer() }
                )
            }
            if (touchToShareAvailable) {
                LobbyGroupItem(index = 1, count = 3) {
                    SettingsToggle(
                        title = "Touch to share",
                        subtitle = "Allow proximity initiation when holding two LoBBY devices close.",
                        checked = touchToShareEnabled,
                        onCheckedChange = onToggleTouchToShare
                    )
                }
            }
            LobbyGroupItem(index = if (touchToShareAvailable) 2 else 1, count = if (touchToShareAvailable) 3 else 2) {
                SettingsRow(
                    title = "Platform label",
                    subtitle = "Advertised to nearby devices as Android",
                    icon = PhosphorIcons.Bold.Users,
                    accent = Color(0xFF26A69A)
                )
            }
        }
        LobbySection(title = "Wi-Fi capability probe", accent = Color(0xFF26A69A)) {
            LobbyGroupItem(index = 0, count = 3) {
                SettingsToggle(
                    title = "Probe & advise optimal Wi-Fi band",
                    subtitle = "Share max Wi-Fi band/standard over mDNS and alert when a faster 5 GHz / Wi-Fi 6 link is available.",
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
                    title = "Hotspot & tethering settings",
                    subtitle = "Android restricts third-party apps from changing hotspot band automatically; tap to switch 2.4 / 5 GHz.",
                    icon = PhosphorIcons.Bold.Sliders,
                    accent = Color(0xFF26A69A),
                    onClick = onOpenHotspotSettings
                )
            }
        }
    }
}

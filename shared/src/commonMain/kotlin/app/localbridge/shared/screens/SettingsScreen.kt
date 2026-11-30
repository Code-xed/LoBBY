package app.localbridge.shared.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.ExpressiveProgressBar
import app.localbridge.shared.JetBrainsMonoFamily
import app.localbridge.shared.PerformanceProfileSelector
import app.localbridge.shared.ProgressBarStyle
import app.localbridge.shared.ProgressStyleSelector
import app.localbridge.shared.SectionLabel
import app.localbridge.shared.SettingsAccordion
import app.localbridge.shared.TransferProfile
import app.localbridge.shared.TransferTuning
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.WebdavInterfaceInfo
import app.localbridge.shared.formatFileSize

/**
 * Shared Settings screen extracted from MainActivity for incremental CMP redesign.
 */
@Composable
fun SettingsScreen(
    expandedSection: String?,
    onToggleSection: (String) -> Unit,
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
    onSelectBenchmarkLoopback: () -> Unit,
    onSelectBenchmarkDevice: (DiscoveredDevice) -> Unit,
    onSelectBenchmarkSizeMiB: (Int) -> Unit,
    onPickBenchmarkFile: () -> Unit,
    onClearBenchmarkFile: () -> Unit,
    onRunBenchmark: () -> Unit,
    onCancelBenchmark: () -> Unit,
    progressBarStyle: ProgressBarStyle,
    onSelectProgressStyle: (ProgressBarStyle) -> Unit,
    receiveWithoutConfirmation: Boolean,
    autoAcceptTrusted: Boolean,
    trustedPeers: List<TrustedPeerInfo>,
    onToggleReceiveWithoutConfirmation: (Boolean) -> Unit,
    onToggleAutoAcceptTrusted: (Boolean) -> Unit,
    onRenamePeer: (TrustedPeerInfo) -> Unit,
    onRevokePeer: (TrustedPeerInfo) -> Unit,
    onRevokeAllPeers: () -> Unit,
    running: Boolean,
    allFilesSupported: Boolean,
    allFilesMode: Boolean,
    allFilesGranted: Boolean,
    allFilesPathDisplay: String,
    safPathDisplay: String,
    sharePath: String,
    hasCustomSite: Boolean,
    sitePathDisplay: String,
    webdavInterfaces: List<WebdavInterfaceInfo>,
    selectedWebdavInterface: String,
    onToggleAllFilesMode: (Boolean) -> Unit,
    onManageAllFiles: () -> Unit,
    onBrowseAllFilesFolder: () -> Unit,
    onChooseSafFolder: () -> Unit,
    onSharePathChange: (String) -> Unit,
    onSelectWebdavInterface: (String) -> Unit,
    onOpenWebviewPreview: () -> Unit,
    onChooseWebsiteFolder: () -> Unit,
    onBackHome: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenAbout: () -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        TextButton(onClick = onBackHome) { Text("← Home") }
        Spacer(Modifier.weight(1f))
        SectionLabel("SETTINGS")
    }
    Text("Settings", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
    Text("Configure transfer speed, progress style, device trust, and storage.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)

    SettingsAccordion(
        title = "Transfer performance & tuning",
        subtitle = "${performanceProfile.title} · ${performanceTuning.maxConnections} max connections · ${performanceTuning.chunkSizeMiB} MiB chunks",
        expanded = expandedSection == "performance",
        onToggle = { onToggleSection("performance") }
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "Choose a speed profile or customize parallel file & chunk connections. No artificial bandwidth cap.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 12.sp
            )
            PerformanceProfileSelector(selectedProfile = performanceProfile, onSelectProfile = onSelectProfile)
            if (performanceProfile == TransferProfile.CUSTOM) {
                Text("Custom limits", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                Text("Maximum simultaneous files: ${performanceTuning.maxParallelFiles}", fontSize = 12.sp)
                Slider(
                    value = performanceTuning.maxParallelFiles.toFloat(),
                    onValueChange = { onUpdateTuning(performanceTuning.copy(maxParallelFiles = it.toInt()).normalized()) },
                    valueRange = 1f..8f,
                    steps = 6
                )
                Text("Connections per file: ${performanceTuning.connectionsPerFile}", fontSize = 12.sp)
                Slider(
                    value = performanceTuning.connectionsPerFile.toFloat(),
                    onValueChange = { onUpdateTuning(performanceTuning.copy(connectionsPerFile = it.toInt()).normalized()) },
                    valueRange = 1f..8f,
                    steps = 6
                )
                Text("Maximum total connections: ${performanceTuning.maxConnections}", fontSize = 12.sp)
                Slider(
                    value = performanceTuning.maxConnections.toFloat(),
                    onValueChange = { onUpdateTuning(performanceTuning.copy(maxConnections = it.toInt()).normalized()) },
                    valueRange = 1f..24f,
                    steps = 22
                )
                Text("Chunk size: ${performanceTuning.chunkSizeMiB} MiB", fontSize = 12.sp)
                Slider(
                    value = performanceTuning.chunkSizeMiB.toFloat(),
                    onValueChange = { onUpdateTuning(performanceTuning.copy(chunkSizeMiB = it.toInt()).normalized()) },
                    valueRange = 1f..32f,
                    steps = 30
                )
                Text("Per-worker buffer: ${performanceTuning.bufferKiB} KiB", fontSize = 12.sp)
                Slider(
                    value = performanceTuning.bufferKiB.toFloat(),
                    onValueChange = { onUpdateTuning(performanceTuning.copy(bufferKiB = it.toInt()).normalized()) },
                    valueRange = 64f..1024f,
                    steps = 14
                )
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Adaptive optimization", fontWeight = FontWeight.Medium)
                    Text("Dynamically adjust worker concurrency during transfers.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                }
                Switch(checked = performanceTuning.adaptive, onCheckedChange = onToggleAdaptive)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Use saved pair benchmark profiles", fontWeight = FontWeight.Medium)
                    Text("Reuse optimal connection counts measured for each paired device.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                }
                Switch(checked = performanceTuning.automaticBenchmark, onCheckedChange = onToggleAutoBenchmark)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            Text("Benchmark throughput", fontWeight = FontWeight.SemiBold)
            Text(
                "Test loopback on this device or a paired nearby receiver using generated data or a selected file.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontSize = 11.sp
            )
            Text("Target", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            FilterChip(
                selected = benchmarkLoopback,
                onClick = onSelectBenchmarkLoopback,
                label = { Text("This device (Loopback 127.0.0.1)") },
                modifier = Modifier.fillMaxWidth()
            )
            nearbyDevices.forEach { peer ->
                FilterChip(
                    selected = !benchmarkLoopback && benchmarkDevice?.baseUrl == peer.baseUrl,
                    onClick = { onSelectBenchmarkDevice(peer) },
                    label = { Text(peer.name.removePrefix("LoBBY-")) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
            val benchmarkPeerTrusted = benchmarkLoopback || (benchmarkDevice?.let(isTrustedDevice) == true)
            if (!benchmarkLoopback && benchmarkDevice != null && !benchmarkPeerTrusted) {
                Text("Pair with this device from the Transfer screen before benchmarking.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
            Text("Payload", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 4, 8, 16).forEach { sizeMiB ->
                    FilterChip(
                        selected = benchmarkFileName == null && benchmarkPayloadMiB == sizeMiB,
                        onClick = { onSelectBenchmarkSizeMiB(sizeMiB) },
                        label = { Text("${sizeMiB}M") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    enabled = !benchmarkRunning,
                    onClick = onPickBenchmarkFile,
                    modifier = Modifier.weight(1f),
                    shape = CircleShape
                ) { Text(benchmarkFileName?.let { "File: ${it.take(16)}" } ?: "Choose file ›", maxLines = 1) }
                if (benchmarkFileName != null) {
                    TextButton(enabled = !benchmarkRunning, onClick = onClearBenchmarkFile) { Text("Use generated") }
                }
            }
            if (benchmarkFileName != null && benchmarkFileSize != null) {
                Text("Using $benchmarkFileName (${formatFileSize(benchmarkFileSize)}, capped at 16 MiB/chunk)", color = MaterialTheme.colorScheme.primary, fontSize = 11.sp)
            }
            Button(
                enabled = !benchmarkRunning && (benchmarkLoopback || (benchmarkDevice != null && benchmarkPeerTrusted)),
                onClick = onRunBenchmark,
                modifier = Modifier.fillMaxWidth(),
                shape = CircleShape
            ) { Text(if (benchmarkRunning) "Benchmarking…" else if (benchmarkLoopback) "Run loopback benchmark" else "Run network + storage benchmark") }
            if (benchmarkRunning) {
                ExpressiveProgressBar(progress = 0.6f, style = progressBarStyle)
                OutlinedButton(onClick = onCancelBenchmark, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                    Text("Cancel benchmark")
                }
            }
            Text(benchmarkStatus, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            latestBenchmarkHeadline?.let { headline ->
                Text(headline, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
            }
            recentBenchmarkHeadlines.forEach { headline ->
                Text(headline, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            }
        }
    }

    SettingsAccordion(
        title = "Progress bar style",
        subtitle = "${progressBarStyle.title} · ${progressBarStyle.subtitle}",
        expanded = expandedSection == "progress",
        onToggle = { onToggleSection("progress") }
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Applies to outgoing transfers, incoming transfers, and WebDAV uploads.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            ExpressiveProgressBar(progress = 0.68f, style = progressBarStyle)
            ProgressStyleSelector(selectedStyle = progressBarStyle, onSelectStyle = onSelectProgressStyle)
        }
    }

    SettingsAccordion(
        title = "Receiving & device trust",
        subtitle = when {
            receiveWithoutConfirmation -> "Auto-accept all · ${trustedPeers.size} paired"
            autoAcceptTrusted -> "Auto-accept trusted · ${trustedPeers.size} paired"
            else -> "Ask every time · ${trustedPeers.size} paired"
        },
        expanded = expandedSection == "trust",
        onToggle = { onToggleSection("trust") }
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Receive without confirmation", fontWeight = FontWeight.SemiBold)
                    Text("Automatically accept transfers from any device on your local network.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                }
                Switch(checked = receiveWithoutConfirmation, onCheckedChange = onToggleReceiveWithoutConfirmation)
            }
            if (receiveWithoutConfirmation) {
                Text("WARNING: Anyone on your local network may send files automatically.", color = Color(0xFFFFB74D), fontSize = 11.sp, fontWeight = FontWeight.Medium)
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text("Automatically accept trusted devices", fontWeight = FontWeight.SemiBold)
                    Text("Skip confirmation prompts only for explicitly paired devices.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                }
                Switch(checked = autoAcceptTrusted, onCheckedChange = onToggleAutoAcceptTrusted)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            if (trustedPeers.isEmpty()) {
                Text("No paired devices yet. Pair from the Transfer screen.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            } else {
                trustedPeers.forEach { peer ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(peer.name, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
                            Text(peer.deviceId, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMonoFamily(), fontSize = 10.sp)
                        }
                        TextButton(onClick = { onRenamePeer(peer) }) { Text("Rename") }
                        TextButton(onClick = { onRevokePeer(peer) }) { Text("Revoke") }
                    }
                }
                if (trustedPeers.size > 1) {
                    TextButton(onClick = onRevokeAllPeers) { Text("Revoke all trusted devices") }
                }
            }
        }
    }

    SettingsAccordion(
        title = "Storage & website setup",
        subtitle = "${if (allFilesMode) "All Files" else "SAF"} · $sharePath · ${if (hasCustomSite) "Custom site" else "Built-in UI"}",
        expanded = expandedSection == "storage",
        onToggle = { onToggleSection("storage") },
        badge = {
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)) {
                Text(
                    if (allFilesMode) "All Files" else "SAF",
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Choose where received files are saved and which folder is served over HTTP.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("All Files Access (Android 11+)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        Text("Direct folder access without SAF picker limits.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                    }
                    Switch(checked = allFilesMode, enabled = allFilesSupported && !running, onCheckedChange = onToggleAllFilesMode)
                }
            }
            if (allFilesMode) {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        allFilesPathDisplay,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = JetBrainsMonoFamily(),
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
                OutlinedButton(enabled = !running, onClick = onManageAllFiles, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(if (allFilesGranted) "Browse internal storage" else "Grant All Files Access")
                        Text("›", fontSize = 16.sp)
                    }
                }
                if (allFilesGranted) {
                    OutlinedButton(enabled = !running, onClick = onBrowseAllFilesFolder, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Select this folder / Change folder")
                            Text("›", fontSize = 16.sp)
                        }
                    }
                }
            } else {
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        safPathDisplay,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontFamily = JetBrainsMonoFamily(),
                        fontSize = 11.sp,
                        maxLines = 1
                    )
                }
                OutlinedButton(enabled = !running, onClick = onChooseSafFolder, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("Choose shared folder (SAF)")
                        Text("›", fontSize = 16.sp)
                    }
                }
            }
            OutlinedTextField(
                value = sharePath,
                onValueChange = onSharePathChange,
                enabled = !running,
                singleLine = true,
                label = { Text("Share URL path") },
                supportingText = { Text("Example: /files") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            Text("WebDAV UI interface", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Text("Select which bundled WebDAV web interface is served and previewed in WebView.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
            if (webdavInterfaces.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.fillMaxWidth()) {
                        webdavInterfaces.forEachIndexed { index, option ->
                            val isSelected = selectedWebdavInterface == option.id
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                                    .clickable { onSelectWebdavInterface(option.id) }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        option.name,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                        fontSize = 14.sp
                                    )
                                    Text(
                                        option.id,
                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontFamily = JetBrainsMonoFamily(),
                                        fontSize = 11.sp
                                    )
                                }
                                if (isSelected) {
                                    Text("Active", color = MaterialTheme.colorScheme.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            if (index != webdavInterfaces.lastIndex) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                            }
                        }
                    }
                }
            } else {
                Text("No bundled interfaces found in interfaces.json; using fallback.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
            }
            OutlinedButton(onClick = onOpenWebviewPreview, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Open WebDAV UI in WebView")
                    Text("›", fontSize = 16.sp)
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
            Text("Pluggable website", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
                Text(
                    sitePathDisplay,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFamily = JetBrainsMonoFamily(),
                    fontSize = 11.sp,
                    maxLines = 1
                )
            }
            OutlinedButton(enabled = !running, onClick = onChooseWebsiteFolder, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Choose website folder")
                    Text("›", fontSize = 16.sp)
                }
            }
        }
    }

    SettingsAccordion(
        title = "Help, diagnostics & about",
        subtitle = "Loopback self-test, troubleshooting, open-source licenses",
        expanded = expandedSection == "about",
        onToggle = { onToggleSection("about") }
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(onClick = onOpenHelp, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("Help & loopback self-test")
                    Text("›", fontSize = 16.sp)
                }
            }
            OutlinedButton(onClick = onOpenAbout, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("About LoBBY & licenses")
                    Text("›", fontSize = 16.sp)
                }
            }
        }
    }

    Text(
        "Stop sharing before changing storage or server settings.",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        fontSize = 12.sp,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
    )
}

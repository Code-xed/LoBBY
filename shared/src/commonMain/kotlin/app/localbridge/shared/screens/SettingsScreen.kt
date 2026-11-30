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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import app.localbridge.shared.TransferProfile
import app.localbridge.shared.TransferTuning
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.WebdavInterfaceInfo
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.QuickToggleTile
import app.localbridge.shared.components.SettingsCategoryPage
import app.localbridge.shared.components.SettingsHubTile
import app.localbridge.shared.components.SettingsInfoCard
import app.localbridge.shared.components.SettingsRow
import app.localbridge.shared.components.SettingsSelectable
import app.localbridge.shared.components.SettingsSlider
import app.localbridge.shared.components.SettingsToggle
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.ThemeMode
import app.localbridge.shared.design.lobbyReveal
import app.localbridge.shared.feedback.FeedbackSettings
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.feedback.SoundEvent
import app.localbridge.shared.formatFileSize
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.bold.ArrowsDownUp
import com.adamglin.phosphoricons.bold.Broadcast
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.Image
import com.adamglin.phosphoricons.bold.MusicNote
import com.adamglin.phosphoricons.bold.Tray
import com.adamglin.phosphoricons.fill.Gear
import com.adamglin.phosphoricons.fill.ShieldCheck

/**
 * Shared Settings Hub & Category Pages (S8) with Quick Settings tiles,
 * Appearance/Motion, Performance, Trust, Storage/WebDAV UI, Sounds & Haptics,
 * and Help/About categories.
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
    onOpenAbout: () -> Unit,
    themeMode: ThemeMode = ThemeMode.DARK,
    dynamicColor: Boolean = false,
    animationMode: AnimationMode = AnimationMode.FULL,
    feedbackSettings: FeedbackSettings = FeedbackSettings(),
    onSelectThemeMode: (ThemeMode) -> Unit = {},
    onToggleDynamicColor: (Boolean) -> Unit = {},
    onSelectAnimationMode: (AnimationMode) -> Unit = {},
    onUpdateFeedbackSettings: (FeedbackSettings) -> Unit = {},
    selectedCategory: String? = null,
    onSelectCategory: (String?) -> Unit = {}
) {
    val feedback = LocalFeedback.current

    when (selectedCategory) {
        null -> {
            Row(
                Modifier
                    .fillMaxWidth()
                    .lobbyReveal(0, key = "settingsHubHeader"),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onBackHome) { Text("← Home") }
                Spacer(Modifier.weight(1f))
                SectionLabel("SETTINGS")
            }
            Column(
                modifier = Modifier.lobbyReveal(1, key = "settingsHubTitle"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Settings", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                Text("Quick controls, theme, transfer engine, trust, and storage.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }

            // Quick toggles row
            Row(
                Modifier
                    .fillMaxWidth()
                    .lobbyReveal(2, key = "settingsQuickTiles"),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickToggleTile(
                    title = "Sounds",
                    checked = feedbackSettings.soundEnabled,
                    icon = PhosphorIcons.Bold.MusicNote,
                    onClick = {
                        val next = feedbackSettings.copy(soundEnabled = !feedbackSettings.soundEnabled)
                        onUpdateFeedbackSettings(next)
                        if (next.soundEnabled) feedback.playSound(SoundEvent.CLICK, preview = true)
                    },
                    modifier = Modifier.weight(1f)
                )
                QuickToggleTile(
                    title = "Haptics",
                    checked = feedbackSettings.hapticEnabled,
                    icon = PhosphorIcons.Bold.Broadcast,
                    onClick = {
                        val next = feedbackSettings.copy(hapticEnabled = !feedbackSettings.hapticEnabled)
                        onUpdateFeedbackSettings(next)
                        if (next.hapticEnabled) feedback.playHaptic(HapticEvent.MEDIUM)
                    },
                    modifier = Modifier.weight(1f)
                )
                QuickToggleTile(
                    title = "Calm UI",
                    checked = animationMode != AnimationMode.FULL,
                    icon = PhosphorIcons.Bold.Image,
                    onClick = {
                        val next = if (animationMode == AnimationMode.FULL) AnimationMode.REDUCED else AnimationMode.FULL
                        onSelectAnimationMode(next)
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .lobbyReveal(3, key = "settingsHubGrid"),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                SettingsHubTile(
                    title = "Appearance & motion",
                    subtitle = "${themeMode.title} theme · ${animationMode.title} motion · ${progressBarStyle.title}",
                    icon = PhosphorIcons.Bold.Image,
                    accent = Color(0xFF5B7CFA),
                    onClick = { onSelectCategory("appearance") }
                )
                SettingsHubTile(
                    title = "Transfer performance",
                    subtitle = "${performanceProfile.title} · ${performanceTuning.maxConnections} conn · ${performanceTuning.chunkSizeMiB} MiB",
                    icon = PhosphorIcons.Bold.ArrowsDownUp,
                    accent = Color(0xFF4CD4A9),
                    onClick = { onSelectCategory("performance") }
                )
                SettingsHubTile(
                    title = "Receiving & device trust",
                    subtitle = when {
                        receiveWithoutConfirmation -> "Auto-accept all"
                        autoAcceptTrusted -> "Auto-accept trusted"
                        else -> "Ask every time"
                    },
                    icon = PhosphorIcons.Fill.ShieldCheck,
                    accent = Color(0xFFFFB74D),
                    badgeText = "${trustedPeers.size} paired",
                    onClick = { onSelectCategory("trust") }
                )
                SettingsHubTile(
                    title = "Storage & WebDAV UI",
                    subtitle = "${if (allFilesMode) "All Files" else "SAF"} · $sharePath · ${if (hasCustomSite) "Custom site" else "Built-in UI"}",
                    icon = PhosphorIcons.Bold.Tray,
                    accent = Color(0xFF7C8CFF),
                    badgeText = if (allFilesMode) "All Files" else "SAF",
                    onClick = { onSelectCategory("storage") }
                )
                SettingsHubTile(
                    title = "Sounds & haptics",
                    subtitle = "Sound ${if (feedbackSettings.soundEnabled) "${(feedbackSettings.soundVolume * 100).toInt()}%" else "Off"} · Haptics ${if (feedbackSettings.hapticEnabled) "On" else "Off"}",
                    icon = PhosphorIcons.Bold.MusicNote,
                    accent = Color(0xFFE06C9F),
                    onClick = { onSelectCategory("feedback") }
                )
                SettingsHubTile(
                    title = "Help, diagnostics & about",
                    subtitle = "Loopback self-test, troubleshooting, open-source licenses",
                    icon = PhosphorIcons.Fill.Gear,
                    accent = Color(0xFF64B5F6),
                    onClick = { onSelectCategory("about") }
                )
            }
        }

        "appearance" -> {
            SettingsCategoryPage(
                title = "Appearance & motion",
                subtitle = "Theme mode, Material You dynamic colors, animation level, and transfer bar style.",
                eyebrow = "VISUALS",
                icon = PhosphorIcons.Bold.Image,
                accent = Color(0xFF5B7CFA),
                onBack = { onSelectCategory(null) },
                footerTip = "Theme and motion changes apply immediately across all LoBBY screens."
            ) {
                LobbySection(title = "Theme mode", accent = Color(0xFF5B7CFA)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.values().forEach { mode ->
                            SettingsSelectable(
                                title = mode.title,
                                subtitle = mode.subtitle,
                                selected = themeMode == mode,
                                onClick = { onSelectThemeMode(mode) }
                            )
                        }
                    }
                }
                LobbySection(title = "Dynamic color", accent = Color(0xFF5B7CFA)) {
                    LobbyGroupItem(index = 0, count = 1) {
                        SettingsToggle(
                            title = "Material You wallpaper palette",
                            subtitle = "Use Android 12+ system dynamic colors when available.",
                            checked = dynamicColor,
                            onCheckedChange = onToggleDynamicColor
                        )
                    }
                }
                LobbySection(title = "Motion & animations", accent = Color(0xFF5B7CFA)) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        AnimationMode.values().forEach { mode ->
                            SettingsSelectable(
                                title = mode.title,
                                subtitle = mode.subtitle,
                                selected = animationMode == mode,
                                onClick = { onSelectAnimationMode(mode) }
                            )
                        }
                    }
                }
                LobbySection(title = "Progress bar style", accent = Color(0xFF5B7CFA)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ExpressiveProgressBar(progress = 0.68f, style = progressBarStyle)
                        ProgressStyleSelector(selectedStyle = progressBarStyle, onSelectStyle = onSelectProgressStyle)
                    }
                }
            }
        }

        "performance" -> {
            SettingsCategoryPage(
                title = "Transfer performance",
                subtitle = "Speed profiles, parallel worker limits, and live pair throughput benchmarking.",
                eyebrow = "ENGINE",
                icon = PhosphorIcons.Bold.ArrowsDownUp,
                accent = Color(0xFF4CD4A9),
                onBack = { onSelectCategory(null) }
            ) {
                LobbySection(title = "Speed profile", accent = Color(0xFF4CD4A9)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                    }
                }

                LobbySection(title = "Optimization", accent = Color(0xFF4CD4A9)) {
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

                LobbySection(title = "Benchmark throughput", accent = Color(0xFF4CD4A9)) {
                    LobbyGroupItem(index = 0, count = 1) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                "Test loopback on this device or a paired nearby receiver using generated data or a selected file.",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 12.sp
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
                }
            }
        }

        "trust" -> {
            SettingsCategoryPage(
                title = "Receiving & device trust",
                subtitle = "Control incoming confirmation prompts and manage paired devices.",
                eyebrow = "SECURITY",
                icon = PhosphorIcons.Fill.ShieldCheck,
                accent = Color(0xFFFFB74D),
                onBack = { onSelectCategory(null) }
            ) {
                LobbySection(title = "Acceptance policy", accent = Color(0xFFFFB74D)) {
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
                        icon = PhosphorIcons.Fill.ShieldCheck,
                        accent = Color(0xFFFFB74D)
                    )
                }
                LobbySection(title = "Paired devices (${trustedPeers.size})", accent = Color(0xFFFFB74D)) {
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
                    OutlinedButton(onClick = onRevokeAllPeers, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                        Text("Revoke all trusted devices")
                    }
                }
            }
        }

        "storage" -> {
            SettingsCategoryPage(
                title = "Storage & WebDAV UI",
                subtitle = "Shared folder mode, HTTP share path, bundled WebDAV UI selector, and pluggable website.",
                eyebrow = "STORAGE",
                icon = PhosphorIcons.Bold.Tray,
                accent = Color(0xFF7C8CFF),
                onBack = { onSelectCategory(null) },
                footerTip = "Stop sharing before changing storage or server settings."
            ) {
                LobbySection(title = "Shared folder", accent = Color(0xFF7C8CFF)) {
                    LobbyGroupItem(index = 0, count = 2) {
                        SettingsToggle(
                            title = "All Files Access (Android 11+)",
                            subtitle = "Direct folder access without SAF picker limits.",
                            checked = allFilesMode,
                            enabled = allFilesSupported && !running,
                            onCheckedChange = onToggleAllFilesMode
                        )
                    }
                    LobbyGroupItem(index = 1, count = 2) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                    Text(if (allFilesGranted) "Browse internal storage" else "Grant All Files Access")
                                }
                                if (allFilesGranted) {
                                    OutlinedButton(enabled = !running, onClick = onBrowseAllFilesFolder, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                                        Text("Select this folder / Change folder")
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
                                    Text("Choose shared folder (SAF)")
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
                        }
                    }
                }

                LobbySection(title = "WebDAV UI interface", accent = Color(0xFF7C8CFF)) {
                    LobbyGroupItem(index = 0, count = 1) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Select which bundled WebDAV web interface is served and previewed in WebView.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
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
                            OutlinedButton(onClick = onOpenWebviewPreview, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                                Text("Open WebDAV UI in WebView")
                            }
                        }
                    }
                }

                LobbySection(title = "Pluggable website", accent = Color(0xFF7C8CFF)) {
                    LobbyGroupItem(index = 0, count = 1) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                Text("Choose website folder")
                            }
                        }
                    }
                }
            }
        }

        "feedback" -> {
            SettingsCategoryPage(
                title = "Sounds & haptics",
                subtitle = "Tactile waveforms and custom LoBBY audio cues.",
                eyebrow = "FEEDBACK",
                icon = PhosphorIcons.Bold.MusicNote,
                accent = Color(0xFFE06C9F),
                onBack = { onSelectCategory(null) }
            ) {
                LobbySection(title = "Sound effects", accent = Color(0xFFE06C9F)) {
                    LobbyGroupItem(index = 0, count = 2) {
                        SettingsToggle(
                            title = "UI & transfer sounds",
                            subtitle = "Play subtle audio cues for taps, droplet send, and completion.",
                            checked = feedbackSettings.soundEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateFeedbackSettings(feedbackSettings.copy(soundEnabled = enabled))
                                if (enabled) feedback.playSound(SoundEvent.TRANSFER_COMPLETE, preview = true)
                            }
                        )
                    }
                    LobbyGroupItem(index = 1, count = 2) {
                        SettingsSlider(
                            title = "Sound volume",
                            valueLabel = "${(feedbackSettings.soundVolume * 100).toInt()}%",
                            value = feedbackSettings.soundVolume,
                            valueRange = 0f..1f,
                            steps = 19,
                            onValueChange = { vol ->
                                onUpdateFeedbackSettings(feedbackSettings.copy(soundVolume = vol))
                                feedback.playSound(SoundEvent.VOLUME_ADJUST, preview = true)
                            },
                            onValueChangeFinished = {
                                feedback.playSound(SoundEvent.TRANSFER_COMPLETE, preview = true)
                            }
                        )
                    }
                }

                LobbySection(title = "Haptic feedback", accent = Color(0xFFE06C9F)) {
                    LobbyGroupItem(index = 0, count = 1) {
                        SettingsToggle(
                            title = "Tactile vibrations",
                            subtitle = "Explicit-amplitude pulses for selections, droplet impact, and errors.",
                            checked = feedbackSettings.hapticEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateFeedbackSettings(feedbackSettings.copy(hapticEnabled = enabled))
                                if (enabled) feedback.playHaptic(HapticEvent.SUCCESS)
                            }
                        )
                    }
                }
            }
        }

        else -> {
            SettingsCategoryPage(
                title = "Help, diagnostics & about",
                subtitle = "Loopback self-test, network troubleshooting, and open-source licenses.",
                eyebrow = "DIAGNOSTICS",
                icon = PhosphorIcons.Fill.Gear,
                accent = Color(0xFF64B5F6),
                onBack = { onSelectCategory(null) }
            ) {
                LobbySection(title = "Pages", accent = Color(0xFF64B5F6)) {
                    LobbyGroupItem(index = 0, count = 2) {
                        SettingsRow(
                            title = "Help & loopback self-test",
                            subtitle = "Verify native pairing, encrypted chunked transfer, and PUT benchmark on 127.0.0.1",
                            icon = PhosphorIcons.Bold.File,
                            accent = Color(0xFF64B5F6),
                            onClick = onOpenHelp
                        )
                    }
                    LobbyGroupItem(index = 1, count = 2) {
                        SettingsRow(
                            title = "About LoBBY & licenses",
                            subtitle = "Project info, privacy, Apache 2.0 license, and open-source acknowledgements",
                            icon = PhosphorIcons.Fill.Gear,
                            accent = Color(0xFF64B5F6),
                            onClick = onOpenAbout
                        )
                    }
                }
            }
        }
    }
}

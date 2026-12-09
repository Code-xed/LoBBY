package app.localbridge.shared.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.AboutAcknowledgementsSection
import app.localbridge.shared.AboutLicensesSections
import app.localbridge.shared.AboutProjectAndSupportSections
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.DiscoveryTransportMode
import app.localbridge.shared.ExpressiveProgressBar
import app.localbridge.shared.HelpFaqSections
import app.localbridge.shared.JetBrainsMonoFamily
import app.localbridge.shared.LocalProfile
import app.localbridge.shared.LoopbackSelfTestSection
import app.localbridge.shared.PerformanceProfileSelector
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.ProgressBarStyle
import app.localbridge.shared.ProgressStyleSelector
import app.localbridge.shared.RadarStyle
import app.localbridge.shared.SectionLabel
import app.localbridge.shared.StorageSpaceInfo
import app.localbridge.shared.TransferProfile
import app.localbridge.shared.TransferTuning
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.WebdavInterfaceInfo
import app.localbridge.shared.WifiCapabilityInfo
import app.localbridge.shared.brand.LobbyBrandConfig
import app.localbridge.shared.brand.LobbyBrandStudioContent
import app.localbridge.shared.brand.LobbyLauncherIcon
import app.localbridge.shared.brand.LobbyLogoAndIconSwitcherSection
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.components.profileAvatarSwatchColor
import app.localbridge.shared.components.LobbyDialog
import app.localbridge.shared.components.LobbyFilterChip
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.LobbyOutlinedButton
import app.localbridge.shared.components.LobbyPrimaryButton
import app.localbridge.shared.components.LobbySection
import app.localbridge.shared.components.LobbySheet
import app.localbridge.shared.components.LobbyTextField
import app.localbridge.shared.components.QuickToggleTile
import app.localbridge.shared.components.SettingsCategoryPage
import app.localbridge.shared.components.SettingsHubTile
import app.localbridge.shared.components.SettingsInfoCard
import app.localbridge.shared.components.SettingsRow
import app.localbridge.shared.components.SettingsSelectable
import app.localbridge.shared.components.SettingsSlider
import app.localbridge.shared.components.SettingsToggle
import app.localbridge.shared.components.SheetHeader
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LobbyDesignFamily
import app.localbridge.shared.design.LobbyThemeDefinition
import app.localbridge.shared.design.LobbyThemePack
import app.localbridge.shared.design.LobbyThemeRegistry
import app.localbridge.shared.design.MotionOptions
import app.localbridge.shared.design.ThemeMode
import app.localbridge.shared.design.lobbyReveal
import app.localbridge.shared.design.tokens.ThemeTokenImporter
import app.localbridge.shared.feedback.FeedbackSettings
import app.localbridge.shared.feedback.HapticCapability
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.HapticIntensity
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.feedback.SoundEvent
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.home.CircuitFlashCustomizer
import app.localbridge.shared.home.CircuitFlashSettings
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Aperture
import com.adamglin.phosphoricons.bold.BookOpen
import com.adamglin.phosphoricons.bold.Broadcast
import com.adamglin.phosphoricons.bold.Browsers
import com.adamglin.phosphoricons.bold.CaretRight
import com.adamglin.phosphoricons.bold.Code
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.Flask
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.Gauge
import com.adamglin.phosphoricons.bold.Gear
import com.adamglin.phosphoricons.bold.Globe
import com.adamglin.phosphoricons.bold.HardDrives
import com.adamglin.phosphoricons.bold.Info
import com.adamglin.phosphoricons.bold.Lightning
import com.adamglin.phosphoricons.bold.Lock
import com.adamglin.phosphoricons.bold.PaintBrush
import com.adamglin.phosphoricons.bold.Palette
import com.adamglin.phosphoricons.bold.Question
import com.adamglin.phosphoricons.bold.ShieldCheck
import com.adamglin.phosphoricons.bold.Sliders
import com.adamglin.phosphoricons.bold.Sparkle
import com.adamglin.phosphoricons.bold.SpeakerHigh
import com.adamglin.phosphoricons.bold.Swatches
import com.adamglin.phosphoricons.bold.User
import com.adamglin.phosphoricons.bold.Users
import com.adamglin.phosphoricons.bold.Vibrate
import com.adamglin.phosphoricons.bold.Waveform
import com.adamglin.phosphoricons.bold.WifiHigh
import com.adamglin.phosphoricons.bold.Wind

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
    onSelectCategory: (String?) -> Unit = {},
    webdavServeFolderDisplay: String = "Same as receiving folder",
    hasCustomWebdavServeFolder: Boolean = false,
    onChooseWebdavServeFolder: () -> Unit = {},
    onResetWebdavServeFolder: () -> Unit = {},
    radarStyle: RadarStyle = RadarStyle.CIRCUIT_FLASH,
    onSelectRadarStyle: (RadarStyle) -> Unit = {},
    circuitFlashSettings: CircuitFlashSettings = CircuitFlashSettings(),
    onUpdateCircuitFlashSettings: (CircuitFlashSettings) -> Unit = {},
    matchRadarAccent: Boolean = true,
    onToggleMatchRadarAccent: (Boolean) -> Unit = {},
    motionOptions: MotionOptions = MotionOptions(),
    onUpdateMotionOptions: (MotionOptions) -> Unit = {},
    storageSpaceInfo: StorageSpaceInfo? = null,
    touchToShareEnabled: Boolean = false,
    touchToShareAvailable: Boolean = false,
    onToggleTouchToShare: (Boolean) -> Unit = {},
    onToggleServer: () -> Unit = {},
    onResetAppearanceAndFeedback: () -> Unit = {},
    fileSelectorPersistenceEnabled: Boolean = true,
    onToggleFileSelectorPersistence: (Boolean) -> Unit = {},
    localWifiCapability: WifiCapabilityInfo? = null,
    autoAdaptWifiLink: Boolean = true,
    onToggleAutoAdaptWifiLink: (Boolean) -> Unit = {},
    onOpenHotspotSettings: () -> Unit = {},
    transportMode: DiscoveryTransportMode = DiscoveryTransportMode.LAN_MDNS,
    onSelectTransportMode: (DiscoveryTransportMode) -> Unit = {},
    webdavEnabled: Boolean = false,
    onToggleWebdav: (Boolean) -> Unit = {},
    themePack: LobbyThemePack = LobbyThemePack.OBSIDIAN,
    onSelectThemePack: (LobbyThemePack) -> Unit = {},
    availableThemes: List<LobbyThemeDefinition> = LobbyThemeRegistry.builtInThemes,
    activeThemeId: String = themePack.id,
    onSelectTheme: (LobbyThemeDefinition) -> Unit = { def ->
        onSelectThemePack(if (def.family == LobbyDesignFamily.APPLE_GLASS) LobbyThemePack.IOS_GLASS else LobbyThemePack.OBSIDIAN)
    },
    onImportCustomTheme: (LobbyThemeDefinition) -> Unit = {},
    onImportCustomThemes: ((List<LobbyThemeDefinition>) -> Unit)? = null,
    onDeleteCustomTheme: (String) -> Unit = {},
    onCopyThemeJson: (String) -> Unit = {},
    onPickThemeFile: () -> Unit = {},
    pendingThemeImportText: String? = null,
    onConsumePendingThemeImportText: () -> Unit = {},
    brandConfig: LobbyBrandConfig = LobbyBrandConfig(),
    onUpdateBrandConfig: (LobbyBrandConfig) -> Unit = {},
    customLogoBitmap: ImageBitmap? = null,
    onPickCustomLogo: () -> Unit = {},
    onClearCustomLogo: () -> Unit = {},
    onSelectLauncherIcon: (LobbyLauncherIcon) -> Unit = {},
    onLaunchSplashPreview: () -> Unit = {},
    onOpenUrl: (String) -> Unit = {},
    loopbackRunning: Boolean = false,
    loopbackCopied: Boolean = false,
    loopbackSteps: List<String> = emptyList(),
    onRunLoopback: () -> Unit = {},
    onCopyLoopbackLogs: () -> Unit = {},
    localProfile: LocalProfile = LocalProfile("This device"),
    localPlatform: DevicePlatform = DevicePlatform.ANDROID,
    defaultDeviceName: String = "This device",
    onUpdateProfile: (LocalProfile) -> Unit = {},
    onTriggerTestNotification: (String) -> Unit = {},
    onLaunchOnboarding: () -> Unit = {},
    developerOptionsEnabled: Boolean = false,
    onToggleDeveloperOptions: (Boolean) -> Unit = {}
) {
    val feedback = LocalFeedback.current
    var showProfileSheet by remember { mutableStateOf(false) }

    when (selectedCategory) {
        null -> {
            Column(
                modifier = Modifier.lobbyReveal(0, key = "settingsHubTitle"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text("Settings", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                Text("Quick controls, theme, transfer engine, trust, and storage.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            }

            LobbyGroupItem(
                index = 0,
                count = 1,
                onClick = {
                    feedback.selection()
                    showProfileSheet = true
                },
                modifier = Modifier.lobbyReveal(1, key = "settingsMyProfile")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    DeviceAvatarV2(
                        name = localProfile.displayName,
                        trusted = true,
                        platform = localPlatform,
                        size = 54.dp,
                        avatarId = localProfile.avatarId,
                        avatarColorId = localProfile.avatarColorId
                    )
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = localProfile.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "My Profile · ${localPlatform.label} · Tap to edit",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        imageVector = PhosphorIcons.Bold.CaretRight,
                        contentDescription = "Edit profile",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                }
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
                    icon = PhosphorIcons.Bold.SpeakerHigh,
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
                    icon = PhosphorIcons.Bold.Vibrate,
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
                    icon = PhosphorIcons.Bold.Wind,
                    onClick = {
                        val next = if (animationMode == AnimationMode.FULL) AnimationMode.REDUCED else AnimationMode.FULL
                        onSelectAnimationMode(next)
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            data class HubTileSpec(
                val id: String,
                val title: String,
                val subtitle: String,
                val icon: ImageVector,
                val accent: Color,
                val badge: String? = null
            )
            val activeTheme = LobbyThemeRegistry.resolveDefinition(
                activeThemeId,
                availableThemes.filter { it.sourceFormat != "builtin" }
            )
            val hubTiles = listOf(
                HubTileSpec(
                    id = "appearance",
                    title = "Appearance",
                    subtitle = "${activeTheme.name} · ${themeMode.title}",
                    icon = PhosphorIcons.Bold.Palette,
                    accent = Color(0xFF5B7CFA)
                ),
                HubTileSpec(
                    id = "sounds",
                    title = "Sounds",
                    subtitle = if (feedbackSettings.soundEnabled) "${(feedbackSettings.soundVolume * 100).toInt()}% volume" else "Muted",
                    icon = PhosphorIcons.Bold.SpeakerHigh,
                    accent = Color(0xFF4CD4A9)
                ),
                HubTileSpec(
                    id = "haptics",
                    title = "Haptics",
                    subtitle = if (feedbackSettings.hapticEnabled) "${feedbackSettings.hapticIntensity.title} pulse" else "Off",
                    icon = PhosphorIcons.Bold.Vibrate,
                    accent = Color(0xFFFFB74D)
                ),
                HubTileSpec(
                    id = "motion",
                    title = "Motion",
                    subtitle = "${animationMode.title} springs",
                    icon = PhosphorIcons.Bold.Sparkle,
                    accent = Color(0xFF9C7CF4)
                ),
                HubTileSpec(
                    id = "trust",
                    title = "Sharing",
                    subtitle = when {
                        receiveWithoutConfirmation -> "Auto-accept all"
                        autoAcceptTrusted -> "Auto-accept trusted"
                        else -> "Ask every time"
                    },
                    icon = PhosphorIcons.Bold.ShieldCheck,
                    accent = Color(0xFF5B7CFA),
                    badge = "${trustedPeers.size}"
                ),
                HubTileSpec(
                    id = "discovery",
                    title = "Discovery",
                    subtitle = if (running) "Visible nearby" else "Hidden",
                    icon = PhosphorIcons.Bold.Broadcast,
                    accent = Color(0xFF26A69A),
                    badge = if (running) "Live" else "Off"
                ),
                HubTileSpec(
                    id = "performance",
                    title = "Transfers",
                    subtitle = "${performanceProfile.title} · ${performanceTuning.maxConnections} conn",
                    icon = PhosphorIcons.Bold.Gauge,
                    accent = Color(0xFF78909C)
                ),
                HubTileSpec(
                    id = "storage",
                    title = "Storage",
                    subtitle = "${if (allFilesMode) "All Files" else "SAF"} · $sharePath",
                    icon = PhosphorIcons.Bold.HardDrives,
                    accent = Color(0xFF7C8CFF),
                    badge = if (allFilesMode) "All" else "SAF"
                ),
                HubTileSpec(
                    id = "about",
                    title = "About LoBBY",
                    subtitle = "Project, support, licenses & help",
                    icon = PhosphorIcons.Bold.Info,
                    accent = Color(0xFF64B5F6)
                )
            ) + if (developerOptionsEnabled) {
                listOf(
                    HubTileSpec(
                        id = "brand_studio",
                        title = "Brand & assets",
                        subtitle = "Logo, splash & color debugger",
                        icon = PhosphorIcons.Bold.PaintBrush,
                        accent = Color(0xFF25C7B2),
                        badge = "Debug"
                    ),
                    HubTileSpec(
                        id = "debug_ui_lab",
                        title = "UI Testing Lab",
                        subtitle = "Simulate Rx/Tx progress bars, sheets & badges",
                        icon = PhosphorIcons.Bold.Flask,
                        accent = Color(0xFFFF9F43),
                        badge = "DEBUG"
                    )
                )
            } else {
                emptyList()
            }
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .lobbyReveal(3, key = "settingsHubGrid")
            ) {
                val cols = if (maxWidth >= 600.dp) 3 else 2
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    hubTiles.chunked(cols).forEach { rowTiles ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            rowTiles.forEach { tile ->
                                SettingsHubTile(
                                    title = tile.title,
                                    subtitle = tile.subtitle,
                                    icon = tile.icon,
                                    accent = tile.accent,
                                    badgeText = tile.badge,
                                    onClick = { onSelectCategory(tile.id) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                )
                            }
                            repeat(cols - rowTiles.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        "appearance" -> {
            var showCircuitCustomizer by remember { mutableStateOf(false) }
            var showThemeImportSheet by remember { mutableStateOf(false) }
            var importThemeName by remember { mutableStateOf("") }
            var importThemeRaw by remember { mutableStateOf("") }
            var importBaseFamily by remember { mutableStateOf(LobbyDesignFamily.MATERIAL_3) }
            var importError by remember { mutableStateOf<String?>(null) }
            var copiedThemeJson by remember { mutableStateOf(false) }

            LaunchedEffect(pendingThemeImportText) {
                if (!pendingThemeImportText.isNullOrBlank()) {
                    importThemeRaw = pendingThemeImportText
                    importError = null
                    showThemeImportSheet = true
                    onConsumePendingThemeImportText()
                }
            }

            val customThemesOnly = availableThemes.filter { it.sourceFormat != "builtin" }
            val activeTheme = LobbyThemeRegistry.resolveDefinition(activeThemeId, customThemesOnly)

            SettingsCategoryPage(
                title = "Appearance",
                subtitle = "Design system themes, W3C / TailwindThemeMaker imports, radar style & progress bar.",
                eyebrow = "VISUALS",
                icon = PhosphorIcons.Bold.Palette,
                accent = Color(0xFF5B7CFA),
                onBack = { onSelectCategory(null) },
                footerTip = "Themes control shapes, borders, surfaces, typography, motion, and component behavior across every screen."
            ) {
                LobbySection(title = "Theme & design system", accent = Color(0xFF5B7CFA)) {
                    LobbyGroupItem(index = 0, count = 3) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text("Theme preset", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                            availableThemes.chunked(2).forEach { rowThemes ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowThemes.forEach { def ->
                                        LobbyFilterChip(
                                            selected = activeTheme.id == def.id,
                                            onClick = {
                                                copiedThemeJson = false
                                                onSelectTheme(def)
                                            },
                                            label = def.name,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    if (rowThemes.size == 1) {
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                            Text(
                                "${activeTheme.subtitle} · ${activeTheme.family.title}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                LobbyOutlinedButton(
                                    onClick = {
                                        importError = null
                                        showThemeImportSheet = true
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text("Import W3C / CSS", maxLines = 1)
                                }
                                LobbyOutlinedButton(
                                    onClick = {
                                        onCopyThemeJson(ThemeTokenImporter.exportToW3cJson(activeTheme))
                                        copiedThemeJson = true
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Text(if (copiedThemeJson) "Copied JSON ✓" else "Export W3C JSON", maxLines = 1)
                                }
                            }
                            if (activeTheme.sourceFormat != "builtin") {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    TextButton(onClick = { onDeleteCustomTheme(activeTheme.id) }) {
                                        Text("Remove \"${activeTheme.name}\"", color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                    LobbyGroupItem(index = 1, count = 3) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Theme mode", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                ThemeMode.values().forEach { mode ->
                                    LobbyFilterChip(
                                        selected = themeMode == mode,
                                        onClick = { onSelectThemeMode(mode) },
                                        label = mode.title,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                    LobbyGroupItem(index = 2, count = 3) {
                        SettingsToggle(
                            title = "Material You wallpaper palette",
                            subtitle = "Use Android 12+ system dynamic colors.",
                            checked = dynamicColor,
                            onCheckedChange = onToggleDynamicColor
                        )
                    }
                }

                LobbySection(title = "Home radar", accent = MaterialTheme.colorScheme.primary) {
                    val radarGroupCount = if (radarStyle == RadarStyle.CIRCUIT_FLASH) 3 else 2
                    LobbyGroupItem(index = 0, count = radarGroupCount) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Radar style", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                RadarStyle.values().forEach { style ->
                                    LobbyFilterChip(
                                        selected = radarStyle == style,
                                        onClick = { onSelectRadarStyle(style) },
                                        label = style.title,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                    LobbyGroupItem(index = 1, count = radarGroupCount) {
                        SettingsToggle(
                            title = "Match UI accents to radar",
                            subtitle = if (radarStyle == RadarStyle.CIRCUIT_FLASH) {
                                "Apply the configured radar palette across Home, Transfers, Settings & the floating pill."
                            } else {
                                "Sync buttons, Transfers, Settings & the floating pill with the active radar palette."
                            },
                            checked = matchRadarAccent,
                            onCheckedChange = onToggleMatchRadarAccent
                        )
                    }
                    if (radarStyle == RadarStyle.CIRCUIT_FLASH) {
                        LobbyGroupItem(index = 2, count = radarGroupCount) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                val sigColor = CircuitFlashSettings.parseHexColorOrNull(circuitFlashSettings.signalHex) ?: Color(0xFF96E4CB)
                                val accColor = CircuitFlashSettings.parseHexColorOrNull(circuitFlashSettings.accentHex) ?: Color(0xFF88E7EA)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { showCircuitCustomizer = !showCircuitCustomizer }
                                        .padding(vertical = 2.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Box(Modifier.size(12.dp).clip(CircleShape).background(sigColor))
                                        Box(Modifier.size(12.dp).clip(CircleShape).background(accColor))
                                        Column {
                                            Text("Customize Circuit Flash", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Medium)
                                            Text(
                                                "${circuitFlashSettings.preset.name} · ${circuitFlashSettings.shape.name} · ${circuitFlashSettings.cellSizeDp.toInt()} dp",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Text(
                                        if (showCircuitCustomizer) "Hide" else "Customize",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = Color(0xFF5B7CFA),
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                AnimatedVisibility(visible = showCircuitCustomizer) {
                                    CircuitFlashCustomizer(
                                        settings = circuitFlashSettings,
                                        onUpdateSettings = onUpdateCircuitFlashSettings
                                    )
                                }
                            }
                        }
                    }
                }

                LobbySection(title = "Progress bar", accent = Color(0xFF5B7CFA)) {
                    LobbyGroupItem(index = 0, count = 1) {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            ExpressiveProgressBar(progress = 0.68f, style = progressBarStyle)
                            ProgressBarStyle.values().toList().chunked(2).forEach { rowStyles ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowStyles.forEach { st ->
                                        LobbyFilterChip(
                                            selected = progressBarStyle == st,
                                            onClick = { onSelectProgressStyle(st) },
                                            label = st.title,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                LobbyLogoAndIconSwitcherSection(
                    config = brandConfig,
                    customLogoBitmap = customLogoBitmap,
                    onUpdateConfig = onUpdateBrandConfig,
                    onPickCustomLogo = onPickCustomLogo,
                    onClearCustomLogo = onClearCustomLogo,
                    onSelectLauncherIcon = onSelectLauncherIcon
                )

                if (developerOptionsEnabled) {
                    LobbySection(title = "Brand & asset debugger", accent = Color(0xFF25C7B2)) {
                        LobbyGroupItem(index = 0, count = 1) {
                            SettingsRow(
                                title = "Open Brand & Asset Studio",
                                subtitle = "Customize colors, dither engine, custom logo & fullscreen splash",
                                icon = PhosphorIcons.Bold.PaintBrush,
                                accent = Color(0xFF25C7B2),
                                onClick = { onSelectCategory("brand_studio") }
                            )
                        }
                    }
                }
            }
            if (showThemeImportSheet) {
                LobbySheet(onDismissRequest = { showThemeImportSheet = false }) {
                    SheetHeader(
                        title = "Import custom theme",
                        icon = PhosphorIcons.Bold.Swatches,
                        subtitle = "Supports TailwindThemeMaker (:root / .dark CSS or JSON) and W3C Design Tokens JSON."
                    )
                    LobbyTextField(
                        value = importThemeName,
                        onValueChange = { importThemeName = it.take(40) },
                        label = { Text("Theme name (optional)") },
                        placeholder = { Text("e.g. Tokyo Night Glass") },
                        singleLine = true
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("Base component family", style = MaterialTheme.typography.labelLarge)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                LobbyDesignFamily.MATERIAL_3,
                                LobbyDesignFamily.APPLE_GLASS,
                                LobbyDesignFamily.FLUENT_UI
                            ).forEach { fam ->
                                LobbyFilterChip(
                                    selected = importBaseFamily == fam,
                                    onClick = { importBaseFamily = fam },
                                    label = fam.title,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                    LobbyTextField(
                        value = importThemeRaw,
                        onValueChange = {
                            importThemeRaw = it
                            importError = null
                        },
                        label = { Text("TailwindThemeMaker CSS/JSON or W3C JSON") },
                        placeholder = { Text(":root { --primary: oklch(...); --radius: 0.75rem; }") },
                        singleLine = false,
                        minLines = 4,
                        maxLines = 8,
                        isError = importError != null
                    )
                    importError?.let { err ->
                        Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    LobbyOutlinedButton(
                        onClick = onPickThemeFile,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Load .json or .css file from storage")
                    }
                    LobbyPrimaryButton(
                        text = "Import & Apply Theme",
                        onClick = {
                            when (
                                val res = ThemeTokenImporter.importThemeBundle(
                                    rawInput = importThemeRaw,
                                    preferredName = importThemeName,
                                    baseFamily = importBaseFamily
                                )
                            ) {
                                is ThemeTokenImporter.BundleImportResult.Success -> {
                                    if (res.themes.size > 1 && onImportCustomThemes != null) {
                                        onImportCustomThemes(res.themes)
                                    } else {
                                        res.themes.forEach { onImportCustomTheme(it) }
                                    }
                                    importThemeName = ""
                                    importThemeRaw = ""
                                    importError = null
                                    showThemeImportSheet = false
                                }
                                is ThemeTokenImporter.BundleImportResult.Failure -> {
                                    importError = res.reason
                                }
                            }
                        }
                    )
                }
            }
        }

        "brand_studio" -> {
            SettingsCategoryPage(
                title = "Brand & asset studio",
                subtitle = "Switch custom logos & home screen icons, inspect animations, and tune every brand color live.",
                eyebrow = "DEBUGGER",
                icon = PhosphorIcons.Bold.Aperture,
                accent = Color(0xFF25C7B2),
                onBack = { onSelectCategory(null) },
                footerTip = "Changes apply immediately to the launch splash, About showcase, and header emblem."
            ) {
                LobbyBrandStudioContent(
                    config = brandConfig,
                    onUpdateConfig = onUpdateBrandConfig,
                    onLaunchFullscreenSplash = onLaunchSplashPreview,
                    customLogoBitmap = customLogoBitmap,
                    onPickCustomLogo = onPickCustomLogo,
                    onClearCustomLogo = onClearCustomLogo,
                    onSelectLauncherIcon = onSelectLauncherIcon
                )
            }
        }

        "performance" -> {
            SettingsCategoryPage(
                title = "Transfer performance",
                subtitle = "Speed profiles, parallel worker limits, and live pair throughput benchmarking.",
                eyebrow = "ENGINE",
                icon = PhosphorIcons.Bold.Gauge,
                accent = Color(0xFF78909C),
                onBack = { onSelectCategory(null) }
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

        "trust" -> {
            SettingsCategoryPage(
                title = "Receiving & device trust",
                subtitle = "Control incoming confirmation prompts and manage paired devices.",
                eyebrow = "SECURITY",
                icon = PhosphorIcons.Bold.ShieldCheck,
                accent = Color(0xFF5B7CFA),
                onBack = { onSelectCategory(null) }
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

        "storage" -> {
            SettingsCategoryPage(
                title = "Storage & WebDAV UI",
                subtitle = "Shared folder mode, HTTP share path, bundled WebDAV UI selector, and pluggable website.",
                eyebrow = "STORAGE",
                icon = PhosphorIcons.Bold.HardDrives,
                accent = Color(0xFF7C8CFF),
                onBack = { onSelectCategory(null) },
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

        "sounds" -> {
            SettingsCategoryPage(
                title = "Sounds",
                subtitle = "Master volume, sample previews, and per-event audio cues.",
                eyebrow = "AUDIO",
                icon = PhosphorIcons.Bold.SpeakerHigh,
                accent = Color(0xFF4CD4A9),
                onBack = { onSelectCategory(null) }
            ) {
                if (feedback.isSystemSoundMuted) {
                    SettingsInfoCard(
                        title = "System sound is muted",
                        body = "Sounds follow your phone's system sound settings.",
                        icon = PhosphorIcons.Bold.SpeakerHigh,
                        accent = Color(0xFFFFB74D)
                    )
                }
                LobbySection(title = "Sound effects", accent = Color(0xFF4CD4A9)) {
                    LobbyGroupItem(index = 0, count = 2) {
                        SettingsToggle(
                            title = "Sound effects",
                            subtitle = "Play subtle audio cues for discovery, droplet impact, and completion.",
                            checked = feedbackSettings.soundEnabled,
                            onCheckedChange = { enabled ->
                                onUpdateFeedbackSettings(feedbackSettings.copy(soundEnabled = enabled))
                                if (enabled) feedback.playSound(SoundEvent.TRANSFER_COMPLETE, preview = true)
                            }
                        )
                    }
                    LobbyGroupItem(index = 1, count = 2) {
                        SettingsSlider(
                            title = "Volume",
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

                val masterOn = feedbackSettings.soundEnabled
                val eventModifier = Modifier.graphicsLayer { alpha = if (masterOn) 1f else 0.5f }
                LobbySection(title = "Per-event cues", accent = Color(0xFF4CD4A9)) {
                    val items: List<Triple<String, Boolean, Pair<SoundEvent, (Boolean) -> FeedbackSettings>>> = listOf(
                        Triple("Device found", feedbackSettings.soundDeviceFound, SoundEvent.DEVICE_FOUND to { v -> feedbackSettings.copy(soundDeviceFound = v) }),
                        Triple("Device selected", feedbackSettings.soundDeviceSelect, SoundEvent.DEVICE_SELECT to { v -> feedbackSettings.copy(soundDeviceSelect = v) }),
                        Triple("Connected", feedbackSettings.soundConnected, SoundEvent.CONNECTED to { v -> feedbackSettings.copy(soundConnected = v) }),
                        Triple("Sending started", feedbackSettings.soundSendStart, SoundEvent.SEND_START to { v -> feedbackSettings.copy(soundSendStart = v) }),
                        Triple("Incoming request", feedbackSettings.soundIncoming, SoundEvent.INCOMING_REQUEST to { v -> feedbackSettings.copy(soundIncoming = v) }),
                        Triple("Receiving started", feedbackSettings.soundReceiveStart, SoundEvent.RECEIVE_START to { v -> feedbackSettings.copy(soundReceiveStart = v) }),
                        Triple("Transfer complete", feedbackSettings.soundComplete, SoundEvent.TRANSFER_COMPLETE to { v -> feedbackSettings.copy(soundComplete = v) }),
                        Triple("Error or declined", feedbackSettings.soundError, SoundEvent.ERROR to { v -> feedbackSettings.copy(soundError = v) }),
                        Triple("Touch sounds", feedbackSettings.soundTouch, SoundEvent.CLICK to { v -> feedbackSettings.copy(soundTouch = v) })
                    )
                    items.forEachIndexed { idx, (label, checked, pair) ->
                        val (clip, updater) = pair
                        LobbyGroupItem(index = idx, count = items.size, modifier = eventModifier) {
                            SettingsToggle(
                                title = label,
                                checked = checked,
                                onCheckedChange = { v ->
                                    if (!masterOn) return@SettingsToggle
                                    onUpdateFeedbackSettings(updater(v))
                                    if (v) feedback.playSound(clip, preview = true)
                                }
                            )
                        }
                    }
                }
            }
        }

        "haptics" -> {
            val capability = feedback.hapticCapability
            SettingsCategoryPage(
                title = "Haptics",
                subtitle = "Explicit-amplitude vibration waveforms and category controls.",
                eyebrow = "TACTILE",
                icon = PhosphorIcons.Bold.Vibrate,
                accent = Color(0xFFFFB74D),
                onBack = { onSelectCategory(null) }
            ) {
                if (capability == HapticCapability.NONE) {
                    SettingsInfoCard(
                        title = "Unsupported hardware",
                        body = "This device doesn't support haptic feedback.",
                        icon = PhosphorIcons.Bold.Waveform,
                        accent = Color(0xFFFFB74D)
                    )
                } else {
                    LobbySection(title = "Haptic feedback", accent = Color(0xFFFFB74D)) {
                        LobbyGroupItem(index = 0, count = 1) {
                            SettingsToggle(
                                title = "Haptic feedback",
                                subtitle = "Tactile waveforms for selections, droplet impact, and completion.",
                                checked = feedbackSettings.hapticEnabled,
                                onCheckedChange = { enabled ->
                                    onUpdateFeedbackSettings(feedbackSettings.copy(hapticEnabled = enabled))
                                    if (enabled) feedback.playHaptic(HapticEvent.SUCCESS, preview = true)
                                }
                            )
                        }
                    }
                    if (capability == HapticCapability.AMPLITUDE_CONTROL) {
                        LobbySection(title = "Intensity", accent = Color(0xFFFFB74D)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                HapticIntensity.values().forEach { intensity ->
                                    SettingsSelectable(
                                        title = intensity.title,
                                        subtitle = "${(intensity.scale * 100).toInt()}% waveform amplitude",
                                        selected = feedbackSettings.hapticIntensity == intensity,
                                        onClick = {
                                            val updated = feedbackSettings.copy(hapticIntensity = intensity)
                                            onUpdateFeedbackSettings(updated)
                                            feedback.updateSettings(updated)
                                            feedback.playHaptic(HapticEvent.MEDIUM, preview = true)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    val hMasterOn = feedbackSettings.hapticEnabled
                    val hMod = Modifier.graphicsLayer { alpha = if (hMasterOn) 1f else 0.5f }
                    LobbySection(title = "Categories", accent = Color(0xFFFFB74D)) {
                        val cats: List<Triple<String, Boolean, Pair<HapticEvent, (Boolean) -> FeedbackSettings>>> = listOf(
                            Triple("Taps and selection", feedbackSettings.hapticTaps, HapticEvent.SELECTION to { v -> feedbackSettings.copy(hapticTaps = v) }),
                            Triple("Device selection", feedbackSettings.hapticDeviceSelect, HapticEvent.SELECTION to { v -> feedbackSettings.copy(hapticDeviceSelect = v) }),
                            Triple("Connection", feedbackSettings.hapticConnection, HapticEvent.MEDIUM to { v -> feedbackSettings.copy(hapticConnection = v) }),
                            Triple("Transfer complete", feedbackSettings.hapticComplete, HapticEvent.SUCCESS to { v -> feedbackSettings.copy(hapticComplete = v) }),
                            Triple("Errors", feedbackSettings.hapticErrors, HapticEvent.ERROR to { v -> feedbackSettings.copy(hapticErrors = v) })
                        )
                        cats.forEachIndexed { idx, (label, checked, pair) ->
                            val (evt, updater) = pair
                            LobbyGroupItem(index = idx, count = cats.size, modifier = hMod) {
                                SettingsToggle(
                                    title = label,
                                    checked = checked,
                                    onCheckedChange = { v ->
                                        if (!hMasterOn) return@SettingsToggle
                                        onUpdateFeedbackSettings(updater(v))
                                        if (v) feedback.playHaptic(evt, preview = true)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        "motion" -> {
            val fullEnabled = animationMode == AnimationMode.FULL
            SettingsCategoryPage(
                title = "Motion",
                subtitle = "Spring physics level and optional visual effects.",
                eyebrow = "ANIMATIONS",
                icon = PhosphorIcons.Bold.Sparkle,
                accent = Color(0xFF9C7CF4),
                onBack = { onSelectCategory(null) }
            ) {
                LobbySection(title = "Animations", accent = Color(0xFF9C7CF4)) {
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
                val optMod = Modifier.graphicsLayer { alpha = if (fullEnabled) 1f else 0.5f }
                LobbySection(title = "Optional effects", accent = Color(0xFF9C7CF4)) {
                    LobbyGroupItem(index = 0, count = 3, modifier = optMod) {
                        SettingsToggle(
                            title = "Ambient ripples",
                            subtitle = "Expanding discovery rings on Home radar.",
                            checked = motionOptions.fxAmbient,
                            onCheckedChange = { if (fullEnabled) onUpdateMotionOptions(motionOptions.copy(fxAmbient = it)) }
                        )
                    }
                    LobbyGroupItem(index = 1, count = 3, modifier = optMod) {
                        SettingsToggle(
                            title = "Full droplet animation",
                            subtitle = "Play the travel arc and surface impact ripples on send.",
                            checked = motionOptions.fxDroplet,
                            onCheckedChange = { if (fullEnabled) onUpdateMotionOptions(motionOptions.copy(fxDroplet = it)) }
                        )
                    }
                    LobbyGroupItem(index = 2, count = 3, modifier = optMod) {
                        SettingsToggle(
                            title = "Theme change reveal",
                            subtitle = "Circular reveal sweep when switching Light/Dark theme.",
                            checked = motionOptions.fxThemeReveal,
                            onCheckedChange = { if (fullEnabled) onUpdateMotionOptions(motionOptions.copy(fxThemeReveal = it)) }
                        )
                    }
                }
            }
        }

        "discovery" -> {
            SettingsCategoryPage(
                title = "Discovery",
                subtitle = "Nearby mDNS visibility, platform identity, and touch-to-share.",
                eyebrow = "NETWORK",
                icon = PhosphorIcons.Bold.Broadcast,
                accent = Color(0xFF26A69A),
                onBack = { onSelectCategory(null) }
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

        "about_help" -> {
            SettingsCategoryPage(
                title = "Help & troubleshooting",
                subtitle = "Frequently asked questions and connection tips.",
                eyebrow = "HELP",
                icon = PhosphorIcons.Bold.Question,
                accent = Color(0xFF64B5F6),
                onBack = { onSelectCategory(null) },
                footerTip = "Internet access is not required for local Wi-Fi or hotspot transfers."
            ) {
                HelpFaqSections()
            }
        }

        "about_licenses" -> {
            SettingsCategoryPage(
                title = "Licenses & privacy",
                subtitle = "Privacy notice, copyright, and Apache License 2.0.",
                eyebrow = "LEGAL",
                icon = PhosphorIcons.Bold.Lock,
                accent = Color(0xFF5B7CFA),
                onBack = { onSelectCategory(null) }
            ) {
                AboutLicensesSections(onOpenUrl = onOpenUrl)
            }
        }

        "about_acknowledgements" -> {
            SettingsCategoryPage(
                title = "Open-source acknowledgements",
                subtitle = "Libraries and third-party notices used inside LoBBY.",
                eyebrow = "CREDITS",
                icon = PhosphorIcons.Bold.BookOpen,
                accent = Color(0xFF5B7CFA),
                onBack = { onSelectCategory(null) },
                footerTip = "See THIRD_PARTY_NOTICES.md for full notice text."
            ) {
                AboutAcknowledgementsSection(onOpenUrl = onOpenUrl)
            }
        }

        "debug_ui_lab" -> {
            UiTestingSandboxPage(
                activeProgressStyle = progressBarStyle,
                onBack = { onSelectCategory(null) },
                onTriggerTestNotification = onTriggerTestNotification,
                onLaunchOnboarding = onLaunchOnboarding
            )
        }
        "about_diagnostics" -> {
            var confirmResetDialog by remember { mutableStateOf(false) }
            SettingsCategoryPage(
                title = "Loopback & reset",
                subtitle = "Local 127.0.0.1 transfer self-test and settings reset.",
                eyebrow = "DIAGNOSTICS",
                icon = PhosphorIcons.Bold.Lightning,
                accent = Color(0xFF64B5F6),
                onBack = { onSelectCategory(null) }
            ) {
                LoopbackSelfTestSection(
                    loopbackRunning = loopbackRunning,
                    loopbackCopied = loopbackCopied,
                    loopbackSteps = loopbackSteps,
                    onRunLoopback = onRunLoopback,
                    onCopyLoopbackLogs = onCopyLoopbackLogs
                )

                LobbySection(title = "Debug & file selector cache", accent = Color(0xFF25C7B2)) {
                    LobbyGroupItem(index = 0, count = 1) {
                        SettingsToggle(
                            title = "Persist file index & scroll state",
                            subtitle = "Caches folder listings, thumbnails (~5 MB LRU max), and scroll positions. Turn off to free caches immediately.",
                            icon = PhosphorIcons.Bold.FolderOpen,
                            accent = Color(0xFF25C7B2),
                            checked = fileSelectorPersistenceEnabled,
                            onCheckedChange = onToggleFileSelectorPersistence
                        )
                    }
                }

                LobbySection(title = "Reset settings", accent = Color(0xFFFF6B6B)) {
                    LobbyGroupItem(index = 0, count = 1) {
                        SettingsRow(
                            title = "Reset appearance, sound and haptic settings",
                            subtitle = "Restores theme, sound, haptic, and motion defaults (keeps Circuit Flash, trust & storage).",
                            icon = PhosphorIcons.Bold.Gear,
                            accent = Color(0xFFFF6B6B),
                            onClick = { confirmResetDialog = true }
                        )
                    }
                }
            }
            if (confirmResetDialog) {
                LobbyDialog(
                    onDismissRequest = { confirmResetDialog = false },
                    title = { Text("Reset appearance & feedback?") },
                    text = { Text("Resets theme, progress style, sounds, haptics, and motion toggles to defaults. Your Circuit Flash customizer, paired devices, transfer tuning, and folders will be kept.") },
                    confirmButton = {
                        Button(onClick = {
                            feedback.playHaptic(HapticEvent.WARNING, preview = true)
                            onResetAppearanceAndFeedback()
                            confirmResetDialog = false
                        }) { Text("Reset") }
                    },
                    dismissButton = {
                        TextButton(onClick = { confirmResetDialog = false }) { Text("Cancel") }
                    }
                )
            }
        }

        else -> {
            SettingsCategoryPage(
                title = "About LoBBY",
                subtitle = "Local-first file sharing by Code-xed · Apache License 2.0.",
                eyebrow = "ABOUT",
                icon = PhosphorIcons.Bold.Info,
                accent = Color(0xFF64B5F6),
                onBack = { onSelectCategory(null) }
            ) {
                AboutProjectAndSupportSections(
                    brandConfig = brandConfig,
                    customLogoBitmap = customLogoBitmap,
                    onOpenUrl = onOpenUrl
                )

                LobbySection(title = "Help, legal & diagnostics", accent = Color(0xFF5B7CFA)) {
                    LobbyGroupItem(index = 0, count = 4) {
                        SettingsRow(
                            title = "Help & troubleshooting",
                            subtitle = "FAQs, connecting phones, and browser fallback tips",
                            icon = PhosphorIcons.Bold.Question,
                            accent = Color(0xFF64B5F6),
                            onClick = { onSelectCategory("about_help") }
                        )
                    }
                    LobbyGroupItem(index = 1, count = 4) {
                        SettingsRow(
                            title = "Licenses & privacy",
                            subtitle = "Privacy notice, copyright & Apache License 2.0",
                            icon = PhosphorIcons.Bold.ShieldCheck,
                            accent = Color(0xFF5B7CFA),
                            onClick = { onSelectCategory("about_licenses") }
                        )
                    }
                    LobbyGroupItem(index = 2, count = 4) {
                        SettingsRow(
                            title = "Open-source acknowledgements",
                            subtitle = "Third-party libraries and licenses used in LoBBY",
                            icon = PhosphorIcons.Bold.BookOpen,
                            accent = Color(0xFF5B7CFA),
                            onClick = { onSelectCategory("about_acknowledgements") }
                        )
                    }
                    LobbyGroupItem(index = 3, count = 4) {
                        SettingsRow(
                            title = "Loopback test & reset",
                            subtitle = "Local 127.0.0.1 transfer self-test and restore defaults",
                            icon = PhosphorIcons.Bold.Lightning,
                            accent = Color(0xFFFF6B6B),
                            onClick = { onSelectCategory("about_diagnostics") }
                        )
                    }
                }

                LobbySection(title = "Developer", accent = Color(0xFFFF9F43)) {
                    LobbyGroupItem(index = 0, count = 1) {
                        SettingsToggle(
                            title = "Developer options",
                            subtitle = if (developerOptionsEnabled) {
                                "Brand & assets and UI Testing Lab are visible in Settings."
                            } else {
                                "Reveal Brand & Asset Studio and UI Testing Lab in Settings."
                            },
                            checked = developerOptionsEnabled,
                            onCheckedChange = onToggleDeveloperOptions,
                            icon = PhosphorIcons.Bold.Code,
                            accent = Color(0xFFFF9F43)
                        )
                    }
                }
            }
        }
    }

    if (showProfileSheet) {
        var draftName by remember(showProfileSheet) { mutableStateOf(localProfile.displayName) }
        var draftAvatarId by remember(showProfileSheet) { mutableStateOf(localProfile.avatarId) }
        var draftColorId by remember(showProfileSheet) { mutableStateOf(localProfile.avatarColorId) }
        LobbySheet(onDismissRequest = { showProfileSheet = false }) {
            val previewName = draftName.trim().ifBlank { defaultDeviceName }
            SheetHeader(
                title = "My Profile",
                icon = PhosphorIcons.Bold.User,
                subtitle = "Shown on your radar and to nearby devices when sharing."
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                DeviceAvatarV2(
                    name = previewName,
                    trusted = true,
                    platform = localPlatform,
                    size = 70.dp,
                    avatarId = draftAvatarId,
                    avatarColorId = draftColorId
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = previewName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${localPlatform.label} · ${ProfileAvatarPreset.fromId(draftAvatarId).label} · ${ProfileAvatarColorPreset.fromId(draftColorId).label}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            LobbyTextField(
                value = draftName,
                onValueChange = { draftName = it.take(36) },
                singleLine = true,
                label = { Text("Display name") },
                placeholder = { Text(defaultDeviceName) },
                trailingIcon = if (draftName.trim() != defaultDeviceName) {
                    {
                        TextButton(onClick = { draftName = defaultDeviceName }) {
                            Text("Reset")
                        }
                    }
                } else null,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "Color",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ProfileAvatarColorPreset.values().forEach { colorPreset ->
                    val swatch = profileAvatarSwatchColor(colorPreset.id, MaterialTheme.colorScheme.primary)
                    val selected = colorPreset.id == draftColorId
                    Surface(
                        shape = CircleShape,
                        color = swatch,
                        border = if (selected) BorderStroke(2.5.dp, MaterialTheme.colorScheme.onSurface) else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        onClick = {
                            feedback.selection()
                            draftColorId = colorPreset.id
                        },
                        modifier = Modifier.size(32.dp)
                    ) {}
                }
            }
            Text(
                text = "Avatar",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            val presets = ProfileAvatarPreset.values().toList()
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.chunked(4).forEach { rowPresets ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        rowPresets.forEach { preset ->
                            val selected = preset.id == draftAvatarId
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                                onClick = {
                                    feedback.selection()
                                    draftAvatarId = preset.id
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    DeviceAvatarV2(
                                        name = previewName,
                                        trusted = false,
                                        platform = DevicePlatform.UNKNOWN,
                                        size = 40.dp,
                                        avatarId = preset.id,
                                        avatarColorId = draftColorId
                                    )
                                    Text(
                                        text = preset.label,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
            LobbyPrimaryButton(
                text = "Save Profile",
                onClick = {
                    feedback.playHaptic(HapticEvent.MEDIUM)
                    onUpdateProfile(LocalProfile(previewName, draftAvatarId, draftColorId))
                    showProfileSheet = false
                },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

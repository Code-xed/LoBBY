package app.localbridge.shared.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.DiscoveryTransportMode
import app.localbridge.shared.LocalProfile
import app.localbridge.shared.ProgressBarStyle
import app.localbridge.shared.RadarStyle
import app.localbridge.shared.RemoteP2pDiagnosticsProvider
import app.localbridge.shared.RemoteP2pHomeController
import app.localbridge.shared.StorageSpaceInfo
import app.localbridge.shared.UnavailableRemoteP2pDiagnosticsProvider
import app.localbridge.shared.UnavailableRemoteP2pHomeController
import app.localbridge.shared.TransferProfile
import app.localbridge.shared.TransferTuning
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.WebdavInterfaceInfo
import app.localbridge.shared.WifiCapabilityInfo
import app.localbridge.shared.brand.LobbyBrandConfig
import app.localbridge.shared.brand.LobbyLauncherIcon
import app.localbridge.shared.components.DeviceAvatarV2
import app.localbridge.shared.components.LobbyExpressiveShape
import app.localbridge.shared.components.LobbyGroupItem
import app.localbridge.shared.components.QuickToggleTile
import app.localbridge.shared.components.SettingsHubTile
import app.localbridge.shared.design.AnimationMode
import app.localbridge.shared.design.LobbyPaletteCollections
import app.localbridge.shared.design.LobbyThemeDefinition
import app.localbridge.shared.design.LobbyThemePack
import app.localbridge.shared.design.LobbyThemeRegistry
import app.localbridge.shared.design.MotionOptions
import app.localbridge.shared.design.ThemeMode
import app.localbridge.shared.design.lobbyReveal
import app.localbridge.shared.feedback.FeedbackSettings
import app.localbridge.shared.feedback.HapticEvent
import app.localbridge.shared.feedback.LocalFeedback
import app.localbridge.shared.feedback.SoundEvent
import app.localbridge.shared.home.CircuitFlashSettings
import app.localbridge.shared.home.WebdavSecuritySettings
import app.localbridge.shared.updater.AppUpdaterController
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Broadcast
import com.adamglin.phosphoricons.bold.CaretRight
import com.adamglin.phosphoricons.bold.Flask
import com.adamglin.phosphoricons.bold.Gauge
import com.adamglin.phosphoricons.bold.HardDrives
import com.adamglin.phosphoricons.bold.Info
import com.adamglin.phosphoricons.bold.PaintBrush
import com.adamglin.phosphoricons.bold.Palette
import com.adamglin.phosphoricons.bold.ShieldCheck
import com.adamglin.phosphoricons.bold.Sparkle
import com.adamglin.phosphoricons.bold.SpeakerHigh
import com.adamglin.phosphoricons.bold.Vibrate
import com.adamglin.phosphoricons.bold.Wind

/**
 * Shared Settings Hub & Category Router (S8) delegating each settings category
 * to focused page composables.
 */
@Composable
fun SettingsScreen(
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
    autoStopMinutes: Int = 15,
    onSelectAutoStopMinutes: (Int) -> Unit = {},
    onOpenHotspotSettings: () -> Unit = {},
    transportMode: DiscoveryTransportMode = DiscoveryTransportMode.LAN_MDNS,
    onSelectTransportMode: (DiscoveryTransportMode) -> Unit = {},
    webdavEnabled: Boolean = false,
    onToggleWebdav: (Boolean) -> Unit = {},
    webdavSecurity: WebdavSecuritySettings = WebdavSecuritySettings(),
    webdavHttpsActive: Boolean = false,
    webdavHttpsPort: Int? = null,
    onUpdateWebdavSecurity: (WebdavSecuritySettings) -> Unit = {},
    onPickWebdavCertificate: () -> Unit = {},
    onClearWebdavCertificate: () -> Unit = {},
    themePack: LobbyThemePack = LobbyThemePack.OBSIDIAN,
    onSelectThemePack: (LobbyThemePack) -> Unit = {},
    availableThemes: List<LobbyThemeDefinition> = LobbyThemeRegistry.builtInThemes,
    activeThemeId: String = themePack.id,
    activePaletteId: String = LobbyPaletteCollections.ID_THEME_DEFAULT,
    onSelectPalette: (String) -> Unit = {},
    onSelectTheme: (LobbyThemeDefinition) -> Unit = { def ->
        onSelectThemePack(if (def.family.isGlassFamily) LobbyThemePack.IOS_GLASS else LobbyThemePack.OBSIDIAN)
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
    lifecycleRunning: Boolean = false,
    lifecycleCopied: Boolean = false,
    lifecycleSteps: List<String> = emptyList(),
    onRunLifecycle: () -> Unit = {},
    onCopyLifecycleLogs: () -> Unit = {},
    localProfile: LocalProfile = LocalProfile("This device"),
    localPlatform: DevicePlatform = DevicePlatform.ANDROID,
    defaultDeviceName: String = "This device",
    onUpdateProfile: (LocalProfile) -> Unit = {},
    onTriggerTestNotification: (String) -> Unit = {},
    onLaunchOnboarding: () -> Unit = {},
    appVersion: String = "",
    developerOptionsEnabled: Boolean = false,
    onToggleDeveloperOptions: (Boolean) -> Unit = {},
    remoteP2pDiagnostics: RemoteP2pDiagnosticsProvider = UnavailableRemoteP2pDiagnosticsProvider,
    onCopyRemoteP2pLogs: (String) -> Unit = {},
    remoteP2pController: RemoteP2pHomeController = UnavailableRemoteP2pHomeController,
    onCopyText: (label: String, value: String) -> Unit = { _, _ -> },
    onPasteClipboard: () -> String? = { null },
    onShareText: (title: String, value: String) -> Unit = { _, _ -> },
    onShowQrToken: (title: String, subtitle: String, token: String, shareText: String) -> Unit = { _, _, _, _ -> },
    updaterController: AppUpdaterController? = null
) {
    var showProfileSheet by remember { mutableStateOf(false) }

    when (selectedCategory) {
        null -> SettingsHubContent(
            localProfile = localProfile,
            localPlatform = localPlatform,
            feedbackSettings = feedbackSettings,
            animationMode = animationMode,
            activeThemeId = activeThemeId,
            availableThemes = availableThemes,
            themeMode = themeMode,
            receiveWithoutConfirmation = receiveWithoutConfirmation,
            autoAcceptTrusted = autoAcceptTrusted,
            trustedPeersCount = trustedPeers.size,
            running = running,
            performanceProfile = performanceProfile,
            performanceTuning = performanceTuning,
            allFilesMode = allFilesMode,
            sharePath = sharePath,
            appVersion = appVersion,
            developerOptionsEnabled = developerOptionsEnabled,
            onOpenProfileSheet = { showProfileSheet = true },
            onUpdateFeedbackSettings = onUpdateFeedbackSettings,
            onSelectAnimationMode = onSelectAnimationMode,
            onSelectCategory = onSelectCategory
        )

        "appearance" -> SettingsAppearancePage(
            availableThemes = availableThemes,
            activeThemeId = activeThemeId,
            activePaletteId = activePaletteId,
            themeMode = themeMode,
            dynamicColor = dynamicColor,
            radarStyle = radarStyle,
            matchRadarAccent = matchRadarAccent,
            circuitFlashSettings = circuitFlashSettings,
            progressBarStyle = progressBarStyle,
            brandConfig = brandConfig,
            customLogoBitmap = customLogoBitmap,
            developerOptionsEnabled = developerOptionsEnabled,
            pendingThemeImportText = pendingThemeImportText,
            onConsumePendingThemeImportText = onConsumePendingThemeImportText,
            onSelectTheme = onSelectTheme,
            onSelectPalette = onSelectPalette,
            onImportCustomTheme = onImportCustomTheme,
            onImportCustomThemes = onImportCustomThemes,
            onDeleteCustomTheme = onDeleteCustomTheme,
            onCopyThemeJson = onCopyThemeJson,
            onPickThemeFile = onPickThemeFile,
            onSelectThemeMode = onSelectThemeMode,
            onToggleDynamicColor = onToggleDynamicColor,
            onSelectRadarStyle = onSelectRadarStyle,
            onToggleMatchRadarAccent = onToggleMatchRadarAccent,
            onUpdateCircuitFlashSettings = onUpdateCircuitFlashSettings,
            onSelectProgressStyle = onSelectProgressStyle,
            onUpdateBrandConfig = onUpdateBrandConfig,
            onPickCustomLogo = onPickCustomLogo,
            onClearCustomLogo = onClearCustomLogo,
            onSelectLauncherIcon = onSelectLauncherIcon,
            onOpenBrandStudio = { onSelectCategory("brand_studio") },
            onOpenCircuitFlash = { onSelectCategory("circuit_flash") },
            onBack = { onSelectCategory(null) }
        )

        "circuit_flash" -> SettingsCircuitFlashPage(
            radarStyle = radarStyle,
            matchRadarAccent = matchRadarAccent,
            circuitFlashSettings = circuitFlashSettings,
            onSelectRadarStyle = onSelectRadarStyle,
            onToggleMatchRadarAccent = onToggleMatchRadarAccent,
            onUpdateCircuitFlashSettings = onUpdateCircuitFlashSettings,
            onBack = { onSelectCategory(null) }
        )

        "brand_studio" -> SettingsBrandStudioPage(
            brandConfig = brandConfig,
            onUpdateBrandConfig = onUpdateBrandConfig,
            onLaunchSplashPreview = onLaunchSplashPreview,
            customLogoBitmap = customLogoBitmap,
            onPickCustomLogo = onPickCustomLogo,
            onClearCustomLogo = onClearCustomLogo,
            onSelectLauncherIcon = onSelectLauncherIcon,
            onBack = { onSelectCategory(null) }
        )

        "performance" -> SettingsPerformancePage(
            performanceProfile = performanceProfile,
            performanceTuning = performanceTuning,
            onSelectProfile = onSelectProfile,
            onUpdateTuning = onUpdateTuning,
            onToggleAdaptive = onToggleAdaptive,
            onToggleAutoBenchmark = onToggleAutoBenchmark,
            nearbyDevices = nearbyDevices,
            isTrustedDevice = isTrustedDevice,
            benchmarkLoopback = benchmarkLoopback,
            benchmarkDevice = benchmarkDevice,
            benchmarkPayloadMiB = benchmarkPayloadMiB,
            benchmarkFileName = benchmarkFileName,
            benchmarkFileSize = benchmarkFileSize,
            benchmarkRunning = benchmarkRunning,
            benchmarkStatus = benchmarkStatus,
            latestBenchmarkHeadline = latestBenchmarkHeadline,
            recentBenchmarkHeadlines = recentBenchmarkHeadlines,
            progressBarStyle = progressBarStyle,
            onSelectBenchmarkLoopback = onSelectBenchmarkLoopback,
            onSelectBenchmarkDevice = onSelectBenchmarkDevice,
            onSelectBenchmarkSizeMiB = onSelectBenchmarkSizeMiB,
            onPickBenchmarkFile = onPickBenchmarkFile,
            onClearBenchmarkFile = onClearBenchmarkFile,
            onRunBenchmark = onRunBenchmark,
            onCancelBenchmark = onCancelBenchmark,
            onOpenDiagnostics = { onSelectCategory("about_diagnostics") },
            onBack = { onSelectCategory(null) }
        )

        "trust" -> SettingsTrustPage(
            receiveWithoutConfirmation = receiveWithoutConfirmation,
            autoAcceptTrusted = autoAcceptTrusted,
            trustedPeers = trustedPeers,
            onToggleReceiveWithoutConfirmation = onToggleReceiveWithoutConfirmation,
            onToggleAutoAcceptTrusted = onToggleAutoAcceptTrusted,
            onRenamePeer = onRenamePeer,
            onRevokePeer = onRevokePeer,
            onRevokeAllPeers = onRevokeAllPeers,
            onBack = { onSelectCategory(null) },
            remoteP2pController = remoteP2pController,
            remoteP2pDiagnostics = remoteP2pDiagnostics,
            onCopyText = onCopyText,
            onPasteClipboard = onPasteClipboard,
            onShareText = onShareText,
            onShowQrToken = onShowQrToken,
            onCopyLogs = onCopyRemoteP2pLogs
        )

        "storage" -> SettingsStoragePage(
            running = running,
            allFilesSupported = allFilesSupported,
            allFilesMode = allFilesMode,
            allFilesGranted = allFilesGranted,
            allFilesPathDisplay = allFilesPathDisplay,
            safPathDisplay = safPathDisplay,
            sharePath = sharePath,
            webdavServeFolderDisplay = webdavServeFolderDisplay,
            hasCustomWebdavServeFolder = hasCustomWebdavServeFolder,
            webdavInterfaces = webdavInterfaces,
            selectedWebdavInterface = selectedWebdavInterface,
            webdavEnabled = webdavEnabled,
            webdavSecurity = webdavSecurity,
            webdavHttpsActive = webdavHttpsActive,
            webdavHttpsPort = webdavHttpsPort,
            sitePathDisplay = sitePathDisplay,
            storageSpaceInfo = storageSpaceInfo,
            onToggleAllFilesMode = onToggleAllFilesMode,
            onManageAllFiles = onManageAllFiles,
            onBrowseAllFilesFolder = onBrowseAllFilesFolder,
            onChooseSafFolder = onChooseSafFolder,
            onSharePathChange = onSharePathChange,
            onChooseWebdavServeFolder = onChooseWebdavServeFolder,
            onResetWebdavServeFolder = onResetWebdavServeFolder,
            onSelectWebdavInterface = onSelectWebdavInterface,
            onOpenWebviewPreview = onOpenWebviewPreview,
            onToggleWebdav = onToggleWebdav,
            onUpdateWebdavSecurity = onUpdateWebdavSecurity,
            onPickWebdavCertificate = onPickWebdavCertificate,
            onClearWebdavCertificate = onClearWebdavCertificate,
            onChooseWebsiteFolder = onChooseWebsiteFolder,
            onBack = { onSelectCategory(null) }
        )

        "feedback", "sounds", "haptics" -> SettingsFeedbackPage(
            feedbackSettings = feedbackSettings,
            onUpdateFeedbackSettings = onUpdateFeedbackSettings,
            onBack = { onSelectCategory(null) }
        )

        "motion" -> SettingsMotionPage(
            animationMode = animationMode,
            motionOptions = motionOptions,
            onSelectAnimationMode = onSelectAnimationMode,
            onUpdateMotionOptions = onUpdateMotionOptions,
            onBack = { onSelectCategory(null) }
        )

        "discovery" -> SettingsDiscoveryPage(
            transportMode = transportMode,
            running = running,
            touchToShareAvailable = touchToShareAvailable,
            touchToShareEnabled = touchToShareEnabled,
            autoAdaptWifiLink = autoAdaptWifiLink,
            localWifiCapability = localWifiCapability,
            autoStopMinutes = autoStopMinutes,
            onSelectTransportMode = onSelectTransportMode,
            onToggleServer = onToggleServer,
            onToggleTouchToShare = onToggleTouchToShare,
            onToggleAutoAdaptWifiLink = onToggleAutoAdaptWifiLink,
            onSelectAutoStopMinutes = onSelectAutoStopMinutes,
            onOpenHotspotSettings = onOpenHotspotSettings,
            onBack = { onSelectCategory(null) }
        )

        "about_help" -> SettingsAboutHelpPage(onBack = { onSelectCategory(null) })

        "about_licenses" -> SettingsAboutLicensesPage(
            onOpenUrl = onOpenUrl,
            onBack = { onSelectCategory(null) }
        )

        "about_acknowledgements" -> SettingsAboutAcknowledgementsPage(
            onOpenUrl = onOpenUrl,
            onBack = { onSelectCategory(null) }
        )

        "debug_ui_lab" -> UiTestingSandboxPage(
            activeProgressStyle = progressBarStyle,
            onBack = { onSelectCategory(null) },
            onTriggerTestNotification = onTriggerTestNotification,
            onLaunchOnboarding = onLaunchOnboarding,
            lifecycleRunning = lifecycleRunning,
            lifecycleCopied = lifecycleCopied,
            lifecycleSteps = lifecycleSteps,
            onRunLifecycle = onRunLifecycle,
            onCopyLifecycleLogs = onCopyLifecycleLogs
        )

        "about_diagnostics" -> SettingsAboutDiagnosticsPage(
            loopbackRunning = loopbackRunning,
            loopbackCopied = loopbackCopied,
            loopbackSteps = loopbackSteps,
            fileSelectorPersistenceEnabled = fileSelectorPersistenceEnabled,
            onRunLoopback = onRunLoopback,
            onCopyLoopbackLogs = onCopyLoopbackLogs,
            onToggleFileSelectorPersistence = onToggleFileSelectorPersistence,
            onResetAppearanceAndFeedback = onResetAppearanceAndFeedback,
            remoteP2pDiagnostics = remoteP2pDiagnostics,
            onCopyRemoteP2pLogs = onCopyRemoteP2pLogs,
            onBack = { onSelectCategory(null) }
        )

        "about" -> SettingsAboutPage(
            brandConfig = brandConfig,
            customLogoBitmap = customLogoBitmap,
            appVersion = appVersion,
            developerOptionsEnabled = developerOptionsEnabled,
            onToggleDeveloperOptions = onToggleDeveloperOptions,
            onOpenUrl = onOpenUrl,
            onSelectCategory = onSelectCategory,
            onBack = { onSelectCategory(null) },
            updaterController = updaterController
        )

        else -> SettingsHubContent(
            localProfile = localProfile,
            localPlatform = localPlatform,
            feedbackSettings = feedbackSettings,
            animationMode = animationMode,
            activeThemeId = activeThemeId,
            availableThemes = availableThemes,
            themeMode = themeMode,
            receiveWithoutConfirmation = receiveWithoutConfirmation,
            autoAcceptTrusted = autoAcceptTrusted,
            trustedPeersCount = trustedPeers.size,
            running = running,
            performanceProfile = performanceProfile,
            performanceTuning = performanceTuning,
            allFilesMode = allFilesMode,
            sharePath = sharePath,
            appVersion = appVersion,
            developerOptionsEnabled = developerOptionsEnabled,
            onOpenProfileSheet = { showProfileSheet = true },
            onUpdateFeedbackSettings = onUpdateFeedbackSettings,
            onSelectAnimationMode = onSelectAnimationMode,
            onSelectCategory = onSelectCategory
        )
    }

    if (showProfileSheet) {
        SettingsProfileSheet(
            localProfile = localProfile,
            localPlatform = localPlatform,
            defaultDeviceName = defaultDeviceName,
            onDismiss = { showProfileSheet = false },
            onUpdateProfile = onUpdateProfile
        )
    }
}

private data class HubTileSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val accent: Color,
    val shape: LobbyExpressiveShape,
    val badge: String? = null
)

@Composable
private fun SettingsHubContent(
    localProfile: LocalProfile,
    localPlatform: DevicePlatform,
    feedbackSettings: FeedbackSettings,
    animationMode: AnimationMode,
    activeThemeId: String,
    availableThemes: List<LobbyThemeDefinition>,
    themeMode: ThemeMode,
    receiveWithoutConfirmation: Boolean,
    autoAcceptTrusted: Boolean,
    trustedPeersCount: Int,
    running: Boolean,
    performanceProfile: TransferProfile,
    performanceTuning: TransferTuning,
    allFilesMode: Boolean,
    sharePath: String,
    appVersion: String = "",
    developerOptionsEnabled: Boolean,
    onOpenProfileSheet: () -> Unit,
    onUpdateFeedbackSettings: (FeedbackSettings) -> Unit,
    onSelectAnimationMode: (AnimationMode) -> Unit,
    onSelectCategory: (String?) -> Unit
) {
    val feedback = LocalFeedback.current

    Column(
        modifier = Modifier.lobbyReveal(0, key = "settingsHubTitle"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Text("Settings", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
    }

    LobbyGroupItem(
        index = 0,
        count = 1,
        onClick = {
            feedback.selection()
            onOpenProfileSheet()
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

    val activeTheme = LobbyThemeRegistry.resolveDefinition(
        activeThemeId,
        availableThemes.filter { it.sourceFormat != "builtin" }
    )
    val feedbackSubtitle = when {
        feedbackSettings.soundEnabled && feedbackSettings.hapticEnabled ->
            "${(feedbackSettings.soundVolume * 100).toInt()}% vol · ${feedbackSettings.hapticIntensity.title}"
        feedbackSettings.soundEnabled ->
            "Sounds ${(feedbackSettings.soundVolume * 100).toInt()}% · Haptics off"
        feedbackSettings.hapticEnabled ->
            "Muted · ${feedbackSettings.hapticIntensity.title} haptics"
        else -> "Muted · Haptics off"
    }
    val cs = MaterialTheme.colorScheme
    val appearanceTile = HubTileSpec(
        id = "appearance",
        title = "Appearance",
        subtitle = "${activeTheme.name} · ${themeMode.title}",
        icon = PhosphorIcons.Bold.Palette,
        accent = Color(0xFFA855F7),
        shape = LobbyExpressiveShape.FLOWER_6
    )
    val trustTile = HubTileSpec(
        id = "trust",
        title = "Sharing",
        subtitle = when {
            receiveWithoutConfirmation -> "Auto-accept all"
            autoAcceptTrusted -> "Auto-accept trusted"
            else -> "Ask every time"
        },
        icon = PhosphorIcons.Bold.ShieldCheck,
        accent = Color(0xFF22C55E),
        shape = LobbyExpressiveShape.COOKIE_4,
        badge = if (trustedPeersCount > 0) "$trustedPeersCount" else null
    )
    val feedbackTile = HubTileSpec(
        id = "feedback",
        title = "Sounds & haptics",
        subtitle = feedbackSubtitle,
        icon = PhosphorIcons.Bold.SpeakerHigh,
        accent = Color(0xFFD946EF),
        shape = LobbyExpressiveShape.BURST_10
    )
    val motionTile = HubTileSpec(
        id = "motion",
        title = "Motion",
        subtitle = "${animationMode.title} springs",
        icon = PhosphorIcons.Bold.Sparkle,
        accent = Color(0xFF06B6D4),
        shape = LobbyExpressiveShape.CLOVER_4
    )
    val discoveryTile = HubTileSpec(
        id = "discovery",
        title = "Discovery",
        subtitle = if (running) "Visible nearby" else "Hidden",
        icon = PhosphorIcons.Bold.Broadcast,
        accent = Color(0xFF38BDF8),
        shape = LobbyExpressiveShape.COOKIE_10,
        badge = if (running) "Live" else "Off"
    )
    val performanceTile = HubTileSpec(
        id = "performance",
        title = "Transfers",
        subtitle = "${performanceProfile.title} · ${performanceTuning.maxConnections} conn",
        icon = PhosphorIcons.Bold.Gauge,
        accent = Color(0xFF14B8A6),
        shape = LobbyExpressiveShape.COOKIE_7
    )
    val storageTile = HubTileSpec(
        id = "storage",
        title = "Storage",
        subtitle = "${if (allFilesMode) "All Files" else "SAF"} · $sharePath",
        icon = PhosphorIcons.Bold.HardDrives,
        accent = Color(0xFFF97316),
        shape = LobbyExpressiveShape.SUNNY
    )
    val aboutTile = HubTileSpec(
        id = "about",
        title = "About LoBBY",
        subtitle = if (appVersion.isNotBlank()) "v${appVersion.trim().removePrefix("v")} · Help & info" else "Help, legal & info",
        icon = PhosphorIcons.Bold.Info,
        accent = Color(0xFF6366F1),
        shape = LobbyExpressiveShape.COOKIE_9
    )
    val devTiles = if (developerOptionsEnabled) {
        listOf(
            HubTileSpec("brand_studio", "Brand & assets", "Logo, splash & colors", PhosphorIcons.Bold.PaintBrush, Color(0xFFEC4899), LobbyExpressiveShape.COOKIE_12, badge = "Debug"),
            HubTileSpec("debug_ui_lab", "UI Testing Lab", "Simulate Rx/Tx & UI states", PhosphorIcons.Bold.Flask, Color(0xFFEAB308), LobbyExpressiveShape.SOFT_BURST, badge = "DEBUG")
        )
    } else {
        emptyList()
    }

    @Composable
    fun RenderTile(
        tile: HubTileSpec,
        modifier: Modifier,
        compact: Boolean = false
    ) {
        SettingsHubTile(
            title = tile.title,
            subtitle = tile.subtitle,
            icon = tile.icon,
            accent = tile.accent,
            badgeText = tile.badge,
            tileShape = tile.shape,
            compact = compact,
            onClick = { onSelectCategory(tile.id) },
            modifier = modifier,
            extraContent = if (!compact && tile.id == "appearance") {
                {
                    Row(
                        modifier = Modifier.padding(top = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy((-8).dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(cs.primary, cs.secondary, cs.tertiary).forEach { swatch ->
                            Box(
                                Modifier
                                    .size(24.dp)
                                    .clip(CircleShape)
                                    .background(cs.surface)
                                    .padding(2.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                            )
                        }
                        Spacer(Modifier.size(14.dp))
                        Text(
                            text = "${activeTheme.name} · ${themeMode.title}",
                            style = MaterialTheme.typography.labelLarge,
                            maxLines = 1
                        )
                    }
                }
            } else null
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .lobbyReveal(3, key = "settingsHubGrid")
    ) {
        if (maxWidth >= 600.dp) {
            val allTiles = listOf(appearanceTile, trustTile, feedbackTile, motionTile, discoveryTile, performanceTile, storageTile, aboutTile) + devTiles
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                allTiles.chunked(3).forEach { rowTiles ->
                    Row(
                        modifier = Modifier.fillMaxWidth().height(148.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowTiles.forEach { tile ->
                            RenderTile(tile, Modifier.weight(1f).fillMaxHeight())
                        }
                        repeat(3 - rowTiles.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        } else {
            // Expressive Bento rhythm: wide featured tile -> 1 tall + 2 stacked -> compact pairs
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                RenderTile(appearanceTile, Modifier.fillMaxWidth().height(150.dp), compact = false)
                Row(
                    modifier = Modifier.fillMaxWidth().height(256.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RenderTile(trustTile, Modifier.weight(1f).fillMaxHeight(), compact = false)
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        RenderTile(feedbackTile, Modifier.fillMaxWidth().weight(1f), compact = true)
                        RenderTile(motionTile, Modifier.fillMaxWidth().weight(1f), compact = true)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(136.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RenderTile(discoveryTile, Modifier.weight(1f).fillMaxHeight(), compact = true)
                    RenderTile(performanceTile, Modifier.weight(1f).fillMaxHeight(), compact = true)
                }
                Row(
                    modifier = Modifier.fillMaxWidth().height(136.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    RenderTile(storageTile, Modifier.weight(1f).fillMaxHeight(), compact = true)
                    RenderTile(aboutTile, Modifier.weight(1f).fillMaxHeight(), compact = true)
                }
                if (devTiles.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth().height(118.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        devTiles.forEach { tile ->
                            RenderTile(tile, Modifier.weight(1f).fillMaxHeight(), compact = true)
                        }
                    }
                }
            }
        }
    }
}

package app.localbridge.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.StatFs
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.localbridge.AndroidPlatformHelpers
import app.localbridge.BrowseLocation
import app.localbridge.ConfigBackupStore
import app.localbridge.FileSelectorRepository
import app.localbridge.LobbyIdentity
import app.localbridge.LobbyPreferencesStore
import app.localbridge.LoopbackSelfTest
import app.localbridge.SharedItem
import app.localbridge.TransferPerformance
import app.localbridge.WifiCapabilityProbe
import app.localbridge.shared.DiscoveryTransportMode
import app.localbridge.shared.RadarStyle
import app.localbridge.shared.SharedInfoPage
import app.localbridge.shared.StorageSpaceInfo
import app.localbridge.shared.TransferProfile
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.history.HistoryScreen
import app.localbridge.shared.home.CircuitFlashSettings
import app.localbridge.shared.nav.LobbyNavigator
import app.localbridge.shared.nav.LobbyRoute
import app.localbridge.shared.screens.FileSelectorNode
import app.localbridge.shared.screens.HomeScreen
import app.localbridge.shared.screens.IncomingTransferUi
import app.localbridge.shared.screens.PairingRequestUi
import app.localbridge.shared.screens.QueuedSendFileUi
import app.localbridge.shared.screens.SendScreen
import app.localbridge.shared.screens.SettingsScreen
import app.localbridge.state.DiscoveryAndStorageController
import app.localbridge.state.LobbyAppearanceController
import app.localbridge.state.TransferSessionController
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Top-level route switcher binding [LobbyNavigator] routes to shared KMP screens
 * and Android feature controllers.
 */
@Composable
internal fun MainScreenRoutes(
    context: Context,
    store: LobbyPreferencesStore,
    navigator: LobbyNavigator,
    appearance: LobbyAppearanceController,
    discoveryStorage: DiscoveryAndStorageController,
    transfer: TransferSessionController,
    historyListState: LazyListState,
    runOnUi: (() -> Unit) -> Unit,
    onRequestWifiDirectPermission: (String) -> Unit,
    onLaunchSharedSafPicker: () -> Unit,
    onLaunchWebdavSafPicker: () -> Unit,
    onLaunchWebsitePicker: () -> Unit,
    onLaunchBenchmarkFilePicker: () -> Unit,
    onLaunchCustomLogoPicker: () -> Unit,
    onLaunchThemeFilePicker: () -> Unit,
    onShowQrDialog: () -> Unit,
    onShowWebviewDialog: () -> Unit,
    onLaunchSplashPreview: () -> Unit,
    onLaunchOnboarding: () -> Unit
) {
    val scrollPositions = remember { mutableMapOf<String, ScrollState>() }
    val dateFormatter = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }

    val beginDevicePairing: (app.localbridge.shared.DiscoveredDevice) -> Unit = { peer ->
        transfer.beginDevicePairing(
            selectedPeer = peer,
            runOnUi = runOnUi,
            onPeerUpdated = { remoteId ->
                discoveryStorage.nearbyDevices = discoveryStorage.nearbyDevices.map {
                    if (it.baseUrl == peer.baseUrl) it.copy(deviceId = remoteId) else it
                }
            }
        )
    }

    AnimatedContent(
        targetState = navigator.currentRoute,
        transitionSpec = {
            (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                slideInVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) { it / 24 })
                .togetherWith(fadeOut(spring(stiffness = Spring.StiffnessMedium)))
        },
        label = "pageTransition"
    ) { activeRoute ->
        val currentPage = activeRoute.toLegacyPageId()
        val scrollKey = when (activeRoute) {
            is LobbyRoute.SettingsCategory -> "settings:${activeRoute.id}"
            else -> currentPage
        }
        val activeScrollState = scrollPositions.getOrPut(scrollKey) { ScrollState(0) }
        var loopbackState by remember { mutableStateOf(LoopbackSelfTest.State()) }
        var loopbackCopied by remember { mutableStateOf(false) }

        if (currentPage == "home" || currentPage == "settings" || currentPage == "send") {
            val pageHorizPad = if (currentPage == "home") 0.dp else 12.dp
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(activeScrollState)
                    .padding(horizontal = pageHorizPad)
                    .padding(top = 18.dp, bottom = 136.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                if (currentPage == "home") {
                    HomeScreen(
                        running = discoveryStorage.running,
                        status = discoveryStorage.status,
                        url = discoveryStorage.url,
                        pairingRequests = transfer.pairingRequests.map {
                            PairingRequestUi(
                                nonce = it.optString("nonce"),
                                name = it.optString("name", "LoBBY device"),
                                code = it.optString("code")
                            )
                        },
                        incomingTransfers = transfer.incomingTransfers.map {
                            IncomingTransferUi(
                                id = it.id,
                                senderName = it.senderName,
                                files = it.files,
                                totalBytes = it.totalBytes,
                                receivedBytes = it.receivedBytes,
                                speedBytesPerSecond = it.speedBytesPerSecond,
                                etaSeconds = it.etaSeconds,
                                status = it.status,
                                fileReceivedBytes = it.fileReceivedBytes
                            )
                        },
                        nearbyDevices = discoveryStorage.nearbyDevices,
                        isTrustedDevice = { device ->
                            device.deviceId?.let { LobbyIdentity.findTrustedPeer(context, it) != null } == true
                        },
                        progressBarStyle = appearance.progressBarStyle,
                        historyEntries = transfer.historyEntries,
                        hasUnseenHistory = transfer.hasUnseenHistory,
                        onDecidePairing = { nonce, accept ->
                            transfer.decidePairing(nonce, accept)?.let { discoveryStorage.status = it }
                        },
                        onDecideTransfer = { id, accept ->
                            discoveryStorage.status = transfer.decideTransfer(id, accept)
                        },
                        onOpenUrl = { targetUrl ->
                            if (!AndroidPlatformHelpers.openExternalUrl(context, targetUrl)) {
                                discoveryStorage.status = "No browser available to open the link"
                            }
                        },
                        onShowQr = onShowQrDialog,
                        onCopyUrl = { targetUrl ->
                            AndroidPlatformHelpers.copyToClipboard(context, "LoBBY address", targetUrl)
                            discoveryStorage.status = "Address copied"
                        },
                        onToggleServer = { discoveryStorage.toggleServer() },
                        onSelectDevice = { device ->
                            if (device.host.startsWith("p2p://")) {
                                discoveryStorage.status = "Connecting Wi-Fi Direct to ${device.name}…"
                                discoveryStorage.wifiDirect.connectToPeer(device.host, device.name) { _, msg ->
                                    runOnUi { discoveryStorage.status = msg }
                                }
                            } else {
                                transfer.selectedDevice = device
                                transfer.transferStatus = if (transfer.selectedFiles.isEmpty()) {
                                    "Choose files to send to ${device.name}"
                                } else {
                                    "${transfer.selectedFiles.size} file(s) ready for ${device.name}"
                                }
                                navigator.switchTab(LobbyRoute.Send)
                            }
                        },
                        onOpenHistory = {
                            transfer.markHistorySeen()
                            navigator.navigate(LobbyRoute.History)
                        },
                        localDeviceName = appearance.localProfile.displayName,
                        localAvatarId = appearance.localProfile.avatarId,
                        localAvatarColorId = appearance.localProfile.avatarColorId,
                        localPlatform = appearance.localPlatform,
                        selectedDevice = transfer.selectedDevice,
                        formatTimestamp = { ts -> dateFormatter.format(Date(ts)) },
                        radarStyle = appearance.radarStyle,
                        circuitFlashSettings = appearance.circuitFlashSettings,
                        localWifiCapability = discoveryStorage.localWifiCapability,
                        autoAdaptWifiLink = discoveryStorage.autoAdaptWifiLink,
                        onOpenHotspotSettings = { WifiCapabilityProbe.openHotspotSettings(context) },
                        transportMode = discoveryStorage.transportMode,
                        onSelectTransportMode = { discoveryStorage.selectTransportMode(it, onRequestWifiDirectPermission) },
                        webdavEnabled = discoveryStorage.webdavEnabled,
                        onToggleWebdav = { discoveryStorage.toggleWebdavEnabled(it) },
                        onUseWebdavFallback = {
                            discoveryStorage.toggleWebdavEnabled(true)
                            onShowQrDialog()
                        },
                        brandConfig = appearance.brandConfig,
                        customLogoBitmap = appearance.customLogoBitmap,
                        pairingInProgress = transfer.pairingInProgress,
                        onPairDevice = beginDevicePairing,
                        onOpenHistoryEntry = { entry, share ->
                            transfer.openHistoryEntry(entry, share) { discoveryStorage.status = it }
                        },
                        onDeleteHistoryEntry = { entry -> transfer.deleteHistoryEntry(entry) }
                    )
                }

                if (currentPage == "send") {
                    SendScreen(
                        incomingTransfers = transfer.incomingTransfers.map {
                            IncomingTransferUi(
                                id = it.id,
                                senderName = it.senderName,
                                files = it.files,
                                totalBytes = it.totalBytes,
                                receivedBytes = it.receivedBytes,
                                speedBytesPerSecond = it.speedBytesPerSecond,
                                etaSeconds = it.etaSeconds,
                                status = it.status,
                                fileReceivedBytes = it.fileReceivedBytes
                            )
                        },
                        selectedFiles = transfer.selectedFiles.map {
                            QueuedSendFileUi(it.name, it.size, it.mimeType, it.uri.toString())
                        },
                        sending = transfer.sending,
                        transferProgress = transfer.transferProgress,
                        nearbyDevices = discoveryStorage.nearbyDevices,
                        selectedDevice = transfer.selectedDevice,
                        isTrustedDevice = { device ->
                            device.deviceId?.let { LobbyIdentity.findTrustedPeer(context, it) != null } == true
                        },
                        pairingInProgress = transfer.pairingInProgress,
                        transferStatus = transfer.transferStatus,
                        progressBarStyle = appearance.progressBarStyle,
                        transferAccentColor = if (appearance.matchRadarAccent && appearance.radarStyle == RadarStyle.CIRCUIT_FLASH) {
                            CircuitFlashSettings.parseHexColorOrNull(appearance.circuitFlashSettings.signalHex)
                        } else null,
                        transferPaused = transfer.transferOperation?.isPaused() == true || transfer.transferStatus == "Paused",
                        onPauseTransfer = {
                            transfer.transferOperation?.pause()
                            transfer.transferStatus = "Paused"
                        },
                        onResumeTransfer = {
                            transfer.transferOperation?.resume()
                            transfer.transferStatus = "Sending"
                        },
                        onUseWebdavFallback = {
                            discoveryStorage.toggleWebdavEnabled(true)
                            onShowQrDialog()
                        },
                        running = discoveryStorage.running,
                        onToggleServer = { discoveryStorage.toggleServer() },
                        onClearFiles = { transfer.selectedFiles = emptyList() },
                        onOpenQueuedFiles = { discoveryStorage.showQueuedFilesSheet = true },
                        historyExpandedInSend = transfer.historyExpandedInSend,
                        historyEntries = transfer.historyEntries,
                        formatTimestamp = { ts -> dateFormatter.format(Date(ts)) },
                        onBackHome = { navigator.switchTab(LobbyRoute.Home) },
                        onPickFiles = {
                            if (discoveryStorage.selectorLocation !is BrowseLocation.SafTree) {
                                discoveryStorage.selectorLocation = FileSelectorRepository.defaultLocalLocation()
                            }
                            discoveryStorage.showFileSelectorSheet = true
                        },
                        onRemoveFile = { index ->
                            transfer.selectedFiles = transfer.selectedFiles.filterIndexed { i, _ -> i != index }
                        },
                        onSelectDevice = { device ->
                            transfer.selectedDevice = device
                            transfer.transferStatus = "Ready to send to ${device.name.removePrefix("LoBBY-")}"
                        },
                        onPairDevice = beginDevicePairing,
                        onStartTransfer = { target -> transfer.startTransfer(target, runOnUi) },
                        onCancelTransfer = {
                            transfer.transferOperation?.cancel()
                            transfer.transferStatus = "Cancelling transfer…"
                        },
                        onOpenDeviceInBrowser = { target ->
                            if (!AndroidPlatformHelpers.openExternalUrl(context, target.baseUrl)) {
                                transfer.transferStatus = "No browser available to open this device"
                            }
                        },
                        onToggleHistory = {
                            val next = !transfer.historyExpandedInSend
                            transfer.historyExpandedInSend = next
                            if (next) transfer.markHistorySeen()
                        },
                        onClearHistory = { transfer.clearHistory() },
                        onSelectHistoryEntry = { entry -> transfer.selectedHistoryTransferId = entry.id },
                        onOpenHistoryEntry = { entry, share ->
                            transfer.openHistoryEntry(entry, share) { transfer.transferStatus = it }
                        },
                        onDeleteHistoryEntry = { entry -> transfer.deleteHistoryEntry(entry) },
                        thumbnailLoader = { item ->
                            withContext(Dispatchers.IO) {
                                FileSelectorRepository.loadThumbnail(
                                    context,
                                    FileSelectorNode(
                                        id = item.id,
                                        name = item.name,
                                        isFolder = false,
                                        sizeBytes = item.size,
                                        mimeType = item.mimeType
                                    )
                                )
                            }
                        }
                    )
                }

                if (currentPage == "settings") {
                    val trustedPeers = LobbyIdentity.trustedPeers(context)
                    var expandedSettingsSection by remember { mutableStateOf<String?>(null) }
                    SettingsScreen(
                        expandedSection = expandedSettingsSection,
                        onToggleSection = { section ->
                            expandedSettingsSection = if (expandedSettingsSection == section) null else section
                        },
                        performanceProfile = transfer.performanceProfile,
                        performanceTuning = transfer.performanceTuning,
                        onSelectProfile = { transfer.selectPerformanceProfile(it) },
                        onUpdateTuning = { transfer.updatePerformanceTuning(it) },
                        onToggleAdaptive = { enabled ->
                            val updated = transfer.performanceTuning.copy(adaptive = enabled)
                            transfer.performanceTuning = updated
                            if (transfer.performanceProfile != TransferProfile.CUSTOM) {
                                transfer.performanceProfile = TransferProfile.CUSTOM
                            }
                            TransferPerformance.save(context, transfer.performanceProfile, updated)
                        },
                        onToggleAutoBenchmark = { enabled ->
                            val updated = transfer.performanceTuning.copy(automaticBenchmark = enabled)
                            transfer.performanceTuning = updated
                            if (transfer.performanceProfile != TransferProfile.CUSTOM) {
                                transfer.performanceProfile = TransferProfile.CUSTOM
                            }
                            TransferPerformance.save(context, transfer.performanceProfile, updated)
                        },
                        nearbyDevices = discoveryStorage.nearbyDevices,
                        isTrustedDevice = { device ->
                            device.deviceId?.let { LobbyIdentity.findTrustedPeer(context, it) != null } == true
                        },
                        benchmarkLoopback = transfer.benchmarkLoopback,
                        benchmarkDevice = transfer.benchmarkDevice,
                        benchmarkPayloadMiB = transfer.benchmarkPayloadMiB,
                        benchmarkFileName = transfer.benchmarkFile?.name,
                        benchmarkFileSize = transfer.benchmarkFile?.size,
                        benchmarkRunning = transfer.benchmarkRunning,
                        benchmarkStatus = transfer.benchmarkStatus,
                        latestBenchmarkHeadline = transfer.benchmarkPeer?.let { result ->
                            "Best measured median: %.1f MB/s · %d connection(s) · %d parallel file(s)".format(
                                result.bestMedianMBps,
                                result.optimalConnections,
                                result.optimalParallelFiles
                            )
                        },
                        recentBenchmarkHeadlines = TransferPerformance.loadBenchmarks(context).takeLast(5).asReversed().map { result ->
                            "${result.peerId.take(12)} · ${result.direction} · %.1f MB/s · %d workers".format(
                                result.bestMedianMBps,
                                result.optimalConnections
                            )
                        },
                        onSelectBenchmarkLoopback = { transfer.benchmarkLoopback = true },
                        onSelectBenchmarkDevice = { peer ->
                            transfer.benchmarkLoopback = false
                            transfer.benchmarkDevice = peer
                        },
                        onSelectBenchmarkSizeMiB = { sizeMiB ->
                            transfer.benchmarkFile = null
                            transfer.benchmarkPayloadMiB = sizeMiB
                        },
                        onPickBenchmarkFile = onLaunchBenchmarkFilePicker,
                        onClearBenchmarkFile = { transfer.benchmarkFile = null },
                        onRunBenchmark = { transfer.runBenchmark(runOnUi) },
                        onCancelBenchmark = { transfer.cancelBenchmark() },
                        progressBarStyle = appearance.progressBarStyle,
                        onSelectProgressStyle = { appearance.selectProgressStyle(it) },
                        receiveWithoutConfirmation = transfer.receiveWithoutConfirmation,
                        autoAcceptTrusted = transfer.autoAcceptTrusted,
                        trustedPeers = trustedPeers.map { TrustedPeerInfo(it.deviceId, it.name, it.publicKey, it.addedAt) },
                        onToggleReceiveWithoutConfirmation = { enabled ->
                            transfer.receiveWithoutConfirmation = enabled
                            store.securityPrefs.edit().putBoolean("receive_without_confirmation", enabled).apply()
                        },
                        onToggleAutoAcceptTrusted = { enabled ->
                            transfer.autoAcceptTrusted = enabled
                            store.securityPrefs.edit().putBoolean("auto_accept_trusted", enabled).apply()
                        },
                        onRenamePeer = { peer ->
                            transfer.renamePeer = trustedPeers.firstOrNull { it.deviceId == peer.deviceId }
                            transfer.renameDeviceName = peer.name
                        },
                        onRevokePeer = { peer ->
                            LobbyIdentity.removeTrustedPeer(context, peer.deviceId)
                            transfer.serverRevision++
                        },
                        onRevokeAllPeers = {
                            LobbyIdentity.removeAllTrustedPeers(context)
                            transfer.serverRevision++
                        },
                        running = discoveryStorage.running,
                        allFilesSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
                        allFilesMode = discoveryStorage.allFilesMode,
                        allFilesGranted = discoveryStorage.allFilesGranted,
                        allFilesPathDisplay = if (discoveryStorage.allFilesGranted) {
                            discoveryStorage.browserFolder.absolutePath
                        } else {
                            "All Files Access permission required"
                        },
                        safPathDisplay = discoveryStorage.shareUri?.lastPathSegment ?: "Choose a folder using Android's folder picker",
                        sharePath = discoveryStorage.sharePath,
                        hasCustomSite = discoveryStorage.siteUri != null,
                        sitePathDisplay = discoveryStorage.siteUri?.lastPathSegment ?: "No custom website selected",
                        webdavInterfaces = discoveryStorage.webdavInterfaces,
                        selectedWebdavInterface = discoveryStorage.selectedWebdavInterface,
                        onToggleAllFilesMode = { enabled ->
                            discoveryStorage.toggleAllFilesMode(enabled) {
                                AndroidPlatformHelpers.openAllFilesSettings(context) {
                                    discoveryStorage.status = "All Files Access settings are unavailable. Use SAF instead."
                                }
                            }
                        },
                        onManageAllFiles = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !AndroidPlatformHelpers.hasAllFilesAccess()) {
                                AndroidPlatformHelpers.openAllFilesSettings(context) {
                                    discoveryStorage.status = "All Files Access settings are unavailable. Use SAF instead."
                                }
                            } else if (AndroidPlatformHelpers.hasAllFilesAccess()) {
                                discoveryStorage.folderDialogTarget = "receiving"
                                discoveryStorage.folderDialog = true
                            } else {
                                discoveryStorage.status = "Use SAF on Android versions below 11."
                            }
                        },
                        onBrowseAllFilesFolder = {
                            discoveryStorage.folderDialogTarget = "receiving"
                            discoveryStorage.folderDialog = true
                        },
                        onChooseSafFolder = onLaunchSharedSafPicker,
                        onSharePathChange = { discoveryStorage.sharePath = it },
                        onSelectWebdavInterface = { discoveryStorage.selectWebdavInterface(it) },
                        onOpenWebviewPreview = onShowWebviewDialog,
                        onChooseWebsiteFolder = onLaunchWebsitePicker,
                        onBackHome = { navigator.switchTab(LobbyRoute.Home) },
                        onOpenHelp = { navigator.navigate(LobbyRoute.Help) },
                        onOpenAbout = { navigator.navigate(LobbyRoute.About) },
                        themeMode = appearance.themeMode,
                        dynamicColor = appearance.dynamicColor,
                        animationMode = appearance.animationMode,
                        feedbackSettings = appearance.feedbackSettings,
                        onSelectThemeMode = { appearance.selectThemeMode(it) },
                        onToggleDynamicColor = { appearance.toggleDynamicColor(it) },
                        onSelectAnimationMode = { appearance.selectAnimationMode(it) },
                        onUpdateFeedbackSettings = { appearance.updateFeedbackSettings(it) },
                        motionOptions = appearance.motionOptions,
                        onUpdateMotionOptions = { appearance.updateMotionOptions(it) },
                        storageSpaceInfo = remember(discoveryStorage.allFilesMode, discoveryStorage.browserFolder.absolutePath) {
                            runCatching {
                                val target = if (discoveryStorage.allFilesMode) {
                                    discoveryStorage.browserFolder
                                } else {
                                    ConfigBackupStore.defaultShareFolder()
                                }
                                val stat = StatFs(target.absolutePath)
                                StorageSpaceInfo(freeBytes = stat.availableBytes, totalBytes = stat.totalBytes)
                            }.getOrNull()
                        },
                        onToggleServer = { discoveryStorage.toggleServer() },
                        fileSelectorPersistenceEnabled = discoveryStorage.fileSelectorPersistenceEnabled,
                        onToggleFileSelectorPersistence = { enabled ->
                            discoveryStorage.fileSelectorPersistenceEnabled = enabled
                            store.prefs.edit().putBoolean("file_selector_persistence", enabled).apply()
                        },
                        onResetAppearanceAndFeedback = {
                            discoveryStorage.status = appearance.resetAppearanceAndFeedback()
                        },
                        selectedCategory = (activeRoute as? LobbyRoute.SettingsCategory)?.id,
                        onSelectCategory = { cat ->
                            if (cat == null) {
                                if (!navigator.pop()) navigator.switchTab(LobbyRoute.Settings)
                            } else {
                                navigator.navigate(LobbyRoute.SettingsCategory(cat))
                            }
                        },
                        webdavServeFolderDisplay = if (discoveryStorage.allFilesMode) {
                            discoveryStorage.webdavFileRoot?.absolutePath
                                ?: "Same as receiving folder (${discoveryStorage.browserFolder.name})"
                        } else {
                            discoveryStorage.webdavUri?.lastPathSegment ?: "Same as receiving folder"
                        },
                        hasCustomWebdavServeFolder = if (discoveryStorage.allFilesMode) {
                            discoveryStorage.webdavFileRoot != null
                        } else {
                            discoveryStorage.webdavUri != null
                        },
                        onChooseWebdavServeFolder = {
                            if (discoveryStorage.allFilesMode) {
                                discoveryStorage.folderDialogTarget = "webdav"
                                discoveryStorage.folderDialog = true
                            } else {
                                onLaunchWebdavSafPicker()
                            }
                        },
                        onResetWebdavServeFolder = {
                            if (discoveryStorage.allFilesMode) {
                                discoveryStorage.webdavFileRoot = null
                                store.prefs.edit().remove("webdav_file_root").apply()
                            } else {
                                discoveryStorage.webdavUri = null
                                store.prefs.edit().remove("webdav_uri").apply()
                            }
                            ConfigBackupStore.saveSnapshot(context)
                            discoveryStorage.status = "WebDAV folder reset to receiving folder"
                        },
                        radarStyle = appearance.radarStyle,
                        onSelectRadarStyle = { appearance.selectRadarStyle(it) },
                        circuitFlashSettings = appearance.circuitFlashSettings,
                        onUpdateCircuitFlashSettings = { appearance.updateCircuitFlashSettings(it) },
                        matchRadarAccent = appearance.matchRadarAccent,
                        onToggleMatchRadarAccent = { appearance.toggleMatchRadarAccent(it) },
                        localWifiCapability = discoveryStorage.localWifiCapability,
                        autoAdaptWifiLink = discoveryStorage.autoAdaptWifiLink,
                        onToggleAutoAdaptWifiLink = { discoveryStorage.toggleAutoAdaptWifi(it) },
                        onOpenHotspotSettings = { WifiCapabilityProbe.openHotspotSettings(context) },
                        transportMode = discoveryStorage.transportMode,
                        onSelectTransportMode = { discoveryStorage.selectTransportMode(it, onRequestWifiDirectPermission) },
                        webdavEnabled = discoveryStorage.webdavEnabled,
                        onToggleWebdav = { discoveryStorage.toggleWebdavEnabled(it) },
                        themePack = appearance.themePack,
                        onSelectThemePack = { appearance.selectThemePack(it) },
                        availableThemes = app.localbridge.shared.design.LobbyThemeRegistry.allThemes(appearance.customThemes),
                        activeThemeId = appearance.activeThemeId,
                        onSelectTheme = { appearance.selectTheme(it) },
                        onImportCustomTheme = { imported ->
                            discoveryStorage.status = appearance.importCustomTheme(imported)
                        },
                        onImportCustomThemes = { batch ->
                            appearance.importCustomThemes(batch)?.let { discoveryStorage.status = it }
                        },
                        onDeleteCustomTheme = { appearance.deleteCustomTheme(it) },
                        onCopyThemeJson = { jsonText ->
                            AndroidPlatformHelpers.copyToClipboard(context, "LoBBY W3C Design Tokens", jsonText)
                            discoveryStorage.status = "W3C Design Tokens JSON copied"
                        },
                        onPickThemeFile = onLaunchThemeFilePicker,
                        pendingThemeImportText = appearance.pendingThemeImportText,
                        onConsumePendingThemeImportText = { appearance.pendingThemeImportText = null },
                        brandConfig = appearance.brandConfig,
                        onUpdateBrandConfig = { appearance.updateBrandConfig(it) },
                        customLogoBitmap = appearance.customLogoBitmap,
                        onPickCustomLogo = onLaunchCustomLogoPicker,
                        onClearCustomLogo = { appearance.clearCustomLogo() },
                        onSelectLauncherIcon = { appearance.applyLauncherIcon(it) },
                        onLaunchSplashPreview = onLaunchSplashPreview,
                        onOpenUrl = { AndroidPlatformHelpers.openExternalUrl(context, it) },
                        loopbackRunning = loopbackState.running,
                        loopbackCopied = loopbackCopied,
                        loopbackSteps = loopbackState.steps,
                        onRunLoopback = {
                            loopbackCopied = false
                            LoopbackSelfTest.run(context) { loopbackState = it }
                        },
                        onCopyLoopbackLogs = {
                            AndroidPlatformHelpers.copyToClipboard(
                                context,
                                "LoBBY loopback logs",
                                loopbackState.steps.joinToString("\n")
                            )
                            loopbackCopied = true
                        },
                        localProfile = appearance.localProfile,
                        localPlatform = appearance.localPlatform,
                        defaultDeviceName = appearance.defaultProfileName,
                        onUpdateProfile = { updated ->
                            discoveryStorage.status = appearance.updateProfile(
                                updated = updated,
                                serverRunning = discoveryStorage.running,
                                sharePath = discoveryStorage.sharePath
                            )
                        },
                        onTriggerTestNotification = { transfer.triggerTestNotification(it) },
                        onLaunchOnboarding = onLaunchOnboarding,
                        developerOptionsEnabled = appearance.developerOptionsEnabled,
                        onToggleDeveloperOptions = { appearance.toggleDeveloperOptions(it) }
                    )
                }
            }
        } else if (currentPage == "inbox") {
            HistoryScreen(
                entries = transfer.historyEntries,
                formatTimestamp = { ts -> dateFormatter.format(Date(ts)) },
                onBack = { if (!navigator.pop()) navigator.switchTab(LobbyRoute.Home) },
                onOpenEntry = { entry, share ->
                    transfer.openHistoryEntry(entry, share) { discoveryStorage.status = it }
                },
                onDeleteEntry = { entry -> transfer.deleteHistoryEntry(entry) },
                onClearAll = { transfer.clearHistory() },
                listState = historyListState
            )
        } else {
            SharedInfoPage(
                page = currentPage,
                onBackToSettings = { navigator.switchTab(LobbyRoute.Settings) },
                onOpenUrl = { AndroidPlatformHelpers.openExternalUrl(context, it) },
                loopbackRunning = loopbackState.running,
                loopbackCopied = loopbackCopied,
                loopbackSteps = loopbackState.steps,
                onRunLoopback = {
                    loopbackCopied = false
                    LoopbackSelfTest.run(context) { loopbackState = it }
                },
                onCopyLoopbackLogs = {
                    AndroidPlatformHelpers.copyToClipboard(
                        context,
                        "LoBBY loopback logs",
                        loopbackState.steps.joinToString("\n")
                    )
                    loopbackCopied = true
                },
                brandConfig = appearance.brandConfig,
                customLogoBitmap = appearance.customLogoBitmap,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

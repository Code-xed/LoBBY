package app.localbridge.ui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.StatFs
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.asImageBitmap
import app.localbridge.shared.components.LobbyDialog
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.localbridge.AndroidPlatformHelpers
import app.localbridge.BrowseLocation
import app.localbridge.ConfigBackupStore
import app.localbridge.FileSelectorRepository
import app.localbridge.FullLifecycleSelfTest
import app.localbridge.LobbyIdentity
import app.localbridge.LobbyPreferencesStore
import app.localbridge.LoopbackSelfTest
import app.localbridge.TransferPerformance
import app.localbridge.WifiCapabilityProbe
import app.localbridge.p2p.AndroidRemoteP2pDiagnosticsProvider
import app.localbridge.p2p.AndroidRemoteP2pHomeController
import app.localbridge.shared.DiscoveryTransportMode
import app.localbridge.shared.IncomingTransferInfo
import app.localbridge.shared.RadarStyle
import app.localbridge.shared.RemoteP2pLinkKind
import app.localbridge.shared.StorageSpaceInfo
import app.localbridge.shared.TransferFileInfo
import app.localbridge.shared.TransferProfile
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.components.LobbyTextField
import app.localbridge.shared.parseRemoteP2pLinkKind
import app.localbridge.shared.history.HistoryScreen
import app.localbridge.shared.home.CircuitFlashSettings
import app.localbridge.shared.nav.LobbyNavigator
import app.localbridge.shared.nav.LobbyRoute
import app.localbridge.shared.screens.FileSelectorNode
import app.localbridge.shared.screens.HomeScreen
import app.localbridge.shared.screens.QueuedSendFileUi
import app.localbridge.shared.screens.SendScreen
import app.localbridge.shared.screens.SettingsScreen
import app.localbridge.shared.updater.AppUpdaterController
import app.localbridge.state.DiscoveryAndStorageController
import app.localbridge.state.LobbyAppearanceController
import app.localbridge.state.TransferSessionController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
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
    remoteP2pHomeController: AndroidRemoteP2pHomeController,
    historyListState: LazyListState,
    runOnUi: (() -> Unit) -> Unit,
    onRequestWifiDirectPermission: (String) -> Unit,
    onLaunchSharedSafPicker: () -> Unit,
    onLaunchWebdavSafPicker: () -> Unit,
    onLaunchWebdavCertPicker: () -> Unit,
    onLaunchWebsitePicker: () -> Unit,
    onLaunchBenchmarkFilePicker: () -> Unit,
    onLaunchCustomLogoPicker: () -> Unit,
    onLaunchThemeFilePicker: () -> Unit,
    onShowQrDialog: () -> Unit,
    onShowWebviewDialog: () -> Unit,
    onLaunchSplashPreview: () -> Unit,
    onLaunchOnboarding: () -> Unit,
    pendingP2pLink: String? = null,
    onConsumePendingP2pLink: () -> Unit = {},
    updaterController: AppUpdaterController? = null
) {
    val scrollPositions = remember { mutableMapOf<String, ScrollState>() }
    val dateFormatter = remember { SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()) }
    val remoteP2pDiagnostics = remember(context) {
        AndroidRemoteP2pDiagnosticsProvider(context.applicationContext)
    }
    val remoteP2pScope = rememberCoroutineScope()
    var remoteP2pSendJob by remember { mutableStateOf<Job?>(null) }
    var remoteP2pQrPayload by remember { mutableStateOf<List<String>?>(null) }
    var editingRemoteP2pPeer by remember { mutableStateOf<Triple<String, String, String>?>(null) }
    val remoteP2pRecipients = if (remoteP2pHomeController.available) {
        remoteP2pHomeController.state.trustedPeers.map { it.toDiscoveredDevice() }
    } else {
        emptyList()
    }
    val allRecipients = discoveryStorage.nearbyDevices + remoteP2pRecipients

    // Drop the active Send target immediately if a Direct P2P peer is unpaired locally or remotely.
    LaunchedEffect(remoteP2pRecipients, transfer.selectedDevice) {
        val current = transfer.selectedDevice
        if (current != null &&
            current.host.startsWith("remotep2p://") &&
            remoteP2pRecipients.none { it.host == current.host }
        ) {
            transfer.selectedDevice = null
            transfer.syncQueueStatus()
        }
    }

    // Sync local display profile to the Direct P2P node for peer metadata exchange.
    LaunchedEffect(
        remoteP2pHomeController.available,
        appearance.localProfile.displayName,
        appearance.localProfile.avatarId,
        appearance.localProfile.avatarColorId,
        appearance.localPlatform
    ) {
        if (remoteP2pHomeController.available) {
            remoteP2pHomeController.syncLocalProfile(
                displayName = appearance.localProfile.displayName,
                avatarId = appearance.localProfile.avatarId,
                avatarColorId = appearance.localProfile.avatarColorId,
                platform = appearance.localPlatform.txtKey
            )
        }
    }

    // Build unified IncomingTransferCard entries for Direct P2P offers & active downloads.
    val remoteP2pIncomingCards: List<IncomingTransferInfo> = if (!remoteP2pHomeController.available) {
        emptyList()
    } else {
        val stateNow = remoteP2pHomeController.state
        val peerNameById = stateNow.trustedPeers.associate { it.peerId to it.effectiveName }
        val offerCards = stateNow.incomingOffers
            .groupBy { it.senderPeerId }
            .map { (senderId, offers) ->
                val senderName = peerNameById[senderId] ?: "P2P-${senderId.take(6)}…"
                val cardId = if (offers.size == 1) {
                    offers.single().unifiedTransferId
                } else {
                    "remotep2p-batch:$senderId"
                }
                IncomingTransferInfo(
                    id = cardId,
                    senderName = senderName,
                    files = offers.map { o ->
                        val ext = o.fileName.substringAfterLast('.', "").lowercase()
                        val mime = if (ext.isNotEmpty()) {
                            android.webkit.MimeTypeMap.getSingleton()
                                .getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                        } else {
                            "application/octet-stream"
                        }
                        TransferFileInfo(name = o.fileName, size = o.fileSize, mimeType = mime)
                    },
                    totalBytes = offers.sumOf { it.fileSize },
                    status = "pending",
                    senderId = senderId
                )
            }
        val activeCard = stateNow.activeTransfer?.let { active ->
            val senderName = peerNameById[active.senderPeerId]
                ?: if (active.senderPeerId.isNotBlank()) "P2P-${active.senderPeerId.take(6)}…" else "Direct P2P"
            fun mimeOf(name: String): String {
                val ext = name.substringAfterLast('.', "").lowercase()
                return if (ext.isNotEmpty()) {
                    android.webkit.MimeTypeMap.getSingleton()
                        .getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                } else {
                    "application/octet-stream"
                }
            }
            if (active.batchFiles.isNotEmpty()) {
                IncomingTransferInfo(
                    id = "remotep2p-active:${active.batchId.ifBlank { active.senderPeerId }}",
                    senderName = senderName,
                    files = active.batchFiles.map { bf ->
                        TransferFileInfo(name = bf.fileName, size = bf.totalBytes, mimeType = mimeOf(bf.fileName))
                    },
                    totalBytes = active.batchFiles.sumOf { it.totalBytes },
                    status = if (active.paused) "paused" else "receiving",
                    senderId = active.senderPeerId,
                    receivedBytes = active.batchFiles.sumOf { bf -> if (bf.done) bf.totalBytes else bf.bytesDone },
                    fileReceivedBytes = active.batchFiles.map { bf -> if (bf.done) bf.totalBytes else bf.bytesDone },
                    speedBytesPerSecond = active.speedBytesPerSec,
                    etaSeconds = active.etaSeconds.takeIf { it >= 0L }
                )
            } else {
                IncomingTransferInfo(
                    id = "remotep2p-active:${active.senderPeerId}:${active.rootHashHex}",
                    senderName = senderName,
                    files = listOf(TransferFileInfo(name = active.fileName, size = active.totalBytes, mimeType = mimeOf(active.fileName))),
                    totalBytes = active.totalBytes,
                    status = if (active.paused) "paused" else "receiving",
                    senderId = active.senderPeerId,
                    receivedBytes = active.bytesDone,
                    fileReceivedBytes = listOf(active.bytesDone),
                    speedBytesPerSecond = active.speedBytesPerSec,
                    etaSeconds = active.etaSeconds.takeIf { it >= 0L }
                )
            }
        }
        if (activeCard != null) listOf(activeCard) + offerCards else offerCards
    }
    val allIncomingTransfers = transfer.incomingTransfers + remoteP2pIncomingCards

    val handleDecideTransfer: (String, Boolean) -> Unit = { id, accept ->
        when {
            id.startsWith("remotep2p-batch:") -> {
                val senderId = id.removePrefix("remotep2p-batch:")
                if (accept) {
                    remoteP2pScope.launch { remoteP2pHomeController.acceptAllOffersFrom(senderId) }
                } else {
                    remoteP2pHomeController.declineAllOffersFrom(senderId)
                }
            }
            id.startsWith("remotep2p-offer:") -> {
                val match = remoteP2pHomeController.state.incomingOffers.firstOrNull {
                    it.unifiedTransferId == id
                }
                if (match != null) {
                    if (accept) {
                        remoteP2pScope.launch { remoteP2pHomeController.acceptIncomingOffer(match) }
                    } else {
                        remoteP2pHomeController.declineIncomingOffer(match)
                    }
                }
            }
            id.startsWith("remotep2p-active:") -> {
                if (!accept) remoteP2pHomeController.cancelActiveTransfer()
            }
            else -> discoveryStorage.status = transfer.decideTransfer(id, accept)
        }
    }
    val handleSetTransferPaused: (String, Boolean) -> Unit = { id, pause ->
        if (id.startsWith("remotep2p-active:")) {
            val currentlyPaused = remoteP2pHomeController.state.activeTransfer?.paused == true
            if (currentlyPaused != pause) remoteP2pHomeController.togglePauseActiveTransfer()
        } else {
            discoveryStorage.status = transfer.setTransferPaused(id, pause)
        }
    }

    editingRemoteP2pPeer?.let { (peerId, initialName, initialAddrs) ->
        var draftName by remember(peerId) { mutableStateOf(initialName) }
        var draftAddrs by remember(peerId) { mutableStateOf(initialAddrs) }
        LobbyDialog(
            onDismissRequest = { editingRemoteP2pPeer = null },
            title = { Text("Edit Direct P2P peer") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LobbyTextField(
                        value = draftName,
                        onValueChange = { draftName = it.take(48) },
                        label = { Text("Display name") },
                        singleLine = true
                    )
                    LobbyTextField(
                        value = draftAddrs,
                        onValueChange = { draftAddrs = it },
                        label = { Text("Direct IP:port (comma-separated)") },
                        placeholder = { Text("192.168.1.20:41000") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (draftName.isNotBlank()) {
                            remoteP2pHomeController.renamePeer(peerId, draftName)
                        }
                        val parsed = draftAddrs.split(',').map { it.trim() }.filter { it.isNotBlank() }
                        remoteP2pHomeController.updatePeerAddresses(peerId, parsed)
                        editingRemoteP2pPeer = null
                    }
                ) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingRemoteP2pPeer = null }) {
                    Text("Cancel")
                }
            }
        )
    }

    LaunchedEffect(pendingP2pLink, remoteP2pHomeController.available) {
        val link = pendingP2pLink ?: return@LaunchedEffect
        if (!remoteP2pHomeController.available) {
            onConsumePendingP2pLink()
            return@LaunchedEffect
        }
        discoveryStorage.transportMode = DiscoveryTransportMode.REMOTE_P2P
        navigator.switchTab(LobbyRoute.Home)
        remoteP2pHomeController.ensureRunning()
        when (parseRemoteP2pLinkKind(link)) {
            RemoteP2pLinkKind.PAIR -> remoteP2pHomeController.acceptInvitation(link)
            RemoteP2pLinkKind.FILE -> remoteP2pHomeController.previewManifest(link)
            null -> Unit
        }
        onConsumePendingP2pLink()
    }
    remoteP2pQrPayload?.let { payload ->
        val title = payload[0]
        val subtitle = payload[1]
        val token = payload[2]
        val shareText = payload[3]
        val qrBitmap = remember(shareText) {
            if (shareText.length <= 2200) {
                runCatching { AndroidPlatformHelpers.createQrBitmap(shareText) }.getOrNull()
            } else {
                null
            }
        }
        LobbyDialog(
            onDismissRequest = { remoteP2pQrPayload = null },
            title = { Text(title) },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = subtitle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (qrBitmap != null) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = title,
                            modifier = Modifier.size(220.dp)
                        )
                    } else {
                        Text(
                            text = "This token is too large for a QR code. Use Share or Copy instead.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, title)
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, title))
                    }
                ) {
                    Text("Share")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        AndroidPlatformHelpers.copyToClipboard(context, title, token)
                        discoveryStorage.status = "$title copied"
                        remoteP2pQrPayload = null
                    }
                ) {
                    Text("Copy code")
                }
            }
        )
    }
    LaunchedEffect(discoveryStorage.transportMode, remoteP2pHomeController.available) {
        if (discoveryStorage.transportMode == DiscoveryTransportMode.REMOTE_P2P &&
            !remoteP2pHomeController.available
        ) {
            discoveryStorage.transportMode = DiscoveryTransportMode.LAN_MDNS
        }
    }

    val beginDevicePairing: (app.localbridge.shared.DiscoveredDevice) -> Unit = { peer ->
        transfer.beginDevicePairing(
            selectedPeer = peer,
            runOnUi = runOnUi,
            onPeerUpdated = { resolved ->
                discoveryStorage.nearbyDevices = discoveryStorage.nearbyDevices.map {
                    if (it.baseUrl == peer.baseUrl) resolved else it
                }
                if (transfer.selectedDevice?.baseUrl == peer.baseUrl) {
                    transfer.selectedDevice = resolved
                }
            }
        )
    }

    AnimatedContent(
        targetState = navigator.currentRoute,
        transitionSpec = {
            val fromRoot = initialState.isRootTab()
            val toRoot = targetState.isRootTab()
            when {
                fromRoot && toRoot ->
                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                fromRoot && !toRoot ->
                    (slideInHorizontally(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) { it / 4 } +
                        fadeIn(tween(180)))
                        .togetherWith(slideOutHorizontally(tween(180)) { -it / 6 } + fadeOut(tween(140)))
                !fromRoot && toRoot ->
                    (slideInHorizontally(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) { -it / 6 } +
                        fadeIn(tween(180)))
                        .togetherWith(slideOutHorizontally(tween(180)) { it / 4 } + fadeOut(tween(140)))
                else ->
                    (slideInHorizontally(spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)) { it / 5 } +
                        fadeIn(tween(180)))
                        .togetherWith(fadeOut(tween(140)))
            }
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
        var lifecycleState by remember { mutableStateOf(FullLifecycleSelfTest.State()) }
        var lifecycleCopied by remember { mutableStateOf(false) }

        if (currentPage == "home" || currentPage == "settings" || currentPage == "send") {
            Column(
                Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .verticalScroll(activeScrollState)
                    .padding(horizontal = 12.dp)
                    .padding(top = 18.dp, bottom = 136.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                if (currentPage == "home") {
                    HomeScreen(
                        running = discoveryStorage.running,
                        status = discoveryStorage.status,
                        url = discoveryStorage.url,
                        pairingRequests = transfer.pairingRequests,
                        incomingTransfers = allIncomingTransfers,
                        nearbyDevices = discoveryStorage.nearbyDevices,
                        isTrustedDevice = { device ->
                            device.host.startsWith("remotep2p://") ||
                                device.deviceId?.let { LobbyIdentity.findTrustedPeer(context, it) != null } == true
                        },
                        progressBarStyle = appearance.progressBarStyle,
                        historyEntries = transfer.historyEntries,
                        hasUnseenHistory = transfer.hasUnseenHistory,
                        onDecidePairing = { nonce, accept ->
                            transfer.decidePairing(nonce, accept)?.let { discoveryStorage.status = it }
                        },
                        onDecideTransfer = handleDecideTransfer,
                        onSetTransferPaused = handleSetTransferPaused,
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
                                if (transfer.selectedFiles.isEmpty()) {
                                    transfer.transferStatus = "Choose files to send to ${device.name.removePrefix("LoBBY-")}"
                                } else {
                                    transfer.syncQueueStatus()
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
                        onSelectHistoryEntry = { entry -> transfer.selectedHistoryTransferId = entry.id },
                        onDeleteHistoryEntry = { entry -> transfer.deleteHistoryEntry(entry) },
                        remoteP2pController = remoteP2pHomeController,
                        onCopyRemoteP2pText = { label, value ->
                            AndroidPlatformHelpers.copyToClipboard(context, label, value)
                            discoveryStorage.status = "$label copied"
                        },
                        onPasteRemoteP2pClipboard = {
                            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            manager?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
                                ?.coerceToText(context)?.toString()
                        },
                        onShareRemoteP2pText = { title, value ->
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, title)
                                putExtra(Intent.EXTRA_TEXT, value)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, title))
                        },
                        onShowRemoteP2pQr = { title, subtitle, token, shareText ->
                            remoteP2pQrPayload = listOf(title, subtitle, token, shareText)
                        },
                        onRemoteP2pPeerPaired = {
                            if (remoteP2pQrPayload?.getOrNull(0)?.startsWith("Pair") == true) {
                                remoteP2pQrPayload = null
                            }
                        },
                        onEditRemoteP2pPeer = { peerId, currentName, currentAddrs ->
                            editingRemoteP2pPeer = Triple(peerId, currentName, currentAddrs.joinToString(", "))
                        }
                    )
                }

                if (currentPage == "send") {
                    SendScreen(
                        incomingTransfers = allIncomingTransfers,
                        selectedFiles = transfer.selectedFiles.map {
                            QueuedSendFileUi(it.name, it.size, it.mimeType, it.uri.toString())
                        },
                        sending = transfer.sending,
                        transferProgress = transfer.transferProgress,
                        nearbyDevices = allRecipients,
                        selectedDevice = transfer.selectedDevice,
                        isTrustedDevice = { device ->
                            device.host.startsWith("remotep2p://") ||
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
                        showWebdavFallback = discoveryStorage.transportMode != DiscoveryTransportMode.REMOTE_P2P,
                        running = discoveryStorage.running,
                        onToggleServer = { discoveryStorage.toggleServer() },
                        onClearFiles = { transfer.clearSelectedFiles() },
                        onDismissTransfer = { transfer.dismissTransferResult() },
                        onOpenQueuedFiles = { discoveryStorage.showQueuedFilesSheet = true },
                        historyEntries = transfer.historyEntries,
                        onBackHome = { navigator.switchTab(LobbyRoute.Home) },
                        onPickFiles = {
                            if (discoveryStorage.selectorLocation !is BrowseLocation.SafTree) {
                                discoveryStorage.selectorLocation = FileSelectorRepository.defaultLocalLocation()
                            }
                            discoveryStorage.showFileSelectorSheet = true
                        },
                        onRemoveFile = { index -> transfer.removeSelectedFileAt(index) },
                        onSelectDevice = { device ->
                            transfer.selectedDevice = device
                            transfer.syncQueueStatus()
                        },
                        onDeselectDevice = {
                            transfer.selectedDevice = null
                            transfer.syncQueueStatus()
                        },
                        onPairDevice = beginDevicePairing,
                        onStartTransfer = { target ->
                            if (target.host.startsWith("remotep2p://")) {
                                val peerId = target.host.removePrefix("remotep2p://")
                                val queued = transfer.selectedFiles.toList()
                                if (queued.isEmpty()) {
                                    transfer.transferStatus = "Select files to send first"
                                } else {
                                    remoteP2pSendJob?.cancel()
                                    val job = remoteP2pScope.launch(start = CoroutineStart.LAZY) {
                                        val selfJob = currentCoroutineContext()[Job]
                                        val totalBytes = queued.sumOf { it.size.coerceAtLeast(0L) }
                                        val fileTotals = queued.map { it.size.coerceAtLeast(0L) }
                                        val fileBytes = MutableList(queued.size) { 0L }
                                        try {
                                            transfer.sending = true
                                            transfer.transferProgress = app.localbridge.shared.TransferProgress(
                                                status = "Starting Direct P2P node…",
                                                transferredBytes = 0L,
                                                totalBytes = totalBytes,
                                                currentFile = queued.first().name,
                                                currentFileIndex = 0,
                                                fileCount = queued.size,
                                                completedFiles = 0,
                                                fileBytes = fileBytes.toList(),
                                                fileTotalBytes = fileTotals,
                                                phase = app.localbridge.shared.SendPhase.PREPARING
                                            )
                                            remoteP2pHomeController.ensureRunning()
                                            var sentCount = 0
                                            var failedMsg: String? = null
                                            for ((idx, item) in queued.withIndex()) {
                                                val statusLine = "Offering ${item.name} (${idx + 1}/${queued.size}) via Direct P2P…"
                                                transfer.transferStatus = statusLine
                                                transfer.transferProgress = app.localbridge.shared.TransferProgress(
                                                    status = statusLine,
                                                    transferredBytes = fileBytes.sum(),
                                                    totalBytes = totalBytes,
                                                    currentFile = item.name,
                                                    currentFileIndex = idx,
                                                    fileCount = queued.size,
                                                    completedFiles = sentCount,
                                                    fileBytes = fileBytes.toList(),
                                                    fileTotalBytes = fileTotals,
                                                    phase = app.localbridge.shared.SendPhase.SENDING
                                                )
                                                remoteP2pHomeController.sendPickedUriToPeer(
                                                    uri = item.uri,
                                                    peerId = peerId,
                                                    displayNameHint = item.name
                                                )
                                                val err = remoteP2pHomeController.state.lastError
                                                if (err != null) {
                                                    failedMsg = err
                                                    break
                                                }
                                                fileBytes[idx] = item.size.coerceAtLeast(0L)
                                                sentCount++
                                            }
                                            transfer.sending = false
                                            if (failedMsg != null) {
                                                val errMsg = "Direct P2P offer failed: $failedMsg"
                                                transfer.transferStatus = errMsg
                                                transfer.transferProgress = app.localbridge.shared.TransferProgress(
                                                    status = errMsg,
                                                    transferredBytes = fileBytes.sum(),
                                                    totalBytes = totalBytes,
                                                    fileCount = queued.size,
                                                    completedFiles = sentCount,
                                                    fileBytes = fileBytes.toList(),
                                                    fileTotalBytes = fileTotals,
                                                    finished = true,
                                                    error = failedMsg,
                                                    phase = app.localbridge.shared.SendPhase.FAILED
                                                )
                                            } else {
                                                val doneMsg = "Sent $sentCount file offer${if (sentCount == 1) "" else "s"} to ${target.name}"
                                                transfer.clearSelectedFiles()
                                                transfer.transferStatus = doneMsg
                                                transfer.transferProgress = app.localbridge.shared.TransferProgress(
                                                    status = doneMsg,
                                                    transferredBytes = totalBytes,
                                                    totalBytes = totalBytes,
                                                    fileCount = queued.size,
                                                    completedFiles = sentCount,
                                                    fileBytes = fileTotals,
                                                    fileTotalBytes = fileTotals,
                                                    finished = true,
                                                    phase = app.localbridge.shared.SendPhase.COMPLETED
                                                )
                                            }
                                        } catch (cancelled: CancellationException) {
                                            if (remoteP2pSendJob == selfJob) {
                                                transfer.sending = false
                                                transfer.transferStatus = "Cancelled"
                                                transfer.transferProgress = null
                                            }
                                            throw cancelled
                                        } finally {
                                            if (remoteP2pSendJob == selfJob) {
                                                remoteP2pSendJob = null
                                            }
                                        }
                                    }
                                    remoteP2pSendJob = job
                                    if (!job.start() && remoteP2pSendJob == job) {
                                        remoteP2pSendJob = null
                                    }
                                }
                            } else {
                                transfer.startTransfer(target, runOnUi)
                            }
                        },
                        onCancelTransfer = {
                            val p2pJob = remoteP2pSendJob
                            if (p2pJob != null) {
                                if (p2pJob.isActive) p2pJob.cancel()
                                remoteP2pSendJob = null
                                transfer.sending = false
                                transfer.transferStatus = "Cancelled"
                                transfer.transferProgress = null
                            } else {
                                transfer.transferOperation?.cancel()
                                transfer.transferStatus = "Cancelling transfer…"
                            }
                        },
                        onOpenDeviceInBrowser = { target ->
                            if (!AndroidPlatformHelpers.openExternalUrl(context, target.baseUrl)) {
                                transfer.transferStatus = "No browser available to open this device"
                            }
                        },
                        onOpenHistoryEntry = { entry, share ->
                            transfer.openHistoryEntry(entry, share) { transfer.transferStatus = it }
                        },
                        onDeleteHistoryEntry = { entry -> transfer.deleteHistoryEntry(entry) },
                        onDecideTransfer = handleDecideTransfer,
                        onSetTransferPaused = handleSetTransferPaused,
                        resumableSends = transfer.resumableSends.map {
                            app.localbridge.shared.ResumableSendUi(
                                transferId = it.transferId,
                                receiverName = it.receiverName,
                                fileCount = it.files.size,
                                totalBytes = it.totalBytes
                            )
                        },
                        onResumeSend = { transferId ->
                            transfer.resumableSends.firstOrNull { it.transferId == transferId }?.let { checkpoint ->
                                transfer.resumeTransfer(checkpoint, runOnUi) {
                                    allRecipients.firstOrNull {
                                        it.deviceId == checkpoint.receiverDeviceId &&
                                            !it.host.startsWith("remotep2p://")
                                    }
                                }
                            }
                        },
                        onDiscardResumableSend = { transferId ->
                            transfer.discardResumableSend(transferId)
                        },
                        onOpenHistory = {
                            transfer.markHistorySeen()
                            navigator.navigate(LobbyRoute.History)
                        },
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
                    val trustedPeers = remember(transfer.serverRevision) {
                        LobbyIdentity.trustedPeers(context)
                    }
                    SettingsScreen(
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
                        nearbyDevices = allRecipients,
                        isTrustedDevice = { device ->
                            device.host.startsWith("remotep2p://") ||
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
                        trustedPeers = trustedPeers.map {
                            TrustedPeerInfo(it.deviceId, it.name, it.publicKey, it.addedAt, it.avatarId, it.avatarColorId)
                        } + if (remoteP2pHomeController.available) {
                            remoteP2pHomeController.state.trustedPeers.map { peer ->
                                TrustedPeerInfo(
                                    deviceId = "remotep2p:${peer.peerId}",
                                    name = peer.effectiveName,
                                    publicKey = "Direct P2P",
                                    addedAt = peer.pairedAtUnixSecs * 1000L,
                                    avatarId = peer.avatarId,
                                    avatarColorId = peer.avatarColorId
                                )
                            }
                        } else {
                            emptyList()
                        },
                        onToggleReceiveWithoutConfirmation = { enabled ->
                            transfer.receiveWithoutConfirmation = enabled
                            store.securityPrefs.edit().putBoolean("receive_without_confirmation", enabled).apply()
                        },
                        onToggleAutoAcceptTrusted = { enabled ->
                            transfer.autoAcceptTrusted = enabled
                            store.securityPrefs.edit().putBoolean("auto_accept_trusted", enabled).apply()
                        },
                        onRenamePeer = { peer ->
                            if (peer.deviceId.startsWith("remotep2p:")) {
                                val rawId = peer.deviceId.removePrefix("remotep2p:")
                                val meta = remoteP2pHomeController.state.trustedPeers.firstOrNull { it.peerId == rawId }
                                editingRemoteP2pPeer = Triple(
                                    rawId,
                                    meta?.effectiveName ?: peer.name,
                                    meta?.knownAddrs.orEmpty().joinToString(", ")
                                )
                            } else {
                                transfer.renamePeer = trustedPeers.firstOrNull { it.deviceId == peer.deviceId }
                                transfer.renameDeviceName = peer.name
                            }
                        },
                        onRevokePeer = { peer ->
                            if (peer.deviceId.startsWith("remotep2p:")) {
                                val rawId = peer.deviceId.removePrefix("remotep2p:")
                                remoteP2pScope.launch { remoteP2pHomeController.revokePeer(rawId) }
                            } else {
                                LobbyIdentity.removeTrustedPeer(context, peer.deviceId)
                                transfer.serverRevision++
                            }
                        },
                        onRevokeAllPeers = {
                            LobbyIdentity.removeAllTrustedPeers(context)
                            val remotePeerIds = if (remoteP2pHomeController.available) {
                                remoteP2pHomeController.state.trustedPeers.map { it.peerId }
                            } else {
                                emptyList()
                            }
                            remotePeerIds.forEach { peerId ->
                                remoteP2pScope.launch { remoteP2pHomeController.revokePeer(peerId) }
                            }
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
                        autoStopMinutes = discoveryStorage.autoStopMinutes,
                        onSelectAutoStopMinutes = { discoveryStorage.updateAutoStopMinutes(it) },
                        onOpenHotspotSettings = { WifiCapabilityProbe.openHotspotSettings(context) },
                        transportMode = discoveryStorage.transportMode,
                        onSelectTransportMode = { discoveryStorage.selectTransportMode(it, onRequestWifiDirectPermission) },
                        webdavEnabled = discoveryStorage.webdavEnabled,
                        onToggleWebdav = { discoveryStorage.toggleWebdavEnabled(it) },
                        webdavSecurity = discoveryStorage.webdavSecurity,
                        webdavHttpsActive = discoveryStorage.webdavTlsActive,
                        webdavHttpsPort = discoveryStorage.webdavPort,
                        onUpdateWebdavSecurity = { discoveryStorage.updateWebdavSecurity(it) },
                        onPickWebdavCertificate = onLaunchWebdavCertPicker,
                        onClearWebdavCertificate = { discoveryStorage.clearWebdavCertificate() },
                        themePack = appearance.themePack,
                        onSelectThemePack = { appearance.selectThemePack(it) },
                        availableThemes = app.localbridge.shared.design.LobbyThemeRegistry.allThemes(appearance.customThemes),
                        activeThemeId = appearance.activeThemeId,
                        activePaletteId = appearance.activePaletteId,
                        onSelectTheme = { appearance.selectTheme(it) },
                        onSelectPalette = { appearance.selectPalette(it) },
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
                        lifecycleRunning = lifecycleState.running,
                        lifecycleCopied = lifecycleCopied,
                        lifecycleSteps = lifecycleState.steps,
                        onRunLifecycle = {
                            lifecycleCopied = false
                            FullLifecycleSelfTest.run(context) { lifecycleState = it }
                        },
                        onCopyLifecycleLogs = {
                            AndroidPlatformHelpers.copyToClipboard(
                                context,
                                "LoBBY full lifecycle logs",
                                lifecycleState.steps.joinToString("\n")
                            )
                            lifecycleCopied = true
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
                        appVersion = remember(context) {
                            runCatching {
                                context.packageManager.getPackageInfo(context.packageName, 0).versionName
                            }.getOrNull().orEmpty()
                        },
                        developerOptionsEnabled = appearance.developerOptionsEnabled,
                        onToggleDeveloperOptions = { appearance.toggleDeveloperOptions(it) },
                        remoteP2pDiagnostics = remoteP2pDiagnostics,
                        onCopyRemoteP2pLogs = { logs ->
                            AndroidPlatformHelpers.copyToClipboard(
                                context,
                                "LOBBY direct P2P logs",
                                logs
                            )
                        },
                        remoteP2pController = remoteP2pHomeController,
                        onCopyText = { label, value ->
                            AndroidPlatformHelpers.copyToClipboard(context, label, value)
                            discoveryStorage.status = "$label copied"
                        },
                        onPasteClipboard = {
                            val manager = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            manager?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)
                                ?.coerceToText(context)?.toString()
                        },
                        onShareText = { title, value ->
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, title)
                                putExtra(Intent.EXTRA_TEXT, value)
                            }
                            context.startActivity(Intent.createChooser(sendIntent, title))
                        },
                        onShowQrToken = { title, subtitle, token, shareText ->
                            remoteP2pQrPayload = listOf(title, subtitle, token, shareText)
                        },
                        updaterController = updaterController
                    )
                }
            }
        } else {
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
        }
    }
}

private fun LobbyRoute.isRootTab(): Boolean =
    this is LobbyRoute.Home || this is LobbyRoute.Send || this is LobbyRoute.Settings

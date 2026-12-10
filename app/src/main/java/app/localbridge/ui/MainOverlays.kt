package app.localbridge.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.localbridge.AndroidPlatformHelpers
import app.localbridge.BrowseLocation
import app.localbridge.ConfigBackupStore
import app.localbridge.FileSelectorRepository
import app.localbridge.LobbyIdentity
import app.localbridge.LobbyPreferencesStore
import app.localbridge.SelectedSelectorEntry
import app.localbridge.shared.BouncyCard
import app.localbridge.shared.components.LobbyDialog
import app.localbridge.shared.components.LobbyTextField
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.receive.IncomingSheet
import app.localbridge.shared.screens.FileSelectorBreadcrumb
import app.localbridge.shared.screens.FileSelectorSheet
import app.localbridge.shared.screens.FirstLaunchGuideOverlay
import app.localbridge.shared.screens.GuidePermissionItem
import app.localbridge.shared.screens.IncomingTransferUi
import app.localbridge.shared.screens.QueuedFilesPreviewSheet
import app.localbridge.shared.screens.QueuedSendFileUi
import app.localbridge.shared.brand.LobbySplashOverlay
import app.localbridge.state.DiscoveryAndStorageController
import app.localbridge.state.LobbyAppearanceController
import app.localbridge.state.TransferSessionController
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Broadcast
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.WifiHigh
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Renders all modal dialogs, bottom sheets, onboarding, and splash overlays hosted above the main shell.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MainOverlays(
    context: Context,
    store: LobbyPreferencesStore,
    appearance: LobbyAppearanceController,
    discoveryStorage: DiscoveryAndStorageController,
    transfer: TransferSessionController,
    selectorScope: CoroutineScope,
    appActive: Boolean,
    showSplashOverlay: Boolean,
    splashPlayTrigger: Int,
    onFinishSplash: () -> Unit,
    showFirstLaunchGuide: Boolean,
    onFinishFirstLaunchGuide: () -> Unit,
    storagePermissionDialog: Boolean,
    onDismissStorageDialog: () -> Unit,
    showExitConfirmDialog: Boolean,
    onDismissExitDialog: () -> Unit,
    onConfirmExit: () -> Unit,
    qrDialog: Boolean,
    onDismissQrDialog: () -> Unit,
    webviewDialog: Boolean,
    onDismissWebviewDialog: () -> Unit,
    notificationsGranted: Boolean,
    nearbyWifiGranted: Boolean,
    onRequestNotificationPermission: () -> Unit,
    onRequestWifiPermission: () -> Unit,
    onLaunchSharedSafPicker: () -> Unit,
    onLaunchSendFolderPicker: () -> Unit,
    onLaunchSendFilePicker: () -> Unit
) {
    if (discoveryStorage.folderDialog) {
        val folder = discoveryStorage.browserFolder
        val entries = remember(folder) {
            folder.listFiles()?.filter { it.isDirectory && it.canRead() }?.sortedBy { it.name.lowercase() } ?: emptyList()
        }
        LobbyDialog(
            onDismissRequest = { discoveryStorage.folderDialog = false },
            title = { Text(if (discoveryStorage.folderDialogTarget == "webdav") "Choose WebDAV serve folder" else "Choose shared folder") },
            text = {
                Column(Modifier.heightIn(max = 420.dp)) {
                    Text(folder.absolutePath, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { folder.parentFile?.let { discoveryStorage.browserFolder = it } }) { Text("Up") }
                        TextButton(onClick = {
                            if (discoveryStorage.folderDialogTarget == "webdav") {
                                discoveryStorage.webdavFileRoot = folder
                                store.prefs.edit().putString("webdav_file_root", folder.absolutePath).apply()
                                ConfigBackupStore.saveSnapshot(context)
                                discoveryStorage.folderDialog = false
                                discoveryStorage.status = "WebDAV serve folder selected"
                            } else {
                                store.prefs.edit()
                                    .putString("file_root", folder.absolutePath)
                                    .putBoolean("all_files_mode", true)
                                    .apply()
                                ConfigBackupStore.saveSnapshot(context)
                                discoveryStorage.allFilesMode = true
                                discoveryStorage.shareUri = null
                                discoveryStorage.folderDialog = false
                                discoveryStorage.status = "Shared folder selected"
                            }
                        }) { Text("Select this folder") }
                    }
                    LazyColumn {
                        items(entries.size) { index ->
                            val entry = entries[index]
                            Text("📁  ${entry.name}", Modifier.fillMaxWidth().clickable { discoveryStorage.browserFolder = entry }.padding(vertical = 10.dp))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { discoveryStorage.folderDialog = false }) { Text("Done") } }
        )
    }

    if (transfer.pairingCode != null) {
        LobbyDialog(
            onDismissRequest = {
                if (!transfer.pairingSucceeded) transfer.pairingOperation?.cancel()
                transfer.pairingCode = null
                transfer.pairingSucceeded = false
            },
            title = { Text(if (transfer.pairingSucceeded) "Device paired ✓" else "Verify device pairing") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (transfer.pairingSucceeded) {
                        Text(
                            "${transfer.pairingDeviceName} is now paired and saved as a trusted device.",
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            transfer.pairingStatus,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp
                        )
                    } else {
                        Text("${transfer.pairingDeviceName} is requesting a trusted pairing.")
                        Text(
                            transfer.pairingCode!!,
                            color = MaterialTheme.colorScheme.primary,
                            fontSize = 32.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 5.sp
                        )
                        Text(
                            "The receiving device must show exactly the same six-digit code. Accept on that device only after comparing the codes.",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 12.sp
                        )
                        Text(transfer.pairingStatus, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    transfer.pairingCode = null
                    transfer.pairingSucceeded = false
                }) { Text(if (transfer.pairingSucceeded) "Done" else "Close") }
            },
            dismissButton = if (transfer.pairingSucceeded) null else ({
                TextButton(onClick = {
                    transfer.pairingOperation?.cancel()
                    transfer.pairingCode = null
                    transfer.pairingSucceeded = false
                    transfer.pairingStatus = "Pairing cancelled"
                }) { Text("Cancel pairing") }
            })
        )
    }

    transfer.selectedHistoryTransferId?.let { transferId ->
        val transferEntries = transfer.historyEntries.filter { it.id == transferId }
        if (transferEntries.isNotEmpty()) {
            ModalBottomSheet(
                onDismissRequest = { transfer.selectedHistoryTransferId = null },
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(
                    Modifier
                        .padding(start = 24.dp, end = 24.dp, bottom = 32.dp)
                        .heightIn(max = 460.dp)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("Transfer details", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "${transferEntries.first().sender} · ${formatFileSize(transferEntries.sumOf { it.size.coerceAtLeast(0L) })} · ${transferEntries.size} file(s)",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 12.sp
                    )
                    transferEntries.forEach { entry ->
                        BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainer, cornerRadius = 18.dp, border = null, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(entry.name, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                Text("${entry.status.uppercase()} · ${formatFileSize(entry.size)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (entry.status == "completed" && entry.uri.isNotBlank()) {
                                        OutlinedButton(
                                            onClick = { transfer.openHistoryEntry(entry, false) { discoveryStorage.status = it } },
                                            modifier = Modifier.weight(1f),
                                            shape = CircleShape
                                        ) { Text("Open") }
                                        OutlinedButton(
                                            onClick = { transfer.openHistoryEntry(entry, true) { discoveryStorage.status = it } },
                                            modifier = Modifier.weight(1f),
                                            shape = CircleShape
                                        ) { Text("Share") }
                                    }
                                    OutlinedButton(
                                        onClick = { transfer.deleteHistoryEntry(entry) },
                                        modifier = Modifier.weight(1f),
                                        shape = CircleShape,
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                    ) { Text("Delete") }
                                }
                            }
                        }
                    }
                    OutlinedButton(onClick = { transfer.selectedHistoryTransferId = null }, modifier = Modifier.fillMaxWidth(), shape = CircleShape) { Text("Close") }
                }
            }
        }
    }

    transfer.renamePeer?.let { peer ->
        LobbyDialog(
            onDismissRequest = { transfer.renamePeer = null },
            title = { Text("Rename trusted device") },
            text = {
                LobbyTextField(
                    value = transfer.renameDeviceName,
                    onValueChange = { transfer.renameDeviceName = it.take(48) },
                    singleLine = true,
                    label = { Text("Device name") }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    LobbyIdentity.renameTrustedPeer(context, peer.deviceId, transfer.renameDeviceName)
                    transfer.renamePeer = null
                    transfer.serverRevision++
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { transfer.renamePeer = null }) { Text("Cancel") } }
        )
    }

    if (webviewDialog) {
        val targetUrl = if (discoveryStorage.running) {
            "http://127.0.0.1:8765/"
        } else {
            "file:///android_asset/webdav/${discoveryStorage.selectedWebdavInterface}/index.html"
        }
        Dialog(
            onDismissRequest = onDismissWebviewDialog,
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                modifier = Modifier.fillMaxSize().padding(12.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("WebDAV UI · ${discoveryStorage.selectedWebdavInterface}", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                            Text(if (discoveryStorage.running) "Connected to local server" else "Offline asset preview", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = onDismissWebviewDialog) { Text("Close") }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                    AndroidView(
                        factory = { ctx ->
                            android.webkit.WebView(ctx).apply {
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.allowFileAccess = true
                                if (targetUrl.startsWith("file://")) {
                                    @Suppress("DEPRECATION")
                                    settings.allowFileAccessFromFileURLs = true
                                    @Suppress("DEPRECATION")
                                    settings.allowUniversalAccessFromFileURLs = true
                                }
                                webViewClient = android.webkit.WebViewClient()
                                loadUrl(targetUrl)
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }

    if (qrDialog && discoveryStorage.url != null) {
        val currentUrl = discoveryStorage.url!!
        val bitmap = remember(currentUrl) { AndroidPlatformHelpers.createQrBitmap(currentUrl) }
        ModalBottomSheet(
            onDismissRequest = onDismissQrDialog,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            Column(
                Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text("Browser connection QR", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                Surface(shape = RoundedCornerShape(22.dp), color = Color.White, tonalElevation = 2.dp) {
                    Image(bitmap.asImageBitmap(), contentDescription = "QR code for $currentUrl", modifier = Modifier.padding(14.dp).size(220.dp))
                }
                Text(currentUrl, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center, fontSize = 13.sp)
                Text(
                    "Connect the other device to the same Wi-Fi or manually created hotspot first. This QR opens the browser fallback, not a Wi-Fi join QR.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    fontSize = 12.sp
                )
                OutlinedButton(onClick = onDismissQrDialog, modifier = Modifier.fillMaxWidth(), shape = CircleShape) { Text("Close") }
            }
        }
    }

    val pendingIncoming = transfer.incomingTransfers.firstOrNull { it.status == "pending" && it.id !in transfer.dismissedIncomingIds }
    if (appActive && pendingIncoming != null) {
        IncomingSheet(
            request = IncomingTransferUi(
                id = pendingIncoming.id,
                senderName = pendingIncoming.senderName,
                files = pendingIncoming.files,
                totalBytes = pendingIncoming.totalBytes,
                receivedBytes = pendingIncoming.receivedBytes,
                speedBytesPerSecond = pendingIncoming.speedBytesPerSecond,
                etaSeconds = pendingIncoming.etaSeconds,
                status = pendingIncoming.status,
                fileReceivedBytes = pendingIncoming.fileReceivedBytes
            ),
            senderTrusted = false,
            onAccept = { discoveryStorage.status = transfer.decideTransfer(pendingIncoming.id, true) },
            onDecline = { discoveryStorage.status = transfer.decideTransfer(pendingIncoming.id, false) },
            onDismiss = { transfer.dismissedIncomingIds = transfer.dismissedIncomingIds + pendingIncoming.id }
        )
    }

    if (showExitConfirmDialog) {
        LobbyDialog(
            onDismissRequest = onDismissExitDialog,
            title = { Text("Exit LoBBY?") },
            text = {
                Text(
                    if (discoveryStorage.running) "LoBBY is currently active for receiving. Closing the app will exit the main window."
                    else "Are you sure you want to exit LoBBY?"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    onDismissExitDialog()
                    onConfirmExit()
                }) { Text("Exit") }
            },
            dismissButton = { TextButton(onClick = onDismissExitDialog) { Text("Stay") } }
        )
    }

    if (storagePermissionDialog) {
        val isApi30Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
        LobbyDialog(
            onDismissRequest = {
                store.prefs.edit().putBoolean("storage_onboarding_shown", true).apply()
                onDismissStorageDialog()
            },
            title = { Text(if (isApi30Plus) "Storage access needed" else "Choose shared folder") },
            text = {
                Text(
                    if (isApi30Plus) {
                        "Grant All Files Access so LoBBY can browse and save received files directly in your shared folder, or pick a folder with SAF."
                    } else {
                        "Choose a folder so LoBBY can save received files and share files over your local network."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    store.prefs.edit().putBoolean("storage_onboarding_shown", true).apply()
                    onDismissStorageDialog()
                    if (isApi30Plus) {
                        discoveryStorage.allFilesMode = true
                        store.prefs.edit().putBoolean("all_files_mode", true).apply()
                        AndroidPlatformHelpers.openAllFilesSettings(context, onLaunchSharedSafPicker)
                    } else {
                        onLaunchSharedSafPicker()
                    }
                }) {
                    Text(if (isApi30Plus) "Grant All Files Access" else "Choose folder")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    store.prefs.edit().putBoolean("storage_onboarding_shown", true).apply()
                    onDismissStorageDialog()
                    if (isApi30Plus) {
                        discoveryStorage.allFilesMode = false
                        store.prefs.edit().putBoolean("all_files_mode", false).apply()
                        onLaunchSharedSafPicker()
                    }
                }) {
                    Text(if (isApi30Plus) "Use SAF instead" else "Later")
                }
            }
        )
    }

    if (discoveryStorage.showFileSelectorSheet) {
        val currentLoc = discoveryStorage.selectorLocation
        val sheetHasAccess = when (currentLoc) {
            is BrowseLocation.LocalFile -> discoveryStorage.hasLocalBrowseAccess
            is BrowseLocation.SafTree -> true
        }
        val isSafLocation = currentLoc is BrowseLocation.SafTree
        val currentFolderEntry: SelectedSelectorEntry? = when (currentLoc) {
            is BrowseLocation.LocalFile -> {
                if (currentLoc.dir.absolutePath != currentLoc.root.absolutePath) {
                    SelectedSelectorEntry.Local(currentLoc.dir)
                } else null
            }
            is BrowseLocation.SafTree -> SelectedSelectorEntry.Saf(
                uri = currentLoc.currentDoc.uri,
                name = currentLoc.trail.lastOrNull()?.label ?: "SAF Folder",
                isFolder = true,
                mimeType = "inode/directory",
                sizeBytes = -1L,
                doc = currentLoc.currentDoc
            )
        }
        FileSelectorSheet(
            nodes = discoveryStorage.selectorListing.nodes,
            breadcrumbs = discoveryStorage.selectorListing.breadcrumbs,
            isSelected = { id -> id in discoveryStorage.selectorSelectedEntries },
            totalSelectedCount = discoveryStorage.selectorSelectedEntries.size,
            selectedCountProvider = { discoveryStorage.selectorSelectedEntries.size },
            loading = discoveryStorage.selectorLoading,
            confirming = discoveryStorage.selectorConfirming,
            hasStorageAccess = sheetHasAccess,
            viewStyle = discoveryStorage.selectorViewStyle,
            onSelectViewStyle = { style ->
                discoveryStorage.selectorViewStyle = style
                store.prefs.edit().putString("file_selector_view_style", style.name).apply()
            },
            sortBy = discoveryStorage.selectorSortBy,
            sortAscending = discoveryStorage.selectorSortAscending,
            onChangeSort = { newSort, asc ->
                discoveryStorage.selectorSortBy = newSort
                discoveryStorage.selectorSortAscending = asc
                store.prefs.edit()
                    .putString("file_selector_sort_by", newSort.name)
                    .putBoolean("file_selector_sort_asc", asc)
                    .apply()
            },
            scrollMemory = if (discoveryStorage.fileSelectorPersistenceEnabled) discoveryStorage.selectorScrollMemory else mutableMapOf(),
            bottomInsetDp = 24.dp,
            thumbnailLoader = { node ->
                withContext(Dispatchers.IO) { FileSelectorRepository.loadThumbnail(context, node) }
            },
            savedSafRoots = discoveryStorage.savedSafRoots.map { FileSelectorBreadcrumb(it.uri.toString(), it.label) },
            activeSafRootId = (currentLoc as? BrowseLocation.SafTree)?.rootUri?.toString(),
            onOpenSafRoot = { discoveryStorage.openSafRootCrumb(it) },
            showAllFilesChip = isSafLocation,
            canSelectCurrentFolder = currentFolderEntry != null,
            isCurrentFolderSelected = currentFolderEntry != null && currentFolderEntry.id in discoveryStorage.selectorSelectedEntries,
            onResetToAllFiles = { discoveryStorage.selectorLocation = FileSelectorRepository.defaultLocalLocation() },
            onSelectCurrentFolder = {
                val entry = currentFolderEntry ?: return@FileSelectorSheet
                if (entry.id in discoveryStorage.selectorSelectedEntries) {
                    discoveryStorage.selectorSelectedEntries.remove(entry.id)
                } else {
                    discoveryStorage.selectorSelectedEntries[entry.id] = entry
                }
            },
            onNavigateBreadcrumb = { crumb ->
                FileSelectorRepository.openBreadcrumb(discoveryStorage.selectorLocation, crumb.id)?.let {
                    discoveryStorage.selectorLocation = it
                }
            },
            onNavigateUp = {
                FileSelectorRepository.navigateUp(discoveryStorage.selectorLocation)?.let {
                    discoveryStorage.selectorLocation = it
                }
            },
            onOpenFolder = { folderNode ->
                val entry = discoveryStorage.selectorListing.entriesById[folderNode.id] ?: return@FileSelectorSheet
                FileSelectorRepository.openChildFolder(discoveryStorage.selectorLocation, entry)?.let {
                    discoveryStorage.selectorLocation = it
                }
            },
            onToggleSelect = { discoveryStorage.toggleSelectorEntry(it) },
            onSelectAllVisible = { discoveryStorage.selectAllVisible(it) },
            onInvertVisibleSelection = { discoveryStorage.invertVisibleSelection(it) },
            onSelectMatchingVisible = { discoveryStorage.selectMatchingVisible(it) },
            onClearAll = { discoveryStorage.selectorSelectedEntries.clear() },
            onAddFolder = onLaunchSendFolderPicker,
            onOpenSystemPicker = onLaunchSendFilePicker,
            onRequestStorageAccess = { AndroidPlatformHelpers.openAllFilesSettings(context, onLaunchSendFolderPicker) },
            onConfirmSelection = {
                selectorScope.launch {
                    val resolved = discoveryStorage.confirmSelectorEntries() ?: return@launch
                    transfer.selectedFiles = (transfer.selectedFiles + resolved).distinctBy { it.uri.toString() }
                    transfer.transferStatus = "${transfer.selectedFiles.size} file(s) ready"
                }
            },
            onDismissRequest = {
                if (!discoveryStorage.selectorConfirming) discoveryStorage.showFileSelectorSheet = false
            }
        )
    }

    if (discoveryStorage.showQueuedFilesSheet && transfer.selectedFiles.isNotEmpty()) {
        QueuedFilesPreviewSheet(
            selectedFiles = transfer.selectedFiles.map { QueuedSendFileUi(it.name, it.size, it.mimeType, it.uri.toString()) },
            totalBytes = transfer.selectedFiles.sumOf { it.size.coerceAtLeast(0L) },
            sending = transfer.sending,
            onRemoveFile = { index ->
                transfer.selectedFiles = transfer.selectedFiles.filterIndexed { i, _ -> i != index }
                if (transfer.selectedFiles.isEmpty()) discoveryStorage.showQueuedFilesSheet = false
            },
            onClearFiles = {
                transfer.selectedFiles = emptyList()
                discoveryStorage.showQueuedFilesSheet = false
            },
            onDismissRequest = { discoveryStorage.showQueuedFilesSheet = false }
        )
    }

    if (showFirstLaunchGuide) {
        val storageGrantedNow = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            discoveryStorage.allFilesGranted
        } else {
            discoveryStorage.shareUri != null
        }
        val guidePermissions = buildList {
            add(
                GuidePermissionItem(
                    id = "storage",
                    title = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "All Files & Folder Access" else "Shared Folder Access",
                    description = "Browse device folders directly in the file picker and save received files.",
                    granted = storageGrantedNow,
                    icon = PhosphorIcons.Bold.FolderOpen,
                    accent = MaterialTheme.colorScheme.primary,
                    onRequest = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            discoveryStorage.allFilesMode = true
                            store.prefs.edit().putBoolean("all_files_mode", true).apply()
                            AndroidPlatformHelpers.openAllFilesSettings(context, onLaunchSharedSafPicker)
                        } else {
                            onLaunchSharedSafPicker()
                        }
                    }
                )
            )
            if (Build.VERSION.SDK_INT >= 33) {
                add(
                    GuidePermissionItem(
                        id = "notifications",
                        title = "Transfer Notifications",
                        description = "Show live upload/download progress and incoming transfer requests.",
                        granted = notificationsGranted,
                        icon = PhosphorIcons.Bold.Broadcast,
                        accent = MaterialTheme.colorScheme.secondary,
                        onRequest = onRequestNotificationPermission
                    )
                )
            }
            add(
                GuidePermissionItem(
                    id = "wifi",
                    title = "Nearby Wi-Fi Discovery",
                    description = "Find nearby LoBBY devices over LAN and 5 GHz Wi-Fi Direct.",
                    granted = nearbyWifiGranted,
                    icon = PhosphorIcons.Bold.WifiHigh,
                    accent = MaterialTheme.colorScheme.tertiary,
                    onRequest = onRequestWifiPermission
                )
            )
        }
        FirstLaunchGuideOverlay(
            permissions = guidePermissions,
            onFinish = {
                store.prefs.edit()
                    .putBoolean("first_launch_guide_done", true)
                    .putBoolean("storage_onboarding_shown", true)
                    .apply()
                onFinishFirstLaunchGuide()
            }
        )
    }

    LobbySplashOverlay(
        visible = showSplashOverlay,
        config = appearance.brandConfig,
        playTrigger = splashPlayTrigger,
        onFinished = onFinishSplash,
        customLogoBitmap = appearance.customLogoBitmap
    )
}

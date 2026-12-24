package app.localbridge

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.localbridge.p2p.AndroidRemoteP2pHomeController
import app.localbridge.shared.DiscoveryTransportMode
import app.localbridge.shared.ExpressiveNavBar
import app.localbridge.shared.LobbyExpressiveTheme
import app.localbridge.shared.components.LocalFluidSheetBackSetter
import app.localbridge.shared.nav.LobbyRoute
import app.localbridge.shared.nav.rememberLobbyNavigator
import app.localbridge.shared.screens.ShareModeChooserSheet
import app.localbridge.shared.screens.WhatsNewCatalog
import app.localbridge.shared.screens.WhatsNewFeature
import app.localbridge.shared.screens.shareSheetDestination
import app.localbridge.shared.send.DropletLayer
import app.localbridge.shared.updater.AndroidUpdaterRuntime
import app.localbridge.shared.updater.AppUpdaterHost
import app.localbridge.shared.updater.rememberAppUpdaterController
import app.localbridge.state.DiscoveryAndStorageController
import app.localbridge.state.LobbyAppearanceController
import app.localbridge.state.TransferSessionController
import app.localbridge.ui.MainOverlays
import app.localbridge.ui.MainScreenRoutes
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class SharedItem(
    val uri: Uri,
    val name: String,
    val mimeType: String,
    val size: Long
)

class MainActivity : ComponentActivity() {
    private val server: LocalBridgeServer? get() = LobbyServerService.activeServer
    private lateinit var discovery: LobbyDiscovery
    private var incomingShareHandler: ((Intent) -> Unit)? = null
    private var shareChooserHandled = false

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AndroidUpdaterRuntime.initialize(applicationContext)
        shareChooserHandled = savedInstanceState?.getBoolean("share_chooser_handled", false) ?: false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashScreenView ->
                splashScreenView.remove()
            }
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ConfigBackupStore.restoreIfNeeded(this)

        val store = LobbyPreferencesStore(this)
        discovery = LobbyDiscovery(this)
        LobbyNotifications.createChannel(this)

        setContent {
            val feedbackManager = remember { AndroidFeedbackManager(applicationContext) }
            val appearance = remember { LobbyAppearanceController(this@MainActivity, store) }
            val wifiDirect = remember { WifiDirectManager(applicationContext) }
            val discoveryStorage = remember {
                DiscoveryAndStorageController(this@MainActivity, store, discovery, wifiDirect)
            }
            val updaterController = rememberAppUpdaterController { message ->
                discoveryStorage.status = message
            }
            val initialShared = remember { AndroidPlatformHelpers.readSharedItems(this@MainActivity, intent) }
            val transfer = remember {
                TransferSessionController(
                    context = this@MainActivity,
                    store = store,
                    initialSelectedFiles = initialShared,
                    initialTransferId = intent.getStringExtra("lobby_transfer_id")
                )
            }

            LaunchedEffect(appearance.feedbackSettings) {
                feedbackManager.updateSettings(appearance.feedbackSettings)
            }

            var showSplashOverlay by remember {
                mutableStateOf(appearance.brandConfig.showSplashOnLaunch && initialShared.isEmpty())
            }
            var splashPlayTrigger by remember { mutableIntStateOf(0) }
            var appActive by remember { mutableStateOf(true) }
            var showFirstLaunchGuide by remember { mutableStateOf(false) }
            var firstLaunchGuideFromFreshInstall by remember { mutableStateOf(false) }
            var showWhatsNew by remember { mutableStateOf(false) }
            var storagePermissionDialog by remember { mutableStateOf(false) }
            var showExitConfirmDialog by remember { mutableStateOf(false) }
            var qrDialog by remember { mutableStateOf(false) }
            var webviewDialog by remember { mutableStateOf(false) }
            var pendingP2pLink by remember { mutableStateOf<String?>(extractSupportedP2pUri(intent)) }
            var activeSheetBackHandler by remember { mutableStateOf<(() -> Unit)?>(null) }

            val wifiDiscoveryPermission = if (Build.VERSION.SDK_INT >= 33) {
                Manifest.permission.NEARBY_WIFI_DEVICES
            } else {
                Manifest.permission.ACCESS_FINE_LOCATION
            }
            var notificationsGranted by remember {
                mutableStateOf(
                    Build.VERSION.SDK_INT < 33 ||
                        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                )
            }
            var nearbyWifiGranted by remember {
                mutableStateOf(checkSelfPermission(wifiDiscoveryPermission) == PackageManager.PERMISSION_GRANTED)
            }

            val notificationPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                notificationsGranted = it
            }
            val wifiPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
                nearbyWifiGranted = it
            }
            val sharedPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                if (uri != null) discoveryStorage.updateSharedSafUri(uri)
            }
            val webdavFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                if (uri != null) discoveryStorage.updateWebdavSafUri(uri)
            }
            val webdavCertPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) discoveryStorage.updateWebdavCertificate(uri)
            }
            val sendFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                if (uris.isNotEmpty()) {
                    transfer.addPickedFiles(uris)
                    discoveryStorage.showFileSelectorSheet = false
                }
            }
            val selectorScope = rememberCoroutineScope()
            val sendFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                if (uri != null) {
                    selectorScope.launch { discoveryStorage.addPersistedSafRoot(uri) }
                }
            }
            val websitePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                if (uri != null) {
                    try {
                        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } catch (_: Exception) {
                    }
                    discoveryStorage.siteUri = uri
                    store.prefs.edit().putString("website_uri", uri.toString()).apply()
                    discoveryStorage.status = "Website folder updated"
                }
            }
            val benchmarkFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    try {
                        contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    } catch (_: Exception) {
                    }
                    transfer.benchmarkFile = AndroidPlatformHelpers.describeSharedItem(this@MainActivity, uri)
                }
            }
            val customLogoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    discoveryStorage.status = if (appearance.applyCustomLogoFromUri(uri)) {
                        "Custom logo applied"
                    } else {
                        "Could not load selected image"
                    }
                }
            }
            val themeFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                if (uri != null) {
                    val raw = runCatching {
                        contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                    }.getOrNull()
                    if (!raw.isNullOrBlank()) {
                        appearance.pendingThemeImportText = raw
                    } else {
                        discoveryStorage.status = "Could not read theme file"
                    }
                }
            }

            LobbyExpressiveTheme(
                themeMode = appearance.themeMode,
                themePack = appearance.themePack,
                themeDefinition = appearance.activeTheme,
                paletteId = appearance.activePaletteId,
                dynamicColor = appearance.dynamicColor,
                animationMode = appearance.animationMode,
                motionOptions = appearance.motionOptions,
                appActive = appActive,
                feedbackPort = feedbackManager,
                radarStyle = appearance.radarStyle,
                circuitFlashSettings = appearance.circuitFlashSettings,
                matchRadarAccent = appearance.matchRadarAccent
            ) {
                val navigator = rememberLobbyNavigator(
                    when {
                        transfer.selectedFiles.isNotEmpty() -> LobbyRoute.Send
                        intent.getBooleanExtra("lobby_open_inbox", false) -> LobbyRoute.History
                        else -> LobbyRoute.Home
                    }
                )
                val page = navigator.currentRoute.toLegacyPageId()
                val remoteP2pHomeController = remember {
                    AndroidRemoteP2pHomeController(
                        context = applicationContext,
                        onHistoryUpdated = {
                            runOnUiThread { transfer.refreshHistory(navigator.currentRoute.toLegacyPageId()) }
                        }
                    )
                }
                DisposableEffect(remoteP2pHomeController) {
                    onDispose { remoteP2pHomeController.release() }
                }
                var pendingShare by remember {
                    mutableStateOf(
                        if (shareChooserHandled) null else initialShared.takeIf { it.isNotEmpty() }
                    )
                }
                var pendingWifiDirectShare by remember { mutableStateOf<List<SharedItem>?>(null) }
                fun applyShareFiles(files: List<SharedItem>, mode: DiscoveryTransportMode) {
                    transfer.selectedFiles = files
                    transfer.selectedDevice = null
                    transfer.transferStatus = "Files ready to send"
                    val hasPairedDirectP2p = remoteP2pHomeController.available &&
                        remoteP2pHomeController.state.trustedPeers.isNotEmpty()
                    navigator.switchTab(shareSheetDestination(mode, hasPairedDirectP2p))
                }
                val wifiDirectPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                    if (granted) {
                        discoveryStorage.transportMode = DiscoveryTransportMode.WIFI_DIRECT
                        store.saveTransportMode(DiscoveryTransportMode.WIFI_DIRECT)
                        pendingWifiDirectShare?.let { files ->
                            pendingWifiDirectShare = null
                            applyShareFiles(files, DiscoveryTransportMode.WIFI_DIRECT)
                        }
                    } else {
                        discoveryStorage.status = "Wi-Fi Direct permission denied"
                        pendingWifiDirectShare?.let { files ->
                            shareChooserHandled = false
                            pendingShare = files
                        }
                        pendingWifiDirectShare = null
                    }
                }
                fun selectShareMode(mode: DiscoveryTransportMode) {
                    val files = pendingShare ?: return
                    pendingShare = null
                    shareChooserHandled = true
                    if (mode == DiscoveryTransportMode.WIFI_DIRECT &&
                        !WifiDirectManager.hasRequiredPermissions(this@MainActivity)
                    ) {
                        pendingWifiDirectShare = files
                        discoveryStorage.selectTransportMode(mode) { permission ->
                            wifiDirectPermissionLauncher.launch(permission)
                        }
                        return
                    }
                    discoveryStorage.selectTransportMode(mode) { permission ->
                        pendingWifiDirectShare = files
                        wifiDirectPermissionLauncher.launch(permission)
                    }
                    applyShareFiles(files, mode)
                }
                val whatsNewRelease = remember(remoteP2pHomeController.available) {
                    WhatsNewCatalog.latestRelease(
                        availableFeatures = if (remoteP2pHomeController.available) {
                            setOf(WhatsNewFeature.DIRECT_P2P)
                        } else {
                            emptySet()
                        }
                    )
                }
                LaunchedEffect(showSplashOverlay, whatsNewRelease?.id) {
                    if (!showSplashOverlay) {
                        if (!store.prefs.getBoolean("first_launch_guide_done", false)) {
                            firstLaunchGuideFromFreshInstall = true
                            showFirstLaunchGuide = true
                        } else if (
                            whatsNewRelease != null &&
                            store.seenWhatsNewReleaseId() != whatsNewRelease.id
                        ) {
                            showWhatsNew = true
                        } else if (discoveryStorage.evaluateStoragePrompt()) {
                            storagePermissionDialog = true
                        }
                    }
                }
                LaunchedEffect(page) { LobbyServerService.noteActivity() }
                val historyListState = rememberLazyListState()

                BackHandler(enabled = true) {
                    val sheetBack = activeSheetBackHandler
                    if (sheetBack != null) {
                        sheetBack()
                    } else if (!navigator.pop()) {
                        showExitConfirmDialog = true
                    }
                }

                DisposableEffect(this@MainActivity) {
                    LobbyServerService.uiListener = {
                        runOnUiThread {
                            transfer.serverRevision++
                            discoveryStorage.refreshServerUrl()
                        }
                    }
                    val observer = LifecycleEventObserver { _, event ->
                        when (event) {
                            Lifecycle.Event.ON_START -> appActive = true
                            Lifecycle.Event.ON_STOP -> {
                                appActive = false
                                ConfigBackupStore.saveSnapshot(this@MainActivity)
                            }
                            Lifecycle.Event.ON_RESUME -> {
                                LobbyServerService.noteActivity()
                                discoveryStorage.refreshOnResume()
                                notificationsGranted = Build.VERSION.SDK_INT < 33 ||
                                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                                nearbyWifiGranted = checkSelfPermission(wifiDiscoveryPermission) == PackageManager.PERMISSION_GRANTED
                                if (!showSplashOverlay && !showFirstLaunchGuide &&
                                    store.prefs.getBoolean("first_launch_guide_done", false) &&
                                    discoveryStorage.evaluateStoragePrompt()
                                ) {
                                    storagePermissionDialog = true
                                }
                                transfer.refreshHistory(page)
                            }
                            else -> Unit
                        }
                    }
                    lifecycle.addObserver(observer)
                    onDispose {
                        lifecycle.removeObserver(observer)
                        LobbyServerService.uiListener = null
                        feedbackManager.release()
                    }
                }

                DisposableEffect(Unit) {
                    incomingShareHandler = { incomingIntent ->
                        val lobbyUri = extractSupportedP2pUri(incomingIntent)
                        if (lobbyUri != null) {
                            pendingP2pLink = lobbyUri
                            discoveryStorage.transportMode = DiscoveryTransportMode.REMOTE_P2P
                            navigator.switchTab(LobbyRoute.Home)
                        }
                        val incoming = AndroidPlatformHelpers.readSharedItems(this@MainActivity, incomingIntent)
                        if (incoming.isNotEmpty()) {
                            shareChooserHandled = false
                            pendingWifiDirectShare = null
                            pendingShare = incoming
                        }
                        incomingIntent.getStringExtra("lobby_transfer_id")?.let { transfer.selectedHistoryTransferId = it }
                        if (incomingIntent.hasExtra("lobby_open_inbox")) {
                            if (incomingIntent.getBooleanExtra("lobby_open_inbox", false)) {
                                transfer.refreshHistory(page)
                                navigator.switchTab(LobbyRoute.History)
                            } else if (incoming.isEmpty()) {
                                navigator.switchTab(LobbyRoute.Home)
                            }
                        }
                    }
                    onDispose { incomingShareHandler = null }
                }

                LaunchedEffect(discoveryStorage.running, page, transfer.serverRevision) {
                    transfer.refreshServerSnapshot(page)
                    while (discoveryStorage.running && transfer.incomingTransfers.any { it.status == "accepted" }) {
                        delay(250)
                        transfer.incomingTransfers = server?.pendingTransfers().orEmpty()
                    }
                }

                LaunchedEffect(transfer.selectedHistoryTransferId, transfer.historyEntries) {
                    val targetId = transfer.selectedHistoryTransferId
                    if (targetId != null && transfer.historyEntries.any { it.id == targetId }) {
                        transfer.markHistorySeen()
                    }
                }

                DisposableEffect(page, discoveryStorage.transportMode, discoveryStorage.running) {
                    if (page == "home" || page == "send" || page == "settings") {
                        discoveryStorage.startDiscovery(
                            runOnUi = { block -> runOnUiThread(block) },
                            onWifiDirectConnected = { peer ->
                                transfer.selectedDevice = peer
                                transfer.transferStatus = "Wi-Fi Direct 5 GHz connected (${peer.host})"
                                navigator.switchTab(LobbyRoute.Send)
                            }
                        )
                    }
                    onDispose { discoveryStorage.stopDiscovery() }
                }

                LaunchedEffect(discoveryStorage.fileSelectorPersistenceEnabled) {
                    discoveryStorage.syncSelectorPersistenceCache()
                }

                LaunchedEffect(
                    discoveryStorage.showFileSelectorSheet,
                    discoveryStorage.selectorLocation,
                    discoveryStorage.hasLocalBrowseAccess
                ) {
                    discoveryStorage.loadSelectorDirectoryIfOpen()
                }

                CompositionLocalProvider(LocalFluidSheetBackSetter provides { handler -> activeSheetBackHandler = handler }) {
                    DropletLayer {
                        AppUpdaterHost(
                            controller = updaterController,
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                        ) {
                            Box(Modifier.fillMaxSize()) {
                            MainScreenRoutes(
                                context = this@MainActivity,
                                store = store,
                                navigator = navigator,
                                appearance = appearance,
                                discoveryStorage = discoveryStorage,
                                transfer = transfer,
                                historyListState = historyListState,
                                runOnUi = { block -> runOnUiThread(block) },
                                onRequestWifiDirectPermission = { perm -> wifiDirectPermissionLauncher.launch(perm) },
                                onLaunchSharedSafPicker = { sharedPicker.launch(discoveryStorage.shareUri) },
                                onLaunchWebdavSafPicker = { webdavFolderPicker.launch(discoveryStorage.webdavUri ?: discoveryStorage.shareUri) },
                                onLaunchWebdavCertPicker = { webdavCertPicker.launch(arrayOf("*/*")) },
                                onLaunchWebsitePicker = { websitePicker.launch(discoveryStorage.siteUri) },
                                onLaunchBenchmarkFilePicker = { benchmarkFilePicker.launch(arrayOf("*/*")) },
                                onLaunchCustomLogoPicker = { customLogoPicker.launch(arrayOf("image/*")) },
                                onLaunchThemeFilePicker = { themeFilePicker.launch(arrayOf("application/json", "text/*", "*/*")) },
                                onShowQrDialog = { qrDialog = true },
                                onShowWebviewDialog = { webviewDialog = true },
                                onLaunchSplashPreview = {
                                    splashPlayTrigger++
                                    showSplashOverlay = true
                                },
                                onLaunchOnboarding = {
                                    firstLaunchGuideFromFreshInstall = false
                                    showFirstLaunchGuide = true
                                },
                                remoteP2pHomeController = remoteP2pHomeController,
                                pendingP2pLink = pendingP2pLink,
                                onConsumePendingP2pLink = { pendingP2pLink = null },
                                updaterController = updaterController
                            )

                            ExpressiveNavBar(
                                currentPage = page,
                                inboxBadgeCount = transfer.historyEntries.count { it.status == "completed" },
                                onSelect = { selected ->
                                    if (selected == "inbox") transfer.historyEntries = TransferHistoryStore.load(this@MainActivity)
                                    navigator.navigateLegacy(selected)
                                },
                                modifier = Modifier.align(Alignment.BottomCenter)
                            )

                            MainOverlays(
                                context = this@MainActivity,
                                store = store,
                                appearance = appearance,
                                discoveryStorage = discoveryStorage,
                                transfer = transfer,
                                selectorScope = selectorScope,
                                appActive = appActive,
                                showSplashOverlay = showSplashOverlay,
                                splashPlayTrigger = splashPlayTrigger,
                                onFinishSplash = { showSplashOverlay = false },
                                showFirstLaunchGuide = showFirstLaunchGuide,
                                onFinishFirstLaunchGuide = {
                                    showFirstLaunchGuide = false
                                    if (firstLaunchGuideFromFreshInstall) {
                                        firstLaunchGuideFromFreshInstall = false
                                        whatsNewRelease?.let { store.markWhatsNewSeen(it.id) }
                                    }
                                },
                                whatsNewRelease = whatsNewRelease,
                                showWhatsNew = showWhatsNew,
                                onFinishWhatsNew = {
                                    showWhatsNew = false
                                    if (discoveryStorage.evaluateStoragePrompt()) {
                                        storagePermissionDialog = true
                                    }
                                },
                                storagePermissionDialog = storagePermissionDialog,
                                onDismissStorageDialog = { storagePermissionDialog = false },
                                showExitConfirmDialog = showExitConfirmDialog,
                                onDismissExitDialog = { showExitConfirmDialog = false },
                                onConfirmExit = { finish() },
                                qrDialog = qrDialog,
                                onDismissQrDialog = { qrDialog = false },
                                webviewDialog = webviewDialog,
                                onDismissWebviewDialog = { webviewDialog = false },
                                notificationsGranted = notificationsGranted,
                                nearbyWifiGranted = nearbyWifiGranted,
                                onRequestNotificationPermission = {
                                    notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                },
                                onRequestWifiPermission = {
                                    wifiPermLauncher.launch(wifiDiscoveryPermission)
                                },
                                onLaunchSharedSafPicker = { sharedPicker.launch(discoveryStorage.shareUri) },
                                onLaunchSendFolderPicker = { sendFolderPicker.launch(null) },
                                onLaunchSendFilePicker = { sendFilePicker.launch(arrayOf("*/*")) }
                            )

                            pendingShare?.let { files ->
                                if (!showSplashOverlay && !showFirstLaunchGuide && !showWhatsNew) {
                                    ShareModeChooserSheet(
                                        fileCount = files.size,
                                        firstFileName = files.firstOrNull()?.name,
                                        currentMode = discoveryStorage.transportMode,
                                        directP2pAvailable = remoteP2pHomeController.available,
                                        hasPairedDirectP2pPeers = remoteP2pHomeController.state.trustedPeers.isNotEmpty(),
                                        onSelectMode = { mode -> selectShareMode(mode) },
                                        onDismiss = {
                                            pendingShare = null
                                            shareChooserHandled = true
                                        }
                                    )
                                }
                            }
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incomingShareHandler?.invoke(intent)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("share_chooser_handled", shareChooserHandled)
    }

    private fun extractSupportedP2pUri(source: Intent?): String? {
        val data = source?.data ?: return null
        if (data.scheme == "lobby") return data.toString()
        if (data.scheme == "https" && data.host == "code-xed.github.io") {
            val path = data.path.orEmpty()
            if (path.startsWith("/LoBBY/pair") || path.startsWith("/LoBBY/file")) {
                return data.toString()
            }
        }
        return null
    }
}

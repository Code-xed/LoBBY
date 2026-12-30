package app.localbridge.state

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.documentfile.provider.DocumentFile
import app.localbridge.AndroidPlatformHelpers
import app.localbridge.BrowseLocation
import app.localbridge.ConfigBackupStore
import app.localbridge.DirectoryListing
import app.localbridge.FileSelectorRepository
import app.localbridge.LobbyDiscovery
import app.localbridge.LobbyIdentity
import app.localbridge.LobbyPreferencesStore
import app.localbridge.LobbyServerService
import app.localbridge.LocalBridgeServer
import app.localbridge.SafRootShortcut
import app.localbridge.SelectedSelectorEntry
import app.localbridge.SharedItem
import app.localbridge.WebdavInterfaces
import app.localbridge.WifiCapabilityProbe
import app.localbridge.WifiDirectManager
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.DiscoveryTransportMode
import app.localbridge.shared.home.WebdavSecuritySettings
import app.localbridge.shared.core.LobbyPorts
import app.localbridge.shared.screens.FileSelectorBreadcrumb
import app.localbridge.shared.screens.FileSelectorNode
import app.localbridge.shared.screens.FileSortBy
import app.localbridge.shared.screens.FileViewStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Owns server lifecycle, LAN/Wi-Fi Direct discovery, WebDAV configuration,
 * storage permissions/paths, and unified FileSelectorSheet state.
 */
@Stable
internal class DiscoveryAndStorageController(
    private val context: Context,
    private val store: LobbyPreferencesStore,
    private val discovery: LobbyDiscovery,
    val wifiDirect: WifiDirectManager
) {
    private val server: LocalBridgeServer? get() = LobbyServerService.activeServer

    var running by mutableStateOf(server != null)
    var url by mutableStateOf<String?>(null)
    var status by mutableStateOf("Ready when you are")
    var nearbyDevices by mutableStateOf<List<DiscoveredDevice>>(emptyList())
    private var urlHost: String? = null

    var shareUri by mutableStateOf(store.savedUri("shared_uri"))
    var siteUri by mutableStateOf(store.savedUri("website_uri"))
    var sharePath by mutableStateOf(store.prefs.getString("share_path", "/files") ?: "/files")

    var autoAdaptWifiLink by mutableStateOf(store.prefs.getBoolean("auto_adapt_wifi_link", true))
    var autoStopMinutes by mutableStateOf(LobbyServerService.autoStopMinutes(context))
        private set
    var localWifiCapability by mutableStateOf(WifiCapabilityProbe.probeLocal(context))
    var transportMode by mutableStateOf(store.loadTransportMode())
    var webdavEnabled by mutableStateOf(
        store.prefs.getBoolean("webdav_enabled", false).also { LobbyServerService.webdavEnabled = it }
    )
        private set

    var allFilesGranted by mutableStateOf(AndroidPlatformHelpers.hasAllFilesAccess())
    var allFilesMode by mutableStateOf(store.loadInitialAllFilesMode(allFilesGranted))
    var folderDialog by mutableStateOf(false)
    var folderDialogTarget by mutableStateOf("receiving")
    var webdavUri by mutableStateOf(store.savedUri("webdav_uri"))
    var webdavFileRoot by mutableStateOf(store.savedFile("webdav_file_root"))
    var webdavSecurity by mutableStateOf(loadWebdavSecurity())
    var webdavTlsActive by mutableStateOf(LobbyServerService.webdavTlsActive)
        private set
    var webdavPort by mutableStateOf<Int?>(LobbyServerService.activeWebdavPort)
        private set
    var browserFolder by mutableStateOf(store.loadBrowserFolder())

    val webdavInterfaces = WebdavInterfaces.loadInterfaces(context)
    var selectedWebdavInterface by mutableStateOf(WebdavInterfaces.selectedInterfaceId(context))

    // File selector sheet state
    var showFileSelectorSheet by mutableStateOf(false)
    var showQueuedFilesSheet by mutableStateOf(false)
    var selectorLocation by mutableStateOf<BrowseLocation>(FileSelectorRepository.defaultLocalLocation())
    var selectorListing by mutableStateOf(DirectoryListing(emptyList(), emptyMap(), emptyList()))
    val selectorSelectedEntries = mutableStateMapOf<String, SelectedSelectorEntry>()
    var savedSafRoots by mutableStateOf<List<SafRootShortcut>>(emptyList())
    var fileSelectorPersistenceEnabled by mutableStateOf(store.prefs.getBoolean("file_selector_persistence", true))
    val selectorScrollMemory = mutableMapOf<String, Pair<Int, Int>>()
    var selectorViewStyle by mutableStateOf(store.loadFileViewStyle())
    var selectorSortBy by mutableStateOf(store.loadFileSortBy())
    var selectorSortAscending by mutableStateOf(store.prefs.getBoolean("file_selector_sort_asc", true))
    var selectorLoading by mutableStateOf(false)
    var selectorConfirming by mutableStateOf(false)

    val hasLocalBrowseAccess: Boolean
        get() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            allFilesGranted
        } else {
            context.checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED ||
                Environment.getExternalStorageDirectory().canRead()
        }

    fun evaluateStoragePrompt(forceOnReset: Boolean = true): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val granted = AndroidPlatformHelpers.hasAllFilesAccess()
            if (granted) {
                store.prefs.edit().putBoolean("was_all_files_granted", true).apply()
                false
            } else {
                val firstBoot = !store.prefs.getBoolean("storage_onboarding_shown", false)
                val wasGranted = store.prefs.getBoolean("was_all_files_granted", false)
                if (wasGranted && forceOnReset) {
                    store.prefs.edit().putBoolean("was_all_files_granted", false).apply()
                }
                firstBoot || wasGranted
            }
        } else {
            val savedUri = store.savedUri("shared_uri")
            val hasSaf = savedUri != null && context.contentResolver.persistedUriPermissions.any {
                it.uri == savedUri && it.isWritePermission
            }
            if (hasSaf) false else !store.prefs.getBoolean("storage_onboarding_shown", false) || savedUri != null
        }
    }

    fun toggleWebdavEnabled(enabled: Boolean) {
        webdavEnabled = enabled
        LobbyServerService.webdavEnabled = enabled
        store.prefs.edit().putBoolean("webdav_enabled", enabled).apply()
        LobbyServerService.noteActivity()
        ConfigBackupStore.saveSnapshot(context)
    }

    fun updateAutoStopMinutes(minutes: Int) {
        autoStopMinutes = minutes.coerceIn(0, 24 * 60)
        LobbyServerService.setAutoStopMinutes(context, autoStopMinutes)
        LobbyServerService.noteActivity()
        ConfigBackupStore.saveSnapshot(context)
        status = if (autoStopMinutes == 0) {
            "Auto-off disabled"
        } else {
            "Auto-off after $autoStopMinutes min without activity"
        }
    }

    private fun loadWebdavSecurity(): WebdavSecuritySettings {
        val prefs = store.securityPrefs
        val certificateLabel = prefs.getString("webdav_tls_label", null)
        return WebdavSecuritySettings(
            requireAuth = prefs.getBoolean("webdav_auth_enabled", false),
            username = prefs.getString("webdav_auth_user", "").orEmpty(),
            password = prefs.getString("webdav_auth_password", "").orEmpty(),
            httpsEnabled = prefs.getBoolean("webdav_https_enabled", false) && certificateLabel != null,
            certificateLabel = certificateLabel,
            certificatePassword = prefs.getString("webdav_tls_password", "").orEmpty()
        )
    }

    fun updateWebdavSecurity(settings: WebdavSecuritySettings) {
        val normalized = settings.copy(
            username = settings.username.trim(),
            httpsEnabled = settings.httpsEnabled && settings.certificateLabel != null
        )
        webdavSecurity = normalized
        store.securityPrefs.edit()
            .putBoolean("webdav_auth_enabled", normalized.requireAuth)
            .putString("webdav_auth_user", normalized.username)
            .putString("webdav_auth_password", normalized.password)
            .putBoolean("webdav_https_enabled", normalized.httpsEnabled && normalized.certificateLabel != null)
            .putString("webdav_tls_password", normalized.certificatePassword)
            .apply()
        if (normalized.requireAuth && !normalized.authConfigured) {
            status = "WebDAV sign-in needs both a username and a password"
        }
    }

    fun updateWebdavCertificate(uri: Uri) {
        runCatching {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val label = DocumentFile.fromSingleUri(context, uri)?.name
            ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: "certificate.p12"
        store.securityPrefs.edit()
            .putString("webdav_tls_uri", uri.toString())
            .putString("webdav_tls_label", label)
            .apply()
        webdavSecurity = webdavSecurity.copy(certificateLabel = label)
        status = "WebDAV certificate saved: $label"
    }

    fun clearWebdavCertificate() {
        store.securityPrefs.edit()
            .remove("webdav_tls_uri")
            .remove("webdav_tls_label")
            .apply()
        webdavSecurity = webdavSecurity.copy(httpsEnabled = false, certificateLabel = null)
        store.securityPrefs.edit().putBoolean("webdav_https_enabled", false).apply()
        status = "WebDAV certificate removed"
    }

    /**
     * Recomputes the browser/WebDAV link from the receiver's real bound port.
     * Called whenever the service reports a state change and when the activity resumes.
     */
    fun refreshServerUrl() {
        running = server != null
        webdavTlsActive = LobbyServerService.webdavTlsActive
        webdavPort = LobbyServerService.activeWebdavPort ?: LobbyServerService.activePort
        if (!running) {
            url = null
            urlHost = null
            LobbyServerService.lastStopReason?.let { status = it }
            return
        }
        val host = urlHost ?: AndroidPlatformHelpers.lanIp()
        val port = LobbyServerService.activeWebdavPort ?: LobbyServerService.activePort
        url = if (host != null && port != null) {
            LobbyPorts.webdavUrl(host, port, LobbyServerService.webdavTlsActive)
        } else null
    }

    /** In-app WebView target, using the HTTPS listener when it is active. */
    fun webdavPreviewUrl(): String {
        val port = LobbyServerService.activeWebdavPort
            ?: LobbyServerService.activePort
            ?: LobbyPorts.DEFAULT
        return LobbyPorts.webdavUrl("127.0.0.1", port, LobbyServerService.webdavTlsActive) + "/"
    }

    fun toggleServer() {
        if (!running) {
            try {
                LobbyServerService.clearStopReason()
                if (allFilesMode && !allFilesGranted) throw IllegalStateException("Grant All Files Access before starting")
                if (allFilesMode && (!browserFolder.exists() || !browserFolder.isDirectory)) {
                    throw IllegalStateException("Selected folder is unavailable")
                }
                store.prefs.edit().putString("share_path", sharePath)
                    .putString("shared_uri", shareUri?.toString())
                    .putString("website_uri", siteUri?.toString())
                    .putBoolean("all_files_mode", allFilesMode)
                    .putString("file_root", browserFolder.absolutePath)
                    .apply()
                val serviceIntent = Intent(context, LobbyServerService::class.java)
                ContextCompat.startForegroundService(context, serviceIntent)
                urlHost = AndroidPlatformHelpers.lanIp()
                // Wait for the service to report its real bound port instead of
                // flashing the default port before binding.
                url = null
                running = true
                status = "Starting LoBBY receiving service…"
            } catch (e: Exception) {
                status = "Start failed: ${e.message}"
            }
        } else {
            LobbyServerService.clearStopReason()
            context.stopService(Intent(context, LobbyServerService::class.java))
            running = false
            urlHost = null
            url = null
            status = "Server stopped"
        }
    }

    fun selectTransportMode(mode: DiscoveryTransportMode, onNeedPermission: (String) -> Unit) {
        if (mode == DiscoveryTransportMode.WIFI_DIRECT && !WifiDirectManager.hasRequiredPermissions(context)) {
            onNeedPermission(WifiDirectManager.requiredPermission())
            return
        }
        transportMode = mode
        store.saveTransportMode(mode)
    }

    fun toggleAutoAdaptWifi(enabled: Boolean) {
        autoAdaptWifiLink = enabled
        store.prefs.edit().putBoolean("auto_adapt_wifi_link", enabled).apply()
        localWifiCapability = WifiCapabilityProbe.probeLocal(context)
    }

    fun refreshOnResume() {
        val grantedNow = AndroidPlatformHelpers.hasAllFilesAccess()
        allFilesGranted = grantedNow
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && grantedNow) {
            if (browserFolder.absolutePath == ConfigBackupStore.defaultShareFolder().absolutePath) {
                ConfigBackupStore.ensureDefaultShareFolder()
            }
            if (!store.prefs.getBoolean("user_prefers_saf", false) && !allFilesMode) {
                allFilesMode = true
                store.prefs.edit().putBoolean("all_files_mode", true).apply()
                ConfigBackupStore.saveSnapshot(context)
            }
        }
        running = server != null
        if (running) {
            urlHost = urlHost ?: AndroidPlatformHelpers.lanIp()
            refreshServerUrl()
        } else {
            url = null
            LobbyServerService.lastStopReason?.let { status = it }
        }
    }

    fun startDiscovery(
        runOnUi: (() -> Unit) -> Unit,
        onWifiDirectConnected: (DiscoveredDevice) -> Unit
    ) {
        if (transportMode == DiscoveryTransportMode.REMOTE_P2P) {
            discovery.stopDiscovery()
            wifiDirect.stop()
            return
        }
        if (transportMode == DiscoveryTransportMode.WIFI_DIRECT) {
            discovery.stopDiscovery()
            wifiDirect.start(
                asGroupHost = running,
                onPeers = { peers -> runOnUi { nearbyDevices = peers } },
                onConnected = { peer -> runOnUi { onWifiDirectConnected(peer) } },
                onHostReady = { goIp, _, _ ->
                    runOnUi {
                        urlHost = goIp
                        refreshServerUrl()
                    }
                },
                onStatus = { msg -> runOnUi { status = msg } }
            )
        } else {
            wifiDirect.stop()
            discovery.startDiscovery { devices ->
                val ownDeviceId = try {
                    LobbyIdentity.get(context).deviceId
                } catch (_: Exception) {
                    null
                }
                runOnUi {
                    nearbyDevices = devices.filterNot { ownDeviceId != null && it.deviceId == ownDeviceId }
                }
            }
        }
    }

    fun stopDiscovery() {
        discovery.stopDiscovery()
        wifiDirect.stop()
    }

    suspend fun syncSelectorPersistenceCache() {
        val loadedRoots = withContext(Dispatchers.IO) {
            if (fileSelectorPersistenceEnabled) {
                FileSelectorRepository.warmCacheFromDisk(context)
            } else {
                FileSelectorRepository.clearCaches(context, deleteDiskIndex = true)
            }
            FileSelectorRepository.loadPersistedSafRoots(context, store.prefs)
        }
        if (!fileSelectorPersistenceEnabled) selectorScrollMemory.clear()
        savedSafRoots = loadedRoots
    }

    suspend fun loadSelectorDirectoryIfOpen() {
        if (!showFileSelectorSheet) return
        val canReadCurrent = when (selectorLocation) {
            is BrowseLocation.LocalFile -> hasLocalBrowseAccess
            is BrowseLocation.SafTree -> true
        }
        if (!canReadCurrent) {
            selectorListing = DirectoryListing(emptyList(), emptyMap(), emptyList())
            selectorLoading = false
            return
        }
        val cached = if (fileSelectorPersistenceEnabled) FileSelectorRepository.getCachedListing(selectorLocation) else null
        if (cached != null) {
            selectorListing = cached
            selectorLoading = false
            return
        }
        selectorLoading = true
        selectorListing = withContext(Dispatchers.IO) {
            FileSelectorRepository.listDirectory(
                context = context,
                location = selectorLocation,
                persistIndex = fileSelectorPersistenceEnabled
            )
        }
        selectorLoading = false
    }

    suspend fun addPersistedSafRoot(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (_: Exception) {
        }
        FileSelectorRepository.savePersistedSafRoot(store.prefs, uri)
        val doc = DocumentFile.fromTreeUri(context, uri) ?: return
        val label = doc.name?.takeIf { it.isNotBlank() } ?: "Selected folder"
        savedSafRoots = withContext(Dispatchers.IO) {
            FileSelectorRepository.loadPersistedSafRoots(context, store.prefs)
        }
        selectorLocation = BrowseLocation.SafTree(
            rootUri = uri,
            currentDoc = doc,
            trail = listOf(BrowseLocation.SafCrumb(uri, label, doc))
        )
        showFileSelectorSheet = true
    }

    fun updateSharedSafUri(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Exception) {
        }
        shareUri = uri
        store.prefs.edit().putString("shared_uri", uri.toString()).apply()
        ConfigBackupStore.saveSnapshot(context)
        status = "Shared folder updated"
    }

    fun updateWebdavSafUri(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (_: Exception) {
        }
        webdavUri = uri
        store.prefs.edit().putString("webdav_uri", uri.toString()).apply()
        ConfigBackupStore.saveSnapshot(context)
        status = "WebDAV serve folder updated"
    }

    fun selectWebdavInterface(optionId: String) {
        selectedWebdavInterface = optionId
        WebdavInterfaces.saveSelectedInterface(context, optionId)
        server?.updateSelectedInterface(optionId)
    }

    fun toggleAllFilesMode(enabled: Boolean, openSettingsFallback: () -> Unit) {
        allFilesMode = enabled
        store.prefs.edit()
            .putBoolean("all_files_mode", enabled)
            .putBoolean("user_prefers_saf", !enabled)
            .apply()
        ConfigBackupStore.saveSnapshot(context)
        if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !AndroidPlatformHelpers.hasAllFilesAccess()) {
            openSettingsFallback()
        }
    }

    fun toggleSelectorEntry(node: FileSelectorNode) {
        val entry = selectorListing.entriesById[node.id] ?: return
        if (node.id in selectorSelectedEntries) {
            selectorSelectedEntries.remove(node.id)
        } else {
            selectorSelectedEntries[node.id] = entry
        }
    }

    fun selectAllVisible(visibleNodes: List<FileSelectorNode>) {
        val visibleIds = visibleNodes.map { it.id }.toSet()
        val allSelected = visibleNodes.isNotEmpty() && visibleIds.all { it in selectorSelectedEntries }
        if (allSelected) {
            visibleIds.forEach { selectorSelectedEntries.remove(it) }
        } else {
            visibleNodes.forEach { node ->
                selectorListing.entriesById[node.id]?.let { selectorSelectedEntries[node.id] = it }
            }
        }
    }

    fun invertVisibleSelection(visibleNodes: List<FileSelectorNode>) {
        visibleNodes.forEach { node ->
            if (node.id in selectorSelectedEntries) {
                selectorSelectedEntries.remove(node.id)
            } else {
                selectorListing.entriesById[node.id]?.let { selectorSelectedEntries[node.id] = it }
            }
        }
    }

    fun selectMatchingVisible(matchingNodes: List<FileSelectorNode>) {
        matchingNodes.forEach { node ->
            selectorListing.entriesById[node.id]?.let { selectorSelectedEntries[node.id] = it }
        }
    }

    fun openSafRootCrumb(crumb: FileSelectorBreadcrumb) {
        val shortcut = savedSafRoots.firstOrNull { it.uri.toString() == crumb.id } ?: return
        selectorLocation = BrowseLocation.SafTree(
            rootUri = shortcut.uri,
            currentDoc = shortcut.doc,
            trail = listOf(BrowseLocation.SafCrumb(shortcut.uri, shortcut.label, shortcut.doc))
        )
    }

    suspend fun confirmSelectorEntries(): List<SharedItem>? {
        if (selectorSelectedEntries.isEmpty() || selectorConfirming) return null
        selectorConfirming = true
        val snapshot = selectorSelectedEntries.values.toList()
        val resolved = withContext(Dispatchers.IO) {
            FileSelectorRepository.expandSelectionToSharedItems(context, snapshot)
        }
        selectorConfirming = false
        selectorSelectedEntries.clear()
        showFileSelectorSheet = false
        return resolved
    }
}

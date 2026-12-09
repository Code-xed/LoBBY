package app.localbridge

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Environment
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.localbridge.shared.*
import app.localbridge.shared.brand.*
import app.localbridge.shared.components.*
import app.localbridge.shared.design.*
import app.localbridge.shared.design.presets.LobbyBuiltInThemes
import app.localbridge.shared.design.tokens.ThemeTokenImporter
import app.localbridge.shared.feedback.*
import app.localbridge.shared.history.*
import app.localbridge.shared.home.CircuitFlashSettings
import app.localbridge.shared.nav.*
import app.localbridge.shared.receive.*
import app.localbridge.shared.screens.*
import app.localbridge.shared.send.*
import androidx.documentfile.provider.DocumentFile
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.bold.Broadcast
import com.adamglin.phosphoricons.bold.FolderOpen
import com.adamglin.phosphoricons.bold.WifiHigh
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.net.NetworkInterface
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.io.IOException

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
    private var activeTransferOperation: TransferOperation? = null
    private var activePairingOperation: TransferOperation? = null
    private var activeBenchmarkOperation: TransferOperation? = null

    @OptIn(ExperimentalMaterial3Api::class)
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { splashScreenView ->
                splashScreenView.remove()
            }
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        ConfigBackupStore.restoreIfNeeded(this)
        val prefs = getSharedPreferences("localbridge", MODE_PRIVATE)
        discovery = LobbyDiscovery(this)
        LobbyNotifications.createChannel(this)
        setContent {
            val feedbackManager = remember { AndroidFeedbackManager(applicationContext) }
            var feedbackSettings by remember {
                mutableStateOf(
                    FeedbackSettings(
                        soundEnabled = prefs.getBoolean("sound_enabled", true),
                        soundVolume = prefs.getFloat("sound_volume", 0.7f),
                        hapticEnabled = prefs.getBoolean("haptic_enabled", true),
                        hapticIntensity = HapticIntensity.values().firstOrNull {
                            it.name == prefs.getString("haptic_intensity", HapticIntensity.MEDIUM.name)
                        } ?: HapticIntensity.MEDIUM,
                        soundDeviceFound = prefs.getBoolean("sound_device_found", true),
                        soundDeviceSelect = prefs.getBoolean("sound_device_select", true),
                        soundConnected = prefs.getBoolean("sound_connected", true),
                        soundSendStart = prefs.getBoolean("sound_send_start", true),
                        soundIncoming = prefs.getBoolean("sound_incoming", true),
                        soundReceiveStart = prefs.getBoolean("sound_receive_start", true),
                        soundComplete = prefs.getBoolean("sound_complete", true),
                        soundError = prefs.getBoolean("sound_error", true),
                        soundTouch = prefs.getBoolean("sound_touch", false),
                        hapticTaps = prefs.getBoolean("haptic_taps", true),
                        hapticDeviceSelect = prefs.getBoolean("haptic_device_select", true),
                        hapticConnection = prefs.getBoolean("haptic_connection", true),
                        hapticComplete = prefs.getBoolean("haptic_complete", true),
                        hapticErrors = prefs.getBoolean("haptic_errors", true)
                    )
                )
            }
            var motionOptions by remember {
                mutableStateOf(
                    MotionOptions(
                        fxAmbient = prefs.getBoolean("fx_ambient", true),
                        fxDroplet = prefs.getBoolean("fx_droplet", true),
                        fxThemeReveal = prefs.getBoolean("fx_theme_reveal", true)
                    )
                )
            }
            androidx.compose.runtime.LaunchedEffect(feedbackSettings) {
                feedbackManager.updateSettings(feedbackSettings)
            }
            var themeMode by remember {
                val saved = prefs.getString("theme_mode", ThemeMode.DARK.name)
                mutableStateOf(ThemeMode.values().firstOrNull { it.name == saved } ?: ThemeMode.DARK)
            }
            var themePack by remember {
                val saved = prefs.getString("theme_pack", LobbyThemePack.OBSIDIAN.name)
                mutableStateOf(LobbyThemePack.values().firstOrNull { it.name == saved } ?: LobbyThemePack.OBSIDIAN)
            }
            var customThemes by remember {
                mutableStateOf(ThemeTokenImporter.deserializeCustomThemes(prefs.getString("custom_themes", null)))
            }
            var activeThemeId by remember {
                val savedId = prefs.getString("theme_id", null) ?: prefs.getString("theme_pack", null)
                mutableStateOf(LobbyBuiltInThemes.migrateLegacyId(savedId))
            }
            val activeTheme = remember(activeThemeId, customThemes) {
                LobbyThemeRegistry.resolveDefinition(activeThemeId, customThemes)
            }
            var pendingThemeImportText by remember { mutableStateOf<String?>(null) }
            var dynamicColor by remember {
                mutableStateOf(prefs.getBoolean("dynamic_color", false))
            }
            var animationMode by remember {
                val saved = prefs.getString("animation_mode", AnimationMode.FULL.name)
                mutableStateOf(AnimationMode.values().firstOrNull { it.name == saved } ?: AnimationMode.FULL)
            }
            var radarStyle by remember {
                val saved = prefs.getString("radar_style", RadarStyle.CIRCUIT_FLASH.name)
                mutableStateOf(
                    RadarStyle.values().firstOrNull { it.name == saved } ?: RadarStyle.CIRCUIT_FLASH
                )
            }
            var circuitFlashSettings by remember {
                mutableStateOf(
                    CircuitFlashSettings.deserialize(prefs.getString("circuit_flash_settings", null))
                )
            }
            var matchRadarAccent by remember {
                mutableStateOf(prefs.getBoolean("match_radar_accent", true))
            }
            var brandConfig by remember {
                mutableStateOf(LobbyBrandConfig.deserialize(prefs.getString("brand_config", null)))
            }
            var customLogoBitmap by remember {
                mutableStateOf(loadCustomLogoBitmap())
            }
            var developerOptionsEnabled by remember {
                mutableStateOf(prefs.getBoolean("developer_options_enabled", false))
            }
            var showSplashOverlay by remember {
                mutableStateOf(brandConfig.showSplashOnLaunch && readSharedItems(intent).isEmpty())
            }
            var splashPlayTrigger by remember { mutableIntStateOf(0) }
            var appActive by remember { mutableStateOf(true) }
            var showFirstLaunchGuide by remember { mutableStateOf(false) }
            var storagePermissionDialog by remember { mutableStateOf(false) }
            var notificationsGranted by remember {
                mutableStateOf(
                    Build.VERSION.SDK_INT < 33 ||
                        checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                )
            }
            val wifiDiscoveryPermission = if (Build.VERSION.SDK_INT >= 33) {
                Manifest.permission.NEARBY_WIFI_DEVICES
            } else {
                Manifest.permission.ACCESS_FINE_LOCATION
            }
            var nearbyWifiGranted by remember {
                mutableStateOf(checkSelfPermission(wifiDiscoveryPermission) == PackageManager.PERMISSION_GRANTED)
            }
            val notificationPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                notificationsGranted = granted
            }
            val wifiPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
                nearbyWifiGranted = granted
            }
            fun evaluateStoragePrompt(forceOnReset: Boolean = true): Boolean {
                return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val granted = hasAllFilesAccess()
                    if (granted) {
                        prefs.edit().putBoolean("was_all_files_granted", true).apply()
                        false
                    } else {
                        val firstBoot = !prefs.getBoolean("storage_onboarding_shown", false)
                        val wasGranted = prefs.getBoolean("was_all_files_granted", false)
                        if (wasGranted && forceOnReset) {
                            prefs.edit().putBoolean("was_all_files_granted", false).apply()
                        }
                        firstBoot || wasGranted
                    }
                } else {
                    val savedUri = prefs.getString("shared_uri", null)?.let(Uri::parse)
                    val hasSaf = savedUri != null && contentResolver.persistedUriPermissions.any {
                        it.uri == savedUri && it.isWritePermission
                    }
                    if (hasSaf) {
                        false
                    } else {
                        val firstBoot = !prefs.getBoolean("storage_onboarding_shown", false)
                        firstBoot || savedUri != null
                    }
                }
            }
            androidx.compose.runtime.LaunchedEffect(showSplashOverlay) {
                if (!showSplashOverlay) {
                    if (!prefs.getBoolean("first_launch_guide_done", false)) {
                        showFirstLaunchGuide = true
                    } else if (evaluateStoragePrompt()) {
                        storagePermissionDialog = true
                    }
                }
            }
            androidx.compose.runtime.DisposableEffect(this@MainActivity) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    when (event) {
                        androidx.lifecycle.Lifecycle.Event.ON_START -> appActive = true
                        androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                            appActive = false
                            ConfigBackupStore.saveSnapshot(this@MainActivity)
                        }
                        else -> Unit
                    }
                }
                lifecycle.addObserver(observer)
                onDispose {
                    lifecycle.removeObserver(observer)
                    feedbackManager.release()
                }
            }
            LobbyExpressiveTheme(
                themeMode = themeMode,
                themePack = themePack,
                themeDefinition = activeTheme,
                dynamicColor = dynamicColor,
                animationMode = animationMode,
                motionOptions = motionOptions,
                appActive = appActive,
                feedbackPort = feedbackManager,
                radarStyle = radarStyle,
                circuitFlashSettings = circuitFlashSettings,
                matchRadarAccent = matchRadarAccent
            ) {
                var running by remember { mutableStateOf(LobbyServerService.activeServer != null) }
                val defaultProfileName = remember { Build.MODEL ?: "LoBBY Device" }
                val localPlatform = remember {
                    if (resources.configuration.smallestScreenWidthDp >= 600) DevicePlatform.TABLET else DevicePlatform.ANDROID
                }
                var localProfile by remember {
                    mutableStateOf(
                        LocalProfile(
                            displayName = prefs.getString("profile_display_name", null)?.takeIf { it.isNotBlank() } ?: defaultProfileName,
                            avatarId = prefs.getString("profile_avatar_id", null) ?: ProfileAvatarPreset.SIGIL.id,
                            avatarColorId = prefs.getString("profile_avatar_color", null) ?: ProfileAvatarColorPreset.ACCENT.id
                        )
                    )
                }
                var url by remember { mutableStateOf<String?>(null) }
                var status by remember { mutableStateOf("Ready when you are") }
                var shareUri by remember { mutableStateOf(prefs.getString("shared_uri", null)?.let(Uri::parse)) }
                var siteUri by remember { mutableStateOf(prefs.getString("website_uri", null)?.let(Uri::parse)) }
                var sharePath by remember { mutableStateOf(prefs.getString("share_path", "/files") ?: "/files") }
                var selectedFiles by remember { mutableStateOf(readSharedItems(intent)) }
                var selectedDevice by remember { mutableStateOf<DiscoveredDevice?>(null) }
                var transferStatus by remember { mutableStateOf("") }
                var sending by remember { mutableStateOf(false) }
                var transferProgress by remember { mutableStateOf<TransferProgress?>(null) }
                var transferOperation by remember { mutableStateOf<TransferOperation?>(null) }
                var pairingOperation by remember { mutableStateOf<TransferOperation?>(null) }
                var pairingCode by remember { mutableStateOf<String?>(null) }
                var pairingDeviceName by remember { mutableStateOf("") }
                var pairingStatus by remember { mutableStateOf("") }
                var pairingInProgress by remember { mutableStateOf(false) }
                var pairingSucceeded by remember { mutableStateOf(false) }
                var incomingTransfers by remember { mutableStateOf<List<IncomingTransferInfo>>(emptyList()) }
                var pairingRequests by remember { mutableStateOf<List<org.json.JSONObject>>(emptyList()) }
                var historyEntries by remember { mutableStateOf(TransferHistoryStore.load(this@MainActivity)) }
                var hasUnseenHistory by remember { mutableStateOf(TransferHistoryStore.hasUnseen(this@MainActivity, historyEntries)) }
                var historyExpandedInSend by remember { mutableStateOf(intent.getBooleanExtra("lobby_open_inbox", false)) }
                var expandedSettingsSection by remember { mutableStateOf<String?>(null) }
                var selectedHistoryTransferId by remember { mutableStateOf(intent.getStringExtra("lobby_transfer_id")) }
                var serverRevision by remember { mutableIntStateOf(0) }
                val securityPrefs = getSharedPreferences("lobby_security", MODE_PRIVATE)
                var autoAcceptTrusted by remember { mutableStateOf(securityPrefs.getBoolean("auto_accept_trusted", false)) }
                var receiveWithoutConfirmation by remember { mutableStateOf(securityPrefs.getBoolean("receive_without_confirmation", false)) }
                var performanceProfile by remember { mutableStateOf(TransferPerformance.loadProfile(this@MainActivity)) }
                var performanceTuning by remember { mutableStateOf(TransferPerformance.loadTuning(this@MainActivity)) }
                var progressBarStyle by remember {
                    val saved = prefs.getString("progress_bar_style", ProgressBarStyle.WORMY_LINE.name)
                    mutableStateOf(
                        ProgressBarStyle.values().firstOrNull { it.name == saved } ?: ProgressBarStyle.WORMY_LINE
                    )
                }
                var autoAdaptWifiLink by remember {
                    mutableStateOf(prefs.getBoolean("auto_adapt_wifi_link", true))
                }
                var localWifiCapability by remember {
                    mutableStateOf(WifiCapabilityProbe.probeLocal(this@MainActivity))
                }
                var transportMode by remember {
                    val saved = prefs.getString("transport_mode", DiscoveryTransportMode.LAN_MDNS.name)
                    mutableStateOf(DiscoveryTransportMode.values().firstOrNull { it.name == saved } ?: DiscoveryTransportMode.LAN_MDNS)
                }
                var webdavEnabled by remember {
                    val initial = prefs.getBoolean("webdav_enabled", false)
                    LobbyServerService.webdavEnabled = initial
                    mutableStateOf(initial)
                }
                val wifiDirect = remember { WifiDirectManager(applicationContext) }
                val wifiDirectPermissionLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (granted) {
                        transportMode = DiscoveryTransportMode.WIFI_DIRECT
                        prefs.edit().putString("transport_mode", DiscoveryTransportMode.WIFI_DIRECT.name).apply()
                    } else {
                        status = "Wi-Fi Direct permission denied"
                    }
                }
                fun setWebdavEnabled(enabled: Boolean) {
                    webdavEnabled = enabled
                    LobbyServerService.webdavEnabled = enabled
                    prefs.edit().putBoolean("webdav_enabled", enabled).apply()
                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                }
                fun selectTransportMode(mode: DiscoveryTransportMode) {
                    if (mode == DiscoveryTransportMode.WIFI_DIRECT && !WifiDirectManager.hasRequiredPermissions(this@MainActivity)) {
                        wifiDirectPermissionLauncher.launch(WifiDirectManager.requiredPermission())
                        return
                    }
                    transportMode = mode
                    prefs.edit().putString("transport_mode", mode.name).apply()
                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                }
                var benchmarkStatus by remember { mutableStateOf("No benchmark run yet") }
                var benchmarkRunning by remember { mutableStateOf(false) }
                var benchmarkOperation by remember { mutableStateOf<TransferOperation?>(null) }
                var benchmarkPeer by remember { mutableStateOf<PairBenchmark?>(null) }
                var benchmarkDevice by remember { mutableStateOf<DiscoveredDevice?>(null) }
                var benchmarkLoopback by remember { mutableStateOf(true) }
                var benchmarkPayloadMiB by remember { mutableIntStateOf(4) }
                var benchmarkFile by remember { mutableStateOf<SharedItem?>(null) }
                var renamePeer by remember { mutableStateOf<LobbyIdentity.TrustedPeer?>(null) }
                var renameDeviceName by remember { mutableStateOf("") }
                val navigator = rememberLobbyNavigator(
                    when {
                        selectedFiles.isNotEmpty() -> LobbyRoute.Send
                        intent.getBooleanExtra("lobby_open_inbox", false) -> LobbyRoute.Send
                        else -> LobbyRoute.Home
                    }
                )
                val page = navigator.currentRoute.toLegacyPageId()
                var showExitConfirmDialog by remember { mutableStateOf(false) }
                var activeSheetBackHandler by remember { mutableStateOf<(() -> Unit)?>(null) }
                BackHandler(enabled = true) {
                    val sheetBack = activeSheetBackHandler
                    if (sheetBack != null) {
                        sheetBack()
                    } else if (!navigator.pop()) {
                        showExitConfirmDialog = true
                    }
                }
                // All Files Access exists only on Android 11 (API 30) and newer.
                // Older versions use the Storage Access Framework (SAF).
                var allFilesGranted by remember { mutableStateOf(hasAllFilesAccess()) }
                var allFilesMode by remember {
                    val userPrefersSaf = prefs.getBoolean("user_prefers_saf", false)
                    val grantedNow = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasAllFilesAccess()
                    val savedMode = if (prefs.contains("all_files_mode")) {
                        prefs.getBoolean("all_files_mode", grantedNow)
                    } else {
                        grantedNow
                    }
                    mutableStateOf(
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                            (savedMode || (grantedNow && !userPrefersSaf))
                    )
                }
                var folderDialog by remember { mutableStateOf(false) }
                var folderDialogTarget by remember { mutableStateOf("receiving") }
                var webdavUri by remember { mutableStateOf(prefs.getString("webdav_uri", null)?.let(Uri::parse)) }
                var webdavFileRoot by remember {
                    mutableStateOf(prefs.getString("webdav_file_root", null)?.takeIf { it.isNotBlank() }?.let(::File))
                }
                var browserFolder by remember {
                    val defaultDir = ConfigBackupStore.defaultShareFolder()
                    val savedPath = prefs.getString("file_root", null)?.takeIf { it.isNotBlank() }
                    val initial = savedPath?.let(::File) ?: defaultDir
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && hasAllFilesAccess() && initial.absolutePath == defaultDir.absolutePath) {
                        ConfigBackupStore.ensureDefaultShareFolder()
                    }
                    mutableStateOf(initial)
                }
                var qrDialog by remember { mutableStateOf(false) }
                var webviewDialog by remember { mutableStateOf(false) }
                val webdavInterfaces = remember { WebdavInterfaces.loadInterfaces(this@MainActivity) }
                var selectedWebdavInterface by remember { mutableStateOf(WebdavInterfaces.selectedInterfaceId(this@MainActivity)) }
                var nearbyDevices by remember { mutableStateOf<List<DiscoveredDevice>>(emptyList()) }

                androidx.compose.runtime.DisposableEffect(Unit) {
                    incomingShareHandler = { incomingIntent ->
                        val incoming = readSharedItems(incomingIntent)
                        if (incoming.isNotEmpty()) {
                            selectedFiles = incoming
                            selectedDevice = null
                            transferStatus = "Files ready to send"
                            navigator.switchTab(LobbyRoute.Send)
                        }
                        incomingIntent.getStringExtra("lobby_transfer_id")?.let { selectedHistoryTransferId = it }
                        if (incomingIntent.hasExtra("lobby_open_inbox")) {
                            if (incomingIntent.getBooleanExtra("lobby_open_inbox", false)) {
                                historyEntries = TransferHistoryStore.load(this@MainActivity)
                        hasUnseenHistory = if (page == "send" && historyExpandedInSend) {
                            TransferHistoryStore.markAllSeen(this@MainActivity)
                            false
                        } else {
                            TransferHistoryStore.hasUnseen(this@MainActivity, historyEntries)
                        }
                                navigator.switchTab(LobbyRoute.History)
                            } else if (incoming.isEmpty()) {
                                navigator.switchTab(LobbyRoute.Home)
                            }
                        }
                    }
                    onDispose { incomingShareHandler = null }
                }

                androidx.compose.runtime.LaunchedEffect(running, page, serverRevision) {
                    val activeServer = this@MainActivity.server
                    incomingTransfers = activeServer?.pendingTransfers().orEmpty()
                    pairingRequests = activeServer?.pendingPairRequests().orEmpty()
                    historyEntries = TransferHistoryStore.load(this@MainActivity)
                    hasUnseenHistory = if (page == "send" && historyExpandedInSend) {
                        TransferHistoryStore.markAllSeen(this@MainActivity)
                        false
                    } else {
                        TransferHistoryStore.hasUnseen(this@MainActivity, historyEntries)
                    }
                    while (running && incomingTransfers.any { it.status == "accepted" }) {
                        kotlinx.coroutines.delay(250)
                        incomingTransfers = this@MainActivity.server?.pendingTransfers().orEmpty()
                    }
                }

                androidx.compose.runtime.LaunchedEffect(selectedHistoryTransferId, historyEntries) {
                    if (selectedHistoryTransferId != null && historyEntries.any { it.id == selectedHistoryTransferId }) {
                        historyExpandedInSend = true
                        navigator.switchTab(LobbyRoute.Send)
                    }
                }

                androidx.compose.runtime.DisposableEffect(page, transportMode, running) {
                    if (page == "home" || page == "send" || page == "settings") {
                        if (transportMode == DiscoveryTransportMode.WIFI_DIRECT) {
                            discovery.stopDiscovery()
                            wifiDirect.start(
                                asGroupHost = running,
                                onPeers = { peers -> runOnUiThread { nearbyDevices = peers } },
                                onConnected = { peer ->
                                    runOnUiThread {
                                        selectedDevice = peer
                                        transferStatus = "Wi-Fi Direct 5 GHz connected (${peer.host})"
                                        navigator.switchTab(LobbyRoute.Send)
                                    }
                                },
                                onHostReady = { goIp, _, _ ->
                                    runOnUiThread {
                                        if (running) url = "http://$goIp:8765"
                                    }
                                },
                                onStatus = { msg -> runOnUiThread { status = msg } }
                            )
                        } else {
                            wifiDirect.stop()
                            discovery.startDiscovery { devices ->
                                val ownDeviceId = try { LobbyIdentity.get(this@MainActivity).deviceId } catch (_: Exception) { null }
                                runOnUiThread { nearbyDevices = devices.filterNot { ownDeviceId != null && it.deviceId == ownDeviceId } }
                            }
                        }
                    }
                    onDispose {
                        discovery.stopDiscovery()
                        wifiDirect.stop()
                    }
                }

                androidx.compose.runtime.DisposableEffect(this@MainActivity) {
                    LobbyServerService.uiListener = { runOnUiThread { serverRevision++ } }
                    val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                        if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                            val grantedNow = hasAllFilesAccess()
                            allFilesGranted = grantedNow
                            notificationsGranted = Build.VERSION.SDK_INT < 33 ||
                                checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                            nearbyWifiGranted = checkSelfPermission(wifiDiscoveryPermission) == PackageManager.PERMISSION_GRANTED
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && grantedNow) {
                                if (browserFolder.absolutePath == ConfigBackupStore.defaultShareFolder().absolutePath) {
                                    ConfigBackupStore.ensureDefaultShareFolder()
                                }
                                if (!prefs.getBoolean("user_prefers_saf", false) && !allFilesMode) {
                                    allFilesMode = true
                                    prefs.edit().putBoolean("all_files_mode", true).apply()
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                }
                            }
                            if (!showSplashOverlay && !showFirstLaunchGuide && prefs.getBoolean("first_launch_guide_done", false) && evaluateStoragePrompt()) {
                                storagePermissionDialog = true
                            }
                            historyEntries = TransferHistoryStore.load(this@MainActivity)
                        hasUnseenHistory = if (page == "send" && historyExpandedInSend) {
                            TransferHistoryStore.markAllSeen(this@MainActivity)
                            false
                        } else {
                            TransferHistoryStore.hasUnseen(this@MainActivity, historyEntries)
                        }
                            running = this@MainActivity.server != null
                            if (running) url = lanIp()?.let { "http://$it:8765" }
                        }
                    }
                    lifecycle.addObserver(observer)
                    onDispose {
                        lifecycle.removeObserver(observer)
                        LobbyServerService.uiListener = null
                    }
                }

                val sharedPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                    if (uri != null) {
                        try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) { }
                        shareUri = uri
                        prefs.edit().putString("shared_uri", uri.toString()).apply()
                        ConfigBackupStore.saveSnapshot(this@MainActivity)
                        status = "Shared folder updated"
                    }
                }
                val webdavFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                    if (uri != null) {
                        try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) } catch (_: Exception) { }
                        webdavUri = uri
                        prefs.edit().putString("webdav_uri", uri.toString()).apply()
                        ConfigBackupStore.saveSnapshot(this@MainActivity)
                        status = "WebDAV serve folder updated"
                    }
                }
                var showFileSelectorSheet by remember { mutableStateOf(false) }
                var showQueuedFilesSheet by remember { mutableStateOf(false) }
                var selectorLocation by remember { mutableStateOf<BrowseLocation>(FileSelectorRepository.defaultLocalLocation()) }
                var selectorListing by remember { mutableStateOf(DirectoryListing(emptyList(), emptyMap(), emptyList())) }
                val selectorSelectedEntries = remember { mutableStateMapOf<String, SelectedSelectorEntry>() }
                var savedSafRoots by remember { mutableStateOf<List<SafRootShortcut>>(emptyList()) }
                var fileSelectorPersistenceEnabled by remember {
                    mutableStateOf(prefs.getBoolean("file_selector_persistence", true))
                }
                val selectorScrollMemory = remember { mutableMapOf<String, Pair<Int, Int>>() }
                var selectorViewStyle by remember {
                    val savedStyle = prefs.getString("file_selector_view_style", FileViewStyle.DETAIL.name)
                    mutableStateOf(
                        FileViewStyle.values().firstOrNull { it.name == savedStyle } ?: FileViewStyle.DETAIL
                    )
                }
                var selectorSortBy by remember {
                    val savedSort = prefs.getString("file_selector_sort_by", FileSortBy.NAME.name)
                    mutableStateOf(
                        FileSortBy.values().firstOrNull { it.name == savedSort } ?: FileSortBy.NAME
                    )
                }
                var selectorSortAscending by remember {
                    mutableStateOf(prefs.getBoolean("file_selector_sort_asc", true))
                }
                var selectorLoading by remember { mutableStateOf(false) }
                var selectorConfirming by remember { mutableStateOf(false) }
                val selectorScope = rememberCoroutineScope()

                LaunchedEffect(fileSelectorPersistenceEnabled) {
                    val loadedRoots = withContext(Dispatchers.IO) {
                        if (fileSelectorPersistenceEnabled) {
                            FileSelectorRepository.warmCacheFromDisk(this@MainActivity)
                        } else {
                            FileSelectorRepository.clearCaches(this@MainActivity, deleteDiskIndex = true)
                        }
                        FileSelectorRepository.loadPersistedSafRoots(this@MainActivity, prefs)
                    }
                    if (!fileSelectorPersistenceEnabled) {
                        selectorScrollMemory.clear()
                    }
                    savedSafRoots = loadedRoots
                }

                val hasLocalBrowseAccess = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    allFilesGranted
                } else {
                    checkSelfPermission(Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED ||
                        Environment.getExternalStorageDirectory().canRead()
                }

                LaunchedEffect(showFileSelectorSheet, selectorLocation, hasLocalBrowseAccess) {
                    if (!showFileSelectorSheet) return@LaunchedEffect
                    val canReadCurrent = when (selectorLocation) {
                        is BrowseLocation.LocalFile -> hasLocalBrowseAccess
                        is BrowseLocation.SafTree -> true
                    }
                    if (!canReadCurrent) {
                        selectorListing = DirectoryListing(emptyList(), emptyMap(), emptyList())
                        selectorLoading = false
                        return@LaunchedEffect
                    }
                    val cached = if (fileSelectorPersistenceEnabled) {
                        FileSelectorRepository.getCachedListing(selectorLocation)
                    } else null
                    if (cached != null) {
                        selectorListing = cached
                        selectorLoading = false
                        return@LaunchedEffect
                    }
                    selectorLoading = true
                    selectorListing = withContext(Dispatchers.IO) {
                        FileSelectorRepository.listDirectory(
                            context = this@MainActivity,
                            location = selectorLocation,
                            persistIndex = fileSelectorPersistenceEnabled
                        )
                    }
                    selectorLoading = false
                }

                val sendFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                    if (uris.isNotEmpty()) {
                        uris.forEach { uri ->
                            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
                        }
                        selectedFiles = (selectedFiles + uris.map { describeSharedItem(it) }).distinctBy { it.uri.toString() }
                        transferStatus = "${selectedFiles.size} file(s) ready"
                        showFileSelectorSheet = false
                    }
                }
                val sendFolderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                    if (uri != null) {
                        try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
                        FileSelectorRepository.savePersistedSafRoot(prefs, uri)
                        val doc = DocumentFile.fromTreeUri(this@MainActivity, uri)
                        if (doc != null) {
                            val label = doc.name?.takeIf { it.isNotBlank() } ?: "Selected folder"
                            selectorScope.launch {
                                savedSafRoots = withContext(Dispatchers.IO) {
                                    FileSelectorRepository.loadPersistedSafRoots(this@MainActivity, prefs)
                                }
                            }
                            selectorLocation = BrowseLocation.SafTree(
                                rootUri = uri,
                                currentDoc = doc,
                                trail = listOf(BrowseLocation.SafCrumb(uri, label, doc))
                            )
                            showFileSelectorSheet = true
                        }
                    }
                }
                val websitePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
                    if (uri != null) {
                        try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
                        siteUri = uri
                        prefs.edit().putString("website_uri", uri.toString()).apply()
                        status = "Website folder updated"
                    }
                }
                val benchmarkFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
                        benchmarkFile = describeSharedItem(uri)
                    }
                }
                val customLogoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        val saved = saveCustomLogoFromUri(uri)
                        if (saved != null) {
                            customLogoBitmap = saved
                            val updated = brandConfig.withLogoStyle(LobbyLogoStyle.CUSTOM_IMAGE)
                            brandConfig = updated
                            prefs.edit().putString("brand_config", updated.serialize()).apply()
                            status = "Custom logo applied"
                        } else {
                            status = "Could not load selected image"
                        }
                    }
                }
                val themeFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
                    if (uri != null) {
                        val raw = runCatching {
                            contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                        }.getOrNull()
                        if (!raw.isNullOrBlank()) {
                            pendingThemeImportText = raw
                        } else {
                            status = "Could not read theme file"
                        }
                    }
                }

                var dismissedIncomingIds by remember { mutableStateOf(setOf<String>()) }
                val scrollPositions = remember { mutableMapOf<String, androidx.compose.foundation.ScrollState>() }
                val historyListState = androidx.compose.foundation.lazy.rememberLazyListState()
                CompositionLocalProvider(LocalFluidSheetBackSetter provides { handler -> activeSheetBackHandler = handler }) {
                DropletLayer {
                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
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
                    val activeScrollState = scrollPositions.getOrPut(scrollKey) { androidx.compose.foundation.ScrollState(0) }
                    var loopbackState by remember { mutableStateOf(LoopbackSelfTest.State()) }
                    var loopbackCopied by remember { mutableStateOf(false) }
                    if (currentPage == "home" || currentPage == "settings" || currentPage == "send") {
                    val beginDevicePairing: (DiscoveredDevice) -> Unit = { selectedPeer ->
                        pairingInProgress = true
                        pairingSucceeded = false
                        pairingCode = null
                        pairingStatus = "Waiting for the receiving device to display and approve the same verification code…"
                        pairingOperation = NativeTransferClient(this@MainActivity).beginPairing(
                            selectedPeer,
                            onCode = { code, name, remoteId -> runOnUiThread {
                                pairingCode = code
                                pairingDeviceName = name
                                selectedDevice = selectedPeer.copy(deviceId = remoteId)
                                nearbyDevices = nearbyDevices.map { if (it.baseUrl == selectedPeer.baseUrl) it.copy(deviceId = remoteId) else it }
                            } },
                            onFinished = { success, message -> runOnUiThread {
                                pairingInProgress = false
                                pairingSucceeded = success
                                pairingStatus = message
                                if (success) serverRevision++ else pairingCode = null
                                transferStatus = message
                            } }
                        )
                        activePairingOperation = pairingOperation
                    }
                    val toggleLobbyServer: () -> Unit = {
                        if (!running) try {
                            if (allFilesMode && !allFilesGranted) throw IllegalStateException("Grant All Files Access before starting")
                            if (allFilesMode && (!browserFolder.exists() || !browserFolder.isDirectory)) throw IllegalStateException("Selected folder is unavailable")
                            prefs.edit().putString("share_path", sharePath)
                                .putString("shared_uri", shareUri?.toString())
                                .putString("website_uri", siteUri?.toString())
                                .putBoolean("all_files_mode", allFilesMode)
                                .putString("file_root", browserFolder.absolutePath)
                                .apply()
                            val serviceIntent = Intent(this@MainActivity, LobbyServerService::class.java)
                            androidx.core.content.ContextCompat.startForegroundService(this@MainActivity, serviceIntent)
                            url = lanIp()?.let { "http://$it:8765" }
                            running = true
                            status = "Starting LoBBY receiving service…"
                        } catch (e: Exception) { status = "Start failed: ${e.message}" }
                        else {
                            stopService(Intent(this@MainActivity, LobbyServerService::class.java))
                            running = false
                            url = null
                            status = "Server stopped"
                        }
                    }
                    val pageHorizPad = if (currentPage == "home") 0.dp else 12.dp
                    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(activeScrollState).padding(horizontal = pageHorizPad).padding(top = 18.dp, bottom = 136.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        if (currentPage == "home") {
                            HomeScreen(
                                running = running,
                                status = status,
                                url = url,
                                pairingRequests = pairingRequests.map {
                                    PairingRequestUi(
                                        nonce = it.optString("nonce"),
                                        name = it.optString("name", "LoBBY device"),
                                        code = it.optString("code")
                                    )
                                },
                                incomingTransfers = incomingTransfers.map {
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
                                nearbyDevices = nearbyDevices,
                                isTrustedDevice = { device ->
                                    device.deviceId?.let { LobbyIdentity.findTrustedPeer(this@MainActivity, it) != null } == true
                                },
                                progressBarStyle = progressBarStyle,
                                historyEntries = historyEntries,
                                hasUnseenHistory = hasUnseenHistory,
                                onDecidePairing = { nonce, accept ->
                                    val result = server?.decidePairingLocally(nonce, accept) ?: "expired"
                                    if (accept) {
                                        status = if (result == "accepted") "Device paired successfully" else "Pairing failed: $result"
                                    }
                                    serverRevision++
                                },
                                onDecideTransfer = { id, accept ->
                                    val result = server?.decideTransferLocally(id, accept) ?: "expired"
                                    status = if (accept) {
                                        if (result == "accepted") "Transfer accepted" else "Could not accept: $result"
                                    } else {
                                        "Transfer declined"
                                    }
                                    serverRevision++
                                },
                                onOpenUrl = { targetUrl ->
                                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))) }
                                    catch (_: Exception) { status = "No browser available to open the link" }
                                },
                                onShowQr = { qrDialog = true },
                                onCopyUrl = { targetUrl ->
                                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("LoBBY address", targetUrl))
                                    status = "Address copied"
                                },
                                onToggleServer = toggleLobbyServer,
                                onSelectDevice = { device ->
                                    if (device.host.startsWith("p2p://")) {
                                        status = "Connecting Wi-Fi Direct to ${device.name}…"
                                        wifiDirect.connectToPeer(device.host, device.name) { _, msg ->
                                            runOnUiThread { status = msg }
                                        }
                                    } else {
                                        selectedDevice = device
                                        transferStatus = if (selectedFiles.isEmpty()) "Choose files to send to ${device.name}" else "${selectedFiles.size} file(s) ready for ${device.name}"
                                        navigator.switchTab(LobbyRoute.Send)
                                    }
                                },
                                onOpenHistory = {
                                    TransferHistoryStore.markAllSeen(this@MainActivity)
                                    hasUnseenHistory = false
                                    navigator.navigate(LobbyRoute.History)
                                },
                                localDeviceName = localProfile.displayName,
                                localAvatarId = localProfile.avatarId,
                                localAvatarColorId = localProfile.avatarColorId,
                                localPlatform = localPlatform,
                                selectedDevice = selectedDevice,
                                formatTimestamp = { timestamp ->
                                    java.text.SimpleDateFormat("dd MMM, HH:mm", java.util.Locale.getDefault())
                                        .format(java.util.Date(timestamp))
                                },
                                radarStyle = radarStyle,
                                circuitFlashSettings = circuitFlashSettings,
                                localWifiCapability = localWifiCapability,
                                autoAdaptWifiLink = autoAdaptWifiLink,
                                onOpenHotspotSettings = {
                                    WifiCapabilityProbe.openHotspotSettings(this@MainActivity)
                                },
                                transportMode = transportMode,
                                onSelectTransportMode = { selectTransportMode(it) },
                                webdavEnabled = webdavEnabled,
                                onToggleWebdav = { setWebdavEnabled(it) },
                                onUseWebdavFallback = {
                                    setWebdavEnabled(true)
                                    qrDialog = true
                                },
                                brandConfig = brandConfig,
                                customLogoBitmap = customLogoBitmap,
                                pairingInProgress = pairingInProgress,
                                onPairDevice = beginDevicePairing,
                                onOpenHistoryEntry = { entry, share -> openHistoryEntry(entry, share) },
                                onDeleteHistoryEntry = { entry ->
                                    deleteHistoryEntry(entry)
                                    historyEntries = TransferHistoryStore.load(this@MainActivity)
                                }
                            )
                        }

                        if (currentPage == "send") {
                            SendScreen(
                                incomingTransfers = incomingTransfers.map {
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
                                selectedFiles = selectedFiles.map { QueuedSendFileUi(it.name, it.size, it.mimeType, it.uri.toString()) },
                                sending = sending,
                                transferProgress = transferProgress,
                                nearbyDevices = nearbyDevices,
                                selectedDevice = selectedDevice,
                                isTrustedDevice = { device ->
                                    device.deviceId?.let { LobbyIdentity.findTrustedPeer(this@MainActivity, it) != null } == true
                                },
                                pairingInProgress = pairingInProgress,
                                transferStatus = transferStatus,
                                progressBarStyle = progressBarStyle,
                                transferAccentColor = if (matchRadarAccent && radarStyle == RadarStyle.CIRCUIT_FLASH) {
                                    CircuitFlashSettings.parseHexColorOrNull(circuitFlashSettings.signalHex)
                                } else null,
                                transferPaused = transferOperation?.isPaused() == true || transferStatus == "Paused",
                                onPauseTransfer = {
                                    transferOperation?.pause()
                                    transferStatus = "Paused"
                                },
                                onResumeTransfer = {
                                    transferOperation?.resume()
                                    transferStatus = "Sending"
                                },
                                onUseWebdavFallback = {
                                    setWebdavEnabled(true)
                                    qrDialog = true
                                },
                                running = running,
                                onToggleServer = toggleLobbyServer,
                                onClearFiles = { selectedFiles = emptyList() },
                                onOpenQueuedFiles = { showQueuedFilesSheet = true },
                                historyExpandedInSend = historyExpandedInSend,
                                historyEntries = historyEntries,
                                formatTimestamp = { timestamp ->
                                    java.text.SimpleDateFormat("dd MMM, HH:mm", java.util.Locale.getDefault())
                                        .format(java.util.Date(timestamp))
                                },
                                onBackHome = { navigator.switchTab(LobbyRoute.Home) },
                                onPickFiles = {
                                    if (selectorLocation !is BrowseLocation.SafTree) {
                                        selectorLocation = FileSelectorRepository.defaultLocalLocation()
                                    }
                                    showFileSelectorSheet = true
                                },
                                onRemoveFile = { index ->
                                    selectedFiles = selectedFiles.filterIndexed { i, _ -> i != index }
                                },
                                onSelectDevice = { device ->
                                    selectedDevice = device
                                    transferStatus = "Ready to send to ${device.name.removePrefix("LoBBY-")}"
                                },
                                onPairDevice = beginDevicePairing,
                                onStartTransfer = { target ->
                                    sending = true
                                    transferProgress = null
                                    transferStatus = "Requesting permission from ${target.name.removePrefix("LoBBY-")}…"
                                    val payloads = selectedFiles.map { TransferPayload(it.uri, it.name, it.mimeType, it.size) }
                                    transferOperation = NativeTransferClient(this@MainActivity).startTransfer(target, payloads, performanceTuning) { progress ->
                                        runOnUiThread {
                                            transferProgress = progress
                                            transferStatus = progress.status
                                            if (progress.finished) sending = false
                                        }
                                    }
                                    activeTransferOperation = transferOperation
                                },
                                onCancelTransfer = {
                                    transferOperation?.cancel()
                                    transferStatus = "Cancelling transfer…"
                                },
                                onOpenDeviceInBrowser = { target ->
                                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target.baseUrl))) }
                                    catch (_: Exception) { transferStatus = "No browser available to open this device" }
                                },
                                onToggleHistory = {
                                    val next = !historyExpandedInSend
                                    historyExpandedInSend = next
                                    if (next) {
                                        TransferHistoryStore.markAllSeen(this@MainActivity)
                                        hasUnseenHistory = false
                                    }
                                },
                                onClearHistory = {
                                    TransferHistoryStore.clear(this@MainActivity)
                                    historyEntries = emptyList()
                                    hasUnseenHistory = false
                                },
                                onSelectHistoryEntry = { entry -> selectedHistoryTransferId = entry.id },
                                onOpenHistoryEntry = { entry, share -> openHistoryEntry(entry, share) },
                                onDeleteHistoryEntry = { entry ->
                                    deleteHistoryEntry(entry)
                                    historyEntries = TransferHistoryStore.load(this@MainActivity)
                                },
                                thumbnailLoader = { item ->
                                    withContext(Dispatchers.IO) {
                                        FileSelectorRepository.loadThumbnail(
                                            this@MainActivity,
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
                            val trustedPeers = LobbyIdentity.trustedPeers(this@MainActivity)
                            SettingsScreen(
                                expandedSection = expandedSettingsSection,
                                onToggleSection = { section ->
                                    expandedSettingsSection = if (expandedSettingsSection == section) null else section
                                },
                                performanceProfile = performanceProfile,
                                performanceTuning = performanceTuning,
                                onSelectProfile = { preset ->
                                    performanceProfile = preset
                                    if (preset == TransferProfile.CUSTOM) {
                                        getSharedPreferences("lobby_performance", MODE_PRIVATE).edit().putString("profile", TransferProfile.CUSTOM.name).apply()
                                        performanceTuning = TransferPerformance.loadTuning(this@MainActivity)
                                    } else {
                                        performanceTuning = TransferTuning.preset(preset)
                                        TransferPerformance.save(this@MainActivity, preset, performanceTuning)
                                    }
                                },
                                onUpdateTuning = { tuned ->
                                    performanceTuning = tuned
                                    TransferPerformance.save(this@MainActivity, TransferProfile.CUSTOM, performanceTuning)
                                },
                                onToggleAdaptive = { enabled ->
                                    performanceTuning = performanceTuning.copy(adaptive = enabled)
                                    if (performanceProfile != TransferProfile.CUSTOM) performanceProfile = TransferProfile.CUSTOM
                                    TransferPerformance.save(this@MainActivity, performanceProfile, performanceTuning)
                                },
                                onToggleAutoBenchmark = { enabled ->
                                    performanceTuning = performanceTuning.copy(automaticBenchmark = enabled)
                                    if (performanceProfile != TransferProfile.CUSTOM) performanceProfile = TransferProfile.CUSTOM
                                    TransferPerformance.save(this@MainActivity, performanceProfile, performanceTuning)
                                },
                                nearbyDevices = nearbyDevices,
                                isTrustedDevice = { device ->
                                    device.deviceId?.let { LobbyIdentity.findTrustedPeer(this@MainActivity, it) != null } == true
                                },
                                benchmarkLoopback = benchmarkLoopback,
                                benchmarkDevice = benchmarkDevice,
                                benchmarkPayloadMiB = benchmarkPayloadMiB,
                                benchmarkFileName = benchmarkFile?.name,
                                benchmarkFileSize = benchmarkFile?.size,
                                benchmarkRunning = benchmarkRunning,
                                benchmarkStatus = benchmarkStatus,
                                latestBenchmarkHeadline = benchmarkPeer?.let { result ->
                                    "Best measured median: %.1f MB/s · %d connection(s) · %d parallel file(s)".format(
                                        result.bestMedianMBps,
                                        result.optimalConnections,
                                        result.optimalParallelFiles
                                    )
                                },
                                recentBenchmarkHeadlines = TransferPerformance.loadBenchmarks(this@MainActivity).takeLast(5).asReversed().map { result ->
                                    "${result.peerId.take(12)} · ${result.direction} · %.1f MB/s · %d workers".format(
                                        result.bestMedianMBps,
                                        result.optimalConnections
                                    )
                                },
                                onSelectBenchmarkLoopback = { benchmarkLoopback = true },
                                onSelectBenchmarkDevice = { peer ->
                                    benchmarkLoopback = false
                                    benchmarkDevice = peer
                                },
                                onSelectBenchmarkSizeMiB = { sizeMiB ->
                                    benchmarkFile = null
                                    benchmarkPayloadMiB = sizeMiB
                                },
                                onPickBenchmarkFile = { benchmarkFilePicker.launch(arrayOf("*/*")) },
                                onClearBenchmarkFile = { benchmarkFile = null },
                                onRunBenchmark = {
                                    benchmarkRunning = true
                                    benchmarkPeer = null
                                    benchmarkStatus = if (benchmarkLoopback) "Starting loopback benchmark…" else "Preparing network and receiver-storage tests…"
                                    benchmarkOperation = NativeTransferClient(this@MainActivity).runBenchmark(
                                        device = if (benchmarkLoopback) null else benchmarkDevice,
                                        tuningInput = performanceTuning,
                                        payloadSizeBytes = benchmarkPayloadMiB * 1024 * 1024,
                                        payloadFileUri = benchmarkFile?.uri,
                                        loopbackMode = benchmarkLoopback,
                                        onProgress = { message -> runOnUiThread { benchmarkStatus = message } },
                                        onFinished = { result, message -> runOnUiThread {
                                            benchmarkRunning = false
                                            benchmarkPeer = result
                                            benchmarkStatus = message
                                            if (result != null) {
                                                val tuned = performanceTuning.copy(
                                                    maxParallelFiles = result.optimalParallelFiles,
                                                    connectionsPerFile = (result.optimalConnections / result.optimalParallelFiles).coerceAtLeast(1),
                                                    maxConnections = result.optimalConnections,
                                                    chunkSizeMiB = result.chunkSizeMiB
                                                ).normalized()
                                                if (performanceProfile == TransferProfile.MAXIMUM_THROUGHPUT) {
                                                    performanceTuning = tuned
                                                    TransferPerformance.save(this@MainActivity, performanceProfile, performanceTuning)
                                                }
                                            }
                                        } }
                                    )
                                    activeBenchmarkOperation = benchmarkOperation
                                },
                                onCancelBenchmark = {
                                    benchmarkOperation?.cancel()
                                    benchmarkRunning = false
                                    benchmarkStatus = "Benchmark cancelled"
                                },
                                progressBarStyle = progressBarStyle,
                                onSelectProgressStyle = { option ->
                                    progressBarStyle = option
                                    prefs.edit().putString("progress_bar_style", option.name).apply()
                                },
                                receiveWithoutConfirmation = receiveWithoutConfirmation,
                                autoAcceptTrusted = autoAcceptTrusted,
                                trustedPeers = trustedPeers.map { TrustedPeerInfo(it.deviceId, it.name, it.publicKey, it.addedAt) },
                                onToggleReceiveWithoutConfirmation = { enabled ->
                                    receiveWithoutConfirmation = enabled
                                    securityPrefs.edit().putBoolean("receive_without_confirmation", enabled).apply()
                                },
                                onToggleAutoAcceptTrusted = { enabled ->
                                    autoAcceptTrusted = enabled
                                    securityPrefs.edit().putBoolean("auto_accept_trusted", enabled).apply()
                                },
                                onRenamePeer = { peer ->
                                    renamePeer = trustedPeers.firstOrNull { it.deviceId == peer.deviceId }
                                    renameDeviceName = peer.name
                                },
                                onRevokePeer = { peer ->
                                    LobbyIdentity.removeTrustedPeer(this@MainActivity, peer.deviceId)
                                    serverRevision++
                                },
                                onRevokeAllPeers = {
                                    LobbyIdentity.removeAllTrustedPeers(this@MainActivity)
                                    serverRevision++
                                },
                                running = running,
                                allFilesSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R,
                                allFilesMode = allFilesMode,
                                allFilesGranted = allFilesGranted,
                                allFilesPathDisplay = if (allFilesGranted) browserFolder.absolutePath else "All Files Access permission required",
                                safPathDisplay = shareUri?.lastPathSegment ?: "Choose a folder using Android's folder picker",
                                sharePath = sharePath,
                                hasCustomSite = siteUri != null,
                                sitePathDisplay = siteUri?.lastPathSegment ?: "No custom website selected",
                                webdavInterfaces = webdavInterfaces,
                                selectedWebdavInterface = selectedWebdavInterface,
                                onToggleAllFilesMode = { enabled ->
                                    allFilesMode = enabled
                                    prefs.edit()
                                        .putBoolean("all_files_mode", enabled)
                                        .putBoolean("user_prefers_saf", !enabled)
                                        .apply()
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                    if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !hasAllFilesAccess()) {
                                        try {
                                            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                                        } catch (_: Exception) {
                                            try {
                                                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                            } catch (_: Exception) {
                                                status = "All Files Access settings are unavailable. Use SAF instead."
                                            }
                                        }
                                    }
                                },
                                onManageAllFiles = {
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !hasAllFilesAccess()) {
                                        try {
                                            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                                        } catch (_: Exception) {
                                            try {
                                                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                            } catch (_: Exception) {
                                                status = "All Files Access settings are unavailable. Use SAF instead."
                                            }
                                        }
                                    } else if (hasAllFilesAccess()) {
                                        folderDialogTarget = "receiving"
                                        folderDialog = true
                                    } else {
                                        status = "Use SAF on Android versions below 11."
                                    }
                                },
                                onBrowseAllFilesFolder = { folderDialogTarget = "receiving"; folderDialog = true },
                                onChooseSafFolder = { sharedPicker.launch(shareUri) },
                                onSharePathChange = { sharePath = it },
                                onSelectWebdavInterface = { optionId ->
                                    selectedWebdavInterface = optionId
                                    WebdavInterfaces.saveSelectedInterface(this@MainActivity, optionId)
                                    server?.updateSelectedInterface(optionId)
                                },
                                onOpenWebviewPreview = { webviewDialog = true },
                                onChooseWebsiteFolder = { websitePicker.launch(siteUri) },
                                onBackHome = { navigator.switchTab(LobbyRoute.Home) },
                                onOpenHelp = { navigator.navigate(LobbyRoute.Help) },
                                onOpenAbout = { navigator.navigate(LobbyRoute.About) },
                                themeMode = themeMode,
                                dynamicColor = dynamicColor,
                                animationMode = animationMode,
                                feedbackSettings = feedbackSettings,
                                onSelectThemeMode = { mode ->
                                    themeMode = mode
                                    prefs.edit().putString("theme_mode", mode.name).apply()
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                },
                                onToggleDynamicColor = { enabled ->
                                    dynamicColor = enabled
                                    prefs.edit().putBoolean("dynamic_color", enabled).apply()
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                },
                                onSelectAnimationMode = { mode ->
                                    animationMode = mode
                                    prefs.edit().putString("animation_mode", mode.name).apply()
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                },
                                onUpdateFeedbackSettings = { updated ->
                                    feedbackSettings = updated
                                    prefs.edit()
                                        .putBoolean("sound_enabled", updated.soundEnabled)
                                        .putFloat("sound_volume", updated.soundVolume)
                                        .putBoolean("haptic_enabled", updated.hapticEnabled)
                                        .putString("haptic_intensity", updated.hapticIntensity.name)
                                        .putBoolean("sound_device_found", updated.soundDeviceFound)
                                        .putBoolean("sound_device_select", updated.soundDeviceSelect)
                                        .putBoolean("sound_connected", updated.soundConnected)
                                        .putBoolean("sound_send_start", updated.soundSendStart)
                                        .putBoolean("sound_incoming", updated.soundIncoming)
                                        .putBoolean("sound_receive_start", updated.soundReceiveStart)
                                        .putBoolean("sound_complete", updated.soundComplete)
                                        .putBoolean("sound_error", updated.soundError)
                                        .putBoolean("sound_touch", updated.soundTouch)
                                        .putBoolean("haptic_taps", updated.hapticTaps)
                                        .putBoolean("haptic_device_select", updated.hapticDeviceSelect)
                                        .putBoolean("haptic_connection", updated.hapticConnection)
                                        .putBoolean("haptic_complete", updated.hapticComplete)
                                        .putBoolean("haptic_errors", updated.hapticErrors)
                                        .apply()
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                },
                                motionOptions = motionOptions,
                                onUpdateMotionOptions = { updated ->
                                    motionOptions = updated
                                    prefs.edit()
                                        .putBoolean("fx_ambient", updated.fxAmbient)
                                        .putBoolean("fx_droplet", updated.fxDroplet)
                                        .putBoolean("fx_theme_reveal", updated.fxThemeReveal)
                                        .apply()
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                },
                                storageSpaceInfo = remember(allFilesMode, browserFolder.absolutePath) {
                                    runCatching {
                                        val target = if (allFilesMode) browserFolder else ConfigBackupStore.defaultShareFolder()
                                        val stat = android.os.StatFs(target.absolutePath)
                                        StorageSpaceInfo(
                                            freeBytes = stat.availableBytes,
                                            totalBytes = stat.totalBytes
                                        )
                                    }.getOrNull()
                                },
                                onToggleServer = {
                                    if (!running) try {
                                        if (allFilesMode && !allFilesGranted) throw IllegalStateException("Grant All Files Access before starting")
                                        if (allFilesMode && (!browserFolder.exists() || !browserFolder.isDirectory)) throw IllegalStateException("Selected folder is unavailable")
                                        prefs.edit().putString("share_path", sharePath)
                                            .putString("shared_uri", shareUri?.toString())
                                            .putString("website_uri", siteUri?.toString())
                                            .putBoolean("all_files_mode", allFilesMode)
                                            .putString("file_root", browserFolder.absolutePath)
                                            .apply()
                                        val serviceIntent = Intent(this@MainActivity, LobbyServerService::class.java)
                                        androidx.core.content.ContextCompat.startForegroundService(this@MainActivity, serviceIntent)
                                        url = lanIp()?.let { "http://$it:8765" }
                                        running = true
                                        status = "Starting LoBBY receiving service…"
                                    } catch (e: Exception) {
                                        status = "Start failed: ${e.message}"
                                    } else {
                                        stopService(Intent(this@MainActivity, LobbyServerService::class.java))
                                        running = false
                                        url = null
                                        status = "Server stopped"
                                    }
                                },
                                fileSelectorPersistenceEnabled = fileSelectorPersistenceEnabled,
                                onToggleFileSelectorPersistence = { enabled ->
                                    fileSelectorPersistenceEnabled = enabled
                                    prefs.edit().putBoolean("file_selector_persistence", enabled).apply()
                                },
                                onResetAppearanceAndFeedback = {
                                    themeMode = ThemeMode.DARK
                                    themePack = LobbyThemePack.OBSIDIAN
                                    activeThemeId = LobbyBuiltInThemes.ID_MATERIAL_3
                                    dynamicColor = false
                                    progressBarStyle = ProgressBarStyle.WORMY_LINE
                                    animationMode = AnimationMode.FULL
                                    matchRadarAccent = true
                                    motionOptions = MotionOptions()
                                    feedbackSettings = FeedbackSettings()
                                    prefs.edit()
                                        .remove("theme_mode")
                                        .remove("theme_pack")
                                        .remove("theme_id")
                                        .remove("dynamic_color")
                                        .remove("progress_bar_style")
                                        .remove("animation_mode")
                                        .remove("match_radar_accent")
                                        .remove("fx_ambient")
                                        .remove("fx_droplet")
                                        .remove("fx_theme_reveal")
                                        .remove("sound_enabled")
                                        .remove("sound_volume")
                                        .remove("haptic_enabled")
                                        .remove("haptic_intensity")
                                        .remove("sound_device_found")
                                        .remove("sound_device_select")
                                        .remove("sound_connected")
                                        .remove("sound_send_start")
                                        .remove("sound_incoming")
                                        .remove("sound_receive_start")
                                        .remove("sound_complete")
                                        .remove("sound_error")
                                        .remove("sound_touch")
                                        .remove("haptic_taps")
                                        .remove("haptic_device_select")
                                        .remove("haptic_connection")
                                        .remove("haptic_complete")
                                        .remove("haptic_errors")
                                        .apply()
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                    status = "Appearance, sound & haptic settings reset"
                                },
                                selectedCategory = (activeRoute as? LobbyRoute.SettingsCategory)?.id,
                                onSelectCategory = { cat ->
                                    if (cat == null) {
                                        if (!navigator.pop()) navigator.switchTab(LobbyRoute.Settings)
                                    } else {
                                        navigator.navigate(LobbyRoute.SettingsCategory(cat))
                                    }
                                },
                                webdavServeFolderDisplay = if (allFilesMode) {
                                    webdavFileRoot?.absolutePath ?: "Same as receiving folder (${browserFolder.name})"
                                } else {
                                    webdavUri?.lastPathSegment ?: "Same as receiving folder"
                                },
                                hasCustomWebdavServeFolder = if (allFilesMode) webdavFileRoot != null else webdavUri != null,
                                onChooseWebdavServeFolder = {
                                    if (allFilesMode) {
                                        folderDialogTarget = "webdav"
                                        folderDialog = true
                                    } else {
                                        webdavFolderPicker.launch(webdavUri ?: shareUri)
                                    }
                                },
                                onResetWebdavServeFolder = {
                                    if (allFilesMode) {
                                        webdavFileRoot = null
                                        prefs.edit().remove("webdav_file_root").apply()
                                    } else {
                                        webdavUri = null
                                        prefs.edit().remove("webdav_uri").apply()
                                    }
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                    status = "WebDAV folder reset to receiving folder"
                                },
                                radarStyle = radarStyle,
                                onSelectRadarStyle = { style ->
                                    radarStyle = style
                                    prefs.edit().putString("radar_style", style.name).apply()
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                },
                                circuitFlashSettings = circuitFlashSettings,
                                onUpdateCircuitFlashSettings = { updated ->
                                    circuitFlashSettings = updated
                                    prefs.edit().putString("circuit_flash_settings", updated.serialize()).apply()
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                },
                                matchRadarAccent = matchRadarAccent,
                                onToggleMatchRadarAccent = { enabled ->
                                    matchRadarAccent = enabled
                                    prefs.edit().putBoolean("match_radar_accent", enabled).apply()
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                },
                                localWifiCapability = localWifiCapability,
                                autoAdaptWifiLink = autoAdaptWifiLink,
                                onToggleAutoAdaptWifiLink = { enabled ->
                                    autoAdaptWifiLink = enabled
                                    prefs.edit().putBoolean("auto_adapt_wifi_link", enabled).apply()
                                    localWifiCapability = WifiCapabilityProbe.probeLocal(this@MainActivity)
                                },
                                onOpenHotspotSettings = {
                                    WifiCapabilityProbe.openHotspotSettings(this@MainActivity)
                                },
                                transportMode = transportMode,
                                onSelectTransportMode = { selectTransportMode(it) },
                                webdavEnabled = webdavEnabled,
                                onToggleWebdav = { setWebdavEnabled(it) },
                                themePack = themePack,
                                onSelectThemePack = { pack ->
                                    themePack = pack
                                    activeThemeId = pack.id
                                    prefs.edit()
                                        .putString("theme_pack", pack.name)
                                        .putString("theme_id", pack.id)
                                        .apply()
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                },
                                availableThemes = LobbyThemeRegistry.allThemes(customThemes),
                                activeThemeId = activeThemeId,
                                onSelectTheme = { def ->
                                    activeThemeId = def.id
                                    themePack = if (def.family == LobbyDesignFamily.APPLE_GLASS) LobbyThemePack.IOS_GLASS else LobbyThemePack.OBSIDIAN
                                    prefs.edit()
                                        .putString("theme_id", def.id)
                                        .putString("theme_pack", themePack.name)
                                        .apply()
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                },
                                onImportCustomTheme = { imported ->
                                    val deduplicated = customThemes.filterNot { it.id == imported.id } + imported
                                    customThemes = deduplicated
                                    activeThemeId = imported.id
                                    prefs.edit()
                                        .putString("custom_themes", ThemeTokenImporter.serializeCustomThemes(deduplicated))
                                        .putString("theme_id", imported.id)
                                        .apply()
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                    status = "Imported theme: ${imported.name}"
                                },
                                onImportCustomThemes = { batch ->
                                    val selected = batch.firstOrNull()
                                    if (selected != null) {
                                        val incomingIds = batch.mapTo(hashSetOf()) { it.id }
                                        val deduplicated = customThemes.filterNot { it.id in incomingIds } + batch
                                        customThemes = deduplicated
                                        activeThemeId = selected.id
                                        prefs.edit()
                                            .putString("custom_themes", ThemeTokenImporter.serializeCustomThemes(deduplicated))
                                            .putString("theme_id", selected.id)
                                            .apply()
                                        ConfigBackupStore.saveSnapshot(this@MainActivity)
                                        status = "Imported ${batch.size} themes (active: ${selected.name})"
                                    }
                                },
                                onDeleteCustomTheme = { removeId ->
                                    val updatedList = customThemes.filterNot { it.id == removeId }
                                    customThemes = updatedList
                                    if (activeThemeId == removeId) {
                                        activeThemeId = LobbyBuiltInThemes.ID_MATERIAL_3
                                    }
                                    prefs.edit()
                                        .putString("custom_themes", ThemeTokenImporter.serializeCustomThemes(updatedList))
                                        .putString("theme_id", activeThemeId)
                                        .apply()
                                    ConfigBackupStore.saveSnapshot(this@MainActivity)
                                },
                                onCopyThemeJson = { jsonText ->
                                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("LoBBY W3C Design Tokens", jsonText))
                                    status = "W3C Design Tokens JSON copied"
                                },
                                onPickThemeFile = {
                                    themeFilePicker.launch(arrayOf("application/json", "text/*", "*/*"))
                                },
                                pendingThemeImportText = pendingThemeImportText,
                                onConsumePendingThemeImportText = {
                                    pendingThemeImportText = null
                                },
                                brandConfig = brandConfig,
                                onUpdateBrandConfig = { updated ->
                                    brandConfig = updated
                                    prefs.edit().putString("brand_config", updated.serialize()).apply()
                                },
                                customLogoBitmap = customLogoBitmap,
                                onPickCustomLogo = {
                                    customLogoPicker.launch(arrayOf("image/*"))
                                },
                                onClearCustomLogo = {
                                    clearCustomLogo()
                                    customLogoBitmap = null
                                    if (brandConfig.logoStyle == LobbyLogoStyle.CUSTOM_IMAGE) {
                                        val reverted = brandConfig.withLogoStyle(LobbyLogoStyle.DITHERED)
                                        brandConfig = reverted
                                        prefs.edit().putString("brand_config", reverted.serialize()).apply()
                                    }
                                },
                                onSelectLauncherIcon = { icon ->
                                    applyLauncherIcon(icon)
                                },
                                onLaunchSplashPreview = {
                                    splashPlayTrigger++
                                    showSplashOverlay = true
                                },
                                onOpenUrl = { targetUrl ->
                                    try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl))) }
                                    catch (_: Exception) { }
                                },
                                loopbackRunning = loopbackState.running,
                                loopbackCopied = loopbackCopied,
                                loopbackSteps = loopbackState.steps,
                                onRunLoopback = {
                                    loopbackCopied = false
                                    LoopbackSelfTest.run(this@MainActivity) { loopbackState = it }
                                },
                                onCopyLoopbackLogs = {
                                    val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    clipboard.setPrimaryClip(ClipData.newPlainText("LoBBY loopback logs", loopbackState.steps.joinToString("\n")))
                                    loopbackCopied = true
                                },
                                localProfile = localProfile,
                                localPlatform = localPlatform,
                                defaultDeviceName = defaultProfileName,
                                onUpdateProfile = { updated ->
                                    localProfile = updated
                                    prefs.edit()
                                        .putString("profile_display_name", updated.displayName)
                                        .putString("profile_avatar_id", updated.avatarId)
                                        .putString("profile_avatar_color", updated.avatarColorId)
                                        .apply()
                                    if (running) {
                                        LobbyServerService.activeDiscovery?.advertise(
                                            8765,
                                            "LoBBY-${updated.displayName}",
                                            sharePath,
                                            LobbyIdentity.get(this@MainActivity).deviceId
                                        )
                                    }
                                    status = "Profile saved: ${updated.displayName}"
                                },
                                onTriggerTestNotification = { mode ->
                                    when (mode) {
                                        "single" -> LobbyNotifications.show(
                                            context = this@MainActivity,
                                            id = 9101,
                                            title = "Incoming LoBBY transfer",
                                            text = "Pixel 9: release-build.apk · 32.5 MB",
                                            openInbox = false,
                                            previewCandidates = listOf(
                                                LobbyNotifications.PreviewCandidate("", "release-build.apk", "application/vnd.android.package-archive", 34_078_720L)
                                            )
                                        )
                                        "media" -> {
                                            val bmp = Bitmap.createBitmap(512, 320, Bitmap.Config.ARGB_8888).apply {
                                                val c = android.graphics.Canvas(this)
                                                val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                                                p.shader = android.graphics.LinearGradient(
                                                    0f, 0f, 512f, 320f,
                                                    intArrayOf(0xFF1E1B4B.toInt(), 0xFF38BDF8.toInt(), 0xFF34D399.toInt()),
                                                    null,
                                                    android.graphics.Shader.TileMode.CLAMP
                                                )
                                                c.drawRect(0f, 0f, 512f, 320f, p)
                                                p.shader = null
                                                p.color = 0x55FFFFFF
                                                c.drawCircle(380f, 110f, 70f, p)
                                            }
                                            LobbyNotifications.show(
                                                context = this@MainActivity,
                                                id = 9102,
                                                title = "LoBBY transfer complete",
                                                text = "Received vacation-sunset.jpg from Pixel 9",
                                                openInbox = true,
                                                previewCandidates = listOf(
                                                    LobbyNotifications.PreviewCandidate("", "vacation-sunset.jpg", "image/jpeg", 4_820_000L)
                                                ),
                                                overridePreviewBitmap = bmp
                                            )
                                        }
                                        else -> LobbyNotifications.show(
                                            context = this@MainActivity,
                                            id = 9103,
                                            title = "Incoming LoBBY transfer",
                                            text = "Pixel 9: 3 file(s) · 56.5 MB",
                                            openInbox = false,
                                            previewCandidates = listOf(
                                                LobbyNotifications.PreviewCandidate("", "IMG_4821.jpg", "image/jpeg", 6_400_000L),
                                                LobbyNotifications.PreviewCandidate("", "demo-reel.mp4", "video/mp4", 48_000_000L),
                                                LobbyNotifications.PreviewCandidate("", "notes.pdf", "application/pdf", 2_100_000L)
                                            )
                                        )
                                    }
                                },
                                onLaunchOnboarding = {
                                    showFirstLaunchGuide = true
                                },
                                developerOptionsEnabled = developerOptionsEnabled,
                                onToggleDeveloperOptions = { enabled ->
                                    developerOptionsEnabled = enabled
                                    prefs.edit().putBoolean("developer_options_enabled", enabled).apply()
                                }
                            )
                        }
                        }
                    } else if (currentPage == "inbox") {
                        HistoryScreen(
                            entries = historyEntries,
                            formatTimestamp = { timestamp ->
                                java.text.SimpleDateFormat("dd MMM, HH:mm", java.util.Locale.getDefault())
                                    .format(java.util.Date(timestamp))
                            },
                            onBack = { if (!navigator.pop()) navigator.switchTab(LobbyRoute.Home) },
                            onOpenEntry = { entry, share -> openHistoryEntry(entry, share) },
                            onDeleteEntry = { entry ->
                                deleteHistoryEntry(entry)
                                historyEntries = TransferHistoryStore.load(this@MainActivity)
                            },
                            onClearAll = {
                                TransferHistoryStore.clear(this@MainActivity)
                                historyEntries = emptyList()
                                hasUnseenHistory = false
                            },
                            listState = historyListState
                        )
                    } else {
                        SharedInfoPage(
                            page = currentPage,
                            onBackToSettings = { navigator.switchTab(LobbyRoute.Settings) },
                            onOpenUrl = { url ->
                                try {
                                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                } catch (_: Exception) {
                                }
                            },
                            loopbackRunning = loopbackState.running,
                            loopbackCopied = loopbackCopied,
                            loopbackSteps = loopbackState.steps,
                            onRunLoopback = {
                                loopbackCopied = false
                                LoopbackSelfTest.run(this@MainActivity) { loopbackState = it }
                            },
                            onCopyLoopbackLogs = {
                                val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("LoBBY loopback logs", loopbackState.steps.joinToString("\n")))
                                loopbackCopied = true
                            },
                            brandConfig = brandConfig,
                            customLogoBitmap = customLogoBitmap,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    }

                    ExpressiveNavBar(
                        currentPage = page,
                        inboxBadgeCount = historyEntries.count { it.status == "completed" },
                        onSelect = { selected ->
                            if (selected == "inbox") historyEntries = TransferHistoryStore.load(this@MainActivity)
                            navigator.navigateLegacy(selected)
                        },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )

                    if (folderDialog) {
                        val entries = remember(browserFolder) { browserFolder.listFiles()?.filter { it.isDirectory && it.canRead() }?.sortedBy { it.name.lowercase() } ?: emptyList() }
                        LobbyDialog(
                            onDismissRequest = { folderDialog = false },
                            title = { Text(if (folderDialogTarget == "webdav") "Choose WebDAV serve folder" else "Choose shared folder") },
                            text = {
                                Column(Modifier.heightIn(max = 420.dp)) {
                                    Text(browserFolder.absolutePath, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = { browserFolder.parentFile?.let { browserFolder = it } }) { Text("Up") }
                                        TextButton(onClick = {
                                            if (folderDialogTarget == "webdav") {
                                                webdavFileRoot = browserFolder
                                                prefs.edit().putString("webdav_file_root", browserFolder.absolutePath).apply()
                                                ConfigBackupStore.saveSnapshot(this@MainActivity)
                                                folderDialog = false
                                                status = "WebDAV serve folder selected"
                                            } else {
                                                prefs.edit().putString("file_root", browserFolder.absolutePath).putBoolean("all_files_mode", true).apply()
                                                ConfigBackupStore.saveSnapshot(this@MainActivity)
                                                allFilesMode = true; shareUri = null; folderDialog = false; status = "Shared folder selected"
                                            }
                                        }) { Text("Select this folder") }
                                    }
                                    androidx.compose.foundation.lazy.LazyColumn {
                                        items(entries.size) { index ->
                                            val entry = entries[index]
                                            Text("📁  ${entry.name}", Modifier.fillMaxWidth().clickable { browserFolder = entry }.padding(vertical = 10.dp))
                                        }
                                    }
                                }
                            },
                            confirmButton = { TextButton(onClick = { folderDialog = false }) { Text("Done") } }
                        )
                    }
                    if (pairingCode != null) {
                        LobbyDialog(
                            onDismissRequest = {
                                if (!pairingSucceeded) pairingOperation?.cancel()
                                pairingCode = null
                                pairingSucceeded = false
                            },
                            title = { Text(if (pairingSucceeded) "Device paired ✓" else "Verify device pairing") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (pairingSucceeded) {
                                        Text(
                                            "$pairingDeviceName is now paired and saved as a trusted device.",
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            pairingStatus,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp
                                        )
                                    } else {
                                        Text("${pairingDeviceName} is requesting a trusted pairing.")
                                        Text(pairingCode!!, color = MaterialTheme.colorScheme.primary, fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = 5.sp)
                                        Text("The receiving device must show exactly the same six-digit code. Accept on that device only after comparing the codes.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                        Text(pairingStatus, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                    }
                                }
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    pairingCode = null
                                    pairingSucceeded = false
                                }) { Text(if (pairingSucceeded) "Done" else "Close") }
                            },
                            dismissButton = if (pairingSucceeded) null else ({
                                TextButton(onClick = {
                                    pairingOperation?.cancel()
                                    pairingCode = null
                                    pairingSucceeded = false
                                    pairingStatus = "Pairing cancelled"
                                }) { Text("Cancel pairing") }
                            })
                        )
                    }
                    selectedHistoryTransferId?.let { transferId ->
                        val transferEntries = historyEntries.filter { it.id == transferId }
                        if (transferEntries.isNotEmpty()) {
                            ModalBottomSheet(
                                onDismissRequest = { selectedHistoryTransferId = null },
                                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Column(
                                    Modifier.padding(start = 24.dp, end = 24.dp, bottom = 32.dp).heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Text("Transfer details", fontWeight = FontWeight.Bold, fontSize = 20.sp, color = MaterialTheme.colorScheme.onSurface)
                                    Text("${transferEntries.first().sender} · ${formatFileSize(transferEntries.sumOf { it.size.coerceAtLeast(0L) })} · ${transferEntries.size} file(s)", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                    transferEntries.forEach { entry ->
                                        BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainer, cornerRadius = 18.dp, border = null, modifier = Modifier.fillMaxWidth()) {
                                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                                Text(entry.name, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                                Text("${entry.status.uppercase()} · ${formatFileSize(entry.size)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    if (entry.status == "completed" && entry.uri.isNotBlank()) {
                                                        OutlinedButton(onClick = { openHistoryEntry(entry, false) }, modifier = Modifier.weight(1f), shape = CircleShape) { Text("Open") }
                                                        OutlinedButton(onClick = { openHistoryEntry(entry, true) }, modifier = Modifier.weight(1f), shape = CircleShape) { Text("Share") }
                                                    }
                                                    OutlinedButton(
                                                        onClick = {
                                                            deleteHistoryEntry(entry)
                                                            historyEntries = TransferHistoryStore.load(this@MainActivity)
                                                        },
                                                        modifier = Modifier.weight(1f),
                                                        shape = CircleShape,
                                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                                                    ) { Text("Delete") }
                                                }
                                            }
                                        }
                                    }
                                    OutlinedButton(onClick = { selectedHistoryTransferId = null }, modifier = Modifier.fillMaxWidth(), shape = CircleShape) { Text("Close") }
                                }
                            }
                        }
                    }
                    renamePeer?.let { peer ->
                        LobbyDialog(
                            onDismissRequest = { renamePeer = null },
                            title = { Text("Rename trusted device") },
                            text = {
                                LobbyTextField(
                                    value = renameDeviceName,
                                    onValueChange = { renameDeviceName = it.take(48) },
                                    singleLine = true,
                                    label = { Text("Device name") }
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    LobbyIdentity.renameTrustedPeer(this@MainActivity, peer.deviceId, renameDeviceName)
                                    renamePeer = null
                                    serverRevision++
                                }) { Text("Save") }
                            },
                            dismissButton = { TextButton(onClick = { renamePeer = null }) { Text("Cancel") } }
                        )
                    }
                    if (webviewDialog) {
                        val targetUrl = if (running) {
                            "http://127.0.0.1:8765/"
                        } else {
                            "file:///android_asset/webdav/$selectedWebdavInterface/index.html"
                        }
                        Dialog(
                            onDismissRequest = { webviewDialog = false },
                            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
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
                                            Text("WebDAV UI · $selectedWebdavInterface", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MaterialTheme.colorScheme.onSurface)
                                            Text(if (running) "Connected to local server" else "Offline asset preview", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                        TextButton(onClick = { webviewDialog = false }) { Text("Close") }
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                    androidx.compose.ui.viewinterop.AndroidView(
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
                    if (qrDialog && url != null) {
                        val bitmap = remember(url) { createQrBitmap(url!!) }
                        ModalBottomSheet(
                            onDismissRequest = { qrDialog = false },
                            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Text("Browser connection QR", fontWeight = FontWeight.Bold, fontSize = 20.sp)
                                Surface(shape = RoundedCornerShape(22.dp), color = Color.White, tonalElevation = 2.dp) {
                                    Image(bitmap.asImageBitmap(), contentDescription = "QR code for ${url}", modifier = Modifier.padding(14.dp).size(220.dp))
                                }
                                Text(url!!, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center, fontSize = 13.sp)
                                Text("Connect the other device to the same Wi-Fi or manually created hotspot first. This QR opens the browser fallback, not a Wi-Fi join QR.", color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, fontSize = 12.sp)
                                OutlinedButton(onClick = { qrDialog = false }, modifier = Modifier.fillMaxWidth(), shape = CircleShape) { Text("Close") }
                            }
                        }
                    }

                    val pendingIncoming = incomingTransfers.firstOrNull { it.status == "pending" && it.id !in dismissedIncomingIds }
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
                            onAccept = {
                                val result = server?.decideTransferLocally(pendingIncoming.id, true) ?: "expired"
                                status = if (result == "accepted") "Transfer accepted" else "Could not accept: $result"
                                serverRevision++
                            },
                            onDecline = {
                                server?.decideTransferLocally(pendingIncoming.id, false)
                                status = "Transfer declined"
                                serverRevision++
                            },
                            onDismiss = {
                                dismissedIncomingIds = dismissedIncomingIds + pendingIncoming.id
                            }
                        )
                    }
                    if (showExitConfirmDialog) {
                        LobbyDialog(
                            onDismissRequest = { showExitConfirmDialog = false },
                            title = { Text("Exit LoBBY?") },
                            text = {
                                Text(
                                    if (running) "LoBBY is currently active for receiving. Closing the app will exit the main window."
                                    else "Are you sure you want to exit LoBBY?"
                                )
                            },
                            confirmButton = {
                                TextButton(onClick = {
                                    showExitConfirmDialog = false
                                    finish()
                                }) { Text("Exit") }
                            },
                            dismissButton = {
                                TextButton(onClick = { showExitConfirmDialog = false }) { Text("Stay") }
                            }
                        )
                    }
                    if (storagePermissionDialog) {
                        val isApi30Plus = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R
                        LobbyDialog(
                            onDismissRequest = {
                                prefs.edit().putBoolean("storage_onboarding_shown", true).apply()
                                storagePermissionDialog = false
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
                                    prefs.edit().putBoolean("storage_onboarding_shown", true).apply()
                                    storagePermissionDialog = false
                                    if (isApi30Plus) {
                                        allFilesMode = true
                                        prefs.edit().putBoolean("all_files_mode", true).apply()
                                        try {
                                            startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                                        } catch (_: Exception) {
                                            try {
                                                startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                            } catch (_: Exception) {
                                                sharedPicker.launch(shareUri)
                                            }
                                        }
                                    } else {
                                        sharedPicker.launch(shareUri)
                                    }
                                }) {
                                    Text(if (isApi30Plus) "Grant All Files Access" else "Choose folder")
                                }
                            },
                            dismissButton = {
                                TextButton(onClick = {
                                    prefs.edit().putBoolean("storage_onboarding_shown", true).apply()
                                    storagePermissionDialog = false
                                    if (isApi30Plus) {
                                        allFilesMode = false
                                        prefs.edit().putBoolean("all_files_mode", false).apply()
                                        sharedPicker.launch(shareUri)
                                    }
                                }) {
                                    Text(if (isApi30Plus) "Use SAF instead" else "Later")
                                }
                            }
                        )
                    }
                    if (showFileSelectorSheet) {
                        val currentLoc = selectorLocation
                        val sheetHasAccess = when (currentLoc) {
                            is BrowseLocation.LocalFile -> hasLocalBrowseAccess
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
                            nodes = selectorListing.nodes,
                            breadcrumbs = selectorListing.breadcrumbs,
                            isSelected = { id -> id in selectorSelectedEntries },
                            totalSelectedCount = selectorSelectedEntries.size,
                            selectedCountProvider = { selectorSelectedEntries.size },
                            loading = selectorLoading,
                            confirming = selectorConfirming,
                            hasStorageAccess = sheetHasAccess,
                            viewStyle = selectorViewStyle,
                            onSelectViewStyle = { style ->
                                selectorViewStyle = style
                                prefs.edit().putString("file_selector_view_style", style.name).apply()
                            },
                            sortBy = selectorSortBy,
                            sortAscending = selectorSortAscending,
                            onChangeSort = { newSort, asc ->
                                selectorSortBy = newSort
                                selectorSortAscending = asc
                                prefs.edit()
                                    .putString("file_selector_sort_by", newSort.name)
                                    .putBoolean("file_selector_sort_asc", asc)
                                    .apply()
                            },
                            scrollMemory = if (fileSelectorPersistenceEnabled) selectorScrollMemory else mutableMapOf(),
                            bottomInsetDp = 24.dp,
                            thumbnailLoader = { node ->
                                withContext(Dispatchers.IO) {
                                    FileSelectorRepository.loadThumbnail(this@MainActivity, node)
                                }
                            },
                            savedSafRoots = savedSafRoots.map { FileSelectorBreadcrumb(it.uri.toString(), it.label) },
                            activeSafRootId = (currentLoc as? BrowseLocation.SafTree)?.rootUri?.toString(),
                            onOpenSafRoot = { crumb ->
                                val shortcut = savedSafRoots.firstOrNull { it.uri.toString() == crumb.id }
                                if (shortcut != null) {
                                    selectorLocation = BrowseLocation.SafTree(
                                        rootUri = shortcut.uri,
                                        currentDoc = shortcut.doc,
                                        trail = listOf(BrowseLocation.SafCrumb(shortcut.uri, shortcut.label, shortcut.doc))
                                    )
                                }
                            },
                            showAllFilesChip = isSafLocation,
                            canSelectCurrentFolder = currentFolderEntry != null,
                            isCurrentFolderSelected = currentFolderEntry != null && currentFolderEntry.id in selectorSelectedEntries,
                            onResetToAllFiles = {
                                selectorLocation = FileSelectorRepository.defaultLocalLocation()
                            },
                            onSelectCurrentFolder = {
                                val entry = currentFolderEntry ?: return@FileSelectorSheet
                                if (entry.id in selectorSelectedEntries) {
                                    selectorSelectedEntries.remove(entry.id)
                                } else {
                                    selectorSelectedEntries[entry.id] = entry
                                }
                            },
                            onNavigateBreadcrumb = { crumb ->
                                FileSelectorRepository.openBreadcrumb(selectorLocation, crumb.id)?.let {
                                    selectorLocation = it
                                }
                            },
                            onNavigateUp = {
                                FileSelectorRepository.navigateUp(selectorLocation)?.let {
                                    selectorLocation = it
                                }
                            },
                            onOpenFolder = { folderNode ->
                                val entry = selectorListing.entriesById[folderNode.id] ?: return@FileSelectorSheet
                                FileSelectorRepository.openChildFolder(selectorLocation, entry)?.let {
                                    selectorLocation = it
                                }
                            },
                            onToggleSelect = { node ->
                                val entry = selectorListing.entriesById[node.id] ?: return@FileSelectorSheet
                                if (node.id in selectorSelectedEntries) {
                                    selectorSelectedEntries.remove(node.id)
                                } else {
                                    selectorSelectedEntries[node.id] = entry
                                }
                            },
                            onSelectAllVisible = { visibleNodes ->
                                val visibleIds = visibleNodes.map { it.id }.toSet()
                                val allSelected = visibleNodes.isNotEmpty() && visibleIds.all { it in selectorSelectedEntries }
                                if (allSelected) {
                                    visibleIds.forEach { selectorSelectedEntries.remove(it) }
                                } else {
                                    visibleNodes.forEach { node ->
                                        selectorListing.entriesById[node.id]?.let { entry ->
                                            selectorSelectedEntries[node.id] = entry
                                        }
                                    }
                                }
                            },
                            onInvertVisibleSelection = { visibleNodes ->
                                visibleNodes.forEach { node ->
                                    if (node.id in selectorSelectedEntries) {
                                        selectorSelectedEntries.remove(node.id)
                                    } else {
                                        selectorListing.entriesById[node.id]?.let { entry ->
                                            selectorSelectedEntries[node.id] = entry
                                        }
                                    }
                                }
                            },
                            onSelectMatchingVisible = { matchingNodes ->
                                matchingNodes.forEach { node ->
                                    selectorListing.entriesById[node.id]?.let { entry ->
                                        selectorSelectedEntries[node.id] = entry
                                    }
                                }
                            },
                            onClearAll = { selectorSelectedEntries.clear() },
                            onAddFolder = { sendFolderPicker.launch(null) },
                            onOpenSystemPicker = { sendFilePicker.launch(arrayOf("*/*")) },
                            onRequestStorageAccess = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                    try {
                                        startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                                    } catch (_: Exception) {
                                        try {
                                            startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                        } catch (_: Exception) {
                                            sendFolderPicker.launch(null)
                                        }
                                    }
                                } else {
                                    sendFolderPicker.launch(null)
                                }
                            },
                            onConfirmSelection = {
                                if (selectorSelectedEntries.isEmpty() || selectorConfirming) return@FileSelectorSheet
                                selectorConfirming = true
                                val snapshot = selectorSelectedEntries.values.toList()
                                selectorScope.launch {
                                    val resolved = withContext(Dispatchers.IO) {
                                        FileSelectorRepository.expandSelectionToSharedItems(this@MainActivity, snapshot)
                                    }
                                    selectedFiles = (selectedFiles + resolved).distinctBy { it.uri.toString() }
                                    transferStatus = "${selectedFiles.size} file(s) ready"
                                    selectorConfirming = false
                                    selectorSelectedEntries.clear()
                                    showFileSelectorSheet = false
                                }
                            },
                            onDismissRequest = {
                                if (!selectorConfirming) showFileSelectorSheet = false
                            }
                        )
                    }
                    if (showQueuedFilesSheet && selectedFiles.isNotEmpty()) {
                        QueuedFilesPreviewSheet(
                            selectedFiles = selectedFiles.map { QueuedSendFileUi(it.name, it.size, it.mimeType) },
                            totalBytes = selectedFiles.sumOf { it.size.coerceAtLeast(0L) },
                            sending = sending,
                            onRemoveFile = { index ->
                                selectedFiles = selectedFiles.filterIndexed { i, _ -> i != index }
                                if (selectedFiles.isEmpty()) showQueuedFilesSheet = false
                            },
                            onClearFiles = {
                                selectedFiles = emptyList()
                                showQueuedFilesSheet = false
                            },
                            onDismissRequest = { showQueuedFilesSheet = false }
                        )
                    }
                    if (showFirstLaunchGuide) {
                        val storageGrantedNow = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                            allFilesGranted
                        } else {
                            shareUri != null
                        }
                        val guidePermissions = buildList {
                            add(
                                GuidePermissionItem(
                                    id = "storage",
                                    title = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) "All Files & Folder Access" else "Shared Folder Access",
                                    description = "Browse device folders directly in the file picker and save received files.",
                                    granted = storageGrantedNow,
                                    icon = com.adamglin.PhosphorIcons.Bold.FolderOpen,
                                    accent = MaterialTheme.colorScheme.primary,
                                    onRequest = {
                                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                            allFilesMode = true
                                            prefs.edit().putBoolean("all_files_mode", true).apply()
                                            try {
                                                startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName")))
                                            } catch (_: Exception) {
                                                try {
                                                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                                                } catch (_: Exception) {
                                                    sharedPicker.launch(shareUri)
                                                }
                                            }
                                        } else {
                                            sharedPicker.launch(shareUri)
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
                                        icon = com.adamglin.PhosphorIcons.Bold.Broadcast,
                                        accent = MaterialTheme.colorScheme.secondary,
                                        onRequest = {
                                            notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                        }
                                    )
                                )
                            }
                            add(
                                GuidePermissionItem(
                                    id = "wifi",
                                    title = "Nearby Wi-Fi Discovery",
                                    description = "Find nearby LoBBY devices over LAN and 5 GHz Wi-Fi Direct.",
                                    granted = nearbyWifiGranted,
                                    icon = com.adamglin.PhosphorIcons.Bold.WifiHigh,
                                    accent = MaterialTheme.colorScheme.tertiary,
                                    onRequest = {
                                        wifiPermLauncher.launch(wifiDiscoveryPermission)
                                    }
                                )
                            )
                        }
                        FirstLaunchGuideOverlay(
                            permissions = guidePermissions,
                            onFinish = {
                                prefs.edit()
                                    .putBoolean("first_launch_guide_done", true)
                                    .putBoolean("storage_onboarding_shown", true)
                                    .apply()
                                showFirstLaunchGuide = false
                            }
                        )
                    }
                    LobbySplashOverlay(
                        visible = showSplashOverlay,
                        config = brandConfig,
                        playTrigger = splashPlayTrigger,
                        onFinished = { showSplashOverlay = false },
                        customLogoBitmap = customLogoBitmap
                    )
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

    private fun readSharedItems(source: Intent?): List<SharedItem> {
        if (source == null) return emptyList()
        val uris = mutableListOf<Uri>()
        when (source.action) {
            Intent.ACTION_SEND -> {
                val streamUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    source.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    source.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                streamUri?.let(uris::add)
                source.data?.let(uris::add)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val streams = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    source.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    source.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                streams?.let(uris::addAll)
            }
        }
        source.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) clip.getItemAt(index).uri?.let(uris::add)
        }
        return uris.distinctBy { it.toString() }.map { describeSharedItem(it) }
    }

    private fun describeSharedItem(uri: Uri): SharedItem {
        var name = uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() } ?: "shared-file"
        var size = -1L
        try {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIndex >= 0) cursor.getString(nameIndex)?.takeIf { it.isNotBlank() }?.let { name = it }
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
        } catch (_: Exception) { }
        name = name.replace("/", "_").replace("\\", "_").takeUnless { it == "." || it == ".." }.orEmpty().ifBlank { "shared-file" }
        return SharedItem(uri, name, contentResolver.getType(uri) ?: "application/octet-stream", size)
    }

    /** Returns false below Android 11 without invoking an API unavailable on those versions. */
    private fun hasAllFilesAccess(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && Environment.isExternalStorageManager()
    }

    private fun openHistoryEntry(entry: TransferHistoryEntry, share: Boolean) {
        try {
            val storedUri = Uri.parse(entry.uri)
            val contentUri = if (storedUri.scheme == "file") {
                androidx.core.content.FileProvider.getUriForFile(
                    this,
                    "$packageName.fileprovider",
                    File(storedUri.path ?: throw IOException("File path is unavailable"))
                )
            } else storedUri
            val action = if (share) Intent.ACTION_SEND else Intent.ACTION_VIEW
            val intent = Intent(action).apply {
                if (share) {
                    type = entry.mimeType.ifBlank { "application/octet-stream" }
                    putExtra(Intent.EXTRA_STREAM, contentUri)
                } else {
                    setDataAndType(contentUri, entry.mimeType.ifBlank { "application/octet-stream" })
                }
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(if (share) Intent.createChooser(intent, "Share ${entry.name}") else intent)
        } catch (error: Exception) {
            android.widget.Toast.makeText(this, "Could not open file: ${error.message}", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    private fun deleteHistoryEntry(entry: TransferHistoryEntry): Boolean {
        try {
            if (entry.uri.isNotBlank()) {
                val parsed = Uri.parse(entry.uri)
                when (parsed.scheme) {
                    "file" -> parsed.path?.let { File(it).takeIf(File::exists)?.delete() }
                    "content" -> androidx.documentfile.provider.DocumentFile.fromSingleUri(this, parsed)?.delete()
                }
            }
        } catch (_: Exception) {
        }
        TransferHistoryStore.remove(this, entry.id, entry.name)
        return true
    }

    override fun onDestroy() {
        incomingShareHandler = null
        activeTransferOperation?.cancel()
        activePairingOperation?.cancel()
        activeBenchmarkOperation?.cancel()
        discovery.stop()
        super.onDestroy()
    }

    private fun lanIp(): String? {
        return try {
            val candidates = mutableListOf<Pair<String, String>>()
            val nets = NetworkInterface.getNetworkInterfaces()
            while (nets.hasMoreElements()) {
                val network = nets.nextElement()
                if (!network.isUp || network.isLoopback) continue
                val iface = network.name.lowercase()
                val addresses = network.inetAddresses
                while (addresses.hasMoreElements()) {
                    val address = addresses.nextElement()
                    val ip = address.hostAddress.orEmpty()
                    if (address is java.net.Inet4Address && !address.isLoopbackAddress && !ip.startsWith("169.254.")) {
                        candidates.add(iface to ip)
                    }
                }
            }
            candidates.firstOrNull { (iface, _) -> iface.startsWith("p2p") }?.second
                ?: candidates.firstOrNull { (iface, _) -> iface.startsWith("wlan") || iface.startsWith("ap") }?.second
                ?: candidates.firstOrNull()?.second
        } catch (_: Exception) {
            null
        }
    }

    private fun customLogoFile(): File = File(filesDir, "custom_lobby_logo.png")

    private fun loadCustomLogoBitmap(): ImageBitmap? = try {
        val f = customLogoFile()
        if (f.exists()) BitmapFactory.decodeFile(f.absolutePath)?.asImageBitmap() else null
    } catch (_: Exception) {
        null
    }

    private fun saveCustomLogoFromUri(uri: Uri): ImageBitmap? = try {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val maxDim = maxOf(boundsOpts.outWidth, boundsOpts.outHeight)
        var sample = 1
        while (maxDim / sample > 1024) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        val decoded = contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val targetMax = 512
        val longest = maxOf(decoded.width, decoded.height)
        val finalBitmap = if (longest > targetMax && longest > 0) {
            val ratio = targetMax.toFloat() / longest.toFloat()
            val w = (decoded.width * ratio).toInt().coerceAtLeast(1)
            val h = (decoded.height * ratio).toInt().coerceAtLeast(1)
            Bitmap.createScaledBitmap(decoded, w, h, true).also {
                if (it !== decoded) decoded.recycle()
            }
        } else {
            decoded
        }
        customLogoFile().outputStream().use { out ->
            finalBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        finalBitmap.asImageBitmap()
    } catch (_: Exception) {
        null
    }

    private fun clearCustomLogo() {
        try {
            val f = customLogoFile()
            if (f.exists()) f.delete()
        } catch (_: Exception) {
        }
    }

    private fun applyLauncherIcon(target: LobbyLauncherIcon) {
        try {
            val pm = packageManager
            pm.setComponentEnabledSetting(
                ComponentName(this, target.aliasClass),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            LobbyLauncherIcon.values().forEach { candidate ->
                if (candidate != target) {
                    pm.setComponentEnabledSetting(
                        ComponentName(this, candidate.aliasClass),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP
                    )
                }
            }
        } catch (_: Exception) {
        }
    }
}


private fun formatSpeed(bytesPerSecond: Double): String = app.localbridge.shared.formatSpeed(bytesPerSecond)

private fun formatDuration(seconds: Long): String = app.localbridge.shared.formatDuration(seconds)

private fun formatFileSize(size: Long): String = app.localbridge.shared.formatFileSize(size)

private fun createQrBitmap(value: String): Bitmap {
    val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 640, 640)
    val bitmap = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888)
    for (x in 0 until 640) for (y in 0 until 640) bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    return bitmap
}

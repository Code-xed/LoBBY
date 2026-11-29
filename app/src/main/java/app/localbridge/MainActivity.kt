package app.localbridge

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.os.Environment
import android.graphics.Bitmap
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.provider.OpenableColumns
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.adamglin.PhosphorIcons
import com.adamglin.phosphoricons.Bold
import com.adamglin.phosphoricons.Fill
import com.adamglin.phosphoricons.bold.Copy
import com.adamglin.phosphoricons.bold.File
import com.adamglin.phosphoricons.bold.Image
import com.adamglin.phosphoricons.bold.MusicNote
import com.adamglin.phosphoricons.bold.PaperPlaneTilt
import com.adamglin.phosphoricons.bold.QrCode
import com.adamglin.phosphoricons.bold.Trash
import com.adamglin.phosphoricons.bold.Tray
import com.adamglin.phosphoricons.bold.VideoCamera
import com.adamglin.phosphoricons.fill.Play
import com.adamglin.phosphoricons.fill.Stop
import java.io.File
import java.net.NetworkInterface
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.io.IOException

private data class SharedItem(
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
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val prefs = getSharedPreferences("localbridge", MODE_PRIVATE)
        discovery = LobbyDiscovery(this)
        LobbyNotifications.createChannel(this)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 901)
        }
        setContent {
            LobbyExpressiveTheme {
                var running by remember { mutableStateOf(LobbyServerService.activeServer != null) }
                var url by remember { mutableStateOf<String?>(null) }
                var status by remember { mutableStateOf("Ready when you are") }
                var shareUri by remember { mutableStateOf(prefs.getString("shared_uri", null)?.let(Uri::parse)) }
                var siteUri by remember { mutableStateOf(prefs.getString("website_uri", null)?.let(Uri::parse)) }
                var sharePath by remember { mutableStateOf(prefs.getString("share_path", "/files") ?: "/files") }
                var selectedFiles by remember { mutableStateOf(readSharedItems(intent)) }
                var selectedDevice by remember { mutableStateOf<LobbyDiscovery.Device?>(null) }
                var transferStatus by remember { mutableStateOf("") }
                var sending by remember { mutableStateOf(false) }
                var transferProgress by remember { mutableStateOf<TransferProgress?>(null) }
                var transferOperation by remember { mutableStateOf<TransferOperation?>(null) }
                var pairingOperation by remember { mutableStateOf<TransferOperation?>(null) }
                var pairingCode by remember { mutableStateOf<String?>(null) }
                var pairingDeviceName by remember { mutableStateOf("") }
                var pairingStatus by remember { mutableStateOf("") }
                var pairingInProgress by remember { mutableStateOf(false) }
                var incomingTransfers by remember { mutableStateOf<List<IncomingTransferInfo>>(emptyList()) }
                var pairingRequests by remember { mutableStateOf<List<org.json.JSONObject>>(emptyList()) }
                var historyEntries by remember { mutableStateOf(TransferHistoryStore.load(this@MainActivity)) }
                var hasUnseenHistory by remember { mutableStateOf(TransferHistoryStore.hasUnseen(this@MainActivity, historyEntries)) }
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
                var benchmarkStatus by remember { mutableStateOf("No benchmark run yet") }
                var benchmarkRunning by remember { mutableStateOf(false) }
                var benchmarkOperation by remember { mutableStateOf<TransferOperation?>(null) }
                var benchmarkPeer by remember { mutableStateOf<PairBenchmark?>(null) }
                var benchmarkDevice by remember { mutableStateOf<LobbyDiscovery.Device?>(null) }
                var renamePeer by remember { mutableStateOf<LobbyIdentity.TrustedPeer?>(null) }
                var renameDeviceName by remember { mutableStateOf("") }
                var page by remember {
                    mutableStateOf(when {
                        selectedFiles.isNotEmpty() -> "send"
                        intent.getBooleanExtra("lobby_open_inbox", false) -> "inbox"
                        else -> "home"
                    })
                }
                // All Files Access exists only on Android 11 (API 30) and newer.
                // Older versions use the Storage Access Framework (SAF).
                var allFilesMode by remember {
                    mutableStateOf(Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && prefs.getBoolean("all_files_mode", false))
                }
                var allFilesGranted by remember { mutableStateOf(hasAllFilesAccess()) }
                var folderDialog by remember { mutableStateOf(false) }
                var browserFolder by remember { mutableStateOf(File(prefs.getString("file_root", "/storage/emulated/0") ?: "/storage/emulated/0")) }
                var qrDialog by remember { mutableStateOf(false) }
                var nearbyDevices by remember { mutableStateOf<List<LobbyDiscovery.Device>>(emptyList()) }

                androidx.compose.runtime.DisposableEffect(Unit) {
                    incomingShareHandler = { incomingIntent ->
                        val incoming = readSharedItems(incomingIntent)
                        if (incoming.isNotEmpty()) {
                            selectedFiles = incoming
                            selectedDevice = null
                            transferStatus = "Files ready to send"
                            page = "send"
                        }
                        incomingIntent.getStringExtra("lobby_transfer_id")?.let { selectedHistoryTransferId = it }
                        if (incomingIntent.hasExtra("lobby_open_inbox")) {
                            if (incomingIntent.getBooleanExtra("lobby_open_inbox", false)) {
                                historyEntries = TransferHistoryStore.load(this@MainActivity)
                        hasUnseenHistory = if (page == "inbox") {
                            TransferHistoryStore.markAllSeen(this@MainActivity)
                            false
                        } else {
                            TransferHistoryStore.hasUnseen(this@MainActivity, historyEntries)
                        }
                                page = "inbox"
                            } else if (incoming.isEmpty()) {
                                page = "home"
                            }
                        }
                    }
                    onDispose { incomingShareHandler = null }
                }

                androidx.compose.runtime.LaunchedEffect(running, page, serverRevision) {
                    while (running) {
                        val activeServer = this@MainActivity.server
                        incomingTransfers = activeServer?.pendingTransfers().orEmpty()
                        pairingRequests = activeServer?.pendingPairRequests().orEmpty()
                        historyEntries = TransferHistoryStore.load(this@MainActivity)
                        hasUnseenHistory = if (page == "inbox") {
                            TransferHistoryStore.markAllSeen(this@MainActivity)
                            false
                        } else {
                            TransferHistoryStore.hasUnseen(this@MainActivity, historyEntries)
                        }
                        kotlinx.coroutines.delay(250)
                    }
                }

                androidx.compose.runtime.LaunchedEffect(selectedHistoryTransferId, historyEntries) {
                    if (selectedHistoryTransferId != null && historyEntries.any { it.id == selectedHistoryTransferId }) {
                        page = "inbox"
                    }
                }

                androidx.compose.runtime.DisposableEffect(page) {
                    if (page == "home" || page == "send" || page == "settings") {
                        discovery.startDiscovery { devices ->
                            val ownDeviceId = try { LobbyIdentity.get(this@MainActivity).deviceId } catch (_: Exception) { null }
                            runOnUiThread { nearbyDevices = devices.filterNot { ownDeviceId != null && it.deviceId == ownDeviceId } }
                        }
                    }
                    onDispose { discovery.stopDiscovery() }
                }

                androidx.compose.runtime.DisposableEffect(this@MainActivity) {
                    LobbyServerService.uiListener = { runOnUiThread { serverRevision++ } }
                    val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                        if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                            allFilesGranted = hasAllFilesAccess()
                            historyEntries = TransferHistoryStore.load(this@MainActivity)
                        hasUnseenHistory = if (page == "inbox") {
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
                        status = "Shared folder updated"
                    }
                }
                val sendFilePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
                    if (uris.isNotEmpty()) {
                        uris.forEach { uri ->
                            try { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) } catch (_: Exception) { }
                        }
                        selectedFiles = (selectedFiles + uris.map { describeSharedItem(it) }).distinctBy { it.uri.toString() }
                        transferStatus = "${selectedFiles.size} file(s) ready"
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

                Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
                    AnimatedContent(
                        targetState = page,
                        transitionSpec = {
                            (fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                                slideInVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) { it / 24 })
                                .togetherWith(fadeOut(spring(stiffness = Spring.StiffnessMedium)))
                        },
                        label = "pageTransition"
                    ) { currentPage ->
                    if (currentPage == "home" || currentPage == "settings" || currentPage == "send" || currentPage == "inbox") {
                    Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 136.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
                        if (currentPage == "home") {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column {
                                Text("LoBBY", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1.2).sp, color = MaterialTheme.colorScheme.onBackground)
                                Text("Fast local-network sharing", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                            }
                            StatusPill(active = running, activeText = "LIVE", idleText = "IDLE")
                        }

                        AnimatedVisibility(
                            visible = pairingRequests.isNotEmpty(),
                            enter = expandVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                            exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut()
                        ) {
                            BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("PAIRING REQUESTS", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                    pairingRequests.forEach { request ->
                                        Text(request.optString("name", "LoBBY device"), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                        Text("Verification code: ${request.optString("code")} · Compare this code with the sender before accepting.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Button(onClick = {
                                                val result = server?.decidePairingLocally(request.optString("nonce"), true) ?: "expired"
                                                status = if (result == "accepted") "Device paired successfully" else "Pairing failed: $result"
                                                serverRevision++
                                            }, modifier = Modifier.weight(1f), shape = CircleShape) { Text("Accept & trust") }
                                            OutlinedButton(onClick = {
                                                server?.decidePairingLocally(request.optString("nonce"), false)
                                                serverRevision++
                                            }, modifier = Modifier.weight(1f), shape = CircleShape) { Text("Decline") }
                                        }
                                        if (request != pairingRequests.last()) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                    }
                                }
                            }
                        }

                        AnimatedVisibility(
                            visible = incomingTransfers.isNotEmpty(),
                            enter = expandVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                            exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut()
                        ) {
                            BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("INCOMING TRANSFERS", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                    incomingTransfers.forEach { request ->
                                        Text(request.senderName, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                        Text(request.files.joinToString(" · ") { it.name }, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp, maxLines = 3)
                                        Text("${request.files.size} file(s) · ${formatFileSize(request.totalBytes)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                        if (request.status == "pending") {
                                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Button(onClick = {
                                                    val result = server?.decideTransferLocally(request.id, true) ?: "expired"
                                                    status = if (result == "accepted") "Transfer accepted" else "Could not accept: $result"
                                                    serverRevision++
                                                }, modifier = Modifier.weight(1f), shape = CircleShape) { Text("Accept") }
                                                OutlinedButton(onClick = {
                                                    server?.decideTransferLocally(request.id, false)
                                                    status = "Transfer declined"
                                                    serverRevision++
                                                }, modifier = Modifier.weight(1f), shape = CircleShape) { Text("Decline") }
                                            }
                                        } else {
                                            val receivedFraction = if (request.totalBytes > 0L) (request.receivedBytes.toFloat() / request.totalBytes).coerceIn(0f, 1f) else 0f
                                            Text("${request.status.replaceFirstChar { it.uppercase() }} · ${formatFileSize(request.receivedBytes)} / ${formatFileSize(request.totalBytes)}", color = MaterialTheme.colorScheme.primary, fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                            ExpressiveProgressBar(progress = receivedFraction, style = progressBarStyle)
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text(formatSpeed(request.speedBytesPerSecond), color = MaterialTheme.colorScheme.primary, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                                Text(request.etaSeconds?.let { "${formatDuration(it)} left" } ?: "Calculating ETA…", color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                            }
                                            request.files.forEachIndexed { fileIndex, file ->
                                                val fileReceived = request.fileReceivedBytes.getOrNull(fileIndex) ?: 0L
                                                val fileFraction = if (file.size > 0L) (fileReceived.toFloat() / file.size).coerceIn(0f, 1f) else if (request.status == "receiving") 0f else 1f
                                                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                        Text(file.name, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = ManropeFamily, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, modifier = Modifier.weight(1f))
                                                        Text("${(fileFraction * 100).toInt()}% · ${formatFileSize(fileReceived)} / ${formatFileSize(file.size)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMonoFamily, fontSize = 10.sp, fontWeight = FontWeight.Medium)
                                                    }
                                                    ExpressiveProgressBar(progress = fileFraction, style = progressBarStyle)
                                                }
                                            }
                                        }
                                        if (request != incomingTransfers.last()) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                    }
                                }
                            }
                        }

                        BouncyCard(
                            shape = RoundedCornerShape(28.dp),
                            containerColor = if (running) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                SectionLabel("RECEIVE ON THIS DEVICE")
                                Text(if (running) "Ready to catch files" else "Turn on LoBBY to receive", fontSize = 23.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                                Text(if (running) "Discoverable on your local network for nearby LoBBY devices and browsers." else "Make this device discoverable on your local network so nearby devices can send files here.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                if (url != null) {
                                    Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(16.dp)) {
                                        Text(url!!, modifier = Modifier.fillMaxWidth().clickable {
                                            try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) { status = "No browser available to open the link" }
                                        }.padding(13.dp), color = MaterialTheme.colorScheme.primary, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Normal, textDecoration = TextDecoration.Underline)
                                    }
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(onClick = { qrDialog = true }, modifier = Modifier.weight(1f), shape = CircleShape) {
                                            Icon(PhosphorIcons.Bold.QrCode, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("QR code")
                                        }
                                        OutlinedButton(onClick = {
                                            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            clipboard.setPrimaryClip(ClipData.newPlainText("LoBBY address", url))
                                            status = "Address copied"
                                        }, modifier = Modifier.weight(1f), shape = CircleShape) {
                                            Icon(PhosphorIcons.Bold.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Copy link")
                                        }
                                    }
                                }
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    ReactiveIconPill(
                                        label = if (running) "Turn off" else "Turn on",
                                        icon = if (running) PhosphorIcons.Fill.Stop else PhosphorIcons.Fill.Play,
                                        onClick = {
                                            if (!running) try {
                                                if (allFilesMode && !allFilesGranted) throw IllegalStateException("Grant All Files Access before starting")
                                                if (allFilesMode && (!browserFolder.exists() || !browserFolder.isDirectory)) throw IllegalStateException("Selected folder is unavailable")
                                                prefs.edit().putString("share_path", sharePath).apply()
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
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(
                                        onClick = { page = "send" },
                                        modifier = Modifier.weight(1f).heightIn(min = 48.dp),
                                        shape = CircleShape,
                                        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.8f)),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        )
                                    ) {
                                        Icon(PhosphorIcons.Bold.PaperPlaneTilt, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(7.dp))
                                        Text("Send files", fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    }
                                }
                                Text(status, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            }
                        }

                        }

                        if (currentPage == "home") {
                            BouncyCard(modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        SectionLabel("NEARBY DEVICES")
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                        ) {
                                            Row(
                                                Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                                            ) {
                                                ExpressiveBeacon(active = true)
                                                Text("Scanning", color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                            }
                                        }
                                    }
                                    if (nearbyDevices.isEmpty()) {
                                        Text("No nearby LoBBY devices yet. Turn on LoBBY on the other device and keep both devices on the same Wi-Fi or hotspot.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                    } else {
                                        nearbyDevices.forEach { device ->
                                            val isTrusted = device.deviceId?.let { LobbyIdentity.findTrustedPeer(this@MainActivity, it) != null } == true
                                            BouncyCard(
                                                onClick = {
                                                    selectedDevice = device
                                                    transferStatus = if (selectedFiles.isEmpty()) "Choose files to send to ${device.name}" else "${selectedFiles.size} file(s) ready for ${device.name}"
                                                    page = "send"
                                                },
                                                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                                shape = RoundedCornerShape(18.dp),
                                                border = null,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                    DeviceAvatar(name = device.name, trusted = isTrusted)
                                                    Column(Modifier.weight(1f)) {
                                                        Text(device.name.removePrefix("LoBBY-"), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                                        Text("${if (isTrusted) "Trusted · " else ""}${device.host}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp)
                                                    }
                                                    Text("Send →", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                                }
                                            }
                                        }
                                    }
                                    Text("Tap a device to choose files and send them. Devices shown here have LoBBY sharing turned on.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                }
                            }
                            BouncyCard(onClick = {
                                TransferHistoryStore.markAllSeen(this@MainActivity)
                                hasUnseenHistory = false
                                page = "inbox"
                            }, modifier = Modifier.fillMaxWidth()) {
                                Row(Modifier.padding(18.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                    Box(
                                        Modifier
                                            .size(42.dp)
                                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(PhosphorIcons.Bold.Tray, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
                                        if (hasUnseenHistory) {
                                            Box(
                                                Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(4.dp)
                                                    .size(8.dp)
                                                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                                            )
                                        }
                                    }
                                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        SectionLabel("RECEIVED & HISTORY")
                                        Text(
                                            if (historyEntries.isEmpty()) "No received files yet" else "${historyEntries.size} transfer(s) in history",
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)) {
                                        Text("View →", modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        if (currentPage == "send") {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { page = "home" }) { Text("← Home") }
                                Spacer(Modifier.weight(1f))
                                SectionLabel("TRANSFER")
                            }
                            Text("Send files", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            Text("Choose files, pick a nearby LoBBY device, and monitor live throughput.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)

                            AnimatedVisibility(
                                visible = incomingTransfers.isNotEmpty(),
                                enter = expandVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut()
                            ) {
                                BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
                                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                        SectionLabel("INCOMING TRANSFERS")
                                        incomingTransfers.forEach { request ->
                                            val receivedFraction = if (request.totalBytes > 0L) (request.receivedBytes.toFloat() / request.totalBytes).coerceIn(0f, 1f) else 0f
                                            Text(request.senderName, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                            Text(request.files.joinToString(" · ") { it.name }, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = ManropeFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, maxLines = 2)
                                            if (request.status != "pending") {
                                                ExpressiveProgressBar(progress = receivedFraction, style = progressBarStyle)
                                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                    Text(formatSpeed(request.speedBytesPerSecond), color = MaterialTheme.colorScheme.primary, fontFamily = JetBrainsMonoFamily, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                                    Text("${formatFileSize(request.receivedBytes)} / ${formatFileSize(request.totalBytes)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMonoFamily, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                                }
                                            }
                                            if (request != incomingTransfers.last()) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                        }
                                    }
                                }
                            }

                            BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                        SectionLabel("FILES (${selectedFiles.size})")
                                        OutlinedButton(onClick = { sendFilePicker.launch(arrayOf("*/*")) }, enabled = !sending, shape = CircleShape, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) { Text("+ Add files", fontSize = 12.sp) }
                                    }
                                    if (selectedFiles.isEmpty()) {
                                        Text("No files selected. Add files here, or use Android's Share menu and choose LoBBY.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                    } else {
                                        selectedFiles.forEachIndexed { index, item ->
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(item.name, color = MaterialTheme.colorScheme.onSurface, fontFamily = ManropeFamily, fontWeight = FontWeight.Medium, maxLines = 2)
                                                    Text("${formatFileSize(item.size)} · ${item.mimeType}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp)
                                                }
                                                TextButton(enabled = !sending, onClick = { selectedFiles = selectedFiles.filterIndexed { i, _ -> i != index } }) { Text("Remove") }
                                            }
                                            if (index != selectedFiles.lastIndex) HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                        }
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = transferProgress != null,
                                enter = expandVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
                                exit = shrinkVertically(spring(stiffness = Spring.StiffnessMedium)) + fadeOut()
                            ) {
                                transferProgress?.let { progress ->
                                    val fraction = if (progress.error != null) {
                                        if (progress.totalBytes > 0L) (progress.transferredBytes.toFloat() / progress.totalBytes).coerceIn(0f, 1f) else 0f
                                    } else if (progress.finished) 1f else if (progress.totalBytes > 0L) (progress.transferredBytes.toFloat() / progress.totalBytes).coerceIn(0f, 1f) else 0f
                                    BouncyCard(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                                SectionLabel("LIVE TRANSFER")
                                                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)) {
                                                    Text("${(fraction * 100).toInt()}%", modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.onPrimaryContainer, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp)
                                                }
                                            }
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.SpaceBetween) {
                                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                                    Text(formatSpeed(progress.speedBytesPerSecond), color = MaterialTheme.colorScheme.primary, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Medium, fontSize = 20.sp)
                                                    Text("${formatFileSize(progress.transferredBytes)} / ${formatFileSize(progress.totalBytes)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp)
                                                }
                                                val etaLabel = when {
                                                    progress.error != null -> "Failed"
                                                    progress.finished -> "Complete"
                                                    progress.etaSeconds != null -> "${formatDuration(progress.etaSeconds)} left"
                                                    progress.transferredBytes <= 0L -> "Starting…"
                                                    else -> "Estimating…"
                                                }
                                                Text(etaLabel, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp)
                                            }
                                            ExpressiveProgressBar(progress = fraction, style = progressBarStyle)
                                            if (progress.currentFile.isNotBlank() && !progress.finished) {
                                                Text("Current file: ${progress.currentFile}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = ManropeFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp, maxLines = 1)
                                            }
                                            progress.fileBytes.forEachIndexed { index, transferred ->
                                                val item = selectedFiles.getOrNull(index) ?: return@forEachIndexed
                                                val fileTotal = progress.fileTotalBytes.getOrNull(index) ?: item.size
                                                val itemFraction = if (fileTotal > 0L) (transferred.toFloat() / fileTotal).coerceIn(0f, 1f) else 1f
                                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                        Text(item.name, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = ManropeFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp, maxLines = 1, modifier = Modifier.weight(1f))
                                                        Text("${(itemFraction * 100).toInt()}% · ${formatFileSize(transferred)} / ${formatFileSize(fileTotal)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp)
                                                    }
                                                    ExpressiveProgressBar(progress = itemFraction, style = progressBarStyle)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                                Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    SectionLabel("SEND TO")
                                    if (nearbyDevices.isEmpty()) {
                                        Text("Searching for LoBBY devices… Turn on LoBBY on the receiving device.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                    } else {
                                        nearbyDevices.forEach { device ->
                                            val isSelected = selectedDevice?.baseUrl == device.baseUrl
                                            val isTrusted = device.deviceId?.let { LobbyIdentity.findTrustedPeer(this@MainActivity, it) != null } == true
                                            BouncyCard(
                                                onClick = {
                                                    selectedDevice = device
                                                    transferStatus = "Ready to send to ${device.name.removePrefix("LoBBY-")}"
                                                },
                                                enabled = !sending,
                                                selected = isSelected,
                                                containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f) else MaterialTheme.colorScheme.surfaceContainer,
                                                cornerRadius = 18.dp,
                                                border = null,
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                    DeviceAvatar(name = device.name, trusted = isTrusted)
                                                    Column(Modifier.weight(1f)) {
                                                        Text(device.name.removePrefix("LoBBY-"), color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold)
                                                        Text("${device.host}:${device.port}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Normal, fontSize = 11.sp)
                                                        Text(if (isTrusted) "Paired · Trusted" else "Not paired yet", color = if (isTrusted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                                                    }
                                                    Text(if (isSelected) "Selected ✓" else "Select", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    }
                                    val selectedPeer = selectedDevice
                                    val selectedPeerTrusted = selectedPeer?.deviceId?.let { LobbyIdentity.findTrustedPeer(this@MainActivity, it) != null } == true
                                    if (selectedPeer != null && !selectedPeerTrusted) {
                                        OutlinedButton(
                                            enabled = !pairingInProgress && !sending,
                                            onClick = {
                                                pairingInProgress = true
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
                                                        pairingStatus = message
                                                        if (!success) pairingCode = null
                                                        transferStatus = message
                                                    } }
                                                )
                                                activePairingOperation = pairingOperation
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = CircleShape
                                        ) { Text(if (pairingInProgress) "Pairing…" else "Pair this device (optional)") }
                                        Text("Pairing saves this device as trusted for future automatic acceptance. You can send without pairing.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                    }
                                    Button(
                                        enabled = !sending && selectedFiles.isNotEmpty() && selectedPeer != null,
                                        onClick = {
                                            val target = selectedPeer ?: return@Button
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
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(vertical = 14.dp)
                                    ) { Text(if (sending) "Sending…" else "Send ${selectedFiles.size} file(s)", fontWeight = FontWeight.SemiBold) }
                                    if (sending) OutlinedButton(onClick = { transferOperation?.cancel(); transferStatus = "Cancelling transfer…" }, modifier = Modifier.fillMaxWidth(), shape = CircleShape) { Text("Cancel transfer") }
                                    if (transferStatus.isNotBlank()) Text(transferStatus, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                    selectedDevice?.let { target ->
                                        OutlinedButton(
                                            enabled = !sending,
                                            onClick = {
                                                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target.baseUrl))) }
                                                catch (_: Exception) { transferStatus = "No browser available to open this device" }
                                            },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = CircleShape
                                        ) { Text("Open this device in browser instead") }
                                    }
                                    Text("Both devices must be on the same local network. Native transfers use signed device identity, receiver approval and parallel HTTP chunk uploads. Browser sharing remains available separately.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                }
                            }
                        }

                        if (currentPage == "settings") {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            TextButton(onClick = { page = "home" }) { Text("← Home") }
                            Spacer(Modifier.weight(1f))
                            SectionLabel("SETTINGS")
                        }
                        Text("Settings", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground)
                        SectionLabel("TRANSFER PERFORMANCE")
                        BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Performance profile", fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                                Text("No artificial bandwidth cap. The engineering target is a 60 MB/s median on capable modern devices; older devices use the fastest stable configuration their Wi-Fi, CPU and storage can sustain. This is a target, not a guarantee.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column {
                                        TransferProfile.values().forEachIndexed { index, preset ->
                                            val isSelected = performanceProfile == preset
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                                                    .clickable {
                                                        performanceProfile = preset
                                                        performanceTuning = if (preset == TransferProfile.CUSTOM) performanceTuning else TransferTuning.preset(preset)
                                                        TransferPerformance.save(this@MainActivity, performanceProfile, performanceTuning)
                                                    }
                                                    .padding(horizontal = 16.dp, vertical = 13.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    preset.title,
                                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                    fontSize = 14.sp
                                                )
                                                if (isSelected) {
                                                    Text("Active", color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                            if (index != TransferProfile.values().lastIndex) {
                                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                            }
                                        }
                                    }
                                }
                                if (performanceProfile == TransferProfile.CUSTOM) {
                                    Text("Custom limits", color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                                    Text("Maximum simultaneous files: ${performanceTuning.maxParallelFiles}", fontSize = 12.sp)
                                    Slider(value = performanceTuning.maxParallelFiles.toFloat(), onValueChange = { value ->
                                        performanceTuning = performanceTuning.copy(maxParallelFiles = value.toInt()).normalized()
                                        TransferPerformance.save(this@MainActivity, TransferProfile.CUSTOM, performanceTuning)
                                    }, valueRange = 1f..8f, steps = 6)
                                    Text("Connections per file: ${performanceTuning.connectionsPerFile}", fontSize = 12.sp)
                                    Slider(value = performanceTuning.connectionsPerFile.toFloat(), onValueChange = { value ->
                                        performanceTuning = performanceTuning.copy(connectionsPerFile = value.toInt()).normalized()
                                        TransferPerformance.save(this@MainActivity, TransferProfile.CUSTOM, performanceTuning)
                                    }, valueRange = 1f..8f, steps = 6)
                                    Text("Maximum total connections: ${performanceTuning.maxConnections}", fontSize = 12.sp)
                                    Slider(value = performanceTuning.maxConnections.toFloat(), onValueChange = { value ->
                                        performanceTuning = performanceTuning.copy(maxConnections = value.toInt()).normalized()
                                        TransferPerformance.save(this@MainActivity, TransferProfile.CUSTOM, performanceTuning)
                                    }, valueRange = 1f..24f, steps = 22)
                                    Text("Chunk size: ${performanceTuning.chunkSizeMiB} MiB", fontSize = 12.sp)
                                    Slider(value = performanceTuning.chunkSizeMiB.toFloat(), onValueChange = { value ->
                                        performanceTuning = performanceTuning.copy(chunkSizeMiB = value.toInt()).normalized()
                                        TransferPerformance.save(this@MainActivity, TransferProfile.CUSTOM, performanceTuning)
                                    }, valueRange = 1f..32f, steps = 30)
                                    Text("Per-worker buffer: ${performanceTuning.bufferKiB} KiB", fontSize = 12.sp)
                                    Slider(value = performanceTuning.bufferKiB.toFloat(), onValueChange = { value ->
                                        performanceTuning = performanceTuning.copy(bufferKiB = value.toInt()).normalized()
                                        TransferPerformance.save(this@MainActivity, TransferProfile.CUSTOM, performanceTuning)
                                    }, valueRange = 64f..1024f, steps = 14)
                                }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Adaptive optimization", fontWeight = FontWeight.Medium)
                                        Text("Adjust worker usage within the selected limits.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                    }
                                    Switch(checked = performanceTuning.adaptive, onCheckedChange = {
                                        performanceTuning = performanceTuning.copy(adaptive = it)
                                        if (performanceProfile != TransferProfile.CUSTOM) performanceProfile = TransferProfile.CUSTOM
                                        TransferPerformance.save(this@MainActivity, performanceProfile, performanceTuning)
                                    })
                                }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Use saved pair benchmark profiles", fontWeight = FontWeight.Medium)
                                        Text("Apply the best saved configuration for this sender-receiver pair.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                    }
                                    Switch(checked = performanceTuning.automaticBenchmark, onCheckedChange = {
                                        performanceTuning = performanceTuning.copy(automaticBenchmark = it)
                                        if (performanceProfile != TransferProfile.CUSTOM) performanceProfile = TransferProfile.CUSTOM
                                        TransferPerformance.save(this@MainActivity, performanceProfile, performanceTuning)
                                    })
                                }
                                HorizontalDivider(color = Color(0xFFE7ECE7))
                                Text("Benchmark a nearby receiver", fontWeight = FontWeight.SemiBold)
                                Text("The probe runs signed parallel HTTP uploads with generated test data and writes temporary samples into the receiver's app cache. It measures network plus receiver temporary-storage throughput, not sender source-disk speed, encryption overhead, final SAF copy speed or a guaranteed sustained rate. It uses a bounded test matrix to limit temporary storage use.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                if (benchmarkDevice == null && nearbyDevices.isNotEmpty()) benchmarkDevice = nearbyDevices.first()
                                if (nearbyDevices.isEmpty()) {
                                    Text("Turn on LoBBY on another device and keep this page open to discover it.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                } else {
                                    nearbyDevices.forEach { peer ->
                                        FilterChip(
                                            selected = benchmarkDevice?.baseUrl == peer.baseUrl,
                                            onClick = { benchmarkDevice = peer },
                                            label = { Text(peer.name.removePrefix("LoBBY-")) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                    }
                                }
                                val benchmarkPeerTrusted = benchmarkDevice?.deviceId?.let {
                                    LobbyIdentity.findTrustedPeer(this@MainActivity, it) != null
                                } == true
                                if (benchmarkDevice != null && !benchmarkPeerTrusted) {
                                    Text("Pair with this device from the Send screen before benchmarking.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                }
                                Button(
                                    enabled = !benchmarkRunning && benchmarkDevice != null && benchmarkPeerTrusted,
                                    onClick = {
                                        val peer = benchmarkDevice ?: return@Button
                                        benchmarkRunning = true
                                        benchmarkPeer = null
                                        benchmarkStatus = "Preparing network and receiver-storage tests…"
                                        benchmarkOperation = NativeTransferClient(this@MainActivity).runBenchmark(
                                            peer,
                                            tuningInput = performanceTuning,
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
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(13.dp)
                                ) { Text(if (benchmarkRunning) "Benchmarking…" else "Run network + storage benchmark") }
                                if (benchmarkRunning) ExpressiveProgressBar(progress = 0.6f, style = progressBarStyle)
                                Text(benchmarkStatus, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                benchmarkPeer?.let { result ->
                                    Text("Best measured median: %.1f MB/s · %d connection(s) · %d parallel file(s)".format(result.bestMedianMBps, result.optimalConnections, result.optimalParallelFiles), color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                }
                                TransferPerformance.loadBenchmarks(this@MainActivity).takeLast(5).asReversed().forEach { result ->
                                    Text("${result.peerId.take(12)} · ${result.direction} · %.1f MB/s · %d workers".format(result.bestMedianMBps, result.optimalConnections), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                }
                            }
                        }

                        Text("RECEIVING & DEVICE TRUST", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp), modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Receive without confirmation", fontWeight = FontWeight.SemiBold)
                                        Text("Automatically accept transfers from any device on your local network, paired or not.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                    }
                                    Switch(checked = receiveWithoutConfirmation, onCheckedChange = {
                                        receiveWithoutConfirmation = it
                                        securityPrefs.edit().putBoolean("receive_without_confirmation", it).apply()
                                    })
                                }
                                if (receiveWithoutConfirmation) {
                                    Text("WARNING: Anyone on your local network may send files that will be accepted automatically. Turn this off when you want approval for each transfer.", color = Color(0xFFB45309), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                }
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Column(Modifier.weight(1f)) {
                                        Text("Automatically accept trusted devices", fontWeight = FontWeight.SemiBold)
                                        Text("Automatically accept paired devices even when asking other senders each time.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                    }
                                    Switch(checked = autoAcceptTrusted, onCheckedChange = {
                                        autoAcceptTrusted = it
                                        securityPrefs.edit().putBoolean("auto_accept_trusted", it).apply()
                                    })
                                }
                                Text(
                                    when {
                                        receiveWithoutConfirmation -> "All incoming devices are auto-accepted"
                                        autoAcceptTrusted -> "Trusted devices are auto-accepted; others require approval"
                                        else -> "Ask every time"
                                    },
                                    color = MaterialTheme.colorScheme.primary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                                )
                                val trustedPeers = LobbyIdentity.trustedPeers(this@MainActivity)
                                if (trustedPeers.isEmpty()) Text("No paired devices yet. Pairing is optional and can be started from the Send screen.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                trustedPeers.forEach { peer ->
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(peer.name, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Medium)
                                            Text(peer.deviceId, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 10.sp)
                                        }
                                        TextButton(onClick = { renamePeer = peer; renameDeviceName = peer.name }) { Text("Rename") }
                                        TextButton(onClick = { LobbyIdentity.removeTrustedPeer(this@MainActivity, peer.deviceId); serverRevision++ }) { Text("Revoke") }
                                    }
                                }
                                if (trustedPeers.size > 1) {
                                    TextButton(onClick = { LobbyIdentity.removeAllTrustedPeers(this@MainActivity); serverRevision++ }) {
                                        Text("Revoke all trusted devices")
                                    }
                                }
                            }
                        }

                        SectionLabel("STORAGE & SHARED FOLDER")
                        BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("Shared Folder", fontWeight = FontWeight.SemiBold, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface)
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                        modifier = Modifier.clickable(enabled = !running) {
                                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                                                allFilesMode = !allFilesMode
                                                prefs.edit().putBoolean("all_files_mode", allFilesMode).apply()
                                            }
                                        }
                                    ) {
                                        Text(
                                            if (allFilesMode) "All Files" else "SAF",
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text("All Files Access (Android 11+)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            Text("Direct folder access without SAF picker limits.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp)
                                        }
                                        Switch(
                                            checked = allFilesMode,
                                            enabled = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !running,
                                            onCheckedChange = {
                                                allFilesMode = it
                                                prefs.edit().putBoolean("all_files_mode", it).apply()
                                            }
                                        )
                                    }
                                }
                                if (allFilesMode) {
                                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                        Text(
                                            if (allFilesGranted) browserFolder.absolutePath else "All Files Access permission required",
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 11.sp,
                                            maxLines = 1
                                        )
                                    }
                                    OutlinedButton(enabled = !running, onClick = {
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
                                            folderDialog = true
                                        } else {
                                            status = "Use SAF on Android versions below 11."
                                        }
                                    }, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text(if (allFilesGranted) "Browse internal storage" else "Grant All Files Access")
                                            Text("›", fontSize = 16.sp)
                                        }
                                    }
                                    if (allFilesGranted) {
                                        OutlinedButton(enabled = !running, onClick = { folderDialog = true }, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                                Text("Select this folder / Change folder")
                                                Text("›", fontSize = 16.sp)
                                            }
                                        }
                                    }
                                } else {
                                    Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                        Text(
                                            shareUri?.lastPathSegment ?: "Choose a folder using Android's folder picker",
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontFamily = JetBrainsMonoFamily,
                                            fontSize = 11.sp,
                                            maxLines = 1
                                        )
                                    }
                                    OutlinedButton(enabled = !running, onClick = { sharedPicker.launch(shareUri) }, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                            Text("Choose shared folder (SAF)")
                                            Text("›", fontSize = 16.sp)
                                        }
                                    }
                                }
                                OutlinedTextField(value = sharePath, onValueChange = { sharePath = it }, enabled = !running, singleLine = true, label = { Text("Share URL path") }, supportingText = { Text("Example: /files") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp))
                            }
                        }
                        BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                SectionLabel("WEBSITE SETUP")
                                Text("Pluggable website", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
                                    Text(
                                        siteUri?.lastPathSegment ?: "No custom website selected",
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontFamily = JetBrainsMonoFamily,
                                        fontSize = 11.sp,
                                        maxLines = 1
                                    )
                                }
                                OutlinedButton(enabled = !running, onClick = { websitePicker.launch(siteUri) }, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("Choose website folder")
                                        Text("›", fontSize = 16.sp)
                                    }
                                }
                                Text("The website is an independent, replaceable component. Place index.html and its assets in the selected folder.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            }
                        }
                        Text("Stop sharing before changing storage or server settings.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp))

                        SectionLabel("PROGRESS INDICATOR STYLE")
                        BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Text("Transfer progress bar", fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                                ExpressiveProgressBar(progress = 0.68f, style = progressBarStyle)
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column {
                                        ProgressBarStyle.values().forEachIndexed { index, option ->
                                            val isSelected = progressBarStyle == option
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .background(if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent)
                                                    .clickable {
                                                        progressBarStyle = option
                                                        prefs.edit().putString("progress_bar_style", option.name).apply()
                                                    }
                                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Column(Modifier.weight(1f)) {
                                                    Text(
                                                        option.title,
                                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                                        fontSize = 14.sp
                                                    )
                                                    Text(
                                                        option.subtitle,
                                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        fontSize = 11.sp
                                                    )
                                                }
                                                if (isSelected) {
                                                    Text("Active", color = MaterialTheme.colorScheme.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                            if (index != ProgressBarStyle.values().lastIndex) {
                                                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        SectionLabel("HELP & ABOUT")
                        BouncyCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow, modifier = Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(onClick = { page = "help" }, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("Help & loopback self-test")
                                        Text("›", fontSize = 16.sp)
                                    }
                                }
                                OutlinedButton(onClick = { page = "about" }, modifier = Modifier.fillMaxWidth(), shape = CircleShape) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Text("About LoBBY & licenses")
                                        Text("›", fontSize = 16.sp)
                                    }
                                }
                            }
                        }
                        }

                        if (currentPage == "inbox") {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { page = "home" }) { Text("← Home") }
                                Spacer(Modifier.weight(1f))
                                if (historyEntries.isNotEmpty()) {
                                    TextButton(onClick = {
                                        TransferHistoryStore.clear(this@MainActivity)
                                        historyEntries = emptyList()
                                        hasUnseenHistory = false
                                    }) {
                                        Icon(PhosphorIcons.Bold.Trash, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Clear history")
                                    }
                                } else {
                                    Text("RECEIVED", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.sp)
                                }
                            }
                            Text("Received & transfer history", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            Text("Completed files are saved in your configured shared folder.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                            if (historyEntries.isEmpty()) {
                                Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
                                    Text("No transfers yet. Accepted and completed transfers will appear here.", modifier = Modifier.padding(18.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                                }
                            } else {
                                historyEntries.forEach { entry ->
                                    val thumbIcon = when {
                                        entry.mimeType.startsWith("audio/") || entry.name.endsWith(".mp3", true) || entry.name.endsWith(".flac", true) || entry.name.endsWith(".wav", true) -> PhosphorIcons.Bold.MusicNote
                                        entry.mimeType.startsWith("image/") -> PhosphorIcons.Bold.Image
                                        entry.mimeType.startsWith("video/") -> PhosphorIcons.Bold.VideoCamera
                                        else -> PhosphorIcons.Bold.File
                                    }
                                    BouncyCard(
                                        onClick = { selectedHistoryTransferId = entry.id },
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                        cornerRadius = 22.dp,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                                Box(
                                                    Modifier
                                                        .size(44.dp)
                                                        .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f), RoundedCornerShape(14.dp)),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Icon(thumbIcon, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
                                                }
                                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                                    Text(entry.name, color = MaterialTheme.colorScheme.onSurface, fontFamily = ManropeFamily, fontWeight = FontWeight.Medium, maxLines = 2)
                                                    Text("${entry.sender} · ${formatFileSize(entry.size)}", color = MaterialTheme.colorScheme.onSurfaceVariant, fontFamily = JetBrainsMonoFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp)
                                                }
                                            }
                                            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f))
                                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text(
                                                    "${entry.status.uppercase()} · ${java.text.SimpleDateFormat("dd MMM, HH:mm", java.util.Locale.getDefault()).format(java.util.Date(entry.timestamp))}",
                                                    color = if (entry.status == "completed") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontSize = 11.sp
                                                )
                                                if (entry.status == "completed" && entry.uri.isNotBlank()) {
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        Button(onClick = { openHistoryEntry(entry, false) }, shape = CircleShape, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) { Text("Open", fontSize = 12.sp) }
                                                        OutlinedButton(onClick = { openHistoryEntry(entry, true) }, shape = CircleShape, contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) { Text("Share", fontSize = 12.sp) }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    } else {
                        InfoPage(
                            page = currentPage,
                            onBackToSettings = { page = "settings" },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    }

                    ExpressiveNavBar(
                        currentPage = page,
                        inboxBadgeCount = historyEntries.count { it.status == "completed" },
                        onSelect = { selected ->
                            if (selected == "inbox") historyEntries = TransferHistoryStore.load(this@MainActivity)
                            page = selected
                        },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )

                    if (folderDialog) {
                        val entries = remember(browserFolder) { browserFolder.listFiles()?.filter { it.isDirectory && it.canRead() }?.sortedBy { it.name.lowercase() } ?: emptyList() }
                        AlertDialog(
                            onDismissRequest = { folderDialog = false },
                            shape = RoundedCornerShape(28.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            title = { Text("Choose shared folder") },
                            text = {
                                Column(Modifier.heightIn(max = 420.dp)) {
                                    Text(browserFolder.absolutePath, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = { browserFolder.parentFile?.let { browserFolder = it } }) { Text("Up") }
                                        TextButton(onClick = {
                                            prefs.edit().putString("file_root", browserFolder.absolutePath).putBoolean("all_files_mode", true).apply()
                                            allFilesMode = true; shareUri = null; folderDialog = false; status = "Shared folder selected"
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
                        AlertDialog(
                            onDismissRequest = { pairingOperation?.cancel(); pairingCode = null },
                            shape = RoundedCornerShape(28.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            title = { Text("Verify device pairing") },
                            text = {
                                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Text("${pairingDeviceName} is requesting a trusted pairing.")
                                    Text(pairingCode!!, color = MaterialTheme.colorScheme.primary, fontSize = 32.sp, fontWeight = FontWeight.Bold, letterSpacing = 5.sp)
                                    Text("The receiving device must show exactly the same six-digit code. Accept on that device only after comparing the codes.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                    Text(pairingStatus, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                                }
                            },
                            confirmButton = { TextButton(onClick = { pairingCode = null }) { Text("Close") } },
                            dismissButton = { TextButton(onClick = { pairingOperation?.cancel(); pairingCode = null; pairingStatus = "Pairing cancelled" }) { Text("Cancel pairing") } }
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
                                                if (entry.status == "completed" && entry.uri.isNotBlank()) {
                                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                        OutlinedButton(onClick = { openHistoryEntry(entry, false) }, modifier = Modifier.weight(1f), shape = CircleShape) { Text("Open") }
                                                        OutlinedButton(onClick = { openHistoryEntry(entry, true) }, modifier = Modifier.weight(1f), shape = CircleShape) { Text("Share") }
                                                    }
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
                        AlertDialog(
                            onDismissRequest = { renamePeer = null },
                            shape = RoundedCornerShape(28.dp),
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                            title = { Text("Rename trusted device") },
                            text = {
                                OutlinedTextField(
                                    value = renameDeviceName,
                                    onValueChange = { renameDeviceName = it.take(48) },
                                    singleLine = true,
                                    shape = RoundedCornerShape(14.dp),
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
                (source.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))?.let(uris::add)
                source.data?.let(uris::add)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val streams = source.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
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
            val nets = NetworkInterface.getNetworkInterfaces()
            var found: String? = null
            while (nets.hasMoreElements() && found == null) {
                val network = nets.nextElement()
                if (!network.isUp || network.isLoopback) continue
                val addresses = network.inetAddresses
                while (addresses.hasMoreElements() && found == null) {
                    val address = addresses.nextElement()
                    if (address is java.net.Inet4Address &&
                        !address.isLoopbackAddress &&
                        !address.hostAddress.orEmpty().startsWith("169.254.")) {
                        found = address.hostAddress
                    }
                }
            }
            found
        } catch (_: Exception) {
            null
        }
    }
}


private fun formatSpeed(bytesPerSecond: Double): String {
    if (bytesPerSecond <= 0.0) return "Starting…"
    val mb = bytesPerSecond / 1_000_000.0
    return if (mb >= 1.0) "%.1f MB/s".format(mb) else "%.0f KB/s".format(bytesPerSecond / 1024.0)
}

private fun formatDuration(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val remaining = safe % 60
    return when {
        hours > 0 -> "${hours}h ${minutes}m"
        minutes > 0 -> "${minutes}m ${remaining}s"
        else -> "${remaining}s"
    }
}

private fun formatFileSize(size: Long): String {
    if (size < 0) return "Size unavailable"
    if (size < 1024) return "$size B"
    val kb = size / 1024.0
    if (kb < 1024) return String.format("%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024) return String.format("%.1f MB", mb)
    return String.format("%.2f GB", mb / 1024.0)
}

@Composable
private fun InfoPage(page: String, onBackToSettings: () -> Unit, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var loopbackState by remember { mutableStateOf(LoopbackSelfTest.State()) }
    var loopbackCopied by remember { mutableStateOf(false) }

    fun openLink(url: String) {
        try { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) { }
    }

    Column(
        modifier
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 140.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBackToSettings) { Text("← Settings") }
            Spacer(Modifier.weight(1f))
            SectionLabel(if (page == "help") "HELP" else "ABOUT")
        }
        Text("LoBBY", fontSize = 30.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
        Text(if (page == "help") "Help & troubleshooting" else "About LoBBY", fontSize = 22.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                if (page == "help") {
                    InfoHeading("Connect devices")
                    Text("For now, connect both devices to the same Wi-Fi network or to the same manually created hotspot. Internet access is not required.")
                    InfoHeading("Device discovery")
                    Text("Turn on LoBBY on the receiving device so it can advertise its service. On the sending device, tap the discovered device or share files to LoBBY from Android’s Share menu.")
                    InfoHeading("Can't find another device?")
                    Text("Check that both devices are on the same network, that the router allows communication between clients, and that local-network access is not blocked by a guest network or firewall.")
                    InfoHeading("Browser compatibility")
                    Text("If the other device does not have a LoBBY app, use the displayed local address or scan the connection QR code in a browser on the same network.")
                    InfoHeading("Hotspot setup")
                    Text("You can create a hotspot manually in Android Settings and connect the other device. Automatic temporary hotspot setup and QR-based Wi-Fi joining are planned connection options, not yet enabled in this build.")
                } else {
                    InfoHeading("The project")
                    Text("LoBBY by Code-xed is a local-first file sharing project. Its direction is a shared, cross-platform transfer protocol with platform-specific networking adapters for Android, iOS and desktop systems.")
                    Text("Android builds provide local HTTP and mDNS discovery, secure paired native transfers with receiver approval, parallel chunk scheduling and a browser compatibility interface. The browser upload routes remain a separate legacy path without native pairing or encryption.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(onClick = { openLink("https://github.com/Code-xed/Local-Bridge") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("View LoBBY on GitHub") }

                    InfoHeading("Privacy and network access")
                    Text("LoBBY does not require an account or cloud service for local transfers. The current browser server uses HTTP without encryption or authentication. Only run it on a trusted network, share folders you intend to expose, and stop sharing when finished.")
                    Text("This codebase contains no analytics or advertising integration. Android and included open-source libraries remain subject to their own platform and license terms.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)

                    InfoHeading("Copyright and license")
                    Text("Copyright © 2026 Code-xed. LoBBY's original source code and project documentation are distributed under the Apache License, Version 2.0.")
                    OutlinedButton(onClick = { openLink("https://www.apache.org/licenses/LICENSE-2.0") }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) { Text("Read Apache License 2.0") }

                    InfoHeading("Open-source acknowledgements")
                    FossCredit("NanoHTTPD 2.3.1", "BSD 3-Clause", "https://github.com/NanoHttpd/nanohttpd")
                    FossCredit("AndroidX Core KTX 1.15.0", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/core")
                    FossCredit("AndroidX DocumentFile 1.0.1", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/documentfile")
                    FossCredit("AndroidX Activity Compose 1.10.0", "Apache-2.0", "https://developer.android.com/jetpack/androidx/releases/activity")
                    FossCredit("Jetpack Compose UI and Material 3", "Apache-2.0", "https://developer.android.com/jetpack/compose")
                    FossCredit("ZXing Core 3.5.3", "Apache-2.0", "https://github.com/zxing/zxing")
                    Text("See THIRD_PARTY_NOTICES.md for additional dependency notices.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                }
            }
        }
        if (page == "about") {
            BouncyCard(
                containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
                cornerRadius = 24.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Support LoBBY", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = MaterialTheme.colorScheme.onSurface)
                    Text("LoBBY is free to use. If you want to support its continued development, contributions are entirely optional and do not unlock features.", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
                    Button(onClick = { openLink("https://buymeacoffee.com/code.xed") }, modifier = Modifier.fillMaxWidth(), shape = CircleShape) { Text("☕  Buy Me a Coffee") }
                }
            }
        }
        if (page == "help") {
            Surface(color = MaterialTheme.colorScheme.surface, shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    InfoHeading("Native loopback self-test")
                    Text(
                        "Test native pairing, encrypted chunked transfer, and benchmark PUT on this device over 127.0.0.1 without needing a second phone.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontSize = 13.sp
                    )
                    Button(
                        onClick = {
                            loopbackCopied = false
                            LoopbackSelfTest.run(context) { loopbackState = it }
                        },
                        enabled = !loopbackState.running,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text(if (loopbackState.running) "Running loopback test…" else "Run loopback test")
                    }
                    if (loopbackState.steps.isNotEmpty()) {
                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                clipboard.setPrimaryClip(ClipData.newPlainText("LoBBY loopback logs", loopbackState.steps.joinToString("\n")))
                                loopbackCopied = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(PhosphorIcons.Bold.Copy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (loopbackCopied) "Logs copied to clipboard" else "Copy logs")
                        }
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            androidx.compose.foundation.text.selection.SelectionContainer {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    loopbackState.steps.forEach { step ->
                                        val stepColor = when {
                                            step.contains("✗") -> Color(0xFFB3261E)
                                            step.contains("✓") -> MaterialTheme.colorScheme.primary
                                            else -> MaterialTheme.colorScheme.onSurface
                                        }
                                        Text(step, fontSize = 11.sp, color = stepColor)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FossCredit(name: String, license: String, url: String) {
    val context = androidx.compose.ui.platform.LocalContext.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: Exception) {
                }
            }
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface, fontSize = 13.sp)
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.secondaryContainer) {
                    Text(license, modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp), color = MaterialTheme.colorScheme.onSecondaryContainer, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                }
            }
            Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)) {
                Text("View project ↗", modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp), color = MaterialTheme.colorScheme.onPrimaryContainer, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun InfoHeading(text: String) {
    Spacer(Modifier.height(12.dp))
    Text(text, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
    Spacer(Modifier.height(4.dp))
}

private fun createQrBitmap(value: String): Bitmap {
    val matrix = QRCodeWriter().encode(value, BarcodeFormat.QR_CODE, 640, 640)
    val bitmap = Bitmap.createBitmap(640, 640, Bitmap.Config.ARGB_8888)
    for (x in 0 until 640) for (y in 0 until 640) bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
    return bitmap
}

package app.localbridge.state

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.localbridge.AndroidPlatformHelpers
import app.localbridge.IncomingTransferInfo
import app.localbridge.LobbyIdentity
import app.localbridge.LobbyNotifications
import app.localbridge.LobbyPreferencesStore
import app.localbridge.LobbyServerService
import app.localbridge.LocalBridgeServer
import app.localbridge.NativeTransferClient
import app.localbridge.PairBenchmark
import app.localbridge.SharedItem
import app.localbridge.TransferHistoryStore
import app.localbridge.TransferOperation
import app.localbridge.TransferPayload
import app.localbridge.TransferPerformance
import app.localbridge.TransferProgress
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.TransferProfile
import app.localbridge.shared.TransferTuning
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.core.LobbyOutgoingStore
import app.localbridge.shared.core.OutgoingCheckpoint
import app.localbridge.shared.screens.PairingRequestUi
import java.io.File

/**
 * Owns active outgoing/incoming transfers, pairing verification state,
 * transfer history, and throughput benchmark orchestration.
 */
@Stable
internal class TransferSessionController(
    private val context: Context,
    private val store: LobbyPreferencesStore,
    initialSelectedFiles: List<SharedItem>,
    initialTransferId: String?
) {
    private val server: LocalBridgeServer? get() = LobbyServerService.activeServer
    private val outgoingStore = LobbyOutgoingStore(File(context.filesDir, "lobby-outgoing"))

    var resumableSends by mutableStateOf(outgoingStore.loadAll())
        private set

    var selectedFiles by mutableStateOf(initialSelectedFiles)
    var selectedDevice by mutableStateOf<DiscoveredDevice?>(null)
    var transferStatus by mutableStateOf("")
    var sending by mutableStateOf(false)
    var transferProgress by mutableStateOf<TransferProgress?>(null)
    var transferOperation by mutableStateOf<TransferOperation?>(null)

    var pairingOperation by mutableStateOf<TransferOperation?>(null)
    var pairingCode by mutableStateOf<String?>(null)
    var pairingDeviceName by mutableStateOf("")
    var pairingStatus by mutableStateOf("")
    var pairingInProgress by mutableStateOf(false)
    var pairingSucceeded by mutableStateOf(false)

    var incomingTransfers by mutableStateOf<List<IncomingTransferInfo>>(emptyList())
    var pairingRequests by mutableStateOf<List<PairingRequestUi>>(emptyList())
    var dismissedIncomingIds by mutableStateOf<Set<String>>(emptySet())

    var historyEntries by mutableStateOf(TransferHistoryStore.load(context))
    var hasUnseenHistory by mutableStateOf(TransferHistoryStore.hasUnseen(context, historyEntries))
    var selectedHistoryTransferId by mutableStateOf(initialTransferId)
    var serverRevision by mutableIntStateOf(0)

    var autoAcceptTrusted by mutableStateOf(store.securityPrefs.getBoolean("auto_accept_trusted", false))
    var receiveWithoutConfirmation by mutableStateOf(store.securityPrefs.getBoolean("receive_without_confirmation", false))
    var performanceProfile by mutableStateOf(TransferPerformance.loadProfile(context))
    var performanceTuning by mutableStateOf(TransferPerformance.loadTuning(context))

    var benchmarkStatus by mutableStateOf("No benchmark run yet")
    var benchmarkRunning by mutableStateOf(false)
    var benchmarkOperation by mutableStateOf<TransferOperation?>(null)
    var benchmarkPeer by mutableStateOf<PairBenchmark?>(null)
    var benchmarkDevice by mutableStateOf<DiscoveredDevice?>(null)
    var benchmarkLoopback by mutableStateOf(true)
    var benchmarkPayloadMiB by mutableIntStateOf(4)
    var benchmarkFile by mutableStateOf<SharedItem?>(null)

    var renamePeer by mutableStateOf<TrustedPeerInfo?>(null)
    var renameDeviceName by mutableStateOf("")

    var activeTransferRef: TransferOperation? = null
    var activePairingRef: TransferOperation? = null
    var activeBenchmarkRef: TransferOperation? = null

    fun refreshServerSnapshot(currentPage: String) {
        incomingTransfers = server?.pendingTransfers().orEmpty()
        pairingRequests = server?.pendingPairRequests().orEmpty()
        refreshHistory(currentPage)
    }

    fun refreshHistory(currentPage: String) {
        historyEntries = TransferHistoryStore.load(context)
        hasUnseenHistory = if (currentPage == "inbox") {
            TransferHistoryStore.markAllSeen(context)
            false
        } else {
            TransferHistoryStore.hasUnseen(context, historyEntries)
        }
    }

    fun markHistorySeen() {
        TransferHistoryStore.markAllSeen(context)
        hasUnseenHistory = false
    }

    fun clearHistory() {
        TransferHistoryStore.clear(context)
        historyEntries = emptyList()
        hasUnseenHistory = false
    }

    fun deleteHistoryEntry(entry: TransferHistoryEntry) {
        AndroidPlatformHelpers.deleteHistoryEntry(context, entry)
        historyEntries = TransferHistoryStore.load(context)
    }

    fun openHistoryEntry(entry: TransferHistoryEntry, share: Boolean, onStatus: (String) -> Unit) {
        AndroidPlatformHelpers.openHistoryEntry(context, entry, share, onStatus)
    }

    fun beginDevicePairing(
        selectedPeer: DiscoveredDevice,
        runOnUi: (() -> Unit) -> Unit,
        onPeerUpdated: (DiscoveredDevice) -> Unit
    ) {
        LobbyServerService.noteActivity()
        pairingInProgress = true
        pairingSucceeded = false
        pairingCode = null
        pairingStatus = "Waiting for the receiving device to display and approve the same verification code…"
        pairingOperation = NativeTransferClient(context).beginPairing(
            selectedPeer,
            onCode = { code, name, remoteId ->
                runOnUi {
                    pairingCode = code
                    pairingDeviceName = name
                    selectedDevice = (selectedDevice ?: selectedPeer).copy(deviceId = remoteId)
                }
            },
            onFinished = { success, message ->
                runOnUi {
                    pairingInProgress = false
                    pairingSucceeded = success
                    pairingStatus = message
                    if (success) serverRevision++ else pairingCode = null
                    transferStatus = message
                }
            },
            onPeerProfile = { resolved ->
                runOnUi {
                    selectedDevice = resolved
                    onPeerUpdated(resolved)
                }
            }
        )
        activePairingRef = pairingOperation
    }

    fun startTransfer(target: DiscoveredDevice, runOnUi: (() -> Unit) -> Unit) {
        LobbyServerService.noteActivity()
        sending = true
        transferProgress = null
        transferStatus = "Requesting permission from ${target.name.removePrefix("LoBBY-")}…"
        val payloads = selectedFiles.map { TransferPayload(it.uri, it.name, it.mimeType, it.size) }
        transferOperation = NativeTransferClient(context).startTransfer(target, payloads, performanceTuning) { progress ->
            LobbyServerService.noteActivity()
            runOnUi {
                transferProgress = progress
                transferStatus = progress.status
                if (progress.finished) {
                    sending = false
                    resumableSends = outgoingStore.loadAll()
                    when (progress.resolvedPhase()) {
                        app.localbridge.shared.SendPhase.COMPLETED -> {
                            val count = if (progress.fileCount > 0) progress.fileCount else selectedFiles.size
                            selectedFiles = emptyList()
                            transferStatus = "Sent $count ${if (count == 1) "file" else "files"} to ${target.name.removePrefix("LoBBY-")}"
                        }
                        else -> {
                            transferStatus = progress.error ?: progress.status
                        }
                    }
                }
            }
        }
        activeTransferRef = transferOperation
    }

    fun resumeTransfer(
        checkpoint: OutgoingCheckpoint,
        runOnUi: (() -> Unit) -> Unit,
        resolveDevice: () -> DiscoveredDevice? = { null }
    ) {
        if (sending) return
        LobbyServerService.noteActivity()
        sending = true
        transferProgress = null
        transferStatus = "Resuming transfer to ${checkpoint.receiverName.removePrefix("LoBBY-")}…"
        transferOperation = NativeTransferClient(context).resumeTransfer(
            checkpoint = checkpoint,
            tuningInput = performanceTuning,
            resolveDevice = resolveDevice,
            onProgress = { progress ->
                LobbyServerService.noteActivity()
                runOnUi {
                    transferProgress = progress
                    transferStatus = progress.status
                    if (progress.finished) {
                        sending = false
                        resumableSends = outgoingStore.loadAll()
                        transferStatus = when (progress.resolvedPhase()) {
                            app.localbridge.shared.SendPhase.COMPLETED ->
                                "Resumed and sent ${progress.fileCount} ${if (progress.fileCount == 1) "file" else "files"}"
                            else -> progress.error ?: progress.status
                        }
                    }
                }
            }
        )
        activeTransferRef = transferOperation
    }

    fun discardResumableSend(transferId: String) {
        outgoingStore.remove(transferId)
        resumableSends = outgoingStore.loadAll()
    }

    fun dismissTransferResult() {
        transferProgress = null
        transferOperation = null
        syncQueueStatus()
    }

    fun decidePairing(nonce: String, accept: Boolean): String? {
        LobbyServerService.noteActivity()
        val result = server?.decidePairingLocally(nonce, accept) ?: "expired"
        serverRevision++
        return if (accept) {
            if (result == "accepted") "Device paired successfully" else "Pairing failed: $result"
        } else null
    }

    fun decideTransfer(id: String, accept: Boolean): String {
        LobbyServerService.noteActivity()
        val result = server?.decideTransferLocally(id, accept) ?: "expired"
        serverRevision++
        return if (accept) {
            if (result == "accepted") "Transfer accepted" else "Could not accept: $result"
        } else {
            "Transfer declined"
        }
    }

    fun setTransferPaused(id: String, paused: Boolean): String {
        LobbyServerService.noteActivity()
        val result = server?.setTransferPaused(id, paused) ?: "expired"
        serverRevision++
        return when (result) {
            "paused" -> "Transfer paused"
            "receiving", "accepted" -> "Transfer resumed"
            "expired" -> "Transfer is no longer active"
            else -> result
        }
    }

    fun runBenchmark(runOnUi: (() -> Unit) -> Unit) {
        LobbyServerService.noteActivity()
        benchmarkRunning = true
        benchmarkPeer = null
        benchmarkStatus = if (benchmarkLoopback) {
            "Starting loopback benchmark…"
        } else {
            "Preparing network and receiver-storage tests…"
        }
        benchmarkOperation = NativeTransferClient(context).runBenchmark(
            device = if (benchmarkLoopback) null else benchmarkDevice,
            tuningInput = performanceTuning,
            payloadSizeBytes = benchmarkPayloadMiB * 1024 * 1024,
            payloadFileUri = benchmarkFile?.uri,
            loopbackMode = benchmarkLoopback,
            onProgress = { message -> runOnUi { benchmarkStatus = message } },
            onFinished = { result, message ->
                runOnUi {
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
                            TransferPerformance.save(context, performanceProfile, performanceTuning)
                        }
                    }
                }
            }
        )
        activeBenchmarkRef = benchmarkOperation
    }

    fun cancelBenchmark() {
        benchmarkOperation?.cancel()
        benchmarkRunning = false
        benchmarkStatus = "Benchmark cancelled"
    }

    fun selectPerformanceProfile(preset: TransferProfile) {
        performanceProfile = preset
        if (preset == TransferProfile.CUSTOM) {
            context.getSharedPreferences("lobby_performance", Context.MODE_PRIVATE)
                .edit().putString("profile", TransferProfile.CUSTOM.name).apply()
            performanceTuning = TransferPerformance.loadTuning(context)
        } else {
            performanceTuning = TransferTuning.preset(preset)
            TransferPerformance.save(context, preset, performanceTuning)
        }
    }

    fun updatePerformanceTuning(tuned: TransferTuning) {
        performanceTuning = tuned
        TransferPerformance.save(context, TransferProfile.CUSTOM, performanceTuning)
    }

    fun addPickedFiles(uris: List<Uri>) {
        if (uris.isEmpty()) return
        uris.forEach { uri ->
            try {
                context.contentResolver.takePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } catch (_: Exception) {
            }
        }
        selectedFiles = (selectedFiles + uris.map { AndroidPlatformHelpers.describeSharedItem(context, it) })
            .distinctBy { it.uri.toString() }
        syncQueueStatus()
    }

    fun removeSelectedFileAt(index: Int) {
        selectedFiles = selectedFiles.filterIndexed { i, _ -> i != index }
        syncQueueStatus()
    }

    fun clearSelectedFiles() {
        selectedFiles = emptyList()
        syncQueueStatus()
    }

    fun syncQueueStatus() {
        if (sending) return
        val count = selectedFiles.size
        val peerName = selectedDevice?.name?.removePrefix("LoBBY-")
        transferStatus = when {
            count == 0 -> ""
            peerName != null -> "$count ${if (count == 1) "file" else "files"} ready for $peerName"
            else -> "$count ${if (count == 1) "file" else "files"} ready"
        }
    }

    fun triggerTestNotification(mode: String) {
        when (mode) {
            "single" -> LobbyNotifications.show(
                context = context,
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
                    val canvas = Canvas(this)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                    paint.shader = LinearGradient(
                        0f, 0f, 512f, 320f,
                        intArrayOf(0xFF1E1B4B.toInt(), 0xFF38BDF8.toInt(), 0xFF34D399.toInt()),
                        null,
                        Shader.TileMode.CLAMP
                    )
                    canvas.drawRect(0f, 0f, 512f, 320f, paint)
                    paint.shader = null
                    paint.color = 0x55FFFFFF
                    canvas.drawCircle(380f, 110f, 70f, paint)
                }
                LobbyNotifications.show(
                    context = context,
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
                context = context,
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
    }
}

package app.localbridge.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.localbridge.desktop.core.AppPaths
import app.localbridge.desktop.core.BenchmarkOperation
import app.localbridge.desktop.core.BenchmarkStore
import app.localbridge.desktop.core.DesktopDiscoveryPort
import app.localbridge.desktop.core.DesktopSettings
import app.localbridge.desktop.core.DesktopWebdavHandler
import app.localbridge.desktop.core.HistoryStore
import app.localbridge.desktop.core.IdentityStore
import app.localbridge.desktop.core.PairCodeUi
import app.localbridge.desktop.core.SendFileUi
import app.localbridge.desktop.core.SendUiState
import app.localbridge.desktop.core.SettingsStore
import app.localbridge.desktop.core.TransferClient
import app.localbridge.desktop.core.TransferServer
import app.localbridge.desktop.core.mimeTypeOf
import app.localbridge.desktop.core.webdavSslContext
import app.localbridge.p2p.DesktopRemoteP2pDiagnosticsProvider
import app.localbridge.p2p.DesktopRemoteP2pHomeController
import app.localbridge.shared.DeviceIdentity
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.IncomingTransferInfo
import app.localbridge.shared.PairBenchmark
import app.localbridge.shared.RemoteP2pDiagnosticsProvider
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.TrustedPeerInfo
import app.localbridge.shared.core.LobbyOutgoingStore
import app.localbridge.shared.core.LobbyPorts
import app.localbridge.shared.core.OutgoingCheckpoint
import app.localbridge.shared.design.LobbyPaletteCollections
import app.localbridge.shared.formatFileSize
import app.localbridge.shared.screens.PairingRequestUi
import app.localbridge.shared.updater.DesktopUpdaterRuntime
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import javax.swing.SwingUtilities

enum class DesktopSection { DEVICES, TRANSFERS, SETTINGS }

/** Holds all desktop UI state and owns the receiver, discovery, pairing and send workers. */
class DesktopController(
    root: File = AppPaths.dataDir,
    val remoteP2pDiagnostics: RemoteP2pDiagnosticsProvider = DesktopRemoteP2pDiagnosticsProvider()
) {
    private val settingsStore = SettingsStore(root)
    private val historyStore = HistoryStore(root)
    private val identityStore = IdentityStore(root)
    private val benchmarkStore = BenchmarkStore(root)
    private val outgoingStore = LobbyOutgoingStore(File(root, "outgoing-checkpoints"))
    private val discovery = DesktopDiscoveryPort()
    val remoteP2pHome: DesktopRemoteP2pHomeController = DesktopRemoteP2pHomeController(
        dataDir = root,
        downloadRootProvider = { File(settings.downloadDir) },
        historyStore = historyStore,
        onHistoryUpdated = {
            historyDirty = true
            ui {
                history = historyStore.load()
                hasUnseenTransfers = historyStore.hasUnseen(history)
            }
        }
    )

    var settings by mutableStateOf(settingsStore.load())
        private set
    var history by mutableStateOf(historyStore.load())
        private set
    var discovered by mutableStateOf<List<DiscoveredDevice>>(emptyList())
        private set
    var trustedPeers by mutableStateOf(identityStore.peers())
        private set
    var serverPort by mutableStateOf<Int?>(null)
        private set
    var serverError by mutableStateOf<String?>(null)
        private set
    var receiverRunning by mutableStateOf(false)
        private set
    var serverUrl by mutableStateOf<String?>(null)
        private set
    var autoOffDeferred by mutableStateOf(false)
        private set
    var webdavTlsError by mutableStateOf<String?>(null)
        private set
    var incomingOffers by mutableStateOf<List<IncomingTransferInfo>>(emptyList())
        private set
    var pairingRequests by mutableStateOf<List<PairingRequestUi>>(emptyList())
        private set
    var pairCode by mutableStateOf<PairCodeUi?>(null)
        private set
    var sending by mutableStateOf(false)
        private set
    var busyDeviceKey by mutableStateOf<String?>(null)
        private set
    var notice by mutableStateOf<String?>(null)
        private set
    var section by mutableStateOf(DesktopSection.DEVICES)
        private set
    var hasUnseenTransfers by mutableStateOf(historyStore.hasUnseen())
        private set
    var benchmarkRunning by mutableStateOf(false)
        private set
    var benchmarkStatus by mutableStateOf("No benchmark run yet")
        private set
    var benchmarkLoopback by mutableStateOf(true)
        private set
    var benchmarkDevice by mutableStateOf<DiscoveredDevice?>(null)
        private set
    var benchmarkPayloadMiB by mutableStateOf(4)
        private set
    var benchmarkFile by mutableStateOf<File?>(null)
        private set
    var benchmarkPeer by mutableStateOf<PairBenchmark?>(null)
        private set
    var recentBenchmarks by mutableStateOf(
        benchmarkStore.load().sortedByDescending { it.testedAt }
    )
        private set

    private val identity: DeviceIdentity get() = identityStore.identity()
    private var server: TransferServer? = null
    @Volatile private var sendStateCache: SendUiState? = null
    var sendState by mutableStateOf<SendUiState?>(null)
        private set
    var resumableSends by mutableStateOf(outgoingStore.loadAll())
        private set

    @Volatile private var historyDirty = true
    @Volatile private var receiverActive = false
    private val lastActivityAt = AtomicLong(System.currentTimeMillis())
    private val autoOffScheduler: ScheduledExecutorService =
        Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "LoBBY-auto-off").apply { isDaemon = true }
        }
    private val pairCancel = AtomicBoolean(false)
    private val sendCancel = AtomicBoolean(false)
    private val sendPaused = AtomicBoolean(false)
    private val benchmarkRunId = AtomicLong(0L)
    private var benchmarkOperation: BenchmarkOperation? = null
    private val notifiedOffers = mutableSetOf<String>()
    private val notifiedPairs = mutableSetOf<String>()
    private var lastSendDevice: DiscoveredDevice? = null
    private var lastSendFiles: List<File> = emptyList()

    init {
        DesktopUpdaterRuntime.initialize(root)
        startServices()
        autoOffScheduler.scheduleWithFixedDelay({ checkAutoOff() }, 15L, 15L, TimeUnit.SECONDS)
    }

    fun identity(): DeviceIdentity = identity

    fun isTrusted(device: DiscoveredDevice): Boolean =
        device.deviceId?.let { id -> trustedPeers.any { it.deviceId == id } } == true

    fun navigate(target: DesktopSection) {
        section = target
        if (target == DesktopSection.TRANSFERS) {
            historyStore.markAllSeen()
            hasUnseenTransfers = false
        }
    }

    fun dismissNotice() {
        notice = null
    }

    fun showNotice(message: String) {
        notice = message
    }

    private fun startServices() {
        stopServices()
        val downloadDir = File(settings.downloadDir).apply { mkdirs() }
        val webdavAuth = if (settings.webdavRequireAuth) {
            // Keep the handler fail-closed if a stored config has blank
            // credentials; it rejects every request until credentials are set.
            DesktopWebdavHandler.Auth(settings.webdavUser, settings.webdavPassword)
        } else null
        val receiver = TransferServer(
            identityStore = identityStore,
            downloadDir = downloadDir,
            deviceName = settings.deviceName,
            historyStore = historyStore,
            port = settings.port,
            autoAcceptTrusted = settings.autoAcceptTrusted,
            autoAcceptAll = settings.autoAcceptAll,
            avatarId = settings.avatarId,
            avatarColorId = settings.avatarColorId,
            onTransferCompleted = { senderName, files ->
                historyDirty = true
                ui {
                    DesktopNotifier.notify(
                        "Transfer complete",
                        if (files.size == 1) "${files.first().name} from ${senderName.removePrefix("LoBBY-")}"
                        else "${files.size} files from ${senderName.removePrefix("LoBBY-")}"
                    )
                }
            },
            onActivity = {
                lastActivityAt.set(System.currentTimeMillis())
                if (autoOffDeferred) ui { autoOffDeferred = false }
            },
            webdavEnabled = settings.webdavEnabled,
            webdavDir = File(settings.webdavDir),
            webdavAuth = webdavAuth,
            webdavHttps = settings.webdavHttps,
            webdavKeystorePath = settings.webdavKeystorePath,
            webdavKeystorePassword = settings.webdavKeystorePassword,
            onWebdavUpload = { file ->
                historyDirty = true
                ui {
                    DesktopNotifier.notify(
                        "Browser upload received",
                        "${file.name} · ${formatFileSize(file.length())}"
                    )
                }
            }
        )
        receiver.onIncomingChanged = { historyDirty = true }
        receiver.onPairRequest = { ui { refreshPairRequests() } }
        server = receiver
        try {
            val actualPort = receiver.start(settings.port)
            serverPort = actualPort
            val securePort = if (receiver.webdavTlsActive) receiver.webdavTlsPort else null
            serverUrl = localUrl(securePort ?: actualPort, secure = securePort != null)
            webdavTlsError = receiver.webdavTlsError
            serverError = null
            receiverRunning = true
            receiverActive = true
            autoOffDeferred = false
            lastActivityAt.set(System.currentTimeMillis())
            discovery.advertise(
                port = actualPort,
                deviceName = settings.deviceName.take(50),
                sharePath = "/",
                deviceId = identity.deviceId,
                avatarId = settings.avatarId,
                avatarColorId = settings.avatarColorId
            )
            discovery.startDiscovery { devices -> ui { discovered = devices } }
        } catch (error: Exception) {
            serverError = error.message ?: "Could not start the LoBBY receiver"
            receiver.stop()
            server = null
            receiverRunning = false
            receiverActive = false
            serverUrl = null
            webdavTlsError = null
        }
    }

    private fun stopServices() {
        receiverActive = false
        autoOffDeferred = false
        discovery.stop()
        discovered = emptyList()
        server?.stop()
        server = null
        serverPort = null
        serverUrl = null
        receiverRunning = false
        webdavTlsError = null
        incomingOffers = emptyList()
        pairingRequests = emptyList()
    }

    fun startReceiver() {
        if (receiverActive) return
        startServices()
        if (receiverActive) notice = "Receiver started"
    }

    fun stopReceiver() {
        if (!receiverActive) return
        stopServices()
        notice = "Receiver stopped"
    }

    private fun checkAutoOff() {
        val minutes = settings.autoOffMinutes
        if (minutes <= 0 || !receiverActive) return
        val idleMs = System.currentTimeMillis() - lastActivityAt.get()
        if (idleMs < minutes * 60_000L) return
        val receiver = server ?: return
        if (receiver.hasActiveTransfers()) {
            ui { autoOffDeferred = true }
            return
        }
        ui {
            val current = server ?: return@ui
            if (!receiverActive || current.hasActiveTransfers()) {
                autoOffDeferred = true
                return@ui
            }
            stopServices()
            autoOffDeferred = false
            notice = "LoBBY turned off after $minutes min of inactivity"
        }
    }

    private fun localUrl(port: Int, secure: Boolean): String {
        val address = runCatching {
            NetworkInterface.getNetworkInterfaces().toList()
                .asSequence()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList().asSequence() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { it.isSiteLocalAddress }
                ?.hostAddress
        }.getOrNull() ?: "127.0.0.1"
        return LobbyPorts.webdavUrl(address, port, secure = secure)
    }

    /** Called from the Compose frame clock while the window is open. */
    fun refresh() {
        val receiver = server
        if (receiver != null) {
            val offers = receiver.pendingOffers()
            if (offers != incomingOffers) {
                incomingOffers = offers
                offers.filter { it.status == "pending" }.forEach { offer ->
                    if (notifiedOffers.add(offer.id)) {
                        val detail = if (offer.files.size == 1) offer.files.first().name
                        else "${offer.files.size} files · ${formatFileSize(offer.totalBytes)}"
                        DesktopNotifier.notify(
                            "Incoming from ${offer.senderName.removePrefix("LoBBY-")}",
                            detail
                        )
                    }
                }
                notifiedOffers.retainAll(offers.map { it.id }.toSet())
            }
            refreshPairRequests()
        }
        sendStateCache?.let { current ->
            if (sendState != current) sendState = current
        }
        if (historyDirty) {
            history = historyStore.load()
            hasUnseenTransfers = historyStore.hasUnseen(history)
            historyDirty = false
        }
    }

    private fun refreshPairRequests() {
        val pairs = server?.pendingPairRequests().orEmpty()
        if (pairs != pairingRequests) {
            pairingRequests = pairs
            pairs.forEach { request ->
                if (notifiedPairs.add(request.nonce)) {
                    DesktopNotifier.notify(
                        "Pairing request",
                        "${request.name.removePrefix("LoBBY-")} wants to pair · code ${request.code}"
                    )
                }
            }
            notifiedPairs.retainAll(pairs.map { it.nonce }.toSet())
        }
    }

    fun decidePairing(nonce: String, accept: Boolean) {
        val result = server?.decidePairing(nonce, accept) ?: "expired"
        notice = when {
            accept && result == "accepted" -> "Device paired"
            !accept && result == "declined" -> "Pairing declined"
            result == "expired" -> "That pairing request expired"
            else -> result
        }
        trustedPeers = identityStore.peers()
        refreshPairRequests()
    }

    fun decideTransfer(id: String, accept: Boolean) {
        val result = server?.decideTransfer(id, accept) ?: "expired"
        notice = when {
            accept && result == "accepted" -> "Receiving files…"
            !accept && result == "declined" -> "Transfer declined"
            result.startsWith("failed") -> result.removePrefix("failed: ")
            else -> result
        }
        refresh()
    }

    fun setTransferPaused(id: String, paused: Boolean) {
        val result = server?.setTransferPaused(id, paused) ?: "expired"
        notice = when (result) {
            "paused" -> "Transfer paused"
            "receiving", "accepted" -> "Transfer resumed"
            "expired" -> "Transfer is no longer active"
            else -> result
        }
        refresh()
    }

    fun pairDevice(device: DiscoveredDevice) {
        if (busyDeviceKey != null) return
        val key = deviceKey(device)
        busyDeviceKey = key
        pairCancel.set(false)
        pairCode = PairCodeUi(device.name.removePrefix("LoBBY-"), "")
        Thread({
            try {
                val peer = TransferClient(
                    identityStore,
                    settings.deviceName,
                    settings.avatarId,
                    settings.avatarColorId,
                    settings.transferTuning()
                ).pair(
                    device = device,
                    onCode = { code -> ui { pairCode = code } },
                    cancelled = { pairCancel.get() }
                )
                ui {
                    trustedPeers = identityStore.peers()
                    notice = "Paired with ${peer.name.removePrefix("LoBBY-")}"
                    pairCode = null
                    busyDeviceKey = null
                }
            } catch (error: Exception) {
                ui {
                    notice = if (pairCancel.get()) "Pairing cancelled" else error.message ?: "Pairing failed"
                    pairCode = null
                    busyDeviceKey = null
                }
            }
        }, "LoBBY-pairing").start()
    }

    fun cancelPairing() {
        pairCancel.set(true)
        pairCode = null
        busyDeviceKey = null
    }

    fun sendFiles(device: DiscoveredDevice, files: List<File>) {
        val selected = files.filter { it.isFile && it.canRead() }
        if (selected.isEmpty()) {
            notice = "Choose at least one readable file"
            return
        }
        if (sending) {
            notice = "A transfer is already running"
            return
        }
        sending = true
        sendCancel.set(false)
        sendPaused.set(false)
        lastSendDevice = device
        lastSendFiles = selected
        sendStateCache = SendUiState(
            deviceName = device.name,
            status = "Preparing…",
            totalBytes = selected.sumOf { it.length() },
            files = selected.map { SendFileUi(it.name, it.length()) }
        )
        navigate(DesktopSection.TRANSFERS)
        Thread({
            try {
                val outcome = TransferClient(
                    identityStore,
                    settings.deviceName,
                    settings.avatarId,
                    settings.avatarColorId,
                    settings.transferTuning(),
                    benchmarkStore,
                    outgoingStore
                ).send(
                    device = device,
                    files = selected,
                    onProgress = { state -> sendStateCache = state },
                    isPaused = { sendPaused.get() },
                    isCancelled = { sendCancel.get() }
                )
                val now = System.currentTimeMillis()
                outcome.files.forEach { file ->
                    historyStore.add(
                        TransferHistoryEntry(
                            id = outcome.transferId,
                            name = file.name,
                            sender = device.name.removePrefix("LoBBY-"),
                            size = file.length(),
                            mimeType = mimeTypeOf(file),
                            timestamp = now,
                            status = "completed",
                            uri = file.absolutePath,
                            direction = "out"
                        )
                    )
                }
                historyDirty = true
                ui {
                    resumableSends = outgoingStore.loadAll()
                    notice = "Sent ${outcome.files.size} file(s) to ${device.name.removePrefix("LoBBY-")}"
                    DesktopNotifier.notify(
                        "Transfer complete",
                        "Sent ${outcome.files.size} file(s) to ${device.name.removePrefix("LoBBY-")}"
                    )
                    sending = false
                }
            } catch (error: Exception) {
                ui {
                    resumableSends = outgoingStore.loadAll()
                    notice = if (sendCancel.get()) "Transfer cancelled" else error.message ?: "Transfer failed"
                    sending = false
                }
            }
        }, "LoBBY-send").start()
    }

    fun resumeSend(checkpoint: OutgoingCheckpoint) {
        if (sending) {
            notice = "A transfer is already running"
            return
        }
        sending = true
        sendCancel.set(false)
        sendPaused.set(false)
        sendStateCache = SendUiState(
            deviceName = checkpoint.receiverName,
            status = "Resuming…",
            totalBytes = checkpoint.totalBytes,
            files = checkpoint.files.map { SendFileUi(it.name, it.size) }
        )
        navigate(DesktopSection.TRANSFERS)
        Thread({
            try {
                val outcome = TransferClient(
                    identityStore,
                    settings.deviceName,
                    settings.avatarId,
                    settings.avatarColorId,
                    settings.transferTuning(),
                    benchmarkStore,
                    outgoingStore
                ).resume(
                    checkpoint = checkpoint,
                    onProgress = { state -> sendStateCache = state },
                    isPaused = { sendPaused.get() },
                    isCancelled = { sendCancel.get() },
                    resolveDevice = {
                        discovered.firstOrNull {
                            it.deviceId == checkpoint.receiverDeviceId && !it.host.startsWith("remotep2p://")
                        }
                    }
                )
                val now = System.currentTimeMillis()
                outcome.files.forEach { file ->
                    historyStore.add(
                        TransferHistoryEntry(
                            id = outcome.transferId,
                            name = file.name,
                            sender = checkpoint.receiverName.removePrefix("LoBBY-"),
                            size = file.length(),
                            mimeType = mimeTypeOf(file),
                            timestamp = now,
                            status = "completed",
                            uri = file.absolutePath,
                            direction = "out"
                        )
                    )
                }
                historyDirty = true
                ui {
                    resumableSends = outgoingStore.loadAll()
                    notice = "Resumed and sent ${outcome.files.size} file(s)"
                    DesktopNotifier.notify(
                        "Transfer complete",
                        "Sent ${outcome.files.size} file(s) to ${checkpoint.receiverName.removePrefix("LoBBY-")}"
                    )
                    sending = false
                }
            } catch (error: Exception) {
                ui {
                    resumableSends = outgoingStore.loadAll()
                    notice = if (sendCancel.get()) "Transfer cancelled" else error.message ?: "Resume failed"
                    sending = false
                }
            }
        }, "LoBBY-resume").start()
    }

    fun discardResumableSend(transferId: String) {
        outgoingStore.remove(transferId)
        resumableSends = outgoingStore.loadAll()
        notice = "Discarded saved transfer"
    }

    fun pauseSend() {
        sendPaused.set(true)
    }

    fun resumeSend() {
        sendPaused.set(false)
    }

    fun cancelSend() {
        sendCancel.set(true)
        sendPaused.set(false)
    }

    fun clearSendStatus() {
        sendStateCache = null
        sendState = null
    }

    fun retrySend() {
        val device = lastSendDevice ?: return
        val files = lastSendFiles
        if (files.isEmpty()) return
        clearSendStatus()
        sendFiles(device, files)
    }

    fun selectBenchmarkLoopback() {
        if (benchmarkRunning) return
        benchmarkLoopback = true
    }

    fun selectBenchmarkDevice(device: DiscoveredDevice) {
        if (benchmarkRunning) return
        benchmarkLoopback = false
        benchmarkDevice = device
    }

    fun selectBenchmarkSizeMiB(sizeMiB: Int) {
        if (benchmarkRunning) return
        benchmarkFile = null
        benchmarkPayloadMiB = sizeMiB.coerceIn(1, 16)
    }

    fun selectBenchmarkFile(file: File?) {
        if (benchmarkRunning) return
        benchmarkFile = file?.takeIf { it.isFile && it.canRead() }
    }

    fun clearBenchmarkFile() {
        if (benchmarkRunning) return
        benchmarkFile = null
    }

    fun runBenchmark() {
        if (benchmarkRunning) return
        val loopback = benchmarkLoopback
        val device = benchmarkDevice
        if (!loopback) {
            if (device == null) {
                notice = "Choose a benchmark target"
                return
            }
            if (!isTrusted(device)) {
                notice = "Pair this device before benchmarking"
                return
            }
        }
        lastActivityAt.set(System.currentTimeMillis())
        benchmarkRunning = true
        benchmarkPeer = null
        benchmarkStatus = if (loopback) {
            "Starting loopback benchmark…"
        } else {
            "Preparing network and receiver-storage tests…"
        }
        val runId = benchmarkRunId.incrementAndGet()
        val tuning = settings.transferTuning()
        val operation = TransferClient(
            identityStore,
            settings.deviceName,
            settings.avatarId,
            settings.avatarColorId,
            tuning,
            benchmarkStore
        ).runBenchmark(
            device = if (loopback) null else device,
            tuningInput = tuning,
            payloadSizeBytes = benchmarkPayloadMiB * 1024 * 1024,
            payloadFile = benchmarkFile,
            loopbackMode = loopback,
            onProgress = { message ->
                ui {
                    if (runId == benchmarkRunId.get() && benchmarkRunning) {
                        benchmarkStatus = message
                    }
                }
            },
            onFinished = { result, message ->
                ui {
                    if (runId != benchmarkRunId.get()) return@ui
                    benchmarkRunning = false
                    benchmarkOperation = null
                    benchmarkPeer = result
                    benchmarkStatus = message
                    if (result != null) {
                        recentBenchmarks = benchmarkStore.load().sortedByDescending { it.testedAt }
                        notice = message
                    }
                }
            }
        )
        benchmarkOperation = operation
    }

    fun cancelBenchmark() {
        benchmarkRunId.incrementAndGet()
        benchmarkOperation?.cancel()
        benchmarkOperation = null
        benchmarkRunning = false
        benchmarkStatus = "Benchmark cancelled"
    }

    fun applySettings(candidate: DesktopSettings): Boolean {
        val cleanName = candidate.deviceName.trim().ifBlank { AppPaths.defaultDeviceName }.take(80)
        val folder = File(candidate.downloadDir)
        if ((!folder.exists() && !folder.mkdirs()) || !folder.isDirectory || !folder.canWrite()) {
            notice = "That download folder is not writable"
            return false
        }
        val webdavFolder = File(candidate.webdavDir)
        if (candidate.webdavEnabled &&
            ((!webdavFolder.exists() && !webdavFolder.mkdirs()) || !webdavFolder.isDirectory || !webdavFolder.canRead())
        ) {
            notice = "That WebDAV folder is not readable"
            return false
        }
        if (candidate.webdavEnabled && candidate.webdavRequireAuth &&
            (candidate.webdavUser.isBlank() || candidate.webdavPassword.isBlank())
        ) {
            notice = "Enter a WebDAV username and password"
            return false
        }
        if (candidate.webdavEnabled && candidate.webdavHttps) {
            runCatching {
                webdavSslContext(candidate.webdavKeystorePath, candidate.webdavKeystorePassword)
            }.onFailure {
                notice = "HTTPS keystore: ${it.message ?: "could not be loaded"}"
                return false
            }
        }
        val updated = candidate.copy(
            deviceName = cleanName,
            avatarId = app.localbridge.shared.ProfileAvatarPreset.fromId(candidate.avatarId).id,
            avatarColorId = app.localbridge.shared.ProfileAvatarColorPreset.fromId(candidate.avatarColorId).id,
            downloadDir = folder.absolutePath,
            webdavDir = webdavFolder.absolutePath,
            autoOffMinutes = candidate.autoOffMinutes.coerceIn(0, 24 * 60),
            paletteId = LobbyPaletteCollections.normalizeId(candidate.paletteId)
        )
        settingsStore.save(updated)
        settings = updated
        notice = "Settings applied"
        startServices()
        return true
    }

    fun forgetPeer(peer: TrustedPeerInfo) {
        identityStore.forget(peer.deviceId)
        trustedPeers = identityStore.peers()
        notice = "Forgot ${peer.name.removePrefix("LoBBY-")}"
    }

    fun renamePeer(peer: TrustedPeerInfo, name: String): Boolean {
        val clean = name.trim().ifBlank { "LoBBY device" }.take(80)
        identityStore.rename(peer.deviceId, clean)
        trustedPeers = identityStore.peers()
        notice = "Renamed to ${clean.removePrefix("LoBBY-")}"
        return true
    }

    fun removeHistory(entry: TransferHistoryEntry) {
        historyStore.remove(entry.id, entry.name)
        history = historyStore.load()
    }

    fun clearHistory() {
        historyStore.clear()
        history = emptyList()
        hasUnseenTransfers = false
    }

    fun openDownloadFolder() {
        runCatching { java.awt.Desktop.getDesktop().open(File(settings.downloadDir)) }
            .onFailure { notice = "Could not open the download folder" }
    }

    fun copyText(text: String, label: String = "Copied") {
        runCatching {
            Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
        }.onSuccess { notice = label }.onFailure { notice = "Could not copy to the clipboard" }
    }

    fun openFile(entry: TransferHistoryEntry) {
        if (entry.uri.isBlank()) return
        val file = File(entry.uri)
        runCatching {
            if (file.isFile) java.awt.Desktop.getDesktop().open(file)
            else java.awt.Desktop.getDesktop().open(file.parentFile)
        }.onFailure { notice = "Could not open ${entry.name}" }
    }

    fun shutdown() {
        pairCancel.set(true)
        sendCancel.set(true)
        benchmarkRunId.incrementAndGet()
        benchmarkOperation?.cancel()
        benchmarkOperation = null
        autoOffScheduler.shutdownNow()
        remoteP2pHome.release()
        stopServices()
        DesktopNotifier.dispose()
    }

    companion object {
        fun deviceKey(device: DiscoveredDevice): String =
            device.deviceId ?: "${device.host}:${device.port}:${device.name}"
    }

    private fun ui(block: () -> Unit) {
        SwingUtilities.invokeLater(block)
    }
}

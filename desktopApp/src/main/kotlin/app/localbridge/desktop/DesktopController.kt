package app.localbridge.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.localbridge.desktop.core.AppPaths
import app.localbridge.desktop.core.DesktopDiscoveryPort
import app.localbridge.desktop.core.DesktopSettings
import app.localbridge.desktop.core.HistoryStore
import app.localbridge.desktop.core.IdentityStore
import app.localbridge.desktop.core.IncomingOfferUi
import app.localbridge.desktop.core.LocalIdentity
import app.localbridge.desktop.core.PairCodeUi
import app.localbridge.desktop.core.PairingRequestUi
import app.localbridge.desktop.core.SendUiState
import app.localbridge.desktop.core.SettingsStore
import app.localbridge.desktop.core.TransferClient
import app.localbridge.desktop.core.TransferServer
import app.localbridge.desktop.core.TrustedPeer
import app.localbridge.desktop.core.mimeTypeOf
import app.localbridge.shared.DiscoveredDevice
import app.localbridge.shared.TransferHistoryEntry
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingUtilities

enum class DesktopSection { DEVICES, TRANSFERS, SETTINGS }

/** Holds all desktop UI state and owns the receiver, discovery, pairing and send workers. */
class DesktopController(root: File = AppPaths.dataDir) {
    private val settingsStore = SettingsStore(root)
    private val historyStore = HistoryStore(root)
    private val identityStore = IdentityStore(root)
    private val discovery = DesktopDiscoveryPort()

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
    var incomingOffers by mutableStateOf<List<IncomingOfferUi>>(emptyList())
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

    private val identity: LocalIdentity get() = identityStore.identity()
    private var server: TransferServer? = null
    @Volatile private var sendStateCache: SendUiState? = null
    var sendState by mutableStateOf<SendUiState?>(null)
        private set

    @Volatile private var historyDirty = true
    private val pairCancel = AtomicBoolean(false)
    private val sendCancel = AtomicBoolean(false)
    private val sendPaused = AtomicBoolean(false)
    private val notifiedOffers = mutableSetOf<String>()
    private val notifiedPairs = mutableSetOf<String>()

    init {
        startServices()
    }

    fun identity(): LocalIdentity = identity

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

    private fun startServices() {
        stopServices()
        val downloadDir = File(settings.downloadDir).apply { mkdirs() }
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
            }
        )
        receiver.onIncomingChanged = { historyDirty = true }
        receiver.onPairRequest = { ui { refreshPairRequests() } }
        server = receiver
        try {
            val actualPort = receiver.start(settings.port)
            serverPort = actualPort
            serverError = null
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
        }
    }

    private fun stopServices() {
        discovery.stop()
        discovered = emptyList()
        server?.stop()
        server = null
        serverPort = null
        incomingOffers = emptyList()
        pairingRequests = emptyList()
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
                        else "${offer.files.size} files · ${app.localbridge.desktop.core.formatBytes(offer.totalBytes)}"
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
                        "${request.peerName.removePrefix("LoBBY-")} wants to pair · code ${request.code}"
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
                    settings.avatarColorId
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
        sendStateCache = SendUiState(
            deviceName = device.name,
            status = "Preparing…",
            totalBytes = selected.sumOf { it.length() }
        )
        navigate(DesktopSection.TRANSFERS)
        Thread({
            try {
                val outcome = TransferClient(
                    identityStore,
                    settings.deviceName,
                    settings.avatarId,
                    settings.avatarColorId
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
                            uri = "",
                            direction = "out"
                        )
                    )
                }
                historyDirty = true
                ui {
                    notice = "Sent ${outcome.files.size} file(s) to ${device.name.removePrefix("LoBBY-")}"
                    DesktopNotifier.notify(
                        "Transfer complete",
                        "Sent ${outcome.files.size} file(s) to ${device.name.removePrefix("LoBBY-")}"
                    )
                    sending = false
                }
            } catch (error: Exception) {
                ui {
                    notice = if (sendCancel.get()) "Transfer cancelled" else error.message ?: "Transfer failed"
                    sending = false
                }
            }
        }, "LoBBY-send").start()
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

    fun applySettings(
        deviceName: String,
        downloadDir: String,
        autoAcceptTrusted: Boolean,
        autoAcceptAll: Boolean,
        avatarId: String? = null,
        avatarColorId: String? = null
    ): Boolean {
        val cleanName = deviceName.trim().ifBlank { AppPaths.defaultDeviceName }.take(80)
        val folder = File(downloadDir)
        if ((!folder.exists() && !folder.mkdirs()) || !folder.isDirectory || !folder.canWrite()) {
            notice = "That download folder is not writable"
            return false
        }
        val updated = settings.copy(
            deviceName = cleanName,
            avatarId = app.localbridge.shared.ProfileAvatarPreset.fromId(avatarId ?: settings.avatarId).id,
            avatarColorId = app.localbridge.shared.ProfileAvatarColorPreset.fromId(
                avatarColorId ?: settings.avatarColorId
            ).id,
            downloadDir = folder.absolutePath,
            autoAcceptTrusted = autoAcceptTrusted,
            autoAcceptAll = autoAcceptAll
        )
        settingsStore.save(updated)
        settings = updated
        notice = "Settings applied"
        startServices()
        return true
    }

    fun forgetPeer(peer: TrustedPeer) {
        identityStore.forget(peer.deviceId)
        trustedPeers = identityStore.peers()
        notice = "Forgot ${peer.name.removePrefix("LoBBY-")}"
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

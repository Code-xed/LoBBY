package app.localbridge.p2p

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import app.localbridge.ConfigBackupStore
import app.localbridge.TransferHistoryStore
import app.localbridge.shared.TransferHistoryEntry
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.localbridge.p2p.ffi.ConnectivityConfigInfo
import app.localbridge.p2p.ffi.DhtDiscoveryConfigInfo
import app.localbridge.p2p.ffi.IncomingTransferOfferInfo
import app.localbridge.p2p.ffi.P2pNode
import app.localbridge.p2p.ffi.PeerConnection
import app.localbridge.p2p.ffi.RevokedPeerInfo
import app.localbridge.p2p.ffi.TransferHandle
import app.localbridge.p2p.ffi.TrustSnapshotInfo
import app.localbridge.p2p.ffi.TrustedDeviceInfo
import app.localbridge.p2p.ffi.inspectInvitation
import app.localbridge.p2p.ffi.inspectManifest
import app.localbridge.shared.RemoteP2pActiveTransferUi
import app.localbridge.shared.RemoteP2pHomeController
import app.localbridge.shared.RemoteP2pIncomingOfferUi
import app.localbridge.shared.RemoteP2pManifestPreview
import app.localbridge.shared.RemoteP2pPeerUi
import app.localbridge.shared.RemoteP2pUiState
import app.localbridge.shared.extractRemoteP2pToken
import app.localbridge.shared.formatFileSize
import java.io.File
import java.net.Inet6Address
import java.net.NetworkInterface
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

/**
 * Android Home controller backed directly by the bundled Rust `lobby_p2p_ffi`
 * node. Caches open direct QUIC connections for fast pings (~100 ms), keeps
 * Stop/Revoke unlocked even if a peer hangs, and supports LAN-style push
 * transfer offers with Accept/Decline popups and live progress/pause/cancel.
 */
class AndroidRemoteP2pHomeController(
    private val context: Context,
    private val onHistoryUpdated: () -> Unit = {}
) : RemoteP2pHomeController {
    override val available: Boolean = true

    override var state: RemoteP2pUiState by mutableStateOf(RemoteP2pUiState())
        private set

    @Volatile
    private var node: P2pNode? = null

    @Volatile
    private var activeHandle: TransferHandle? = null

    private val peerAddresses = ConcurrentHashMap<String, List<String>>()
    private val peerConnections = ConcurrentHashMap<String, PeerConnection>()

    private val storageDir: File
        get() = File(context.filesDir, "remote_p2p").apply { mkdirs() }

    private val identityKeyFile: File
        get() = File(storageDir, "ed25519.key")

    private val trustSnapshotFile: File
        get() = File(storageDir, "trust_snapshot.json")

    private val shareCacheDir: File
        get() = File(context.cacheDir, "remote_p2p_shares").apply { mkdirs() }

    override fun setInternetDiscovery(enabled: Boolean) {
        state = state.copy(
            internetDiscoveryEnabled = enabled,
            status = if (state.running) "Restart node to apply change" else state.status
        )
    }

    override suspend fun toggleNode() {
        if (node != null) stopNode() else startNode()
    }

    override suspend fun ensureRunning() {
        if (node == null && !state.startingOrStopping) startNode()
    }

    private suspend fun startNode() {
        val wantInternet = state.internetDiscoveryEnabled
        state = state.copy(
            startingOrStopping = true,
            lastError = null,
            status = "Starting Direct P2P node…"
        )
        try {
            val started = withContext(Dispatchers.IO) {
                val existingKey = identityKeyFile.takeIf { it.isFile && it.length() == 32L }?.readBytes()
                val loaded = loadPersistedState()
                peerAddresses.clear()
                peerAddresses.putAll(loaded.second)

                var dhtActive = false
                val created = if (wantInternet) {
                    try {
                        val discovery = DhtDiscoveryConfigInfo(
                            bootstrapNodes = emptyList(),
                            publish = true,
                            maxRecordAgeSecs = 1800uL,
                            resolveTimeoutSecs = 10uL,
                            republishIntervalSecs = 600uL
                        )
                        val connectivity = ConnectivityConfigInfo(
                            enablePortmapper = true,
                            holePunchAttempts = 4u,
                            holePunchIntervalMs = 250uL,
                            attemptTimeoutMs = 2000uL,
                            totalTimeoutMs = 8000uL
                        )
                        P2pNode.newWithNatTraversal(
                            existingKey,
                            emptyList(),
                            emptyList(),
                            discovery,
                            connectivity
                        ).also { dhtActive = true }
                    } catch (_: Throwable) {
                        P2pNode.bindDirect(existingKey, emptyList(), emptyList())
                    }
                } else {
                    P2pNode.bindDirect(existingKey, emptyList(), emptyList())
                }

                if (existingKey == null) {
                    identityKeyFile.writeBytes(created.exportSecretKey())
                }
                loaded.first?.let { created.importTrustSnapshot(it) }

                val rawAddr = created.localAddress()
                val advertised = collectReachableSocketAddrs(rawAddr.socketAddrs)
                val peers = buildPeerList(created)
                Triple(created, Pair(rawAddr.peerId, advertised), Pair(peers, dhtActive))
            }
            val (created, idAndAddrs, peersAndDht) = started
            node = created
            val (peerId, addrs) = idAndAddrs
            val (peers, dhtActive) = peersAndDht
            val modeLabel = if (dhtActive) "DHT + UPnP active" else "Direct LAN/IP"
            state = state.copy(
                running = true,
                startingOrStopping = false,
                pingingPeerId = null,
                sendingToPeerId = null,
                peerId = peerId,
                listenAddrs = addrs,
                trustedPeers = peers,
                status = "Live · $modeLabel · ${peers.size} paired",
                lastError = null
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Failed to start node", failure)
        }
    }

    private suspend fun stopNode() {
        activeHandle?.cancel()
        val active = node
        node = null
        activeHandle = null
        state = state.copy(
            running = false,
            startingOrStopping = true,
            pingingPeerId = null,
            sendingToPeerId = null,
            activeTransfer = null,
            incomingOffers = emptyList(),
            status = "Stopping node…"
        )
        try {
            withContext(Dispatchers.IO) {
                closeAllConnections()
                if (active != null) {
                    persistState(active)
                    active.shutdown()
                }
            }
        } catch (_: Throwable) {
        } finally {
            state = state.copy(
                running = false,
                startingOrStopping = false,
                status = "Offline · Tap Start node",
                lastError = null
            )
        }
    }

    override suspend fun refreshPeers() {
        val active = node ?: return
        val previousIds = state.trustedPeers.map { it.peerId }.toSet()
        val previousStatusById = state.trustedPeers.associate { it.peerId to it.lastStatus }
        try {
            val polled = withContext(Dispatchers.IO) {
                val list = buildPeerList(active)
                val newlyAdded = list.firstOrNull { it.peerId !in previousIds }
                if (newlyAdded != null) persistState(active)
                val offers = active.takePendingOffers().map { offer ->
                    RemoteP2pIncomingOfferUi(
                        senderPeerId = offer.senderPeerId,
                        rootHashHex = offer.rootHashHex,
                        fileName = offer.fileName,
                        fileSize = offer.fileSize.toLong(),
                        chunkSize = offer.chunkSize.toInt(),
                        chunkCount = offer.chunkCount.toInt()
                    )
                }
                Triple(list, newlyAdded, offers)
            }
            val (list, newlyAdded, newOffers) = polled
            val merged = list.map { peer ->
                peer.copy(lastStatus = previousStatusById[peer.peerId].orEmpty())
            }
            val combinedOffers = if (newOffers.isEmpty()) {
                state.incomingOffers
            } else {
                (state.incomingOffers + newOffers).distinctBy { it.senderPeerId to it.rootHashHex }
            }
            when {
                newlyAdded != null -> state = state.copy(
                    trustedPeers = merged,
                    incomingOffers = combinedOffers,
                    recentlyPairedPeerId = newlyAdded.peerId,
                    status = "Paired with ${shortPeerId(newlyAdded.peerId)}!"
                )
                merged.size != previousIds.size || newOffers.isNotEmpty() -> state = state.copy(
                    trustedPeers = merged,
                    incomingOffers = combinedOffers
                )
            }
        } catch (_: Throwable) {
        }
    }

    override suspend fun createInvitation(): String? {
        val active = requireRunningNode() ?: return null
        state = state.copy(lastError = null, status = "Creating invite…")
        return try {
            val (token, addrs) = withContext(Dispatchers.IO) {
                val bound = active.localAddress().socketAddrs
                val reachable = collectReachableSocketAddrs(bound)
                val generated = if (reachable.isNotEmpty()) {
                    active.createInvitationWithAddrs(reachable, 600uL)
                } else {
                    active.createInvitation()
                }
                Pair(generated, reachable)
            }
            state = state.copy(
                listenAddrs = addrs.ifEmpty { state.listenAddrs },
                lastInvitation = token,
                status = "Waiting for peer to accept invite…"
            )
            token
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Could not create invite", failure)
            null
        }
    }

    override suspend fun acceptInvitation(rawTokenOrLink: String) {
        val active = requireRunningNode() ?: return
        val token = extractRemoteP2pToken(rawTokenOrLink, "lobby-pair-v1:")
        state = state.copy(lastError = null, status = "Pairing directly…")
        try {
            val (peers, inviterId) = withContext(Dispatchers.IO) {
                withTimeout(12_000) {
                    val inviteInfo = inspectInvitation(token)
                    active.acceptInvitation(token)
                    if (inviteInfo.socketAddrs.isNotEmpty()) {
                        peerAddresses[inviteInfo.inviterPeerId] = inviteInfo.socketAddrs
                    }
                    persistState(active)
                    Pair(buildPeerList(active), inviteInfo.inviterPeerId)
                }
            }
            state = state.copy(
                trustedPeers = peers,
                recentlyPairedPeerId = inviterId,
                status = "Paired with ${shortPeerId(inviterId)}!"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Pairing failed", failure)
        }
    }

    override suspend fun pingPeer(peerId: String) {
        val active = requireRunningNode() ?: return
        state = state.copy(pingingPeerId = peerId, lastError = null)
        try {
            val reply = withContext(Dispatchers.IO) {
                withTimeout(8_000) {
                    val conn = getOrConnect(active, peerId)
                    try {
                        val isDirect = conn.isDirect()
                        val pong = conn.ping("lobby-ping".encodeToByteArray())
                        Pair(isDirect, pong.roundTripMicros)
                    } catch (err: Throwable) {
                        evictConnection(peerId)
                        throw err
                    }
                }
            }
            val (isDirect, rttMicros) = reply
            val ms = rttMicros.toLong() / 1000.0
            val formattedRtt = if (rttMicros < 1000uL) "${rttMicros} µs" else String.format("%.1f ms", ms)
            val peerLine = if (isDirect) "Direct · $formattedRtt" else "Non-direct rejected"
            state = state.copy(
                pingingPeerId = null,
                trustedPeers = state.trustedPeers.map {
                    if (it.peerId == peerId) it.copy(lastStatus = peerLine) else it
                },
                status = "Ping: $peerLine"
            )
        } catch (cancelled: CancellationException) {
            state = state.copy(pingingPeerId = null)
            throw cancelled
        } catch (failure: Throwable) {
            val msg = failure.message ?: "timed out"
            state = state.copy(
                pingingPeerId = null,
                trustedPeers = state.trustedPeers.map {
                    if (it.peerId == peerId) it.copy(lastStatus = "Unreachable ($msg)") else it
                },
                lastError = msg,
                status = "Ping failed: $msg"
            )
        }
    }

    override suspend fun revokePeer(peerId: String) {
        val active = requireRunningNode() ?: return
        state = state.copy(
            pingingPeerId = if (state.pingingPeerId == peerId) null else state.pingingPeerId,
            sendingToPeerId = if (state.sendingToPeerId == peerId) null else state.sendingToPeerId,
            incomingOffers = state.incomingOffers.filterNot { it.senderPeerId == peerId },
            lastError = null
        )
        try {
            val peers = withContext(Dispatchers.IO) {
                evictConnection(peerId)
                active.revokePeer(peerId)
                peerAddresses.remove(peerId)
                persistState(active)
                buildPeerList(active)
            }
            state = state.copy(
                trustedPeers = peers,
                status = "Removed peer ${shortPeerId(peerId)}"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Remove failed", failure)
        }
    }

    suspend fun sendPickedUriToPeer(uri: Uri, peerId: String) {
        val active = requireRunningNode() ?: return
        state = state.copy(
            sendingToPeerId = peerId,
            lastError = null,
            status = "Preparing file offer…"
        )
        try {
            val (safeName, sentSize) = withContext(Dispatchers.IO) {
                val name = sanitizeFileName(queryDisplayName(uri) ?: "shared-file.bin")
                val target = File(shareCacheDir, name)
                val input = context.contentResolver.openInputStream(uri)
                    ?: error("Could not read selected file")
                input.use { src ->
                    target.outputStream().use { dst -> src.copyTo(dst) }
                }
                val token = active.shareFile(target.absolutePath)
                withTimeout(12_000) {
                    val conn = getOrConnect(active, peerId)
                    try {
                        conn.sendTransferOffer(token)
                    } catch (err: Throwable) {
                        evictConnection(peerId)
                        throw err
                    }
                }
                recordHistory(
                    fileName = name,
                    peerId = peerId,
                    size = target.length(),
                    uri = uri.toString(),
                    direction = "out"
                )
                Pair(name, target.length())
            }
            onHistoryUpdated()
            state = state.copy(
                sendingToPeerId = null,
                status = "Offered $safeName (${formatFileSize(sentSize)}) to ${shortPeerId(peerId)}"
            )
        } catch (cancelled: CancellationException) {
            state = state.copy(sendingToPeerId = null)
            throw cancelled
        } catch (failure: Throwable) {
            state = state.copy(sendingToPeerId = null)
            fail("Send failed", failure)
        }
    }

    override suspend fun acceptIncomingOffer(offer: RemoteP2pIncomingOfferUi) {
        val active = requireRunningNode() ?: return
        state = state.copy(
            incomingOffers = state.incomingOffers.filterNot {
                it.senderPeerId == offer.senderPeerId && it.rootHashHex == offer.rootHashHex
            }
        )
        val safeName = sanitizeFileName(offer.fileName)
        runTrackedDownload(
            fileName = safeName,
            senderPeerId = offer.senderPeerId,
            totalBytes = offer.fileSize,
            totalChunks = offer.chunkCount.toLong()
        ) { handle ->
            val outDir = resolveDownloadDir()
            val target = File(outDir, safeName)
            val ffiOffer = IncomingTransferOfferInfo(
                senderPeerId = offer.senderPeerId,
                rootHashHex = offer.rootHashHex,
                fileName = safeName,
                fileSize = offer.fileSize.toULong(),
                chunkSize = offer.chunkSize.toUInt(),
                chunkCount = offer.chunkCount.toUInt()
            )
            val conn = getOrConnect(active, offer.senderPeerId)
            conn.downloadOfferWithHandle(ffiOffer, target.absolutePath, handle)
        }
    }

    override fun declineIncomingOffer(offer: RemoteP2pIncomingOfferUi) {
        state = state.copy(
            incomingOffers = state.incomingOffers.filterNot {
                it.senderPeerId == offer.senderPeerId && it.rootHashHex == offer.rootHashHex
            },
            status = "Declined ${offer.fileName}"
        )
    }

    suspend fun sharePickedUri(uri: Uri) {
        val active = requireRunningNode() ?: return
        state = state.copy(lastError = null, status = "Preparing signed manifest…")
        try {
            val result = withContext(Dispatchers.IO) {
                val safeName = sanitizeFileName(queryDisplayName(uri) ?: "shared-file.bin")
                val target = File(shareCacheDir, safeName)
                val input = context.contentResolver.openInputStream(uri)
                    ?: error("Could not read selected file")
                input.use { src ->
                    target.outputStream().use { dst -> src.copyTo(dst) }
                }
                val token = active.shareFile(target.absolutePath)
                Pair(safeName, token)
            }
            val (safeName, token) = result
            state = state.copy(
                lastManifest = token,
                lastSharedFileName = safeName,
                status = "Ready to share $safeName"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Share failed", failure)
        }
    }

    override fun previewManifest(rawTokenOrLink: String) {
        val token = extractRemoteP2pToken(rawTokenOrLink, "lobby-file-v1:")
        if (!token.startsWith("lobby-file-v1:")) {
            state = state.copy(pendingManifest = null)
            return
        }
        try {
            val info = inspectManifest(token)
            state = state.copy(
                pendingManifest = RemoteP2pManifestPreview(
                    token = token,
                    ownerPeerId = info.ownerPeerId,
                    fileName = info.fileName,
                    fileSize = info.fileSize.toLong(),
                    totalChunks = info.totalChunks.toLong()
                ),
                lastError = null
            )
        } catch (failure: Throwable) {
            state = state.copy(
                pendingManifest = null,
                lastError = "Invalid manifest: ${failure.message ?: "check token"}"
            )
        }
    }

    override suspend fun downloadManifest(rawTokenOrLink: String) {
        val active = requireRunningNode() ?: return
        val token = extractRemoteP2pToken(rawTokenOrLink, "lobby-file-v1:")
        val info = try {
            withContext(Dispatchers.IO) { inspectManifest(token) }
        } catch (failure: Throwable) {
            fail("Invalid manifest", failure)
            return
        }
        val safeName = sanitizeFileName(info.fileName)
        runTrackedDownload(
            fileName = safeName,
            senderPeerId = info.ownerPeerId,
            totalBytes = info.fileSize.toLong(),
            totalChunks = info.totalChunks.toLong()
        ) { handle ->
            val outDir = resolveDownloadDir()
            val target = File(outDir, safeName)
            val conn = getOrConnect(active, info.ownerPeerId)
            conn.downloadFileWithHandle(token, target.absolutePath, handle)
        }
    }

    private suspend fun runTrackedDownload(
        fileName: String,
        senderPeerId: String,
        totalBytes: Long,
        totalChunks: Long,
        block: suspend (TransferHandle) -> app.localbridge.p2p.ffi.DownloadReportInfo
    ) {
        val handle = TransferHandle()
        activeHandle = handle
        state = state.copy(
            lastError = null,
            status = "Downloading $fileName…",
            activeTransfer = RemoteP2pActiveTransferUi(
                fileName = fileName,
                bytesDone = 0L,
                totalBytes = totalBytes,
                chunksDone = 0L,
                totalChunks = totalChunks
            )
        )
        val startTimeNanos = System.nanoTime()
        var baselineBytes = -1L

        try {
            val report = coroutineScope {
                val poller = launch(Dispatchers.IO) {
                    while (isActive) {
                        delay(150)
                        val snap = handle.snapshot()
                        val doneBytes = snap.bytesDone.toLong()
                        if (baselineBytes < 0L) baselineBytes = doneBytes
                        val elapsedSec = ((System.nanoTime() - startTimeNanos) / 1_000_000_000.0)
                            .coerceAtLeast(0.1)
                        val transferred = (doneBytes - baselineBytes).coerceAtLeast(0L)
                        val speed = if (snap.paused) 0.0 else transferred / elapsedSec
                        val remaining = (totalBytes - doneBytes).coerceAtLeast(0L)
                        val eta = if (speed > 1.0 && !snap.paused) (remaining / speed).toLong() else -1L
                        val ui = RemoteP2pActiveTransferUi(
                            fileName = fileName,
                            bytesDone = doneBytes,
                            totalBytes = totalBytes,
                            chunksDone = snap.chunksDone.toLong(),
                            totalChunks = totalChunks,
                            resumedChunks = snap.resumedChunks.toLong(),
                            speedBytesPerSec = speed,
                            etaSeconds = eta,
                            paused = snap.paused
                        )
                        withContext(Dispatchers.Main) {
                            state = state.copy(activeTransfer = ui)
                        }
                    }
                }
                try {
                    withContext(Dispatchers.IO) { block(handle) }
                } finally {
                    poller.cancel()
                }
            }
            val savedFile = File(report.outputPath)
            val savedName = savedFile.name
            withContext(Dispatchers.IO) {
                recordHistory(
                    fileName = savedName,
                    peerId = senderPeerId,
                    size = report.fileSize.toLong(),
                    uri = savedFile.toURI().toString(),
                    direction = "in"
                )
            }
            onHistoryUpdated()
            state = state.copy(
                activeTransfer = null,
                status = "Saved $savedName (${formatFileSize(report.fileSize.toLong())}, verified)"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            val wasCancelled = handle.isCancelled()
            state = state.copy(
                activeTransfer = null,
                lastError = if (wasCancelled) null else (failure.message ?: "Download failed"),
                status = if (wasCancelled) {
                    "Cancelled $fileName · Saved for resume"
                } else {
                    "Download failed: ${failure.message ?: failure::class.simpleName}"
                }
            )
        } finally {
            activeHandle = null
        }
    }

    override fun togglePauseActiveTransfer() {
        val handle = activeHandle ?: return
        if (handle.isPaused()) handle.resume() else handle.pause()
    }

    override fun cancelActiveTransfer() {
        activeHandle?.cancel()
    }

    override fun clearPendingManifest() {
        state = state.copy(pendingManifest = null)
    }

    override fun clearRecentlyPaired() {
        state = state.copy(recentlyPairedPeerId = null)
    }

    override fun release() {
        activeHandle?.cancel()
        activeHandle = null
        val active = node ?: return
        node = null
        runBlocking(Dispatchers.IO) {
            try {
                closeAllConnections()
                persistState(active)
                active.shutdown()
            } catch (_: Throwable) {
            }
        }
    }

    private suspend fun getOrConnect(active: P2pNode, peerId: String): PeerConnection {
        peerConnections[peerId]?.let { existing ->
            return existing
        }
        val fresh = connectSmart(active, peerId)
        peerConnections[peerId] = fresh
        return fresh
    }

    private fun evictConnection(peerId: String) {
        val removed = peerConnections.remove(peerId) ?: return
        try {
            removed.closeConnection()
        } catch (_: Throwable) {
        }
    }

    private fun closeAllConnections() {
        val iterator = peerConnections.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            try {
                entry.value.closeConnection()
            } catch (_: Throwable) {
            }
            iterator.remove()
        }
    }

    private suspend fun connectSmart(active: P2pNode, peerId: String): PeerConnection {
        val known = peerAddresses[peerId].orEmpty()
        if (known.isNotEmpty()) {
            try {
                return active.connect(peerId, known)
            } catch (directErr: Throwable) {
                if (!state.internetDiscoveryEnabled) throw directErr
            }
        }
        return active.connectPeer(peerId)
    }

    private fun buildPeerList(active: P2pNode): List<RemoteP2pPeerUi> =
        active.trustedDevices().map { device ->
            RemoteP2pPeerUi(
                peerId = device.peerId,
                pairedAtUnixSecs = device.pairedAtUnixSecs.toLong(),
                knownAddrs = peerAddresses[device.peerId].orEmpty()
            )
        }

    private fun collectReachableSocketAddrs(boundSockets: List<String>): List<String> {
        val ports = linkedSetOf<Int>()
        val candidates = linkedSetOf<String>()

        for (raw in boundSockets) {
            val port = raw.substringAfterLast(':', "").toIntOrNull() ?: continue
            if (port in 1..65535) ports += port
            val host = raw.substringBeforeLast(':').trim('[', ']')
            if (host != "0.0.0.0" && host != "::" && !host.startsWith("127.")) {
                candidates += raw
            }
        }

        if (ports.isNotEmpty()) {
            try {
                val ifaces = NetworkInterface.getNetworkInterfaces()
                while (ifaces != null && ifaces.hasMoreElements()) {
                    val iface = ifaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr.isLoopbackAddress || addr.isAnyLocalAddress || addr.isMulticastAddress) {
                            continue
                        }
                        if (addr is Inet6Address && addr.isLinkLocalAddress) continue
                        val rawHost = addr.hostAddress?.substringBefore('%') ?: continue
                        for (port in ports) {
                            candidates += if (addr is Inet6Address) "[$rawHost]:$port" else "$rawHost:$port"
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }
        return candidates.toList()
    }

    private fun requireRunningNode(): P2pNode? {
        val active = node
        if (active == null) {
            state = state.copy(lastError = "Tap Start node first", status = "Node is offline")
        }
        return active
    }

    private fun fail(prefix: String, failure: Throwable) {
        val detail = failure.message ?: failure::class.simpleName ?: "unknown error"
        state = state.copy(
            startingOrStopping = false,
            lastError = detail,
            status = "$prefix: $detail"
        )
    }

    private fun persistState(active: P2pNode) {
        val snapshot = active.exportTrustSnapshot()
        val json = JSONObject().apply {
            put("version", snapshot.version.toInt())
            put(
                "trusted",
                JSONArray().apply {
                    snapshot.trustedDevices.forEach { d ->
                        put(
                            JSONObject()
                                .put("peerId", d.peerId)
                                .put("pairedAtUnixSecs", d.pairedAtUnixSecs.toLong())
                        )
                    }
                }
            )
            put(
                "revoked",
                JSONArray().apply {
                    snapshot.revokedPeers.forEach { r ->
                        put(
                            JSONObject()
                                .put("peerId", r.peerId)
                                .put("revokedAtUnixSecs", r.revokedAtUnixSecs.toLong())
                        )
                    }
                }
            )
            put("nonces", JSONArray().apply { snapshot.consumedInvitationNonces.forEach { put(it) } })
            put(
                "peerAddrs",
                JSONObject().apply {
                    peerAddresses.forEach { (peer, addrs) -> put(peer, JSONArray(addrs)) }
                }
            )
        }
        trustSnapshotFile.writeText(json.toString())
    }

    private fun loadPersistedState(): Pair<TrustSnapshotInfo?, Map<String, List<String>>> {
        if (!trustSnapshotFile.isFile) return Pair(null, emptyMap())
        return try {
            val json = JSONObject(trustSnapshotFile.readText())
            val trusted = mutableListOf<TrustedDeviceInfo>()
            json.optJSONArray("trusted")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    trusted += TrustedDeviceInfo(
                        peerId = item.getString("peerId"),
                        pairedAtUnixSecs = item.optLong("pairedAtUnixSecs", 0L).toULong()
                    )
                }
            }
            val revoked = mutableListOf<RevokedPeerInfo>()
            json.optJSONArray("revoked")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val item = arr.getJSONObject(i)
                    revoked += RevokedPeerInfo(
                        peerId = item.getString("peerId"),
                        revokedAtUnixSecs = item.optLong("revokedAtUnixSecs", 0L).toULong()
                    )
                }
            }
            val nonces = mutableListOf<String>()
            json.optJSONArray("nonces")?.let { arr ->
                for (i in 0 until arr.length()) nonces += arr.getString(i)
            }
            val addrMap = mutableMapOf<String, List<String>>()
            json.optJSONObject("peerAddrs")?.let { obj ->
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val arr = obj.optJSONArray(key) ?: continue
                    val list = mutableListOf<String>()
                    for (i in 0 until arr.length()) list += arr.getString(i)
                    if (list.isNotEmpty()) addrMap[key] = list
                }
            }
            Pair(
                TrustSnapshotInfo(
                    version = json.optInt("version", 1).toUInt(),
                    trustedDevices = trusted,
                    revokedPeers = revoked,
                    consumedInvitationNonces = nonces
                ),
                addrMap
            )
        } catch (_: Throwable) {
            Pair(null, emptyMap())
        }
    }

    private fun queryDisplayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }

    private fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        val cleaned = base.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return cleaned.ifBlank { "shared-file.bin" }.trimStart('.').ifBlank { "shared-file.bin" }
    }

    private fun resolveDownloadDir(): File {
        val publicDir = try {
            File(ConfigBackupStore.ensureDefaultShareFolder(), "P2P").apply { mkdirs() }
        } catch (_: Throwable) {
            null
        }
        if (publicDir != null && publicDir.exists() && publicDir.canWrite()) return publicDir
        return File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "LobbyShare/P2P")
            .apply { mkdirs() }
    }

    private fun recordHistory(
        fileName: String,
        peerId: String,
        size: Long,
        uri: String,
        direction: String
    ) {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val mime = if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        } else {
            "application/octet-stream"
        }
        TransferHistoryStore.add(
            context,
            TransferHistoryEntry(
                id = "p2p-${System.currentTimeMillis()}",
                name = fileName,
                sender = "P2P-${shortPeerId(peerId)}",
                size = size,
                mimeType = mime,
                timestamp = System.currentTimeMillis(),
                status = "completed",
                uri = uri,
                direction = direction
            )
        )
    }

    private fun shortPeerId(peerId: String): String =
        if (peerId.length <= 12) peerId else "${peerId.take(6)}…${peerId.takeLast(4)}"
}

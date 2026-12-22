package app.localbridge.p2p

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.localbridge.desktop.DesktopNotifier
import app.localbridge.desktop.core.DesktopPlatform
import app.localbridge.desktop.core.HistoryStore
import app.localbridge.desktop.core.mimeTypeOf
import app.localbridge.p2p.ffi.ConnectivityConfigInfo
import app.localbridge.p2p.ffi.DhtDiscoveryConfigInfo
import app.localbridge.p2p.ffi.IncomingTransferOfferInfo
import app.localbridge.p2p.ffi.OfferStatusKind
import app.localbridge.p2p.ffi.P2pNode
import app.localbridge.p2p.ffi.PeerConnection
import app.localbridge.p2p.ffi.PeerProfileInfo
import app.localbridge.p2p.ffi.RevokedPeerInfo
import app.localbridge.p2p.ffi.TransferHandle
import app.localbridge.p2p.ffi.TrustSnapshotInfo
import app.localbridge.p2p.ffi.TrustedDeviceInfo
import app.localbridge.p2p.ffi.inspectInvitation
import app.localbridge.p2p.ffi.inspectManifest
import app.localbridge.shared.DevicePlatform
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.RemoteP2pActiveTransferUi
import app.localbridge.shared.RemoteP2pHomeController
import app.localbridge.shared.RemoteP2pIncomingOfferUi
import app.localbridge.shared.RemoteP2pManifestPreview
import app.localbridge.shared.RemoteP2pOutgoingOfferUi
import app.localbridge.shared.RemoteP2pPeerUi
import app.localbridge.shared.RemoteP2pResumableDownloadUi
import app.localbridge.shared.RemoteP2pRouteAttemptUi
import app.localbridge.shared.RemoteP2pRouteReportUi
import app.localbridge.shared.RemoteP2pSharedFileUi
import app.localbridge.shared.RemoteP2pUiState
import app.localbridge.shared.TransferHistoryEntry
import app.localbridge.shared.core.LobbyFileNames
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
 * Desktop Direct P2P Home controller backed by the bundled Rust `lobby_p2p_ffi`
 * library. Shares the exact [RemoteP2pHomeController] contract with Android.
 */
class DesktopRemoteP2pHomeController(
    private val dataDir: File,
    private val downloadRootProvider: () -> File,
    private val historyStore: HistoryStore,
    private val onHistoryUpdated: () -> Unit = {}
) : RemoteP2pHomeController {
    override val available: Boolean = DesktopRemoteP2pDiagnosticsProvider.resolveNativeLibrary() != null

    override var state: RemoteP2pUiState by mutableStateOf(RemoteP2pUiState())
        private set

    @Volatile private var node: P2pNode? = null
    @Volatile private var activeHandle: TransferHandle? = null
    @Volatile private var localProfile = PeerProfileInfo(
        displayName = System.getProperty("user.name") ?: "LoBBY Desktop",
        avatarId = ProfileAvatarPreset.SIGIL.id,
        avatarColorId = ProfileAvatarColorPreset.ACCENT.id,
        platform = DesktopPlatform.current.txtKey
    )

    private val peerAddresses = ConcurrentHashMap<String, List<String>>()
    private val peerProfiles = ConcurrentHashMap<String, PeerProfileInfo>()
    private val peerConnections = ConcurrentHashMap<String, PeerConnection>()
    private val outgoingPathByHash = ConcurrentHashMap<String, String>()

    private val storageDir: File
        get() = File(dataDir, "remote_p2p").apply { mkdirs() }
    private val identityKeyFile: File
        get() = File(storageDir, "ed25519.key")
    private val trustSnapshotFile: File
        get() = File(storageDir, "trust_snapshot.json")

    private fun downloadDir(): File = File(downloadRootProvider(), "P2P").apply { mkdirs() }

    init {
        if (available) {
            DesktopRemoteP2pDiagnosticsProvider.resolveNativeLibrary()?.let { lib ->
                System.setProperty(
                    DesktopRemoteP2pDiagnosticsProvider.LIBRARY_OVERRIDE_PROPERTY,
                    lib.absolutePath
                )
            }
            val partials = scanResumableDownloads()
            if (partials.isNotEmpty()) state = state.copy(resumableDownloads = partials)
        }
    }

    override fun syncLocalProfile(
        displayName: String,
        avatarId: String,
        avatarColorId: String,
        platform: String
    ) {
        val info = PeerProfileInfo(
            displayName = displayName.trim().ifBlank { "LoBBY Desktop" },
            avatarId = avatarId,
            avatarColorId = avatarColorId,
            platform = platform.lowercase()
        )
        localProfile = info
        node?.setLocalProfile(info)
    }

    override fun setInternetDiscovery(enabled: Boolean) {
        state = state.copy(
            internetDiscoveryEnabled = enabled,
            status = if (state.running) "Restart node to apply change" else state.status
        )
    }

    override suspend fun toggleNode() {
        if (!available) return
        if (node != null) stopNode() else startNode()
    }

    override suspend fun ensureRunning() {
        if (available && node == null && !state.startingOrStopping) startNode()
    }

    private suspend fun startNode() {
        val wantInternet = state.internetDiscoveryEnabled
        state = state.copy(startingOrStopping = true, lastError = null, status = "Starting Direct P2P node…")
        try {
            val started = withContext(Dispatchers.IO) {
                val existingKey = identityKeyFile.takeIf { it.isFile && it.length() == 32L }?.readBytes()
                val loaded = loadPersistedState()
                peerAddresses.clear()
                peerAddresses.putAll(loaded.first)
                peerProfiles.clear()
                peerProfiles.putAll(loaded.second)
                var dhtActive = false
                val created = if (wantInternet) {
                    try {
                        P2pNode.newWithNatTraversal(
                            existingKey,
                            emptyList(),
                            emptyList(),
                            DhtDiscoveryConfigInfo(
                                bootstrapNodes = emptyList(),
                                publish = true,
                                maxRecordAgeSecs = 1800uL,
                                resolveTimeoutSecs = 10uL,
                                republishIntervalSecs = 600uL
                            ),
                            ConnectivityConfigInfo(
                                enablePortmapper = true,
                                holePunchAttempts = 4u,
                                holePunchIntervalMs = 250uL,
                                attemptTimeoutMs = 2000uL,
                                totalTimeoutMs = 8000uL
                            )
                        ).also { dhtActive = true }
                    } catch (_: Throwable) {
                        P2pNode.bindDirect(existingKey, emptyList(), emptyList())
                    }
                } else {
                    P2pNode.bindDirect(existingKey, emptyList(), emptyList())
                }
                if (existingKey == null) identityKeyFile.writeBytes(created.exportSecretKey())
                created.setLocalProfile(localProfile)
                loaded.third?.let { created.importTrustSnapshot(it) }
                val rawAddr = created.localAddress()
                Triple(created, rawAddr.peerId to collectReachableSocketAddrs(rawAddr.socketAddrs), dhtActive)
            }
            val (created, idAndAddrs, dhtActive) = started
            node = created
            val peers = buildPeerList(created)
            state = state.copy(
                running = true,
                startingOrStopping = false,
                peerId = idAndAddrs.first,
                listenAddrs = idAndAddrs.second,
                trustedPeers = peers,
                resumableDownloads = scanResumableDownloads(),
                sharedFiles = buildSharedFileList(created),
                status = "Live · ${if (dhtActive) "DHT + UPnP active" else "Direct LAN/IP"} · ${peers.size} paired",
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
            activeTransfer = null,
            incomingOffers = emptyList(),
            sharedFiles = emptyList(),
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
        val prevStatus = state.trustedPeers.associate { it.peerId to it.lastStatus }
        try {
            val polled = withContext(Dispatchers.IO) {
                val list = buildPeerList(active)
                val added = list.firstOrNull { it.peerId !in previousIds }
                if (added != null) {
                    persistState(active)
                    runCatching { fetchAndCacheProfile(active, added.peerId) }
                }
                val offers = active.takePendingOffers().map { o ->
                    RemoteP2pIncomingOfferUi(
                        senderPeerId = o.senderPeerId,
                        rootHashHex = o.rootHashHex,
                        fileName = o.fileName,
                        fileSize = o.fileSize.toLong(),
                        chunkSize = o.chunkSize.toInt(),
                        chunkCount = o.chunkCount.toInt()
                    )
                }
                val updates = active.takeOfferStatusUpdates()
                val remoteUnpairs = active.takeRemoteUnpairs()
                if (remoteUnpairs.isNotEmpty()) {
                    remoteUnpairs.forEach { unpaired ->
                        evictConnection(unpaired)
                        peerAddresses.remove(unpaired)
                        peerProfiles.remove(unpaired)
                    }
                    persistState(active)
                }
                Triple(
                    if (added != null || remoteUnpairs.isNotEmpty()) buildPeerList(active) else list,
                    added to offers,
                    updates to remoteUnpairs
                )
            }
            val (peers, addedAndOffers, updatesAndUnpairs) = polled
            val (newlyAdded, newOffers) = addedAndOffers
            val (updates, remoteUnpairs) = updatesAndUnpairs
            if (remoteUnpairs.isNotEmpty()) {
                val removedSet = remoteUnpairs.toSet()
                DesktopNotifier.notify(
                    "Direct P2P unpaired",
                    "Peer ${shortPeerId(remoteUnpairs.first())} removed pairing"
                )
                state = state.copy(
                    incomingOffers = state.incomingOffers.filterNot { it.senderPeerId in removedSet },
                    outgoingOffers = state.outgoingOffers.filterNot { it.peerId in removedSet },
                    status = "Peer ${shortPeerId(remoteUnpairs.first())} removed pairing"
                )
            }
            if (newOffers.isNotEmpty()) {
                val first = newOffers.first()
                DesktopNotifier.notify(
                    "Incoming Direct P2P file",
                    "${peerLabel(first.senderPeerId)} wants to send ${first.fileName} (${formatFileSize(first.fileSize)})"
                )
            }
            if (newlyAdded != null) {
                DesktopNotifier.notify("Direct P2P paired", "Paired with ${peerLabel(newlyAdded.peerId)}")
            }
            var outgoing = state.outgoingOffers
            var historyChanged = false
            for (upd in updates) {
                val statusLabel = when (upd.status) {
                    OfferStatusKind.ACCEPTED -> "accepted"
                    OfferStatusKind.DECLINED -> "declined"
                    OfferStatusKind.COMPLETED -> "completed"
                    OfferStatusKind.CANCELLED -> "cancelled"
                }
                val match = outgoing.firstOrNull { it.peerId == upd.peerId && it.rootHashHex == upd.rootHashHex }
                outgoing = outgoing.map {
                    if (it.peerId == upd.peerId && it.rootHashHex == upd.rootHashHex) it.copy(status = statusLabel) else it
                }
                if (match != null && (statusLabel == "completed" || statusLabel == "declined")) {
                    recordHistory(
                        fileName = match.fileName,
                        peerId = upd.peerId,
                        size = match.fileSize,
                        uri = outgoingPathByHash[upd.rootHashHex].orEmpty(),
                        direction = "out",
                        status = statusLabel
                    )
                    historyChanged = true
                }
            }
            if (historyChanged) onHistoryUpdated()
            val merged = peers.map { it.copy(lastStatus = prevStatus[it.peerId].orEmpty()) }
            val combinedOffers = if (newOffers.isEmpty()) state.incomingOffers else {
                (state.incomingOffers + newOffers).distinctBy { it.senderPeerId to it.rootHashHex }
            }
            state = state.copy(
                trustedPeers = merged,
                incomingOffers = combinedOffers,
                outgoingOffers = outgoing,
                resumableDownloads = scanResumableDownloads(),
                sharedFiles = buildSharedFileList(active),
                recentlyPairedPeerId = newlyAdded?.peerId ?: state.recentlyPairedPeerId,
                status = if (newlyAdded != null) "Paired with ${peerLabel(newlyAdded.peerId)}!" else state.status
            )
        } catch (_: Throwable) {
        }
    }

    override suspend fun createInvitation(): String? {
        val active = requireRunningNode() ?: return null
        return try {
            val (token, addrs) = withContext(Dispatchers.IO) {
                val reachable = collectReachableSocketAddrs(active.localAddress().socketAddrs)
                val generated = if (reachable.isNotEmpty()) {
                    active.createInvitationWithAddrs(reachable, 600uL)
                } else {
                    active.createInvitation()
                }
                generated to reachable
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
                    val info = inspectInvitation(token)
                    active.acceptInvitation(token)
                    if (info.socketAddrs.isNotEmpty()) peerAddresses[info.inviterPeerId] = info.socketAddrs
                    runCatching { fetchAndCacheProfile(active, info.inviterPeerId) }
                    persistState(active)
                    buildPeerList(active) to info.inviterPeerId
                }
            }
            state = state.copy(
                trustedPeers = peers,
                recentlyPairedPeerId = inviterId,
                status = "Paired with ${peerLabel(inviterId)}!"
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
            val (isDirect, rttMicros) = withContext(Dispatchers.IO) {
                withTimeout(8_000) {
                    val conn = getOrConnect(active, peerId)
                    val pong = conn.ping("lobby-ping".encodeToByteArray())
                    runCatching { cacheProfile(peerId, conn.fetchPeerProfile()); persistState(active) }
                    conn.isDirect() to pong.roundTripMicros
                }
            }
            val text = if (isDirect) "Direct · ${String.format("%.1f ms", rttMicros.toLong() / 1000.0)}" else "Non-direct rejected"
            state = state.copy(
                pingingPeerId = null,
                trustedPeers = buildPeerList(active).map { if (it.peerId == peerId) it.copy(lastStatus = text) else it },
                status = "Ping: $text"
            )
        } catch (cancelled: CancellationException) {
            state = state.copy(pingingPeerId = null)
            throw cancelled
        } catch (failure: Throwable) {
            evictConnection(peerId)
            val msg = failure.message ?: "timed out"
            state = state.copy(pingingPeerId = null, lastError = msg, status = "Ping failed: $msg")
        }
    }

    override suspend fun diagnosePeer(peerId: String) {
        val active = requireRunningNode() ?: return
        state = state.copy(diagnosingPeerId = peerId, lastError = null, status = "Diagnosing direct route…")
        try {
            val report = withContext(Dispatchers.IO) {
                withTimeout(15_000) {
                    val known = peerAddresses[peerId].orEmpty()
                    val result = if (known.isNotEmpty()) {
                        active.connectWithReport(peerId, known)
                    } else {
                        active.connectPeerWithReport(peerId)
                    }
                    val rep = result.report()
                    RemoteP2pRouteReportUi(
                        peerId = peerId,
                        selectedAddr = rep.selectedAddr,
                        selectedClass = rep.selectedClass.name,
                        roundsAttempted = rep.roundsAttempted.toInt(),
                        attempts = rep.attempts.map { a ->
                            RemoteP2pRouteAttemptUi(
                                addr = a.addr,
                                addressClass = a.`class`.name,
                                round = a.round.toInt(),
                                succeeded = a.succeeded,
                                durationMs = (a.durationMicros / 1000uL).toLong(),
                                error = a.error
                            )
                        }
                    )
                }
            }
            state = state.copy(
                diagnosingPeerId = null,
                lastRouteReport = report,
                status = "Direct route: ${report.selectedAddr}"
            )
        } catch (failure: Throwable) {
            state = state.copy(
                diagnosingPeerId = null,
                lastRouteReport = RemoteP2pRouteReportUi(peerId, "", "", 0, error = failure.message ?: "failed"),
                lastError = failure.message
            )
        }
    }

    override fun clearRouteReport() {
        state = state.copy(lastRouteReport = null)
    }

    override fun renamePeer(peerId: String, displayName: String) {
        val cleaned = displayName.trim().take(48)
        if (cleaned.isBlank()) return
        val existing = peerProfiles[peerId] ?: PeerProfileInfo("", "sigil", "accent", "unknown")
        peerProfiles[peerId] = existing.copy(displayName = cleaned)
        node?.let { runCatching { persistState(it) } }
        state = state.copy(
            trustedPeers = state.trustedPeers.map { if (it.peerId == peerId) it.copy(displayName = cleaned) else it },
            status = "Renamed peer to $cleaned"
        )
    }

    override fun updatePeerAddresses(peerId: String, addrs: List<String>) {
        val cleaned = addrs.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (cleaned.isEmpty()) peerAddresses.remove(peerId) else peerAddresses[peerId] = cleaned
        evictConnection(peerId)
        node?.let { runCatching { persistState(it) } }
        state = state.copy(
            trustedPeers = state.trustedPeers.map { if (it.peerId == peerId) it.copy(knownAddrs = cleaned) else it },
            status = "Updated peer addresses"
        )
    }

    override suspend fun revokePeer(peerId: String) {
        val active = node
        val label = peerLabel(peerId)
        val currentPeers = state.trustedPeers.filterNot { it.peerId == peerId }
        state = state.copy(
            trustedPeers = currentPeers,
            incomingOffers = state.incomingOffers.filterNot { it.senderPeerId == peerId },
            outgoingOffers = state.outgoingOffers.filterNot { it.peerId == peerId },
            status = "Removing $label…"
        )
        val (peers, notified) = withContext(Dispatchers.IO) {
            var toldRemote = false
            if (active != null) {
                runCatching {
                    withTimeout(3_000) {
                        getOrConnect(active, peerId).sendUnpair()
                        toldRemote = true
                    }
                }
                evictConnection(peerId)
                runCatching { active.revokePeer(peerId) }
                peerAddresses.remove(peerId)
                peerProfiles.remove(peerId)
                persistState(active)
                buildPeerList(active) to toldRemote
            } else {
                peerAddresses.remove(peerId)
                peerProfiles.remove(peerId)
                removePeerFromDisk(peerId)
                currentPeers to false
            }
        }
        state = state.copy(
            trustedPeers = peers,
            incomingOffers = state.incomingOffers.filterNot { it.senderPeerId == peerId },
            outgoingOffers = state.outgoingOffers.filterNot { it.peerId == peerId },
            status = if (notified) "Unpaired $label on both devices" else "Removed $label"
        )
    }

    private fun removePeerFromDisk(peerId: String) {
        runCatching {
            if (trustSnapshotFile.isFile) {
                val json = JSONObject(trustSnapshotFile.readText())
                val trusted = json.optJSONArray("trusted")
                if (trusted != null) {
                    val kept = JSONArray()
                    for (i in 0 until trusted.length()) {
                        val item = trusted.getJSONObject(i)
                        if (item.optString("peerId") != peerId) kept.put(item)
                    }
                    json.put("trusted", kept)
                }
                val revoked = json.optJSONArray("revoked") ?: JSONArray()
                revoked.put(
                    JSONObject()
                        .put("peerId", peerId)
                        .put("revokedAtUnixSecs", System.currentTimeMillis() / 1000L)
                )
                json.put("revoked", revoked)
                json.optJSONObject("peerAddrs")?.remove(peerId)
                json.optJSONObject("peerProfiles")?.remove(peerId)
                trustSnapshotFile.writeText(json.toString())
            }
        }
    }

    suspend fun sendFilesToPeer(files: List<File>, peerId: String) {
        val active = requireRunningNode() ?: return
        for (file in files.filter { it.isFile }) {
            try {
                val (rootHashHex, shared) = withContext(Dispatchers.IO) {
                    val token = active.shareFile(file.absolutePath)
                    val info = inspectManifest(token)
                    getOrConnect(active, peerId).sendTransferOffer(token)
                    outgoingPathByHash[info.rootHashHex] = file.absolutePath
                    info.rootHashHex to buildSharedFileList(active)
                }
                val outgoing = RemoteP2pOutgoingOfferUi(peerId, rootHashHex, file.name, file.length(), "waiting")
                state = state.copy(
                    sharedFiles = shared,
                    outgoingOffers = (listOf(outgoing) + state.outgoingOffers).take(12),
                    status = "Offered ${file.name} to ${peerLabel(peerId)}"
                )
            } catch (failure: Throwable) {
                evictConnection(peerId)
                fail("Send failed", failure)
                break
            }
        }
    }

    override suspend fun acceptIncomingOffer(offer: RemoteP2pIncomingOfferUi) {
        val active = requireRunningNode() ?: return
        state = state.copy(
            incomingOffers = state.incomingOffers.filterNot {
                it.senderPeerId == offer.senderPeerId && it.rootHashHex == offer.rootHashHex
            }
        )
        val outDir = downloadDir()
        val safeName = sanitizeFileName(offer.fileName)
        val target = resolveUniqueTargetFile(outDir, safeName, offer.rootHashHex)
        withContext(Dispatchers.IO) {
            runCatching {
                getOrConnect(active, offer.senderPeerId)
                    .sendOfferStatus(offer.rootHashHex, OfferStatusKind.ACCEPTED)
            }
        }
        runTrackedDownload(target, offer.senderPeerId, offer.rootHashHex, offer.fileSize, offer.chunkCount.toLong(), true) { h ->
            val ffiOffer = IncomingTransferOfferInfo(
                offer.senderPeerId, offer.rootHashHex, safeName,
                offer.fileSize.toULong(), offer.chunkSize.toUInt(), offer.chunkCount.toUInt()
            )
            getOrConnect(active, offer.senderPeerId).downloadOfferWithHandle(ffiOffer, target.absolutePath, h)
        }
    }

    override fun declineIncomingOffer(offer: RemoteP2pIncomingOfferUi) {
        state = state.copy(
            incomingOffers = state.incomingOffers.filterNot {
                it.senderPeerId == offer.senderPeerId && it.rootHashHex == offer.rootHashHex
            },
            status = "Declined ${offer.fileName}"
        )
        val active = node ?: return
        Thread {
            runCatching {
                runBlocking(Dispatchers.IO) {
                    getOrConnect(active, offer.senderPeerId)
                        .sendOfferStatus(offer.rootHashHex, OfferStatusKind.DECLINED)
                }
            }
        }.start()
    }

    override suspend fun unshareFile(rootHashHex: String) {
        val active = node ?: return
        val shared = withContext(Dispatchers.IO) {
            runCatching { active.unshareFile(rootHashHex) }
            buildSharedFileList(active)
        }
        state = state.copy(sharedFiles = shared, status = "Removed shared file")
    }

    override suspend fun clearSharedFilesCache() {
        val active = node ?: return
        withContext(Dispatchers.IO) {
            active.sharedFiles().forEach { runCatching { active.unshareFile(it.rootHashHex) } }
        }
        state = state.copy(sharedFiles = emptyList(), status = "Cleared shared files")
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
                    token, info.ownerPeerId, info.fileName, info.fileSize.toLong(), info.totalChunks.toLong()
                ),
                lastError = null
            )
        } catch (failure: Throwable) {
            state = state.copy(pendingManifest = null, lastError = "Invalid manifest: ${failure.message}")
        }
    }

    override suspend fun downloadManifest(rawTokenOrLink: String) {
        val active = requireRunningNode() ?: return
        val token = extractRemoteP2pToken(rawTokenOrLink, "lobby-file-v1:")
        val info = withContext(Dispatchers.IO) { inspectManifest(token) }
        val target = resolveUniqueTargetFile(downloadDir(), sanitizeFileName(info.fileName), info.rootHashHex)
        runTrackedDownload(target, info.ownerPeerId, info.rootHashHex, info.fileSize.toLong(), info.totalChunks.toLong(), false) { h ->
            getOrConnect(active, info.ownerPeerId).downloadFileWithHandle(token, target.absolutePath, h)
        }
    }

    private suspend fun runTrackedDownload(
        target: File,
        senderPeerId: String,
        rootHashHex: String,
        totalBytes: Long,
        totalChunks: Long,
        notifySender: Boolean,
        block: suspend (TransferHandle) -> app.localbridge.p2p.ffi.DownloadReportInfo
    ) {
        val handle = TransferHandle()
        activeHandle = handle
        state = state.copy(
            lastError = null,
            status = "Downloading ${target.name}…",
            activeTransfer = RemoteP2pActiveTransferUi(
                target.name, 0L, totalBytes, 0L, totalChunks, senderPeerId = senderPeerId, rootHashHex = rootHashHex
            )
        )
        try {
            val report = coroutineScope {
                val poller = launch(Dispatchers.IO) {
                    while (isActive) {
                        delay(150)
                        val s = handle.snapshot()
                        state = state.copy(
                            activeTransfer = RemoteP2pActiveTransferUi(
                                target.name, s.bytesDone.toLong(), totalBytes,
                                s.chunksDone.toLong(), totalChunks, s.resumedChunks.toLong(),
                                paused = s.paused, senderPeerId = senderPeerId, rootHashHex = rootHashHex
                            )
                        )
                    }
                }
                try { withContext(Dispatchers.IO) { block(handle) } } finally { poller.cancel() }
            }
            recordHistory(target.name, senderPeerId, report.fileSize.toLong(), report.outputPath, "in", "completed")
            if (notifySender) {
                node?.let { active ->
                    withContext(Dispatchers.IO) {
                        runCatching {
                            getOrConnect(active, senderPeerId).sendOfferStatus(rootHashHex, OfferStatusKind.COMPLETED)
                        }
                    }
                }
            }
            DesktopNotifier.notify("Direct P2P file saved", "${target.name} from ${peerLabel(senderPeerId)}")
            onHistoryUpdated()
            state = state.copy(activeTransfer = null, status = "Saved ${target.name} (verified)")
        } catch (failure: Throwable) {
            state = state.copy(activeTransfer = null, lastError = failure.message, status = "Download failed")
        } finally {
            activeHandle = null
        }
    }

    override fun togglePauseActiveTransfer() {
        val h = activeHandle ?: return
        if (h.isPaused()) h.resume() else h.pause()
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
        val active = node ?: return
        node = null
        runBlocking(Dispatchers.IO) {
            runCatching {
                closeAllConnections()
                persistState(active)
                active.shutdown()
            }
        }
    }

    private suspend fun getOrConnect(active: P2pNode, peerId: String): PeerConnection =
        peerConnections[peerId] ?: connectSmart(active, peerId).also { peerConnections[peerId] = it }

    private suspend fun connectSmart(active: P2pNode, peerId: String): PeerConnection {
        val known = peerAddresses[peerId].orEmpty()
        if (known.isNotEmpty()) {
            try { return active.connect(peerId, known) } catch (e: Throwable) {
                if (!state.internetDiscoveryEnabled) throw e
            }
        }
        return active.connectPeer(peerId)
    }

    private suspend fun fetchAndCacheProfile(active: P2pNode, peerId: String) {
        cacheProfile(peerId, getOrConnect(active, peerId).fetchPeerProfile())
        persistState(active)
    }

    private fun cacheProfile(peerId: String, profile: PeerProfileInfo) {
        if (profile.displayName.isNotBlank() || profile.avatarId.isNotBlank()) {
            peerProfiles[peerId] = profile
        }
    }

    private fun evictConnection(peerId: String) {
        peerConnections.remove(peerId)?.let { runCatching { it.closeConnection() } }
    }

    private fun closeAllConnections() {
        peerConnections.values.forEach { runCatching { it.closeConnection() } }
        peerConnections.clear()
    }

    private fun buildPeerList(active: P2pNode): List<RemoteP2pPeerUi> =
        active.trustedDevices().map { d ->
            val p = peerProfiles[d.peerId]
            RemoteP2pPeerUi(
                peerId = d.peerId,
                pairedAtUnixSecs = d.pairedAtUnixSecs.toLong(),
                knownAddrs = peerAddresses[d.peerId].orEmpty(),
                displayName = p?.displayName.orEmpty(),
                avatarId = p?.avatarId ?: ProfileAvatarPreset.SIGIL.id,
                avatarColorId = p?.avatarColorId ?: ProfileAvatarColorPreset.ACCENT.id,
                platform = DevicePlatform.fromTxt(p?.platform)
            )
        }

    private fun buildSharedFileList(active: P2pNode): List<RemoteP2pSharedFileUi> =
        runCatching {
            active.sharedFiles().map {
                RemoteP2pSharedFileUi(it.rootHashHex, it.fileName, it.fileSize.toLong())
            }
        }.getOrDefault(emptyList())

    private fun collectReachableSocketAddrs(boundSockets: List<String>): List<String> {
        val ports = linkedSetOf<Int>()
        val candidates = linkedSetOf<String>()
        for (raw in boundSockets) {
            val port = raw.substringAfterLast(':', "").toIntOrNull() ?: continue
            if (port in 1..65535) ports += port
            val host = raw.substringBeforeLast(':').trim('[', ']')
            if (host != "0.0.0.0" && host != "::" && !host.startsWith("127.")) candidates += raw
        }
        if (ports.isNotEmpty()) {
            runCatching {
                val ifaces = NetworkInterface.getNetworkInterfaces()
                while (ifaces != null && ifaces.hasMoreElements()) {
                    val iface = ifaces.nextElement()
                    if (!iface.isUp || iface.isLoopback) continue
                    val addrs = iface.inetAddresses
                    while (addrs.hasMoreElements()) {
                        val addr = addrs.nextElement()
                        if (addr.isLoopbackAddress || addr.isAnyLocalAddress || addr.isMulticastAddress) continue
                        if (addr is Inet6Address && addr.isLinkLocalAddress) continue
                        val host = addr.hostAddress?.substringBefore('%') ?: continue
                        ports.forEach { port ->
                            candidates += if (addr is Inet6Address) "[$host]:$port" else "$host:$port"
                        }
                    }
                }
            }
        }
        return candidates.toList()
    }

    private fun persistState(active: P2pNode) {
        val snapshot = active.exportTrustSnapshot()
        val json = JSONObject().apply {
            put("version", snapshot.version.toInt())
            put("trusted", JSONArray().apply {
                snapshot.trustedDevices.forEach { d ->
                    put(JSONObject().put("peerId", d.peerId).put("pairedAtUnixSecs", d.pairedAtUnixSecs.toLong()))
                }
            })
            put("revoked", JSONArray().apply {
                snapshot.revokedPeers.forEach { r ->
                    put(JSONObject().put("peerId", r.peerId).put("revokedAtUnixSecs", r.revokedAtUnixSecs.toLong()))
                }
            })
            put("nonces", JSONArray().apply { snapshot.consumedInvitationNonces.forEach { put(it) } })
            put("peerAddrs", JSONObject().apply {
                peerAddresses.forEach { (peer, addrs) -> put(peer, JSONArray(addrs)) }
            })
            put("peerProfiles", JSONObject().apply {
                peerProfiles.forEach { (peer, p) ->
                    put(peer, JSONObject().put("name", p.displayName).put("avatarId", p.avatarId)
                        .put("avatarColorId", p.avatarColorId).put("platform", p.platform))
                }
            })
        }
        trustSnapshotFile.writeText(json.toString())
    }

    private fun loadPersistedState(): Triple<Map<String, List<String>>, Map<String, PeerProfileInfo>, TrustSnapshotInfo?> {
        if (!trustSnapshotFile.isFile) return Triple(emptyMap(), emptyMap(), null)
        return try {
            val json = JSONObject(trustSnapshotFile.readText())
            val trusted = mutableListOf<TrustedDeviceInfo>()
            json.optJSONArray("trusted")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    trusted += TrustedDeviceInfo(o.getString("peerId"), o.optLong("pairedAtUnixSecs", 0L).toULong())
                }
            }
            val revoked = mutableListOf<RevokedPeerInfo>()
            json.optJSONArray("revoked")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    revoked += RevokedPeerInfo(o.getString("peerId"), o.optLong("revokedAtUnixSecs", 0L).toULong())
                }
            }
            val nonces = mutableListOf<String>()
            json.optJSONArray("nonces")?.let { arr -> for (i in 0 until arr.length()) nonces += arr.getString(i) }
            val addrs = mutableMapOf<String, List<String>>()
            json.optJSONObject("peerAddrs")?.let { obj ->
                obj.keys().forEach { key ->
                    val arr = obj.optJSONArray(key) ?: return@forEach
                    val list = (0 until arr.length()).map { arr.getString(it) }
                    if (list.isNotEmpty()) addrs[key] = list
                }
            }
            val profiles = mutableMapOf<String, PeerProfileInfo>()
            json.optJSONObject("peerProfiles")?.let { obj ->
                obj.keys().forEach { key ->
                    val o = obj.optJSONObject(key) ?: return@forEach
                    profiles[key] = PeerProfileInfo(
                        o.optString("name", ""),
                        o.optString("avatarId", ProfileAvatarPreset.SIGIL.id),
                        o.optString("avatarColorId", ProfileAvatarColorPreset.ACCENT.id),
                        o.optString("platform", "unknown")
                    )
                }
            }
            Triple(addrs, profiles, TrustSnapshotInfo(json.optInt("version", 1).toUInt(), trusted, revoked, nonces))
        } catch (_: Throwable) {
            Triple(emptyMap(), emptyMap(), null)
        }
    }

    private fun resolveUniqueTargetFile(outDir: File, safeName: String, rootHashHex: String): File {
        val unique = LobbyFileNames.uniqueName(safeName) { candidate ->
            val file = File(outDir, candidate)
            file.exists() || File("${file.absolutePath}.lobby-part").exists()
        }
        return File(outDir, unique)
    }

    private fun scanResumableDownloads(): List<RemoteP2pResumableDownloadUi> =
        runCatching {
            downloadDir().listFiles().orEmpty().filter { it.name.endsWith(".lobby-part") }.map { part ->
                RemoteP2pResumableDownloadUi(
                    id = part.absolutePath,
                    fileName = part.name.removeSuffix(".lobby-part"),
                    partialBytes = part.length(),
                    totalBytes = 0L,
                    canResumeDirectly = false
                )
            }
        }.getOrDefault(emptyList())

    private fun sanitizeFileName(raw: String): String =
        raw.substringAfterLast('/').substringAfterLast('\\').trim()
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .ifBlank { "shared-file.bin" }

    private fun recordHistory(
        fileName: String,
        peerId: String,
        size: Long,
        uri: String,
        direction: String,
        status: String
    ) {
        historyStore.add(
            TransferHistoryEntry(
                id = "p2p-${System.currentTimeMillis()}",
                name = fileName,
                sender = peerLabel(peerId),
                size = size,
                mimeType = mimeTypeOf(File(fileName)),
                timestamp = System.currentTimeMillis(),
                status = status,
                uri = uri,
                direction = direction
            )
        )
    }

    private fun requireRunningNode(): P2pNode? {
        val active = node
        if (active == null) state = state.copy(lastError = "Start Direct P2P first", status = "Node is offline")
        return active
    }

    private fun fail(prefix: String, failure: Throwable) {
        val detail = failure.message ?: failure::class.simpleName ?: "unknown error"
        state = state.copy(startingOrStopping = false, lastError = detail, status = "$prefix: $detail")
    }

    private fun peerLabel(peerId: String): String =
        peerProfiles[peerId]?.displayName?.trim()?.takeIf { it.isNotBlank() } ?: "P2P-${shortPeerId(peerId)}"

    private fun shortPeerId(peerId: String): String =
        if (peerId.length <= 12) peerId else "${peerId.take(6)}…${peerId.takeLast(4)}"
}

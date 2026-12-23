package app.localbridge.p2p

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import app.localbridge.ConfigBackupStore
import app.localbridge.LobbyNotifications
import app.localbridge.LobbyServerService
import app.localbridge.TransferHistoryStore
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
import app.localbridge.shared.RemoteP2pActiveBatchFileUi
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
import java.security.KeyStore
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject

private data class StoredPeerProfile(
    val displayName: String = "",
    val avatarId: String = ProfileAvatarPreset.SIGIL.id,
    val avatarColorId: String = ProfileAvatarColorPreset.ACCENT.id,
    val platform: String = "android"
)

/**
 * Process-scoped holder keeping the live Direct P2P QUIC node, cached peer
 * connections, and active transfer handle alive across Activity recreation and
 * backgrounding alongside [LobbyServerService].
 */
private object AndroidRemoteP2pSession {
    @Volatile var node: P2pNode? = null
    @Volatile var activeHandle: TransferHandle? = null
    @Volatile var uiState: RemoteP2pUiState = RemoteP2pUiState()
    @Volatile var localProfile: PeerProfileInfo = PeerProfileInfo(
        displayName = Build.MODEL ?: "LoBBY Device",
        avatarId = ProfileAvatarPreset.SIGIL.id,
        avatarColorId = ProfileAvatarColorPreset.ACCENT.id,
        platform = "android"
    )
    val peerAddresses = ConcurrentHashMap<String, List<String>>()
    val peerProfiles = ConcurrentHashMap<String, StoredPeerProfile>()
    val peerConnections = ConcurrentHashMap<String, PeerConnection>()
    val outgoingUriByHash = ConcurrentHashMap<String, String>()
    val pendingDownloadMeta = ConcurrentHashMap<String, JSONObject>()
    val downloadMutex = Mutex()
}

/**
 * Android Home controller backed by the bundled Rust `lobby_p2p_ffi` node.
 * Keeps the node alive inside [AndroidRemoteP2pSession] + [LobbyServerService],
 * encrypts the Ed25519 identity at rest via AndroidKeyStore AES-GCM, exchanges
 * peer profiles & offer status ACKs, posts [LobbyNotifications], supports
 * duplicate filename numbering, resume sidecars, NAT route diagnostics, manual
 * address editing, ShareRegistry cleanup, and multi-source swarm downloads.
 */
class AndroidRemoteP2pHomeController(
    private val context: Context,
    private val onHistoryUpdated: () -> Unit = {}
) : RemoteP2pHomeController {
    override val available: Boolean = true

    override var state: RemoteP2pUiState by mutableStateOf(AndroidRemoteP2pSession.uiState)
        private set

    private fun updateState(transform: (RemoteP2pUiState) -> RemoteP2pUiState) {
        val next = transform(state)
        AndroidRemoteP2pSession.uiState = next
        state = next
    }

    private val storageDir: File
        get() = File(context.filesDir, "remote_p2p").apply { mkdirs() }

    private val encryptedKeyFile: File
        get() = File(storageDir, "ed25519.key.enc")

    private val legacyIdentityKeyFile: File
        get() = File(storageDir, "ed25519.key")

    private val trustSnapshotFile: File
        get() = File(storageDir, "trust_snapshot.json")

    private val shareCacheDir: File
        get() = File(context.cacheDir, "remote_p2p_shares").apply { mkdirs() }

    init {
        LobbyServerService.remoteP2pActiveTransfers = { AndroidRemoteP2pSession.activeHandle != null }
        LobbyServerService.remoteP2pRunning = { AndroidRemoteP2pSession.node != null }
        if (AndroidRemoteP2pSession.node == null && !state.running) {
            val partials = scanResumableDownloads()
            if (partials.isNotEmpty()) {
                updateState { it.copy(resumableDownloads = partials) }
            }
        }
    }

    override fun syncLocalProfile(
        displayName: String,
        avatarId: String,
        avatarColorId: String,
        platform: String
    ) {
        val info = PeerProfileInfo(
            displayName = displayName.trim().ifBlank { Build.MODEL ?: "LoBBY Device" },
            avatarId = avatarId,
            avatarColorId = avatarColorId,
            platform = platform.lowercase()
        )
        AndroidRemoteP2pSession.localProfile = info
        AndroidRemoteP2pSession.node?.setLocalProfile(info)
    }

    override fun setInternetDiscovery(enabled: Boolean) {
        updateState {
            it.copy(
                internetDiscoveryEnabled = enabled,
                status = if (it.running) "Restart node to apply change" else it.status
            )
        }
    }

    override suspend fun toggleNode() {
        if (AndroidRemoteP2pSession.node != null) stopNode() else startNode()
    }

    override suspend fun ensureRunning() {
        if (AndroidRemoteP2pSession.node == null && !state.startingOrStopping) startNode()
    }

    private fun startForegroundServiceForP2p() {
        runCatching {
            val intent = Intent(context, LobbyServerService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }
    }

    private suspend fun startNode() {
        val wantInternet = state.internetDiscoveryEnabled
        updateState {
            it.copy(
                startingOrStopping = true,
                lastError = null,
                status = "Starting Direct P2P node…"
            )
        }
        try {
            val started = withContext(Dispatchers.IO) {
                val existingKey = loadIdentityKey()
                val loaded = loadPersistedState()
                AndroidRemoteP2pSession.peerAddresses.clear()
                AndroidRemoteP2pSession.peerAddresses.putAll(loaded.addresses)
                AndroidRemoteP2pSession.peerProfiles.clear()
                AndroidRemoteP2pSession.peerProfiles.putAll(loaded.profiles)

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
                    saveIdentityKey(created.exportSecretKey())
                }
                created.setLocalProfile(AndroidRemoteP2pSession.localProfile)
                loaded.snapshot?.let { created.importTrustSnapshot(it) }

                val rawAddr = created.localAddress()
                val advertised = collectReachableSocketAddrs(rawAddr.socketAddrs)
                val peers = buildPeerList(created)
                val partials = scanResumableDownloads()
                val shared = buildSharedFileList(created)
                StartResult(created, rawAddr.peerId, advertised, peers, dhtActive, partials, shared)
            }
            AndroidRemoteP2pSession.node = started.node
            startForegroundServiceForP2p()
            val modeLabel = if (started.dhtActive) "DHT + UPnP active" else "Direct LAN/IP"
            updateState {
                it.copy(
                    running = true,
                    startingOrStopping = false,
                    pingingPeerId = null,
                    sendingToPeerId = null,
                    peerId = started.peerId,
                    listenAddrs = started.addrs,
                    trustedPeers = started.peers,
                    resumableDownloads = started.partials,
                    sharedFiles = started.shared,
                    status = "Live · $modeLabel · ${started.peers.size} paired",
                    lastError = null
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Failed to start node", failure)
        }
    }

    private data class StartResult(
        val node: P2pNode,
        val peerId: String,
        val addrs: List<String>,
        val peers: List<RemoteP2pPeerUi>,
        val dhtActive: Boolean,
        val partials: List<RemoteP2pResumableDownloadUi>,
        val shared: List<RemoteP2pSharedFileUi>
    )

    private suspend fun stopNode() {
        AndroidRemoteP2pSession.activeHandle?.cancel()
        val active = AndroidRemoteP2pSession.node
        AndroidRemoteP2pSession.node = null
        AndroidRemoteP2pSession.activeHandle = null
        updateState {
            it.copy(
                running = false,
                startingOrStopping = true,
                pingingPeerId = null,
                sendingToPeerId = null,
                diagnosingPeerId = null,
                activeTransfer = null,
                incomingOffers = emptyList(),
                sharedFiles = emptyList(),
                status = "Stopping node…"
            )
        }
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
            updateState {
                it.copy(
                    running = false,
                    startingOrStopping = false,
                    status = "Offline · Tap Start node",
                    lastError = null
                )
            }
        }
    }

    override suspend fun refreshPeers() {
        val active = AndroidRemoteP2pSession.node ?: return
        val previousIds = state.trustedPeers.map { it.peerId }.toSet()
        val previousStatusById = state.trustedPeers.associate { it.peerId to it.lastStatus }
        try {
            val polled = withContext(Dispatchers.IO) {
                val list = buildPeerList(active)
                val newlyAdded = list.firstOrNull { it.peerId !in previousIds }
                if (newlyAdded != null) {
                    persistState(active)
                    runCatching { fetchAndCacheProfile(active, newlyAdded.peerId) }
                }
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
                val statusUpdates = active.takeOfferStatusUpdates()
                val remoteUnpairs = active.takeRemoteUnpairs()
                if (remoteUnpairs.isNotEmpty()) {
                    for (unpairedId in remoteUnpairs) {
                        evictConnection(unpairedId)
                        AndroidRemoteP2pSession.peerAddresses.remove(unpairedId)
                        AndroidRemoteP2pSession.peerProfiles.remove(unpairedId)
                    }
                    persistState(active)
                }
                val partials = scanResumableDownloads()
                val shared = buildSharedFileList(active)
                val refreshedList = if (newlyAdded != null || remoteUnpairs.isNotEmpty()) buildPeerList(active) else list
                PollResult(refreshedList, newlyAdded, offers, statusUpdates, remoteUnpairs, partials, shared)
            }

            if (polled.remoteUnpairs.isNotEmpty()) {
                val removedSet = polled.remoteUnpairs.toSet()
                val firstRemoved = polled.remoteUnpairs.first()
                LobbyNotifications.show(
                    context = context,
                    id = ("p2p-unpair-$firstRemoved").hashCode(),
                    title = "Direct P2P unpaired",
                    text = if (polled.remoteUnpairs.size == 1) {
                        "Peer ${shortPeerId(firstRemoved)} removed pairing"
                    } else {
                        "${polled.remoteUnpairs.size} peers removed pairing"
                    },
                    openInbox = false
                )
                updateState {
                    it.copy(
                        incomingOffers = it.incomingOffers.filterNot { o -> o.senderPeerId in removedSet },
                        outgoingOffers = it.outgoingOffers.filterNot { o -> o.peerId in removedSet },
                        status = "Peer ${shortPeerId(firstRemoved)} removed pairing"
                    )
                }
            }

            if (polled.newOffers.isNotEmpty()) {
                val first = polled.newOffers.first()
                val senderName = peerLabel(first.senderPeerId)
                LobbyNotifications.show(
                    context = context,
                    id = ("p2p-offer-${first.senderPeerId}-${first.rootHashHex}").hashCode(),
                    title = if (polled.newOffers.size == 1) {
                        "Incoming Direct P2P file"
                    } else {
                        "${polled.newOffers.size} incoming Direct P2P files"
                    },
                    text = "$senderName wants to send ${first.fileName} (${formatFileSize(first.fileSize)})",
                    openInbox = false,
                    previewCandidates = polled.newOffers.map {
                        LobbyNotifications.PreviewCandidate("", it.fileName, guessMime(it.fileName), it.fileSize)
                    }
                )
            }

            if (polled.newlyAdded != null) {
                val label = peerLabel(polled.newlyAdded.peerId)
                LobbyNotifications.show(
                    context = context,
                    id = ("p2p-pair-${polled.newlyAdded.peerId}").hashCode(),
                    title = "Direct P2P paired",
                    text = "Paired with $label",
                    openInbox = false
                )
            }

            var updatedOutgoing = state.outgoingOffers
            var historyChanged = false
            for (upd in polled.statusUpdates) {
                val label = when (upd.status) {
                    OfferStatusKind.ACCEPTED -> "accepted"
                    OfferStatusKind.DECLINED -> "declined"
                    OfferStatusKind.COMPLETED -> "completed"
                    OfferStatusKind.CANCELLED -> "cancelled"
                }
                val match = updatedOutgoing.firstOrNull {
                    it.peerId == upd.peerId && it.rootHashHex == upd.rootHashHex
                }
                updatedOutgoing = updatedOutgoing.map {
                    if (it.peerId == upd.peerId && it.rootHashHex == upd.rootHashHex) {
                        it.copy(status = label)
                    } else {
                        it
                    }
                }
                if (match != null && (label == "completed" || label == "declined")) {
                    val savedUri = AndroidRemoteP2pSession.outgoingUriByHash[upd.rootHashHex].orEmpty()
                    withContext(Dispatchers.IO) {
                        recordHistory(
                            fileName = match.fileName,
                            peerId = upd.peerId,
                            size = match.fileSize,
                            uri = savedUri,
                            direction = "out",
                            status = label
                        )
                    }
                    historyChanged = true
                    LobbyNotifications.show(
                        context = context,
                        id = ("p2p-out-${upd.rootHashHex}").hashCode(),
                        title = if (label == "completed") "Direct P2P file sent" else "Direct P2P offer declined",
                        text = "${match.fileName} · ${peerLabel(upd.peerId)}",
                        openInbox = label == "completed"
                    )
                }
            }
            if (historyChanged) onHistoryUpdated()

            val merged = polled.peers.map { peer ->
                peer.copy(lastStatus = previousStatusById[peer.peerId].orEmpty())
            }
            val combinedOffers = if (polled.newOffers.isEmpty()) {
                state.incomingOffers
            } else {
                (state.incomingOffers + polled.newOffers).distinctBy { it.senderPeerId to it.rootHashHex }
            }
            val changed = polled.newlyAdded != null ||
                polled.remoteUnpairs.isNotEmpty() ||
                merged.size != previousIds.size ||
                polled.newOffers.isNotEmpty() ||
                polled.statusUpdates.isNotEmpty() ||
                polled.partials.size != state.resumableDownloads.size ||
                polled.shared.size != state.sharedFiles.size ||
                merged.any { p ->
                    val old = state.trustedPeers.firstOrNull { it.peerId == p.peerId }
                    old == null || old.displayName != p.displayName || old.platform != p.platform
                }
            if (changed) {
                updateState {
                    it.copy(
                        trustedPeers = merged,
                        incomingOffers = combinedOffers,
                        outgoingOffers = updatedOutgoing,
                        resumableDownloads = polled.partials,
                        sharedFiles = polled.shared,
                        recentlyPairedPeerId = polled.newlyAdded?.peerId ?: it.recentlyPairedPeerId,
                        status = if (polled.newlyAdded != null) {
                            "Paired with ${peerLabel(polled.newlyAdded.peerId)}!"
                        } else {
                            it.status
                        }
                    )
                }
            }
        } catch (_: Throwable) {
        }
    }

    private data class PollResult(
        val peers: List<RemoteP2pPeerUi>,
        val newlyAdded: RemoteP2pPeerUi?,
        val newOffers: List<RemoteP2pIncomingOfferUi>,
        val statusUpdates: List<app.localbridge.p2p.ffi.OfferStatusUpdateInfo>,
        val remoteUnpairs: List<String>,
        val partials: List<RemoteP2pResumableDownloadUi>,
        val shared: List<RemoteP2pSharedFileUi>
    )

    override suspend fun createInvitation(): String? {
        val active = requireRunningNode() ?: return null
        updateState { it.copy(lastError = null, status = "Creating invite…") }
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
            updateState {
                it.copy(
                    listenAddrs = addrs.ifEmpty { it.listenAddrs },
                    lastInvitation = token,
                    status = "Waiting for peer to accept invite…"
                )
            }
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
        updateState { it.copy(lastError = null, status = "Pairing directly…") }
        try {
            val (peers, inviterId) = withContext(Dispatchers.IO) {
                withTimeout(12_000) {
                    val inviteInfo = inspectInvitation(token)
                    active.acceptInvitation(token)
                    if (inviteInfo.socketAddrs.isNotEmpty()) {
                        AndroidRemoteP2pSession.peerAddresses[inviteInfo.inviterPeerId] = inviteInfo.socketAddrs
                    }
                    runCatching { fetchAndCacheProfile(active, inviteInfo.inviterPeerId) }
                    persistState(active)
                    Pair(buildPeerList(active), inviteInfo.inviterPeerId)
                }
            }
            updateState {
                it.copy(
                    trustedPeers = peers,
                    recentlyPairedPeerId = inviterId,
                    status = "Paired with ${peerLabel(inviterId)}!"
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Pairing failed", failure)
        }
    }

    override suspend fun pingPeer(peerId: String) {
        val active = requireRunningNode() ?: return
        updateState { it.copy(pingingPeerId = peerId, lastError = null) }
        try {
            val reply = withContext(Dispatchers.IO) {
                withTimeout(8_000) {
                    val conn = getOrConnect(active, peerId)
                    try {
                        val isDirect = conn.isDirect()
                        val pong = conn.ping("lobby-ping".encodeToByteArray())
                        runCatching {
                            val profile = conn.fetchPeerProfile()
                            cachePeerProfile(peerId, profile)
                            persistState(active)
                        }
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
            updateState {
                it.copy(
                    pingingPeerId = null,
                    trustedPeers = buildPeerList(active).map { p ->
                        if (p.peerId == peerId) p.copy(lastStatus = peerLine) else p
                    },
                    status = "Ping: $peerLine"
                )
            }
        } catch (cancelled: CancellationException) {
            updateState { it.copy(pingingPeerId = null) }
            throw cancelled
        } catch (failure: Throwable) {
            val msg = failure.message ?: "timed out"
            updateState {
                it.copy(
                    pingingPeerId = null,
                    trustedPeers = it.trustedPeers.map { p ->
                        if (p.peerId == peerId) p.copy(lastStatus = "Unreachable ($msg)") else p
                    },
                    lastError = msg,
                    status = "Ping failed: $msg"
                )
            }
        }
    }

    override suspend fun diagnosePeer(peerId: String) {
        val active = requireRunningNode() ?: return
        updateState { it.copy(diagnosingPeerId = peerId, lastError = null, status = "Diagnosing direct route…") }
        try {
            val report = withContext(Dispatchers.IO) {
                withTimeout(15_000) {
                    val known = AndroidRemoteP2pSession.peerAddresses[peerId].orEmpty()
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
                        attempts = rep.attempts.map { attempt ->
                            RemoteP2pRouteAttemptUi(
                                addr = attempt.addr,
                                addressClass = attempt.`class`.name,
                                round = attempt.round.toInt(),
                                succeeded = attempt.succeeded,
                                durationMs = (attempt.durationMicros / 1000uL).toLong(),
                                error = attempt.error
                            )
                        }
                    )
                }
            }
            updateState {
                it.copy(
                    diagnosingPeerId = null,
                    lastRouteReport = report,
                    status = "Direct route: ${report.selectedAddr} (${report.selectedClass})"
                )
            }
        } catch (cancelled: CancellationException) {
            updateState { it.copy(diagnosingPeerId = null) }
            throw cancelled
        } catch (failure: Throwable) {
            val msg = failure.message ?: "no direct path"
            updateState {
                it.copy(
                    diagnosingPeerId = null,
                    lastRouteReport = RemoteP2pRouteReportUi(
                        peerId = peerId,
                        selectedAddr = "",
                        selectedClass = "",
                        roundsAttempted = 0,
                        error = msg
                    ),
                    lastError = msg,
                    status = "Route check failed: $msg"
                )
            }
        }
    }

    override fun clearRouteReport() {
        updateState { it.copy(lastRouteReport = null) }
    }

    override fun renamePeer(peerId: String, displayName: String) {
        val cleaned = displayName.trim().take(48)
        if (cleaned.isBlank()) return
        val existing = AndroidRemoteP2pSession.peerProfiles[peerId] ?: StoredPeerProfile()
        AndroidRemoteP2pSession.peerProfiles[peerId] = existing.copy(displayName = cleaned)
        val active = AndroidRemoteP2pSession.node
        if (active != null) {
            runCatching { persistState(active) }
        }
        updateState {
            it.copy(
                trustedPeers = it.trustedPeers.map { p ->
                    if (p.peerId == peerId) p.copy(displayName = cleaned) else p
                },
                status = "Renamed peer to $cleaned"
            )
        }
    }

    override fun updatePeerAddresses(peerId: String, addrs: List<String>) {
        val cleaned = addrs.map { it.trim() }.filter { it.isNotBlank() }.distinct()
        if (cleaned.isEmpty()) {
            AndroidRemoteP2pSession.peerAddresses.remove(peerId)
        } else {
            AndroidRemoteP2pSession.peerAddresses[peerId] = cleaned
        }
        evictConnection(peerId)
        val active = AndroidRemoteP2pSession.node
        if (active != null) {
            runCatching { persistState(active) }
        }
        updateState {
            it.copy(
                trustedPeers = it.trustedPeers.map { p ->
                    if (p.peerId == peerId) p.copy(knownAddrs = cleaned) else p
                },
                status = if (cleaned.isEmpty()) "Cleared saved addresses" else "Updated peer address"
            )
        }
    }

    override suspend fun revokePeer(peerId: String) {
        val active = AndroidRemoteP2pSession.node
        val label = peerLabel(peerId)
        val currentPeers = state.trustedPeers.filterNot { p -> p.peerId == peerId }
        updateState {
            it.copy(
                pingingPeerId = if (it.pingingPeerId == peerId) null else it.pingingPeerId,
                sendingToPeerId = if (it.sendingToPeerId == peerId) null else it.sendingToPeerId,
                incomingOffers = it.incomingOffers.filterNot { o -> o.senderPeerId == peerId },
                outgoingOffers = it.outgoingOffers.filterNot { o -> o.peerId == peerId },
                trustedPeers = it.trustedPeers.filterNot { p -> p.peerId == peerId },
                lastError = null,
                status = "Removing $label…"
            )
        }
        try {
            val (peers, notifiedRemote) = withContext(Dispatchers.IO) {
                var notified = false
                if (active != null) {
                    runCatching {
                        withTimeout(3_000) {
                            getOrConnect(active, peerId).sendUnpair()
                            notified = true
                        }
                    }
                    evictConnection(peerId)
                    runCatching { active.revokePeer(peerId) }
                    AndroidRemoteP2pSession.peerAddresses.remove(peerId)
                    AndroidRemoteP2pSession.peerProfiles.remove(peerId)
                    persistState(active)
                    Pair(buildPeerList(active), notified)
                } else {
                    AndroidRemoteP2pSession.peerAddresses.remove(peerId)
                    AndroidRemoteP2pSession.peerProfiles.remove(peerId)
                    removePeerFromDisk(peerId)
                    Pair(currentPeers, false)
                }
            }
            updateState {
                it.copy(
                    trustedPeers = peers,
                    status = if (notifiedRemote) {
                        "Unpaired $label on both devices"
                    } else {
                        "Removed $label (blocked locally)"
                    }
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Remove failed", failure)
        }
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
            val prefs = context.getSharedPreferences("lobby_security", Context.MODE_PRIVATE)
            val metaRaw = prefs.getString("remote_p2p_peer_meta", null)
            if (!metaRaw.isNullOrBlank()) {
                val meta = JSONObject(metaRaw)
                meta.remove(peerId)
                prefs.edit().putString("remote_p2p_peer_meta", meta.toString()).apply()
            }
        }
    }

    suspend fun sendPickedUriToPeer(
        uri: Uri,
        peerId: String,
        displayNameHint: String? = null
    ) {
        val active = requireRunningNode() ?: return
        updateState {
            it.copy(
                sendingToPeerId = peerId,
                lastError = null,
                status = "Preparing file offer…"
            )
        }
        try {
            val result = withContext(Dispatchers.IO) {
                val name = sanitizeFileName(queryDisplayName(uri, displayNameHint) ?: "shared-file.bin")
                val target = uniqueShareCacheFile(name)
                val input = openPickedInputStream(uri)
                    ?: error("Could not read selected file")
                input.use { src ->
                    target.outputStream().use { dst -> src.copyTo(dst) }
                }
                val token = active.shareFile(target.absolutePath)
                val manifestInfo = inspectManifest(token)
                withTimeout(12_000) {
                    val conn = getOrConnect(active, peerId)
                    try {
                        conn.sendTransferOffer(token)
                    } catch (err: Throwable) {
                        evictConnection(peerId)
                        throw err
                    }
                }
                AndroidRemoteP2pSession.outgoingUriByHash[manifestInfo.rootHashHex] = uri.toString()
                val shared = buildSharedFileList(active)
                Triple(name, target.length(), Pair(manifestInfo.rootHashHex, shared))
            }
            val (safeName, sentSize, hashAndShared) = result
            val (rootHashHex, shared) = hashAndShared
            val outgoing = RemoteP2pOutgoingOfferUi(
                peerId = peerId,
                rootHashHex = rootHashHex,
                fileName = safeName,
                fileSize = sentSize,
                status = "waiting"
            )
            updateState {
                it.copy(
                    sendingToPeerId = null,
                    sharedFiles = shared,
                    outgoingOffers = (listOf(outgoing) + it.outgoingOffers).take(12),
                    status = "Offered $safeName (${formatFileSize(sentSize)}) to ${peerLabel(peerId)}"
                )
            }
        } catch (cancelled: CancellationException) {
            updateState { it.copy(sendingToPeerId = null) }
            throw cancelled
        } catch (failure: Throwable) {
            updateState { it.copy(sendingToPeerId = null) }
            fail("Send failed", failure)
        }
    }

    override suspend fun acceptIncomingOffer(offer: RemoteP2pIncomingOfferUi) {
        val active = requireRunningNode() ?: return
        updateState {
            it.copy(
                incomingOffers = it.incomingOffers.filterNot { o ->
                    o.senderPeerId == offer.senderPeerId && o.rootHashHex == offer.rootHashHex
                }
            )
        }
        val safeName = sanitizeFileName(offer.fileName)
        val outDir = resolveDownloadDir()
        val target = resolveUniqueTargetFile(outDir, safeName, offer.rootHashHex)
        val metaJson = JSONObject()
            .put("type", "offer")
            .put("fileName", target.name)
            .put("totalBytes", offer.fileSize)
            .put("senderPeerId", offer.senderPeerId)
            .put("rootHashHex", offer.rootHashHex)
            .put("chunkSize", offer.chunkSize)
            .put("chunkCount", offer.chunkCount)
        writeDownloadMeta(target, metaJson)

        withContext(Dispatchers.IO) {
            runCatching {
                withTimeout(3_000) {
                    getOrConnect(active, offer.senderPeerId)
                        .sendOfferStatus(offer.rootHashHex, OfferStatusKind.ACCEPTED)
                }
            }
        }
        runTrackedDownload(
            fileName = target.name,
            senderPeerId = offer.senderPeerId,
            rootHashHex = offer.rootHashHex,
            targetFile = target,
            totalBytes = offer.fileSize,
            totalChunks = offer.chunkCount.toLong(),
            notifySenderStatus = true
        ) { handle ->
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
        updateState {
            it.copy(
                incomingOffers = it.incomingOffers.filterNot { o ->
                    o.senderPeerId == offer.senderPeerId && o.rootHashHex == offer.rootHashHex
                },
                status = "Declined ${offer.fileName}"
            )
        }
        val active = AndroidRemoteP2pSession.node ?: return
        Thread {
            runCatching {
                kotlinx.coroutines.runBlocking(Dispatchers.IO) {
                    getOrConnect(active, offer.senderPeerId)
                        .sendOfferStatus(offer.rootHashHex, OfferStatusKind.DECLINED)
                }
            }
        }.start()
    }

    override suspend fun acceptAllOffersFrom(senderPeerId: String) {
        val active = requireRunningNode() ?: return
        val batch = state.incomingOffers.filter { it.senderPeerId == senderPeerId }
        if (batch.isEmpty()) return
        if (batch.size == 1) {
            acceptIncomingOffer(batch.single())
            return
        }
        // Atomically move the whole batch out of pending offers so the card never splits or flickers.
        val batchKeys = batch.map { it.senderPeerId to it.rootHashHex }.toSet()
        updateState {
            it.copy(
                incomingOffers = it.incomingOffers.filterNot { o ->
                    (o.senderPeerId to o.rootHashHex) in batchKeys
                }
            )
        }
        val batchId = "batch-${senderPeerId.take(12)}-${System.currentTimeMillis()}"
        val outDir = resolveDownloadDir()
        val prepared = batch.map { offer ->
            val safeName = sanitizeFileName(offer.fileName)
            val target = resolveUniqueTargetFile(outDir, safeName, offer.rootHashHex)
            val metaJson = JSONObject()
                .put("type", "offer")
                .put("fileName", target.name)
                .put("totalBytes", offer.fileSize)
                .put("senderPeerId", offer.senderPeerId)
                .put("rootHashHex", offer.rootHashHex)
                .put("chunkSize", offer.chunkSize)
                .put("chunkCount", offer.chunkCount)
            writeDownloadMeta(target, metaJson)
            Triple(offer, safeName, target)
        }
        var batchFiles = prepared.map { (offer, _, target) ->
            RemoteP2pActiveBatchFileUi(
                fileName = target.name,
                totalBytes = offer.fileSize,
                bytesDone = 0L,
                rootHashHex = offer.rootHashHex,
                done = false
            )
        }
        val batchTotalBytes = batchFiles.sumOf { it.totalBytes }
        val batchTotalChunks = batch.sumOf { it.chunkCount.toLong() }
        updateState {
            it.copy(
                lastError = null,
                status = "Downloading ${batch.size} files…",
                activeTransfer = RemoteP2pActiveTransferUi(
                    fileName = batchFiles.first().fileName,
                    bytesDone = 0L,
                    totalBytes = batchTotalBytes,
                    chunksDone = 0L,
                    totalChunks = batchTotalChunks,
                    senderPeerId = senderPeerId,
                    rootHashHex = batch.first().rootHashHex,
                    batchId = batchId,
                    batchFiles = batchFiles
                )
            )
        }
        var batchCancelled = false
        for ((index, entry) in prepared.withIndex()) {
            if (batchCancelled) break
            val (offer, safeName, target) = entry
            withContext(Dispatchers.IO) {
                runCatching {
                    withTimeout(3_000) {
                        getOrConnect(active, offer.senderPeerId)
                            .sendOfferStatus(offer.rootHashHex, OfferStatusKind.ACCEPTED)
                    }
                }
            }
            val result = runTrackedDownloadInternal(
                fileName = target.name,
                senderPeerId = offer.senderPeerId,
                rootHashHex = offer.rootHashHex,
                targetFile = target,
                totalBytes = offer.fileSize,
                totalChunks = offer.chunkCount.toLong(),
                notifySenderStatus = true,
                batchId = batchId,
                batchIndex = index,
                batchFilesSnapshot = batchFiles,
                clearActiveOnFinish = false
            ) { handle ->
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
            batchFiles = batchFiles.mapIndexed { idx, bf ->
                if (idx == index) {
                    if (result.succeeded) bf.copy(bytesDone = bf.totalBytes, done = true)
                    else bf.copy(bytesDone = result.bytesDone)
                } else {
                    bf
                }
            }
            if (result.cancelled) batchCancelled = true
        }
        updateState {
            it.copy(
                activeTransfer = null,
                resumableDownloads = scanResumableDownloads(),
                status = if (batchCancelled) {
                    "Cancelled batch · Saved progress for resume"
                } else {
                    "Saved ${batchFiles.count { f -> f.done }}/${batchFiles.size} file(s)"
                }
            )
        }
    }

    override fun declineAllOffersFrom(senderPeerId: String) {
        val batch = state.incomingOffers.filter { it.senderPeerId == senderPeerId }
        batch.forEach { declineIncomingOffer(it) }
    }

    override suspend fun resumePartialDownload(item: RemoteP2pResumableDownloadUi) {
        val active = requireRunningNode() ?: return
        val outDir = resolveDownloadDir()
        val target = File(outDir, item.fileName)
        val meta = readDownloadMeta(target) ?: run {
            updateState { it.copy(status = "Missing resume metadata for ${item.fileName}") }
            return
        }
        val type = meta.optString("type")
        if (type == "manifest") {
            val token = meta.optString("manifestToken")
            if (token.isNotBlank()) {
                downloadManifest(token)
            }
            return
        }
        val offer = RemoteP2pIncomingOfferUi(
            senderPeerId = meta.getString("senderPeerId"),
            rootHashHex = meta.getString("rootHashHex"),
            fileName = item.fileName,
            fileSize = meta.getLong("totalBytes"),
            chunkSize = meta.getInt("chunkSize"),
            chunkCount = meta.getInt("chunkCount")
        )
        runTrackedDownload(
            fileName = target.name,
            senderPeerId = offer.senderPeerId,
            rootHashHex = offer.rootHashHex,
            targetFile = target,
            totalBytes = offer.fileSize,
            totalChunks = offer.chunkCount.toLong(),
            notifySenderStatus = true
        ) { handle ->
            val ffiOffer = IncomingTransferOfferInfo(
                senderPeerId = offer.senderPeerId,
                rootHashHex = offer.rootHashHex,
                fileName = target.name,
                fileSize = offer.fileSize.toULong(),
                chunkSize = offer.chunkSize.toUInt(),
                chunkCount = offer.chunkCount.toUInt()
            )
            getOrConnect(active, offer.senderPeerId)
                .downloadOfferWithHandle(ffiOffer, target.absolutePath, handle)
        }
    }

    override fun discardPartialDownload(item: RemoteP2pResumableDownloadUi) {
        val outDir = resolveDownloadDir()
        val base = File(outDir, item.fileName)
        File("${base.absolutePath}.lobby-part").delete()
        File("${base.absolutePath}.lobby-state").delete()
        File("${base.absolutePath}.lobby-meta.json").delete()
        updateState {
            it.copy(
                resumableDownloads = scanResumableDownloads(),
                status = "Discarded partial ${item.fileName}"
            )
        }
    }

    override suspend fun downloadFromSwarm(
        manifestToken: String,
        peerIds: List<String>,
        seedAfterDownload: Boolean
    ) {
        val active = requireRunningNode() ?: return
        val token = extractRemoteP2pToken(manifestToken, "lobby-file-v1:")
        val info = try {
            withContext(Dispatchers.IO) { inspectManifest(token) }
        } catch (failure: Throwable) {
            fail("Invalid swarm manifest", failure)
            return
        }
        val safeName = sanitizeFileName(info.fileName)
        val outDir = resolveDownloadDir()
        val target = resolveUniqueTargetFile(outDir, safeName, info.rootHashHex)
        updateState { it.copy(status = "Connecting to ${peerIds.size} swarm peer(s)…", lastError = null) }
        try {
            val report = withContext(Dispatchers.IO) {
                val sources = peerIds.mapNotNull { pid ->
                    runCatching { getOrConnect(active, pid) }.getOrNull()
                }
                if (sources.isEmpty()) error("No swarm peer could be reached directly")
                active.downloadFromSwarm(token, target.absolutePath, sources, seedAfterDownload)
            }
            val savedFile = File(report.outputPath)
            withContext(Dispatchers.IO) {
                recordHistory(
                    fileName = savedFile.name,
                    peerId = info.ownerPeerId,
                    size = report.fileSize.toLong(),
                    uri = savedFile.toURI().toString(),
                    direction = "in",
                    status = "completed"
                )
            }
            onHistoryUpdated()
            val shared = withContext(Dispatchers.IO) { buildSharedFileList(active) }
            updateState {
                it.copy(
                    sharedFiles = shared,
                    status = "Swarm saved ${savedFile.name} (${report.perPeerChunks.size} peer(s))"
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Swarm download failed", failure)
        }
    }

    override suspend fun unshareFile(rootHashHex: String) {
        val active = AndroidRemoteP2pSession.node ?: return
        val shared = withContext(Dispatchers.IO) {
            runCatching { active.unshareFile(rootHashHex) }
            buildSharedFileList(active)
        }
        updateState { it.copy(sharedFiles = shared, status = "Removed shared file") }
    }

    override suspend fun clearSharedFilesCache() {
        val active = AndroidRemoteP2pSession.node
        withContext(Dispatchers.IO) {
            active?.sharedFiles()?.forEach { file ->
                runCatching { active.unshareFile(file.rootHashHex) }
            }
            shareCacheDir.listFiles()?.forEach { runCatching { it.deleteRecursively() } }
        }
        updateState { it.copy(sharedFiles = emptyList(), status = "Cleared shared P2P cache") }
    }

    suspend fun sharePickedUri(uri: Uri, displayNameHint: String? = null) {
        val active = requireRunningNode() ?: return
        updateState { it.copy(lastError = null, status = "Preparing signed manifest…") }
        try {
            val result = withContext(Dispatchers.IO) {
                val safeName = sanitizeFileName(queryDisplayName(uri, displayNameHint) ?: "shared-file.bin")
                val target = uniqueShareCacheFile(safeName)
                val input = openPickedInputStream(uri)
                    ?: error("Could not read selected file")
                input.use { src ->
                    target.outputStream().use { dst -> src.copyTo(dst) }
                }
                val token = active.shareFile(target.absolutePath)
                Triple(safeName, token, buildSharedFileList(active))
            }
            val (safeName, token, shared) = result
            updateState {
                it.copy(
                    lastManifest = token,
                    lastSharedFileName = safeName,
                    sharedFiles = shared,
                    status = "Ready to share $safeName"
                )
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Share failed", failure)
        }
    }

    override fun previewManifest(rawTokenOrLink: String) {
        val token = extractRemoteP2pToken(rawTokenOrLink, "lobby-file-v1:")
        if (!token.startsWith("lobby-file-v1:")) {
            updateState { it.copy(pendingManifest = null) }
            return
        }
        try {
            val info = inspectManifest(token)
            updateState {
                it.copy(
                    pendingManifest = RemoteP2pManifestPreview(
                        token = token,
                        ownerPeerId = info.ownerPeerId,
                        fileName = info.fileName,
                        fileSize = info.fileSize.toLong(),
                        totalChunks = info.totalChunks.toLong()
                    ),
                    lastError = null
                )
            }
        } catch (failure: Throwable) {
            updateState {
                it.copy(
                    pendingManifest = null,
                    lastError = "Invalid manifest: ${failure.message ?: "check token"}"
                )
            }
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
        val outDir = resolveDownloadDir()
        val target = resolveUniqueTargetFile(outDir, safeName, info.rootHashHex)
        val metaJson = JSONObject()
            .put("type", "manifest")
            .put("fileName", target.name)
            .put("totalBytes", info.fileSize.toLong())
            .put("senderPeerId", info.ownerPeerId)
            .put("rootHashHex", info.rootHashHex)
            .put("manifestToken", token)
        writeDownloadMeta(target, metaJson)

        runTrackedDownload(
            fileName = target.name,
            senderPeerId = info.ownerPeerId,
            rootHashHex = info.rootHashHex,
            targetFile = target,
            totalBytes = info.fileSize.toLong(),
            totalChunks = info.totalChunks.toLong(),
            notifySenderStatus = false
        ) { handle ->
            val conn = getOrConnect(active, info.ownerPeerId)
            conn.downloadFileWithHandle(token, target.absolutePath, handle)
        }
    }

    private data class TrackedDownloadOutcome(
        val succeeded: Boolean,
        val cancelled: Boolean,
        val bytesDone: Long
    )

    private suspend fun runTrackedDownload(
        fileName: String,
        senderPeerId: String,
        rootHashHex: String,
        targetFile: File,
        totalBytes: Long,
        totalChunks: Long,
        notifySenderStatus: Boolean,
        block: suspend (TransferHandle) -> app.localbridge.p2p.ffi.DownloadReportInfo
    ) {
        runTrackedDownloadInternal(
            fileName = fileName,
            senderPeerId = senderPeerId,
            rootHashHex = rootHashHex,
            targetFile = targetFile,
            totalBytes = totalBytes,
            totalChunks = totalChunks,
            notifySenderStatus = notifySenderStatus,
            batchId = "",
            batchIndex = -1,
            batchFilesSnapshot = emptyList(),
            clearActiveOnFinish = true,
            block = block
        )
    }

    private suspend fun runTrackedDownloadInternal(
        fileName: String,
        senderPeerId: String,
        rootHashHex: String,
        targetFile: File,
        totalBytes: Long,
        totalChunks: Long,
        notifySenderStatus: Boolean,
        batchId: String,
        batchIndex: Int,
        batchFilesSnapshot: List<RemoteP2pActiveBatchFileUi>,
        clearActiveOnFinish: Boolean,
        block: suspend (TransferHandle) -> app.localbridge.p2p.ffi.DownloadReportInfo
    ): TrackedDownloadOutcome = AndroidRemoteP2pSession.downloadMutex.withLock {
        val handle = TransferHandle()
        AndroidRemoteP2pSession.activeHandle = handle
        val isBatch = batchIndex >= 0 && batchFilesSnapshot.isNotEmpty()
        val priorBatchBytes = if (isBatch) {
            batchFilesSnapshot.take(batchIndex).sumOf { it.totalBytes }
        } else {
            0L
        }
        val overallTotalBytes = if (isBatch) batchFilesSnapshot.sumOf { it.totalBytes } else totalBytes
        val initialBatchFiles = if (isBatch) batchFilesSnapshot else emptyList()
        updateState {
            it.copy(
                lastError = null,
                status = "Downloading $fileName…",
                activeTransfer = RemoteP2pActiveTransferUi(
                    fileName = fileName,
                    bytesDone = priorBatchBytes,
                    totalBytes = overallTotalBytes,
                    chunksDone = 0L,
                    totalChunks = totalChunks,
                    senderPeerId = senderPeerId,
                    rootHashHex = rootHashHex,
                    batchId = batchId,
                    batchFiles = initialBatchFiles
                )
            )
        }
        val startTimeNanos = System.nanoTime()
        var baselineBytes = -1L
        var lastBytesDone = 0L

        try {
            val report = coroutineScope {
                val poller = launch(Dispatchers.IO) {
                    while (isActive) {
                        delay(150)
                        val snap = handle.snapshot()
                        val doneBytes = snap.bytesDone.toLong()
                        lastBytesDone = doneBytes
                        if (baselineBytes < 0L) baselineBytes = doneBytes
                        val elapsedSec = ((System.nanoTime() - startTimeNanos) / 1_000_000_000.0)
                            .coerceAtLeast(0.1)
                        val transferred = (doneBytes - baselineBytes).coerceAtLeast(0L)
                        val speed = if (snap.paused) 0.0 else transferred / elapsedSec
                        val overallDone = if (isBatch) priorBatchBytes + doneBytes else doneBytes
                        val remaining = (overallTotalBytes - overallDone).coerceAtLeast(0L)
                        val eta = if (speed > 1.0 && !snap.paused) (remaining / speed).toLong() else -1L
                        val updatedBatchFiles = if (isBatch) {
                            batchFilesSnapshot.mapIndexed { idx, bf ->
                                if (idx == batchIndex) bf.copy(bytesDone = doneBytes) else bf
                            }
                        } else {
                            emptyList()
                        }
                        val ui = RemoteP2pActiveTransferUi(
                            fileName = fileName,
                            bytesDone = overallDone,
                            totalBytes = overallTotalBytes,
                            chunksDone = snap.chunksDone.toLong(),
                            totalChunks = totalChunks,
                            resumedChunks = snap.resumedChunks.toLong(),
                            speedBytesPerSec = speed,
                            etaSeconds = eta,
                            paused = snap.paused,
                            senderPeerId = senderPeerId,
                            rootHashHex = rootHashHex,
                            batchId = batchId,
                            batchFiles = updatedBatchFiles
                        )
                        withContext(Dispatchers.Main) {
                            updateState { it.copy(activeTransfer = ui) }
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
                metaFileFor(targetFile).delete()
                recordHistory(
                    fileName = savedName,
                    peerId = senderPeerId,
                    size = report.fileSize.toLong(),
                    uri = savedFile.toURI().toString(),
                    direction = "in",
                    status = "completed"
                )
                if (notifySenderStatus) {
                    val active = AndroidRemoteP2pSession.node
                    if (active != null) {
                        runCatching {
                            getOrConnect(active, senderPeerId)
                                .sendOfferStatus(rootHashHex, OfferStatusKind.COMPLETED)
                        }
                    }
                }
            }
            LobbyNotifications.show(
                context = context,
                id = ("p2p-done-$rootHashHex").hashCode(),
                title = "Direct P2P file saved",
                text = "$savedName (${formatFileSize(report.fileSize.toLong())}) from ${peerLabel(senderPeerId)}",
                openInbox = true,
                previewCandidates = listOf(
                    LobbyNotifications.PreviewCandidate("", savedName, guessMime(savedName), report.fileSize.toLong())
                )
            )
            onHistoryUpdated()
            val finishedBatchFiles = if (isBatch) {
                batchFilesSnapshot.mapIndexed { idx, bf ->
                    if (idx == batchIndex) bf.copy(bytesDone = bf.totalBytes, done = true) else bf
                }
            } else {
                emptyList()
            }
            updateState {
                it.copy(
                    activeTransfer = if (clearActiveOnFinish) {
                        null
                    } else {
                        RemoteP2pActiveTransferUi(
                            fileName = fileName,
                            bytesDone = priorBatchBytes + report.fileSize.toLong(),
                            totalBytes = overallTotalBytes,
                            chunksDone = totalChunks,
                            totalChunks = totalChunks,
                            senderPeerId = senderPeerId,
                            rootHashHex = rootHashHex,
                            batchId = batchId,
                            batchFiles = finishedBatchFiles
                        )
                    },
                    resumableDownloads = scanResumableDownloads(),
                    status = "Saved $savedName (${formatFileSize(report.fileSize.toLong())}, verified)"
                )
            }
            TrackedDownloadOutcome(succeeded = true, cancelled = false, bytesDone = report.fileSize.toLong())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            val wasCancelled = handle.isCancelled()
            if (wasCancelled && notifySenderStatus) {
                val active = AndroidRemoteP2pSession.node
                if (active != null) {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            getOrConnect(active, senderPeerId)
                                .sendOfferStatus(rootHashHex, OfferStatusKind.CANCELLED)
                        }
                    }
                }
            }
            updateState {
                it.copy(
                    activeTransfer = if (clearActiveOnFinish) null else it.activeTransfer,
                    resumableDownloads = scanResumableDownloads(),
                    lastError = if (wasCancelled) null else (failure.message ?: "Download failed"),
                    status = if (wasCancelled) {
                        "Cancelled $fileName · Saved for resume"
                    } else {
                        "Download failed: ${failure.message ?: failure::class.simpleName}"
                    }
                )
            }
            TrackedDownloadOutcome(succeeded = false, cancelled = wasCancelled, bytesDone = lastBytesDone)
        } finally {
            AndroidRemoteP2pSession.activeHandle = null
        }
    }

    override fun togglePauseActiveTransfer() {
        val handle = AndroidRemoteP2pSession.activeHandle ?: return
        if (handle.isPaused()) handle.resume() else handle.pause()
    }

    override fun cancelActiveTransfer() {
        AndroidRemoteP2pSession.activeHandle?.cancel()
    }

    override fun clearPendingManifest() {
        updateState { it.copy(pendingManifest = null) }
    }

    override fun clearRecentlyPaired() {
        updateState { it.copy(recentlyPairedPeerId = null) }
    }

    override fun release() {
        // Keep the node running inside AndroidRemoteP2pSession so background transfers survive.
    }

    private suspend fun getOrConnect(active: P2pNode, peerId: String): PeerConnection {
        AndroidRemoteP2pSession.peerConnections[peerId]?.let { existing ->
            return existing
        }
        val fresh = connectSmart(active, peerId)
        AndroidRemoteP2pSession.peerConnections[peerId] = fresh
        return fresh
    }

    private suspend fun fetchAndCacheProfile(active: P2pNode, peerId: String) {
        val conn = getOrConnect(active, peerId)
        val profile = conn.fetchPeerProfile()
        cachePeerProfile(peerId, profile)
        persistState(active)
    }

    private fun cachePeerProfile(peerId: String, profile: PeerProfileInfo) {
        val existing = AndroidRemoteP2pSession.peerProfiles[peerId]
        val nextName = profile.displayName.trim().ifBlank { existing?.displayName.orEmpty() }
        if (nextName.isNotBlank() || profile.avatarId.isNotBlank()) {
            AndroidRemoteP2pSession.peerProfiles[peerId] = StoredPeerProfile(
                displayName = nextName,
                avatarId = profile.avatarId.ifBlank { ProfileAvatarPreset.SIGIL.id },
                avatarColorId = profile.avatarColorId.ifBlank { ProfileAvatarColorPreset.ACCENT.id },
                platform = profile.platform.ifBlank { "android" }
            )
        }
    }

    private fun evictConnection(peerId: String) {
        val removed = AndroidRemoteP2pSession.peerConnections.remove(peerId) ?: return
        try {
            removed.closeConnection()
        } catch (_: Throwable) {
        }
    }

    private fun closeAllConnections() {
        val iterator = AndroidRemoteP2pSession.peerConnections.entries.iterator()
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
        val known = AndroidRemoteP2pSession.peerAddresses[peerId].orEmpty()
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
            val profile = AndroidRemoteP2pSession.peerProfiles[device.peerId]
            RemoteP2pPeerUi(
                peerId = device.peerId,
                pairedAtUnixSecs = device.pairedAtUnixSecs.toLong(),
                knownAddrs = AndroidRemoteP2pSession.peerAddresses[device.peerId].orEmpty(),
                displayName = profile?.displayName.orEmpty(),
                avatarId = profile?.avatarId ?: ProfileAvatarPreset.SIGIL.id,
                avatarColorId = profile?.avatarColorId ?: ProfileAvatarColorPreset.ACCENT.id,
                platform = DevicePlatform.fromTxt(profile?.platform)
            )
        }

    private fun buildSharedFileList(active: P2pNode): List<RemoteP2pSharedFileUi> =
        runCatching {
            active.sharedFiles().map { file ->
                RemoteP2pSharedFileUi(
                    rootHashHex = file.rootHashHex,
                    fileName = file.fileName,
                    fileSize = file.fileSize.toLong()
                )
            }
        }.getOrDefault(emptyList())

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
        val active = AndroidRemoteP2pSession.node
        if (active == null) {
            updateState { it.copy(lastError = "Tap Start node first", status = "Node is offline") }
        }
        return active
    }

    private fun fail(prefix: String, failure: Throwable) {
        val detail = failure.message ?: failure::class.simpleName ?: "unknown error"
        updateState {
            it.copy(
                startingOrStopping = false,
                lastError = detail,
                status = "$prefix: $detail"
            )
        }
    }

    private fun keyWrapSecretKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "lobby.remote_p2p.ed25519.wrap.v1"
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun saveIdentityKey(rawKey: ByteArray) {
        try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, keyWrapSecretKey())
            val iv = cipher.iv
            val ciphertext = cipher.doFinal(rawKey)
            val blob = ByteArray(1 + iv.size + ciphertext.size)
            blob[0] = iv.size.toByte()
            System.arraycopy(iv, 0, blob, 1, iv.size)
            System.arraycopy(ciphertext, 0, blob, 1 + iv.size, ciphertext.size)
            encryptedKeyFile.writeBytes(blob)
            legacyIdentityKeyFile.takeIf(File::exists)?.delete()
        } catch (_: Throwable) {
            legacyIdentityKeyFile.writeBytes(rawKey)
        }
    }

    private fun loadIdentityKey(): ByteArray? {
        if (encryptedKeyFile.isFile) {
            val decoded = runCatching {
                val blob = encryptedKeyFile.readBytes()
                val ivLen = blob[0].toInt() and 0xFF
                val iv = blob.copyOfRange(1, 1 + ivLen)
                val ciphertext = blob.copyOfRange(1 + ivLen, blob.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, keyWrapSecretKey(), GCMParameterSpec(128, iv))
                cipher.doFinal(ciphertext)
            }.getOrNull()
            if (decoded != null && decoded.size == 32) return decoded
        }
        val legacy = legacyIdentityKeyFile.takeIf { it.isFile && it.length() == 32L }?.readBytes()
        if (legacy != null) {
            // Migrate plaintext key into Keystore-wrapped storage immediately.
            saveIdentityKey(legacy)
            return legacy
        }
        return null
    }

    private data class LoadedState(
        val snapshot: TrustSnapshotInfo?,
        val addresses: Map<String, List<String>>,
        val profiles: Map<String, StoredPeerProfile>
    )

    private fun persistState(active: P2pNode) {
        val snapshot = active.exportTrustSnapshot()
        val peerMeta = JSONObject().apply {
            AndroidRemoteP2pSession.peerProfiles.forEach { (peer, p) ->
                put(
                    peer,
                    JSONObject()
                        .put("name", p.displayName)
                        .put("avatarId", p.avatarId)
                        .put("avatarColorId", p.avatarColorId)
                        .put("platform", p.platform)
                )
            }
        }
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
                    AndroidRemoteP2pSession.peerAddresses.forEach { (peer, addrs) -> put(peer, JSONArray(addrs)) }
                }
            )
            put("peerProfiles", peerMeta)
        }
        trustSnapshotFile.writeText(json.toString())
        // Mirror non-secret peer display metadata for ConfigBackupStore.
        context.getSharedPreferences("lobby_security", Context.MODE_PRIVATE)
            .edit()
            .putString("remote_p2p_peer_meta", peerMeta.toString())
            .apply()
    }

    private fun loadPersistedState(): LoadedState {
        val profiles = mutableMapOf<String, StoredPeerProfile>()
        val backupMetaRaw = context.getSharedPreferences("lobby_security", Context.MODE_PRIVATE)
            .getString("remote_p2p_peer_meta", null)
        if (!backupMetaRaw.isNullOrBlank()) {
            runCatching { parseProfiles(JSONObject(backupMetaRaw), profiles) }
        }
        if (!trustSnapshotFile.isFile) return LoadedState(null, emptyMap(), profiles)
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
            json.optJSONObject("peerProfiles")?.let { parseProfiles(it, profiles) }
            LoadedState(
                TrustSnapshotInfo(
                    version = json.optInt("version", 1).toUInt(),
                    trustedDevices = trusted,
                    revokedPeers = revoked,
                    consumedInvitationNonces = nonces
                ),
                addrMap,
                profiles
            )
        } catch (_: Throwable) {
            LoadedState(null, emptyMap(), profiles)
        }
    }

    private fun parseProfiles(obj: JSONObject, out: MutableMap<String, StoredPeerProfile>) {
        val keys = obj.keys()
        while (keys.hasNext()) {
            val peerId = keys.next()
            val item = obj.optJSONObject(peerId) ?: continue
            out[peerId] = StoredPeerProfile(
                displayName = item.optString("name", ""),
                avatarId = item.optString("avatarId", ProfileAvatarPreset.SIGIL.id),
                avatarColorId = item.optString("avatarColorId", ProfileAvatarColorPreset.ACCENT.id),
                platform = item.optString("platform", "android")
            )
        }
    }

    private fun resolveUniqueTargetFile(outDir: File, safeName: String, rootHashHex: String): File {
        val direct = File(outDir, safeName)
        val existingMeta = readDownloadMeta(direct)
        if (existingMeta?.optString("rootHashHex") == rootHashHex) return direct
        val uniqueName = LobbyFileNames.uniqueName(safeName) { candidate ->
            val file = File(outDir, candidate)
            file.exists() || File("${file.absolutePath}.lobby-part").exists()
        }
        return File(outDir, uniqueName)
    }

    private fun metaFileFor(target: File): File = File("${target.absolutePath}.lobby-meta.json")

    private fun writeDownloadMeta(target: File, json: JSONObject) {
        runCatching { metaFileFor(target).writeText(json.toString()) }
    }

    private fun readDownloadMeta(target: File): JSONObject? {
        val file = metaFileFor(target)
        if (!file.isFile) return null
        return runCatching { JSONObject(file.readText()) }.getOrNull()
    }

    private fun scanResumableDownloads(): List<RemoteP2pResumableDownloadUi> {
        val dir = runCatching { resolveDownloadDir() }.getOrNull() ?: return emptyList()
        val files = dir.listFiles() ?: return emptyList()
        return files.filter { it.name.endsWith(".lobby-part") }.mapNotNull { partFile ->
            val targetName = partFile.name.removeSuffix(".lobby-part")
            val target = File(dir, targetName)
            val meta = readDownloadMeta(target)
            RemoteP2pResumableDownloadUi(
                id = partFile.absolutePath,
                fileName = targetName,
                partialBytes = partFile.length(),
                totalBytes = meta?.optLong("totalBytes", 0L) ?: 0L,
                senderPeerId = meta?.optString("senderPeerId").orEmpty(),
                canResumeDirectly = meta != null
            )
        }.sortedBy { it.fileName.lowercase() }
    }

    private fun queryDisplayName(uri: Uri, hint: String? = null): String? {
        val cleanedHint = hint?.trim()?.takeIf { it.isNotBlank() && it != "shared-file" }
        if (cleanedHint != null) return cleanedHint
        if (uri.scheme == "file") {
            val fileName = uri.path?.let { File(it).name }?.takeIf { it.isNotBlank() }
            if (fileName != null) return fileName
        }
        val fromResolver = runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor -> if (cursor.moveToFirst()) cursor.getString(0) else null }
        }.getOrNull()?.takeIf { it.isNotBlank() }
        if (fromResolver != null) return fromResolver
        val fromDoc = runCatching {
            androidx.documentfile.provider.DocumentFile.fromSingleUri(context, uri)?.name
        }.getOrNull()?.takeIf { it.isNotBlank() }
        if (fromDoc != null) return fromDoc
        val fromSegment = uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.substringAfterLast(':')
            ?.takeIf { it.isNotBlank() && !it.all(Char::isDigit) }
        return fromSegment
    }

    private fun openPickedInputStream(uri: Uri): java.io.InputStream? =
        if (uri.scheme == "file") {
            uri.path?.let { File(it).takeIf(File::isFile)?.inputStream() }
        } else {
            context.contentResolver.openInputStream(uri)
        }

    private fun uniqueShareCacheFile(safeName: String): File {
        val candidate = File(shareCacheDir, safeName)
        if (!candidate.exists()) return candidate
        val unique = LobbyFileNames.uniqueName(safeName) { File(shareCacheDir, it).exists() }
        return File(shareCacheDir, unique)
    }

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

    private fun guessMime(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return if (ext.isNotEmpty()) {
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        } else {
            "application/octet-stream"
        }
    }

    private fun recordHistory(
        fileName: String,
        peerId: String,
        size: Long,
        uri: String,
        direction: String,
        status: String
    ) {
        TransferHistoryStore.add(
            context,
            TransferHistoryEntry(
                id = "p2p-${System.currentTimeMillis()}",
                name = fileName,
                sender = peerLabel(peerId),
                size = size,
                mimeType = guessMime(fileName),
                timestamp = System.currentTimeMillis(),
                status = status,
                uri = uri,
                direction = direction
            )
        )
    }

    private fun peerLabel(peerId: String): String {
        val profile = AndroidRemoteP2pSession.peerProfiles[peerId]?.displayName?.trim()
        return if (!profile.isNullOrBlank()) profile else "P2P-${shortPeerId(peerId)}"
    }

    private fun shortPeerId(peerId: String): String =
        if (peerId.length <= 12) peerId else "${peerId.take(6)}…${peerId.takeLast(4)}"
}

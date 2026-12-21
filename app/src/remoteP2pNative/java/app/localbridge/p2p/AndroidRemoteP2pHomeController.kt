package app.localbridge.p2p

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.localbridge.p2p.ffi.ConnectivityConfigInfo
import app.localbridge.p2p.ffi.DhtDiscoveryConfigInfo
import app.localbridge.p2p.ffi.P2pNode
import app.localbridge.p2p.ffi.PeerConnection
import app.localbridge.p2p.ffi.RevokedPeerInfo
import app.localbridge.p2p.ffi.TrustSnapshotInfo
import app.localbridge.p2p.ffi.TrustedDeviceInfo
import app.localbridge.p2p.ffi.inspectInvitation
import app.localbridge.p2p.ffi.inspectManifest
import app.localbridge.shared.RemoteP2pHomeController
import app.localbridge.shared.RemoteP2pManifestPreview
import app.localbridge.shared.RemoteP2pPeerUi
import app.localbridge.shared.RemoteP2pUiState
import java.io.File
import java.net.Inet6Address
import java.net.NetworkInterface
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Android Home controller backed directly by the bundled Rust `lobby_p2p_ffi`
 * node. Gathers real device interface addresses so invitations never contain
 * `0.0.0.0`, remembers paired peers' direct addresses automatically, enables
 * optional Mainline DHT + UPnP for cross-network discovery, and saves received
 * files under their verified manifest filename.
 */
class AndroidRemoteP2pHomeController(
    private val context: Context
) : RemoteP2pHomeController {
    override val available: Boolean = true

    override var state: RemoteP2pUiState by mutableStateOf(RemoteP2pUiState())
        private set

    @Volatile
    private var node: P2pNode? = null

    private val peerAddresses = mutableMapOf<String, List<String>>()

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
            status = if (state.running) {
                "Restart node to apply discovery change"
            } else {
                state.status
            }
        )
    }

    override suspend fun toggleNode() {
        if (node != null) stopNode() else startNode()
    }

    private suspend fun startNode() {
        val wantInternet = state.internetDiscoveryEnabled
        state = state.copy(busy = true, lastError = null, status = "Starting Direct P2P node…")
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
                busy = false,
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
        val active = node ?: return
        state = state.copy(busy = true, status = "Stopping Direct P2P node…")
        try {
            withContext(Dispatchers.IO) {
                persistState(active)
                active.shutdown()
            }
        } catch (_: Throwable) {
            // Best-effort cleanup.
        } finally {
            node = null
            state = state.copy(
                running = false,
                busy = false,
                status = "Offline · Tap Start node",
                lastError = null
            )
        }
    }

    override suspend fun createInvitation(): String? {
        val active = requireRunningNode() ?: return null
        state = state.copy(busy = true, lastError = null, status = "Creating invite…")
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
                busy = false,
                listenAddrs = addrs.ifEmpty { state.listenAddrs },
                lastInvitation = token,
                status = "Invite ready (${addrs.size} direct ${if (addrs.size == 1) "addr" else "addrs"})"
            )
            token
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Could not create invite", failure)
            null
        }
    }

    override suspend fun acceptInvitation(token: String) {
        val active = requireRunningNode() ?: return
        val trimmed = token.trim()
        state = state.copy(busy = true, lastError = null, status = "Pairing directly…")
        try {
            val peers = withContext(Dispatchers.IO) {
                val inviteInfo = inspectInvitation(trimmed)
                active.acceptInvitation(trimmed)
                if (inviteInfo.socketAddrs.isNotEmpty()) {
                    peerAddresses[inviteInfo.inviterPeerId] = inviteInfo.socketAddrs
                }
                persistState(active)
                buildPeerList(active)
            }
            state = state.copy(
                busy = false,
                trustedPeers = peers,
                status = "Paired · ${peers.size} trusted ${if (peers.size == 1) "device" else "devices"}"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Pairing failed", failure)
        }
    }

    override suspend fun pingPeer(peerId: String) {
        val active = requireRunningNode() ?: return
        state = state.copy(busy = true, lastError = null, status = "Pinging peer…")
        try {
            val reply = withContext(Dispatchers.IO) {
                var conn: PeerConnection? = null
                try {
                    val opened = connectSmart(active, peerId)
                    conn = opened
                    val isDirect = opened.isDirect()
                    val pong = opened.ping("lobby-ping".encodeToByteArray())
                    Pair(isDirect, pong.roundTripMicros)
                } finally {
                    try {
                        conn?.closeConnection()
                    } catch (_: Throwable) {
                    }
                }
            }
            val (isDirect, rttMicros) = reply
            val ms = rttMicros.toLong() / 1000.0
            val formattedRtt = if (rttMicros < 1000uL) "${rttMicros} µs" else String.format("%.1f ms", ms)
            val peerLine = if (isDirect) "Direct · $formattedRtt" else "Non-direct rejected"
            state = state.copy(
                busy = false,
                trustedPeers = state.trustedPeers.map {
                    if (it.peerId == peerId) it.copy(lastStatus = peerLine) else it
                },
                status = "Ping: $peerLine"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Ping failed", failure)
        }
    }

    override suspend fun revokePeer(peerId: String) {
        val active = requireRunningNode() ?: return
        state = state.copy(busy = true, lastError = null, status = "Revoking device…")
        try {
            val peers = withContext(Dispatchers.IO) {
                active.revokePeer(peerId)
                peerAddresses.remove(peerId)
                persistState(active)
                buildPeerList(active)
            }
            state = state.copy(
                busy = false,
                trustedPeers = peers,
                status = "Device revoked"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Revoke failed", failure)
        }
    }

    suspend fun sharePickedUri(uri: Uri) {
        val active = requireRunningNode() ?: return
        state = state.copy(busy = true, lastError = null, status = "Preparing signed manifest…")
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
                busy = false,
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

    override fun previewManifest(token: String) {
        val trimmed = token.trim()
        if (!trimmed.startsWith("lobby-file-v1:")) {
            state = state.copy(pendingManifest = null)
            return
        }
        try {
            val info = inspectManifest(trimmed)
            state = state.copy(
                pendingManifest = RemoteP2pManifestPreview(
                    token = trimmed,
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

    override suspend fun downloadManifest(token: String) {
        val active = requireRunningNode() ?: return
        val trimmed = token.trim()
        state = state.copy(busy = true, lastError = null, status = "Downloading & verifying…")
        try {
            val report = withContext(Dispatchers.IO) {
                val info = inspectManifest(trimmed)
                val outDir = resolveDownloadDir()
                val safeName = sanitizeFileName(info.fileName)
                val target = File(outDir, safeName)
                var conn: PeerConnection? = null
                try {
                    val opened = connectSmart(active, info.ownerPeerId)
                    conn = opened
                    opened.downloadFile(trimmed, target.absolutePath)
                } finally {
                    try {
                        conn?.closeConnection()
                    } catch (_: Throwable) {
                    }
                }
            }
            val savedName = File(report.outputPath).name
            state = state.copy(
                busy = false,
                status = "Saved $savedName (${app.localbridge.shared.formatFileSize(report.fileSize.toLong())}, verified)"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Download failed", failure)
        }
    }

    override fun clearPendingManifest() {
        state = state.copy(pendingManifest = null)
    }

    override fun release() {
        val active = node ?: return
        node = null
        runBlocking(Dispatchers.IO) {
            try {
                persistState(active)
                active.shutdown()
            } catch (_: Throwable) {
            }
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
                // Keep whatever Iroh reported.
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
            busy = false,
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
            put(
                "nonces",
                JSONArray().apply {
                    snapshot.consumedInvitationNonces.forEach { put(it) }
                }
            )
            put(
                "peerAddrs",
                JSONObject().apply {
                    peerAddresses.forEach { (peer, addrs) ->
                        put(peer, JSONArray(addrs))
                    }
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
                for (i in 0 until arr.length()) {
                    nonces += arr.getString(i)
                }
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
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }

    private fun sanitizeFileName(raw: String): String {
        val base = raw.substringAfterLast('/').substringAfterLast('\\').trim()
        val cleaned = base.replace(Regex("[^A-Za-z0-9._-]"), "_")
        return cleaned.ifBlank { "shared-file.bin" }.trimStart('.').ifBlank { "shared-file.bin" }
    }

    private fun resolveDownloadDir(): File {
        val publicDir = try {
            File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
                "LoBBY/RemoteP2P"
            ).apply { mkdirs() }
        } catch (_: Throwable) {
            null
        }
        if (publicDir != null && publicDir.exists() && publicDir.canWrite()) return publicDir
        return File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "RemoteP2P")
            .apply { mkdirs() }
    }
}

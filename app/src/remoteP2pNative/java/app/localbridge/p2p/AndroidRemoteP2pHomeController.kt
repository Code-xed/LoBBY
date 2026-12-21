package app.localbridge.p2p

import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.localbridge.p2p.ffi.P2pNode
import app.localbridge.p2p.ffi.PeerConnection
import app.localbridge.p2p.ffi.RevokedPeerInfo
import app.localbridge.p2p.ffi.TrustSnapshotInfo
import app.localbridge.p2p.ffi.TrustedDeviceInfo
import app.localbridge.shared.RemoteP2pHomeController
import app.localbridge.shared.RemoteP2pPeerUi
import app.localbridge.shared.RemoteP2pUiState
import java.io.File
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Android Home controller backed directly by the bundled Rust `lobby_p2p_ffi`
 * node. Identity keys and trust snapshots are persisted in app-private storage;
 * all trust, revocation, manifest, and no-relay checks remain in Rust.
 */
class AndroidRemoteP2pHomeController(
    private val context: Context
) : RemoteP2pHomeController {
    override val available: Boolean = true

    override var state: RemoteP2pUiState by mutableStateOf(RemoteP2pUiState())
        private set

    @Volatile
    private var node: P2pNode? = null

    private val storageDir: File
        get() = File(context.filesDir, "remote_p2p").apply { mkdirs() }

    private val identityKeyFile: File
        get() = File(storageDir, "ed25519.key")

    private val trustSnapshotFile: File
        get() = File(storageDir, "trust_snapshot.json")

    private val shareCacheDir: File
        get() = File(context.cacheDir, "remote_p2p_shares").apply { mkdirs() }

    override suspend fun toggleNode() {
        if (node != null) {
            stopNode()
        } else {
            startNode()
        }
    }

    private suspend fun startNode() {
        state = state.copy(busy = true, lastError = null, status = "Starting Direct P2P node…")
        try {
            val started = withContext(Dispatchers.IO) {
                val existingKey = identityKeyFile.takeIf { it.isFile && it.length() == 32L }?.readBytes()
                val created = P2pNode.bindDirect(existingKey, emptyList(), emptyList())
                if (existingKey == null) {
                    identityKeyFile.writeBytes(created.exportSecretKey())
                }
                loadTrustSnapshot()?.let { snapshot ->
                    created.importTrustSnapshot(snapshot)
                }
                val addr = created.localAddress()
                val peers = created.trustedDevices().map {
                    RemoteP2pPeerUi(peerId = it.peerId, pairedAtUnixSecs = it.pairedAtUnixSecs.toLong())
                }
                Triple(created, addr, peers)
            }
            val (created, addr, peers) = started
            node = created
            state = state.copy(
                running = true,
                busy = false,
                peerId = addr.peerId,
                listenAddrs = addr.socketAddrs,
                trustedPeers = peers,
                status = "Direct P2P live · ${peers.size} trusted ${if (peers.size == 1) "peer" else "peers"}",
                lastError = null
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Failed to start P2P node", failure)
        }
    }

    private suspend fun stopNode() {
        val active = node ?: return
        state = state.copy(busy = true, status = "Stopping Direct P2P node…")
        try {
            withContext(Dispatchers.IO) {
                persistTrustSnapshot(active)
                active.shutdown()
            }
        } catch (_: Throwable) {
            // Best effort shutdown.
        } finally {
            node = null
            state = state.copy(
                running = false,
                busy = false,
                status = "Direct P2P offline · Tap Start node",
                lastError = null
            )
        }
    }

    override suspend fun createInvitation() {
        val active = requireRunningNode() ?: return
        state = state.copy(busy = true, lastError = null, status = "Creating signed invitation…")
        try {
            val token = withContext(Dispatchers.IO) { active.createInvitation() }
            state = state.copy(
                busy = false,
                lastInvitation = token,
                status = "Single-use invitation ready · Share it with your other device"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Failed to create invitation", failure)
        }
    }

    override suspend fun acceptInvitation(token: String) {
        val active = requireRunningNode() ?: return
        state = state.copy(busy = true, lastError = null, status = "Pairing over direct QUIC…")
        try {
            val peers = withContext(Dispatchers.IO) {
                active.acceptInvitation(token.trim())
                persistTrustSnapshot(active)
                active.trustedDevices().map {
                    RemoteP2pPeerUi(peerId = it.peerId, pairedAtUnixSecs = it.pairedAtUnixSecs.toLong())
                }
            }
            state = state.copy(
                busy = false,
                trustedPeers = peers,
                status = "Paired successfully · ${peers.size} trusted ${if (peers.size == 1) "peer" else "peers"}"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Pairing failed", failure)
        }
    }

    override suspend fun pingPeer(peerId: String, directAddrs: List<String>) {
        val active = requireRunningNode() ?: return
        if (directAddrs.isEmpty()) {
            state = state.copy(lastError = "Add the peer's direct IP:port first", status = "Missing peer address")
            return
        }
        state = state.copy(busy = true, lastError = null, status = "Pinging peer directly…")
        try {
            val reply = withContext(Dispatchers.IO) {
                var conn: PeerConnection? = null
                try {
                    val opened = active.connect(peerId, directAddrs)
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
            val peerLine = if (isDirect) "Direct · ${rttMicros} µs" else "Non-direct path rejected"
            state = state.copy(
                busy = false,
                trustedPeers = state.trustedPeers.map {
                    if (it.peerId == peerId) it.copy(lastStatus = peerLine) else it
                },
                status = "Ping reply: $peerLine"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Ping failed", failure)
        }
    }

    override suspend fun revokePeer(peerId: String) {
        val active = requireRunningNode() ?: return
        state = state.copy(busy = true, lastError = null, status = "Revoking peer…")
        try {
            val peers = withContext(Dispatchers.IO) {
                active.revokePeer(peerId)
                persistTrustSnapshot(active)
                active.trustedDevices().map {
                    RemoteP2pPeerUi(peerId = it.peerId, pairedAtUnixSecs = it.pairedAtUnixSecs.toLong())
                }
            }
            state = state.copy(
                busy = false,
                trustedPeers = peers,
                status = "Peer revoked and blocked immediately"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Failed to revoke peer", failure)
        }
    }

    suspend fun sharePickedUri(uri: Uri) {
        val active = requireRunningNode() ?: return
        state = state.copy(busy = true, lastError = null, status = "Hashing & signing file manifest…")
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
                status = "Sharing $safeName · Send manifest token to a paired peer"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Failed to share file", failure)
        }
    }

    override suspend fun downloadFromManifest(
        token: String,
        peerId: String,
        directAddrs: List<String>
    ) {
        val active = requireRunningNode() ?: return
        if (directAddrs.isEmpty()) {
            state = state.copy(lastError = "Add the sender's direct IP:port first", status = "Missing peer address")
            return
        }
        state = state.copy(busy = true, lastError = null, status = "Downloading & verifying with BLAKE3…")
        try {
            val report = withContext(Dispatchers.IO) {
                val outDir = resolveDownloadDir()
                val placeholder = File(outDir, "p2p-${System.currentTimeMillis()}.bin")
                var conn: PeerConnection? = null
                try {
                    val opened = active.connect(peerId, directAddrs)
                    conn = opened
                    opened.downloadFile(token.trim(), placeholder.absolutePath)
                } finally {
                    try {
                        conn?.closeConnection()
                    } catch (_: Throwable) {
                    }
                }
            }
            state = state.copy(
                busy = false,
                status = "Verified ${report.fileSize} B (${report.downloadedChunks}/${report.totalChunks} chunks) → ${File(report.outputPath).name}"
            )
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Throwable) {
            fail("Download failed", failure)
        }
    }

    override fun release() {
        val active = node ?: return
        node = null
        runBlocking(Dispatchers.IO) {
            try {
                persistTrustSnapshot(active)
                active.shutdown()
            } catch (_: Throwable) {
            }
        }
    }

    private fun requireRunningNode(): P2pNode? {
        val active = node
        if (active == null) {
            state = state.copy(lastError = "Start the Direct P2P node first", status = "Node is offline")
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

    private fun persistTrustSnapshot(active: P2pNode) {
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
        }
        trustSnapshotFile.writeText(json.toString())
    }

    private fun loadTrustSnapshot(): TrustSnapshotInfo? {
        if (!trustSnapshotFile.isFile) return null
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
            TrustSnapshotInfo(
                version = json.optInt("version", 1).toUInt(),
                trustedDevices = trusted,
                revokedPeers = revoked,
                consumedInvitationNonces = nonces
            )
        } catch (_: Throwable) {
            null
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

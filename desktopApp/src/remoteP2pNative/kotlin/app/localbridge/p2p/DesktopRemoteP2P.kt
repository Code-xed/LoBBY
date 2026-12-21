package app.localbridge.p2p

import app.localbridge.p2p.ffi.ConnectivityConfigInfo
import app.localbridge.p2p.ffi.FfiException
import app.localbridge.p2p.ffi.P2pNode
import app.localbridge.p2p.ffi.PeerConnection
import app.localbridge.plugins.remote.DirectEndpointAddress
import app.localbridge.plugins.remote.Invitation
import app.localbridge.plugins.remote.PeerId
import app.localbridge.plugins.remote.PingResult
import app.localbridge.plugins.remote.RemoteP2P
import app.localbridge.plugins.remote.RemoteP2pConfig
import app.localbridge.plugins.remote.RemoteP2pErrorKind
import app.localbridge.plugins.remote.RemoteP2pException
import app.localbridge.plugins.remote.RemoteP2pPlugin
import app.localbridge.plugins.remote.RemoteP2pPluginMetadata
import app.localbridge.plugins.remote.RemotePeerConnection
import app.localbridge.plugins.remote.ShareManifest
import app.localbridge.plugins.remote.Transfer
import app.localbridge.plugins.remote.TrustedPeer
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext

/**
 * Desktop/Windows plugin wrapping the bundled Rust `lobby_p2p_ffi` engine.
 * All trust, revocation, manifest, and no-relay enforcement remain in Rust.
 */
class DesktopRemoteP2pPlugin : RemoteP2pPlugin {
    private val nativeLibrary: File? = DesktopRemoteP2pDiagnosticsProvider.resolveNativeLibrary()

    override val metadata: RemoteP2pPluginMetadata = RemoteP2pPluginMetadata(
        id = "lobby-direct-iroh-desktop",
        displayName = "LoBBY Direct P2P (Iroh/QUIC)",
        version = "0.1.0",
        supportsSwarm = true,
        supportsDhtDiscovery = true
    )

    override val isAvailable: Boolean = nativeLibrary != null

    init {
        if (nativeLibrary != null) {
            System.setProperty(
                DesktopRemoteP2pDiagnosticsProvider.LIBRARY_OVERRIDE_PROPERTY,
                nativeLibrary.absolutePath
            )
        }
    }

    override fun createTransport(config: RemoteP2pConfig): RemoteP2P {
        if (nativeLibrary == null) {
            throw RemoteP2pException(
                RemoteP2pErrorKind.UNAVAILABLE,
                "Native lobby_p2p_ffi library is not bundled in this desktop build"
            )
        }
        return DesktopRemoteP2P(config)
    }
}

/** Thin [RemoteP2P] adapter over the generated UniFFI [P2pNode]. */
class DesktopRemoteP2P(
    private val config: RemoteP2pConfig = RemoteP2pConfig()
) : RemoteP2P {
    @Volatile
    private var node: P2pNode? = null
    private val closed = AtomicBoolean(false)

    private fun requireNode(): P2pNode =
        node ?: throw RemoteP2pException(
            RemoteP2pErrorKind.INVALID_INPUT,
            "RemoteP2P transport is not initialized"
        )

    override suspend fun initialize(): Unit = withContext(Dispatchers.IO) {
        if (closed.get()) {
            throw RemoteP2pException(RemoteP2pErrorKind.INVALID_INPUT, "RemoteP2P is closed")
        }
        if (node != null) return@withContext
        node = mapErrors {
            val trusted = config.trustedPeers.map { it.value }
            if (config.enablePortmapper) {
                P2pNode.newWithNatTraversal(
                    config.secretKey?.copyOf(),
                    trusted,
                    config.bindAddrs,
                    null,
                    ConnectivityConfigInfo(
                        enablePortmapper = true,
                        holePunchAttempts = 4u,
                        holePunchIntervalMs = 250uL,
                        attemptTimeoutMs = 2000uL,
                        totalTimeoutMs = 8000uL
                    )
                )
            } else {
                P2pNode.bindDirect(
                    config.secretKey?.copyOf(),
                    trusted,
                    config.bindAddrs
                )
            }
        }
    }

    override suspend fun localAddress(): DirectEndpointAddress = withContext(Dispatchers.IO) {
        val addr = mapErrors { requireNode().localAddress() }
        DirectEndpointAddress(PeerId(addr.peerId), addr.socketAddrs)
    }

    override suspend fun createInvitation(): Invitation = withContext(Dispatchers.IO) {
        Invitation(mapErrors { requireNode().createInvitation() })
    }

    override suspend fun acceptInvitation(invitation: Invitation): TrustedPeer =
        withContext(Dispatchers.IO) {
            val info = mapErrors { requireNode().acceptInvitation(invitation.token) }
            TrustedPeer(PeerId(info.peerId), info.pairedAtUnixSecs.toLong())
        }

    override suspend fun connect(
        peerId: PeerId,
        directAddrs: List<String>
    ): RemotePeerConnection = withContext(Dispatchers.IO) {
        val active = requireNode()
        val conn = mapErrors {
            if (directAddrs.isEmpty()) {
                active.connectPeer(peerId.value)
            } else {
                active.connect(peerId.value, directAddrs)
            }
        }
        DesktopRemotePeerConnection(conn)
    }

    override suspend fun share(files: List<File>): List<ShareManifest> =
        withContext(Dispatchers.IO) {
            val active = requireNode()
            mapErrors {
                files.map { file ->
                    ShareManifest(
                        token = active.shareFile(file.absolutePath),
                        fileName = file.name,
                        fileSize = if (file.isFile) file.length() else null
                    )
                }
            }
        }

    override suspend fun download(
        manifest: ShareManifest,
        outputPath: File,
        sources: List<RemotePeerConnection>,
        seedAfterDownload: Boolean
    ): Transfer = withContext(Dispatchers.IO) {
        if (sources.isEmpty()) {
            throw RemoteP2pException(
                RemoteP2pErrorKind.INVALID_INPUT,
                "At least one trusted direct source connection is required"
            )
        }
        if (sources.size == 1 && !seedAfterDownload) {
            return@withContext sources.single().downloadFile(manifest, outputPath)
        }
        val nativeSources = sources.map { conn ->
            (conn as? DesktopRemotePeerConnection)?.native ?: throw RemoteP2pException(
                RemoteP2pErrorKind.INVALID_INPUT,
                "Unsupported peer connection type for DesktopRemoteP2P"
            )
        }
        val report = mapErrors {
            requireNode().downloadFromSwarm(
                manifest.token,
                outputPath.absolutePath,
                nativeSources,
                seedAfterDownload
            )
        }
        Transfer(
            outputPath = report.outputPath,
            rootHashHex = report.rootHashHex,
            fileSize = report.fileSize.toLong(),
            totalChunks = report.totalChunks.toLong(),
            resumedChunks = report.resumedChunks.toLong(),
            downloadedChunks = report.downloadedChunks.toLong(),
            seeded = report.seeded
        )
    }

    override suspend fun revoke(peerId: PeerId): Unit = withContext(Dispatchers.IO) {
        mapErrors { requireNode().revokePeer(peerId.value) }
    }

    override suspend fun trustedPeers(): List<PeerId> = withContext(Dispatchers.IO) {
        mapErrors { requireNode().trustedPeers().map { PeerId(it) } }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        val active = node ?: return
        node = null
        runBlocking(Dispatchers.IO) {
            try {
                active.shutdown()
            } catch (_: Throwable) {
                // Best-effort cleanup during AutoCloseable.close().
            }
        }
    }
}

private class DesktopRemotePeerConnection(
    val native: PeerConnection
) : RemotePeerConnection {
    override val remotePeerId: PeerId = PeerId(native.remotePeerId())
    override val isDirect: Boolean get() = native.isDirect()

    override suspend fun ping(payload: ByteArray): PingResult = withContext(Dispatchers.IO) {
        val reply = mapErrors { native.ping(payload) }
        PingResult(reply.payload, reply.roundTripMicros.toLong())
    }

    override suspend fun fetchBitfield(rootHashHex: String): List<Boolean> =
        withContext(Dispatchers.IO) {
            mapErrors { native.fetchBitfield(rootHashHex) }
        }

    override suspend fun downloadFile(manifest: ShareManifest, outputPath: File): Transfer =
        withContext(Dispatchers.IO) {
            val report = mapErrors { native.downloadFile(manifest.token, outputPath.absolutePath) }
            Transfer(
                outputPath = report.outputPath,
                rootHashHex = report.rootHashHex,
                fileSize = report.fileSize.toLong(),
                totalChunks = report.totalChunks.toLong(),
                resumedChunks = report.resumedChunks.toLong(),
                downloadedChunks = report.downloadedChunks.toLong()
            )
        }

    override fun close() {
        try {
            native.closeConnection()
        } catch (_: Throwable) {
            // Best-effort cleanup during AutoCloseable.close().
        }
    }
}

private inline fun <T> mapErrors(block: () -> T): T = try {
    block()
} catch (error: FfiException) {
    val kind = when (error) {
        is FfiException.InvalidInput -> RemoteP2pErrorKind.INVALID_INPUT
        is FfiException.UntrustedPeer -> RemoteP2pErrorKind.UNTRUSTED_PEER
        is FfiException.IdentityMismatch -> RemoteP2pErrorKind.IDENTITY_MISMATCH
        is FfiException.Network -> RemoteP2pErrorKind.NETWORK
        is FfiException.Protocol -> RemoteP2pErrorKind.PROTOCOL
        is FfiException.Pairing -> RemoteP2pErrorKind.PAIRING
        is FfiException.Discovery -> RemoteP2pErrorKind.DISCOVERY
        is FfiException.Transfer -> RemoteP2pErrorKind.TRANSFER
        is FfiException.Swarm -> RemoteP2pErrorKind.SWARM
    }
    throw RemoteP2pException(kind, error.message ?: kind.name, error)
}

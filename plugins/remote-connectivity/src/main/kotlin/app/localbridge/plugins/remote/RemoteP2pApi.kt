package app.localbridge.plugins.remote

import java.io.File

/** Current public plugin API contract version. */
object RemoteP2pApi {
    const val VERSION: Int = 1
}

/** Hex-encoded Ed25519 peer identity used by the trust gate. */
@JvmInline
value class PeerId(val value: String) {
    init {
        require(value.isNotBlank()) { "PeerId must not be blank" }
    }

    override fun toString(): String = value
}

/** Peer identity paired with currently bound direct UDP socket addresses. */
data class DirectEndpointAddress(
    val peerId: PeerId,
    val socketAddrs: List<String>
)

/** Signed, single-use, expiring pairing invitation token (`lobby-pair-v1:<hex>`). */
@JvmInline
value class Invitation(val token: String) {
    init {
        require(token.isNotBlank()) { "Invitation token must not be blank" }
    }
}

/** Signed content-addressed file manifest token (`lobby-file-v1:<hex>`). */
data class ShareManifest(
    val token: String,
    val rootHashHex: String? = null,
    val fileName: String? = null,
    val fileSize: Long? = null
) {
    init {
        require(token.isNotBlank()) { "ShareManifest token must not be blank" }
    }
}

/** Record of a mutually paired, trusted device. */
data class TrustedPeer(
    val peerId: PeerId,
    val pairedAtUnixSecs: Long
)

/** Authenticated ping reply received over a direct QUIC connection. */
data class PingResult(
    val payload: ByteArray,
    val roundTripMicros: Long
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PingResult) return false
        return payload.contentEquals(other.payload) && roundTripMicros == other.roundTripMicros
    }

    override fun hashCode(): Int = 31 * payload.contentHashCode() + roundTripMicros.hashCode()
}

/** Completed, BLAKE3-verified file transfer result. */
data class Transfer(
    val outputPath: String,
    val rootHashHex: String,
    val fileSize: Long,
    val totalChunks: Long,
    val resumedChunks: Long,
    val downloadedChunks: Long,
    val seeded: Boolean = false
)

/**
 * Direct-only node configuration passed to a [RemoteP2pPlugin].
 *
 * Notice there is deliberately no relay/TURN option: all security and no-relay
 * enforcement remain inside the Rust core.
 */
data class RemoteP2pConfig(
    val secretKey: ByteArray? = null,
    val trustedPeers: List<PeerId> = emptyList(),
    val bindAddrs: List<String> = emptyList(),
    val enablePortmapper: Boolean = false
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is RemoteP2pConfig) return false
        val sameKey = when {
            secretKey == null && other.secretKey == null -> true
            secretKey != null && other.secretKey != null -> secretKey.contentEquals(other.secretKey)
            else -> false
        }
        return sameKey &&
            trustedPeers == other.trustedPeers &&
            bindAddrs == other.bindAddrs &&
            enablePortmapper == other.enablePortmapper
    }

    override fun hashCode(): Int {
        var result = secretKey?.contentHashCode() ?: 0
        result = 31 * result + trustedPeers.hashCode()
        result = 31 * result + bindAddrs.hashCode()
        result = 31 * result + enablePortmapper.hashCode()
        return result
    }
}

/** Stable error categories surfaced by [RemoteP2P] implementations. */
enum class RemoteP2pErrorKind {
    INVALID_INPUT,
    UNTRUSTED_PEER,
    IDENTITY_MISMATCH,
    NETWORK,
    PROTOCOL,
    PAIRING,
    DISCOVERY,
    TRANSFER,
    SWARM,
    UNAVAILABLE
}

/** Fail-closed exception thrown by [RemoteP2P] operations. */
class RemoteP2pException(
    val kind: RemoteP2pErrorKind,
    message: String,
    cause: Throwable? = null
) : Exception(message, cause)

/** Authenticated direct connection to a trusted remote peer. */
interface RemotePeerConnection : AutoCloseable {
    val remotePeerId: PeerId
    val isDirect: Boolean

    suspend fun ping(payload: ByteArray): PingResult

    suspend fun fetchBitfield(rootHashHex: String): List<Boolean>

    suspend fun downloadFile(manifest: ShareManifest, outputPath: File): Transfer

    override fun close()
}

/**
 * Small, stable public Kotlin API for LoBBY's experimental direct P2P engine.
 *
 * Implementations must remain thin adapters: trust verification, revocation,
 * manifest verification, and no-relay enforcement all live in the Rust core.
 */
interface RemoteP2P : AutoCloseable {
    suspend fun initialize()

    suspend fun localAddress(): DirectEndpointAddress

    suspend fun createInvitation(): Invitation

    suspend fun acceptInvitation(invitation: Invitation): TrustedPeer

    suspend fun connect(
        peerId: PeerId,
        directAddrs: List<String> = emptyList()
    ): RemotePeerConnection

    suspend fun share(files: List<File>): List<ShareManifest>

    suspend fun share(file: File): ShareManifest = share(listOf(file)).single()

    suspend fun download(
        manifest: ShareManifest,
        outputPath: File,
        sources: List<RemotePeerConnection> = emptyList(),
        seedAfterDownload: Boolean = false
    ): Transfer

    suspend fun revoke(peerId: PeerId)

    suspend fun trustedPeers(): List<PeerId>

    override fun close()
}

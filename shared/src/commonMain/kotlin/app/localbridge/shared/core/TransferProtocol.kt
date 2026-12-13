package app.localbridge.shared.core

import app.localbridge.shared.TransferFileInfo
import app.localbridge.shared.TransferProgress
import app.localbridge.shared.core.LobbyApi
import app.localbridge.shared.core.LobbyCrypto
import app.localbridge.shared.core.LobbyWire
import java.security.KeyPair
import java.security.SecureRandom

/**
 * Shared transfer protocol contract.
 *
 * This defines the canonical wire format, crypto primitives, and route table
 * that both Android and desktop implementations must follow. Platform-specific
 * adapters (HTTP client, file I/O, discovery) implement this interface.
 */
interface TransferProtocol {

    /** Build the canonical string that signs the transfer initiation request. */
    fun buildTransferInitiation(
        transferId: String,
        timestamp: Long,
        senderId: String,
        senderPublicKey: String,
        files: List<TransferFileInfo>,
        chunkSize: Long,
        senderEphemeralPublicKey: String,
        senderName: String
    ): String = LobbyWire.transferCanonicalWithFilesJson(
        transferId = transferId,
        timestamp = timestamp,
        senderId = senderId,
        senderPublicKey = senderPublicKey,
        filesJson = LobbyWire.filesArray(files),
        chunkSize = chunkSize,
        senderEphemeralPublicKey = senderEphemeralPublicKey,
        senderName = senderName
    )

    /** Derive the AES session key from ECDH + HKDF. */
    fun deriveSessionKey(
        localPrivateKey: java.security.PrivateKey,
        remotePublicKeyBase64: String,
        transferId: String,
        senderId: String,
        receiverId: String
    ): SecretKeySpec

    /** Create the session auth header for HTTP requests. */
    fun createSessionAuthHeader(key: SecretKeySpec, method: String, path: String): String

    /** Verify the session auth header. */
    fun verifySessionAuthHeader(key: SecretKeySpec, header: String?, method: String, path: String): String?

    /** Encode a public key to base64 string. */
    fun encodePublicKey(pair: KeyPair): String

    /** Create an ephemeral ECDH key pair. */
    fun createEphemeralKeyPair(): KeyPair

    /** Get the transfer API base URL path for a given route. */
    fun transferRoute(route: LobbyApi.TransferRoute): String
}

/** Transfer route constants matching the LobbyApi table. */
enum class TransferRoute {
    REQUEST("/api/lobby/v1/transfers"),
    CHUNK("/api/lobby/v1/transfers/%s/chunks/%d"),
    CANCEL("/api/lobby/v1/transfers/%s/cancel"),
    COMPLETE("/api/lobby/v1/transfers/%s/complete"),
    PAIR("/api/lobby/v1/pairing"),
    STATUS("/api/lobby/v1/transfers/%s/status");

    val path: String
}

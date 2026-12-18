package app.localbridge.shared.core

import app.localbridge.shared.TransferFileInfo
import app.localbridge.shared.TrustedPeerInfo
import org.json.JSONArray
import java.security.KeyPair
import javax.crypto.spec.SecretKeySpec

/**
 * Transfer request creation and verification shared by the Android and
 * desktop clients and receivers. The transfer signature covers the serialized
 * file list, so callers pass the exact raw array text used on the wire.
 */
object LobbyTransferProtocol {
    private const val REQUEST_WINDOW_MS = 300_000L
    private const val CANCEL_WINDOW_MS = 120_000L
    private const val MIN_CHUNK_SIZE = 1L * 1024L * 1024L
    private const val MAX_CHUNK_SIZE = 32L * 1024L * 1024L

    data class OutgoingRequest(
        val ephemeralKey: KeyPair,
        val ephemeralPublicKey: String,
        val requestJson: String
    )

    sealed class RequestCheck {
        data class Valid(
            val files: List<TransferFileInfo>,
            val totalBytes: Long
        ) : RequestCheck()

        data class Rejected(
            val statusCode: Int,
            val message: String
        ) : RequestCheck()
    }

    sealed class CancellationCheck {
        object Valid : CancellationCheck()
        data class Rejected(
            val statusCode: Int,
            val message: String
        ) : CancellationCheck()
    }

    data class ReceiverSession(
        val sessionKey: SecretKeySpec,
        val receiverEphemeralPublicKey: String,
        val receiverEphemeralSignature: String
    )

    sealed class SessionSetup {
        data class Valid(val session: ReceiverSession) : SessionSetup()
        data class Rejected(
            val statusCode: Int,
            val message: String
        ) : SessionSetup()
    }

    fun createRequest(
        transferId: String,
        timestamp: Long,
        senderId: String,
        senderPublicKey: String,
        senderName: String,
        chunkSize: Long,
        files: List<TransferFileInfo>,
        sign: (ByteArray) -> String
    ): OutgoingRequest {
        val ephemeral = LobbyCrypto.createEphemeralKeyPair()
        val ephemeralPublicKey = LobbyCrypto.encodePublicKey(ephemeral)
        val canonical = LobbyWire.transferCanonical(
            transferId = transferId,
            timestamp = timestamp,
            senderId = senderId,
            senderPublicKey = senderPublicKey,
            files = files,
            chunkSize = chunkSize,
            senderEphemeralPublicKey = ephemeralPublicKey,
            senderName = senderName
        )
        val requestJson = LobbyWire.transferRequestJson(
            transferId = transferId,
            timestamp = timestamp,
            senderId = senderId,
            senderPublicKey = senderPublicKey,
            senderName = senderName,
            senderEphemeralPublicKey = ephemeralPublicKey,
            chunkSize = chunkSize,
            files = files,
            signature = sign(canonical.toByteArray(Charsets.UTF_8))
        )
        return OutgoingRequest(
            ephemeralKey = ephemeral,
            ephemeralPublicKey = ephemeralPublicKey,
            requestJson = requestJson
        )
    }

    fun cancellationRequestJson(
        transferId: String,
        senderId: String,
        timestamp: Long,
        sign: (ByteArray) -> String
    ): String {
        val canonical = LobbyWire.cancellationCanonical(transferId, senderId, timestamp)
            .toByteArray(Charsets.UTF_8)
        return LobbyWire.cancellationRequestJson(
            senderId = senderId,
            timestamp = timestamp,
            signature = sign(canonical)
        )
    }

    fun establishReceiverSession(
        transferId: String,
        senderId: String,
        senderEphemeralPublicKey: String,
        receiverId: String,
        sign: (ByteArray) -> String
    ): SessionSetup {
        val receiverEphemeral = LobbyCrypto.createEphemeralKeyPair()
        val receiverEphemeralPublicKey = LobbyCrypto.encodePublicKey(receiverEphemeral)
        val sessionKey = try {
            LobbyCrypto.deriveSessionKey(
                receiverEphemeral.private,
                senderEphemeralPublicKey,
                transferId,
                senderId,
                receiverId
            )
        } catch (_: Exception) {
            return SessionSetup.Rejected(400, "Invalid ephemeral session key")
        }
        val transcript = LobbyWire.sessionTranscript(
            transferId = transferId,
            senderId = senderId,
            receiverId = receiverId,
            receiverEphemeralPublicKey = receiverEphemeralPublicKey
        )
        val signature = sign(transcript.toByteArray(Charsets.UTF_8))
        return SessionSetup.Valid(
            ReceiverSession(
                sessionKey = sessionKey,
                receiverEphemeralPublicKey = receiverEphemeralPublicKey,
                receiverEphemeralSignature = signature
            )
        )
    }

    fun verifyRequest(
        transferId: String,
        timestamp: Long,
        senderId: String,
        senderPublicKey: String,
        chunkSize: Long,
        senderEphemeralPublicKey: String,
        senderName: String,
        signature: String,
        filesJson: JSONArray?,
        rawFilesJson: String?,
        trustedPeer: TrustedPeerInfo?,
        usedTransferIds: MutableSet<String>,
        now: Long = System.currentTimeMillis(),
        sanitizeName: (String) -> String,
        normalizePreview: (String) -> String?
    ): RequestCheck {
        if (transferId.length !in 16..80 ||
            timestamp < now - REQUEST_WINDOW_MS ||
            timestamp > now + REQUEST_WINDOW_MS ||
            filesJson == null ||
            rawFilesJson == null ||
            filesJson.length() !in 1..64
        ) {
            return RequestCheck.Rejected(400, "Invalid transfer request")
        }
        if (LobbyIdentityCrypto.deviceId(senderPublicKey) != senderId) {
            return RequestCheck.Rejected(403, "Invalid sender identity")
        }
        if (trustedPeer != null && trustedPeer.publicKey != senderPublicKey) {
            return RequestCheck.Rejected(403, "Trusted identity mismatch")
        }
        if (chunkSize !in MIN_CHUNK_SIZE..MAX_CHUNK_SIZE) {
            return RequestCheck.Rejected(400, "Invalid chunk size")
        }
        val canonical = LobbyWire.transferCanonicalWithFilesJson(
            transferId = transferId,
            timestamp = timestamp,
            senderId = senderId,
            senderPublicKey = senderPublicKey,
            filesJson = rawFilesJson,
            chunkSize = chunkSize,
            senderEphemeralPublicKey = senderEphemeralPublicKey,
            senderName = senderName
        )
        if (!LobbyIdentityCrypto.verify(senderPublicKey, canonical.toByteArray(Charsets.UTF_8), signature)) {
            return RequestCheck.Rejected(403, "Transfer request signature failed")
        }
        if (!usedTransferIds.add(transferId)) {
            return RequestCheck.Rejected(409, "Transfer request was already used")
        }
        val files = mutableListOf<TransferFileInfo>()
        var total = 0L
        for (index in 0 until filesJson.length()) {
            val item = filesJson.getJSONObject(index)
            val size = item.getLong("size")
            if (size < 0L || size > Long.MAX_VALUE - total) {
                return RequestCheck.Rejected(400, "File size is invalid or total size overflows")
            }
            total += size
            files += TransferFileInfo(
                name = sanitizeName(item.getString("name")),
                size = size,
                mimeType = item.optString("mime", "application/octet-stream"),
                preview = normalizePreview(item.optString("preview", ""))
            )
        }
        return RequestCheck.Valid(files = files, totalBytes = total)
    }

    fun verifyCancellation(
        transferId: String,
        senderId: String,
        timestamp: Long,
        signature: String,
        expectedSenderId: String,
        senderPublicKey: String,
        now: Long = System.currentTimeMillis()
    ): CancellationCheck {
        if (senderId != expectedSenderId || kotlin.math.abs(now - timestamp) > CANCEL_WINDOW_MS) {
            return CancellationCheck.Rejected(403, "Transfer cancellation identity is invalid")
        }
        val canonical = LobbyWire.cancellationCanonical(transferId, senderId, timestamp)
            .toByteArray(Charsets.UTF_8)
        if (!LobbyIdentityCrypto.verify(senderPublicKey, canonical, signature)) {
            return CancellationCheck.Rejected(403, "Transfer cancellation signature failed")
        }
        return CancellationCheck.Valid
    }
}

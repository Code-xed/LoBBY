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
    private const val MAX_RAW_FILE_NAME_LENGTH = 1024
    private const val MAX_FILE_NAME_LENGTH = 240
    private const val MAX_MIME_TYPE_LENGTH = 255

    const val MIN_PREVIEW_LENGTH = 32
    const val MAX_PREVIEW_LENGTH = 400_000

    data class OutgoingRequest(
        val ephemeralKey: KeyPair,
        val ephemeralPublicKey: String,
        val requestJson: String
    )

    /** Applies the receiver preview-size policy to a sender-supplied base64 payload. */
    fun normalizedPreview(value: String?): String? =
        value?.takeIf { it.length in MIN_PREVIEW_LENGTH..MAX_PREVIEW_LENGTH }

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
        if (!LobbyRoutes.TRANSFER_ID.matches(transferId) ||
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
        if (transferId in usedTransferIds) {
            return RequestCheck.Rejected(409, "Transfer request was already used")
        }
        val signedFiles = try {
            LobbyJsonIntegrity.validateUniqueObjectKeys(rawFilesJson)
            JSONArray(rawFilesJson)
        } catch (_: Exception) {
            return RequestCheck.Rejected(400, "Invalid transfer request")
        }
        if (signedFiles.length() !in 1..64 || signedFiles.length() != filesJson.length()) {
            return RequestCheck.Rejected(400, "Invalid transfer request")
        }
        val files = mutableListOf<TransferFileInfo>()
        var total = 0L
        try {
            for (index in 0 until signedFiles.length()) {
                val item = signedFiles.optJSONObject(index)
                    ?: return RequestCheck.Rejected(400, "Invalid transfer request")
                val rawName = item.optString("name", "")
                if (rawName.isBlank() || rawName.length > MAX_RAW_FILE_NAME_LENGTH) {
                    return RequestCheck.Rejected(400, "Invalid transfer request")
                }
                val sanitizedName = sanitizeName(rawName)
                if (sanitizedName.isBlank() ||
                    sanitizedName.length > MAX_FILE_NAME_LENGTH ||
                    sanitizedName == "." ||
                    sanitizedName == ".."
                ) {
                    return RequestCheck.Rejected(400, "Invalid transfer request")
                }
                val size = item.getLong("size")
                if (size < 0L || size > Long.MAX_VALUE - total) {
                    return RequestCheck.Rejected(400, "File size is invalid or total size overflows")
                }
                total += size
                val rawMime = if (item.isNull("mime")) "application/octet-stream" else item.optString("mime", "application/octet-stream")
                val mimeType = rawMime.trim().ifBlank { "application/octet-stream" }
                if (mimeType.length > MAX_MIME_TYPE_LENGTH || mimeType.any { it.code < 0x20 || it.code == 0x7F }) {
                    return RequestCheck.Rejected(400, "Invalid transfer request")
                }
                val rawPreview = if (item.isNull("preview")) "" else item.optString("preview", "")
                val preview = if (rawPreview.isBlank()) {
                    null
                } else {
                    normalizedPreview(normalizePreview(rawPreview))
                }
                files += TransferFileInfo(
                    name = sanitizedName,
                    size = size,
                    mimeType = mimeType,
                    preview = preview
                )
            }
        } catch (_: Exception) {
            return RequestCheck.Rejected(400, "Invalid transfer request")
        }
        if (!usedTransferIds.add(transferId)) {
            return RequestCheck.Rejected(409, "Transfer request was already used")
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

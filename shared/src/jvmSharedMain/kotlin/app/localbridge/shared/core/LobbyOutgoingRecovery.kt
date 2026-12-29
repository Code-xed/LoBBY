package app.localbridge.shared.core

import org.json.JSONObject
import javax.crypto.spec.SecretKeySpec

/**
 * Recovers sender transfer keys from a durable checkpoint and verifies that
 * the receiving peer still holds the same signed ephemeral session.
 */
object LobbyOutgoingRecovery {
    fun verifyReceiver(
        checkpoint: OutgoingCheckpoint,
        statusJson: JSONObject,
        senderId: String
    ): JSONObject = LobbyProtocolJson.requireAcceptedReceiver(
        response = statusJson,
        transferId = checkpoint.transferId,
        expectedReceiverId = checkpoint.receiverDeviceId,
        senderId = senderId,
        trustedReceiverKey = checkpoint.receiverPublicKey
    )

    fun resolveSessionKey(
        checkpoint: OutgoingCheckpoint,
        statusJson: JSONObject,
        senderId: String
    ): SecretKeySpec {
        val verified = verifyReceiver(checkpoint, statusJson, senderId)
        if (!checkpoint.isPending()) {
            return LobbyCrypto.decodeKey(checkpoint.sessionKeyBase64)
        }
        val pendingKey = checkpoint.pendingPrivateKeyBase64?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Transfer checkpoint is incomplete")
        return LobbyCrypto.deriveSessionKey(
            localPrivateKey = LobbyCrypto.decodePrivateKey(pendingKey),
            remotePublicKeyBase64 = verified.getString("receiverEphemeralPublicKey"),
            transferId = checkpoint.transferId,
            senderId = senderId,
            receiverId = checkpoint.receiverDeviceId
        )
    }

    /** Returns the checkpoint with key material finalized and the pending ephemeral key dropped. */
    fun withSessionKey(checkpoint: OutgoingCheckpoint, sessionKey: SecretKeySpec): OutgoingCheckpoint =
        checkpoint.copy(
            sessionKeyBase64 = LobbyCrypto.encodeKey(sessionKey),
            pendingPrivateKeyBase64 = null
        )
}

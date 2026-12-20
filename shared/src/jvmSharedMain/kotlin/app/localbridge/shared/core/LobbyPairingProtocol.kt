package app.localbridge.shared.core

import app.localbridge.shared.DeviceIdentity
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset

/**
 * Pairing request validation shared by the Android and desktop receivers.
 * Callers retain their platform-specific status codes, auto-accept policy,
 * persistence and notification behavior.
 */
object LobbyPairingProtocol {
    const val PAIR_TTL_MS = 180_000L

    data class PairRequest(
        val nonce: String,
        val peerId: String,
        val peerName: String,
        val avatarId: String,
        val avatarColorId: String,
        val publicKey: String,
        val code: String
    )

    sealed class RequestCheck {
        data class Valid(
            val request: PairRequest,
            val localIdentity: DeviceIdentity
        ) : RequestCheck()

        data class Rejected(
            val statusCode: Int,
            val message: String
        ) : RequestCheck()
    }

    fun verifyRequest(
        peerId: String,
        publicKey: String,
        nonce: String,
        signature: String,
        name: String,
        rawAvatarId: String,
        rawAvatarColorId: String,
        invalidIdentityStatus: Int,
        invalidNonceStatus: Int = invalidIdentityStatus,
        rejectBlankIdentity: Boolean = true,
        localIdentity: () -> DeviceIdentity
    ): RequestCheck {
        if (rejectBlankIdentity && (peerId.isBlank() || publicKey.isBlank())) {
            return RequestCheck.Rejected(invalidIdentityStatus, "Invalid device identity")
        }
        if (nonce.length !in 16..128) {
            return RequestCheck.Rejected(invalidNonceStatus, "Invalid device identity")
        }
        if (LobbyIdentityCrypto.deviceId(publicKey) != peerId) {
            return RequestCheck.Rejected(403, "Invalid device identity")
        }
        val signed = LobbyWire.pairingPayload(peerId, nonce, publicKey).toByteArray(Charsets.UTF_8)
        if (!LobbyIdentityCrypto.verify(publicKey, signed, signature)) {
            return RequestCheck.Rejected(403, "Identity signature failed")
        }
        val local = localIdentity()
        val code = LobbyIdentityCrypto.pairingCode(publicKey, local.publicKey, nonce)
        return RequestCheck.Valid(
            request = PairRequest(
                nonce = nonce,
                peerId = peerId,
                peerName = name,
                avatarId = ProfileAvatarPreset.fromId(rawAvatarId).id,
                avatarColorId = ProfileAvatarColorPreset.fromId(rawAvatarColorId).id,
                publicKey = publicKey,
                code = code
            ),
            localIdentity = local
        )
    }

    fun isExpired(createdAtMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean =
        nowMs - createdAtMs > PAIR_TTL_MS

    fun isActive(state: String, createdAtMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean =
        state == "pending" && nowMs - createdAtMs < PAIR_TTL_MS
}

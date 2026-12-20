package app.localbridge.shared.core

import app.localbridge.shared.DeviceIdentity
import org.json.JSONObject
import java.io.IOException

/** Verified remote peer information returned after an accepted pairing flow. */
data class PairedPeer(
    val deviceId: String,
    val name: String,
    val publicKey: String,
    val avatarId: String,
    val avatarColorId: String,
    val code: String
)

/**
 * Pairing request and status-polling state machine shared by the Android and
 * desktop clients. Platform callers supply signing, HTTP and UI callbacks so
 * the verification code, fingerprint checks and polling stay identical.
 */
object LobbyPairingFlow {
    private const val MAX_POLLS = 180

    fun requestPairing(
        fallbackPeerName: String,
        localIdentity: DeviceIdentity,
        senderName: String,
        avatarId: String,
        avatarColorId: String,
        nonce: String,
        sign: (ByteArray) -> String,
        sendRequest: (String) -> JSONObject,
        fetchStatus: () -> JSONObject,
        isCancelled: () -> Boolean,
        sleep: (Long) -> Unit = { Thread.sleep(it) },
        onStarted: (PairedPeer) -> Unit = {}
    ): PairedPeer {
        val payload = LobbyWire.pairingPayload(localIdentity.deviceId, nonce, localIdentity.publicKey)
        val body = LobbyProtocolJson.pairRequestJson(
            identity = localIdentity,
            name = senderName,
            avatarId = avatarId,
            avatarColorId = avatarColorId,
            nonce = nonce,
            signature = sign(payload.toByteArray(Charsets.UTF_8))
        )
        val started = sendRequest(body.toString())
        val remote = LobbyProtocolJson.parsePeerIdentity(started.getJSONObject("identity"), fallbackPeerName)
        if (LobbyIdentityCrypto.deviceId(remote.publicKey) != remote.deviceId) {
            throw IOException("Remote identity fingerprint is invalid")
        }
        val expectedCode = LobbyIdentityCrypto.pairingCode(localIdentity.publicKey, remote.publicKey, nonce)
        if (started.optString("code") != expectedCode) {
            throw IOException("Pairing verification code mismatch")
        }
        val peer = PairedPeer(
            deviceId = remote.deviceId,
            name = remote.name,
            publicKey = remote.publicKey,
            avatarId = remote.avatarId,
            avatarColorId = remote.avatarColorId,
            code = expectedCode
        )
        onStarted(peer)
        awaitAcceptedPairing(
            initialStatus = started.optString("status", "pending"),
            fetchStatus = fetchStatus,
            isCancelled = isCancelled,
            sleep = sleep
        )
        return peer
    }

    fun awaitAcceptedPairing(
        initialStatus: String,
        fetchStatus: () -> JSONObject,
        isCancelled: () -> Boolean,
        sleep: (Long) -> Unit = { Thread.sleep(it) }
    ): String {
        var status = initialStatus
        repeat(MAX_POLLS) {
            if (isCancelled()) throw InterruptedException("Pairing cancelled")
            when (status) {
                "accepted" -> return status
                "declined" -> throw IOException("Pairing was declined")
                "pending" -> {
                    sleep(1_000L)
                    status = fetchStatus().optString("status", "pending")
                }
                else -> throw IOException("Pairing timed out")
            }
        }
        if (status == "accepted") return status
        if (status == "declined") throw IOException("Pairing was declined")
        throw IOException("Pairing timed out")
    }
}

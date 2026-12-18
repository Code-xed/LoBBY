package app.localbridge.shared.core

import app.localbridge.shared.DeviceIdentity
import app.localbridge.shared.IncomingTransferInfo
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import org.json.JSONArray
import org.json.JSONObject

/** Peer identity fields read from pairing and discovery responses. */
data class ParsedPeerIdentity(
    val deviceId: String,
    val publicKey: String,
    val name: String,
    val avatarId: String,
    val avatarColorId: String
)

/**
 * Shared `org.json` shapes used by both the Android and desktop transports.
 *
 * Keeping these helpers in `jvmSharedMain` avoids platform drift while leaving
 * `commonMain` free of JVM/Android JSON dependencies for future iOS targets.
 */
object LobbyProtocolJson {
    fun identityJson(
        identity: DeviceIdentity,
        name: String,
        avatarId: String = ProfileAvatarPreset.SIGIL.id,
        avatarColorId: String = ProfileAvatarColorPreset.ACCENT.id,
        protocol: Int? = null
    ): JSONObject = JSONObject()
        .put("deviceId", identity.deviceId)
        .put("publicKey", identity.publicKey)
        .put("name", name)
        .put("avatarId", ProfileAvatarPreset.fromId(avatarId).id)
        .put("avatarColorId", ProfileAvatarColorPreset.fromId(avatarColorId).id)
        .apply { protocol?.let { put("protocol", it) } }

    fun parsePeerIdentity(json: JSONObject, fallbackName: String): ParsedPeerIdentity =
        ParsedPeerIdentity(
            deviceId = json.getString("deviceId"),
            publicKey = json.getString("publicKey"),
            name = json.optString("name", fallbackName).ifBlank { fallbackName },
            avatarId = ProfileAvatarPreset.fromId(json.optString("avatarId", "")).id,
            avatarColorId = ProfileAvatarColorPreset.fromId(json.optString("avatarColorId", "")).id
        )

    fun pairRequestJson(
        identity: DeviceIdentity,
        name: String,
        avatarId: String,
        avatarColorId: String,
        nonce: String,
        signature: String
    ): JSONObject = JSONObject()
        .put("deviceId", identity.deviceId)
        .put("publicKey", identity.publicKey)
        .put("name", name)
        .put("avatarId", avatarId)
        .put("avatarColorId", avatarColorId)
        .put("nonce", nonce)
        .put("signature", signature)

    fun pendingPairJson(
        nonce: String,
        peerId: String,
        name: String,
        avatarId: String,
        avatarColorId: String,
        code: String,
        createdAt: Long
    ): JSONObject = JSONObject()
        .put("nonce", nonce)
        .put("deviceId", peerId)
        .put("name", name)
        .put("avatarId", avatarId)
        .put("avatarColorId", avatarColorId)
        .put("code", code)
        .put("createdAt", createdAt)

    fun transferStatusJson(
        status: String,
        receivedBytes: Long,
        totalBytes: Long,
        fileCount: Int,
        receiverDeviceId: String,
        receiverEphemeralPublicKey: String,
        receiverEphemeralSignature: String
    ): JSONObject = JSONObject()
        .put("status", status)
        .put("receivedBytes", receivedBytes)
        .put("totalBytes", totalBytes)
        .put("fileCount", fileCount)
        .put("receiverDeviceId", receiverDeviceId)
        .put("receiverEphemeralPublicKey", receiverEphemeralPublicKey)
        .put("receiverEphemeralSignature", receiverEphemeralSignature)

    fun incomingTransferJson(info: IncomingTransferInfo): JSONObject {
        val files = JSONArray()
        info.files.forEach {
            files.put(JSONObject().put("name", it.name).put("size", it.size).put("mime", it.mimeType))
        }
        return JSONObject()
            .put("id", info.id)
            .put("senderId", info.senderId)
            .put("senderName", info.senderName)
            .put("files", files)
            .put("totalBytes", info.totalBytes)
            .put("status", info.status)
            .put("createdAt", info.createdAt)
            .put("receivedBytes", info.receivedBytes)
            .put("fileReceivedBytes", JSONArray().apply { info.fileReceivedBytes.forEach { put(it) } })
            .put("speedBytesPerSecond", info.speedBytesPerSecond)
            .put("etaSeconds", info.etaSeconds ?: JSONObject.NULL)
    }
}

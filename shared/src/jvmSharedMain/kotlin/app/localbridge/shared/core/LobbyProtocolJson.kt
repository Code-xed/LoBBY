package app.localbridge.shared.core

import app.localbridge.shared.DeviceIdentity
import app.localbridge.shared.IncomingTransferInfo
import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.TransferFileInfo
import org.json.JSONArray
import org.json.JSONObject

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

    fun filesJsonArray(files: List<TransferFileInfo>): JSONArray = JSONArray().apply {
        files.forEach { file ->
            val item = JSONObject()
                .put("name", file.name)
                .put("size", file.size)
                .put("mime", file.mimeType)
            file.preview?.takeIf { it.isNotBlank() }?.let { item.put("preview", it) }
            put(item)
        }
    }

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

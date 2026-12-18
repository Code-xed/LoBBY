package app.localbridge.shared.core

import app.localbridge.shared.ProfileAvatarColorPreset
import app.localbridge.shared.ProfileAvatarPreset
import app.localbridge.shared.TrustedPeerInfo
import org.json.JSONArray
import org.json.JSONObject

/**
 * Shared JSON persistence for the trusted-peer list.
 *
 * Android stores the encoded array in SharedPreferences and desktop stores the
 * same string in `trusted_peers.json`, so the wire format must match exactly.
 */
object LobbyTrustedPeersCodec {
    fun decode(raw: String): List<TrustedPeerInfo> = try {
        val array = JSONArray(raw)
        (0 until array.length()).map { index ->
            val item = array.getJSONObject(index)
            TrustedPeerInfo(
                deviceId = item.getString("id"),
                name = item.optString("name", "LoBBY device"),
                publicKey = item.getString("key"),
                addedAt = item.optLong("added", 0L),
                avatarId = ProfileAvatarPreset.fromId(item.optString("avatar", "")).id,
                avatarColorId = ProfileAvatarColorPreset.fromId(item.optString("avatarColor", "")).id
            )
        }
    } catch (_: Exception) {
        emptyList()
    }

    fun encode(peers: List<TrustedPeerInfo>): String {
        val array = JSONArray()
        peers.forEach { peer ->
            array.put(
                JSONObject()
                    .put("id", peer.deviceId)
                    .put("name", peer.name)
                    .put("key", peer.publicKey)
                    .put("added", peer.addedAt)
                    .put("avatar", peer.avatarId)
                    .put("avatarColor", peer.avatarColorId)
            )
        }
        return array.toString()
    }

    fun cleanPeerName(name: String, maxLength: Int): String =
        name.trim().take(maxLength).ifBlank { "LoBBY device" }

    fun upsert(peers: List<TrustedPeerInfo>, peer: TrustedPeerInfo): List<TrustedPeerInfo> =
        peers.filterNot { it.deviceId == peer.deviceId } + peer

    fun remove(peers: List<TrustedPeerInfo>, deviceId: String): List<TrustedPeerInfo> =
        peers.filterNot { it.deviceId == deviceId }

    fun rename(
        peers: List<TrustedPeerInfo>,
        deviceId: String,
        name: String,
        maxLength: Int
    ): List<TrustedPeerInfo> {
        val clean = cleanPeerName(name, maxLength)
        return peers.map { peer -> if (peer.deviceId == deviceId) peer.copy(name = clean) else peer }
    }
}
